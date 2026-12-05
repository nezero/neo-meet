package dev.onemeet.core.model

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * Starts a new meet from an earlier one: its settings, events, sessions, records and time standards,
 * with every date moved to the new start date. Teams, athletes, entries and results stay behind;
 * events lose their "official" mark.
 */
object MeetTemplate {
    fun from(old: MeetSnapshot, name: String, startDate: LocalDate): MeetSnapshot {
        val shift = old.meet.startDate.daysUntil(startDate)
        fun LocalDate.moved() = plus(shift, DateTimeUnit.DAY)
        val oldMeet = old.meet
        val ageUp = when {
            oldMeet.ageUpDate == oldMeet.startDate -> startDate
            // Masters (and others) taking ages on December 31 keep doing so in the new year.
            oldMeet.ageUpDate.month.ordinal == 11 && oldMeet.ageUpDate.day == 31 -> LocalDate(startDate.year, 12, 31)
            else -> oldMeet.ageUpDate.moved()
        }
        return MeetSnapshot(
            meet = oldMeet.copy(name = name.trim(), startDate = startDate, endDate = oldMeet.endDate.moved(), ageUpDate = ageUp),
            events = old.events.map { it.copy(official = false) },
            sessions = old.sessions.map { it.copy(day = it.day.moved()) },
            records = old.records,
            standards = old.standards,
        )
    }

    /** The new meet's suggested start: the same weekday, 52 weeks later. */
    fun nextStart(old: Meet): LocalDate = old.startDate.plus(364, DateTimeUnit.DAY)

    /** The old name with its year moved on ("Winter Invitational 2026" → "… 2027"), else "… (next)". */
    fun nextName(old: Meet, newStart: LocalDate): String {
        val year = old.startDate.year.toString()
        return if (year in old.name) old.name.replace(year, newStart.year.toString()) else "${old.name} (next)"
    }
}
