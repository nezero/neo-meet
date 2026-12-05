package dev.onemeet.app

import dev.onemeet.data.MeetFile
import java.nio.file.Path
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.absolute
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** One automatic backup of a meet. [lastAction] is the meet's latest history action when it was taken. */
data class Backup(val path: Path, val takenAt: LocalDateTime, val lastAction: Long, val sizeBytes: Long)

/**
 * Automatic backups of meet files, kept on this computer in [root] (not next to the meet), so a meet
 * on a USB stick or network drive that fails or is deleted can still be recovered.
 *
 * Each meet gets its own folder (named after the file plus a short hash of its full path). A backup
 * is a complete, openable `.onemeet` file named `<meet> <date> <time> a<last action>.onemeet`.
 * Only the newest [keep] backups of each meet are kept.
 */
class BackupStore(
    val root: Path,
    private val keep: Int = BackupSettings.DEFAULT_KEEP,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    /** The same store with another folder or number kept (the clock is shared). */
    fun with(root: Path = this.root, keep: Int = this.keep) = BackupStore(root, keep, now)

    /** The folder holding [meet]'s backups. */
    fun folderFor(meet: Path): Path {
        val absolute = meet.absolute().normalize()
        val hash = MessageDigest.getInstance("SHA-256").digest(absolute.toString().toByteArray())
            .take(4).joinToString("") { "%02x".format(it) }
        return root.resolve("${stem(absolute)}-$hash")
    }

    /** Backups of [meet], newest first. */
    fun list(meet: Path): List<Backup> {
        val folder = folderFor(meet)
        if (!folder.isDirectory()) return emptyList()
        return folder.listDirectoryEntries("*.${MeetFile.EXTENSION}").mapNotNull { path ->
            val match = NAME.matchEntire(path.name) ?: return@mapNotNull null
            val time = runCatching { LocalDateTime.parse(match.groupValues[1], STAMP) }.getOrNull() ?: return@mapNotNull null
            Backup(path, time, match.groupValues[2].toLong(), runCatching { path.fileSize() }.getOrDefault(0))
        }.sortedWith(compareByDescending<Backup> { it.takenAt }.thenByDescending { it.lastAction })
    }

    /**
     * Backs up [file] unless the newest backup already holds its latest change. Returns the new
     * backup, or `null` if none was needed.
     */
    fun backupIfChanged(file: MeetFile): Backup? {
        val meet = file.path ?: return null
        val lastAction = file.repository.lastBatchId() ?: 0
        if (list(meet).firstOrNull()?.lastAction == lastAction) return null
        val folder = folderFor(meet).createDirectories()
        val time = now().withNano(0)
        val target = folder.resolve("${stem(meet)} ${STAMP.format(time)} a$lastAction.${MeetFile.EXTENSION}")
        file.saveCopyAs(target)
        prune(meet)
        return list(meet).first { it.path == target }
    }

    /** Deletes all but the newest [keep] backups of [meet]. */
    fun prune(meet: Path) {
        list(meet).drop(keep).forEach { it.path.deleteIfExists() }
    }

    companion object {
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")
        private val NAME = Regex(""".* (\d{4}-\d{2}-\d{2} \d{2}\.\d{2}\.\d{2}) a(\d+)\.${MeetFile.EXTENSION}""")

        private fun stem(meet: Path) = meet.name.removeSuffix(".${MeetFile.EXTENSION}")

        /**
         * The per-user folder for backups: `%LOCALAPPDATA%\OneMeet\Backups` on Windows,
         * `~/Library/Application Support/OneMeet/Backups` on macOS, and
         * `$XDG_DATA_HOME/OneMeet/backups` (default `~/.local/share/OneMeet/backups`) on Linux.
         */
        fun defaultRoot(
            os: String = System.getProperty("os.name"),
            env: (String) -> String? = System::getenv,
            home: String = System.getProperty("user.home"),
        ): Path {
            val name = os.lowercase()
            return when {
                "win" in name -> Path.of(env("LOCALAPPDATA") ?: "$home\\AppData\\Local", "OneMeet", "Backups")
                "mac" in name -> Path.of(home, "Library", "Application Support", "OneMeet", "Backups")
                else -> Path.of(env("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "OneMeet", "backups")
            }
        }
    }
}

private val CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

/** "Today at 09:35:12", "Yesterday at …" or "Sat 12 Dec 2026 at …". */
fun Backup.whenTaken(today: java.time.LocalDate = java.time.LocalDate.now()): String {
    val day = when (takenAt.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> DAY.format(takenAt)
    }
    return "$day at ${CLOCK.format(takenAt)}"
}

/** How the backup is listed in the restore dialog. Backups under [secondRoot] are marked as such. */
fun Backup.toChoice(today: java.time.LocalDate = java.time.LocalDate.now(), secondRoot: Path? = null) = dev.onemeet.app.ui.BackupChoice(
    label = whenTaken(today),
    detail = "after change $lastAction · ${formatSize(sizeBytes)}" +
        if (secondRoot != null && path.startsWith(secondRoot)) " · second backup folder" else "",
)

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes bytes"
    bytes < 1024 * 1024 -> "${(bytes + 512) / 1024} KB"
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
