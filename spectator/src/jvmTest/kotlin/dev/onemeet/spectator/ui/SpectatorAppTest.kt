package dev.onemeet.spectator.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import dev.onemeet.spectator.FollowedSwimmer
import dev.onemeet.spectator.InMemorySpectatorStore
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.TestMeet
import dev.onemeet.spectator.TestServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalTestApi::class)
class SpectatorAppTest {
    private val server = TestServer()
    private val meet = server.create()
    private val store = InMemorySpectatorStore()

    @AfterTest fun cleanUp() = server.close()

    private fun ComposeUiTest.waitForTag(tag: String) = waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitForText(text: String) = waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun findAMeetByItsLinkAndFollowItAsItRuns() = runComposeUiTest {
        server.publish(meet, TestMeet.docs(swum = false))
        setContent { SpectatorApp(store, server.http, interval = 100.milliseconds) }

        onNodeWithTag("openMeet").performClick()
        onNodeWithTag("findProblem", useUnmergedTree = true).assertTextContains("Type the meet's link", substring = true)
        onNodeWithTag("meetAddress").performTextInput(meet.url.removePrefix("http://") + "#/event/1")
        onNodeWithTag("openMeet").performClick()

        waitForText("Winter Invitational")
        waitForTag("event 1")
        onNodeWithTag("nowSwimming").assertTextContains("Event 1 Girls 11-12 50 Freestyle", substring = true)
        onNodeWithTag("event 2").assertTextContains("Seeded · about 09:12", substring = true)

        onNodeWithTag("event 1").performClick()
        waitForText("Chen, Cat (12)")
        onNodeWithTag("heat 1").assertTextContains("Heat 1 · swimming now")

        // Results arrive while the event is open.
        server.publish(meet, TestMeet.docs(swum = true))
        waitForTag("result Adams, Ava")
        onNodeWithTag("result Adams, Ava").assertTextContains("28.45", substring = true)
        onNodeWithTag("result Adams, Ava").assertTextContains("New Meet record (was 28.90)", substring = true)

        onNodeWithTag("back").performClick()
        onNodeWithTag("tab Scores").performClick()
        waitForTag("standing AQ")
        onNodeWithTag("standing AQ").assertTextContains("9", substring = true)

        onNodeWithTag("back").performClick()
        waitForTag("recent Winter Invitational")
    }

    /** Stands in for the phone's camera: "scans" whatever [scanned] holds when tapped. */
    private class FakeScanner {
        var scanned = ""
        val scanner: QrScanner = { onResult, onCancel ->
            Column {
                Button({ onResult(scanned) }, Modifier.testTag("fakeScan")) { Text("Scan") }
                Button(onCancel, Modifier.testTag("fakeCancel")) { Text("Cancel") }
            }
        }
    }

    @Test fun scanAMeetsQrCode() = runComposeUiTest {
        server.publish(meet, TestMeet.docs(swum = false))
        val camera = FakeScanner()
        setContent { SpectatorApp(store, server.http, interval = 100.milliseconds, scanner = camera.scanner) }

        // Cancelling comes back to the start.
        onNodeWithTag("scanQr").performClick()
        onNodeWithTag("fakeCancel").performClick()
        onNodeWithTag("meetAddress").assertExists()

        // A QR code that isn't a meet's link says so.
        camera.scanned = "WIFI:S:PoolGuest;T:WPA;P:lanes8;;"
        onNodeWithTag("scanQr").performClick()
        onNodeWithTag("fakeScan").performClick()
        onNodeWithTag("scanProblem").assertTextContains("That QR code isn't a meet's link (it says \"WIFI:S:PoolGuest", substring = true)

        // The meet's QR code (the address One Meet shows) opens it.
        camera.scanned = meet.url
        onNodeWithTag("scanQr").performClick()
        onNodeWithTag("fakeScan").performClick()
        waitForText("Winter Invitational")
        onNodeWithTag("scanProblem").assertDoesNotExist()
    }

    @Test fun noCameraNoScanButton() = runComposeUiTest {
        setContent { SpectatorApp(store, server.http) }
        onNodeWithTag("meetAddress").assertExists()
        onNodeWithTag("scanQr").assertDoesNotExist()
    }

    @Test fun followASwimmer() = runComposeUiTest {
        server.publish(meet, TestMeet.docs(swum = true))
        setContent { SpectatorApp(store, server.http, start = MeetAddress.parse(meet.url), interval = 100.milliseconds) }
        waitForTag("tab Following")
        onNodeWithTag("tab Following").performClick()
        waitForTag("swimmerSearch")
        onNodeWithTag("swimmerSearch").performTextInput("adams")
        onNodeWithTag("follow AQ/Adams, Ava").performClick()
        assertEquals(setOf(FollowedSwimmer("AQ", "Adams, Ava")), store.followed())

        waitForText("1st place · 28.45")
        onNodeWithTag("swim Adams, Ava 2").assertTextContains("Swimming now · Heat 1, lane 4", substring = true)
        onNodeWithTag("swim Adams, Ava 2").performClick()
        waitForText("Girls 11-12 100 Backstroke")
    }

    @Test fun aMeetThatCantBeReachedSaysSo() = runComposeUiTest {
        server.publish(meet, TestMeet.docs(swum = false))
        setContent { SpectatorApp(store, server.http, start = MeetAddress.parse(meet.url), interval = 100.milliseconds) }
        waitForTag("event 1")
        server.stop()
        waitForTag("problem")
        onNodeWithTag("problem").assertTextContains("Can't reach the results", substring = true)
        onNodeWithTag("event 1").assertExists() // what was read stays
        server.start()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("problem")).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun meetCodesAndTodaysMeetsComeFromTheDefaultServer() = runComposeUiTest {
        server.publish(meet, TestMeet.docs(swum = false))
        setContent { SpectatorApp(store, server.http, defaultServer = server.base, interval = 100.milliseconds) }
        onNodeWithText("Meet link or code").assertExists()
        // The listing is for today; the test meet is in December 2026, so it may not be listed today.
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("No meets are live today.") or hasTestTag("today Winter Invitational")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("meetAddress").performTextInput(meet.code.lowercase())
        onNodeWithTag("openMeet").performClick()
        waitForText("Winter Invitational")
    }
}
