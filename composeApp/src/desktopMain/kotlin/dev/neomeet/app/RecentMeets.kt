package dev.neomeet.app

import java.nio.file.Path
import java.util.prefs.Preferences

/** Where the list of recently opened meet files is kept between runs. */
interface RecentMeetsStore {
    fun load(): List<Path>
    fun save(paths: List<Path>)
}

/** Stores recent meets in the per-user OS preferences (registry on Windows, plist on macOS, ~/.java on Linux). */
class PreferencesRecentMeets(
    private val node: Preferences = Preferences.userRoot().node("dev/neomeet"),
) : RecentMeetsStore {

    override fun load(): List<Path> =
        node.get(KEY, "").split('\n').filter { it.isNotBlank() }.mapNotNull { runCatching { Path.of(it) }.getOrNull() }

    override fun save(paths: List<Path>) {
        node.put(KEY, paths.joinToString("\n"))
        node.flush()
    }

    private companion object {
        const val KEY = "recentMeets"
    }
}

class InMemoryRecentMeets(private var paths: List<Path> = emptyList()) : RecentMeetsStore {
    override fun load(): List<Path> = paths
    override fun save(paths: List<Path>) {
        this.paths = paths
    }
}
