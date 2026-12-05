package dev.onemeet.app

import java.io.PrintWriter
import java.io.StringWriter
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Writes errors One Meet couldn't handle to `crash.log` in its data folder, so they can be sent to
 * support, and remembers that the last run ended in one so the next start can say so.
 */
class CrashLog(val folder: Path, private val now: () -> LocalDateTime = LocalDateTime::now) {
    val file: Path = folder.resolve("crash.log")
    private val unseen: Path = folder.resolve("crash-not-yet-shown")

    /** Appends a report for [error] (keeping the log under [MAX_SIZE]) and marks it for the next start. */
    fun record(error: Throwable, thread: String) {
        runCatching {
            folder.createDirectories()
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            val report = buildString {
                appendLine("=== ${now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))} · One Meet ${BuildInfo.VERSION}")
                appendLine("${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")}), Java ${System.getProperty("java.version")}, thread $thread")
                append(trace)
            }
            val old = if (file.exists()) file.readText() else ""
            // Keep the newest reports when the log gets big.
            val kept = (old + report).let { if (it.length > MAX_SIZE) it.takeLast(MAX_SIZE / 2) else it }
            file.writeText(kept)
            unseen.writeText(report)
        }
    }

    /** The report of a crash not yet shown to the user (and forgets it), or `null`. */
    fun takeUnseen(): String? {
        if (!unseen.exists()) return null
        return runCatching { unseen.readText() }.getOrNull().also { runCatching { unseen.deleteIfExists() } }
    }

    /** Records every uncaught error from now on, then lets the previous handler deal with it as before. */
    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(error, thread.name)
            previous?.uncaughtException(thread, error)
        }
    }

    val size: Long get() = if (file.exists()) file.fileSize() else 0

    companion object {
        const val MAX_SIZE = 1_000_000

        /** Next to the backups folder: …/OneMeet/Logs (…/onemeet/logs on Linux). */
        fun defaultFolder(): Path = BackupStore.defaultRoot().let { backups ->
            backups.resolveSibling(if (backups.fileName.toString() == "backups") "logs" else "Logs")
        }
    }
}
