package dev.neomeet.app

import java.awt.Desktop
import java.net.URI
import java.nio.file.Path
import kotlin.io.path.exists

/** Opens the user guide that is bundled with the app (built from userguide/content). */
object UserGuide {
    /** Set by Compose Desktop for both `./gradlew run` and installed apps. */
    private const val RESOURCES_DIR_PROPERTY = "compose.application.resources.dir"

    /** The guide's start page, or `null` if this build doesn't include the guide. */
    fun indexPage(resourcesDir: String? = System.getProperty(RESOURCES_DIR_PROPERTY)): Path? =
        resourcesDir?.let { Path.of(it, "userguide", "index.html") }?.takeIf { it.exists() }

    /** Opens the guide in the default browser. Returns an error message, or `null` on success. */
    fun open(page: Path? = indexPage()): String? {
        page ?: return "The user guide isn't included in this build of Neo Meet."
        return try {
            browse(page.toUri())
            null
        } catch (e: Exception) {
            "Couldn't open the user guide in a web browser (${e.message}). You can open it directly: $page"
        }
    }

    private fun browse(uri: URI) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(uri)
            return
        }
        // Some Linux desktops don't support java.awt.Desktop; fall back to the platform opener.
        val os = System.getProperty("os.name").lowercase()
        val command = when {
            "win" in os -> listOf("rundll32", "url.dll,FileProtocolHandler", uri.toString())
            "mac" in os -> listOf("open", uri.toString())
            else -> listOf("xdg-open", uri.toString())
        }
        ProcessBuilder(command).start()
    }
}
