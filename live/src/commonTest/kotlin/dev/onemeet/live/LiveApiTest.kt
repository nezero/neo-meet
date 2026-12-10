package dev.onemeet.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveApiTest {
    @Test fun onlyLiveResultsDocumentsArePaths() {
        listOf("index.html", "meet.json", "scores.json", "teams.json", "events/1.json", "events/12P.json", "events/12S.json", "events/12F.json", "events/12SO.json")
            .forEach { assertTrue(LiveApi.isDocumentPath(it), it) }
        listOf("", "events/.json", "events/12X.json", "events/1/2.json", "../meet.json", "events/../meet.json", "meet.json.bak", "secret.txt", "events/12345.json")
            .forEach { assertFalse(LiveApi.isDocumentPath(it), it) }
    }

    @Test fun fingerprintsAreShortStableAndDiffer() {
        assertEquals("cbf29ce484222325", LiveJson.fingerprint(""), "the FNV-1a offset basis")
        assertEquals("af63dc4c8601ec8c", LiveJson.fingerprint("a"))
        assertEquals(LiveJson.fingerprint("{\"format\":1}"), LiveJson.fingerprint("{\"format\":1}"))
        assertTrue(LiveJson.fingerprint("{\"format\":1}") != LiveJson.fingerprint("{\"format\":2}"))
        assertEquals(16, LiveJson.fingerprint("ä€😀").length)
    }

    @Test fun messagesRoundTrip() {
        val request = CreateMeetRequest("Winter Invite", "2026-12-12", "2026-12-13")
        assertEquals(request, LiveApi.createRequest(LiveApi.encode(request)))
        val created = CreatedMeet("K7WQ3P", "token", "https://live.example.org/meets/K7WQ3P/", listOf("https://a.example.org", "https://b.example.org"))
        assertEquals(created, LiveApi.created(LiveApi.encode(created)))
        assertEquals(emptyList(), LiveApi.created("""{"code":"K7WQ3P","token":"t","url":"u"}""").publishTo, "older servers send no publishTo")
        val listings = listOf(MeetListing("K7WQ3P", "Winter Invite", "2026-12-12", "2026-12-13", "https://live.example.org/meets/K7WQ3P/", "2026-12-12T09:00:00Z"))
        assertEquals(listings, LiveApi.listings(LiveApi.encode(listings)))
    }
}
