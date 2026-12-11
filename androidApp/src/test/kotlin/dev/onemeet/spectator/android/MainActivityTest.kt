package dev.onemeet.spectator.android

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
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

    private fun hasCamera(yes: Boolean) =
        shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, yes)

    private fun waitForTag(tag: String) = compose.waitUntil(timeoutMillis = 15_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun noCameraNoScanning() {
        hasCamera(false)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForTag("meetAddress")
            compose.onNodeWithTag("scanQr").assertDoesNotExist()
        }
    }

    @Test fun scanningAsksForTheCameraAndSaysWhatToDoWhenRefused() {
        hasCamera(true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForTag("scanQr")
            compose.onNodeWithTag("scanQr").performClick()
            compose.waitForIdle()
            scenario.onActivity { activity ->
                val asked = shadowOf(activity).lastRequestedPermission
                assertEquals(listOf(Manifest.permission.CAMERA), asked.requestedPermissions.toList())
                @Suppress("DEPRECATION") // how the system answers; it reaches the activity-result launcher
                activity.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
            }
            waitForTag("scanMessage")
            compose.onNodeWithTag("scanMessage").assertTextContains("needs the camera", substring = true)
            compose.onNodeWithTag("scanAction").assertTextEquals("Open Settings")

            // Cancel, or the Back gesture, returns to finding a meet.
            compose.onNodeWithTag("cancelScan").performClick()
            waitForTag("meetAddress")
            compose.onNodeWithTag("scanQr").performClick()
            compose.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForTag("meetAddress")
        }
    }

    @Test fun withTheCameraAllowedTheScannerOpensAndCloses() {
        hasCamera(true)
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.CAMERA)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForTag("scanQr")
            compose.onNodeWithTag("scanQr").performClick()
            // Robolectric has no real camera: the preview shows (or a message, if CameraX gives up); closing it unbinds cleanly.
            compose.waitUntil(timeoutMillis = 15_000) {
                compose.onAllNodes(hasTestTag("cameraPreview")).fetchSemanticsNodes().isNotEmpty() || compose.onAllNodes(hasTestTag("scanMessage")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("cancelScan").performClick()
            waitForTag("meetAddress")
        }
    }

    @Test fun linksAreFoundInSharedText() {
        assertEquals("https://live.example.org/meets/K7WQ3P/", MainActivity.meetInText("Follow the meet: https://live.example.org/meets/K7WQ3P/ see you there")?.base)
        assertEquals("http://192.168.1.20:8080/", MainActivity.meetInText("192.168.1.20:8080")?.base)
        assertNull(MainActivity.meetInText("See you at the pool!"))
        assertNull(MainActivity.meetIn(Intent(Intent.ACTION_MAIN)))
    }
}
