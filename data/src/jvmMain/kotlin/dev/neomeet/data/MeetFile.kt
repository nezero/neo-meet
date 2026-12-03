package dev.neomeet.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.data.db.MeetDb
import java.nio.file.Path
import java.sql.SQLException
import java.util.Properties
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.name

/** Problems opening or creating a meet file, with messages suitable for showing to the user. */
sealed class MeetFileException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotFound(path: Path) : MeetFileException("Meet file not found: $path")
    class AlreadyExists(path: Path) : MeetFileException("A file already exists at $path")
    class NotAMeetFile(path: Path, cause: Throwable? = null) :
        MeetFileException("${path.name} is not a Neo Meet file", cause)
    class TooNew(path: Path, val fileVersion: Long, val supportedVersion: Long) :
        MeetFileException("${path.name} was saved by a newer version of Neo Meet (file format $fileVersion, this app supports $supportedVersion). Please update Neo Meet.")
}

/**
 * One meet stored in one SQLite file (`*.neomeet`).
 *
 * The file *is* the meet: every change is written immediately, and the file can be copied to another
 * computer to carry on. The rollback journal (not WAL) is used so that the meet is always a single
 * self-contained file, and `synchronous=FULL` so committed changes survive a power cut.
 */
class MeetFile private constructor(
    /** `null` for an in-memory meet. */
    val path: Path?,
    private val driver: SqlDriver,
    private val clock: () -> Long,
) : AutoCloseable {

    val repository = MeetRepository(driver, clock)

    // --- Change history ----------------------------------------------------------------------

    /**
     * A new in-memory meet holding this meet exactly as it was right after history batch [batchId],
     * rebuilt from scratch by replaying the change history. Its own history runs up to that batch.
     * The caller closes it.
     */
    fun rebuildAt(batchId: Long): MeetFile {
        val target = emptyInMemory(clock)
        try {
            val changes = repository.changes(batchId).groupBy({ it.batchId }, { it.change })
            repository.batches().filter { it.id <= batchId }.forEach { batch ->
                target.repository.replay(batch, changes[batch.id].orEmpty())
            }
            return target
        } catch (e: Throwable) {
            target.close()
            throw e
        }
    }

    /** The meet as it was right after history batch [batchId]. */
    fun snapshotAt(batchId: Long): MeetSnapshot = rebuildAt(batchId).use { it.repository.snapshot() }

    /** Writes a new meet file at [target] holding the meet as it was right after batch [batchId]. */
    fun restoreTo(batchId: Long, target: Path) {
        if (target.exists()) throw MeetFileException.AlreadyExists(target)
        rebuildAt(batchId).use { it.saveCopyAs(target) }
    }

    /**
     * Replays the whole history from scratch and compares the result with the meet as it is now.
     * Returns `null` if they match, otherwise a description of the first difference.
     */
    fun verifyHistory(): String? {
        val last = repository.batches().lastOrNull()?.id ?: return "The meet has no history"
        val rebuilt = snapshotAt(last)
        val current = repository.snapshot()
        fun <T> diff(what: String, a: List<T>, b: List<T>): String? =
            if (a.toSet() == b.toSet()) null else "$what differ: ${(b.toSet() - a.toSet()).size} only in the file, ${(a.toSet() - b.toSet()).size} only in the history"
        return when {
            rebuilt.meet != current.meet -> "Meet setup differs"
            else -> diff("Teams", rebuilt.teams, current.teams)
                ?: diff("Athletes", rebuilt.athletes, current.athletes)
                ?: diff("Events", rebuilt.events, current.events)
                ?: diff("Entries", rebuilt.entries, current.entries)
                ?: diff("Results", rebuilt.results, current.results)
                ?: diff("Sessions", rebuilt.sessions, current.sessions)
                ?: diff("Records", rebuilt.records, current.records)
                ?: diff("Time standards", rebuilt.standards, current.standards)
        }
    }

    /**
     * Writes a consistent copy of the meet to [target] (SQLite `VACUUM INTO`). Safe while the meet is
     * open; used for "Save Copy As" and backups.
     */
    fun saveCopyAs(target: Path) {
        if (target.exists()) throw MeetFileException.AlreadyExists(target)
        target.absolute().parent?.createDirectories()
        driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, target.absolute().toString()) }
    }

    override fun close() = driver.close()

    companion object {
        const val EXTENSION = "neomeet"

        /** Written to the SQLite header so we can tell our files from other SQLite databases ("NEOM"). */
        const val APPLICATION_ID = 0x4E454F4D

        /** File format version this build reads and writes. */
        val SCHEMA_VERSION: Long get() = MeetDb.Schema.version

        private val systemClock: () -> Long = System::currentTimeMillis

        /** Creates a new meet file; fails if [path] already exists. */
        fun create(path: Path, meet: Meet, clock: () -> Long = systemClock): MeetFile = create(path, MeetSnapshot(meet), clock)

        /** Creates a new meet file holding everything in [snapshot]; fails if [path] already exists. */
        fun create(path: Path, snapshot: MeetSnapshot, clock: () -> Long = systemClock): MeetFile {
            if (path.exists()) throw MeetFileException.AlreadyExists(path)
            path.absolute().parent?.createDirectories()
            val driver = fileDriver(path)
            try {
                initialise(driver)
                return MeetFile(path, driver, clock).also { it.repository.saveAll(snapshot, "Create meet") }
            } catch (e: Throwable) {
                driver.close()
                path.deleteIfExists()
                throw e
            }
        }

        /**
         * Opens an existing meet file, upgrading it to the current format if needed. Before an upgrade a
         * copy of the original is kept next to it (`name.v<old>.neomeet`). A meet from before the change
         * history existed gets a baseline action recording everything in it, so history replays from there.
         */
        fun open(path: Path, clock: () -> Long = systemClock): MeetFile {
            if (!path.exists()) throw MeetFileException.NotFound(path)
            val driver = try {
                fileDriver(path)
            } catch (e: SQLException) {
                throw MeetFileException.NotAMeetFile(path, e)
            }
            try {
                val appId = try {
                    driver.pragma("application_id")
                } catch (e: SQLException) {
                    throw MeetFileException.NotAMeetFile(path, e)
                }
                if (appId != APPLICATION_ID.toLong()) throw MeetFileException.NotAMeetFile(path)

                val version = driver.pragma("user_version")
                when {
                    version > SCHEMA_VERSION -> throw MeetFileException.TooNew(path, version, SCHEMA_VERSION)
                    version < SCHEMA_VERSION -> migrate(driver, path, version)
                }
                val file = MeetFile(path, driver, clock)
                val repository = file.repository
                if (repository.meet() == null) throw MeetFileException.NotAMeetFile(path)
                if (!repository.hasHistory()) repository.saveAll(repository.snapshot(), BASELINE_DESCRIPTION)
                return file
            } catch (e: Throwable) {
                driver.close()
                throw e
            }
        }

        /** A meet held only in memory — for tests and previews. */
        fun inMemory(snapshot: MeetSnapshot, clock: () -> Long = systemClock): MeetFile =
            emptyInMemory(clock).also { it.repository.saveAll(snapshot, "Create meet") }

        /** Description of the action that starts the history of a meet created before history existed. */
        const val BASELINE_DESCRIPTION = "History started: the meet as it was when first opened with change history"

        private fun emptyInMemory(clock: () -> Long): MeetFile {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, connectionProperties())
            initialise(driver)
            return MeetFile(null, driver, clock)
        }

        private fun initialise(driver: SqlDriver) {
            MeetDb(driver).transaction {
                MeetDb.Schema.create(driver)
                driver.execute(null, "PRAGMA application_id = $APPLICATION_ID", 0)
                driver.execute(null, "PRAGMA user_version = $SCHEMA_VERSION", 0)
            }
        }

        private fun migrate(driver: SqlDriver, path: Path, fromVersion: Long) {
            val backup = path.resolveSibling("${path.name.removeSuffix(".$EXTENSION")}.v$fromVersion.$EXTENSION")
            if (!backup.exists()) driver.execute(null, "VACUUM INTO ?", 1) { bindString(0, backup.absolute().toString()) }
            // Must use the driver's transaction: on a file database the JDBC driver hands out a fresh
            // connection per statement outside one, so a raw BEGIN/COMMIT would not cover the migration.
            MeetDb(driver).transaction {
                MeetDb.Schema.migrate(driver, fromVersion, SCHEMA_VERSION)
                driver.execute(null, "PRAGMA user_version = $SCHEMA_VERSION", 0)
            }
        }

        private fun fileDriver(path: Path): SqlDriver =
            JdbcSqliteDriver("jdbc:sqlite:${path.absolute()}", connectionProperties())

        private fun connectionProperties() = Properties().apply {
            setProperty("foreign_keys", "true")
            setProperty("journal_mode", "DELETE")
            setProperty("synchronous", "FULL")
            setProperty("busy_timeout", "5000")
        }

        private fun SqlDriver.pragma(name: String): Long =
            executeQuery(null, "PRAGMA $name", { cursor ->
                QueryResult.Value(if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L)
            }, 0).value
    }
}
