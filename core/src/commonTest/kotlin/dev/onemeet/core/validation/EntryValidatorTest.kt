package dev.onemeet.core.validation

import dev.onemeet.core.Fixtures
import dev.onemeet.core.Fixtures.athlete
import dev.onemeet.core.Fixtures.event
import dev.onemeet.core.Fixtures.t
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.PoolConfig
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EntryValidatorTest {
    private val meet = Meet(
        name = "Winter Invite",
        startDate = LocalDate(2026, 12, 4),
        course = Course.SCY,
        pool = PoolConfig(8),
        maxIndividualEntriesPerAthlete = 2,
    )
    private val validator = EntryValidator(meet)

    /** Born 2014-06-15 → 12 on the meet's age-up date. */
    private val twelveYearOldGirl = athlete()

    @Test fun eligibleEntryHasNoProblems() =
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, event(ageGroup = AgeGroup.range(11, 12)), t("1:05.00")))

    @Test fun ageIsComputedOnAgeUpDate() {
        val turnsThirteenDuringMeet = athlete(birthDate = LocalDate(2013, 12, 5))
        assertEquals(emptyList(), validator.validate(turnsThirteenDuringMeet, event(ageGroup = AgeGroup.range(11, 12)), null))
    }

    @Test fun tooOld() = assertEquals(
        listOf(EntryProblem.AgeNotEligible(12, AgeGroup.andUnder(10))),
        validator.validate(twelveYearOldGirl, event(ageGroup = AgeGroup.andUnder(10)), null),
    )

    @Test fun wrongGender() = assertEquals(
        listOf(EntryProblem.GenderNotEligible(EventGender.MALE)),
        validator.validate(twelveYearOldGirl, event(gender = EventGender.MALE), null),
    )

    @Test fun mixedEventsAcceptAnyone() {
        assertEquals(emptyList(), validator.validate(athlete(gender = Gender.MALE), event(gender = EventGender.MIXED), null))
    }

    @Test fun relayEventsAreNotIndividualEntries() =
        assertTrue(EntryProblem.RelayEventForIndividual(1) in validator.validate(twelveYearOldGirl, event(isRelay = true, distance = 200), null))

    @Test fun duplicateEntry() {
        val e = event()
        assertTrue(EntryProblem.AlreadyEntered(1) in validator.validate(twelveYearOldGirl, e, null, currentEvents = listOf(e)))
    }

    @Test fun individualLimit() {
        val current = listOf(event(number = 2), event(number = 3))
        assertEquals(
            listOf(EntryProblem.IndividualEntryLimitExceeded(2)),
            validator.validate(twelveYearOldGirl, event(number = 4), null, currentEvents = current),
        )
    }

    @Test fun relaysDoNotCountTowardIndividualLimit() {
        val current = listOf(event(number = 2), event(number = 3, isRelay = true, distance = 200))
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, event(number = 4), null, currentEvents = current))
    }

    @Test fun eventsInAllCountRelays() {
        val v = EntryValidator(meet.copy(maxIndividualEntriesPerAthlete = null, maxEventsPerAthlete = 2))
        val relay = event(number = 9, isRelay = true, distance = 200)
        assertEquals(listOf(EntryProblem.TotalEntryLimitExceeded(2)), v.validate(twelveYearOldGirl, event(number = 4), null, currentEvents = listOf(event(number = 2)), relayEvents = listOf(relay)))
        assertEquals(emptyList(), v.validate(twelveYearOldGirl, event(number = 4), null, currentEvents = listOf(event(number = 2))))
        assertEquals(emptyList(), v.validate(twelveYearOldGirl, event(number = 4), null, currentEvents = listOf(event(number = 4)), relayEvents = listOf(relay)).filterIsInstance<EntryProblem.TotalEntryLimitExceeded>(), "another round of the same event doesn't count")
    }

    @Test fun qualifyingTimeRequiresATime() {
        val e = event(qualifyingTime = t("1:10.00"))
        assertEquals(listOf(EntryProblem.NoQualifyingTime(t("1:10.00"))), validator.validate(twelveYearOldGirl, e, null))
    }

    @Test fun qualifyingTimeMet() {
        val e = event(qualifyingTime = t("1:10.00"))
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, e, t("1:10.00")))
    }

    @Test fun cutoffTimeMeansSlowerThan() {
        val e = event(qualifyingTime = t("1:10.00")).copy(cutoffTime = t("1:00.00"))
        assertEquals(listOf(EntryProblem.NotSlowerThanCutoff(t("1:00.00"), t("1:00.00"))), validator.validate(twelveYearOldGirl, e, t("1:00.00")))
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, e, t("1:00.01")))
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, e.copy(qualifyingTime = null), null), "NT is slower than any cut-off")
    }

    @Test fun qualifyingTimeNotMet() {
        val e = event(qualifyingTime = t("1:10.00"))
        assertEquals(
            listOf(EntryProblem.SlowerThanQualifyingTime(t("1:10.01"), t("1:10.00"))),
            validator.validate(twelveYearOldGirl, e, t("1:10.01")),
        )
    }

    @Test fun seedTimesFromOtherCoursesAreConverted() {
        val e = event(qualifyingTime = t("1:10.00"))
        // 1:05.00 LCM is roughly 57.9 SCY — qualifies.
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, e, t("1:05.00"), seedCourse = Course.LCM))
        // 1:20.00 LCM is roughly 1:11.4 SCY — does not.
        assertTrue(validator.validate(twelveYearOldGirl, e, t("1:20.00"), seedCourse = Course.LCM).single() is EntryProblem.SlowerThanQualifyingTime)
    }

    @Test fun reportsEveryProblemAtOnce() {
        val boy = athlete(gender = Gender.MALE, birthDate = LocalDate(2008, 1, 1))
        val problems = validator.validate(boy, event(ageGroup = AgeGroup.andUnder(10), qualifyingTime = t("1:00.00")), null)
        assertEquals(3, problems.size)
    }

    @Test fun fixturesAreConsistent() = assertEquals(Fixtures.EVENT_ID, Fixtures.entry("x").eventId)
}

