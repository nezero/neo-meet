package dev.onemeet.app.edit

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.time.SwimTime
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

class MeetEntryLimitsTest {
    @Test fun limitsPerDayAndForRelays() {
        val form = MeetForm(name = "M", startDate = "2026-12-12", maxIndividualEntries = "5", maxEntriesPerDay = "3", maxRelays = "2")
        val meet = assertIs<FormResult.Valid<Meet>>(form.validate()).value
        assertEquals(3, meet.maxIndividualEntriesPerDay)
        assertEquals(2, meet.maxRelaysPerAthlete)
        assertEquals(form.copy(endDate = "2026-12-12", ageUpDate = "2026-12-12"), MeetForm.of(meet))
        val bad = assertIs<FormResult.Invalid>(form.copy(maxEntriesPerDay = "x", maxRelays = "100").validate()).errors
        assertEquals(setOf(MeetForm.MAX_PER_DAY_FIELD, MeetForm.MAX_RELAYS_FIELD), bad.keys)
        assertNull(assertIs<FormResult.Valid<Meet>>(form.copy(maxEntriesPerDay = "", maxRelays = " ").validate()).value.maxRelaysPerAthlete)
    }
}

class MeetFormTest {
    @Test fun highPointOptions() {
        val form = MeetForm(name = "M", startDate = "2026-12-12", highPointRelays = dev.onemeet.core.scoring.HighPointRelays.SHARED, highPointAgeGroups = "8&U, 9-10, 11-12")
        val meet = assertIs<FormResult.Valid<Meet>>(form.validate()).value
        assertEquals(listOf("8 & Under", "9-10", "11-12"), meet.highPointAgeGroups.map { it.label })
        assertEquals(dev.onemeet.core.scoring.HighPointRelays.SHARED, meet.highPointRelays)
        assertEquals(FormResult.Valid(meet), MeetForm.of(meet).validate())
        assertEquals(emptyList(), assertIs<FormResult.Valid<Meet>>(form.copy(highPointAgeGroups = " ").validate()).value.highPointAgeGroups)
        val errors = { f: MeetForm -> assertIs<FormResult.Invalid>(f.validate()).errors[MeetForm.HIGH_POINT_GROUPS_FIELD] }
        assertEquals("Couldn't read \"kids\". Type age groups like 8&U, 9-10, 11-12", errors(form.copy(highPointAgeGroups = "8&U, kids")))
        assertEquals("The age groups overlap: each swimmer must fit one", errors(form.copy(highPointAgeGroups = "10&U, 9-10")))
    }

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

    @Test fun dualMeetLanes() {
        val pool = PoolConfig(6)
        val form = TeamForm("AQ", "Aqua", lanes = "5, 1 3")
        assertEquals(listOf(1, 3, 5), form.validate(TeamId("t"), pool).value().lanes)
        assertEquals("1, 3, 5", TeamForm.of(form.validate(TeamId("t"), pool).value()).lanes)
        assertEquals(emptyList(), TeamForm("AQ", "Aqua").validate(TeamId("t"), pool).value().lanes)
        fun error(lanes: String) = form.copy(lanes = lanes).validate(TeamId("t"), pool).errors().getValue(TeamForm.LANES_FIELD)
        assertEquals("'x' isn't a lane number", error("1, x"))
        assertEquals("A lane is listed twice", error("1, 1"))
        assertEquals("Lane 7 isn't in use in this pool (lanes 1, 2, 3, 4, 5, 6)", error("2, 7"))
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

    @Test fun relaySwimmersFillLegsThenAlternates() {
        val ids = (1..9).map { AthleteId("s$it") }
        var form = EntryForm(teamId = TeamId("AQ"))
        ids.forEach { form = form.withSwimmer(it) }
        assertEquals(ids.take(4), form.legs)
        assertEquals(ids.subList(4, 8), form.alternates, "the ninth doesn't fit")
        assertEquals(form, form.withSwimmer(ids[0]), "already named")
        form = form.withLegMoved(ids[3], -3).withLegMoved(ids[1], 9)
        assertEquals(listOf(ids[3], ids[0], ids[2], ids[1]), form.legs)
        assertEquals(form, form.withSwimmerSwitched(ids[0]), "no room among the alternates")
        form = form.withoutSwimmer(ids[7]).withSwimmerSwitched(ids[0])
        assertEquals(listOf(ids[3], ids[2], ids[1]), form.legs)
        assertEquals(listOf(ids[0], ids[4], ids[5], ids[6]), form.alternates, "a leg moved to the alternates goes first")
        form = form.withSwimmerSwitched(ids[5])
        assertEquals(ids[5], form.legs.last())
        val entry = form.copy(relayLetter = "A").validate(EntryId("x"), relay, Course.SCY, teams::get).value()
        assertEquals(Swimmer.Relay(TeamId("AQ"), 'A', form.legs, form.alternates), entry.swimmer)
        assertEquals(entry, EntryForm.of(entry).validate(EntryId("x"), relay, Course.SCY, teams::get).value(), "editing keeps the swimmers")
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
        val s = dev.onemeet.app.BackupSettings(10, 50, "/media/usb")
        assertEquals(s, (BackupSettingsForm.of(s).validate() as FormResult.Valid).value)
        assertEquals(dev.onemeet.app.BackupSettings(1, 1), (BackupSettingsForm(" 1 ", "1", "  ").validate() as FormResult.Valid).value)
    }

    @Test fun outOfRangeOrNotANumber() {
        val errors = (BackupSettingsForm("0", "abc").validate() as FormResult.Invalid).errors
        assertEquals(setOf(BackupSettingsForm.INTERVAL_FIELD, BackupSettingsForm.KEEP_FIELD), errors.keys)
        assertIs<FormResult.Invalid>(BackupSettingsForm("61", "20").validate())
        assertIs<FormResult.Invalid>(BackupSettingsForm("5", "201").validate())
    }
}

class SessionFormTest {
    private val meet = Meet("M", LocalDate(2026, 12, 12), endDate = LocalDate(2026, 12, 13), course = Course.SCY, pool = PoolConfig(8))
    private val id = dev.onemeet.core.model.SessionId("s")

