package dev.onemeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.live.InMemoryLiveRegistrations
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LiveRegistration
import dev.onemeet.app.live.LiveRegistrations
import dev.onemeet.app.live.LivePublisher
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.LiveSettingsStore
import dev.onemeet.app.live.LiveSink
import dev.onemeet.app.live.LiveState
import dev.onemeet.app.live.combined
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.LocalDateTime
import java.io.IOException
import java.net.BindException
import java.nio.file.Files
import java.nio.file.Path
import java.util.prefs.Preferences

/**
 * File → Go Live…: publishes the open meet while it runs (see docs/live-results.md). One meet at a time;
 * publishing stops when the meet is closed or another one opened ([follow]) and when One Meet quits.
 * Runs the publisher in [scope] (the application's, on the UI thread).
 */
class LiveControl(
    private val store: LiveSettingsStore,
    private val scope: CoroutineScope,
    private val now: () -> LocalDateTime = ::localNow,
    private val registrations: LiveRegistrations = InMemoryLiveRegistrations(),
    /** A client for a results server and access key (tests pass one with their own HTTP client). */
    private val client: (server: String, key: String?) -> ResultsServerClient = { server, key -> ResultsServerClient(server, key) },
    /** The sink for a meet on one copy of a results server (its address). */
    private val sinkFor: (LiveRegistration, String) -> LiveSink = { registration, server -> HttpSink(registration, server) },
) {
    /** The last choices, for the Go Live form. */
    var settings: LiveSettings by mutableStateOf(runCatching { store.load() }.getOrDefault(LiveSettings()))
        private set

    private var running: Running? by mutableStateOf(null)

    /** [publishers] are one per destination: copies of a results server each get their own, so one failing never holds up another. */
    private class Running(val publishers: List<Pair<String, LivePublisher>>, val settings: LiveSettings, val where: List<String>, val editor: MeetEditor, val meetKey: String, val server: LiveServer?)

    /** What's being published and how it's going, or `null` when not live. */
    val state: LiveState? get() = running?.let { r ->
        val statuses = r.publishers.map { (name, publisher) -> name to publisher.status }
        LiveState(r.settings, r.where, combined(statuses.map { it.second }), if (statuses.size > 1) statuses else emptyList())
    }

    /**
     * Starts publishing [editor]'s meet; returns why it couldn't, or `null`. [meetKey] names the meet file, so
     * the meet keeps its address on a results server each time it goes live. Registering a new meet with a
     * results server waits for the server (at most [ResultsServerClient.TIMEOUT]).
     */
    fun start(settings: LiveSettings, editor: MeetEditor, meetKey: String): String? {
        stop()
        var server: LiveServer? = null
        val where: List<String>
        val sinks: List<Pair<String, LiveSink>> = when (settings.destination) {
            LiveDestination.NETWORK -> {
                server = try {
                    LiveServer.start(settings.port)
                } catch (_: BindException) {
                    return "Port ${settings.port} is already in use by another program. Try another port, such as ${if (settings.port == 8080) 8081 else 8080}."
                } catch (e: IOException) {
                    return "Couldn't start the results web server: ${e.message ?: e::class.simpleName}"
                }
                where = server.urls()
                listOf("" to server)
            }
            LiveDestination.FOLDER -> {
                val folder = Path.of(settings.folder ?: return "Choose a folder")
                if (!Files.isDirectory(folder)) return "The folder $folder isn't there. Is the drive connected?"
                where = listOf(folder.toString())
                listOf("" to FolderSink(folder))
            }
            LiveDestination.INTERNET -> {
                val server = settings.server ?: return "Type the results server's address"
                val registration = registrations.get(meetKey, server) ?: try {
                    val meet = editor.session.meet
                    client(server, settings.accessKey).create(meet.name, meet.startDate.toString(), meet.endDate.toString())
                        .also { registrations.save(meetKey, server, it) }
                } catch (e: IOException) {
                    return e.message ?: "Couldn't reach the results server"
                }
                where = listOf(registration.url)
                registration.publishTo.ifEmpty { listOf(server) }.map { host(it) to sinkFor(registration, it) }
            }
        }
        this.settings = settings
        runCatching { store.save(settings) } // remembering is a convenience; publishing goes ahead
        val publishers = sinks.map { (name, sink) ->
            name to LivePublisher(
                sink, scope, editor.changes,
                session = { editor.refresh(); editor.session },
                options = settings.options, extra = LiveViewer.files, now = now, worker = Dispatchers.IO,
            )
        }
        publishers.forEach { it.second.start() }
        running = Running(publishers, settings, where, editor, meetKey, server)
        return null
    }

    /**
     * Gives the meet a new address on its results server (the old one stops updating), e.g. after the server
     * deleted the meet. Returns why it couldn't, or `null`.
     */
    fun newAddress(): String? {
        val current = running ?: return null
        val server = current.settings.server ?: return null
        registrations.forget(current.meetKey, server)
        return start(current.settings, current.editor, current.meetKey)
    }

    fun stop() {
        val current = running ?: return
        running = null
        current.publishers.forEach { it.second.stop() }
        current.server?.close()
    }

    /** Stops publishing when the open meet is no longer the one being published (closed, another opened, Save As). */
    fun follow(editor: MeetEditor?) {
        if (running != null && running?.editor !== editor) stop()
    }
}

