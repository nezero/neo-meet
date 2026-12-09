package dev.onemeet.live

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/*
 * The results server's API (docs/live-results.md, phase 2), shared by the server and One Meet.
 *
 *   POST   /meets                         CreateMeetRequest → 201 CreatedMeet   (X-OneMeet-Key when the server has one)
 *   GET    /meets?date=YYYY-MM-DD         → [MeetListing] (meets on that day; without a date, the latest)
 *   GET    /meets/{code}/                 the viewer page (the uploaded index.html)
 *   GET    /meets/{code}/{path}           a document, with ETag / If-None-Match
 *   PUT    /meets/{code}/{path}           Authorization: Bearer <token>, X-OneMeet-Version: <n>
 *   DELETE /meets/{code}/{path}           same headers
 *   GET    /meets/{code}/changes          server-sent events: "changed" with a LiveChange
 *
 * Like the documents, this is a published format: add, don't rename.
 */
object LiveApi {
    /** A document's version: a write older than the stored one is refused (409), an equal one is a harmless repeat. */
    const val VERSION_HEADER = "X-OneMeet-Version"

    /** The key a server may require for creating meets, so only its own clubs can. */
    const val KEY_HEADER = "X-OneMeet-Key"

    /** The server-sent event naming a changed document. */
    const val CHANGED_EVENT = "changed"

    /** Paths a meet may have: the viewer, the meet, scores, teams, and event documents. */
    private val PATH = Regex("""index\.html|meet\.json|scores\.json|teams\.json|events/[0-9]{1,4}(P|S|F|SO)?\.json""")

    fun isDocumentPath(path: String): Boolean = PATH.matches(path)

    fun encode(request: CreateMeetRequest): String = LiveJson.json.encodeToString(CreateMeetRequest.serializer(), request)
    fun encode(created: CreatedMeet): String = LiveJson.json.encodeToString(CreatedMeet.serializer(), created)
    fun encode(listings: List<MeetListing>): String = LiveJson.json.encodeToString(ListSerializer(MeetListing.serializer()), listings)
    fun encode(change: LiveChange): String = LiveJson.json.encodeToString(LiveChange.serializer(), change)

    fun createRequest(text: String): CreateMeetRequest = LiveJson.json.decodeFromString(CreateMeetRequest.serializer(), text)
    fun created(text: String): CreatedMeet = LiveJson.json.decodeFromString(CreatedMeet.serializer(), text)
    fun listings(text: String): List<MeetListing> = LiveJson.json.decodeFromString(ListSerializer(MeetListing.serializer()), text)
    fun change(text: String): LiveChange = LiveJson.json.decodeFromString(LiveChange.serializer(), text)
}

@Serializable
data class CreateMeetRequest(val name: String, val startDate: String, val endDate: String)

/** A new live meet: [url] is what spectators open; [token] lets this computer publish to it (keep it private). */
@Serializable
data class CreatedMeet(val code: String, val token: String, val url: String)

/** A meet in the server's list. */
@Serializable
data class MeetListing(val code: String, val name: String, val startDate: String, val endDate: String, val url: String, val updated: String)

/** A document changed (or was deleted) at [version]. */
@Serializable
data class LiveChange(val path: String, val version: Long, val deleted: Boolean = false)