    @Test fun timesOfDayInTheUsualForms() {
        val t = { h: Int, m: Int -> kotlinx.datetime.LocalTime(h, m) }
        assertEquals(t(8, 30), parseTimeOfDay("8:30"))
        assertEquals(t(8, 30), parseTimeOfDay(" 08:30 "))
        assertEquals(t(17, 45), parseTimeOfDay("17.45"))
        assertEquals(t(17, 45), parseTimeOfDay("5:45 PM"))
        assertEquals(t(0, 15), parseTimeOfDay("12:15am"))
        assertEquals(t(12, 0), parseTimeOfDay("12 pm"))
        assertEquals(t(9, 0), parseTimeOfDay("9am"))
        listOf("", "9", "24:00", "8:60", "13:00 pm", "0 am", "8:3", "noon").forEach { assertNull(parseTimeOfDay(it), it) }
        assertEquals("08:05", t(8, 5).display())
    }

    @Test fun validSession() {
        val events = listOf(EventId("e1"))
        val r = SessionForm("2", " Saturday Afternoon ", "2026-12-13", "12:30", "1:45 pm", "14:00").validate(id, meet, events)
        val s = assertIs<FormResult.Valid<dev.onemeet.core.model.Session>>(r).value
        assertEquals(2, s.number)
        assertEquals("Saturday Afternoon", s.name)
        assertEquals(kotlinx.datetime.LocalTime(13, 45), s.warmUpEnd)
        assertEquals(events, s.eventIds, "events are kept as they were")
        assertEquals(SessionForm("2", "Saturday Afternoon", "2026-12-13", "12:30", "13:45", "14:00"), SessionForm.of(s))
        assertIs<FormResult.Valid<*>>(SessionForm("1", "", "2026-12-12").validate(id, meet), "name and times are optional")
    }

    @Test fun problemsArePerField() {
        val errors = assertIs<FormResult.Invalid>(SessionForm("0", "", "2026-12-14", "seven", "", "").validate(id, meet)).errors
        assertEquals("Session number must be a whole number from 1 to 999", errors[SessionForm.NUMBER_FIELD])
        assertEquals("Choose a day from 2026-12-12 to 2026-12-13", errors[SessionForm.DAY_FIELD])
        assertEquals("Use a time like 08:30, 17:45 or 5:45 PM", errors[SessionForm.WARM_UP_START_FIELD])
        val order = assertIs<FormResult.Invalid>(SessionForm("1", "", "2026-12-12", "8:00", "9:00", "8:45").validate(id, meet)).errors
        assertEquals(mapOf(SessionForm.START_FIELD to "The session can't start before warm-up ends"), order)
        val warmUp = assertIs<FormResult.Invalid>(SessionForm("1", "", "2026-12-12", "9:00", "8:00", "").validate(id, meet)).errors
        assertEquals(mapOf(SessionForm.WARM_UP_END_FIELD to "Warm-up must end after it starts"), warmUp)
        val oneDay = meet.copy(endDate = meet.startDate)
        assertEquals("The meet is on 2026-12-12", assertIs<FormResult.Invalid>(SessionForm("1", "", "2026-12-13").validate(id, oneDay)).errors[SessionForm.DAY_FIELD])
    }

