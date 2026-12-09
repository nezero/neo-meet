package dev.onemeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LivePublisher
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.LiveSettingsStore
import dev.onemeet.app.live.LiveSink
import dev.onemeet.app.live.LiveState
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
) {
    /** The last choices, for the Go Live form. */
    var settings: LiveSettings by mutableStateOf(runCatching { store.load() }.getOrDefault(LiveSettings()))
        private set

    private var running: Running? by mutableStateOf(null)

    private class Running(val publisher: LivePublisher, val settings: LiveSettings, val where: List<String>, val editor: MeetEditor, val server: LiveServer?)

    /** What's being published and how it's going, or `null` when not live. */
    val state: LiveState? get() = running?.let { LiveState(it.settings, it.where, it.publisher.status) }

    /** Starts publishing [editor]'s meet; returns why it couldn't, or `null`. */
    fun start(settings: LiveSettings, editor: MeetEditor): String? {
        stop()
        var server: LiveServer? = null
        val where: List<String>
        val sink: LiveSink = when (settings.destination) {
            LiveDestination.NETWORK -> {
                server = try {
                    LiveServer.start(settings.port)
                } catch (_: BindException) {
                    return "Port ${settings.port} is already in use by another program. Try another port, such as ${if (settings.port == 8080) 8081 else 8080}."
                } catch (e: IOException) {
                    return "Couldn't start the results web server: ${e.message ?: e::class.simpleName}"
                }
                where = server.urls()
                server
            }
            LiveDestination.FOLDER -> {
                val folder = Path.of(settings.folder ?: return "Choose a folder")
                if (!Files.isDirectory(folder)) return "The folder $folder isn't there. Is the drive connected?"
                where = listOf(folder.toString())
                FolderSink(folder)
            }
        }
        this.settings = settings
        runCatching { store.save(settings) } // remembering is a convenience; publishing goes ahead
        val publisher = LivePublisher(
            sink, scope, editor.changes,
            session = { editor.refresh(); editor.session },
            options = settings.options, extra = LiveViewer.files, now = now, worker = Dispatchers.IO,
        )
        publisher.start()
        running = Running(publisher, settings, where, editor, server)
        return null
    }

    fun stop() {
        val current = running ?: return
        running = null
        current.publisher.stop()
        current.server?.close()
    }

    /** Stops publishing when the open meet is no longer the one being published (closed, another opened, Save As). */
    fun follow(editor: MeetEditor?) {
        if (running != null && running?.editor !== editor) stop()
    }
}

/** This computer's date and time. */
internal fun localNow(): LocalDateTime = LocalDateTime.parse(java.time.LocalDateTime.now().withNano(0).toString())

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
        )
    }

    override fun save(settings: LiveSettings) {
        node.put(DESTINATION, settings.destination.name)
        node.putInt(PORT, settings.port)
        node.put(FOLDER, settings.folder ?: "")
        node.putBoolean(DQ_REASONS, settings.dqReasons)
        node.flush()
    }

    private companion object {
        const val DESTINATION = "destination"
        const val PORT = "port"
        const val FOLDER = "folder"
        const val DQ_REASONS = "dqReasons"
    }
}
