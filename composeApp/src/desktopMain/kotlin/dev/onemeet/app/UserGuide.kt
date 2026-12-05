package dev.onemeet.app

import java.nio.file.Path
import kotlin.io.path.exists

/** Opens the user guide that is bundled with the app (built from userguide/content). */
object UserGuide {
    /** Set by Compose Desktop for both `./gradlew run` and installed apps. */
    private const val RESOURCES_DIR_PROPERTY = "compose.application.resources.dir"

    /** The guide's start page, or `null` if this build doesn't include the guide. */
    fun indexPage(resourcesDir: String? = System.getProperty(RESOURCES_DIR_PROPERTY)): Path? =
        resourcesDir?.let { Path.of(it, "userguide", "index.html") }?.takeIf { it.exists() }

    /** The address of a guide page, e.g. "run.html" or "main-window.html#events"; `null` without the guide. */
    fun pageUri(page: String, index: Path? = indexPage()): java.net.URI? {
        val file = index?.resolveSibling(page.substringBefore('#')) ?: return null
        val anchor = page.substringAfter('#', "")
        return java.net.URI(file.toUri().toString() + if (anchor.isEmpty()) "" else "#$anchor")
    }

    /** Opens one page of the guide (at a section, after '#'). Returns an error message, or `null`. */
    fun openPage(page: String): String? {
        val uri = pageUri(page) ?: return "The user guide isn't included in this build of One Meet."
        return try {
            SystemOpener.browse(uri)
            null
        } catch (e: Exception) {
            "Couldn't open the user guide in a web browser (${e.message}). You can open it directly: $uri"
        }
    }

    /** Opens the guide in the default browser. Returns an error message, or `null` on success. */
    fun open(page: Path? = indexPage()): String? {
        page ?: return "The user guide isn't included in this build of One Meet."
        return try {
            SystemOpener.browse(page.toUri())
            null
        } catch (e: Exception) {
            "Couldn't open the user guide in a web browser (${e.message}). You can open it directly: $page"
        }
    }
}
