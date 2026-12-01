package dev.neomeet.app

import java.awt.Desktop
import java.net.URI
import java.nio.file.Path

/** Opens web pages and folders with the operating system's default program. */
object SystemOpener {
    /** Opens [uri] in the default browser. Throws if that isn't possible. */
    fun browse(uri: URI) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(uri)
            return
        }
        platformOpen(uri.toString())
    }

    /** Opens a folder in the file manager. Throws if that isn't possible. */
    fun openFolder(folder: Path) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(folder.toFile())
            return
        }
        platformOpen(folder.toString())
    }

    // Some Linux desktops don't support java.awt.Desktop; fall back to the platform opener.
    private fun platformOpen(target: String) {
        val os = System.getProperty("os.name").lowercase()
        val command = when {
            "win" in os -> listOf("rundll32", "url.dll,FileProtocolHandler", target)
            "mac" in os -> listOf("open", target)
            else -> listOf("xdg-open", target)
        }
        ProcessBuilder(command).start()
    }
}
