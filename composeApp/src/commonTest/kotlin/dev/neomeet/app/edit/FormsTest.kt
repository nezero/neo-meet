package dev.neomeet.app.edit

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun <T> FormResult<T>.value(): T = assertIs<FormResult.Valid<T>>(this).value
private fun FormResult<*>.errors(): Map<String, String> = assertIs<FormResult.Invalid>(this).errors

class MeetFormTest {
    private val valid = MeetForm(name = "Winter Open", startDate = "2026-12-12", endDate = "2026-12-13", laneCount = "8")

    @Test fun validFormBuildsMeet() {
        val meet = valid.copy(excludedLanes = "1, 8", maxIndividualEntries = "4", course = Course.LCM).validate().value()
        assertEquals("Winter Open", meet.name)
        assertEquals(LocalDate(2026, 12, 13), meet.endDate)
        assertEquals(LocalDate(2026, 12, 12), meet.ageUpDate, "blank age-up date defaults to the start date")
        assertEquals(Course.LCM, meet.course)
        assertEquals(listOf(2, 3, 4, 5, 6, 7), meet.pool.usableLanes)
        assertEquals(4, meet.maxIndividualEntriesPerAthlete)
    }

    @Test fun blankEndDateMeansOneDayMeet() {
        val meet = valid.copy(endDate = "").validate().value()
        assertEquals(meet.startDate, meet.endDate)
    }

    @Test fun roundTripsThroughOf() {
        val meet = Meet("M", LocalDate(2026, 1, 2), LocalDate(2026, 1, 3), Course.SCM, PoolConfig(10, 0, setOf(0, 9)), LocalDate(2025, 12, 31), 3)
        assertEquals(meet, MeetForm.of(meet).validate().value())
    }

    @Test fun reportsEveryProblem() {
        val errors = MeetForm(name = " ", startDate = "12/12/2026", laneCount = "20", excludedLanes = "x", maxIndividualEntries = "0").validate().errors()
        assertEquals(setOf(MeetForm.NAME_FIELD, MeetForm.START_FIELD, MeetForm.LANES_FIELD, MeetForm.EXCLUDED_FIELD, MeetForm.MAX_ENTRIES_FIELD), errors.keys)
        assertTrue(errors.getValue(MeetForm.START_FIELD).contains("YYYY-MM-DD"))
    }

    @Test fun endBeforeStartIsRejected() {
        assertTrue(MeetForm.END_FIELD in valid.copy(endDate = "2026-12-01").validate().errors())
    }

    @Test fun excludedLanesMustBeInThePoolAndLeaveOneLane() {
        assertTrue(valid.copy(excludedLanes = "9").validate().errors().getValue(MeetForm.EXCLUDED_FIELD).contains("Lane 9"))
        assertTrue(valid.copy(laneCount = "2", excludedLanes = "1 2").validate().errors().getValue(MeetForm.EXCLUDED_FIELD).contains("At least one"))
        assertTrue(valid.copy(firstLane = 0, excludedLanes = "8").validate().errors().containsKey(MeetForm.EXCLUDED_FIELD))
    }
}

class TeamFormTest {
    @Test fun trimsAndBlankRegionIsNull() {
        val team = TeamForm(" AQ ", " Aqua Comets ", "  ").validate(TeamId("t")).value()
        assertEquals("AQ", team.code)
        assertEquals("Aqua Comets", team.name)
        assertNull(team.lsc)
    }

    @Test fun codeRules() {
        assertEquals(setOf(TeamForm.CODE_FIELD, TeamForm.NAME_FIELD), TeamForm("", "").validate(TeamId("t")).errors().keys)
        assertTrue(TeamForm("TOOLONG", "x").validate(TeamId("t")).errors().containsKey(TeamForm.CODE_FIELD))
        assertTrue(TeamForm("A Q", "x").validate(TeamId("t")).errors().getValue(TeamForm.CODE_FIELD).contains("spaces"))
    }
}

