package dev.onemeet.spectator.android

import android.content.Intent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import dev.onemeet.live.CreateMeetRequest
import dev.onemeet.live.LiveApi
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LivePaths
import dev.onemeet.server.ServerConfig
import dev.onemeet.server.SqliteStore
import dev.onemeet.server.Tokens
import dev.onemeet.server.resultsServer
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Android app's own parts: the activity, sharing a link to it, and the Back gesture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val secret = "a-test-secret-of-some-length"
    private val store = SqliteStore("jdbc:sqlite::memory:")
    private val port = ServerSocket(0).use { it.localPort }
    private val server: EmbeddedServer<*, *> = embeddedServer(CIO, port = port, host = "127.0.0.1") { resultsServer(store, ServerConfig(secret)) }.start(wait = false)

    @After fun cleanUp() {
        server.stop(0, 0)
        store.close()
    }

    /** Publishes a one-event meet; returns its link. */
    private fun publishMeet(): String {
        val http = HttpClient.newHttpClient()
        fun send(request: HttpRequest.Builder) = http.send(request.build(), HttpResponse.BodyHandlers.ofString())
        val created = LiveApi.created(
            send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port/meets")).POST(HttpRequest.BodyPublishers.ofString(LiveApi.encode(CreateMeetRequest("Pool Party Invite", "2026-12-12", "2026-12-12"))))).body(),
        )
        val meet = LiveJson.encode(LiveMeet(name = "Pool Party Invite", startDate = "2026-12-12", endDate = "2026-12-12", course = "SCY", lanes = 6, published = "2026-12-12T09:00:00"))
        send(
            HttpRequest.newBuilder(URI("http://127.0.0.1:$port/meets/${created.code}/${LivePaths.MEET}"))
                .header("Authorization", "Bearer ${Tokens(secret).of(created.code)}").header(LiveApi.VERSION_HEADER, "1")
                .PUT(HttpRequest.BodyPublishers.ofString(meet)),
        )
        return created.url
    }

    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun startsOnFindingAMeet() {
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Follow a swim meet as it happens")
        }
    }

    @Test fun aSharedLinkOpensTheMeetAndBackLeavesIt() {
        val link = publishMeet()
        val share = Intent(Intent.ACTION_SEND).setClassName("dev.onemeet.live", MainActivity::class.java.name)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Follow our meet live: $link")
        ActivityScenario.launch<MainActivity>(share).use { scenario ->
            waitFor("Pool Party Invite")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodes(hasTestTag("meetAddress")).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodes(hasText("Pool Party Invite")).fetchSemanticsNodes().isNotEmpty(), "now in Recent")
        }
    }

    @Test fun linksAreFoundInSharedText() {
        assertEquals("https://live.example.org/meets/K7WQ3P/", MainActivity.meetInText("Follow the meet: https://live.example.org/meets/K7WQ3P/ see you there")?.base)
        assertEquals("http://192.168.1.20:8080/", MainActivity.meetInText("192.168.1.20:8080")?.base)
        assertNull(MainActivity.meetInText("See you at the pool!"))
        assertNull(MainActivity.meetIn(Intent(Intent.ACTION_MAIN)))
    }
}
