package dev.onemeet.live

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/*
 * The results server's API (docs/live-results.md, phase 2), shared by the server and One Meet.
 *
 *   POST   /meets                         CreateMeetRequest → 201 CreatedMeet   (X-OneMeet-Key when the server has one)
 *   GET    /meets?date=YYYY-MM-DD         → [MeetListing] (meets on that day; without a date, today, UTC)
 *   GET    /meets/{code}/                 the viewer page (the uploaded index.html)
 *   GET    /meets/{code}/{path}           a document, with ETag / If-None-Match (a query string is ignored)
 *   PUT    /meets/{code}/{path}           Authorization: Bearer <token>, X-OneMeet-Version: <n> → X-OneMeet-New-Meet
 *   DELETE /meets/{code}/{path}           same headers
 *
 * A meet exists on a server once a document is uploaded to it: the token is worked out from the code and the
 * server's secret, so every copy of the server ([CreatedMeet.publishTo]) accepts it. Readers learn of changes
 * by re-reading `meet.json`, whose [LiveMeet.docs] fingerprints every other document.
 *
 * Like the documents, this is a published format: add, don't rename.
 */
object LiveApi {
    /** A document's version: a write older than the stored one is refused (409), an equal one is a harmless repeat. */
    const val VERSION_HEADER = "X-OneMeet-Version"

    /** The key a server may require for creating meets, so only its own clubs can. */
    const val KEY_HEADER = "X-OneMeet-Key"

    /**
     * Sent back with `true` when the server had no `meet.json` for the meet before this upload: it's new to
     * the meet, or lost it (purged, restored from a backup). A publisher that already sent the meet there then
     * sends everything again.
     */
    const val NEW_MEET_HEADER = "X-OneMeet-New-Meet"

    /** Paths a meet may have: the viewer, the meet, scores, teams, and event documents. */
    private val PATH = Regex("""index\.html|meet\.json|scores\.json|teams\.json|events/[0-9]{1,4}(P|S|F|SO)?\.json""")

    fun isDocumentPath(path: String): Boolean = PATH.matches(path)

    fun encode(request: CreateMeetRequest): String = LiveJson.json.encodeToString(CreateMeetRequest.serializer(), request)
    fun encode(created: CreatedMeet): String = LiveJson.json.encodeToString(CreatedMeet.serializer(), created)
    fun encode(listings: List<MeetListing>): String = LiveJson.json.encodeToString(ListSerializer(MeetListing.serializer()), listings)

    fun createRequest(text: String): CreateMeetRequest = LiveJson.json.decodeFromString(CreateMeetRequest.serializer(), text)
    fun created(text: String): CreatedMeet = LiveJson.json.decodeFromString(CreatedMeet.serializer(), text)
    fun listings(text: String): List<MeetListing> = LiveJson.json.decodeFromString(ListSerializer(MeetListing.serializer()), text)
}

@Serializable
data class CreateMeetRequest(val name: String, val startDate: String, val endDate: String)

/**
 * A new live meet: [url] is what spectators open; [token] lets this computer publish to it (keep it private).
 * [publishTo] lists the servers to upload to (e.g. one per hosting provider, so the meet survives an outage);
 * empty means only the server that created it.
 */
@Serializable
data class CreatedMeet(val code: String, val token: String, val url: String, val publishTo: List<String> = emptyList())

/** A meet in the server's list. */
@Serializable
data class MeetListing(val code: String, val name: String, val startDate: String, val endDate: String, val url: String, val updated: String)