    @Test fun sessionEntryLimit() {
        val s = assertIs<FormResult.Valid<dev.onemeet.core.model.Session>>(SessionForm("1", "", "2026-12-12", maxEntries = "2").validate(id, meet)).value
        assertEquals(2, s.maxIndividualEntries)
        assertEquals("2", SessionForm.of(s).maxEntries)
        assertEquals(
            "Session limit must be a whole number from 1 to 99",
            assertIs<FormResult.Invalid>(SessionForm("1", "", "2026-12-12", maxEntries = "0").validate(id, meet)).errors[SessionForm.MAX_ENTRIES_FIELD],
        )
    }

    @Test fun aNewSessionFollowsTheLastOne() {
        assertEquals(SessionForm(number = "1", day = "2026-12-12"), SessionForm.next(emptyList(), meet))
        val last = dev.onemeet.core.model.Session(id, 3, LocalDate(2026, 12, 13))
        assertEquals(SessionForm(number = "4", day = "2026-12-13"), SessionForm.next(listOf(last), meet))
    }
}

class EventSeriesFormTest {
    private var ids = 0
    private val newId = { EventId("n${++ids}") }
    private val free50 = Event(EventId("x"), 1, EventGender.FEMALE, AgeGroup.andUnder(8), 50, Stroke.FREESTYLE)

    @Test fun ageGroupsInTheUsualForms() {
        assertEquals(AgeGroup.andUnder(8), parseAgeGroup("8&U"))
        assertEquals(AgeGroup.andUnder(8), parseAgeGroup("8 & Under"))
        assertEquals(AgeGroup.range(9, 10), parseAgeGroup(" 9-10 "))
        assertEquals(AgeGroup.andOver(13), parseAgeGroup("13&O"))
        assertEquals(AgeGroup.andOver(15), parseAgeGroup("15+"))
        assertEquals(AgeGroup.range(10, 10), parseAgeGroup("10"))
        assertEquals(AgeGroup.OPEN, parseAgeGroup("Open"))
        listOf("", "12-11", "kids", "8&").forEach { assertNull(parseAgeGroup(it), it) }
    }

    @Test fun swimsInTheUsualForms() {
        assertEquals(dev.onemeet.core.model.Swim(50, Stroke.FREESTYLE), parseSwim("50 free"))
        assertEquals(dev.onemeet.core.model.Swim(100, Stroke.BACKSTROKE), parseSwim("100back"))
        assertEquals(dev.onemeet.core.model.Swim(200, Stroke.MEDLEY), parseSwim("200 IM"))
        assertEquals(dev.onemeet.core.model.Swim(100, Stroke.BUTTERFLY), parseSwim("100 Fly"))
        assertEquals(dev.onemeet.core.model.Swim(400, Stroke.FREESTYLE, isRelay = true), parseSwim("400 free relay"))
        assertEquals(dev.onemeet.core.model.Swim(200, Stroke.MEDLEY, isRelay = true), parseSwim("200 medley relay"))
        assertEquals(dev.onemeet.core.model.Swim(200, Stroke.MEDLEY), parseSwim("200 medley"))
        listOf("free", "50", "50 crawl", "fifty free").forEach { assertNull(parseSwim(it), it) }
    }

    @Test fun validSeries() {
        val form = EventSeriesForm(ageGroups = "8&U, 9-10", swims = "50 free; 50 back", firstNumber = "2")
        val out = assertIs<FormResult.Valid<dev.onemeet.core.model.EventSeries.Outcome>>(form.validate(Course.SCY, listOf(free50), newId)).value
        assertEquals(7, out.created.size, "2 genders × 2 ages × 2 swims, less the one already there")
        assertEquals((2..8).toList(), out.created.map { it.number })
        assertEquals(1, out.skipped.size)
    }

    @Test fun relaysAndIndividualEventsInOneSeries() {
        val form = EventSeriesForm(genders = setOf(EventGender.FEMALE), ageGroups = "Open", swims = "200 medley relay, 200 free, 25 free relay", firstNumber = "1")
        val errors = assertIs<FormResult.Invalid>(form.validate(Course.SCY, emptyList(), newId)).errors
        assertEquals("25 free relay: A relay distance must split into four equal legs", errors[EventSeriesForm.SWIMS_FIELD])
        val out = assertIs<FormResult.Valid<dev.onemeet.core.model.EventSeries.Outcome>>(form.copy(swims = "200 medley relay, 200 free").validate(Course.SCY, emptyList(), newId)).value
        assertEquals(listOf(true, false), out.created.map { it.isRelay })
    }

