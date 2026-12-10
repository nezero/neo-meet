package dev.onemeet.spectator

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.onemeet.spectator.ui.SpectatorApp
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import java.util.prefs.Preferences

/**
 * The spectators' app in a phone-sized desktop window, for trying it on a computer:
 * `./gradlew :spectator:run --args="<meet link>"`. `ONEMEET_SERVER` sets the results server for meet codes
 * and "Live today".
 */
fun main(args: Array<String>) {
    val server = System.getenv("ONEMEET_SERVER")?.ifBlank { null }
    val start = args.firstOrNull()?.let { MeetAddress.parse(it, server) }
    val http = HttpClient(CIO)
    application {
        Window(onCloseRequest = ::exitApplication, title = "Live Results", state = rememberWindowState(size = DpSize(420.dp, 860.dp))) {
            SpectatorApp(PreferencesSpectatorStore(), http, server, start)
        }
    }
}

/** Keeps recent meets and followed swimmers in this computer's user preferences. */
class PreferencesSpectatorStore(
    private val node: Preferences = Preferences.userRoot().node("dev/onemeet/spectator"),
) : SpectatorStore {
    override fun recent() = StoreText.recent(node.get(RECENT, ""))
    override fun remember(meet: RecentMeet) {
        val list = (listOf(meet) + recent().filter { it.address != meet.address }).take(SpectatorStore.MAX_RECENT)
        node.put(RECENT, StoreText.recent(list))
        node.flush()
    }
    override fun followed() = StoreText.followed(node.get(FOLLOWED, ""))
    override fun setFollowed(swimmers: Set<FollowedSwimmer>) {
        node.put(FOLLOWED, StoreText.followed(swimmers))
        node.flush()
    }

    private companion object {
        const val RECENT = "recent"
        const val FOLLOWED = "followed"
    }
}
