package dev.onemeet.live

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * The live results format: the JSON documents One Meet publishes while a meet runs, read by the web viewer
 * and (later) the phone apps. See docs/live-results.md.
 *
 * This is a published format. Adding a property with a default is fine (readers ignore what they don't
 * know); renaming or removing one, or changing what it means, needs a new FORMAT version.
 * Times are text as printed ("1:02.34", "NT") plus hundredths where a reader may sort or compare them.
 * Dates are ISO ("2026-12-12"), times of day "HH:MM".
 */

/** The format version every document carries. */
const val LIVE_FORMAT = 1

/** Document paths, relative to the meet's folder or URL. */
object LivePaths {
    const val MEET = "meet.json"
    const val SCORES = "scores.json"
    const val TEAMS = "teams.json"
    fun event(key: String) = "events/$key.json"
}

/** How an event is getting on. Derived from heats and results, never typed. */
@Serializable
enum class LiveStatus {
    /** Nobody is in a heat yet. */
    NOT_SEEDED,

    /** Heats are set; nobody has swum. */
    SEEDED,

    /** Some heats have results. */
    SWIMMING,

    /** Every seeded swimmer has a result. */
    DONE,

    /** The referee has made the results official. */
    OFFICIAL,
}

/** `meet.json`: the meet, its sessions and every event's summary, and what's swimming now. */
@Serializable
data class LiveMeet(
    val format: Int = LIVE_FORMAT,
    val name: String,
    val startDate: String,
    val endDate: String,
    /** "SCY", "SCM" or "LCM". */
    val course: String,
    val lanes: Int,
    /** When this was published, ISO date-time in the publishing computer's local time. */
    val published: String,
    val sessions: List<LiveSession> = emptyList(),
    /** Every event, in swimming order (sessions in order, then events not in a session). */
    val events: List<LiveEventSummary> = emptyList(),
    val now: LiveNow? = null,
    /** Whether the meet keeps team scores (then `scores.json` has standings). */
    val scored: Boolean = false,
    /**
     * Every other document's path → its fingerprint ([LiveJson.fingerprint] of its text). A reader re-reads
     * `meet.json` and only the documents whose fingerprint changed, asking for `<path>?v=<fingerprint>` so a
     * cache in front never hands it an old copy.
     */
    val docs: Map<String, String> = emptyMap(),
)

@Serializable
data class LiveSession(
    val number: Int,
    /** "Session 1" or "Session 1: Saturday Morning". */
    val title: String,
    val day: String,
    val warmUpStart: String? = null,
    val warmUpEnd: String? = null,
    val start: String? = null,
    /** Event keys in swimming order. */
    val events: List<String> = emptyList(),
)

@Serializable
data class LiveEventSummary(
    /** Number plus round: "12", "12P", "12S", "12F", "12SO". Names the event's document. */
    val key: String,
    val number: Int,
    /** "Timed Finals", "Preliminaries", "Semi-Finals", "Finals", "Swim-off". */
    val round: String,
    /** "Girls 11-12 100 Freestyle". */
    val title: String,
    val relay: Boolean = false,
    val status: LiveStatus,
    val heats: Int = 0,
    /** Heats with at least one result. */
    val heatsSwum: Int = 0,
    val entries: Int = 0,
    /** The Sessions screen's estimate, "HH:MM"; `null` without a session start time. */
    val estimatedStart: String? = null,
    /** The session it's in, or `null`. */
    val session: Int? = null,
)

/** The heat being swum: the one after the last heat with a result. */
@Serializable
data class LiveNow(val event: String, val heat: Int, val heatLabel: String)

/** `events/<key>.json`: one round of one event. */
@Serializable
data class LiveEvent(
    val format: Int = LIVE_FORMAT,
    val key: String,
    val number: Int,
    val round: String,
    val title: String,
    val relay: Boolean = false,
    val status: LiveStatus,
    val official: Boolean = false,
    val estimatedStart: String? = null,
    /** Records to beat: "Meet record 58.12 Ava Adams AQ 2024". */
    val records: List<String> = emptyList(),
    val heats: List<LiveHeat> = emptyList(),
    /** Entered but not in a heat (late or waiting). */
    val notInAHeat: List<LiveSwimmer> = emptyList(),
    /** Places and times, one list per result group (one group with no label unless the event is combined). */
    val results: List<LiveResultGroup> = emptyList(),
)

