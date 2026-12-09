package dev.onemeet.live

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LiveFormatTest {
    private val meet = LiveMeet(
        name = "Winter Invite", startDate = "2026-12-12", endDate = "2026-12-13", course = "SCY", lanes = 8,
        published = "2026-12-12T09:31:05",
        sessions = listOf(LiveSession(1, "Session 1", "2026-12-12", start = "09:00", events = listOf("1", "2"))),
        events = listOf(LiveEventSummary("1", 1, "Timed Finals", "Girls 11-12 100 Freestyle", status = LiveStatus.SWIMMING, heats = 3, heatsSwum = 1)),
        now = LiveNow("1", 2, "Heat 2"),
    )

    @Test fun documentsRoundTrip() {
        assertEquals(meet, LiveJson.meet(LiveJson.encode(meet)))
        val event = LiveEvent(
            key = "1", number = 1, round = "Timed Finals", title = "Girls 11-12 100 Freestyle", status = LiveStatus.DONE,
            heats = listOf(LiveHeat(1, "Heat 1", swum = true, lanes = listOf(LiveLane(4, LiveSwimmer("Adams, Ava", 12, "AQ"), LiveTime("1:02.34", 6234))))),
            results = listOf(LiveResultGroup(null, listOf(LiveResult(1, LiveSwimmer("Adams, Ava", 12, "AQ"), LiveTime("1:02.34", 6234), points = 9.0)))),
        )
        assertEquals(event, LiveJson.event(LiveJson.encode(event)))
    }

    @Test fun everyDocumentSaysItsFormat() {
        assertTrue(LiveJson.encode(meet).startsWith("{\"format\":$LIVE_FORMAT,"))
        assertTrue(LiveJson.encode(LiveScores()).contains("\"format\":$LIVE_FORMAT"))
        assertTrue(LiveJson.encode(LiveTeams()).contains("\"format\":$LIVE_FORMAT"))
    }

    @Test fun readersIgnoreFieldsAddedLater() {
        val newer = LiveJson.encode(meet).replaceFirst("{", "{\"weather\":\"sunny\",")
        assertEquals(meet, LiveJson.meet(newer))
    }

    @Test fun missingValuesAreLeftOut() {
        // explicitNulls = false keeps documents small: no "now": null, no "estimatedStart": null.
        val text = LiveJson.encode(meet.copy(now = null))
        assertTrue("\"now\"" !in text, text)
        assertTrue("estimatedStart" !in text, text)
    }

    @Test fun eventDocumentsLiveUnderEvents() {
        assertEquals("events/12F.json", LivePaths.event("12F"))
    }
}
