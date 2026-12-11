package dev.onemeet.spectator

import dev.onemeet.live.CreateMeetRequest
import dev.onemeet.live.CreatedMeet
import dev.onemeet.live.LiveApi
import dev.onemeet.live.LiveAthlete
import dev.onemeet.live.LiveEvent
import dev.onemeet.live.LiveEventSummary
import dev.onemeet.live.LiveHeat
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveLane
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LiveNow
import dev.onemeet.live.LivePaths
import dev.onemeet.live.LiveResult
import dev.onemeet.live.LiveResultGroup
import dev.onemeet.live.LiveScoreTable
import dev.onemeet.live.LiveScores
import dev.onemeet.live.LiveSession
import dev.onemeet.live.LiveStanding
import dev.onemeet.live.LiveStatus
import dev.onemeet.live.LiveSwimmer
import dev.onemeet.live.LiveTeam
import dev.onemeet.live.LiveTeams
import dev.onemeet.live.LiveTime
import dev.onemeet.server.ServerConfig
import dev.onemeet.server.SqliteStore
import dev.onemeet.server.resultsServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import io.ktor.server.cio.CIO as ServerCIO

/** A small published meet: two events (one swum), scores and teams, as One Meet would publish it. */
object TestMeet {
    private val ava = LiveSwimmer("Adams, Ava", 12, "AQ", "Aqua Club", "29.10")
    private val bea = LiveSwimmer("Brown, Bea", 11, "SH", "Sharks", "30.02")
    private val cat = LiveSwimmer("Chen, Cat", 12, "AQ", "Aqua Club", "NT")

    fun event1(swum: Boolean) = LiveEvent(
        key = "1", number = 1, round = "Timed Finals", title = "Girls 11-12 50 Freestyle", status = if (swum) LiveStatus.DONE else LiveStatus.SEEDED,
        heats = listOf(
            LiveHeat(
                1, "Heat 1", swum,
                listOf(
                    LiveLane(3, cat, if (swum) LiveTime("31.50", 3150) else null),
                    LiveLane(4, ava, if (swum) LiveTime("28.45", 2845) else null),
                    LiveLane(5, bea, if (swum) LiveTime("29.99", 2999) else null),
                ),
            ),
        ),
        results = if (swum) listOf(
            LiveResultGroup(
                results = listOf(
                    LiveResult(1, ava, LiveTime("28.45", 2845), records = listOf("New Meet record (was 28.90)"), points = 6.0),
                    LiveResult(2, bea, LiveTime("29.99", 2999), points = 4.0),
                    LiveResult(3, cat, LiveTime("31.50", 3150), points = 3.0),
                ),
            ),
        ) else emptyList(),
    )

    val event2 = LiveEvent(
        key = "2", number = 2, round = "Timed Finals", title = "Girls 11-12 100 Backstroke", status = LiveStatus.SEEDED, estimatedStart = "09:12",
        heats = listOf(LiveHeat(1, "Heat 1", false, listOf(LiveLane(2, bea.copy(seed = "1:12.40")), LiveLane(4, ava.copy(seed = "1:08.15"))))),
    )

    val teams = LiveTeams(
        teams = listOf(
            LiveTeam("AQ", "Aqua Club", listOf(LiveAthlete("Adams, Ava", 12, "F", listOf("1", "2")), LiveAthlete("Chen, Cat", 12, "F", listOf("1")))),
            LiveTeam("SH", "Sharks", listOf(LiveAthlete("Brown, Bea", 11, "F", listOf("1", "2")))),
        ),
    )

    fun scores(swum: Boolean) = LiveScores(
        scoring = "Championship (individual 7-5-4-3-2-1)",
        tables = listOf(
            LiveScoreTable(
                "All events", if (swum) 1 else 0, 2,
                if (swum) listOf(LiveStanding(1, "AQ", "Aqua Club", 9.0, 2), LiveStanding(2, "SH", "Sharks", 4.0, 1)) else emptyList(),
            ),
        ),
    )

    /** The documents as published; [swum] = event 1 has results and event 2 is swimming now. */
    fun docs(swum: Boolean, name: String = "Winter Invitational"): Map<String, String> {
        val e1 = event1(swum)
        val others = linkedMapOf(
            LivePaths.event("1") to LiveJson.encode(e1),
            LivePaths.event("2") to LiveJson.encode(event2),
            LivePaths.SCORES to LiveJson.encode(scores(swum)),
            LivePaths.TEAMS to LiveJson.encode(teams),
        )
        val meet = LiveMeet(
            name = name, startDate = "2026-12-12", endDate = "2026-12-13", course = "SCY", lanes = 8, published = "2026-12-12T09:05:00",
            sessions = listOf(LiveSession(1, "Session 1: Saturday Morning", "2026-12-12", start = "09:00", events = listOf("1", "2"))),
            events = listOf(
                LiveEventSummary("1", 1, "Timed Finals", e1.title, status = e1.status, heats = 1, heatsSwum = if (swum) 1 else 0, entries = 3, estimatedStart = "09:00", session = 1),
                LiveEventSummary("2", 2, "Timed Finals", event2.title, status = LiveStatus.SEEDED, heats = 1, entries = 2, estimatedStart = "09:12", session = 1),
            ),
            now = if (swum) LiveNow("2", 1, "Heat 1") else LiveNow("1", 1, "Heat 1"),
            scored = true,
            docs = others.mapValues { LiveJson.fingerprint(it.value) },
        )
        return linkedMapOf(LivePaths.MEET to LiveJson.encode(meet)) + others
    }
}

/** A real results server on a free port, and a way to publish to it like One Meet does. */
class TestServer(private val port: Int = ServerSocket(0).use { it.localPort }) : AutoCloseable {
    private val store = SqliteStore("jdbc:sqlite::memory:")
    private var server: EmbeddedServer<*, *>? = null
    val http = HttpClient(CIO)
    val base = "http://127.0.0.1:$port"
    private var version = 1L

    init {
        start()
    }

    fun start() {
        server = embeddedServer(ServerCIO, port = port, host = "127.0.0.1") { resultsServer(store, ServerConfig("a-test-secret-of-some-length")) }.start(wait = false)
    }

    /** Stops answering (an outage); [start] brings it back with the same data. */
    fun stop() {
        server?.stop(0, 0)
        server = null
    }

    fun create(): CreatedMeet = runBlocking {
        LiveApi.created(http.post("$base/meets") { setBody(LiveApi.encode(CreateMeetRequest("Winter Invitational", "2026-12-12", "2026-12-13"))) }.bodyAsText())
    }

    /** Uploads [docs] (meet.json last) and deletes [gone]. */
    fun publish(meet: CreatedMeet, docs: Map<String, String>, gone: List<String> = emptyList()) = runBlocking {
        for ((path, text) in docs.entries.sortedBy { it.key == LivePaths.MEET }) {
            http.put("$base/meets/${meet.code}/$path") {
                header("Authorization", "Bearer ${meet.token}")
                header(LiveApi.VERSION_HEADER, "${version++}")
                setBody(text)
            }
        }
        for (path in gone) {
            http.delete("$base/meets/${meet.code}/$path") {
                header("Authorization", "Bearer ${meet.token}")
                header(LiveApi.VERSION_HEADER, "${version++}")
            }
        }
    }

    override fun close() {
        stop()
        http.close()
        store.close()
    }
}