@Serializable
data class LiveHeat(
    val number: Int,
    /** "Heat 3", "A Final", "Bonus heat". */
    val label: String,
    val swum: Boolean = false,
    val lanes: List<LiveLane> = emptyList(),
)

@Serializable
data class LiveLane(
    val lane: Int,
    val swimmer: LiveSwimmer,
    /** The result in this lane, once there is one. */
    val result: LiveTime? = null,
)

/** Who swims: a swimmer, or a relay with its legs. */
@Serializable
data class LiveSwimmer(
    /** "Adams, Ava" (as the meet shows names) or "Aqua A" for a relay. */
    val name: String,
    val age: Int? = null,
    val team: String,
    val teamName: String = "",
    /** Seed time as printed: "1:02.34", "NT", with "SCM" etc. for another course. */
    val seed: String = "NT",
    val exhibition: Boolean = false,
    /** Relays: the swimmers in leg order. */
    val legs: List<String> = emptyList(),
)

/** A swim's outcome. */
@Serializable
data class LiveTime(
    /** "1:02.34", or the status: "DQ", "NS", "DNF", "DFS", "SCR". */
    val time: String,
    val hundredths: Int? = null,
    /** "" for a valid swim, else the status code. */
    val status: String = "",
)

@Serializable
data class LiveResultGroup(
    /** "Girls 9-10" in a combined event; `null` otherwise. */
    val label: String? = null,
    val results: List<LiveResult> = emptyList(),
)

@Serializable
data class LiveResult(
    val place: Int? = null,
    val swimmer: LiveSwimmer,
    val result: LiveTime,
    /** Cumulative splits as printed. */
    val splits: List<String> = emptyList(),
    /** The DQ reason, only when the meet publishes them. */
    val dqReason: String? = null,
    /** "New Meet record (was 58.12)". */
    val records: List<String> = emptyList(),
    /** The hardest time standard achieved, e.g. "AAAA". */
    val standard: String? = null,
    val points: Double? = null,
)

/** `scores.json`. */
@Serializable
data class LiveScores(
    val format: Int = LIVE_FORMAT,
    /** "High school dual meet", empty when the meet isn't scored. */
    val scoring: String = "",
    /** One table per filter: "All events", "Girls", "11-12"… */
    val tables: List<LiveScoreTable> = emptyList(),
)

@Serializable
data class LiveScoreTable(
    val label: String,
    val eventsScored: Int,
    val events: Int,
    val standings: List<LiveStanding> = emptyList(),
)

@Serializable
data class LiveStanding(val rank: Int, val team: String, val teamName: String, val points: Double, val scoringSwims: Int)

/** `teams.json`: who swims what, for following a swimmer or a team. */
@Serializable
data class LiveTeams(
    val format: Int = LIVE_FORMAT,
    val teams: List<LiveTeam> = emptyList(),
)

@Serializable
data class LiveTeam(
    val code: String,
    val name: String,
    val swimmers: List<LiveAthlete> = emptyList(),
)

@Serializable
data class LiveAthlete(
    val name: String,
    val age: Int,
    /** "F" or "M". */
    val gender: String,
    /** Keys of the events they swim (individual events and relays they swim a leg of), in swimming order. */
    val events: List<String> = emptyList(),
)

/** Reading and writing the documents. */
object LiveJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        prettyPrint = false
    }

    fun encode(meet: LiveMeet): String = json.encodeToString(LiveMeet.serializer(), meet)
    fun encode(event: LiveEvent): String = json.encodeToString(LiveEvent.serializer(), event)
    fun encode(scores: LiveScores): String = json.encodeToString(LiveScores.serializer(), scores)
    fun encode(teams: LiveTeams): String = json.encodeToString(LiveTeams.serializer(), teams)

    fun meet(text: String): LiveMeet = json.decodeFromString(LiveMeet.serializer(), text)
    fun event(text: String): LiveEvent = json.decodeFromString(LiveEvent.serializer(), text)
    fun scores(text: String): LiveScores = json.decodeFromString(LiveScores.serializer(), text)
    fun teams(text: String): LiveTeams = json.decodeFromString(LiveTeams.serializer(), text)

    /** A short fingerprint of a document's text (64-bit FNV-1a over its UTF-16 code units, 16 hex digits). */
    fun fingerprint(text: String): String {
        var hash = -0x340d631b7bdddcdbL // 14695981039346656037
        for (c in text) {
            hash = hash xor c.code.toLong()
            hash *= 0x100000001b3L
        }
        return hash.toULong().toString(16).padStart(16, '0')
    }
}
