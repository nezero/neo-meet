package dev.neomeet.core.validation

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.Schedule
import kotlinx.datetime.LocalDate
import dev.neomeet.core.time.AgeCalculator
import dev.neomeet.core.time.CourseConverter
import dev.neomeet.core.time.SwimTime

sealed interface EntryProblem {
    data class RelayEventForIndividual(val eventNumber: Int) : EntryProblem
    data class AgeNotEligible(val age: Int, val ageGroup: AgeGroup) : EntryProblem
    data class GenderNotEligible(val eventGender: EventGender) : EntryProblem
    data class AlreadyEntered(val eventNumber: Int) : EntryProblem
    data class IndividualEntryLimitExceeded(val limit: Int) : EntryProblem
    /** Over the limit of events in all, individual events and relays ([Meet.maxEventsPerAthlete]). */
    data class TotalEntryLimitExceeded(val limit: Int) : EntryProblem
    data class DailyEntryLimitExceeded(val limit: Int, val day: LocalDate) : EntryProblem
    data class SessionEntryLimitExceeded(val limit: Int, val session: String) : EntryProblem
    data class NoQualifyingTime(val qualifyingTime: SwimTime) : EntryProblem
    data class SlowerThanQualifyingTime(val seedTime: SwimTime, val qualifyingTime: SwimTime) : EntryProblem
    data class NotSlowerThanCutoff(val seedTime: SwimTime, val cutoffTime: SwimTime) : EntryProblem
}

/** Checks whether an athlete may be entered in an individual event. */
class EntryValidator(
    private val meet: Meet,
    private val converter: CourseConverter = CourseConverter(),
) {

    /**
     * @param currentEvents events the athlete is already entered in.
     * @param relayEvents relay events the athlete swims a leg of, for the limit of events in all.
     * @param schedule the meet's sessions, for the per-day and per-session limits (only events in a
     *   session have a day; others don't count towards those limits).
     * @return all problems found; an empty list means the entry is acceptable.
     */
    fun validate(
        athlete: Athlete,
        event: Event,
        seedTime: SwimTime?,
        seedCourse: Course = meet.course,
        currentEvents: List<Event> = emptyList(),
        schedule: Schedule? = null,
        relayEvents: List<Event> = emptyList(),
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

        meet.maxEventsPerAthlete?.let { limit ->
            if (!event.isRelay && Limits.eventsInAll(currentEvents + relayEvents, except = event) >= limit) add(EntryProblem.TotalEntryLimitExceeded(limit))
        }

        val session = schedule?.sessionOf(event.id)
        if (!event.isRelay && session != null) {
            val others = currentEvents.filter { !it.isRelay && it.id != event.id }.mapNotNull { schedule.sessionOf(it.id) }
            meet.maxIndividualEntriesPerDay?.let { limit ->
                if (others.count { it.day == session.day } >= limit) add(EntryProblem.DailyEntryLimitExceeded(limit, session.day))
            }
            session.maxIndividualEntries?.let { limit ->
                if (others.count { it.id == session.id } >= limit) add(EntryProblem.SessionEntryLimitExceeded(limit, session.title))
            }
        }

        event.qualifyingTime?.let { standard ->
            if (seedTime == null) {
                add(EntryProblem.NoQualifyingTime(standard))
            } else {
                val converted = converter.convert(seedTime, event.distanceIn(seedCourse), event.stroke, seedCourse, meet.course)
                if (converted > standard) add(EntryProblem.SlowerThanQualifyingTime(converted, standard))
            }
        }
        // A "slower than" event: the swimmer mustn't have made the cut-off already.
        event.cutoffTime?.let { cutoff ->
            if (seedTime != null) {
                val converted = converter.convert(seedTime, event.distanceIn(seedCourse), event.stroke, seedCourse, meet.course)
                if (converted <= cutoff) add(EntryProblem.NotSlowerThanCutoff(converted, cutoff))
            }
        }
    }

    private fun Event.distanceIn(course: Course): Int = converter.equivalentDistance(distance, meet.course, course)
}

/** Counting rules shared by entry warnings and the meet check. */
object Limits {
    /**
     * How many events [events] are, for [Meet.maxEventsPerAthlete]: rounds of one event (prelims, semis,
     * finals, same number) count once, and [except] (the event being entered) doesn't count.
     */
    fun eventsInAll(events: List<Event>, except: Event? = null): Int =
        events.filter { except == null || it.number != except.number }.map { it.number }.distinct().size
}
