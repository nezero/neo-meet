package dev.onemeet.data

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.Result
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/** A small meet that uses every optional field and every kind of record. */
object TestData {
    val meet = Meet(
        name = "Winter Invitational",
        startDate = LocalDate(2026, 12, 12),
        endDate = LocalDate(2026, 12, 13),
        course = Course.SCY,
        pool = PoolConfig(10, firstLaneNumber = 0, excludedLanes = setOf(0, 9)),
        ageUpDate = LocalDate(2026, 12, 1),
        masters = true,
        type = dev.onemeet.core.model.MeetType.COLLEGE,
        entryDeadline = LocalDate(2026, 12, 5),
        maxIndividualEntriesPerAthlete = 5,
        maxIndividualEntriesPerDay = 3,
        maxRelaysPerAthlete = 2,
        maxEventsPerAthlete = 6,
        scoring = dev.onemeet.core.scoring.ScoringPreset.DUAL_MEET,
        fees = dev.onemeet.core.model.Fees(650, 1200, 300, 5000, "€", perLateEntry = 1000),
        highPointRelays = dev.onemeet.core.scoring.HighPointRelays.SHARED,
        highPointAgeGroups = listOf(dev.onemeet.core.model.AgeGroup.andUnder(10), dev.onemeet.core.model.AgeGroup.range(11, 12)),
    )

    val sharks = Team(TeamId("BS"), "BS", "Bay Sharks", "PC", coach = "Sam Lee", email = "sam@sharks.example", phone = "555-0100", lanes = listOf(2, 4, 6))
    val comets = Team(TeamId("AQ"), "AQ", "Aqua Comets", lsc = null)

    val ava = Athlete(AthleteId("a1"), "Ava", "Adams", Gender.FEMALE, LocalDate(2014, 6, 15), sharks.id, preferredName = "Avie", registrationId = "123ABC")
    val mia = Athlete(AthleteId("a2"), "Mia", "Baker", Gender.FEMALE, LocalDate(2013, 2, 1), sharks.id)
    val zoe = Athlete(AthleteId("a3"), "Zoe", "Chen", Gender.FEMALE, LocalDate(2014, 3, 9), sharks.id)
    val ivy = Athlete(AthleteId("a4"), "Ivy", "Diaz", Gender.FEMALE, LocalDate(2013, 11, 30), sharks.id)
    val leo = Athlete(AthleteId("a5"), "Leo", "Evans", Gender.MALE, LocalDate(2012, 1, 1), comets.id)

    val free100 = Event(EventId("e1"), 1, EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, qualifyingTime = SwimTime.parse("1:20.00"), checkInRequired = true, official = true, fastestHeatFirst = true, exhibitionsInSlowHeats = true, pointsFactor = 2,
        circleHeats = 2, excludedLanes = setOf(1, 8), alternateLanes = true, seedAgeGroups = listOf(AgeGroup.range(11, 11), AgeGroup.andOver(12)))
    val back50 = Event(EventId("e2"), 2, EventGender.MALE, AgeGroup.andOver(13), 50, Stroke.BACKSTROKE, round = Round.PRELIM, cutoffTime = SwimTime.parse("28.50"))
    /** A combined event: girls and boys, 9-10 and 11-12, placed separately. */
    val combinedFly = Event(EventId("e4"), 4, EventGender.MIXED, AgeGroup.range(9, 12), 50, Stroke.BUTTERFLY, resultsByGender = true, resultAgeGroups = listOf(AgeGroup.range(9, 10), AgeGroup.range(11, 12)))
    /** Finals of event 2, with A and B finals and a bonus heat. */
    val back50Final = Event(EventId("e2f"), 2, EventGender.MALE, AgeGroup.andOver(13), 50, Stroke.BACKSTROKE, round = Round.FINAL, finalHeats = 2, bonusHeat = true)
    val medleyRelay = Event(EventId("e3"), 3, EventGender.FEMALE, AgeGroup.andUnder(12), 200, Stroke.MEDLEY, isRelay = true)

