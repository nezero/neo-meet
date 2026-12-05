package dev.onemeet.core.model

import dev.onemeet.core.time.SwimTime

/**
 * A time standard (cut), e.g. the "AAAA" time for Girls 11-12 50 Yard Freestyle. [set] names the list
 * it belongs to ("AAAA", "Sectionals", "Champs"…). A swim at or under the time achieves it.
 */
data class TimeStandard(
    val id: StandardId,
    val set: String,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean,
    val course: Course,
    val time: SwimTime,
) {
    init {
        require(set.isNotBlank()) { "A standard belongs to a set, e.g. AAAA" }
        require(distance > 0)
    }

    /** Whether this is a standard for [event] swum in [course]. */
    fun appliesTo(event: Event, course: Course): Boolean =
        this.course == course && gender == event.gender && ageGroup == event.ageGroup &&
            distance == event.distance && stroke == event.stroke && isRelay == event.isRelay
}

object Standards {
    /** The standards for [event] in [course], hardest (fastest) first. */
    fun forEvent(standards: List<TimeStandard>, event: Event, course: Course): List<TimeStandard> =
        standards.filter { it.appliesTo(event, course) }.sortedBy { it.time.hundredths }

    /** The standards [time] achieves (at or under the standard's time), hardest first. */
    fun achievedBy(time: SwimTime, standards: List<TimeStandard>): List<TimeStandard> =
        standards.filter { time <= it.time }.sortedBy { it.time.hundredths }
}
