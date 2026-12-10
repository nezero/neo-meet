package dev.onemeet.spectator

import dev.onemeet.live.LivePaths
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds

/** Following a meet on a real results server while it's published to. */
class MeetFollowerTest {
    private val server = TestServer()
    private val meet = server.create()
    private val address = MeetAddress.parse(meet.url)!!
    private val http = HttpClient(CIO)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest fun cleanUp() {
        scope.cancel()
        http.close()
        server.close()
    }

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until) {
            if (runCatching(check).getOrDefault(false)) return
            Thread.sleep(20)
        }
        fail("Timed out waiting for $what")
    }

    @Test fun theClientReadsTheMeetAndDocumentsByFingerprint() = runBlocking {
        server.publish(meet, TestMeet.docs(swum = false))
        val client = LiveClient(http, address)
        val first = client.meet()
        assertEquals("Winter Invitational", first.name)
        assertEquals(first, client.meet(), "unchanged: a 304, the same meet")
        val event = client.event(LivePaths.event("1"), first.docs[LivePaths.event("1")])
        assertEquals("Girls 11-12 50 Freestyle", event.title)
        assertEquals(3, event.heats.single().lanes.size)
        assertEquals("Aqua Club", client.teams(LivePaths.TEAMS, null).teams.first().name)
    }

    @Test fun problemsAreSentences() = runBlocking {
        val missing = LiveClient(http, MeetAddress("${server.base}/meets/ZZZZZZ/"))
        assertEquals("This meet isn't live yet, or the address is wrong.", assertFailsWith<LiveUnavailable> { missing.meet() }.message)
        val closed = LiveClient(http, MeetAddress("http://127.0.0.1:${java.net.ServerSocket(0).use { it.localPort }}/"))
        assertTrue(assertFailsWith<LiveUnavailable> { closed.meet() }.message!!.startsWith("Can't reach the results"))
        server.publish(meet, mapOf(LivePaths.MEET to "{\"not\":\"a meet\"}"))
        assertTrue(assertFailsWith<LiveUnavailable> { LiveClient(http, address).meet() }.message!!.startsWith("The results at this address can't be read"))
    }

    @Test fun followingReadsWhatsWantedAndKeepsItUpToDate() {
        server.publish(meet, TestMeet.docs(swum = false))
        val follower = MeetFollower(LiveClient(http, address), scope, interval = 50.milliseconds)
        follower.start()
        waitFor("the meet") { follower.state.value.meet != null }
        assertNull(follower.state.value.event("1"), "nothing read until a screen wants it")
        follower.want(setOf(LivePaths.event("1"), LivePaths.SCORES))
        waitFor("event 1") { follower.state.value.event("1") != null && follower.state.value.scores != null }
        assertEquals(emptyList(), follower.state.value.event("1")!!.results)

        server.publish(meet, TestMeet.docs(swum = true))
        waitFor("the results and scores") { follower.state.value.event("1")?.results?.isNotEmpty() == true && follower.state.value.scores?.tables?.single()?.standings?.isNotEmpty() == true }
        assertEquals("28.45", follower.state.value.event("1")!!.results.single().results.first().result.time)
        assertEquals(2, follower.state.value.scores!!.tables.single().standings.size)
        assertNull(follower.state.value.event("2"), "event 2 isn't wanted")

        // An outage: the problem is shown, what was read stays, and it carries on afterwards.
        server.stop()
        waitFor("the problem") { follower.state.value.problem != null }
        assertNotNull(follower.state.value.event("1"))
        server.start()
        server.publish(meet, TestMeet.docs(swum = true, name = "Winter Invitational (day 2)"))
        waitFor("back") { follower.state.value.problem == null && follower.state.value.meet?.name == "Winter Invitational (day 2)" }
        follower.stop()
    }
}
