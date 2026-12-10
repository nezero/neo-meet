package dev.onemeet.spectator

import dev.onemeet.live.LiveApi
import dev.onemeet.live.LiveEvent
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LiveScores
import dev.onemeet.live.LiveTeams
import dev.onemeet.live.MeetListing
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException

/** Why the results couldn't be read, in words for spectators. */
class LiveUnavailable(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads one live meet's documents (docs/live-results.md). `meet.json` is asked for with its ETag, so an
 * unchanged meet costs a "not modified"; other documents are asked for by fingerprint (`<path>?v=…`), so a
 * cache in front can never hand out an old copy. Calls throw [LiveUnavailable].
 */
class LiveClient(private val http: HttpClient, val address: MeetAddress) {
    private var meetTag: String? = null
    private var meetText: String? = null

    /** The meet as published now. */
    suspend fun meet(): LiveMeet {
        val response = fetch(address.base + "meet.json") { meetTag?.let { header(HttpHeaders.IfNoneMatch, it) } }
        if (response.status == HttpStatusCode.NotModified && meetText != null) return decode("meet.json") { LiveJson.meet(meetText!!) }
        val text = text(response, "meet.json")
        meetTag = response.headers[HttpHeaders.ETag]
        meetText = text
        return decode("meet.json") { LiveJson.meet(text) }
    }

    suspend fun event(path: String, fingerprint: String?): LiveEvent = document(path, fingerprint) { LiveJson.event(it) }
    suspend fun scores(path: String, fingerprint: String?): LiveScores = document(path, fingerprint) { LiveJson.scores(it) }
    suspend fun teams(path: String, fingerprint: String?): LiveTeams = document(path, fingerprint) { LiveJson.teams(it) }

    private suspend fun <T> document(path: String, fingerprint: String?, read: (String) -> T): T {
        val url = address.base + path + (fingerprint?.let { "?v=$it" } ?: "")
        val text = text(fetch(url) {}, path)
        return decode(path) { read(text) }
    }

    private suspend fun fetch(url: String, extra: io.ktor.client.request.HttpRequestBuilder.() -> Unit): HttpResponse = try {
        http.get(url) { extra() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw LiveUnavailable("Can't reach the results. Check your connection; it keeps trying.", e)
    }

    private suspend fun text(response: HttpResponse, path: String): String = when (response.status) {
        HttpStatusCode.OK -> response.bodyAsText()
        HttpStatusCode.NotFound ->
            throw LiveUnavailable(if (path == "meet.json") "This meet isn't live yet, or the address is wrong." else "Part of the results is missing; it keeps trying.")
        else -> throw LiveUnavailable("The results aren't available right now (${response.status.value}); it keeps trying.")
    }

    private fun <T> decode(path: String, read: () -> T): T = try {
        read()
    } catch (e: Exception) {
        throw LiveUnavailable("The results at this address can't be read ($path). Is it a One Meet live results link?", e)
    }
}

/** A results server's list of meets ([LiveApi]: `GET /meets?date=`). */
class MeetDirectory(private val http: HttpClient, server: String) {
    private val base = server.trim().trimEnd('/')

    /** Meets live on [date] (ISO), or today's (the server's clock) when `null`. */
    suspend fun meets(date: String? = null): List<MeetListing> {
        val response = try {
            http.get("$base/meets" + (date?.let { "?date=$it" } ?: ""))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw LiveUnavailable("Can't reach the results server. Check your connection.", e)
        }
        if (response.status != HttpStatusCode.OK) throw LiveUnavailable("The results server answered ${response.status.value}.")
        return try {
            LiveApi.listings(response.bodyAsText())
        } catch (e: Exception) {
            throw LiveUnavailable("That isn't a One Meet results server.", e)
        }
    }
}
