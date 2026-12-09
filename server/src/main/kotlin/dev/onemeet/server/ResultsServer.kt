package dev.onemeet.server

import dev.onemeet.live.CreatedMeet
import dev.onemeet.live.LiveApi
import dev.onemeet.live.LiveChange
import dev.onemeet.live.MeetListing
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** How the server is set up (from the environment in [main]). */
data class ServerConfig(
    /** The address spectators use, e.g. `https://live.example.org`; `null` = taken from each request. */
    val publicUrl: String? = null,
    /** When set, creating a meet needs this key ([LiveApi.KEY_HEADER]), so only your own clubs can. */
    val createKey: String? = null,
    /** Meets not updated for this many days are deleted. */
    val keepDays: Long = 30,
)

/** Who's listening for each meet's changes. In memory: one server instance (several need a shared message bus). */
class Changes {
    private val flows = ConcurrentHashMap<String, MutableSharedFlow<LiveChange>>()

    fun of(code: String): SharedFlow<LiveChange> =
        flows.computeIfAbsent(code) { MutableSharedFlow(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST) }

    fun announce(code: String, change: LiveChange) {
        flows[code]?.tryEmit(change)
    }
}

/** The largest document accepted. An event of a big meet is a few KB; teams.json for 2,000 swimmers a few hundred. */
const val MAX_DOCUMENT_BYTES = 2_000_000

