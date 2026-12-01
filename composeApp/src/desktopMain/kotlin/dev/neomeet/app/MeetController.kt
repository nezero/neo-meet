package dev.neomeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.data.MeetFile
import dev.neomeet.data.MeetFileException
import java.nio.file.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.name

/**
 * Owns the open meet file for the desktop app: open, create, save a copy, close, and the recent-meets list.
 * Failures don't throw; they set [error] for the UI to show.
 */
class MeetController(
    private val recentStore: RecentMeetsStore,
    private val sampleFactory: () -> MeetSnapshot = { SampleMeet.create() },
) {
    var file: MeetFile? by mutableStateOf(null)
        private set
    var session: MeetSession? by mutableStateOf(null)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var recent: List<Path> by mutableStateOf(recentStore.load())
        private set

    val title: String get() = file?.path?.let { "${it.name} — Neo Meet" } ?: "Neo Meet"

    fun open(path: Path) = load(path) { MeetFile.open(path) }

    fun createFromSample(path: Path) = load(path) { MeetFile.create(path, sampleFactory()) }

    /** Reopens the most recent meet, if it still exists. Used at start-up. */
    fun reopenLast() {
        recent.firstOrNull()?.takeIf { it.exists() }?.let(::open)
    }

    fun saveCopyAs(target: Path) {
        val current = file ?: return
        try {
            current.saveCopyAs(target)
        } catch (e: Exception) {
            error = e.userMessage()
        }
    }

    fun closeMeet() {
        file?.close()
        file = null
        session = null
    }

    /** Shows [message] in the error dialog. */
    fun reportError(message: String) {
        error = message
    }

    fun dismissError() {
        error = null
    }

    private fun load(path: Path, block: () -> MeetFile) {
        val opened = try {
            block()
        } catch (e: Exception) {
            if (e is MeetFileException.NotFound) updateRecent(recent.filterNot { it == path.normalized() })
            error = e.userMessage()
            return
        }
        val snapshot = try {
            opened.repository.snapshot()
        } catch (e: Exception) {
            opened.close()
            error = e.userMessage()
            return
        }
        closeMeet()
        file = opened
        session = MeetSession(snapshot)
        val normalized = path.normalized()
        updateRecent(listOf(normalized) + recent.filterNot { it == normalized })
    }

    private fun updateRecent(paths: List<Path>) {
        recent = paths.take(MAX_RECENT)
        recentStore.save(recent)
    }

    private fun Exception.userMessage(): String = message ?: this::class.simpleName ?: "Unknown error"

    companion object {
        const val MAX_RECENT = 8

        private fun Path.normalized(): Path = absolute().normalize()

        /** Adds the `.neomeet` extension unless the name already has it. */
        fun withMeetExtension(path: Path): Path =
            if (path.name.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true)) path
            else path.resolveSibling("${path.name}.${MeetFile.EXTENSION}")
    }
}