    @Test fun seriesResultGroups() {
        val form = EventSeriesForm(genders = setOf(EventGender.FEMALE), ageGroups = "18&O", swims = "50 free", firstNumber = "1", resultAgeGroups = "18-24, 25-29")
        val out = assertIs<FormResult.Valid<dev.onemeet.core.model.EventSeries.Outcome>>(form.validate(Course.SCY, emptyList(), newId)).value
        assertEquals(listOf("Women 18-24", "Women 25-29"), out.created.single().resultGroups.map { it.label })
        val errors = assertIs<FormResult.Invalid>(form.copy(resultAgeGroups = "18-24, 24-29").validate(Course.SCY, emptyList(), newId)).errors
        assertEquals("The age groups overlap: each swimmer must fit one", errors[EventSeriesForm.RESULT_GROUPS_FIELD])
        val masters = form.withProgram(dev.onemeet.core.model.EventPrograms.of(dev.onemeet.core.model.MeetType.MASTERS, Course.SCY).first())
        assertTrue(masters.resultAgeGroups.startsWith("18-24, 25-29, 30-34"), masters.resultAgeGroups)
    }

    @Test fun typicalProgramFillsTheForm() {
        val part = dev.onemeet.core.model.EventPrograms.of(dev.onemeet.core.model.MeetType.HIGH_SCHOOL, Course.SCY).single()
        val form = EventSeriesForm(isRelay = true, firstNumber = "7", round = dev.onemeet.core.model.Round.PRELIM).withProgram(part)
        assertEquals("Open", form.ageGroups)
        assertTrue(form.swims.startsWith("200 medley relay, 200 free, 200 IM, 50 free"), form.swims)
        assertEquals(false to "7", form.isRelay to form.firstNumber)
        val out = assertIs<FormResult.Valid<dev.onemeet.core.model.EventSeries.Outcome>>(form.validate(Course.SCY, emptyList(), newId)).value
        assertEquals(22, out.created.size, "11 swims for girls and boys")
        assertEquals("200 medley relay", out.created.first().let { "${it.distance} medley${if (it.isRelay) " relay" else ""}" })
    }

    @Test fun problemsArePerField() {
        val errors = assertIs<FormResult.Invalid>(EventSeriesForm(genders = emptySet(), ageGroups = "8&U, tots", swims = "25 IM", firstNumber = "").validate(Course.SCY, emptyList(), newId)).errors
        assertEquals("Choose at least one gender", errors[EventSeriesForm.GENDERS_FIELD])
        assertEquals("Couldn't read \"tots\". Use forms like 8&U, 9-10, 15&O or Open", errors[EventSeriesForm.AGES_FIELD])
        assertEquals("25 IM: An individual medley is at least 100", errors[EventSeriesForm.SWIMS_FIELD])
        assertEquals("First event number is required", errors[EventSeriesForm.FIRST_NUMBER_FIELD])
        val lcm = assertIs<FormResult.Invalid>(EventSeriesForm(ageGroups = "Open", swims = "100 free", isRelay = true, firstNumber = "1").validate(Course.LCM, emptyList(), newId)).errors
        assertEquals("100 free: Each leg must be a whole number of 50 m lengths", lcm[EventSeriesForm.SWIMS_FIELD])
    }

    @Test fun clashesAndDuplicatesAreExplained() {
        val clash = assertIs<FormResult.Invalid>(EventSeriesForm(ageGroups = "9-10", swims = "50 free", firstNumber = "1").validate(Course.SCY, listOf(free50), newId)).errors
        assertEquals("Event 1 (Timed Finals) already exists. Start at 2 or choose free numbers", clash[EventSeriesForm.FIRST_NUMBER_FIELD])
        val nothing = assertIs<FormResult.Invalid>(EventSeriesForm(genders = setOf(EventGender.FEMALE), ageGroups = "8&U", swims = "50 free", firstNumber = "5").validate(Course.SCY, listOf(free50), newId)).errors
        assertEquals("All of these events are already in the meet", nothing[GENERAL_FIELD])
        assertEquals(EventSeriesForm(firstNumber = "2"), EventSeriesForm.next(listOf(free50)))
    }
}

class ResultInputTest {
    private fun value(time: String?, status: dev.onemeet.core.results.ResultStatus = dev.onemeet.core.results.ResultStatus.OK) =
        ResultInput.Value(time?.let(SwimTime::parse), status)

    @Test fun timesAndCodes() {
        assertEquals(value("59.87"), parseResultInput("5987"))
        assertEquals(value("1:02.34"), parseResultInput(" 1:02.34 "))
        assertEquals(value(null, dev.onemeet.core.results.ResultStatus.NO_SHOW), parseResultInput("ns"))
        assertEquals(value(null, dev.onemeet.core.results.ResultStatus.DID_NOT_FINISH), parseResultInput("DNF"))
        assertEquals(value("1:02.34", dev.onemeet.core.results.ResultStatus.DISQUALIFIED), parseResultInput("dq 10234"))
        assertEquals(value(null, dev.onemeet.core.results.ResultStatus.SCRATCHED), parseResultInput("SCR"))
        assertEquals(ResultInput.Clear, parseResultInput("  "))
        listOf("xyz", "OK", "DQ abc", "1:2:3:4").forEach { assertEquals(ResultInput.Invalid, parseResultInput(it), it) }
    }

