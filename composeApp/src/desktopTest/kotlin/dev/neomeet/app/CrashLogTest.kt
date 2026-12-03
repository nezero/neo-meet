package dev.neomeet.app

import java.nio.file.Path
import java.time.LocalDateTime
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class CrashLogTest {
    private val dir: Path = createTempDirectory("neomeet-crash")
    private val log = CrashLog(dir.resolve("Logs")) { LocalDateTime.of(2026, 12, 12, 9, 14, 2) }

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun crashesAreLoggedAndShownOnceAtTheNextStart() {
        assertNull(log.takeUnseen())
        log.record(IllegalStateException("boom"), "AWT-EventQueue-0")
        val report = log.takeUnseen()!!
        assertTrue(report.startsWith("=== 2026-12-12 09:14:02 · Neo Meet ${BuildInfo.VERSION}"), report)
        assertTrue("thread AWT-EventQueue-0" in report && "IllegalStateException: boom" in report)
        assertNull(log.takeUnseen(), "shown once")
        log.record(RuntimeException("again"), "main")
        assertTrue("boom" in log.file.readText() && "again" in log.file.readText(), "the log keeps earlier reports")
    }

    @Test fun theLogStaysSmall() {
        repeat(400) { log.record(RuntimeException("x".repeat(5000)), "main") }
        assertTrue(log.size <= CrashLog.MAX_SIZE)
        assertTrue(log.file.readText().endsWith(log.takeUnseen()!!), "the newest report is kept")
    }

    @Test fun uncaughtErrorsGoToTheLogThenToTheOldHandler() {
        val old = Thread.getDefaultUncaughtExceptionHandler()
        var passedOn: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> passedOn = e }
        try {
            log.install()
            val thread = Thread { throw IllegalArgumentException("unhandled") }
            thread.start()
            thread.join()
            assertEquals("unhandled", passedOn?.message)
            assertTrue("unhandled" in log.takeUnseen()!!)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(old)
        }
    }
}
