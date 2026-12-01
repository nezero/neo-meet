package dev.neomeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import kotlinx.datetime.LocalDate
import dev.neomeet.data.MeetFile
import dev.neomeet.data.MeetFileException
import java.nio.file.Path
import kotlin.io.path.absolute
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.name

/**
 * Owns the open meet file for the desktop app: open, create, save a copy, close, and the recent-meets list.
 * Failures don't throw; they set [error] for the UI to show.
 */
class MeetController(
    private val recentStore: RecentMeetsStore,
    private val sampleFactory: () -> MeetSnapshot = { SampleMeet.create() },
    /** Where automatic backups go; `null` turns them off (tests). */
    val backups: BackupStore? = null,
) {
    var file: MeetFile? by mutableStateOf(null)
        private set
    /** Reads and edits the open meet; `null` when no meet is open. */
    var editor: MeetEditor? by mutableStateOf(null)
        private set
    val session: MeetSession? get() = editor?.session
    var error: String? by mutableStateOf(null)
        private set

    /** True when the open meet was just created empty, so the UI should start with meet setup. */
    var isNewMeet: Boolean by mutableStateOf(false)
        private set
    var recent: List<Path> by mutableStateOf(recentStore.load())
        private set

    /** The newest automatic backup of the open meet, if any. */
    var lastBackup: Backup? by mutableStateOf(null)
        private set

    /** Set while automatic backups are failing, so the error is reported once, not every few minutes. */
    private var backupFailing = false

    val title: String get() = file?.path?.let { "${it.name} — Neo Meet" } ?: "Neo Meet"

    fun open(path: Path) = load(path) { MeetFile.open(path) }

    fun createFromSample(path: Path) = load(path) { MeetFile.create(path, sampleFactory()) }

    /** Creates an empty meet named after the file, starting [today], and opens it. */
    fun createEmpty(path: Path, today: LocalDate = LocalDate.parse(java.time.LocalDate.now().toString())) =
        load(path, isNew = true) { MeetFile.create(path, emptyMeet(path, today)) }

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
        backupIfChanged()
        file?.close()
        file = null
        editor = null
        lastBackup = null
    }

    // --- Automatic backups ------------------------------------------------------------------

    /**
     * Backs up the open meet if it changed since its newest backup. Called when a meet is opened,
     * every few minutes while it's open ([BACKUP_INTERVAL_MS]), and when it's closed.
     */
    fun backupIfChanged() {
        val store = backups ?: return
        val current = file ?: return
        try {
            store.backupIfChanged(current)?.let { lastBackup = it }
            backupFailing = false
        } catch (e: Exception) {
            if (!backupFailing) error = "Automatic backup failed: ${e.userMessage()}. Your meet is still saved; use File → Save Copy As to make a copy."
            backupFailing = true
        }
    }

    /** Backups of the open meet, newest first. */
    fun backupsOfOpenMeet(): List<Backup> {
        val path = file?.path ?: return emptyList()
        return backups?.list(path).orEmpty()
    }

    /** The open meet's backup folder (it may not exist yet). */
    fun backupFolder(): Path? = file?.path?.let { backups?.folderFor(it) }

    /**
     * Restores [backup] as a new meet file at [target] and opens it. The current meet file is left as
     * it is, so nothing is lost if the wrong backup was picked.
     */
    fun restoreBackup(backup: Backup, target: Path) {
        if (target.exists()) {
            error = MeetFileException.AlreadyExists(target).message
            return
        }
        try {
            target.absolute().parent?.createDirectories()
            backup.path.copyTo(target)
        } catch (e: Exception) {
            error = e.userMessage()
            return
        }
        open(target)
    }

    /** Shows [message] in the error dialog. */
    fun reportError(message: String) {
        error = message
    }

    fun dismissError() {
        error = null
    }

    private fun load(path: Path, isNew: Boolean = false, block: () -> MeetFile) {
        val opened = try {
            block()
        } catch (e: Exception) {
            if (e is MeetFileException.NotFound) updateRecent(recent.filterNot { it == path.normalized() })
            error = e.userMessage()
            return
        }
        val loaded = try {
            MeetEditor(RepositoryStore(opened.repository))
        } catch (e: Exception) {
            opened.close()
            error = e.userMessage()
            return
        }
        closeMeet()
        file = opened
        editor = loaded
        isNewMeet = isNew
        lastBackup = backups?.list(opened.path!!)?.firstOrNull()
        backupIfChanged()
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
        const val BACKUP_INTERVAL_MS = 5 * 60 * 1000L

        private fun Path.normalized(): Path = absolute().normalize()

        /** A blank meet: named after the file, one day long, short course yards, 8 lanes. Edited in meet setup. */
        fun emptyMeet(path: Path, today: LocalDate) = Meet(
            name = path.name.removeSuffix(".${MeetFile.EXTENSION}").trim().ifEmpty { "New Meet" },
            startDate = today,
            course = Course.SCY,
            pool = PoolConfig(8),
        )

        /** Adds the `.neomeet` extension unless the name already has it. */
        fun withMeetExtension(path: Path): Path =
            if (path.name.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true)) path
            else path.resolveSibling("${path.name}.${MeetFile.EXTENSION}")
    }
}
