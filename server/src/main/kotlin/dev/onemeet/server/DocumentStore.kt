package dev.onemeet.server

import dev.onemeet.live.LiveJson
import dev.onemeet.live.LivePaths
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** A meet the server has documents for, named and dated from its `meet.json`. */
data class StoredMeet(val code: String, val name: String, val startDate: String, val endDate: String, val updated: Instant)

/** A stored document. [etag] changes whenever the text does. */
data class StoredDoc(val body: String, val version: Long, val etag: String, val updated: Instant)

/** What a write did. */
sealed interface WriteResult {
    /** Stored. [meetWasMissing]: the server had no `meet.json` for the meet before (new, purged or a fresh copy). */
    data class Stored(val etag: String, val meetWasMissing: Boolean) : WriteResult

    /** A newer version is already stored; nothing changed. */
    data class Stale(val stored: Long) : WriteResult
}

/**
 * Where a results server keeps meets' documents: a SQLite file ([SqliteStore], one machine) or object storage
 * ([S3Store], any number of server instances). A meet exists once it has a document; there is no separate
 * registration, so a second copy of the server (another provider) accepts the same meet's uploads.
 */
interface DocumentStore : AutoCloseable {
    /** Whether the meet has any documents. */
    fun exists(code: String): Boolean

    fun get(code: String, path: String): StoredDoc?

    /** Stores a document unless a newer [version] is stored. */
    fun put(code: String, path: String, body: String, version: Long, now: Instant): WriteResult

    /** Deletes a document unless a newer version is stored; returns whether it's gone. */
    fun delete(code: String, path: String, version: Long, now: Instant): Boolean

    /** Meets with a `meet.json` swimming on [date] (ISO), newest first, at most [limit]. */
    fun list(date: String, limit: Int = 100): List<StoredMeet>

    /** Deletes meets not updated since [before], with their documents; returns how many. */
    fun purge(before: Instant): Int

    override fun close() {}
}

/**
 * Upload tokens, worked out from the meet code and the server's secret (HMAC-SHA256) rather than stored, so
 * every copy of the server that shares the secret accepts the same meet's uploads.
 */
class Tokens(secret: String) {
    private val key = SecretKeySpec(secret.toByteArray(), "HmacSHA256")

    init {
        require(secret.length >= 16) { "The server secret must be at least 16 characters" }
    }

    fun of(code: String): String = java.util.Base64.getUrlEncoder().withoutPadding()
        .encodeToString(Mac.getInstance("HmacSHA256").apply { init(key) }.doFinal("onemeet-meet:$code".toByteArray()))

    /** Whether [token] publishes [code] (compared in constant time). */
    fun allows(code: String, token: String): Boolean = MessageDigest.isEqual(of(code).toByteArray(), token.toByteArray())
}

/** Meet codes: six letters and digits, avoiding ones that are easy to misread (0/O, 1/I/L). */
object MeetCodes {
    const val LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 6

    fun isCode(text: String) = text.length == LENGTH && text.all { it in LETTERS }

    fun random(random: java.util.Random): String = (1..LENGTH).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")
}

/**
 * Keeps documents read in the last [ttl] in memory, so a crowd of phones (or a cache in front that keeps
 * asking) reads the storage at most once per document per [ttl] on each server instance. Writes through this
 * instance are seen at once; another instance's writes within [ttl].
 */
class CachedStore(
    private val store: DocumentStore,
    private val ttl: java.time.Duration = java.time.Duration.ofSeconds(2),
    private val clock: () -> Instant = Instant::now,
    private val capacity: Int = 10_000,
) : DocumentStore by store {
    private class Entry(val doc: StoredDoc?, val at: Instant)

    private val entries = object : LinkedHashMap<String, Entry>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > capacity
    }

    override fun get(code: String, path: String): StoredDoc? {
        val key = "$code/$path"
        synchronized(entries) { entries[key] }?.takeIf { it.at.plus(ttl).isAfter(clock()) }?.let { return it.doc }
        val doc = store.get(code, path)
        synchronized(entries) { entries[key] = Entry(doc, clock()) }
        return doc
    }

    override fun put(code: String, path: String, body: String, version: Long, now: Instant): WriteResult =
        store.put(code, path, body, version, now).also { forget(code, path) }

    override fun delete(code: String, path: String, version: Long, now: Instant): Boolean =
        store.delete(code, path, version, now).also { forget(code, path) }

    override fun purge(before: Instant): Int = store.purge(before).also { synchronized(entries) { entries.clear() } }

    private fun forget(code: String, path: String) = synchronized(entries) { entries.remove("$code/$path") }
}

/** The SHA-256 of [text] in hex. */
fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/** A document's ETag: a short hash of its text. */
internal fun etagOf(body: String) = "\"" + sha256(body).take(16) + "\""

/** The name and dates in a `meet.json`, or `null` if it isn't one. */
internal fun meetInfo(path: String, body: String) = if (path == LivePaths.MEET) runCatching { LiveJson.meet(body) }.getOrNull() else null

/** The days a meet swims, at most [max] (a typo'd end date shouldn't list the meet for years). */
internal fun daysOf(start: String, end: String, max: Long = 31): List<String> {
    val first = runCatching { LocalDate.parse(start) }.getOrNull() ?: return emptyList()
    val last = runCatching { LocalDate.parse(end) }.getOrNull()?.takeIf { !it.isBefore(first) } ?: first
    return generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.take(max.toInt()).map { it.toString() }.toList()
}
