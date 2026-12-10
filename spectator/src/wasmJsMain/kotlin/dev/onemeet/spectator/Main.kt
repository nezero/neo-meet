package dev.onemeet.spectator

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import dev.onemeet.spectator.ui.SpectatorApp
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js

/**
 * The spectators' app in a browser (Kotlin/Wasm). `?meet=<link or code>` opens a meet straight away;
 * `?server=<results server>` sets the server for codes and "Live today".
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val server = queryParameter("server")?.ifBlank { null }
    val start = queryParameter("meet")?.let { MeetAddress.parse(it, server) }
    ComposeViewport("app") {
        SpectatorApp(BrowserSpectatorStore(), HttpClient(Js), server, start)
    }
}

/** Keeps recent meets and followed swimmers in the browser's local storage (this browser only). */
class BrowserSpectatorStore : SpectatorStore {
    override fun recent() = StoreText.recent(storageGet(RECENT) ?: "")
    override fun remember(meet: RecentMeet) {
        storageSet(RECENT, StoreText.recent((listOf(meet) + recent().filter { it.address != meet.address }).take(SpectatorStore.MAX_RECENT)))
    }
    override fun followed() = StoreText.followed(storageGet(FOLLOWED) ?: "")
    override fun setFollowed(swimmers: Set<FollowedSwimmer>) = storageSet(FOLLOWED, StoreText.followed(swimmers))

    private companion object {
        const val RECENT = "onemeet.recent"
        const val FOLLOWED = "onemeet.followed"
    }
}

// Storage can be missing or refuse (private windows): then nothing is remembered.
private fun storageGet(key: String): String? = js("{ try { return window.localStorage.getItem(key); } catch (e) { return null; } }")
private fun storageSet(key: String, value: String): Unit = js("{ try { window.localStorage.setItem(key, value); } catch (e) {} }")
private fun queryParameter(name: String): String? = js("new URLSearchParams(window.location.search).get(name)")