    @Test fun savedResultsShowAsTyped() {
        val entry = dev.onemeet.core.model.Entry(EntryId("x"), EventId("e"), Swimmer.Individual(AthleteId("a"), TeamId("T")))
        assertEquals("59.87", dev.onemeet.core.results.Result(entry, SwimTime.parse("59.87")).asInput())
        assertEquals("DQ 1:02.34", dev.onemeet.core.results.Result(entry, SwimTime.parse("1:02.34"), dev.onemeet.core.results.ResultStatus.DISQUALIFIED).asInput())
        assertEquals("NS", dev.onemeet.core.results.Result(entry, null, dev.onemeet.core.results.ResultStatus.NO_SHOW).asInput())
        listOf("59.87", "DQ 1:02.34", "NS").forEach { assertTrue(parseResultInput(it) is ResultInput.Value) }
    }
}

class FeesFormTest {
    @Test fun amounts() {
        assertEquals(650, parseMoney("6.50"))
        assertEquals(650, parseMoney("6,5"))
        assertEquals(1200, parseMoney(" 12 "))
        assertEquals(1205, parseMoney("$12.05"))
        listOf("abc", "1.234", "-3", "").forEach { assertNull(parseMoney(it), it) }
        assertEquals("6.50", moneyText(650))
        assertEquals("", moneyText(0))
    }

    @Test fun feesInMeetSetup() {
        val form = MeetForm(name = "M", startDate = "2026-12-12", feeIndividual = "6.50", feeTeam = "50", currency = "€")
        val meet = assertIs<FormResult.Valid<Meet>>(form.validate()).value
        assertEquals(dev.onemeet.core.model.Fees(650, 0, 0, 5000, "€"), meet.fees)
        assertEquals("6.50", MeetForm.of(meet).feeIndividual)
        assertEquals("50.00", MeetForm.of(meet).feeTeam)
        val bad = assertIs<FormResult.Invalid>(form.copy(feeRelay = "lots").validate()).errors
        assertEquals("Type an amount like 6.50, or leave it empty", bad[MeetForm.FEE_RELAY_FIELD])
    }
}

class EventSeedingRulesFormTest {
    @Test fun rulesRoundTripAndOnlyApplyToFirstRounds() {
        val form = EventForm(number = "5", distance = "500", fastestHeatFirst = true, exhibitionsInSlowHeats = true)
        val event = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).value
        assertTrue(event.fastestHeatFirst && event.exhibitionsInSlowHeats)
        assertEquals(true to true, EventForm.of(event).let { it.fastestHeatFirst to it.exhibitionsInSlowHeats })
        val finals = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(round = dev.onemeet.core.model.Round.FINAL).validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).value
        assertTrue(!finals.fastestHeatFirst && !finals.exhibitionsInSlowHeats)
    }

    @Test fun laneAndAgeGroupRulesParseAndRoundTrip() {
        val form = EventForm(number = "5", distance = "100", circleHeats = 2, excludedLanes = "1, 8", alternateLanes = true, seedAgeGroups = "13-14, 15&O")
        val event = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).value
        assertEquals(2, event.circleHeats)
        assertEquals(setOf(1, 8), event.excludedLanes)
        assertTrue(event.alternateLanes)
        assertEquals(listOf(dev.onemeet.core.model.AgeGroup.range(13, 14), dev.onemeet.core.model.AgeGroup.andOver(15)), event.seedAgeGroups)
        assertEquals(EventForm.of(event).validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY), FormResult.Valid(event))
        val bad = assertIs<FormResult.Invalid>(form.copy(excludedLanes = "one", seedAgeGroups = "teens").validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).errors
        assertTrue(EventForm.LANES_FIELD in bad && EventForm.AGE_GROUPS_FIELD in bad)
        val relay = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(isRelay = true, distance = "200").validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).value
        assertEquals(emptyList(), relay.seedAgeGroups)
    }

    @Test fun combinedEventGroups() {
        val id = dev.onemeet.core.model.EventId("e")
        val form = EventForm(number = "5", distance = "50", gender = EventGender.MIXED, minAge = "9", maxAge = "12", resultsByGender = true, resultAgeGroups = "9-10, 11-12")
        val event = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.validate(id, Course.SCY)).value
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12", "Boys 11-12"), event.resultGroups.map { it.label })
        assertEquals(FormResult.Valid(event), EventForm.of(event).validate(id, Course.SCY))
        val errors = { f: EventForm -> assertIs<FormResult.Invalid>(f.validate(id, Course.SCY)).errors[EventForm.RESULT_GROUPS_FIELD] }
        assertEquals("13-14 isn't within the event's ages (9-12)", errors(form.copy(resultAgeGroups = "9-10, 13-14")))
        assertEquals("The age groups overlap: each swimmer must fit one", errors(form.copy(resultAgeGroups = "9-10, 10-12")))
        assertEquals("Type age groups like 9-10, 11-12", errors(form.copy(resultAgeGroups = "young")))
        // Relays can be combined too (by their oldest swimmer, or summed age in Masters).
        val relay = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(isRelay = true, distance = "200").validate(id, Course.SCY)).value
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Mixed 9-10", "Girls 11-12", "Boys 11-12", "Mixed 11-12"), relay.resultGroups.map { it.label })
        // Only timed finals are combined; by gender only for mixed events.
        val prelim = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(round = dev.onemeet.core.model.Round.PRELIM).validate(id, Course.SCY)).value
        assertTrue(!prelim.resultsByGender && prelim.resultAgeGroups.isEmpty())
        val girls = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(gender = EventGender.FEMALE).validate(id, Course.SCY)).value
        assertEquals(listOf("Girls 9-10", "Girls 11-12"), girls.resultGroups.map { it.label })
    }

    @Test fun cutoffAndBonusHeat() {
        val id = dev.onemeet.core.model.EventId("e")
        val form = EventForm(number = "5", distance = "100", qualifyingTime = "1:20.00", cutoffTime = "1:05.00")
        val event = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.validate(id, Course.SCY)).value
        assertEquals(SwimTime.parse("1:05.00"), event.cutoffTime)
        assertEquals(FormResult.Valid(event), EventForm.of(event).validate(id, Course.SCY))
        val errors = { f: EventForm -> assertIs<FormResult.Invalid>(f.validate(id, Course.SCY)).errors[EventForm.CUTOFF_FIELD] }
        assertEquals("Not a valid time. Type it like 1:05.39, or leave blank", errors(form.copy(cutoffTime = "fast")))
        assertEquals("The cut-off must be faster than the qualifying time (1:20.00)", errors(form.copy(cutoffTime = "1:25.00")))
        // Bonus heats are for finals only; cut-offs for individual events.
        assertEquals(false, assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(bonusHeat = true).validate(id, Course.SCY)).value.bonusHeat)
        assertEquals(true, assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(bonusHeat = true, round = Round.FINAL).validate(id, Course.SCY)).value.bonusHeat)
        assertEquals(null, assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(form.copy(isRelay = true, distance = "200").validate(id, Course.SCY)).value.cutoffTime)
    }

    @Test fun pointsFactorRoundTrips() {
        val event = assertIs<FormResult.Valid<dev.onemeet.core.model.Event>>(EventForm(number = "5", distance = "200", pointsFactor = 2).validate(dev.onemeet.core.model.EventId("e"), dev.onemeet.core.model.Course.SCY)).value
        assertEquals(2, event.pointsFactor)
        assertEquals(2, EventForm.of(event).pointsFactor)
        assertEquals("Doesn't score", dev.onemeet.core.model.Event.pointsFactorLabel(0))
    }
}

