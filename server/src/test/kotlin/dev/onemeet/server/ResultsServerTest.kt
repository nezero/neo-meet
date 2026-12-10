package dev.onemeet.server

import dev.onemeet.live.CreateMeetRequest
import dev.onemeet.live.LiveApi
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveMeet
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ResultsServerTest {
    private val now = Instant.parse("2026-12-12T09:00:00Z")

    private val secret = "a-test-secret-of-some-length"

    private fun serve(
        config: ServerConfig = ServerConfig(secret, publicUrl = "https://live.example.org"),
        store: DocumentStore = SqliteStore("jdbc:sqlite::memory:"),
        test: suspend ApplicationTestBuilder.(DocumentStore) -> Unit,
    ) {
        store.use {
            testApplication {
                application { resultsServer(store, config, clock = { now }) }
                test(store)
            }
        }
    }

    private suspend fun HttpClient.create(name: String = "Winter Invite", key: String? = null): HttpResponse = post("/meets") {
        key?.let { header(LiveApi.KEY_HEADER, it) }
        setBody(LiveApi.encode(CreateMeetRequest(name, "2026-12-12", "2026-12-13")))
    }

    private suspend fun HttpClient.publish(code: String, token: String, path: String, body: String, version: Long = 1): HttpResponse = put("/meets/$code/$path") {
        header(HttpHeaders.Authorization, "Bearer $token")
        header(LiveApi.VERSION_HEADER, "$version")
        setBody(body)
    }

    private fun meetJson(name: String) = LiveJson.encode(LiveMeet(name = name, startDate = "2026-12-12", endDate = "2026-12-13", course = "SCY", lanes = 8, published = "2026-12-12T09:00:00"))

    @Test fun aMeetIsCreatedPublishedAndRead() = serve {
        val created = LiveApi.created(client.create().also { assertEquals(HttpStatusCode.Created, it.status) }.bodyAsText())
        assertEquals(6, created.code.length)
        assertTrue(MeetCodes.isCode(created.code))
        assertEquals(emptyList(), created.publishTo)
        assertEquals("https://live.example.org/meets/${created.code}/", created.url)
        assertTrue(created.token.length >= 40)

        assertEquals(HttpStatusCode.NoContent, client.publish(created.code, created.token, "meet.json", meetJson("Winter Invite Live")).status)
        assertEquals(HttpStatusCode.NoContent, client.publish(created.code, created.token, "index.html", "<html>viewer</html>").status)
        assertEquals(HttpStatusCode.NoContent, client.publish(created.code, created.token, "events/12F.json", "{\"format\":1}").status)

        val meet = client.get("/meets/${created.code}/meet.json")
        assertEquals(HttpStatusCode.OK, meet.status)
        assertEquals("Winter Invite Live", LiveJson.meet(meet.bodyAsText()).name)
        assertEquals("*", meet.headers[HttpHeaders.AccessControlAllowOrigin])
        assertTrue(meet.headers[HttpHeaders.ContentType]!!.startsWith("application/json"))
        assertEquals("{\"format\":1}", client.get("/meets/${created.code}/events/12F.json").bodyAsText())

        // The spectators' link is the viewer page.
        assertEquals("<html>viewer</html>", client.get("/meets/${created.code}/").bodyAsText())
        val bare = client.config { followRedirects = false }.get("/meets/${created.code}")
        assertEquals(HttpStatusCode.MovedPermanently, bare.status)
        assertEquals("/meets/${created.code}/", bare.headers[HttpHeaders.Location])
    }

    @Test fun unchangedDocumentsArentSentAgain() = serve {
        val created = LiveApi.created(client.create().bodyAsText())
        client.publish(created.code, created.token, "meet.json", meetJson("A"))
        val first = client.get("/meets/${created.code}/meet.json")
        val tag = first.headers[HttpHeaders.ETag]!!
        assertEquals(HttpStatusCode.NotModified, client.get("/meets/${created.code}/meet.json") { header(HttpHeaders.IfNoneMatch, tag) }.status)
        client.publish(created.code, created.token, "meet.json", meetJson("B"), version = 2)
        val second = client.get("/meets/${created.code}/meet.json") { header(HttpHeaders.IfNoneMatch, tag) }
        assertEquals(HttpStatusCode.OK, second.status)
        assertNotEquals(tag, second.headers[HttpHeaders.ETag])
    }

    @Test fun onlyTheMeetsOwnComputerCanPublish() = serve {
        val a = LiveApi.created(client.create().bodyAsText())
        val b = LiveApi.created(client.create("Other").bodyAsText())
        assertEquals(HttpStatusCode.Unauthorized, client.publish(a.code, b.token, "meet.json", "{}").status)
        assertEquals(HttpStatusCode.Unauthorized, client.put("/meets/${a.code}/meet.json") { header(LiveApi.VERSION_HEADER, "1"); setBody("{}") }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.delete("/meets/${a.code}/meet.json").status)
        assertEquals(HttpStatusCode.Unauthorized, client.publish("ZZZZZZ", a.token, "meet.json", "{}").status, "a token is for one meet")
        assertEquals(HttpStatusCode.NotFound, client.get("/meets/ZZZZZZ/meet.json").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/meets/ZZZZZZ").status)
        assertEquals(HttpStatusCode.NotFound, client.publish("not-a-code", a.token, "meet.json", "{}").status)
    }

    @Test fun onlyLiveResultsDocumentsAreAccepted() = serve {
        val m = LiveApi.created(client.create().bodyAsText())
        for (path in listOf("secret.txt", "events/../meet.json", "events/12X.json", "index.htm")) {
            assertEquals(HttpStatusCode.BadRequest, client.publish(m.code, m.token, path, "{}").status, path)
        }
        val noVersion = client.put("/meets/${m.code}/meet.json") { header(HttpHeaders.Authorization, "Bearer ${m.token}"); setBody("{}") }
        assertEquals(HttpStatusCode.BadRequest, noVersion.status)
        assertEquals(HttpStatusCode.PayloadTooLarge, client.publish(m.code, m.token, "teams.json", "x".repeat(MAX_DOCUMENT_BYTES + 1)).status)
    }

    @Test fun anOlderVersionNeverReplacesANewerOne() = serve {
        val m = LiveApi.created(client.create().bodyAsText())
        client.publish(m.code, m.token, "events/1.json", "new", version = 5)
        assertEquals(HttpStatusCode.Conflict, client.publish(m.code, m.token, "events/1.json", "old", version = 4).status)
        assertEquals(HttpStatusCode.NoContent, client.publish(m.code, m.token, "events/1.json", "new", version = 5).status, "a repeat is fine")
        assertEquals("new", client.get("/meets/${m.code}/events/1.json").bodyAsText())
        val delete = client.delete("/meets/${m.code}/events/1.json") { header(HttpHeaders.Authorization, "Bearer ${m.token}"); header(LiveApi.VERSION_HEADER, "6") }
        assertEquals(HttpStatusCode.NoContent, delete.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/meets/${m.code}/events/1.json").status)
    }

    @Test fun meetsCanBeFoundByDay() = serve {
        val live = LiveApi.created(client.create().bodyAsText())
        client.create("Not published yet")
        client.publish(live.code, live.token, "meet.json", meetJson("Winter Invite Live"))
        val today = LiveApi.listings(client.get("/meets?date=2026-12-13").bodyAsText())
        assertEquals(listOf("Winter Invite Live"), today.map { it.name }, "named from its meet.json; unpublished meets aren't listed")
        assertEquals(live.url, today.single().url)
        assertTrue(LiveApi.listings(client.get("/meets?date=2026-12-14").bodyAsText()).isEmpty())
        assertEquals(HttpStatusCode.OK, client.get("/meets").status, "without a date: today's")
        assertEquals(HttpStatusCode.BadRequest, client.get("/meets?date=tomorrow").status)
    }

    @Test fun aServerCanRequireAKeyToCreateMeets() = serve(ServerConfig(secret, createKey = "club-secret")) {
        assertEquals(HttpStatusCode.Forbidden, client.create().status)
        assertEquals(HttpStatusCode.Forbidden, client.create(key = "wrong").status)
        val created = client.create(key = "club-secret")
        assertEquals(HttpStatusCode.Created, created.status)
        assertTrue(LiveApi.created(created.bodyAsText()).url.startsWith("http://localhost/meets/"), "the address comes from the request without a public URL")
    }

    @Test fun badRequestsToCreateAreRefused() = serve {
        assertEquals(HttpStatusCode.BadRequest, client.post("/meets") { setBody("{}") }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/meets") { setBody(LiveApi.encode(CreateMeetRequest(" ", "2026-12-12", "2026-12-12"))) }.status)
        assertEquals(HttpStatusCode.BadRequest, client.post("/meets") { setBody(LiveApi.encode(CreateMeetRequest("Meet", "12/12/2026", "2026-12-12"))) }.status)
    }

    @Test fun theServerSaysWhenItHadNoMeetJson() = serve {
        val m = LiveApi.created(client.create().bodyAsText())
        assertEquals("true", client.publish(m.code, m.token, "events/1.json", "{}").headers[LiveApi.NEW_MEET_HEADER])
        assertEquals("true", client.publish(m.code, m.token, "meet.json", meetJson("A")).headers[LiveApi.NEW_MEET_HEADER])
        assertEquals("false", client.publish(m.code, m.token, "events/1.json", "{}", 2).headers[LiveApi.NEW_MEET_HEADER])
    }

    @Test fun readersGetFreshMeetJsonAndFingerprintedDocuments() = serve {
        val m = LiveApi.created(client.create().bodyAsText())
        client.publish(m.code, m.token, "meet.json", meetJson("A"))
        client.publish(m.code, m.token, "events/1.json", "{\"format\":1}")
        assertEquals("public, max-age=2", client.get("/meets/${m.code}/meet.json").headers[HttpHeaders.CacheControl])
        val event = client.get("/meets/${m.code}/events/1.json?v=0123456789abcdef")
        assertEquals("{\"format\":1}", event.bodyAsText(), "the fingerprint in the query is only for caches")
        assertEquals("public, max-age=5", event.headers[HttpHeaders.CacheControl])
    }

    @Test fun everyCopyOfTheServerAcceptsTheSameMeet() {
        val config = ServerConfig(secret, publicUrl = "https://live.example.org", publishTo = listOf("https://a.live.example.org", "https://b.live.example.org"))
        SqliteStore("jdbc:sqlite::memory:").use { a ->
            FakeS3().use { s3 ->
                val b = S3Store(s3.client())
                testApplication {
                    application { resultsServer(a, config, clock = { now }) }
                    val created = LiveApi.created(client.create().bodyAsText())
                    assertEquals(config.publishTo, created.publishTo)
                    assertEquals(HttpStatusCode.NoContent, client.publish(created.code, created.token, "meet.json", meetJson("A")).status)
                    // The second copy (another provider, its own storage) has never seen the meet.
                    testApplication {
                        application { resultsServer(b, config, clock = { now }) }
                        assertEquals(HttpStatusCode.NoContent, client.publish(created.code, created.token, "meet.json", meetJson("A")).status)
                        assertEquals("A", LiveJson.meet(client.get("/meets/${created.code}/meet.json").bodyAsText()).name)
                        assertEquals(HttpStatusCode.Unauthorized, client.publish(created.code, created.token + "x", "meet.json", "{}").status)
                    }
                }
            }
        }
        // A copy with another secret doesn't.
        serve(ServerConfig("another-secret-entirely")) {
            val other = Tokens(secret).of("K7WQ3P")
            assertEquals(HttpStatusCode.Unauthorized, client.publish("K7WQ3P", other, "meet.json", "{}").status)
        }
    }

    @Test fun aServerOnObjectStorageWorksTheSame() {
        FakeS3().use { s3 ->
            serve(store = CachedStore(S3Store(s3.client()))) {
                val m = LiveApi.created(client.create().bodyAsText())
                assertEquals(HttpStatusCode.NoContent, client.publish(m.code, m.token, "meet.json", meetJson("On R2")).status)
                assertEquals(HttpStatusCode.NoContent, client.publish(m.code, m.token, "index.html", "<html>viewer</html>").status)
                assertEquals("<html>viewer</html>", client.get("/meets/${m.code}/").bodyAsText())
                assertEquals(listOf("On R2"), LiveApi.listings(client.get("/meets?date=2026-12-12").bodyAsText()).map { it.name })
                assertTrue(s3.objects.containsKey("meets/${m.code}/meet.json"))
            }
        }
    }

    @Test fun theFrontPageListsTodaysMeets() = serve {
        val page = client.get("/")
        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue("Live Results" in page.bodyAsText())
    }
}
