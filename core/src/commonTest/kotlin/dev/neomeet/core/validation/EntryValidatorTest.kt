package dev.neomeet.core.validation

import dev.neomeet.core.Fixtures
import dev.neomeet.core.Fixtures.athlete
import dev.neomeet.core.Fixtures.event
import dev.neomeet.core.Fixtures.t
import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.PoolConfig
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

    @Test fun qualifyingTimeRequiresATime() {
        val e = event(qualifyingTime = t("1:10.00"))
        assertEquals(listOf(EntryProblem.NoQualifyingTime(t("1:10.00"))), validator.validate(twelveYearOldGirl, e, null))
    }

    @Test fun qualifyingTimeMet() {
        val e = event(qualifyingTime = t("1:10.00"))
        assertEquals(emptyList(), validator.validate(twelveYearOldGirl, e, t("1:10.00")))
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