private fun host(address: String) = runCatching { java.net.URI(address).host }.getOrNull() ?: address

/** This computer's date and time. */
internal fun localNow(): LocalDateTime = LocalDateTime.parse(java.time.LocalDateTime.now().withNano(0).toString())

/** Keeps each meet's results-server registration in the per-user OS preferences (a node per meet file and server). */
class PreferencesLiveRegistrations(
    private val root: Preferences = Preferences.userRoot().node("dev/onemeet/live/meets"),
) : LiveRegistrations {
    private fun node(meet: String, server: String) = root.node(java.security.MessageDigest.getInstance("SHA-256")
        .digest("$meet|$server".toByteArray()).take(12).joinToString("") { "%02x".format(it) })

    override fun get(meet: String, server: String): LiveRegistration? {
        if (!root.nodeExists("")) return null
        val node = node(meet, server)
        val code = node.get("code", null) ?: return null
        val token = node.get("token", null) ?: return null
        val url = node.get("url", null) ?: return null
        val publishTo = node.get("publishTo", "").split('\n').filter { it.isNotBlank() }
        return LiveRegistration(code, token, url, publishTo)
    }

    override fun save(meet: String, server: String, registration: LiveRegistration) {
        val node = node(meet, server)
        node.put("meet", meet)
        node.put("server", server)
        node.put("code", registration.code)
        node.put("token", registration.token)
        node.put("url", registration.url)
        node.put("publishTo", registration.publishTo.joinToString("\n"))
        node.flush()
    }

    override fun forget(meet: String, server: String) {
        node(meet, server).removeNode()
        root.flush()
    }
}

/** Stores the Go Live choices in the per-user OS preferences. */
class PreferencesLiveSettings(
    private val node: Preferences = Preferences.userRoot().node("dev/onemeet/live"),
) : LiveSettingsStore {
    override fun load(): LiveSettings {
        val defaults = LiveSettings()
        return LiveSettings(
            destination = LiveDestination.entries.firstOrNull { it.name == node.get(DESTINATION, "") } ?: defaults.destination,
            port = node.getInt(PORT, defaults.port).takeIf { it in LiveSettings.PORTS } ?: defaults.port,
            folder = node.get(FOLDER, "").ifBlank { null },
            dqReasons = node.getBoolean(DQ_REASONS, defaults.dqReasons),
            server = node.get(SERVER, "").ifBlank { null },
            accessKey = node.get(ACCESS_KEY, "").ifBlank { null },
        )
    }

    override fun save(settings: LiveSettings) {
        node.put(DESTINATION, settings.destination.name)
        node.putInt(PORT, settings.port)
        node.put(FOLDER, settings.folder ?: "")
        node.putBoolean(DQ_REASONS, settings.dqReasons)
        node.put(SERVER, settings.server ?: "")
        node.put(ACCESS_KEY, settings.accessKey ?: "")
        node.flush()
    }

    private companion object {
        const val DESTINATION = "destination"
        const val PORT = "port"
        const val FOLDER = "folder"
        const val DQ_REASONS = "dqReasons"
        const val SERVER = "server"
        const val ACCESS_KEY = "accessKey"
    }
}
