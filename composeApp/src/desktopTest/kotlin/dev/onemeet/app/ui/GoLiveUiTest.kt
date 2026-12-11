package dev.onemeet.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import dev.onemeet.app.App
import dev.onemeet.app.RepositoryStore
import dev.onemeet.app.SampleMeet
import dev.onemeet.app.decodeQr
import dev.onemeet.app.qrCodeOf
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.LiveState
import dev.onemeet.app.live.PublishStatus
import dev.onemeet.app.live.combined
import dev.onemeet.data.MeetFile
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class GoLiveUiTest {
    private val at = LocalDateTime(2026, 12, 12, 9, 41, 5)

    @Test fun goLiveOnThisComputersNetwork() = runComposeUiTest {
        var started: LiveSettings? = null
        var live by mutableStateOf<LiveState?>(null)
        var stopped = false
        setContent {
            GoLiveDialog(
                LiveSettings(), live, onChooseFolder = { null },
                onStart = { s -> started = s; live = LiveState(s, listOf("http://192.168.1.20:${s.port}/"), PublishStatus.UpToDate(at)); null },
                onStop = { stopped = true; live = null }, onClose = {},
            )
        }
        onNodeWithTag("Publish to=This computer's network").assertExists()
        onNodeWithTag("Port").performTextClearance()
        onNodeWithTag("Port").performTextInput("80")
        onNodeWithTag("save").performClick()
        onNodeWithText("Use a port from 1024 to 65535").assertExists()
        assertNull(started)

        onNodeWithTag("Port").performTextClearance()
        onNodeWithTag("Port").performTextInput("8081")
        onNodeWithTag("DQ reasons=Shown").performClick()
        onNodeWithTag("save").performClick()
        assertEquals(LiveSettings(LiveDestination.NETWORK, 8081, null, dqReasons = true), started)

        // Now it says where to find it and how it's going.
        onNodeWithTag("liveAddress").assertTextEquals("http://192.168.1.20:8081/")
        onNodeWithTag("liveStatus").assertTextEquals("Up to date (sent 09:41:05)")
        onNodeWithTag("stopLive").performClick()
        assertTrue(stopped)
        onNodeWithTag("Port").assertExists()
    }

    @Test fun aFolderMustBeChosenAndProblemsAreShown() = runComposeUiTest {
        var started: LiveSettings? = null
        setContent {
            GoLiveDialog(
                LiveSettings(), null, onChooseFolder = { "/srv/results" },
                onStart = { s -> started = s; "The folder /srv/results isn't there. Is the drive connected?" }, onStop = {}, onClose = {},
            )
        }
        onNodeWithTag("Publish to=A folder").performClick()
        onNodeWithTag("save").performClick()
        onNodeWithText("Choose a folder").assertExists()
        onNodeWithTag("chooseLiveFolder").performClick()
        onNodeWithTag("liveFolder").assertTextEquals("/srv/results")
        onNodeWithTag("save").performClick()
        assertEquals(LiveSettings(LiveDestination.FOLDER, 8080, "/srv/results"), started)
        onNodeWithTag("formError").assertTextEquals("The folder /srv/results isn't there. Is the drive connected?")
    }

    @Test fun failuresAreShownInRed() = runComposeUiTest {
        setContent {
            GoLiveDialog(
                LiveSettings(), LiveState(LiveSettings(), listOf("http://10.0.0.2:8080/"), PublishStatus.Failing("Network is unreachable", 3, 8.seconds)),
                onChooseFolder = { null }, onStart = { null }, onStop = {}, onClose = {},
            )
        }
        onNodeWithTag("liveStatus").assertTextEquals("Can't publish: Network is unreachable. 3 updates are waiting; trying again in 8 s.")
    }

    @Test fun theAddressHasAQrCodeThatScans() = runComposeUiTest {
        val settings = LiveSettings()
        val wifi = "http://192.168.1.20:8080/"
        val cable = "http://10.0.0.5:8080/"
        setContent { GoLiveDialog(settings, LiveState(settings, listOf(wifi, cable), PublishStatus.UpToDate(at)), { null }, { null }, {}, {}, qrCode = ::qrCodeOf) }
        // What's on screen is what a phone reads.
        assertEquals(wifi, decodeQr(onNodeWithTag("liveQrCode").captureToImage().toAwtImage()))
        onNodeWithTag("QR code for=10.0.0.5:8080").performClick()
        assertEquals(cable, decodeQr(onNodeWithTag("liveQrCode").captureToImage().toAwtImage()))
    }

    @Test fun noQrCodeForAFolder() = runComposeUiTest {
        val settings = LiveSettings(LiveDestination.FOLDER, folder = "/srv/www/live")
        setContent { GoLiveDialog(settings, LiveState(settings, listOf("/srv/www/live"), PublishStatus.UpToDate(at)), { null }, { null }, {}, {}, qrCode = ::qrCodeOf) }
        onNodeWithTag("liveQrCode").assertDoesNotExist()
    }

    @Test fun eachCopyOfAResultsServerShowsHowItsGoing() = runComposeUiTest {
        val internet = LiveSettings(LiveDestination.INTERNET, server = "https://a.live.example.org")
        val servers = listOf(
            "a.live.example.org" to PublishStatus.UpToDate(at),
            "b.live.example.org" to PublishStatus.Failing("The results server at b.live.example.org answered 503", 2, 16.seconds),
        )
        setContent {
            GoLiveDialog(
                internet, LiveState(internet, listOf("https://live.example.org/meets/K7WQ3P/"), combined(servers.map { it.second }), servers),
                onChooseFolder = { null }, onStart = { null }, onStop = {}, onClose = {},
            )
        }
        onNodeWithTag("liveStatus").assertTextEquals("Up to date (sent 09:41:05)")
        onNodeWithTag("liveServer a.live.example.org").assertTextEquals("a.live.example.org: Up to date (sent 09:41:05)")
        onNodeWithTag("liveServer b.live.example.org").assertTextContains("b.live.example.org: Can't publish: The results server at b.live.example.org answered 503.", substring = true)
    }

    @Test fun theRailShowsWhenTheMeetIsLive() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            var status by mutableStateOf<PublishStatus?>(null)
            var opened = 0
            setContent { App(editor, liveStatus = status, onLive = { opened++ }) }
            onNodeWithTag("liveIndicator").assertDoesNotExist()
            status = PublishStatus.UpToDate(at)
            onNodeWithTag("liveIndicator").assertTextContains("Live")
            onNodeWithTag("liveIndicator").performClick()
            assertEquals(1, opened)
            status = PublishStatus.Failing("Timed out", 1, 2.seconds)
            onNodeWithTag("liveIndicator").assertTextContains("Offline")
        }
    }

    @Test fun goLiveOnTheInternet() = runComposeUiTest {
        var started: LiveSettings? = null
        var live by mutableStateOf<LiveState?>(null)
        var newAddresses = 0
        setContent {
            GoLiveDialog(
                LiveSettings(), live, onChooseFolder = { null },
                onStart = { s -> started = s; live = LiveState(s, listOf("https://live.example.org/meets/K7WQ3P/"), PublishStatus.Starting); null },
                onStop = {}, onClose = {},
                onNewAddress = { newAddresses++; "Can't reach the results server at live.example.org. Is this computer on the internet?" },
            )
        }
        onNodeWithTag("Publish to=The internet").performClick()
        onNodeWithTag("save").performClick()
        onNodeWithText("Type the results server's address, like https://live.example.org").assertExists()
        onNodeWithTag("Results server").performTextInput("https://live.example.org/")
        onNodeWithTag("Access key").performTextInput("club-secret")
        onNodeWithTag("save").performClick()
        assertEquals(LiveSettings(LiveDestination.INTERNET, server = "https://live.example.org", accessKey = "club-secret"), started)

        onNodeWithTag("liveAddress").assertTextEquals("https://live.example.org/meets/K7WQ3P/")
        onNodeWithTag("liveStatus").assertTextEquals("Publishing…")
        onNodeWithTag("newLiveAddress").performClick()
        onNodeWithTag("confirm").performClick()
        assertEquals(1, newAddresses)
        onNodeWithTag("formError").assertTextEquals("Can't reach the results server at live.example.org. Is this computer on the internet?")
    }
}
