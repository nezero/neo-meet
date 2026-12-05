package dev.onemeet.app

import dev.onemeet.core.model.Course
import dev.onemeet.core.model.NameFormat
import dev.onemeet.core.time.DateStyle
import java.util.prefs.Preferences

/** Where [AppPreferences] are kept between runs. */
interface AppPreferencesStore {
    fun load(): AppPreferences
    fun save(preferences: AppPreferences)
}

/**
 * Stores the preferences in the per-user OS preferences. Unknown or broken values fall back to the
 * defaults; until a date style is chosen, it's the usual one in [country] (the computer's).
 */
class OsAppPreferences(
    private val node: Preferences = Preferences.userRoot().node("dev/onemeet/preferences"),
    private val country: String = java.util.Locale.getDefault().country,
) : AppPreferencesStore {
    override fun load(): AppPreferences {
        val d = AppPreferences()
        return AppPreferences(
            nameFormat = NameFormat.entries.firstOrNull { it.name == node.get(NAME_FORMAT, "") } ?: d.nameFormat,
            theme = ThemeChoice.entries.firstOrNull { it.name == node.get(THEME, "") } ?: d.theme,
            defaultCourse = Course.entries.firstOrNull { it.name == node.get(COURSE, "") } ?: d.defaultCourse,
            defaultLanes = node.getInt(LANES, d.defaultLanes).takeIf { it in AppPreferences.LANE_RANGE } ?: d.defaultLanes,
            dateStyle = DateStyle.entries.firstOrNull { it.name == node.get(DATES, "") } ?: DateStyle.forCountry(country),
        )
    }

    override fun save(preferences: AppPreferences) {
        node.put(NAME_FORMAT, preferences.nameFormat.name)
        node.put(THEME, preferences.theme.name)
        node.put(COURSE, preferences.defaultCourse.name)
        node.putInt(LANES, preferences.defaultLanes)
        node.put(DATES, preferences.dateStyle.name)
        node.flush()
    }

    private companion object {
        const val NAME_FORMAT = "nameFormat"
        const val THEME = "theme"
        const val COURSE = "defaultCourse"
        const val LANES = "defaultLanes"
        const val DATES = "dateStyle"
    }
}

class InMemoryAppPreferences(private var preferences: AppPreferences = AppPreferences()) : AppPreferencesStore {
    override fun load() = preferences
    override fun save(preferences: AppPreferences) {
        this.preferences = preferences
    }
}
