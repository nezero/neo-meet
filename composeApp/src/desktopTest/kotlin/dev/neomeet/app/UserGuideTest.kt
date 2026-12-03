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

    @Test fun everyScreensHelpPageAndSectionExist() {
        val content = Path.of("../userguide/content")
        for (screen in Screen.entries) {
            val page = screen.helpPage.substringBefore('#').removeSuffix(".html") + ".md"
            val markdown = content.resolve(page)
            assertTrue(kotlin.io.path.Path(markdown.toString()).toFile().exists(), "${screen.label}: $page")
            val anchor = screen.helpPage.substringAfter('#', "")
            if (anchor.isNotEmpty()) {
                val slugs = markdown.toFile().readLines().filter { it.startsWith("#") }.map { line ->
                    line.trimStart('#').trim().lowercase().filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.replace(' ', '-')
                }
                assertTrue(anchor in slugs, "${screen.label}: no section #$anchor in $page")
            }
        }
    }

    @Test fun pageAddressesKeepTheirSection() {
        val dir = createTempDirectory("guide")
        try {
            val index = dir.resolve("index.html")
            val uri = UserGuide.pageUri("run.html#places", index)!!.toString()
            assertTrue(uri.endsWith("/run.html#places"), uri)
            assertNull(UserGuide.pageUri("run.html", null))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun controllerShowsReportedErrors() {
        val controller = MeetController(InMemoryRecentMeets())
        controller.reportError("boom")
        assertEquals("boom", controller.error)
    }
}
