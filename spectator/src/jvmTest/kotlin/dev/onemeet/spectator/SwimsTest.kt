package dev.onemeet.spectator

import dev.onemeet.live.LiveJson
import dev.onemeet.live.LivePaths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SwimsTest {
    private fun state(swum: Boolean, read: Set<String>): MeetState {
        val docs = TestMeet.docs(swum)
        val meet = LiveJson.meet(docs.getValue(LivePaths.MEET))
        val loaded = read.associateWith { path ->
            val text = docs.getValue(path)
            Loaded(meet.docs[path], if (path == LivePaths.TEAMS) LiveJson.teams(text) else LiveJson.event(text))
        }
        return MeetState(meet, loaded, loading = false)
    }

    private val ava = setOf(FollowedSwimmer("AQ", "Adams, Ava"))

    @Test fun aFollowedSwimmersHeatsLanesAndResults() {
        assertEquals(setOf(LivePaths.event("1"), LivePaths.event("2")), Swims.paths(state(false, setOf(LivePaths.TEAMS)), ava))
        val before = Swims.followed(state(false, setOf(LivePaths.TEAMS, LivePaths.event("1"))), ava).single()
        assertEquals("Adams, Ava", before.athlete.name)
        assertEquals("Heat 1, lane 4", before.swims[0].heatAndLane)
        assertTrue(before.swims[0].swimmingNow, "event 1 heat 1 is swimming")
        assertNull(before.swims[1].heatAndLane, "event 2 not read yet")

        val after = Swims.followed(state(true, setOf(LivePaths.TEAMS, LivePaths.event("1"), LivePaths.event("2"))), ava).single()
        assertEquals(1, after.swims[0].result!!.place)
        assertEquals("28.45", after.swims[0].result!!.result.time)
        assertTrue(after.swims[1].swimmingNow)
        assertEquals("Heat 1, lane 4", after.swims[1].heatAndLane)
    }

    @Test fun onlySwimmersInThisMeetAndOnTheirTeam() {
        val s = state(false, setOf(LivePaths.TEAMS))
        assertEquals(emptyList(), Swims.followed(s, setOf(FollowedSwimmer("SH", "Adams, Ava"))), "same name, other team")
        assertEquals(emptyList(), Swims.followed(s, setOf(FollowedSwimmer("AQ", "Nobody, Here"))))
        assertEquals(emptyList(), Swims.followed(state(false, emptySet()), ava), "teams not read yet")
    }

    @Test fun storedTextRoundTrips() {
        val recent = listOf(RecentMeet(MeetAddress("https://live.example.org/meets/K7WQ3P/"), "Winter\tInvite"))
        assertEquals(listOf(RecentMeet(MeetAddress("https://live.example.org/meets/K7WQ3P/"), "Winter Invite")), StoreText.recent(StoreText.recent(recent)))
        val followed = setOf(FollowedSwimmer("AQ", "Adams, Ava"), FollowedSwimmer("SH", "Brown, Bea"))
        assertEquals(followed, StoreText.followed(StoreText.followed(followed)))
        assertEquals(emptySet(), StoreText.followed(""))
        val store = InMemorySpectatorStore()
        repeat(12) { store.remember(RecentMeet(MeetAddress("https://x.org/meets/AAAAA$it/"), "M$it")) }
        store.remember(RecentMeet(MeetAddress("https://x.org/meets/AAAAA5/"), "M5"))
        assertEquals(SpectatorStore.MAX_RECENT, store.recent().size)
        assertEquals("M5", store.recent().first().name, "reopened goes to the top, once")
    }
}
