package dev.onemeet.server

import dev.onemeet.live.LiveJson
import dev.onemeet.live.LivePaths
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.util.Base64

/** A meet the server knows. */
data class StoredMeet(val code: String, val name: String, val startDate: String, val endDate: String, val created: Instant, val updated: Instant)

/** A stored document. [etag] changes whenever the text does. */
data class StoredDoc(val body: String, val version: Long, val etag: String, val updated: Instant)

/** What a write did. */
sealed interface WriteResult {
    data class Stored(val etag: String) : WriteResult

    /** A newer version is already stored; nothing changed. */
    data class Stale(val stored: Long) : WriteResult
}

/**
 * The server's data: live meets and their documents, in one SQLite file ([url], e.g. `jdbc:sqlite:/data/live.db`
 * or `jdbc:sqlite::memory:`). Upload tokens are kept only as SHA-256 hashes. One connection, one writer at a
 * time: the load is one laptop per meet writing a few small documents a minute.
 */
class LiveStore(url: String, private val random: SecureRandom = SecureRandom()) : AutoCloseable {
    private val db: Connection = DriverManager.getConnection(url)

    init {
        db.createStatement().use { s ->
            s.execute("PRAGMA journal_mode=WAL")
            s.execute("PRAGMA foreign_keys=ON")
            s.execute(
                """CREATE TABLE IF NOT EXISTS meet (
                     code TEXT PRIMARY KEY, token_hash TEXT NOT NULL, name TEXT NOT NULL,
                     start_date TEXT NOT NULL, end_date TEXT NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL)""",
            )
            s.execute(
                """CREATE TABLE IF NOT EXISTS doc (
                     code TEXT NOT NULL REFERENCES meet(code) ON DELETE CASCADE, path TEXT NOT NULL,
                     version INTEGER NOT NULL, etag TEXT NOT NULL, body TEXT NOT NULL, updated INTEGER NOT NULL,
                     PRIMARY KEY (code, path))""",
            )
            s.execute("CREATE INDEX IF NOT EXISTS meet_dates ON meet(start_date, end_date)")
        }
    }

    /** Registers a new meet; returns its code and the token to publish with (shown once, never stored). */
    @Synchronized
    fun create(name: String, startDate: String, endDate: String, now: Instant): Pair<String, String> {
        val token = ByteArray(32).also(random::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
        while (true) {
            val code = (1..CODE_LENGTH).map { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] }.joinToString("")
            if (meet(code) != null) continue
            db.prepareStatement("INSERT INTO meet VALUES (?, ?, ?, ?, ?, ?, ?)").use { p ->
                p.setString(1, code); p.setString(2, hash(token)); p.setString(3, name)
                p.setString(4, startDate); p.setString(5, endDate); p.setLong(6, now.toEpochMilli()); p.setLong(7, now.toEpochMilli())
                p.executeUpdate()
            }
            return code to token
        }
    }

    /** Whether [token] publishes [code] (compared in constant time). */
    @Synchronized
    fun canPublish(code: String, token: String): Boolean {
        val stored = db.prepareStatement("SELECT token_hash FROM meet WHERE code = ?").use { p ->
            p.setString(1, code)
            p.executeQuery().use { if (it.next()) it.getString(1) else null }
        } ?: return false
        return MessageDigest.isEqual(stored.toByteArray(), hash(token).toByteArray())
    }

    @Synchronized
    fun meet(code: String): StoredMeet? = db.prepareStatement("SELECT code, name, start_date, end_date, created, updated FROM meet WHERE code = ?").use { p ->
        p.setString(1, code)
        p.executeQuery().use { if (it.next()) meetOf(it) else null }
    }