/** The results server's routes (see [LiveApi] for the API). */
fun Application.resultsServer(store: LiveStore, config: ServerConfig = ServerConfig(), changes: Changes = Changes(), clock: () -> Instant = Instant::now) {
    install(SSE)

    fun ApplicationCall.base(): String = config.publicUrl?.trimEnd('/') ?: run {
        val o = request.origin
        val default = (o.scheme == "http" && o.serverPort == 80) || (o.scheme == "https" && o.serverPort == 443)
        "${o.scheme}://${o.serverHost}" + if (default) "" else ":${o.serverPort}"
    }

    fun ApplicationCall.meetUrl(code: String) = "${base()}/meets/$code/"

    /** The meet code and document path of a `/meets/{code}/{path...}` request, or a reply already sent. */
    suspend fun RoutingContext.document(): Pair<String, String>? {
        val code = call.parameters["code"].orEmpty()
        val path = call.parameters.getAll("path").orEmpty().joinToString("/")
        if (store.meet(code) == null) {
            call.respond(HttpStatusCode.NotFound)
            return null
        }
        return code to path
    }

    /** Checks the publishing token; replies 401 if it's wrong. */
    suspend fun RoutingContext.authorized(code: String): Boolean {
        val token = call.request.header(HttpHeaders.Authorization)?.removePrefix("Bearer ")?.trim()
        if (token.isNullOrEmpty() || !store.canPublish(code, token)) {
            call.respondText("This computer can't publish to meet $code.", status = HttpStatusCode.Unauthorized)
            return false
        }
        return true
    }

    routing {
        get("/health") { call.respondText("ok") }

        // A plain list of today's meets, for spectators who don't have a link.
        get("/") {
            val today = LocalDate.now(ZoneOffset.UTC)
            val meets = (store.list(today.minusDays(1).toString()) + store.list(today.toString()) + store.list(today.plusDays(1).toString())).distinctBy { it.code }
            call.respondText(landingPage(meets.map { it to call.meetUrl(it.code) }), ContentType.Text.Html.withParameter("charset", "utf-8"))
        }

        post("/meets") {
            if (config.createKey != null && call.request.header(LiveApi.KEY_HEADER) != config.createKey) {
                call.respondText("This results server needs an access key to publish a new meet.", status = HttpStatusCode.Forbidden)
                return@post
            }
            val request = runCatching { LiveApi.createRequest(call.receiveText()) }.getOrNull()
            if (request == null || request.name.isBlank() || request.name.length > 200 || !isDate(request.startDate) || !isDate(request.endDate)) {
                call.respondText("Send a meet name, start date and end date.", status = HttpStatusCode.BadRequest)
                return@post
            }
            val (code, token) = store.create(request.name.trim(), request.startDate, request.endDate, clock())
            call.respondText(LiveApi.encode(CreatedMeet(code, token, call.meetUrl(code))), ContentType.Application.Json, HttpStatusCode.Created)
        }

        get("/meets") {
            val date = call.request.queryParameters["date"]
            if (date != null && !isDate(date)) {
                call.respondText("Dates look like 2026-12-12.", status = HttpStatusCode.BadRequest)
                return@get
            }
            val listings = store.list(date).map { MeetListing(it.code, it.name, it.startDate, it.endDate, call.meetUrl(it.code), it.updated.toString()) }
            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
            call.response.header(HttpHeaders.CacheControl, "public, max-age=30")
            call.respondText(LiveApi.encode(listings), ContentType.Application.Json)
        }

        sse("/meets/{code}/changes") {
            val code = call.parameters["code"].orEmpty()
            if (store.meet(code) == null) return@sse
            heartbeat { period = 20.seconds } // keeps proxies and phones from dropping a quiet connection
            changes.of(code).collect { send(ServerSentEvent(LiveApi.encode(it), event = LiveApi.CHANGED_EVENT)) }
        }

        get("/meets/{code}/{path...}") {
            val (code, path) = document() ?: return@get
            if (path.isEmpty() && !call.request.path().endsWith("/")) {
                // The viewer reads its documents relative to its own address, which must end in "/".
                call.respondRedirect("/meets/$code/", permanent = true)
                return@get
            }
            val doc = store.get(code, path.ifEmpty { "index.html" })
            if (doc == null) {
                call.respond(HttpStatusCode.NotFound)
                return@get
            }
            call.response.header(HttpHeaders.AccessControlAllowOrigin, "*")
            // Short enough to stay live, long enough for a cache in front to absorb a crowd.
            call.response.header(HttpHeaders.CacheControl, "public, max-age=5")
            call.response.header(HttpHeaders.ETag, doc.etag)
            if (call.request.header(HttpHeaders.IfNoneMatch) == doc.etag) {
                call.respond(HttpStatusCode.NotModified)
                return@get
            }
            val type = if (path.isEmpty() || path.endsWith(".html")) ContentType.Text.Html else ContentType.Application.Json
            call.respondText(doc.body, type.withParameter("charset", "utf-8"))
        }

        put("/meets/{code}/{path...}") {
            val (code, path) = document() ?: return@put
            if (!authorized(code)) return@put
            if (!LiveApi.isDocumentPath(path)) {
                call.respondText("Not a live results document: $path", status = HttpStatusCode.BadRequest)
                return@put
            }
            val version = call.request.header(LiveApi.VERSION_HEADER)?.toLongOrNull()
            if (version == null) {
                call.respondText("Send the document's version in ${LiveApi.VERSION_HEADER}.", status = HttpStatusCode.BadRequest)
                return@put
            }
            if ((call.request.header(HttpHeaders.ContentLength)?.toLongOrNull() ?: 0) > MAX_DOCUMENT_BYTES) {
                call.respond(HttpStatusCode.PayloadTooLarge)
                return@put
            }
            val body = call.receiveText()
            if (body.length > MAX_DOCUMENT_BYTES) {
                call.respond(HttpStatusCode.PayloadTooLarge)
                return@put
            }
            when (val result = store.put(code, path, body, version, clock())) {
                is WriteResult.Stored -> {
                    changes.announce(code, LiveChange(path, version))
                    call.respond(HttpStatusCode.NoContent)
                }
                is WriteResult.Stale -> call.respondText("A newer version (${result.stored}) is already published.", status = HttpStatusCode.Conflict)
            }
        }

        delete("/meets/{code}/{path...}") {
            val (code, path) = document() ?: return@delete
            if (!authorized(code)) return@delete
            val version = call.request.header(LiveApi.VERSION_HEADER)?.toLongOrNull() ?: Long.MAX_VALUE
            if (store.delete(code, path, version, clock())) {
                changes.announce(code, LiveChange(path, version, deleted = true))
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respond(HttpStatusCode.Conflict)
            }
        }
    }

    // Old meets go, so the server doesn't keep swimmers' names for ever.
    launch {
        while (true) {
            runCatching { store.purge(clock().minus(config.keepDays, ChronoUnit.DAYS)) }
            delay(6.hours)
        }
    }
}

private fun isDate(text: String) = runCatching { LocalDate.parse(text) }.isSuccess

private fun esc(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun landingPage(meets: List<Pair<StoredMeet, String>>): String = buildString {
    append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
    append("<title>Live Results</title><style>body{font:16px/1.5 system-ui,sans-serif;margin:0 auto;max-width:640px;padding:16px}")
    append("a{display:block;padding:12px 0;border-top:1px solid #ccc8;color:inherit}small{color:#888}@media(prefers-color-scheme:dark){body{background:#121417;color:#e9ebef}}</style></head><body>")
    append("<h1>Live Results</h1>")
    if (meets.isEmpty()) append("<p>No meets are live today. Ask the meet for its results link.</p>")
    meets.forEach { (m, url) ->
        val days = if (m.startDate == m.endDate) m.startDate else "${m.startDate} – ${m.endDate}"
        append("<a href=\"${esc(url)}\">${esc(m.name)}<br><small>${esc(days)}</small></a>")
    }
    append("</body></html>")
}
