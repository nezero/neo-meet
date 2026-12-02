package dev.neomeet.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import dev.neomeet.app.ui.AboutDialog
import dev.neomeet.app.ui.AboutInfo
import dev.neomeet.data.MeetFile
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.inputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AboutTest {
    @Test fun theVersionIsTheBuildsVersion() {
        val props = Properties().apply { Path.of("../gradle.properties").inputStream().use(::load) }
        assertEquals(props.getProperty("neomeet.version"), BuildInfo.VERSION)
    }

    @Test fun detailsForSupport() {
        val info = aboutInfo(MeetController(InMemoryRecentMeets()))
        assertEquals(BuildInfo.VERSION, info.version)
        assertTrue(info.details.contains("Meet file format" to "${MeetFile.SCHEMA_VERSION}"))
        assertTrue(info.asText().startsWith("Neo Meet ${BuildInfo.VERSION}\nMeet file format: "))
    }

    @Test fun copyDetailsPutsThemOnTheClipboard() = runComposeUiTest {
        var copied: String? = null
        val clipboard = object : ClipboardManager {
            override fun getText(): AnnotatedString? = copied?.let(::AnnotatedString)
            override fun setText(annotatedString: AnnotatedString) { copied = annotatedString.text }
        }
        val info = AboutInfo("9.8.7", listOf("Java" to "21"))
        setContent { CompositionLocalProvider(LocalClipboardManager provides clipboard) { AboutDialog(info) {} } }
        onNodeWithTag("aboutVersion").assertTextEquals("Version 9.8.7")
        onNodeWithTag("copyDetails").performClick()
        assertEquals("Neo Meet 9.8.7\nJava: 21", copied)
        onNodeWithText("Copied. Paste the details into your email or report.").assertExists()
    }
}
