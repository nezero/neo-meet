package dev.onemeet.app

import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.live.InMemoryLiveSettings
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.PublishStatus
import dev.onemeet.data.MeetFile
import dev.onemeet.live.LiveJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Going live for real: a meet file, its editor, the web server or a folder, and edits arriving. */
private const val MEET = "/meets/Winter.onemeet"

class LiveControlTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))
    private val store = InMemoryLiveSettings()
    private val live = LiveControl(store, scope)
    private val dir = Files.createTempDirectory("live")
    private val http = HttpClient.newHttpClient()

    @AfterTest fun cleanUp() {
        live.stop()
        scope.cancel()
        file.close()
        dir.toFile().deleteRecursively()
    }

    private fun freePort() = ServerSocket(0).use { it.localPort }

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until) {
            if (runCatching(check).getOrDefault(false)) return
            Thread.sleep(50)
        }
        fail("Timed out waiting for $what")
    }

    private fun get(url: String) = http.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString())

    @Test fun phonesSeeTheMeetAndItsChanges() {
        val port = freePort()
        assertNull(live.start(LiveSettings(LiveDestination.NETWORK, port), editor, MEET))
        assertEquals(port, store.load().port, "the choice is remembered")
        val state = assertNotNull(live.state)
        assertTrue(state.where.all { it.endsWith(":$port/") })
        val base = "http://127.0.0.1:$port/"
        waitFor("the first publish") { get(base + "meet.json").statusCode() == 200 }
        assertTrue("meet.json" in get(base).body(), "the viewer page")
        assertIs<PublishStatus.UpToDate>(live.state!!.status)

        assertNull(editor.saveMeet(editor.session.meet.copy(name = "Winter Invite Live")))
        waitFor("the change") { LiveJson.meet(get(base + "meet.json").body()).name == "Winter Invite Live" }

        // Opening another meet stops it.
        live.follow(MeetEditor(RepositoryStore(file.repository)))
        assertNull(live.state)
        assertTrue(runCatching { get(base + "meet.json") }.isFailure, "the server is closed")
    }

    @Test fun aFolderGetsTheViewerAndDocuments() {
        assertNull(live.start(LiveSettings(LiveDestination.FOLDER, folder = dir.toString(), dqReasons = true), editor, MEET))
        waitFor("the first publish") { dir.resolve("meet.json").exists() }
        assertTrue(dir.resolve("index.html").exists())
        assertTrue(dir.resolve("events/1.json").exists())
        assertEquals(listOf(dir.toString()), live.state!!.where)
        assertTrue("Winter" in dir.resolve("meet.json").readText())
    }

    @Test fun problemsStartingAreExplained() {
        ServerSocket(0).use { taken ->
            val message = live.start(LiveSettings(LiveDestination.NETWORK, taken.localPort), editor, MEET)
            assertEquals("Port ${taken.localPort} is already in use by another program. Try another port, such as 8080.", message)
        }
        val gone = dir.resolve("USB stick")
        assertEquals("The folder $gone isn't there. Is the drive connected?", live.start(LiveSettings(LiveDestination.FOLDER, folder = gone.toString()), editor, MEET))
        assertNull(live.state)
        assertEquals(LiveSettings(), store.load(), "a failed start isn't remembered")
    }

    @Test fun choicesAreRememberedOnThisComputer() {
        val node = java.util.prefs.Preferences.userRoot().node("dev/onemeet/test-live-${System.nanoTime()}")
        try {
            val prefs = PreferencesLiveSettings(node)
            assertEquals(LiveSettings(), prefs.load())
            val chosen = LiveSettings(LiveDestination.FOLDER, 9090, "/srv/results", dqReasons = true)
            prefs.save(chosen)
            assertEquals(chosen, PreferencesLiveSettings(node).load())
            node.putInt("port", 80) // not a usable port: the default instead
            assertEquals(LiveSettings.DEFAULT_PORT, PreferencesLiveSettings(node).load().port)
        } finally {
            node.removeNode()
        }
    }

    @Test fun eachMeetKeepsItsResultsServerAddress() {
        val root = java.util.prefs.Preferences.userRoot().node("dev/onemeet/test-live-meets-${System.nanoTime()}")
        try {
            val prefs = PreferencesLiveRegistrations(root)
            assertNull(prefs.get("/a.onemeet", "https://live.example.org"))
            val reg = dev.onemeet.app.live.LiveRegistration("K7WQ3P", "secret-token", "https://live.example.org/meets/K7WQ3P/")
            prefs.save("/a.onemeet", "https://live.example.org", reg)
            assertEquals(reg, PreferencesLiveRegistrations(root).get("/a.onemeet", "https://live.example.org"))
            val mirrored = reg.copy(publishTo = listOf("https://a.live.example.org", "https://b.live.example.org"))
            prefs.save("/a.onemeet", "https://live.example.org", mirrored)
            assertEquals(mirrored, PreferencesLiveRegistrations(root).get("/a.onemeet", "https://live.example.org"))
            assertNull(prefs.get("/b.onemeet", "https://live.example.org"), "another meet")
            assertNull(prefs.get("/a.onemeet", "https://other.example.org"), "another server")
            prefs.forget("/a.onemeet", "https://live.example.org")
            assertNull(prefs.get("/a.onemeet", "https://live.example.org"))
        } finally {
            root.removeNode()
        }
    }
}
