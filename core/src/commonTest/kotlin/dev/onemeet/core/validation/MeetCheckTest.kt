package dev.onemeet.core.validation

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
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
        val dayFirst = MeetCheck.check(meet).map { it.describe(dev.onemeet.core.time.DateStyle.DAY_FIRST::format) }
        assertEquals("Baker, Mia appears twice (born 01/01/2014 and 05/05/2013)", dayFirst[1])
        assertEquals("Session 1 is on 01/01/2027, outside the meet dates", dayFirst.last())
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

    @Test fun mastersRelaysUseTheSummedAge() {
        val relay = Event(EventId("r"), 3, EventGender.FEMALE, AgeGroup(100, 119), 200, Stroke.FREESTYLE, isRelay = true)
        assertTrue(relay.ageFits(36, masters = true), "each swimmer only needs to be 18 or older")
        assertFalse(relay.ageFits(17, masters = true))
        assertFalse(relay.ageFits(36, masters = false), "outside Masters, the age group is for each swimmer")
        assertNull(relay.summedAgeProblem(listOf(25, 25, 25)), "not all legs named yet")
        assertNull(relay.summedAgeProblem(listOf(25, 25, 25, 30)))
        assertEquals("the swimmers' ages add up to 144, outside the 100-119 age group", relay.summedAgeProblem(listOf(36, 36, 36, 36)))

        val adults = (1..4).map { athlete("ad$it", "Adult$it", "Older", LocalDate(1990, 1, 1)) }
        val entry = Entry(EntryId("r1"), relay.id, Swimmer.Relay(team.id, 'A', adults.map { it.id }))
        val young = Entry(EntryId("r2"), relay.id, Swimmer.Relay(team.id, 'B', listOf(ava.id)))
        val masters = meet.copy(meet = meet.meet.copy(masters = true), athletes = meet.athletes + adults, events = meet.events + relay, entries = meet.entries + entry + young)
        val problems = MeetCheck.check(masters)
        assertEquals(listOf("Event 3: T 'A': The swimmers' ages add up to 144, outside the 100-119 age group"), problems.filterIsInstance<MeetProblem.RelayAge>().map { it.message })
        assertEquals(
            listOf("Event 3: Adams, Ava is 12, under the Masters minimum of 18"),
            problems.filterIsInstance<MeetProblem.NotEligible>().filter { it.event == relay }.map { it.message },
        )
    }

    @Test fun entryLimits() {
        val limited = meet.copy(meet = meet.meet.copy(maxIndividualEntriesPerAthlete = 1), entries = meet.entries + entry("4", ava).copy(eventId = empty.id))
        assertEquals(listOf("Adams, Ava has 2 individual events (the limit is 1)"), MeetCheck.check(limited).filterIsInstance<MeetProblem.OverEntryLimit>().map { it.message })
    }

    @Test fun eventsInAllCountRelayLegsAndRoundsOnce() {
        val relay = Event(EventId("r"), 3, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true)
        val finals = girls.copy(id = EventId("gf"), round = dev.onemeet.core.model.Round.FINAL)
        val entries = meet.entries + listOf(
            Entry(EntryId("4"), finals.id, Swimmer.Individual(ava.id, team.id)),
            Entry(EntryId("5"), relay.id, Swimmer.Relay(team.id, 'A', listOf(ava.id, mia.id), alternates = listOf(mia2.id))),
        )
        val m = meet.copy(meet = meet.meet.copy(maxEventsPerAthlete = 1), events = meet.events + relay + finals, entries = entries)
        assertEquals(
            listOf("Adams, Ava swims 2 events, individual and relay (the limit is 1)", "Baker, Mia swims 2 events, individual and relay (the limit is 1)"),
            MeetCheck.check(m).filterIsInstance<MeetProblem.OverTotalLimit>().map { it.message },
            "prelims and finals of event 1 count once; alternates don't count",
        )
        assertTrue(MeetCheck.check(m.copy(meet = m.meet.copy(maxEventsPerAthlete = 2))).none { it is MeetProblem.OverTotalLimit })
    }
}
