package dev.neomeet.core.model

import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/**
 * A record to beat, e.g. the meet record for Girls 11-12 50 Yard Freestyle. [set] names the list it
 * belongs to ("Meet", "Pool", "Team", "LSC"…), so a meet can track several.
 */
data class SwimRecord(
    val id: RecordId,
    val set: String,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean,
    val course: Course,
    val time: SwimTime,
    /** Who holds it (a swimmer, or a relay's team). */
    val holder: String = "",
    val team: String = "",
    val date: LocalDate? = null,
) {
    init {
        require(set.isNotBlank()) { "A record belongs to a set, e.g. Meet" }
        require(distance > 0)
    }

    /** Whether this is a record for [event] swum in [course]. */
    fun appliesTo(event: Event, course: Course): Boolean =
        this.course == course && gender == event.gender && ageGroup == event.ageGroup &&
            distance == event.distance && stroke == event.stroke && isRelay == event.isRelay

    /** "Meet record 1:02.34, Ava Adams (AQ), 2024-12-14". */
    fun describe(): String = "$set record ${time.format()}" +
        listOfNotNull(holder.ifBlank { null }?.let { h -> if (team.isBlank()) h else "$h ($team)" }, date?.toString()).joinToString(", ", prefix = ", ").let { if (holder.isBlank() && date == null) "" else it }
}

object Records {
    /** The records for [event] in [course], fastest set first. */
    fun forEvent(records: List<SwimRecord>, event: Event, course: Course): List<SwimRecord> =
        records.filter { it.appliesTo(event, course) }.sortedBy { it.time.hundredths }

    /** The records [time] breaks (strictly faster; equalling a record doesn't break it). */
    fun brokenBy(time: SwimTime, records: List<SwimRecord>): List<SwimRecord> = records.filter { time < it.time }
}