    val avaFree = Entry(EntryId("n1"), free100.id, Swimmer.Individual(ava.id, sharks.id), SwimTime.parse("1:05.32"), checkedIn = true, late = true)
    val miaFreeLcm = Entry(EntryId("n2"), free100.id, Swimmer.Individual(mia.id, sharks.id), SwimTime.parse("1:12.00"), seedCourse = Course.LCM, exhibition = true)
    /** Seeded: heat 1, lane 4. */
    val leoBackNt = Entry(EntryId("n3"), back50.id, Swimmer.Individual(leo.id, comets.id), heat = 1, lane = 4)
    /** Three legs declared, and Mia as the alternate. */
    val relayA = Entry(EntryId("n4"), medleyRelay.id, Swimmer.Relay(sharks.id, 'A', listOf(zoe.id, ava.id, ivy.id), alternates = listOf(mia.id)), SwimTime.parse("2:20.00"))
    val relayBUndeclared = Entry(EntryId("n5"), medleyRelay.id, Swimmer.Relay(sharks.id, 'B'))

    val avaResult = Result(
        avaFree, SwimTime.parse("1:04.10"), splits = listOf(SwimTime.parse("31.00"), SwimTime.parse("1:04.10")),
        watches = listOf(SwimTime.parse("1:04.10"), SwimTime.parse("1:04.22"), SwimTime.parse("1:04.05")),
    )
    val miaDq = Result(miaFreeLcm, SwimTime.parse("1:10.00"), ResultStatus.DISQUALIFIED, dqReason = "Freestyle: no touch on turn")
    val leoNoShow = Result(leoBackNt, null, ResultStatus.NO_SHOW)

    /** All times set, events out of number order; the relay is in no session. */
    val morning = dev.onemeet.core.model.Session(
        dev.onemeet.core.model.SessionId("s1"), 1, meet.startDate, "Saturday Morning",
        kotlinx.datetime.LocalTime(7, 30), kotlinx.datetime.LocalTime(8, 45), kotlinx.datetime.LocalTime(9, 0),
        listOf(back50.id, free100.id),
        maxIndividualEntries = 2,
    )
    /** No name, no times, no events. */
    val afternoon = dev.onemeet.core.model.Session(dev.onemeet.core.model.SessionId("s2"), 2, meet.startDate)

    val snapshot = MeetSnapshot(
        meet = meet,
        teams = listOf(sharks, comets),
        athletes = listOf(ava, mia, zoe, ivy, leo),
        events = listOf(free100, back50, back50Final, medleyRelay, combinedFly),
        entries = listOf(avaFree, miaFreeLcm, leoBackNt, relayA, relayBUndeclared),
        results = listOf(avaResult, miaDq, leoNoShow),
        sessions = listOf(morning, afternoon),
        records = listOf(
            dev.onemeet.core.model.SwimRecord(
                dev.onemeet.core.model.RecordId("r1"), "Meet", EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, false,
                Course.SCY, SwimTime.parse("1:01.20"), "Ann Older", "BS", LocalDate(2024, 12, 14),
            ),
            dev.onemeet.core.model.SwimRecord(dev.onemeet.core.model.RecordId("r2"), "Pool", EventGender.MIXED, AgeGroup.OPEN, 200, Stroke.MEDLEY, true, Course.LCM, SwimTime.parse("1:55.00")),
        ),
        standards = listOf(
            dev.onemeet.core.model.TimeStandard(
                dev.onemeet.core.model.StandardId("s1"), "AAAA", EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, false, Course.SCY, SwimTime.parse("59.89"),
            ),
        ),
    )
}

/** Order-insensitive comparison of two snapshots. */
fun assertSameMeet(expected: MeetSnapshot, actual: MeetSnapshot) {
    kotlin.test.assertEquals(expected.meet, actual.meet)
    kotlin.test.assertEquals(expected.teams.toSet(), actual.teams.toSet())
    kotlin.test.assertEquals(expected.athletes.toSet(), actual.athletes.toSet())
    kotlin.test.assertEquals(expected.events.toSet(), actual.events.toSet())
    kotlin.test.assertEquals(expected.entries.toSet(), actual.entries.toSet())
    kotlin.test.assertEquals(expected.results.toSet(), actual.results.toSet())
    kotlin.test.assertEquals(expected.sessions.toSet(), actual.sessions.toSet())
    kotlin.test.assertEquals(expected.records.toSet(), actual.records.toSet())
    kotlin.test.assertEquals(expected.standards.toSet(), actual.standards.toSet())
}
