package dev.onemeet.app

import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Holds a meet's lock in a separate process, like a second copy of One Meet, until its input closes. */
object LockHolder {
    @JvmStatic fun main(args: Array<String>) {
        val result = MeetLock.acquire(Path.of(args[0]), LocalDateTime.of(2026, 12, 12, 9, 14))
        println(if (result is MeetLock.Result.Acquired) "locked" else "failed")
        System.out.flush()
        System.`in`.read()
    }
}

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MeetLockTest {
    private val dir: Path = createTempDirectory("onemeet-lock")
    private val meet = dir.resolve("Club Champs.onemeet").also { it.writeText("") }

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun aLockIsHeldUntilClosedAndThenRemoved() {
        val first = assertIs<MeetLock.Result.Acquired>(MeetLock.acquire(meet)).lock
        assertTrue(MeetLock.lockFileFor(meet).exists())
        assertEquals(".Club Champs.onemeet.lock", MeetLock.lockFileFor(meet).fileName.toString())
        assertIs<MeetLock.Result.Held>(MeetLock.acquire(meet))
        first.close()
        assertFalse(MeetLock.lockFileFor(meet).exists(), "removed when the meet closes")
        assertIs<MeetLock.Result.Acquired>(MeetLock.acquire(meet)).lock.close()
    }

    @Test fun anotherProcessHoldingTheLockIsReportedAndItsCrashFreesIt() {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val holder = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), LockHolder::class.java.name, meet.toString())
            .redirectErrorStream(true).start()
        try {
            assertEquals("locked", holder.inputReader().readLine())
            val held = assertIs<MeetLock.Result.Held>(MeetLock.acquire(meet))
            assertEquals("2026-12-12 09:14", held.holder.since, "the other copy's details can be read while it holds the lock")
            assertEquals(System.getProperty("user.name"), held.holder.user)
        } finally {
            holder.destroyForcibly().waitFor(10, TimeUnit.SECONDS) // like a crash: no clean-up
        }
        assertTrue(MeetLock.lockFileFor(meet).exists(), "a crash leaves the file behind…")
        assertIs<MeetLock.Result.Acquired>(MeetLock.acquire(meet), "…but not the lock").lock.close()
    }

    @Test fun noLockInAFolderThatCantBeWritten() {
        assertEquals(MeetLock.Result.Unavailable, MeetLock.acquire(dir.resolve("missing/folder/Meet.onemeet")))
    }

    @Test fun holderDescriptions() {
        assertEquals("on LAPTOP-7 (coach), since 2026-12-12 09:14", MeetLock.Holder("LAPTOP-7", "coach", "2026-12-12 09:14").describe())
        assertEquals("on LAPTOP-7", MeetLock.Holder("LAPTOP-7", null, null).describe())
        assertEquals("in another copy of One Meet", MeetLock.Holder(null, null, null).describe())
    }
}

/** Two controllers stand for two copies of One Meet. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class AlreadyOpenTest {
    private val dir: Path = createTempDirectory("onemeet-open-twice")
    private val path = dir.resolve("Meet.onemeet").toAbsolutePath()
    private val first = MeetController(InMemoryRecentMeets())
    private val second = MeetController(InMemoryRecentMeets())

    @AfterTest fun cleanUp() {
        first.closeMeet()
        second.closeMeet()
        dir.deleteRecursively()
    }

    @Test fun openingAMeetOpenElsewhereAsksFirst() {
        first.createFromSample(path)
        second.open(path)
        assertNull(second.file, "not opened yet")
        assertEquals(path, assertNotNull(second.alreadyOpen).path)
        second.cancelOpen()
        assertNull(second.alreadyOpen)
        assertNull(second.file)

        second.open(path)
        second.openAnyway()
        assertNotNull(second.file, "opened when the user insists")
        assertNull(second.alreadyOpen)
    }

    @Test fun onceClosedThereItOpensWithoutAsking() {
        first.createFromSample(path)
        first.closeMeet()
        second.open(path)
        assertNull(second.alreadyOpen)
        assertNotNull(second.file)
    }

    @Test fun reopeningOrSavingAsKeepsTheMeetProtected() {
        first.createFromSample(path)
        first.open(path) // the same meet again: no prompt, still locked
        assertNull(first.alreadyOpen)
        second.open(path)
        assertNotNull(second.alreadyOpen)
        second.cancelOpen()

        val moved = dir.resolve("Moved.onemeet").toAbsolutePath()
        first.saveAs(moved)
        assertFalse(MeetLock.lockFileFor(path).exists(), "the old file is free again")
        assertTrue(MeetLock.lockFileFor(moved).exists())
        second.open(path)
        assertNull(second.alreadyOpen)
        assertNotNull(second.file)
    }
}
