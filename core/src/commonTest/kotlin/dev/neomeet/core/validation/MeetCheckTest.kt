package dev.neomeet.core.validation

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class MeetCheckTest {
    private val day = LocalDate(2026, 12, 12)
    private val team = Team(TeamId("T"), "T", "T")
    private fun athlete(id: String, first: String, last: String, born: LocalDate, gender: Gender = Gender.FEMALE) =
        Athlete(AthleteId(id), first, last, gender, born, team.id)
    private val ava = athlete("a", "Ava", "Adams", LocalDate(2014, 1, 1))
    private val ava2 = athlete("a2", "ava ", "ADAMS", LocalDate(2014, 1, 1))
    private val mia = athlete("m", "Mia", "Baker", LocalDate(2014, 1, 1))
    private val mia2 = athlete("m2", "Mia", "Baker", LocalDate(2013, 5, 5))
    private val tom = athlete("t", "Tom", "Cole", LocalDate(2014, 1, 1), Gender.MALE)
    private val girls = Event(EventId("g"), 1, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE)
    private val empty = Event(EventId("e"), 2, EventGender.FEMALE, AgeGroup.OPEN, 50, Stroke.BACKSTROKE)
    private fun entry(id: String, a: Athlete, heat: Int? = null, lane: Int? = null) =
        Entry(EntryId(id), girls.id, Swimmer.Individual(a.id, team.id), heat = heat, lane = lane)

    private val meet = MeetSnapshot(
        Meet("M", day, course = Course.SCY, pool = PoolConfig(6), maxIndividualEntriesPerAthlete = 0.let { null }),
        listOf(team), listOf(ava, ava2, mia, mia2, tom), listOf(girls, empty),
        listOf(entry("1", ava, 1, 3), entry("2", mia, 1, 3), entry("3", tom, 1, 8)),
        sessions = listOf(Session(SessionId("s"), 1, LocalDate(2027, 1, 1), eventIds = listOf(girls.id))),
    )

    @Test fun findsLooseEnds() {
        assertEquals(
            listOf(
                "Adams, Ava appears twice (same birth date)",
                "Baker, Mia appears twice (born 2014-01-01 and 2013-05-05)",
                "Event 1: 2 swimmers in heat 1 lane 3",
                "Event 1: heat 1 uses lane 8, which the pool no longer uses. Reseed or move the swimmer.",
                "Event 1: Cole, Tom doesn't match the event's gender",
                "Event 2 has no entries",
                "Event 2 isn't in a session",
                "Session 1 is on 2027-01-01, outside the meet dates",
            ),
            MeetCheck.check(meet).map { it.message },
        )
    }

    @Test fun mixedRelays() {
        val relay = Event(EventId("r"), 3, EventGender.MIXED, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true)
        val entry = Entry(EntryId("r1"), relay.id, Swimmer.Relay(team.id, 'A', listOf(ava.id, mia.id, mia2.id, tom.id)))
        val withRelay = meet.copy(events = meet.events + relay, entries = meet.entries + entry)
        assertEquals(
            listOf("Event 3: T 'A': A mixed relay has two women and two men; this one has 3 and 1"),
            MeetCheck.check(withRelay).filterIsInstance<MeetProblem.MixedRelay>().map { it.message },
        )
    }

    @Test fun entryLimits() {    @Test fun entryLimits() {
        val limited = meet.copy(meet = meet.meet.copy(maxIndividualEntriesPerAthlete = 1), entries = meet.entries + entry("4", ava).copy(eventId = empty.id))
        assertEquals(listOf("Adams, Ava has 2 individual events (the limit is 1)"), MeetCheck.check(limited).filterIsInstance<MeetProblem.OverEntryLimit>().map { it.message })
    }
}
