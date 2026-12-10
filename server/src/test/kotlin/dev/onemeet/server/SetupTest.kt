package dev.onemeet.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SetupTest {
    @Test fun objectStorageNeedsASharedSecretAndItsSettings() {
        val s3 = mapOf("ONEMEET_S3_BUCKET" to "live", "ONEMEET_S3_ENDPOINT" to "https://acct.r2.cloudflarestorage.com", "ONEMEET_S3_ACCESS_KEY" to "k", "ONEMEET_S3_SECRET_KEY" to "s")
        assertTrue("ONEMEET_SECRET" in assertFailsWith<IllegalArgumentException> { Setup.from(s3) }.message!!)
        assertTrue("ONEMEET_S3_ENDPOINT" in assertFailsWith<IllegalArgumentException> { Setup.from(s3 - "ONEMEET_S3_ENDPOINT" + ("ONEMEET_SECRET" to "x".repeat(32))) }.message!!)
        assertTrue("16" in assertFailsWith<IllegalArgumentException> { Setup.from(s3 + ("ONEMEET_SECRET" to "short")) }.message!!)
        val setup = Setup.from(s3 + mapOf("ONEMEET_SECRET" to "x".repeat(32), "ONEMEET_PUBLISH_TO" to " https://a.example.org/, https://b.example.org ", "ONEMEET_KEEP_DAYS" to "7"))
        assertEquals(listOf("https://a.example.org", "https://b.example.org"), setup.config.publishTo)
        assertEquals(7, setup.config.keepDays)
        assertTrue(setup.store is CachedStore)
        assertTrue("isn't a web address" in assertFailsWith<IllegalArgumentException> { Setup.from(s3 + mapOf("ONEMEET_SECRET" to "x".repeat(32), "ONEMEET_PUBLISH_TO" to "b.example.org")) }.message!!)
    }

    @Test fun aSqliteServerKeepsItsOwnSecret() {
        val file = kotlin.io.path.createTempFile("live", ".db")
        try {
            val first = Setup.from(mapOf("ONEMEET_DB" to "$file")).also { it.store.close() }.config.secret
            assertEquals(first, Setup.from(mapOf("ONEMEET_DB" to "$file")).also { it.store.close() }.config.secret)
            assertEquals("given-secret-123456", Setup.from(mapOf("ONEMEET_DB" to "$file", "ONEMEET_SECRET" to "given-secret-123456")).also { it.store.close() }.config.secret)
        } finally {
            java.nio.file.Files.deleteIfExists(file)
        }
    }
}
