package dev.onemeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.PoolConfig
import kotlinx.datetime.LocalDate
import dev.onemeet.data.MeetFile
import dev.onemeet.data.MeetFileException
import java.nio.file.Path
import kotlin.io.path.absolute
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * Owns the open meet file for the desktop app: open, create, save a copy, close, and the recent-meets list.
 * Failures don't throw; they set [error] for the UI to show.
 */
class MeetController(
    private val recentStore: RecentMeetsStore,
    private val sampleFactory: () -> MeetSnapshot = { SampleMeet.create() },
    /** Where automatic backups go on this computer; `null` turns them off (tests). */
    backups: BackupStore? = null,
    private val settingsStore: BackupSettingsStore = InMemoryBackupSettings(),
    private val preferencesStore: AppPreferencesStore = InMemoryAppPreferences(),
) {
    /** This computer's preferences: name format, theme, and what a new meet starts with. */
    var preferences: AppPreferences by mutableStateOf(runCatching { preferencesStore.load() }.getOrDefault(AppPreferences()))
        private set

    /** Changes the preferences and keeps them for next time. */
    fun updatePreferences(preferences: AppPreferences) {
        try {
            preferencesStore.save(preferences)
        } catch (e: Exception) {
            error = "Couldn't save the preferences: ${e.userMessage()}"
        }
        this.preferences = preferences
    }

    private val localBackups = backups

    /** How often backups are made, how many are kept, and the optional second folder. */
    var backupSettings: BackupSettings by mutableStateOf(settingsStore.load())
        private set

    /** Backups on this computer, keeping as many as the settings say; `null` when backups are off. */
    val backups: BackupStore? get() = localBackups?.with(keep = backupSettings.keep)

    /** The folder inside the second backup folder that holds backups, if one is set. */
    val secondBackupRoot: Path?
        get() = backupSettings.secondFolder?.let { Path.of(it).resolve(BackupSettings.SECOND_FOLDER_NAME) }

    /** Backups in the second folder, if one is set (and backups are on). */
    val secondBackups: BackupStore? get() = secondBackupRoot?.let { root -> backups?.with(root = root) }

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

    /** The newest backup of the open meet in the second backup folder, if any. */
    var lastSecondBackup: Backup? by mutableStateOf(null)
        private set

    /** Set while automatic backups are failing, so the error is reported once, not every few minutes. */
    private var backupFailing = false
    private var secondBackupFailing = false

    val title: String get() = file?.path?.let { "${it.name} — One Meet" } ?: "One Meet"

    /** A meet that another copy of One Meet has open, waiting for the user to choose [openAnyway] or [cancelOpen]. */
    data class AlreadyOpen(val path: Path, val holder: MeetLock.Holder)

    var alreadyOpen: AlreadyOpen? by mutableStateOf(null)
        private set

    /** Marks the open meet as ours, so other copies of One Meet can warn. `null` if no lock could be made. */
    private var lock: MeetLock? = null

    /** Opens a meet. If another copy of One Meet has it open, sets [alreadyOpen] instead and waits. */
    fun open(path: Path) = load(path, askIfOpenElsewhere = true) { MeetFile.open(path) }

    /** Opens the meet in [alreadyOpen] even though another copy of One Meet has it open. */
    fun openAnyway() {
        val pending = alreadyOpen ?: return
        alreadyOpen = null
        load(pending.path) { MeetFile.open(pending.path) }
    }

    fun cancelOpen() {
        alreadyOpen = null
    }

    fun createFromSample(path: Path) = load(path) { MeetFile.create(path, sampleFactory()) }

    /** Creates an empty meet named after the file, starting [today], and opens it. */
    fun createEmpty(path: Path, today: LocalDate = LocalDate.parse(java.time.LocalDate.now().toString())) =
        load(path, isNew = true) { MeetFile.create(path, emptyMeet(path, today, preferences)) }

    /**
     * Creates the next meet from the open one at [path] (see `MeetTemplate`: settings, events, sessions,
     * records and standards, dates moved to [startDate]) and opens it. The open meet is left as it is.
     */
    fun createFromTemplate(path: Path, name: String, startDate: LocalDate) {
        val current = file ?: return
        val next = try {
            dev.onemeet.core.model.MeetTemplate.from(current.repository.snapshot(), name, startDate)
        } catch (e: Exception) {
            error = e.userMessage()
            return
        }
        load(path) { MeetFile.create(path, next) }
    }

    /** Reopens the most recent meet, if it still exists. Used at start-up. */
    fun reopenLast() {
        recent.firstOrNull()?.takeIf { it.exists() }?.let(::open)
    }

    /**
     * Another editor on the open meet, for a second window. Editors on one meet follow each other's
     * changes (see [MeetEditor.followChanges]). `null` if no meet is open or it can't be read.
     */
    fun newEditor(): MeetEditor? {
        val current = file ?: return null
        return try {
            MeetEditor(RepositoryStore(current.repository))
        } catch (e: Exception) {
            error = e.userMessage()
            null
        }
    }

    /**
     * "Save As": writes the open meet to [target] and carries on working there. Everything comes along:
     * the change history and the undo list. The file at the old place stays as it was at this moment
     * (it gets a last backup), and both stay in the recent list. Refuses to overwrite an existing file.
     */
    fun saveAs(target: Path) {
        val current = file ?: return
        try {
            current.saveCopyAs(target)
        } catch (e: Exception) {
            error = e.userMessage()
            return
        }
        // If the copy can't be opened, the old file simply stays open and the error is shown.
        load(target) { MeetFile.open(target) }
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
        lock?.close()
        lock = null
        file = null
        editor = null
        lastBackup = null
        lastSecondBackup = null
    }

    // --- Automatic backups ------------------------------------------------------------------

    /**
     * Backs up the open meet if it changed since its newest backup, here and in the second backup
     * folder (each folder separately, so a USB stick that was unplugged catches up when it's back).
     * Called when a meet is opened, every few minutes while it's open, and when it's closed.
     */
    fun backupIfChanged() {
        val current = file ?: return
        val store = backups ?: return
        try {
            store.backupIfChanged(current)?.let { lastBackup = it }
            backupFailing = false
        } catch (e: Exception) {
            if (!backupFailing) error = "Automatic backup failed: ${e.userMessage()}. Your meet is still saved; use File → Save Copy As to make a copy."
            backupFailing = true
        }
        val second = secondBackups ?: return
        try {
            val folder = Path.of(backupSettings.secondFolder!!)
            // Never create the chosen folder itself: if a USB stick is unplugged, its path must not
            // silently turn into a folder on this computer.
            if (!folder.isDirectory()) throw java.io.IOException("$folder can't be found. Is the drive connected?")
            second.backupIfChanged(current)?.let { lastSecondBackup = it }
            secondBackupFailing = false
        } catch (e: Exception) {
            if (!secondBackupFailing && error == null) {
                error = "Couldn't save a backup to the second backup folder: ${e.userMessage()}. " +
                    "Backups on this computer are still being made. To change the folder, use File → Backup Settings."
            }
            secondBackupFailing = true
        }
    }

    /** Changes the backup settings, keeps them for next time, and applies them to the open meet now. */
    fun updateBackupSettings(settings: BackupSettings) {
        try {
            settingsStore.save(settings)
        } catch (e: Exception) {
            error = "Couldn't save the backup settings: ${e.userMessage()}"
        }
        backupSettings = settings
        secondBackupFailing = false
        lastSecondBackup = file?.path?.let { path -> runCatching { secondBackups?.list(path)?.firstOrNull() }.getOrNull() }
        backupIfChanged()
        file?.path?.let { path ->
            runCatching { backups?.prune(path) }
            if (secondBackupRoot?.parent?.isDirectory() == true) runCatching { secondBackups?.prune(path) }
        }
    }

    /** Backups of the open meet in both folders, newest first. */
    fun backupsOfOpenMeet(): List<Backup> {
        val path = file?.path ?: return emptyList()
        val here = backups?.list(path).orEmpty()
        val there = runCatching { secondBackups?.list(path) }.getOrNull().orEmpty()
        return (here + there).distinctBy { it.path.absolute().normalize() }
            .sortedWith(compareByDescending<Backup> { it.takenAt }.thenByDescending { it.lastAction })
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

    /**
     * Writes the open meet as it was right after history action [batchId] to a new file at [target], and
     * opens it. The open meet is left as it is.
     */
    fun restoreFromHistory(batchId: Long, target: Path) {
        val current = file ?: return
        try {
            current.restoreTo(batchId, target)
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

    private fun load(path: Path, isNew: Boolean = false, askIfOpenElsewhere: Boolean = false, block: () -> MeetFile) {
        // Reopening the meet that's already open keeps its lock; any other meet gets its own.
        val sameAsOpen = file?.path?.normalized() == path.normalized()
        val newLock = if (sameAsOpen) null else when (val result = MeetLock.acquire(path)) {
            is MeetLock.Result.Acquired -> result.lock
            is MeetLock.Result.Held -> {
                if (askIfOpenElsewhere) {
                    alreadyOpen = AlreadyOpen(path, result.holder)
                    return
                }
                null // opened anyway: unprotected, as the other copy holds the lock
            }
            MeetLock.Result.Unavailable -> null
        }
        val opened = try {
            block()
        } catch (e: Exception) {
            newLock?.close()
            if (e is MeetFileException.NotFound) updateRecent(recent.filterNot { it == path.normalized() })
            error = e.userMessage()
            return
        }
        // Every change made from now on records which app and computer made it.
        opened.repository.origin = ThisComputer.origin
        val loaded = try {
            MeetEditor(RepositoryStore(opened.repository))
        } catch (e: Exception) {
            opened.close()
            newLock?.close()
            error = e.userMessage()
            return
        }
        val keep = if (sameAsOpen) lock.also { lock = null } else newLock
        closeMeet()
        lock = keep
        file = opened
        editor = loaded
        isNewMeet = isNew
        lastBackup = backups?.list(opened.path!!)?.firstOrNull()
        lastSecondBackup = runCatching { secondBackups?.list(opened.path!!)?.firstOrNull() }.getOrNull()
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

        private fun Path.normalized(): Path = absolute().normalize()

        /** A blank meet: named after the file, one day long, short course yards, 8 lanes. Edited in meet setup. */
        fun emptyMeet(path: Path, today: LocalDate, preferences: AppPreferences = AppPreferences()) = Meet(
            name = path.name.removeSuffix(".${MeetFile.EXTENSION}").trim().ifEmpty { "New Meet" },
            startDate = today,
            course = preferences.defaultCourse,
            pool = PoolConfig(preferences.defaultLanes),
        )

        /** Adds the `.onemeet` extension unless the name already has it. */
        fun withMeetExtension(path: Path): Path =
            if (path.name.endsWith(".${MeetFile.EXTENSION}", ignoreCase = true)) path
            else path.resolveSibling("${path.name}.${MeetFile.EXTENSION}")
    }
}
