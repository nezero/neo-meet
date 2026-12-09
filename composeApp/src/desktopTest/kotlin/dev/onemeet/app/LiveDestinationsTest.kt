package dev.onemeet.app

import dev.onemeet.app.live.LiveFeed
import dev.onemeet.app.live.LiveUploader
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LivePaths
import kotlinx.datetime.LocalDateTime
import java.io.IOException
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveDestinationsTest {
    private val dir = Files.createTempDirectory("live")
    private var server: LiveServer? = null
    private val http = HttpClient.newHttpClient()

    @AfterTest fun cleanUp() {
        server?.close()
        dir.toFile().deleteRecursively()
    }

    private fun get(path: String, etag: String? = null, method: String = "GET"): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:${server!!.port}$path")).method(method, HttpRequest.BodyPublishers.noBody())
        etag?.let { request.header("If-None-Match", it) }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test fun aFolderGetsTheDocumentsInPlace() {
        val sink = FolderSink(dir)
        sink.write("events/12F.json", "{\"a\":1}")
        sink.write("events/12F.json", "{\"a\":2}")
        sink.write(LivePaths.MEET, "{}")
        assertEquals("{\"a\":2}", dir.resolve("events/12F.json").readText())
        assertEquals(listOf("12F.json"), dir.resolve("events").toFile().list()!!.toList(), "no temporary files left")
        sink.delete("events/12F.json")
        sink.delete("events/12F.json") // already gone: fine
        assertFalse(dir.resolve("events/12F.json").exists())
    }

    @Test fun aMissingFolderIsAnErrorNotCreated() {
        val unplugged = dir.resolve("USB stick")
        val e = assertFailsWith<IOException> { FolderSink(unplugged).write(LivePaths.MEET, "{}") }
        assertTrue("isn't there" in e.message!!)
        assertFalse(unplugged.exists())
    }

    @Test fun documentsStayInTheirFolder() {
        assertFailsWith<IllegalArgumentException> { FolderSink(dir).write("../outside.json", "{}") }
        assertFalse(dir.parent.resolve("outside.json").exists())
    }

    @Test fun theServerServesTheViewerAndDocuments() {
        val live = LiveServer.start(0).also { server = it }
        val session = MeetSession(SampleMeet.create())
        LiveUploader(live).sync(LiveFeed.build(session, LocalDateTime(2026, 12, 12, 9, 0)) + LiveViewer.files)

        val page = get("/")
        assertEquals(200, page.statusCode())
        assertEquals("text/html; charset=utf-8", page.headers().firstValue("Content-Type").get())
        assertTrue("meet.json" in page.body())

        val meet = get("/meet.json")
        assertEquals(200, meet.statusCode())
        assertEquals("application/json; charset=utf-8", meet.headers().firstValue("Content-Type").get())
        assertEquals("*", meet.headers().firstValue("Access-Control-Allow-Origin").get())
        assertEquals("One Meet Winter Invitational", LiveJson.meet(meet.body()).name)
        assertEquals(200, get("/events/1.json").statusCode())

        // Phones ask "has it changed?"; unchanged documents aren't sent again.
        val tag = meet.headers().firstValue("ETag").get()
        assertEquals(304, get("/meet.json", tag).statusCode())
        live.write(LivePaths.MEET, meet.body().replace("Winter", "Spring"))
        assertEquals(200, get("/meet.json", tag).statusCode())

        live.delete(LivePaths.event("1"))
        assertEquals(404, get("/events/1.json").statusCode())
        assertEquals(404, get("/nothing").statusCode())
        assertEquals(405, get("/meet.json", method = "POST").statusCode(), "read only")
    }

    @Test fun theServerSaysWhereToFindIt() {
        val live = LiveServer.start(0).also { server = it }
        assertTrue(live.urls().all { it.startsWith("http://") && it.endsWith(":${live.port}/") })
    }

    @Test fun aTakenPortIsAnError() {
        val live = LiveServer.start(0).also { server = it }
        assertFailsWith<IOException> { LiveServer.start(live.port) }
    }
}