class AthleteFormTest {
    private val meet = Meet("M", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(8))
    private val valid = AthleteForm("Ava", "Adams", "", Gender.FEMALE, "2014-03-01", TeamId("AQ"), " USA123 ")

    @Test fun validFormBuildsAthlete() {
        val a = valid.validate(AthleteId("a"), meet).value()
        assertEquals(LocalDate(2014, 3, 1), a.birthDate)
        assertNull(a.preferredName)
        assertEquals("USA123", a.registrationId)
        assertEquals(a, AthleteForm.of(a).validate(AthleteId("a"), meet).value())
    }

    @Test fun requiredFields() {
        assertEquals(
            setOf(AthleteForm.FIRST_FIELD, AthleteForm.LAST_FIELD, AthleteForm.GENDER_FIELD, AthleteForm.BIRTH_FIELD, AthleteForm.TEAM_FIELD),
            AthleteForm().validate(AthleteId("a"), meet).errors().keys,
        )
    }

    @Test fun birthDateAfterMeetStartIsRejected() {
        assertTrue(valid.copy(birthDate = "2026-12-13").validate(AthleteId("a"), meet).errors().containsKey(AthleteForm.BIRTH_FIELD))
        assertTrue(valid.copy(birthDate = "2014-02-30").validate(AthleteId("a"), meet).errors().containsKey(AthleteForm.BIRTH_FIELD))
    }
}

class EventFormTest {
    private val id = EventId("e")

    @Test fun validIndividualEvent() {
        val e = EventForm("7", EventGender.FEMALE, "11", "12", "100", Stroke.BREASTSTROKE, qualifyingTime = "1:25.00").validate(id, Course.SCY).value()
        assertEquals(Event(id, 7, EventGender.FEMALE, AgeGroup(11, 12), 100, Stroke.BREASTSTROKE, qualifyingTime = SwimTime.of(1, 25)), e)
        assertEquals("Girls 11-12 100 Yard Breaststroke", e.title(Course.SCY))
    }

    @Test fun blankAgesAreOpenEnded() {
        val e = EventForm("1", EventGender.MALE, "", "8", "25", Stroke.FREESTYLE).validate(id, Course.SCY).value()
        assertEquals(AgeGroup.andUnder(8), e.ageGroup)
    }

    @Test fun roundTripsThroughOf() {
        val e = Event(id, 3, EventGender.MIXED, AgeGroup.OPEN, 400, Stroke.MEDLEY, isRelay = true, round = Round.FINAL, qualifyingTime = SwimTime.of(4, 1, 99))
        assertEquals(e, EventForm.of(e).validate(id, Course.SCY).value())
    }

    @Test fun distanceMustFitThePool() {
        assertTrue(EventForm("1", distance = "25").validate(id, Course.LCM).errors().getValue(EventForm.DISTANCE_FIELD).contains("50 m"))
        assertTrue(EventForm("1", distance = "100", isRelay = true).validate(id, Course.LCM).errors().getValue(EventForm.DISTANCE_FIELD).contains("Each leg"))
        assertTrue(EventForm("1", distance = "150", isRelay = true).validate(id, Course.SCY).errors().getValue(EventForm.DISTANCE_FIELD).contains("four"))
        assertTrue(EventForm("1", distance = "50", stroke = Stroke.MEDLEY).validate(id, Course.SCY).errors().getValue(EventForm.DISTANCE_FIELD).contains("medley"))
        EventForm("1", distance = "100", stroke = Stroke.MEDLEY, isRelay = true).validate(id, Course.SCY).value()
    }

    @Test fun numberAgesAndTimeProblems() {
        val errors = EventForm("0", minAge = "13", maxAge = "12", distance = "abc", qualifyingTime = "fast").validate(id, Course.SCY).errors()
        assertEquals(setOf(EventForm.NUMBER_FIELD, EventForm.MAX_AGE_FIELD, EventForm.DISTANCE_FIELD, EventForm.QUALIFYING_FIELD), errors.keys)
    }