class DateStyleFormTest {
    private fun <T> inStyle(style: dev.onemeet.core.time.DateStyle, block: () -> T): T {
        val before = dev.onemeet.app.DateSetting.style
        dev.onemeet.app.DateSetting.style = style
        try { return block() } finally { dev.onemeet.app.DateSetting.style = before }
    }

    @Test fun formsTypeAndShowDatesInThisComputersStyle() = inStyle(dev.onemeet.core.time.DateStyle.MONTH_FIRST) {
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(MeetForm(name = "M", startDate = "12/12/2026", endDate = "2026-12-13").validate()).value
        assertEquals(kotlinx.datetime.LocalDate(2026, 12, 12) to kotlinx.datetime.LocalDate(2026, 12, 13), meet.startDate to meet.endDate, "year first always works")
        val form = MeetForm.of(meet)
        assertEquals("12/12/2026" to "12/13/2026", form.startDate to form.endDate)
        val errors = assertIs<FormResult.Invalid>(MeetForm(name = "M", startDate = "31/12/2026").validate()).errors
        assertEquals("Use the form MM/DD/YYYY, e.g. 12/31/2026", errors[MeetForm.START_FIELD])
        assertEquals("12/14/2026", NextMeetForm("Next", "12/14/2026").let { assertIs<FormResult.Valid<Pair<String, kotlinx.datetime.LocalDate>>>(it.validate()).value.second.let(dev.onemeet.core.time.DateStyle.MONTH_FIRST::format) })
    }

    @Test fun dayFirst() = inStyle(dev.onemeet.core.time.DateStyle.DAY_FIRST) {
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(MeetForm(name = "M", startDate = "5/1/2026").validate()).value
        assertEquals(kotlinx.datetime.LocalDate(2026, 1, 5), meet.startDate)
        assertEquals("05/01/2026", SessionForm.next(emptyList(), meet).day)
    }
}

