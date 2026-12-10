package dev.onemeet.server

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * AWS Signature Version 4 for S3-compatible storage (AWS S3, Cloudflare R2, Backblaze B2, MinIO…): signs a
 * request's method, path, query and headers, with the payload's SHA-256 in `x-amz-content-sha256`.
 */
object SigV4 {
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    fun amzDate(time: Instant): String = STAMP.format(time)

    /**
     * The `Authorization` header for a request. [headers] are every header that is signed (including `host`,
     * `x-amz-date` and `x-amz-content-sha256`); [path] is the URI path as sent (already encoded).
     */
    fun authorization(
        method: String, path: String, query: Map<String, String>, headers: Map<String, String>, payloadHash: String,
        accessKey: String, secretKey: String, region: String, time: Instant, service: String = "s3",
    ): String {
        val signed = headers.mapKeys { it.key.lowercase() }.toSortedMap()
        val canonicalQuery = query.entries.map { encode(it.key) to encode(it.value) }.sortedWith(compareBy({ it.first }, { it.second }))
            .joinToString("&") { "${it.first}=${it.second}" }
        val canonicalHeaders = signed.entries.joinToString("") { "${it.key}:${it.value.trim().replace(Regex("\\s+"), " ")}\n" }
        val signedHeaders = signed.keys.joinToString(";")
        val request = listOf(method, path.ifEmpty { "/" }, canonicalQuery, canonicalHeaders, signedHeaders, payloadHash).joinToString("\n")
        val date = amzDate(time).take(8)
        val scope = "$date/$region/$service/aws4_request"
        val toSign = listOf("AWS4-HMAC-SHA256", amzDate(time), scope, hex(sha256(request.toByteArray()))).joinToString("\n")
        val key = listOf(date, region, service, "aws4_request").fold("AWS4$secretKey".toByteArray()) { k, part -> hmac(k, part) }
        val signature = hex(hmac(key, toSign))
        return "AWS4-HMAC-SHA256 Credential=$accessKey/$scope,SignedHeaders=$signedHeaders,Signature=$signature"
    }

    /** RFC 3986 percent-encoding, as SigV4 wants (`/` kept when [keepSlash]). */
    fun encode(text: String, keepSlash: Boolean = false): String = buildString {
        for (b in text.toByteArray()) {
            val c = b.toInt().toChar()
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-._~" || (keepSlash && c == '/')) append(c)
            else append("%%%02X".format(b.toInt() and 0xff))
        }
    }

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
    fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    private fun hmac(key: ByteArray, text: String): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(text.toByteArray())
}

/** An object in a listing. */
data class S3Entry(val key: String, val lastModified: Instant)

/** An object read from storage. */
data class S3Object(val body: ByteArray, val metadata: Map<String, String>, val etag: String?, val lastModified: Instant?)

/**
 * A small client for S3-compatible object storage: get, head, put, delete and list, addressed path-style
 * (`<endpoint>/<bucket>/<key>`), which R2, B2, MinIO and AWS all accept.
 */
