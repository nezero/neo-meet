package dev.neomeet.app

import dev.neomeet.core.model.Course
import dev.neomeet.core.model.NameFormat

/** Light or dark colours, or whatever the computer uses. */
enum class ThemeChoice(val label: String) {
    SYSTEM("Like this computer"),
    LIGHT("Light"),
    DARK("Dark"),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }
}

/**
 * Preferences of this computer (not of a meet): how names and dates are shown, the colour theme, and the
 * course and number of lanes a new meet starts with.
 */
data class AppPreferences(
    val nameFormat: NameFormat = NameFormat.LAST_FIRST,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val defaultCourse: Course = Course.SCY,
    val defaultLanes: Int = DEFAULT_LANES,
    /** How dates are typed and shown. */
    val dateStyle: dev.neomeet.core.time.DateStyle = dev.neomeet.core.time.DateStyle.ISO,
) {
    init {
        require(defaultLanes in LANE_RANGE) { "A pool has $LANE_RANGE lanes" }
    }

    companion object {
        const val DEFAULT_LANES = 8
        val LANE_RANGE = 1..12
    }
}