class EntryDeadlineFormTest {
    @Test fun deadlineAndLateFee() {
        val base = MeetForm(name = "M", startDate = "2026-12-12", entryDeadline = "2026-12-05", feeLate = "10")
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(base.validate()).value
        assertEquals(kotlinx.datetime.LocalDate(2026, 12, 5), meet.entryDeadline)
        assertEquals(1000, meet.fees.perLateEntry)
        assertTrue(meet.isLate(kotlinx.datetime.LocalDate(2026, 12, 6)) && !meet.isLate(kotlinx.datetime.LocalDate(2026, 12, 5)))
        assertEquals("2026-12-05" to "10.00", MeetForm.of(meet).let { it.entryDeadline to it.feeLate })
        assertEquals(setOf(MeetForm.DEADLINE_FIELD), assertIs<FormResult.Invalid>(base.copy(entryDeadline = "2026-12-20").validate()).errors.keys)
    }

    @Test fun invoicesChargeLateEntries() {
        val sample = dev.onemeet.app.SampleMeet.create()
        val team = sample.teams.first().id
        val lateOnes = sample.entries.filter { it.teamId == team }.take(2).map { it.id }.toSet()
        val snapshot = sample.copy(
            meet = sample.meet.copy(fees = dev.onemeet.core.model.Fees(perLateEntry = 1000)),
            entries = sample.entries.map { if (it.id in lateOnes) it.copy(late = true) else it },
        )
        assertEquals(listOf(dev.onemeet.core.model.InvoiceLine("Late entries", 2, 1000)), dev.onemeet.core.model.Invoices.forTeam(snapshot, team).lines)
    }
}

class TeamContactFormTest {
    @Test fun contactDetailsAreOptionalAndTheEmailIsChecked() {
        val id = dev.onemeet.core.model.TeamId("t")
        val team = assertIs<FormResult.Valid<dev.onemeet.core.model.Team>>(TeamForm("AQ", "Aqua", coach = " Sam Lee ", email = "sam@aq.org", phone = "555-0100").validate(id)).value
        assertEquals(Triple("Sam Lee", "sam@aq.org", "555-0100"), Triple(team.coach, team.email, team.phone))
        assertEquals("Coach: Sam Lee · sam@aq.org · 555-0100", team.contactLine)
        assertEquals(TeamForm("AQ", "Aqua", coach = "Sam Lee", email = "sam@aq.org", phone = "555-0100"), TeamForm.of(team))
        val plain = assertIs<FormResult.Valid<dev.onemeet.core.model.Team>>(TeamForm("AQ", "Aqua").validate(id)).value
        assertEquals(null, plain.contactLine)
        assertEquals(setOf(TeamForm.EMAIL_FIELD), assertIs<FormResult.Invalid>(TeamForm("AQ", "Aqua", email = "sam at aq").validate(id)).errors.keys)
    }
}

class NextMeetFormTest {
    @Test fun suggestsAndValidates() {
        val meet = dev.onemeet.core.model.Meet("Winter 2026", kotlinx.datetime.LocalDate(2026, 12, 12), course = dev.onemeet.core.model.Course.SCY, pool = dev.onemeet.core.model.PoolConfig(8))
        val form = NextMeetForm.after(meet)
        assertEquals(NextMeetForm("Winter 2027", "2027-12-11"), form)
        assertEquals("Winter 2027" to kotlinx.datetime.LocalDate(2027, 12, 11), assertIs<FormResult.Valid<Pair<String, kotlinx.datetime.LocalDate>>>(form.validate()).value)
        assertEquals(setOf(NextMeetForm.NAME_FIELD, NextMeetForm.START_FIELD), assertIs<FormResult.Invalid>(NextMeetForm(" ", "soon").validate()).errors.keys)
    }
}

class MastersMeetFormTest {
    @Test fun mastersAgeUpDefaultsToDecember31() {
        val form = MeetForm(name = "Masters Champs", startDate = "2026-06-05", masters = true)
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(form.validate()).value
        assertTrue(meet.masters)
        assertEquals(kotlinx.datetime.LocalDate(2026, 12, 31), meet.ageUpDate)
        assertEquals(kotlinx.datetime.LocalDate(2026, 6, 5), assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(form.copy(masters = false).validate()).value.ageUpDate)
        assertEquals(true, MeetForm.of(meet).masters)
    }
}

class EntryGridFormTest {
    private val a = dev.onemeet.core.model.EventId("a")
    private val b = dev.onemeet.core.model.EventId("b")
    private val c = dev.onemeet.core.model.EventId("c")

    @Test fun blankIsNotEnteredAndNtIsNoTime() {
        val form = EntryGridForm(dev.onemeet.core.model.AthleteId("x"), mapOf(a to "1:05.39", b to "nt", c to " "))
        assertEquals(mapOf(a to SwimTime.parse("1:05.39"), b to null), assertIs<FormResult.Valid<Map<dev.onemeet.core.model.EventId, SwimTime?>>>(form.validate()).value)
        assertEquals(listOf(a, b), form.enteredEvents)
    }