class DailyAndSessionLimitTest {
    private val sat = kotlinx.datetime.LocalDate(2026, 12, 12)
    private val sun = kotlinx.datetime.LocalDate(2026, 12, 13)
    private val meet = dev.onemeet.core.model.Meet(
        "M", sat, endDate = sun, course = dev.onemeet.core.model.Course.SCY, pool = dev.onemeet.core.model.PoolConfig(8),
        maxIndividualEntriesPerDay = 2,
    )
    private val athlete = dev.onemeet.core.model.Athlete(dev.onemeet.core.model.AthleteId("a"), "A", "B", dev.onemeet.core.model.Gender.FEMALE, kotlinx.datetime.LocalDate(2014, 1, 1), dev.onemeet.core.model.TeamId("T"))
    private fun event(n: Int, relay: Boolean = false) = dev.onemeet.core.model.Event(
        dev.onemeet.core.model.EventId("e$n"), n, dev.onemeet.core.model.EventGender.FEMALE, dev.onemeet.core.model.AgeGroup.OPEN,
        if (relay) 200 else 50, dev.onemeet.core.model.Stroke.FREESTYLE, isRelay = relay,
    )
    private val events = (1..7).map { event(it) } + event(8, relay = true)
    private fun ids(vararg n: Int) = n.map { dev.onemeet.core.model.EventId("e$it") }
    private val am = dev.onemeet.core.model.Session(dev.onemeet.core.model.SessionId("am"), 1, sat, "Morning", eventIds = ids(1, 2, 8), maxIndividualEntries = 1)
    private val pm = dev.onemeet.core.model.Session(dev.onemeet.core.model.SessionId("pm"), 2, sat, eventIds = ids(3, 4))
    private val sunday = dev.onemeet.core.model.Session(dev.onemeet.core.model.SessionId("su"), 3, sun, eventIds = ids(5))
    private val schedule = dev.onemeet.core.model.Schedule(listOf(am, pm, sunday), events)
    private fun check(event: Int, vararg current: Int) =
        EntryValidator(meet).validate(athlete, events[event - 1], null, currentEvents = current.map { events[it - 1] }, schedule = schedule)

    @Test fun perSession() {
        assertEquals(listOf<EntryProblem>(EntryProblem.SessionEntryLimitExceeded(1, "Session 1: Morning")), check(2, 1))
        assertEquals(emptyList(), check(2, 8), "relays don't count")
        assertEquals(listOf<EntryProblem>(EntryProblem.AlreadyEntered(2)), check(2, 2), "the same event isn't counted against the limit")
    }

    @Test fun perDay() {
        assertEquals(listOf<EntryProblem>(EntryProblem.DailyEntryLimitExceeded(2, sat)), check(4, 1, 3))
        assertEquals(emptyList(), check(5, 1, 3), "another day")
        assertEquals(emptyList(), check(6, 1, 3, 4), "events in no session have no day")
        assertEquals(emptyList(), EntryValidator(meet).validate(athlete, events[3], null, currentEvents = listOf(events[0], events[2])), "without the schedule, no day limits")
    }
}
