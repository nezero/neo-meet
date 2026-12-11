package dev.onemeet.spectator.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.onemeet.live.LivePaths
import dev.onemeet.spectator.FollowedSwimmer
import dev.onemeet.spectator.LiveClient
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.MeetFollower
import dev.onemeet.spectator.RecentMeet
import dev.onemeet.spectator.SpectatorStore
import dev.onemeet.spectator.Swims
import io.ktor.client.HttpClient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The tabs of a meet. */
enum class MeetTab(val label: String) { EVENTS("Events"), SCORES("Scores"), FOLLOWING("Following") }

/**
 * The spectators' app: find a meet, then follow it (events, an event's heats and results, team scores,
 * followed swimmers). [defaultServer] is the results server meet codes and "Live today" refer to (`null`:
 * people type or scan a meet's link). [start] opens a meet straight away (a link the app was opened with).
 * [scanner] reads a meet's QR code with the camera (`null`: no camera, no "Scan QR code").
 */
@Composable
fun SpectatorApp(
    store: SpectatorStore,
    http: HttpClient,
    defaultServer: String? = null,
    start: MeetAddress? = null,
    interval: Duration = 5.seconds,
    /** Dark mode; the device's setting by default. */
    dark: Boolean = isSystemInDarkTheme(),
    scanner: QrScanner? = null,
) {
    var address by remember { mutableStateOf(start) }
    var scanning by remember { mutableStateOf(false) }
    var scanProblem by remember { mutableStateOf<String?>(null) }
    // A new link while the app is open (shared to it on a phone) opens that meet.
    LaunchedEffect(start) { if (start != null) address = start }
    SpectatorTheme(dark) {
        // Phones draw edge to edge: keep content clear of the status bar, cut-outs and navigation bar.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val current = address
                if (current == null && scanning && scanner != null) {
                    PlatformBackHandler(true) { scanning = false }
                    scanner(
                        { text ->
                            scanning = false
                            val scanned = MeetAddress.parse(text, defaultServer)
                            if (scanned != null) address = scanned else scanProblem = scanProblemFor(text)
                        },
                        { scanning = false },
                    )
                } else if (current == null) {
                    FindMeetScreen(
                        store, http, defaultServer, onOpen = { address = it },
                        onScan = scanner?.let { { scanProblem = null; scanning = true } },
                        scanProblem = scanProblem,
                    )
                } else {
                    key(current) { FollowMeet(current, store, http, interval, onLeave = { address = null }) }
                }
            }
        }
    }
}

@Composable
private fun FollowMeet(address: MeetAddress, store: SpectatorStore, http: HttpClient, interval: Duration, onLeave: () -> Unit) {
    val scope = rememberCoroutineScope()
    val follower = remember { MeetFollower(LiveClient(http, address), scope, interval) }
    DisposableEffect(follower) {
        follower.start()
        onDispose { follower.stop() }
    }
    val state by follower.state.collectAsState()
    var tab by remember { mutableStateOf(MeetTab.EVENTS) }
    var openEvent by remember { mutableStateOf<String?>(null) }
    var followed by remember { mutableStateOf(store.followed()) }

    LaunchedEffect(state.meet?.name) { state.meet?.let { store.remember(RecentMeet(address, it.name)) } }
    // Read only what's on screen; the follower keeps it up to date.
    val wanted = when {
        openEvent != null -> setOf(LivePaths.event(openEvent!!))
        tab == MeetTab.SCORES -> setOf(LivePaths.SCORES)
        tab == MeetTab.FOLLOWING -> setOf(LivePaths.TEAMS) + Swims.paths(state, followed)
        else -> emptySet()
    }
    LaunchedEffect(wanted) { follower.want(wanted) }

    fun toggle(swimmer: FollowedSwimmer) {
        followed = if (swimmer in followed) followed - swimmer else followed + swimmer
        store.setFollowed(followed)
    }

    // Back: from an event to the meet, from the meet to finding one.
    PlatformBackHandler(openEvent != null) { openEvent = null }
    PlatformBackHandler(openEvent == null, onLeave)

    val event = openEvent
    if (event != null) {
        EventScreen(state, event, followed, onBack = { openEvent = null })
    } else {
        MeetScreen(
            state, address, tab, followed,
            onTab = { tab = it },
            onEvent = { openEvent = it },
            onToggleFollow = ::toggle,
            onLeave = onLeave,
            onRefresh = follower::refreshNow,
        )
    }
}

/** Why a scanned QR code didn't open a meet: it holds something else (a ticket, a web page's text…). */
internal fun scanProblemFor(text: String): String {
    val shown = text.trim().let { if (it.length > 60) it.take(57) + "…" else it }
    return "That QR code isn't a meet's link (it says \"$shown\"). Look for the code on the heat sheet, the noticeboard or the meet's computer."
}
