package dev.neomeet.app

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.StandardOpenOption.WRITE
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.io.path.deleteIfExists
import kotlin.io.path.name
import kotlin.io.path.readLines

/** This computer's name, for lock files and the change history; `null` if it can't be found. */
object ThisComputer {
    val name: String? by lazy {
        System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME")
            ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()
    }

    /** Recorded with every change made here, e.g. "Neo Meet 1.2.0 on LAPTOP-7". */
    val origin: String get() = "Neo Meet ${BuildInfo.VERSION}" + (name?.let { " on $it" } ?: "")
}

/**
 * Marks a meet file as open in this copy of Neo Meet, so another copy (on this computer, or on another
 * one sharing the folder) can warn before opening it too: two copies writing one meet would lose changes.
 *
 * It's a small hidden file next to the meet (`.Name.neomeet.lock`) saying who has it open, with an
 * operating-system lock held while the meet is open. The meet file itself is never locked this way,
 * because SQLite does its own locking and a second lock on the same file can break it. If Neo Meet
 * crashes, the operating system drops the lock, so the next open simply takes over.
 */
class MeetLock private constructor(private val path: Path, private val channel: FileChannel, private val lock: FileLock) : AutoCloseable {

    /** Who has a meet open, as written in its lock file. Any part may be unknown. */
    data class Holder(val computer: String?, val user: String?, val since: String?) {
        /** e.g. "on LAPTOP-7 (coach), since 2026-12-12 09:14". */
        fun describe(): String = listOfNotNull(
            computer?.let { "on $it" + (user?.let { u -> " ($u)" } ?: "") },
            since?.let { "since $it" },
        ).joinToString(", ").ifEmpty { "in another copy of Neo Meet" }
    }

    sealed interface Result {
        data class Acquired(val lock: MeetLock) : Result

        /** Another copy of Neo Meet has the meet open. */
        data class Held(val holder: Holder) : Result

        /** No lock could be made (e.g. a read-only folder). The meet can still be opened, unprotected. */
        data object Unavailable : Result
    }

    override fun close() {
        runCatching { lock.release() }
        runCatching { channel.close() }
        runCatching { path.deleteIfExists() }
    }

    companion object {
        /** The lock is on a byte far past the end of the file, so the "who" text stays readable on Windows too. */
        private const val LOCK_POSITION = Long.MAX_VALUE - 1

        fun lockFileFor(meet: Path): Path = meet.toAbsolutePath().resolveSibling(".${meet.name}.lock")

        /** Locks [meet] for this copy of Neo Meet, or says who already has it open. */
        fun acquire(meet: Path, now: LocalDateTime = LocalDateTime.now()): Result {
            val path = lockFileFor(meet)
            val channel = try {
                FileChannel.open(path, CREATE, READ, WRITE)
            } catch (e: IOException) {
                return Result.Unavailable
            }
            val lock = try {
                channel.tryLock(LOCK_POSITION, 1, false)
            } catch (e: OverlappingFileLockException) {
                null // held by another MeetLock in this same program (only in tests: one app has one meet controller)
            } catch (e: IOException) {
                channel.close()
                return Result.Unavailable
            }
            if (lock == null) {
                channel.close()
                return Result.Held(readHolder(path))
            }
            try {
                val text = listOf(
                    "computer=${computerName().orEmpty()}",
                    "user=${System.getProperty("user.name").orEmpty()}",
                    "since=${now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}",
                ).joinToString("\n", postfix = "\n")
                channel.truncate(0)
                channel.write(ByteBuffer.wrap(text.toByteArray()), 0)
                channel.force(true)
                hideOnWindows(path)
            } catch (e: IOException) {
                // The lock still works without the text; the warning just won't say who.
            }
            return Result.Acquired(MeetLock(path, channel, lock))
        }

        private fun readHolder(path: Path): Holder {
            val fields = runCatching { path.readLines() }.getOrDefault(emptyList())
                .mapNotNull { line -> line.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1].trim() } }
                .toMap()
            return Holder(fields["computer"]?.ifEmpty { null }, fields["user"]?.ifEmpty { null }, fields["since"]?.ifEmpty { null })
        }

        private fun computerName(): String? = ThisComputer.name

        private fun hideOnWindows(path: Path) {
            if (System.getProperty("os.name").lowercase().contains("win")) {
                runCatching { Files.setAttribute(path, "dos:hidden", true) }
            }
        }
    }
}