class S3Client(
    endpoint: String,
    private val bucket: String,
    private val region: String,
    private val accessKey: String,
    private val secretKey: String,
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(10)).build(),
    private val clock: () -> Instant = Instant::now,
) {
    private val endpoint = endpoint.trimEnd('/')

    fun get(key: String): S3Object? {
        val response = call("GET", key)
        if (response.statusCode() == 404) return null
        expectOk(response, "read $key")
        return objectOf(response)
    }

    fun head(key: String): S3Object? {
        val response = call("HEAD", key)
        if (response.statusCode() == 404) return null
        expectOk(response, "check $key")
        return objectOf(response)
    }

    /** Writes an object; returns its ETag. Metadata keys are sent as `x-amz-meta-<key>`. */
    fun put(key: String, body: ByteArray, contentType: String, metadata: Map<String, String> = emptyMap()): String? {
        val headers = mapOf("content-type" to contentType) + metadata.map { "x-amz-meta-${it.key.lowercase()}" to it.value }
        val response = call("PUT", key, body = body, headers = headers)
        expectOk(response, "write $key")
        return response.headers().firstValue("etag").orElse(null)
    }

    fun delete(key: String) {
        val response = call("DELETE", key)
        if (response.statusCode() != 404) expectOk(response, "delete $key")
    }

    /** Every object whose key starts with [prefix] (all pages), or the first [max]. */
    fun list(prefix: String, max: Int = Int.MAX_VALUE): List<S3Entry> {
        val all = mutableListOf<S3Entry>()
        var token: String? = null
        do {
            val query = buildMap {
                put("list-type", "2")
                put("prefix", prefix)
                put("max-keys", minOf(1000, max - all.size).toString())
                token?.let { put("continuation-token", it) }
            }
            val response = call("GET", "", query)
            expectOk(response, "list $prefix")
            val xml = parse(response.body())
            val contents = xml.getElementsByTagName("Contents")
            for (i in 0 until contents.length) {
                val node = contents.item(i) as org.w3c.dom.Element
                val key = node.getElementsByTagName("Key").item(0)?.textContent ?: continue
                val modified = node.getElementsByTagName("LastModified").item(0)?.textContent?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: Instant.EPOCH
                all += S3Entry(key, modified)
            }
            val truncated = xml.getElementsByTagName("IsTruncated").item(0)?.textContent == "true"
            token = if (truncated) xml.getElementsByTagName("NextContinuationToken").item(0)?.textContent else null
        } while (token != null && all.size < max)
        return all
    }

    private fun call(method: String, key: String, query: Map<String, String> = emptyMap(), body: ByteArray? = null, headers: Map<String, String> = emptyMap()): HttpResponse<ByteArray> {
        val path = URI(endpoint).rawPath.trimEnd('/') + "/" + SigV4.encode(bucket) + (if (key.isEmpty()) "" else "/" + SigV4.encode(key, keepSlash = true))
        val queryText = query.entries.joinToString("&") { "${SigV4.encode(it.key)}=${SigV4.encode(it.value)}" }
        val base = URI(endpoint)
        val uri = URI(base.scheme + "://" + base.rawAuthority + path + if (queryText.isEmpty()) "" else "?$queryText")
        val time = clock()
        val payloadHash = SigV4.hex(SigV4.sha256(body ?: ByteArray(0)))
        val host = if (uri.port == -1) uri.host else "${uri.host}:${uri.port}"
        val signed = headers + mapOf("host" to host, "x-amz-date" to SigV4.amzDate(time), "x-amz-content-sha256" to payloadHash)
        val builder = HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(20))
        signed.filterKeys { it != "host" }.forEach { (k, v) -> builder.header(k, v) }
        builder.header("Authorization", SigV4.authorization(method, path, query, signed, payloadHash, accessKey, secretKey, region, time))
        builder.method(method, if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofByteArray(body))
        return try {
            http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray())
        } catch (e: IOException) {
            throw IOException("Can't reach the storage at ${uri.host}: ${e.message ?: e::class.simpleName}", e)
        }
    }

    private fun expectOk(response: HttpResponse<ByteArray>, what: String) {
        if (response.statusCode() !in 200..299) {
            val detail = String(response.body()).let { Regex("<Code>(.*?)</Code>").find(it)?.groupValues?.get(1) } ?: ""
            throw IOException("Storage couldn't $what: ${response.statusCode()} $detail".trim())
        }
    }

    private fun objectOf(response: HttpResponse<ByteArray>): S3Object {
        val headers = response.headers().map()
        val metadata = headers.entries.filter { it.key.lowercase().startsWith("x-amz-meta-") }
            .associate { it.key.lowercase().removePrefix("x-amz-meta-") to it.value.first() }
        val modified = response.headers().firstValue("last-modified").orElse(null)
            ?.let { runCatching { Instant.from(DateTimeFormatter.RFC_1123_DATE_TIME.parse(it)) }.getOrNull() }
        return S3Object(response.body(), metadata, response.headers().firstValue("etag").orElse(null), modified)
    }

    private fun parse(bytes: ByteArray): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        return factory.newDocumentBuilder().parse(bytes.inputStream())
    }
}
