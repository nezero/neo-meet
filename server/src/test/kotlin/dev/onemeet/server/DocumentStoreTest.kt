package dev.onemeet.server

import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveMeet
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What every [DocumentStore] must do; run against SQLite and against S3-compatible storage. */
abstract class DocumentStoreContract {
    /** A new, empty store; [setNow] moves the storage's own clock where it keeps one (S3's Last-Modified). */
    abstract fun <T> withStore(test: (DocumentStore, setNow: (Instant) -> Unit) -> T): T

    private val nine = Instant.parse("2026-12-12T09:00:00Z")

    private fun meetJson(name: String, start: String = "2026-12-12", end: String = "2026-12-13") =
        LiveJson.encode(LiveMeet(name = name, startDate = start, endDate = end, course = "SCY", lanes = 8, published = "2026-12-12T09:00:00"))

    @Test fun documentsAreStoredReadAndDeleted() = withStore { store, _ ->
        assertFalse(store.exists("K7WQ3P"))
        assertNull(store.get("K7WQ3P", "meet.json"))
        val first = store.put("K7WQ3P", "events/12F.json", "{\"a\":1}", 5, nine)
        assertIs<WriteResult.Stored>(first)
        assertTrue(first.meetWasMissing)
        assertTrue(store.exists("K7WQ3P"))
        val doc = store.get("K7WQ3P", "events/12F.json")!!
        assertEquals("{\"a\":1}", doc.body)
        assertEquals(5, doc.version)
        assertEquals(first.etag, doc.etag)

        val meet = store.put("K7WQ3P", "meet.json", meetJson("Winter Invite"), 6, nine)
        assertTrue((meet as WriteResult.Stored).meetWasMissing, "the meet.json itself was new")
        val again = store.put("K7WQ3P", "events/12F.json", "{\"a\":2}", 7, nine) as WriteResult.Stored
        assertFalse(again.meetWasMissing)
        assertNotEquals(first.etag, again.etag)

        assertTrue(store.delete("K7WQ3P", "events/12F.json", 8, nine))
        assertNull(store.get("K7WQ3P", "events/12F.json"))
        assertTrue(store.delete("K7WQ3P", "events/12F.json", 9, nine), "deleting what isn't there is fine")
    }

    @Test fun anOlderVersionNeverReplacesANewerOne() = withStore { store, _ ->
        store.put("K7WQ3P", "events/1.json", "new", 5, nine)
        assertEquals(WriteResult.Stale(5), store.put("K7WQ3P", "events/1.json", "old", 4, nine))
        assertIs<WriteResult.Stored>(store.put("K7WQ3P", "events/1.json", "new", 5, nine), "a repeat is fine")
        assertFalse(store.delete("K7WQ3P", "events/1.json", 4, nine))
        assertEquals("new", store.get("K7WQ3P", "events/1.json")!!.body)
    }

    @Test fun meetsAreListedByDayFromTheirMeetJson() = withStore { store, _ ->
        store.put("AAAAAA", "meet.json", meetJson("Winter Invite"), 1, nine)
        store.put("BBBBBB", "events/1.json", "{}", 1, nine) // no meet.json yet: not listed
        store.put("CCCCCC", "meet.json", meetJson("Moved", "2026-12-12", "2026-12-12"), 1, nine)
        store.put("CCCCCC", "meet.json", meetJson("Moved", "2026-12-20", "2026-12-20"), 2, nine)
        assertEquals(listOf("Winter Invite"), store.list("2026-12-13").map { it.name })
        assertEquals(setOf("AAAAAA"), store.list("2026-12-12").map { it.code }.toSet(), "a meet whose dates moved isn't listed on its old day")
        assertEquals(listOf("CCCCCC"), store.list("2026-12-20").map { it.code })
        val listed = store.list("2026-12-12").single()
        assertEquals("2026-12-12", listed.startDate)
        assertEquals("2026-12-13", listed.endDate)
        assertTrue(store.list("2026-12-14").isEmpty())
    }

    @Test fun oldMeetsArePurged() = withStore { store, setNow ->
        val lastYear = Instant.parse("2025-12-12T09:00:00Z")
        setNow(lastYear)
        store.put("AAAAAA", "meet.json", meetJson("Last year", "2025-12-12", "2025-12-12"), 1, lastYear)
        store.put("AAAAAA", "events/1.json", "{}", 1, lastYear)
        setNow(nine)
        store.put("BBBBBB", "meet.json", meetJson("This year"), 1, nine)
        assertEquals(1, store.purge(Instant.parse("2026-11-12T00:00:00Z")))
        assertFalse(store.exists("AAAAAA"))
        assertNull(store.get("AAAAAA", "events/1.json"))
        assertTrue(store.exists("BBBBBB"))
        assertTrue(store.list("2025-12-12").isEmpty())
        assertIs<WriteResult.Stored>(store.put("AAAAAA", "events/1.json", "{}", 2, nine).also { assertTrue((it as WriteResult.Stored).meetWasMissing) })
    }
}

class SqliteStoreTest : DocumentStoreContract() {
    override fun <T> withStore(test: (DocumentStore, (Instant) -> Unit) -> T): T = SqliteStore("jdbc:sqlite::memory:").use { test(it) {} }

    @Test fun keepsItsOwnSecret() {
        val file = kotlin.io.path.createTempFile("live", ".db")
        try {
            val first = SqliteStore("jdbc:sqlite:$file").use { it.storedSecret() }
            assertTrue(first.length >= 40)
            assertEquals(first, SqliteStore("jdbc:sqlite:$file").use { it.storedSecret() })
        } finally {
            java.nio.file.Files.deleteIfExists(file)
        }
    }
}

class S3StoreTest : DocumentStoreContract() {
    override fun <T> withStore(test: (DocumentStore, (Instant) -> Unit) -> T): T =
        FakeS3(pageSize = 2).use { s3 -> test(S3Store(s3.client())) { s3.now = it } }

    @Test fun documentsAreObjectsWithTheirVersionAndType() = FakeS3().use { s3 ->
        S3Store(s3.client()).put("K7WQ3P", "index.html", "<html></html>", 3, Instant.EPOCH)
        val obj = s3.objects.getValue("meets/K7WQ3P/index.html")
        assertEquals("3", obj.metadata["onemeet-version"])
        assertEquals("text/html; charset=utf-8", obj.contentType)
    }
}

class CachedStoreTest {
    @Test fun readsAreKeptBrieflyAndWritesSeenAtOnce() = FakeS3().use { s3 ->
        var now = Instant.parse("2026-12-12T09:00:00Z")
        val direct = S3Store(s3.client())
        val cached = CachedStore(direct, clock = { now })
        direct.put("K7WQ3P", "meet.json", "{}", 1, now)
        repeat(5) { assertEquals("{}", cached.get("K7WQ3P", "meet.json")!!.body) }
        val afterReads = s3.requests
        cached.get("K7WQ3P", "meet.json")
        assertEquals(afterReads, s3.requests, "served from memory")

        direct.put("K7WQ3P", "meet.json", "{\"b\":1}", 2, now) // another instance's write
        assertEquals("{}", cached.get("K7WQ3P", "meet.json")!!.body)
        now = now.plusSeconds(3)
        assertEquals("{\"b\":1}", cached.get("K7WQ3P", "meet.json")!!.body, "seen once the copy is old")

        cached.put("K7WQ3P", "meet.json", "{\"c\":1}", 3, now)
        assertEquals("{\"c\":1}", cached.get("K7WQ3P", "meet.json")!!.body, "its own write at once")
    }
}