    @Test fun nextNumbersAfterTheLastEvent() {
        assertEquals("1", EventForm.next(emptyList()).number)
        assertEquals("13", EventForm.next(listOf(Event(id, 12, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.FREESTYLE))).number)
    }
}

class EntryFormTest {
    private val individual = Event(EventId("e1"), 1, EventGender.FEMALE, AgeGroup.OPEN, 100, Stroke.FREESTYLE)
    private val relay = Event(EventId("e2"), 2, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true)
    private val teams = mapOf(AthleteId("a") to TeamId("AQ"))

    @Test fun individualEntryTakesTheAthletesTeam() {
        val entry = EntryForm(athleteId = AthleteId("a"), seedTime = "5987").validate(EntryId("x"), individual, Course.SCY, teams::get).value()
        assertEquals(Swimmer.Individual(AthleteId("a"), TeamId("AQ")), entry.swimmer)
        assertEquals(SwimTime.of(seconds = 59, hundredths = 87), entry.seedTime)
        assertNull(entry.seedCourse)
    }

    @Test fun meetCourseIsStoredAsNullOtherCoursesKept() {
        val f = EntryForm(athleteId = AthleteId("a"), seedTime = "NT")
        assertNull(f.copy(seedCourse = Course.SCY).validate(EntryId("x"), individual, Course.SCY, teams::get).value().seedCourse)
        val lcm = f.copy(seedCourse = Course.LCM).validate(EntryId("x"), individual, Course.SCY, teams::get).value()
        assertEquals(Course.LCM, lcm.seedCourse)
        assertNull(lcm.seedTime)
    }

    @Test fun relayEntryUsesTeamAndLetter() {
        val entry = EntryForm(teamId = TeamId("AQ"), relayLetter = " b ", exhibition = true).validate(EntryId("x"), relay, Course.SCY, teams::get).value()
        assertEquals(Swimmer.Relay(TeamId("AQ"), 'B'), entry.swimmer)
        assertTrue(entry.exhibition)
        assertEquals(entry, EntryForm.of(entry).validate(EntryId("x"), relay, Course.SCY, teams::get).value())
    }

    @Test fun missingSwimmerAndBadTime() {
        assertEquals(setOf(EntryForm.ATHLETE_FIELD, EntryForm.SEED_FIELD), EntryForm(seedTime = "abc").validate(EntryId("x"), individual, Course.SCY, teams::get).errors().keys)
        assertEquals(setOf(EntryForm.TEAM_FIELD, EntryForm.LETTER_FIELD), EntryForm(relayLetter = "1").validate(EntryId("x"), relay, Course.SCY, teams::get).errors().keys)
        assertTrue(EntryForm(athleteId = AthleteId("gone")).validate(EntryId("x"), individual, Course.SCY, teams::get).errors().containsKey(EntryForm.ATHLETE_FIELD))
    }
}

class RandomIdTest {
    @Test fun sixteenHexDigitsAndDistinct() {
        val id = randomId(Random(1))
        assertTrue(id.length == 16 && id.all { it in "0123456789abcdef" })
        assertNotEquals(randomId(), randomId())
    }
}

class BackupSettingsFormTest {
    @Test fun validSettingsRoundTrip() {
        val s = dev.neomeet.app.BackupSettings(10, 50, "/media/usb")
        assertEquals(s, (BackupSettingsForm.of(s).validate() as FormResult.Valid).value)
        assertEquals(dev.neomeet.app.BackupSettings(1, 1), (BackupSettingsForm(" 1 ", "1", "  ").validate() as FormResult.Valid).value)
    }

    @Test fun outOfRangeOrNotANumber() {
        val errors = (BackupSettingsForm("0", "abc").validate() as FormResult.Invalid).errors
        assertEquals(setOf(BackupSettingsForm.INTERVAL_FIELD, BackupSettingsForm.KEEP_FIELD), errors.keys)
        assertIs<FormResult.Invalid>(BackupSettingsForm("61", "20").validate())
        assertIs<FormResult.Invalid>(BackupSettingsForm("5", "201").validate())
    }
}