    @Test fun badTimesAreMarkedByEvent() {
        val errors = assertIs<FormResult.Invalid>(EntryGridForm(dev.onemeet.core.model.AthleteId("x"), mapOf(a to "fast", b to "32.1")).validate()).errors
        assertEquals(setOf("a"), errors.keys)
    }
}

class MeetTypeFormTest {
    private val base = MeetForm(name = "Champs", startDate = "2026-06-05", ageUpDate = "2026-06-01", maxEntriesPerDay = "5")

    @Test fun aTypeFillsInItsTypicalRules() {
        val hs = base.withType(dev.onemeet.core.model.MeetType.HIGH_SCHOOL)
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.DUAL_MEET, hs.scoring)
        assertEquals("2" to "", hs.maxIndividualEntries to hs.maxEntriesPerDay)
        assertEquals("4", hs.maxEvents, "four events in all, relays included")
        assertEquals("2026-06-01", hs.ageUpDate, "not Masters either way: the typed age-up date stays")
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(hs.validate()).value
        assertEquals(4, meet.maxEventsPerAthlete)
        assertEquals("4", MeetForm.of(meet).maxEvents)
        assertEquals(setOf(MeetForm.MAX_EVENTS_FIELD), assertIs<FormResult.Invalid>(hs.copy(maxEvents = "1").validate()).errors.keys, "under the individual limit")
        assertEquals(dev.onemeet.core.model.MeetType.HIGH_SCHOOL, meet.type)
        assertEquals(dev.onemeet.core.model.MeetType.HIGH_SCHOOL, MeetForm.of(meet).type)
        assertEquals("3", base.withType(dev.onemeet.core.model.MeetType.AGE_GROUP).maxEntriesPerDay)
    }

    @Test fun mastersSwitchesTheFlagAndTheAgeUpDate() {
        val masters = base.withType(dev.onemeet.core.model.MeetType.MASTERS)
        assertTrue(masters.masters)
        val meet = assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(masters.validate()).value
        assertEquals(kotlinx.datetime.LocalDate(2026, 12, 31), meet.ageUpDate)
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.DEFAULT, meet.scoring, "Masters leaves scoring as it was")
        val back = masters.withType(dev.onemeet.core.model.MeetType.SENIOR)
        assertTrue(!back.masters && back.ageUpDate.isEmpty())
    }

    @Test fun otherChangesNothingButTheType() {
        assertEquals(base, base.withType(dev.onemeet.core.model.MeetType.OTHER))
        // An old Masters form without a type still makes a Masters meet.
        assertEquals(dev.onemeet.core.model.MeetType.MASTERS, assertIs<FormResult.Valid<dev.onemeet.core.model.Meet>>(base.copy(masters = true).validate()).value.type)
    }
}

class RecordFormTest {
    @Test fun aStandardIgnoresHolderAndNamesItsSet() {
        val id = dev.onemeet.core.model.StandardId("s")
        val s = assertIs<FormResult.Valid<dev.onemeet.core.model.TimeStandard>>(RecordForm(set = "AAAA", distance = "50", time = "27.49", holder = "x", date = "nonsense").validateStandard(id)).value
        assertEquals("AAAA" to SwimTime.parse("27.49"), s.set to s.time)
        assertEquals(RecordForm(set = "AAAA", distance = "50", time = "27.49"), RecordForm.of(s))
        val errors = assertIs<FormResult.Invalid>(RecordForm(set = " ", distance = "50", time = "27.49").validateStandard(id)).errors
        assertEquals("Name the standard, e.g. AAAA or Sectionals", errors[RecordForm.SET_FIELD])
    }

    @Test fun validRecordAndRoundTrip() {
        val form = RecordForm(set = " Meet ", minAge = "11", maxAge = "12", distance = "50", time = "26.80", holder = "Ava Adams", team = "AQ", date = "2024-12-14")
        val record = assertIs<FormResult.Valid<dev.onemeet.core.model.SwimRecord>>(form.validate(dev.onemeet.core.model.RecordId("r"))).value
        assertEquals("Meet", record.set)
        assertEquals(AgeGroup.range(11, 12), record.ageGroup)
        assertEquals(SwimTime.parse("26.80"), record.time)
        assertEquals(form.copy(set = "Meet"), RecordForm.of(record))
    }

    @Test fun problems() {
        val errors = assertIs<FormResult.Invalid>(RecordForm(set = "", distance = "30", time = "fast").validate(dev.onemeet.core.model.RecordId("r"))).errors
        assertEquals(setOf(RecordForm.SET_FIELD, RecordForm.DISTANCE_FIELD, RecordForm.TIME_FIELD), errors.keys)
    }
}
