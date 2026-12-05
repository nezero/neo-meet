package dev.onemeet.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.core.time.DateStyle
import kotlinx.datetime.LocalDate

/**
 * How this computer types and shows dates (a preference, see [AppPreferences.dateStyle]). Forms read and
 * fill in dates this way; screens and printouts show them this way. It's state, so a change redraws them.
 */
object DateSetting {
    var style: DateStyle by mutableStateOf(DateStyle.ISO)
}

/** The date as this computer shows dates ([DateSetting.style]). */
fun LocalDate.shown(): String = DateSetting.style.format(this)
