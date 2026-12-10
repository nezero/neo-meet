package dev.onemeet.server

import dev.onemeet.live.LiveJson
import dev.onemeet.live.LivePaths
import java.time.Instant
import java.time.LocalDate

/**
 * Meets' documents in S3-compatible object storage, so any number of server instances (and a CDN) can serve
 * them. Layout:
 *
 * - `meets/<code>/<path>`: each document, with its version in the `onemeet-version` metadata;
 * - `days/<yyyy-mm-dd>/<code>`: an empty marker for each day a meet swims (from its `meet.json`), for listing.
 *
 * A write first reads the stored version, so an older upload never replaces a newer one. Two instances
 * writing the same document at the same moment could still race; One Meet sends a meet's documents one at a
 * time, and its next change corrects it.
 */
class S3Store(private val s3: S3Client) : DocumentStore {
    private fun key(code: String, path: String) = "meets/$code/$path"

    override fun exists(code: String) = s3.list("meets/$code/", max = 1).isNotEmpty()

    override fun get(code: String, path: String): StoredDoc? = s3.get(key(code, path))?.let {
        val body = String(it.body)
        StoredDoc(body, it.metadata[VERSION]?.toLongOrNull() ?: 0, etagOf(body), it.lastModified ?: Instant.EPOCH)
    }

    override fun put(code: String, path: String, body: String, version: Long, now: Instant): WriteResult {
        val stored = s3.head(key(code, path))?.metadata?.get(VERSION)?.toLongOrNull()
        if (stored != null && stored > version) return WriteResult.Stale(stored)
        val meetWasMissing = if (path == LivePaths.MEET) stored == null else s3.head(key(code, LivePaths.MEET)) == null
        val type = if (path.endsWith(".html")) "text/html; charset=utf-8" else "application/json; charset=utf-8"
        s3.put(key(code, path), body.toByteArray(), type, mapOf(VERSION to version.toString()))
        meetInfo(path, body)?.let { meet -> daysOf(meet.startDate, meet.endDate).forEach { s3.put("days/$it/$code", ByteArray(0), "text/plain") } }
        return WriteResult.Stored(etagOf(body), meetWasMissing)
    }

    override fun delete(code: String, path: String, version: Long, now: Instant): Boolean {
        val stored = s3.head(key(code, path))?.metadata?.get(VERSION)?.toLongOrNull() ?: return true
        if (stored > version) return false
        s3.delete(key(code, path))
        return true
    }

    override fun list(date: String, limit: Int): List<StoredMeet> = s3.list("days/$date/")
        .map { it.key.substringAfterLast('/') }
        .filter(MeetCodes::isCode)
        .mapNotNull { code ->
            // A marker outlives a change of dates; the meet's own meet.json has the last word.
            val doc = s3.get(key(code, LivePaths.MEET)) ?: return@mapNotNull null
            val meet = runCatching { LiveJson.meet(String(doc.body)) }.getOrNull() ?: return@mapNotNull null
            if (meet.startDate > date || meet.endDate < date) return@mapNotNull null
            StoredMeet(code, meet.name, meet.startDate, meet.endDate, doc.lastModified ?: Instant.EPOCH)
        }
        .sortedByDescending { it.updated }
        .take(limit)

    override fun purge(before: Instant): Int {
        val byMeet = s3.list("meets/").groupBy { it.key.removePrefix("meets/").substringBefore('/') }
        val old = byMeet.filterValues { entries -> entries.maxOf { it.lastModified } < before }
        old.values.flatten().forEach { s3.delete(it.key) }
        val oldestDay = LocalDate.ofInstant(before, java.time.ZoneOffset.UTC).minusDays(1).toString()
        s3.list("days/").filter { it.key.removePrefix("days/").substringBefore('/') < oldestDay }.forEach { s3.delete(it.key) }
        return old.size
    }

    private companion object {
        const val VERSION = "onemeet-version"
    }
}
