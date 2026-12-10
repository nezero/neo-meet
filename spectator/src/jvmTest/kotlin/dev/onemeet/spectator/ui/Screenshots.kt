package dev.onemeet.spectator.ui

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.captureToImage
import dev.onemeet.spectator.InMemorySpectatorStore
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.RecentMeet
import dev.onemeet.spectator.TestMeet
import dev.onemeet.spectator.TestServer
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/**
 * The app at phone size (390×844), for checking the layout headless:
 * `./gradlew :spectator:jvmTest --tests '*Screenshots*' -Pscreenshots=/some/dir`. Does nothing otherwise.
 */
@OptIn(ExperimentalTestApi::class)
class Screenshots {
    private val dir = System.getProperty("onemeet.screenshots")?.let(::File)

    @Test fun capture() {
        val out = dir ?: return
        out.mkdirs()
        TestServer().use { server ->
            val meet = server.create()
            server.publish(meet, TestMeet.docs(swum = true))
            for (dark in listOf(false, true)) {
                val store = InMemorySpectatorStore(recent = listOf(RecentMeet(MeetAddress("https://live.example.org/meets/K7WQ3P/"), "Club Champs 2026")))
                val suffix = if (dark) "-dark" else ""
                runDesktopComposeUiTest(390, 844) {
                    setContent { SpectatorApp(store, server.http, start = MeetAddress.parse(meet.url), dark = dark) }
                    fun shot(name: String) {
                        waitForIdle()
                        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File(out, "spectator-$name$suffix.png"))
                    }
                    fun waitFor(tag: String) = waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
                    waitFor("event 1")
                    shot("events")
                    onNodeWithTag("event 1").performClick()
                    waitFor("result Adams, Ava")
                    shot("event")
                    onNodeWithTag("back").performClick()
                    onNodeWithTag("tab Following").performClick()
                    waitFor("swimmerSearch")
                    onNodeWithTag("swimmerSearch").performTextInput("ada")
                    onNodeWithTag("follow AQ/Adams, Ava").performClick()
                    waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("swim Adams, Ava 1")).fetchSemanticsNodes().isNotEmpty() }
                    shot("following")
                    onNodeWithTag("tab Scores").performClick()
                    waitFor("standing AQ")
                    shot("scores")
                    onNodeWithTag("back").performClick()
                    shot("find")
                }
            }
        }
    }
}
