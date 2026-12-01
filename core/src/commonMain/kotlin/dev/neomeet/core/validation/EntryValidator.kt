package dev.neomeet.core.validation

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.time.AgeCalculator
import dev.neomeet.core.time.CourseConverter
import dev.neomeet.core.time.SwimTime

sealed interface EntryProblem {
    data class RelayEventForIndividual(val eventNumber: Int) : EntryProblem
    data class AgeNotEligible(val age: Int, val ageGroup: AgeGroup) : EntryProblem
    data class GenderNotEligible(val eventGender: EventGender) : EntryProblem
    data class AlreadyEntered(val eventNumber: Int) : EntryProblem
    data class IndividualEntryLimitExceeded(val limit: Int) : EntryProblem
    data class NoQualifyingTime(val qualifyingTime: SwimTime) : EntryProblem
    data class SlowerThanQualifyingTime(val seedTime: SwimTime, val qualifyingTime: SwimTime) : EntryProblem
}

/** Checks whether an athlete may be entered in an individual event. */
class EntryValidator(
    private val meet: Meet,
    private val converter: CourseConverter = CourseConverter(),
) {

    /**
     * @param currentEvents events the athlete is already entered in.
     * @return all problems found; an empty list means the entry is acceptable.
     */
    fun validate(
        athlete: Athlete,
        event: Event,
        seedTime: SwimTime?,
        seedCourse: Course = meet.course,
        currentEvents: List<Event> = emptyList(),
    ): List<EntryProblem> = buildList {
        if (event.isRelay) add(EntryProblem.RelayEventForIndividual(event.number))

        val age = AgeCalculator.ageOn(athlete.birthDate, meet.ageUpDate)
        if (age !in event.ageGroup) add(EntryProblem.AgeNotEligible(age, event.ageGroup))
        if (!event.gender.accepts(athlete.gender)) add(EntryProblem.GenderNotEligible(event.gender))

        if (currentEvents.any { it.id == event.id }) add(EntryProblem.AlreadyEntered(event.number))

        meet.maxIndividualEntriesPerAthlete?.let { limit ->
            val individualCount = currentEvents.count { !it.isRelay && it.id != event.id }
            if (!event.isRelay && individualCount >= limit) add(EntryProblem.IndividualEntryLimitExceeded(limit))
        }

        event.qualifyingTime?.let { standard ->
            if (seedTime == null) {
                add(EntryProblem.NoQualifyingTime(standard))
            } else {
                val converted = converter.convert(seedTime, event.distanceIn(seedCourse), event.stroke, seedCourse, meet.course)
                if (converted > standard) add(EntryProblem.SlowerThanQualifyingTime(converted, standard))
            }
        }
    }

    private fun Event.distanceIn(course: Course): Int = converter.equivalentDistance(distance, meet.course, course)
}
