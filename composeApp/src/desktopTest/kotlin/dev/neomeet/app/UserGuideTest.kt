package dev.neomeet.app

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalPathApi::class)
class UserGuideTest {
    @Test fun findsBundledGuide() {
        val dir = createTempDirectory("resources")
        try {
            val index = dir.resolve("userguide").createDirectories().resolve("index.html").also { it.writeText("<html>") }
            assertEquals(index, UserGuide.indexPage(dir.toString()))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun noGuideWhenResourcesMissing() {
        assertNull(UserGuide.indexPage(null))
        assertNull(UserGuide.indexPage(Path.of("/definitely/not/here").toString()))
    }

    @Test fun openWithoutGuideReportsError() {
        val message = UserGuide.open(page = null)
        assertNotNull(message)
        assertTrue("isn't included" in message)
    }

    @Test fun controllerShowsReportedErrors() {
        val controller = MeetController(InMemoryRecentMeets())
        controller.reportError("boom")
        assertEquals("boom", controller.error)
    }
}
