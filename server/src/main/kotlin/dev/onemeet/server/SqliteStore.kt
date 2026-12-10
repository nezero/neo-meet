package dev.onemeet.server

import dev.onemeet.live.LivePaths
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.util.Base64

/**
 * Meets and their documents in one SQLite file ([url], e.g. `jdbc:sqlite:/data/live.db` or
 * `jdbc:sqlite::memory:`): for a server on one machine. One connection, one writer at a time: the load is one
 * laptop per meet writing a few small documents a minute.
 */
class SqliteStore(url: String) : DocumentStore {
    private val db: Connection = DriverManager.getConnection(url)

    init {
        db.createStatement().use { s ->
            s.execute("PRAGMA journal_mode=WAL")
            s.execute("PRAGMA foreign_keys=ON")
            s.execute(
                """CREATE TABLE IF NOT EXISTS live_meet (
                     code TEXT PRIMARY KEY, name TEXT NOT NULL, start_date TEXT NOT NULL, end_date TEXT NOT NULL, updated INTEGER NOT NULL)""",
            )
            s.execute(
                """CREATE TABLE IF NOT EXISTS live_doc (
                     code TEXT NOT NULL REFERENCES live_meet(code) ON DELETE CASCADE, path TEXT NOT NULL,
                     version INTEGER NOT NULL, etag TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL,
                     PRIMARY KEY (code, path))""",
            )
            s.execute("CREATE INDEX IF NOT EXISTS live_meet_dates ON live_meet(start_date, end_date)")
            s.execute("CREATE TABLE IF NOT EXISTS setting (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        }
    }

    /**
     * The server secret kept in this file, made on first use: for a server on one machine that wasn't given
     * one. Copies of the server on other machines need the same secret, so give them all `ONEMEET_SECRET`.
     */
    @Synchronized
    fun storedSecret(random: SecureRandom = SecureRandom()): String {
        db.prepareStatement("SELECT value FROM setting WHERE key = 'secret'").use { p ->
            p.executeQuery().use { if (it.next()) return it.getString(1) }
        }
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        db.prepareStatement("INSERT INTO setting VALUES ('secret', ?)").use { p -> p.setString(1, secret); p.executeUpdate() }
        return secret
    }

    @Synchronized
    override fun exists(code: String): Boolean = db.prepareStatement("SELECT 1 FROM live_doc WHERE code = ? LIMIT 1").use { p ->
        p.setString(1, code)
        p.executeQuery().use { it.next() }
    }

    @Synchronized
    override fun list(date: String, limit: Int): List<StoredMeet> {
        val sql = "SELECT m.code, m.name, m.start_date, m.end_date, m.updated FROM live_meet m " +
            "WHERE EXISTS (SELECT 1 FROM live_doc d WHERE d.code = m.code AND d.path = '${LivePaths.MEET}') " +
            "AND m.start_date <= ? AND m.end_date >= ? ORDER BY m.updated DESC LIMIT ?"
        return db.prepareStatement(sql).use { p ->
            p.setString(1, date); p.setString(2, date); p.setInt(3, limit)
            p.executeQuery().use { rs ->
                buildList { while (rs.next()) add(StoredMeet(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), Instant.ofEpochMilli(rs.getLong(5)))) }
            }
        }
    }

    @Synchronized
    override fun get(code: String, path: String): StoredDoc? = db.prepareStatement("SELECT body, version, etag, updated FROM live_doc WHERE code = ? AND path = ?").use { p ->
        p.setString(1, code); p.setString(2, path)
        p.executeQuery().use { if (it.next()) StoredDoc(it.getString(1), it.getLong(2), it.getString(3), Instant.ofEpochMilli(it.getLong(4))) else null }
    }

    @Synchronized
    override fun put(code: String, path: String, body: String, version: Long, now: Instant): WriteResult = transaction {
        val stored = versionOf(code, path)
        if (stored != null && stored > version) return@transaction WriteResult.Stale(stored)
        val meetWasMissing = versionOf(code, LivePaths.MEET) == null
        db.prepareStatement("INSERT INTO live_meet VALUES (?, '', '', '', ?) ON CONFLICT(code) DO UPDATE SET updated = excluded.updated").use { p ->
            p.setString(1, code); p.setLong(2, now.toEpochMilli()); p.executeUpdate()
        }
        val etag = etagOf(body)
        db.prepareStatement(
            "INSERT INTO live_doc VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(code, path) DO UPDATE SET version = excluded.version, etag = excluded.etag, body = excluded.body, updated = excluded.updated",
        ).use { p ->
            p.setString(1, code); p.setString(2, path); p.setLong(3, version); p.setString(4, etag); p.setString(5, body); p.setLong(6, now.toEpochMilli())
            p.executeUpdate()
        }
        meetInfo(path, body)?.let { meet ->
            db.prepareStatement("UPDATE live_meet SET name = ?, start_date = ?, end_date = ? WHERE code = ?").use { p ->
                p.setString(1, meet.name); p.setString(2, meet.startDate); p.setString(3, meet.endDate); p.setString(4, code)
                p.executeUpdate()
            }
        }
        WriteResult.Stored(etag, meetWasMissing)
    }

    @Synchronized
    override fun delete(code: String, path: String, version: Long, now: Instant): Boolean = transaction {
        val stored = versionOf(code, path) ?: return@transaction true
        if (stored > version) return@transaction false
        db.prepareStatement("DELETE FROM live_doc WHERE code = ? AND path = ?").use { p -> p.setString(1, code); p.setString(2, path); p.executeUpdate() }
        db.prepareStatement("UPDATE live_meet SET updated = ? WHERE code = ?").use { p -> p.setLong(1, now.toEpochMilli()); p.setString(2, code); p.executeUpdate() }
        true
    }

    @Synchronized
    override fun purge(before: Instant): Int = db.prepareStatement("DELETE FROM live_meet WHERE updated < ?").use { p ->
        p.setLong(1, before.toEpochMilli())
        p.executeUpdate()
    }

    @Synchronized
    override fun close() = db.close()

    private fun versionOf(code: String, path: String): Long? = db.prepareStatement("SELECT version FROM live_doc WHERE code = ? AND path = ?").use { p ->
        p.setString(1, code); p.setString(2, path)
        p.executeQuery().use { if (it.next()) it.getLong(1) else null }
    }

    private fun <T> transaction(block: () -> T): T {
        db.autoCommit = false
        try {
            return block().also { db.commit() }
        } catch (e: Throwable) {
            db.rollback()
            throw e
        } finally {
            db.autoCommit = true
        }
    }
}
