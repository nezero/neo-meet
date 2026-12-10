package dev.onemeet.server

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Signatures checked against the worked examples in AWS's S3 documentation ("Signature Calculations … Authorization Header"). */
class SigV4Test {
    private val key = "AKIAIOSFODNN7EXAMPLE"
    private val secret = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY"
    private val time = Instant.parse("2013-05-24T00:00:00Z")
    private val empty = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    @Test fun getObject() {
        val auth = SigV4.authorization(
            "GET", "/test.txt", emptyMap(),
            mapOf("Host" to "examplebucket.s3.amazonaws.com", "Range" to "bytes=0-9", "x-amz-content-sha256" to empty, "x-amz-date" to "20130524T000000Z"),
            empty, key, secret, "us-east-1", time,
        )
        assertEquals(
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request," +
                "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date,Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41",
            auth,
        )
    }

    @Test fun listObjects() {
        val auth = SigV4.authorization(
            "GET", "/", mapOf("max-keys" to "2", "prefix" to "J"),
            mapOf("host" to "examplebucket.s3.amazonaws.com", "x-amz-content-sha256" to empty, "x-amz-date" to "20130524T000000Z"),
            empty, key, secret, "us-east-1", time,
        )
        assertEquals("34b48302e7b5fa45bde8084f4b7868a86f0a534bc59db6670ed5711ef69dc6f7", auth.substringAfter("Signature="))
    }

    @Test fun keysAreEncodedLikeS3() {
        assertEquals("meets/K7WQ3P/events/12F.json", SigV4.encode("meets/K7WQ3P/events/12F.json", keepSlash = true))
        assertEquals("a%20b%2Fc~%C3%A4", SigV4.encode("a b/c~ä"))
    }

    @Test fun theFakeStorageRefusesABadSignature() {
        FakeS3().use { s3 ->
            val wrong = S3Client(s3.endpoint, s3.bucket, s3.region, s3.accessKey, "not-the-secret")
            val e = assertFailsWith<java.io.IOException> { wrong.put("x", "y".toByteArray(), "text/plain") }
            assertEquals("Storage couldn't write x: 403 SignatureDoesNotMatch", e.message)
            s3.client().put("x", "y".toByteArray(), "text/plain")
            assertEquals("y", String(s3.client().get("x")!!.body))
        }
    }
}