    /**
     * Meets that have published their `meet.json`: those swimming on [date] (ISO) when given, else the most
     * recently updated; newest first, at most [limit].
     */
    @Synchronized
    fun list(date: String?, limit: Int = 100): List<StoredMeet> {
        val where = if (date != null) "AND m.start_date <= ? AND m.end_date >= ?" else ""
        val sql = "SELECT m.code, m.name, m.start_date, m.end_date, m.created, m.updated FROM meet m " +
            "WHERE EXISTS (SELECT 1 FROM doc d WHERE d.code = m.code AND d.path = '${LivePaths.MEET}') $where ORDER BY m.updated DESC LIMIT ?"
        return db.prepareStatement(sql).use { p ->
            var i = 1
            if (date != null) { p.setString(i++, date); p.setString(i++, date) }
            p.setInt(i, limit)
            p.executeQuery().use { rs -> buildList { while (rs.next()) add(meetOf(rs)) } }
        }
    }

    @Synchronized
    fun get(code: String, path: String): StoredDoc? = db.prepareStatement("SELECT body, version, etag, updated FROM doc WHERE code = ? AND path = ?").use { p ->
        p.setString(1, code); p.setString(2, path)
        p.executeQuery().use { if (it.next()) StoredDoc(it.getString(1), it.getLong(2), it.getString(3), Instant.ofEpochMilli(it.getLong(4))) else null }
    }

    /** Stores a document unless a newer [version] is stored. A new `meet.json` also updates the meet's name and dates. */
    @Synchronized
    fun put(code: String, path: String, body: String, version: Long, now: Instant): WriteResult = transaction {
        val stored = versionOf(code, path)
        if (stored != null && stored > version) return@transaction WriteResult.Stale(stored)
        val etag = "\"" + hash(body).take(16) + "\""
        db.prepareStatement(
            "INSERT INTO doc VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(code, path) DO UPDATE SET version = excluded.version, etag = excluded.etag, body = excluded.body, updated = excluded.updated",
        ).use { p ->
            p.setString(1, code); p.setString(2, path); p.setLong(3, version); p.setString(4, etag); p.setString(5, body); p.setLong(6, now.toEpochMilli())
            p.executeUpdate()
        }
        val meet = if (path == LivePaths.MEET) runCatching { LiveJson.meet(body) }.getOrNull() else null
        if (meet != null) {
            db.prepareStatement("UPDATE meet SET name = ?, start_date = ?, end_date = ?, updated = ? WHERE code = ?").use { p ->
                p.setString(1, meet.name); p.setString(2, meet.startDate); p.setString(3, meet.endDate); p.setLong(4, now.toEpochMilli()); p.setString(5, code)
                p.executeUpdate()
            }
        } else {
            touch(code, now)
        }
        WriteResult.Stored(etag)
    }

    /** Deletes a document unless a newer version is stored; returns whether it's gone. */
    @Synchronized
    fun delete(code: String, path: String, version: Long, now: Instant): Boolean = transaction {
        val stored = versionOf(code, path) ?: return@transaction true
        if (stored > version) return@transaction false
        db.prepareStatement("DELETE FROM doc WHERE code = ? AND path = ?").use { p -> p.setString(1, code); p.setString(2, path); p.executeUpdate() }
        touch(code, now)
        true
    }

    /** Deletes meets not updated since [before], with their documents; returns how many. */
    @Synchronized
    fun purge(before: Instant): Int = db.prepareStatement("DELETE FROM meet WHERE updated < ?").use { p ->
        p.setLong(1, before.toEpochMilli())
        p.executeUpdate()
    }

    @Synchronized
    override fun close() = db.close()

    private fun versionOf(code: String, path: String): Long? = db.prepareStatement("SELECT version FROM doc WHERE code = ? AND path = ?").use { p ->
        p.setString(1, code); p.setString(2, path)
        p.executeQuery().use { if (it.next()) it.getLong(1) else null }
    }

    private fun touch(code: String, now: Instant) = db.prepareStatement("UPDATE meet SET updated = ? WHERE code = ?").use { p ->
        p.setLong(1, now.toEpochMilli()); p.setString(2, code); p.executeUpdate()
    }

    private fun meetOf(rs: java.sql.ResultSet) =
        StoredMeet(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), Instant.ofEpochMilli(rs.getLong(5)), Instant.ofEpochMilli(rs.getLong(6)))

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

    companion object {
        /** Meet codes avoid letters and digits that are easy to misread (0/O, 1/I/L). */
        const val CODE_LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        const val CODE_LENGTH = 6

        fun hash(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
