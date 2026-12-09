package dev.onemeet.app

import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.live.InMemoryLiveRegistrations
import dev.onemeet.app.live.InMemoryLiveSettings
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LiveRegistration
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.PublishStatus
import dev.onemeet.data.MeetFile
import dev.onemeet.live.LiveJson
import dev.onemeet.server.LiveStore
import dev.onemeet.server.ServerConfig
import dev.onemeet.server.resultsServer
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.IOException
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Going live on the internet for real: a meet file → One Meet's publisher → a running results server → a reader. */
class LiveInternetTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))
    private val registrations = InMemoryLiveRegistrations()
    private val live = LiveControl(InMemoryLiveSettings(), scope, registrations = registrations)
    private val store = LiveStore("jdbc:sqlite::memory:")
    private var server: EmbeddedServer<*, *>? = null
    private val http = HttpClient.newHttpClient()

    @AfterTest fun cleanUp() {
        live.stop()
        scope.cancel()
        server?.stop(0, 0)
        store.close()
        file.close()
    }

    /** Starts the results server on a free port; returns its address. */
    private fun startServer(config: ServerConfig = ServerConfig()): String {
        val port = ServerSocket(0).use { it.localPort }
        server = embeddedServer(CIO, port = port, host = "127.0.0.1") { resultsServer(store, config) }.start(wait = false)
        return "http://127.0.0.1:$port"
    }

    private fun get(url: String) = http.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofString())

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < until) {
            if (runCatching(check).getOrDefault(false)) return
            Thread.sleep(50)
        }
        fail("Timed out waiting for $what (status: ${live.state?.status})")
    }

    private fun internet(server: String, key: String? = null) = LiveSettings(LiveDestination.INTERNET, server = server, accessKey = key)

    @Test fun spectatorsAnywhereSeeTheMeetAndItsChanges() {
        val server = startServer()
        assertNull(live.start(internet(server), editor, "/meets/Winter.onemeet"))
        val url = live.state!!.where.single()
        assertTrue(url.startsWith("$server/meets/") && url.endsWith("/"), url)
        waitFor("the first publish") { get(url + "meet.json").statusCode() == 200 }
        assertTrue("meet.json" in get(url).body(), "the viewer page is the spectators' link")
        assertTrue(get(url + "events/1.json").statusCode() == 200)
        waitFor("up to date") { live.state!!.status is PublishStatus.UpToDate }

        assertNull(editor.saveMeet(editor.session.meet.copy(name = "Winter Invite Live")))
        waitFor("the change") { LiveJson.meet(get(url + "meet.json").body()).name == "Winter Invite Live" }
        assertEquals(listOf("Winter Invite Live"), store.list("2026-12-12").map { it.name }, "the server lists it under its new name")

        // Going live again later keeps the address.
        live.stop()
        assertNull(live.start(internet(server), editor, "/meets/Winter.onemeet"))
        assertEquals(url, live.state!!.where.single())

        // A new address when asked.
        assertNull(live.newAddress())
        val second = live.state!!.where.single()
        assertNotEquals(url, second)
        waitFor("the new address") { get(second + "meet.json").statusCode() == 200 }
    }

    @Test fun aServerWithAnAccessKey() {
        val server = startServer(ServerConfig(createKey = "club-secret"))
        assertEquals("The results server needs an access key. Ask whoever runs it.", live.start(internet(server), editor, "/m.onemeet"))
        assertEquals("The results server didn't accept the access key.", live.start(internet(server, "nope"), editor, "/m.onemeet"))
        assertNull(live.state)
        assertNull(live.start(internet(server, "club-secret"), editor, "/m.onemeet"))
        assertNotNull(live.state)
    }

    @Test fun anUnreachableServerIsExplained() {
        val closed = ServerSocket(0).use { it.localPort }
        val message = live.start(internet("http://127.0.0.1:$closed"), editor, "/m.onemeet")!!
        assertTrue(message.startsWith("Can't reach the results server at 127.0.0.1"), message)
    }

    @Test fun aMeetTheServerDeletedSaysToChooseANewAddress() {
        val server = startServer()
        assertNull(live.start(internet(server), editor, "/m.onemeet"))
        waitFor("the first publish") { live.state!!.status is PublishStatus.UpToDate }
        store.purge(Instant.now().plusSeconds(60)) // the server cleared it out
        assertNull(editor.saveMeet(editor.session.meet.copy(name = "Changed")))
        waitFor("the failure") { live.state!!.status is PublishStatus.Failing }
        val failing = live.state!!.status as PublishStatus.Failing
        assertTrue(failing.reason.startsWith("The results server no longer has this meet"), failing.reason)
        assertNull(live.newAddress())
        waitFor("publishing again") { live.state!!.status is PublishStatus.UpToDate }
    }

    @Test fun versionsOnlyGoUpAndANewerCopyOnTheServerIsntAnError() {
        val server = startServer()
        val (code, token) = store.create("M", "2026-12-12", "2026-12-12", Instant.now())
        val registration = LiveRegistration(code, token, "$server/meets/$code/")
        val sink = HttpSink(registration, clock = { 1000L }) // a stuck clock still gives rising versions
        sink.write("events/1.json", "first")
        sink.write("events/1.json", "second")
        assertEquals(1001L, store.get(code, "events/1.json")!!.version)
        // Another computer published a newer copy: this one's older write is simply dropped.
        HttpSink(registration, clock = { 5000L }).write("events/1.json", "from elsewhere")
        sink.write("events/1.json", "late")
        assertEquals("from elsewhere", store.get(code, "events/1.json")!!.body)
        assertFailsWith<IOException> { HttpSink(registration.copy(token = "wrong")).write("meet.json", "{}") }

    }
}
