package dev.onemeet.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentSkipListMap

/**
 * A small S3-compatible server for tests: get, head, put, delete and ListObjectsV2 (paged by [pageSize]), on a
 * free port. It checks every request's SigV4 signature against what actually arrived, so a request the real
 * services would refuse (a wrong host, path encoding or payload hash) fails here too.
 */
class FakeS3(
    val bucket: String = "live",
    val accessKey: String = "test-access",
    val secretKey: String = "test-secret-key",
    val region: String = "auto",
    private val pageSize: Int = 1000,
) : AutoCloseable {
    class Obj(val body: ByteArray, val contentType: String, val metadata: Map<String, String>, val lastModified: Instant)

    val objects = ConcurrentSkipListMap<String, Obj>()

    /** The time stamped on new objects. */
    @Volatile var now: Instant = Instant.parse("2026-12-12T09:00:00Z")

    /** While set, every request fails with this status (an outage). */
    @Volatile var failing: Int? = null

    var requests = 0
        private set

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange -> exchange.use { handle(it) } }
        start()
    }

    val endpoint: String get() = "http://127.0.0.1:${server.address.port}"

    fun client() = S3Client(endpoint, bucket, region, accessKey, secretKey)

    private fun handle(exchange: HttpExchange) {
        synchronized(this) { requests++ }
        failing?.let { return reply(exchange, it, "<Error><Code>ServiceUnavailable</Code></Error>") }
        val body = exchange.requestBody.readAllBytes()
        if (!signedCorrectly(exchange, body)) return reply(exchange, 403, "<Error><Code>SignatureDoesNotMatch</Code></Error>")
        val path = exchange.requestURI.rawPath.removePrefix("/")
        val bucketName = path.substringBefore('/')
        if (bucketName != bucket) return reply(exchange, 404, "<Error><Code>NoSuchBucket</Code></Error>")
        val key = URLDecoder.decode(path.substringAfter('/', ""), Charsets.UTF_8)
        val query = query(exchange)
        when (exchange.requestMethod) {
            "GET" -> if (key.isEmpty() && query["list-type"] == "2") list(exchange, query) else {
                val obj = objects[key] ?: return reply(exchange, 404, "<Error><Code>NoSuchKey</Code></Error>")
                headers(exchange, obj)
                exchange.sendResponseHeaders(200, obj.body.size.toLong().takeIf { it > 0 } ?: -1)
                exchange.responseBody.write(obj.body)
            }
            "HEAD" -> {
                val obj = objects[key] ?: return run { exchange.sendResponseHeaders(404, -1) }
                headers(exchange, obj)
                exchange.sendResponseHeaders(200, -1)
            }
            "PUT" -> {
                val meta = exchange.requestHeaders.entries.filter { it.key.lowercase().startsWith("x-amz-meta-") }
                    .associate { it.key.lowercase().removePrefix("x-amz-meta-") to it.value.first() }
                val obj = Obj(body, exchange.requestHeaders.getFirst("Content-Type") ?: "application/octet-stream", meta, now)
                objects[key] = obj
                exchange.responseHeaders.add("ETag", etag(obj))
                exchange.sendResponseHeaders(200, -1)
            }
            "DELETE" -> {
                objects.remove(key)
                exchange.sendResponseHeaders(204, -1)
            }
            else -> reply(exchange, 405, "")
        }
    }

    private fun list(exchange: HttpExchange, query: Map<String, String>) {
        val prefix = query["prefix"].orEmpty()
        val max = minOf(pageSize, query["max-keys"]?.toIntOrNull() ?: 1000)
        val start = query["continuation-token"]?.toInt() ?: 0
        val matching = objects.entries.filter { it.key.startsWith(prefix) }
        val page = matching.drop(start).take(max)
        val truncated = start + page.size < matching.size
        val xml = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?><ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">")
            append("<Name>$bucket</Name><Prefix>$prefix</Prefix><KeyCount>${page.size}</KeyCount><IsTruncated>$truncated</IsTruncated>")
            if (truncated) append("<NextContinuationToken>${start + page.size}</NextContinuationToken>")
            page.forEach { (key, obj) -> append("<Contents><Key>$key</Key><LastModified>${obj.lastModified}</LastModified><ETag>${etag(obj)}</ETag><Size>${obj.body.size}</Size></Contents>") }
            append("</ListBucketResult>")
        }
        reply(exchange, 200, xml)
    }

    private fun headers(exchange: HttpExchange, obj: Obj) {
        exchange.responseHeaders.add("Content-Type", obj.contentType)
        exchange.responseHeaders.add("ETag", etag(obj))
        exchange.responseHeaders.add("Last-Modified", DateTimeFormatter.RFC_1123_DATE_TIME.format(obj.lastModified.atZone(ZoneOffset.UTC)))
        obj.metadata.forEach { (k, v) -> exchange.responseHeaders.add("x-amz-meta-$k", v) }
    }

    private fun etag(obj: Obj) = "\"" + SigV4.hex(java.security.MessageDigest.getInstance("MD5").digest(obj.body)) + "\""

    private fun signedCorrectly(exchange: HttpExchange, body: ByteArray): Boolean {
        val auth = exchange.requestHeaders.getFirst("Authorization") ?: return false
        val names = Regex("SignedHeaders=([^,]+)").find(auth)?.groupValues?.get(1)?.split(';') ?: return false
        val headers = names.associateWith { exchange.requestHeaders.getFirst(it) ?: return false }
        val payload = SigV4.hex(SigV4.sha256(body))
        if (headers["x-amz-content-sha256"] != payload) return false
        val time = Instant.from(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).parse(headers["x-amz-date"]))
        val expected = SigV4.authorization(exchange.requestMethod, exchange.requestURI.rawPath, query(exchange), headers, payload, accessKey, secretKey, region, time)
        return expected == auth
    }

    private fun query(exchange: HttpExchange): Map<String, String> = exchange.requestURI.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
        .associate { URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to URLDecoder.decode(it.substringAfter('=', ""), Charsets.UTF_8) }

    private fun reply(exchange: HttpExchange, status: Int, text: String) {
        val bytes = text.toByteArray()
        exchange.responseHeaders.add("Content-Type", "application/xml")
        if (exchange.requestMethod == "HEAD") exchange.sendResponseHeaders(status, -1)
        else { exchange.sendResponseHeaders(status, bytes.size.toLong().takeIf { it > 0 } ?: -1); exchange.responseBody.write(bytes) }
    }

    override fun close() = server.stop(0)
}
