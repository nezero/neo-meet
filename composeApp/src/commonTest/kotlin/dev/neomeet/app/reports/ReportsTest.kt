package dev.neomeet.app.reports

import dev.neomeet.app.MeetSession
import dev.neomeet.app.SampleMeet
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
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReportsTest {
    private val sample = MeetSession(SampleMeet.create())

    private fun Report.headings(level: Int) = blocks.filterIsInstance<Block.Heading>().filter { it.level == level }
    private fun Report.tables() = blocks.filterIsInstance<Block.Table>()

    @Test fun heatSheetFollowsTheSessions() {
        val report = Reports.build(sample, ReportRequest(ReportKind.HEAT_SHEET))
        assertEquals("Heat Sheet", report.title)
        assertEquals("2026-12-12 – 2026-12-13", report.meetDates)
        assertEquals(listOf("Session 1: Saturday Morning", "Session 2: Sunday Morning"), report.headings(1).map { it.text })
        assertEquals("Saturday 2026-12-12 · Warm-up 07:30–08:45 · Starts 09:00", report.headings(1).first().detail)
        assertEquals("Event 1  Girls 10 & Under 100 Yard Freestyle", report.headings(2).first().text)
        assertEquals(24, report.headings(2).size)
        // Every entry is in exactly one heat, in a lane.
        assertEquals(sample.entries.size, report.tables().sumOf { it.rows.size })
        val first = report.tables().first()
        assertEquals("Heat 1 of ${sample.seed(EventId("E1"), dev.neomeet.core.seeding.SeedingMethod.Standard).size}", first.caption)
        assertEquals(listOf("Lane", "Name", "Age", "Team", "Seed time"), first.columns.map { it.title })
    }

    @Test fun heatSheetsPrintStoredHeatsAndMarkPreviews() {
        val snapshot = SampleMeet.create()
        val e1 = snapshot.entries.filter { it.eventId == EventId("E1") }
        // Event 1 seeded by hand: everyone in heat 1, lanes 1, 2, … except the last, entered after seeding.
        val seeded = e1.dropLast(1).mapIndexed { i, e -> e.seededAt(1, i + 1) } + e1.last()
        val session = MeetSession(snapshot.copy(entries = snapshot.entries.filter { it.eventId != EventId("E1") } + seeded))
        val report = Reports.build(session, ReportRequest(ReportKind.HEAT_SHEET, SessionId("S1")))
        val headings = report.headings(2)
        assertEquals(null, headings[0].detail, "event 1 is seeded")
        assertEquals("Not seeded yet", headings[1].detail)
        val i = report.blocks.indexOf(headings[0])
        assertEquals(Block.Note("Not in a heat: ${session.swimmerName(e1.last().swimmer)}"), report.blocks[i + 1])
        val heat = report.blocks[i + 2] as Block.Table
        assertEquals("Heat 1 of 1", heat.caption)
        assertEquals((1 until e1.size).map { "$it" }, heat.rows.map { it[0] })
    }

    @Test fun oneSessionOnly() {
        val report = Reports.build(sample, ReportRequest(ReportKind.PSYCH_SHEET, SessionId("S2")))
        assertEquals("Psych Sheet · Session 2", report.title)
        assertEquals(listOf("Session 2: Sunday Morning"), report.headings(1).map { it.text })
        assertEquals((13..24).map { "Event $it" }, report.headings(2).map { it.text.substringBefore("  ") })
    }

    // A small meet to check ranking, relays and the details.
    private val team = Team(TeamId("AQ"), "AQ", "Aqua Comets")
    private fun athlete(n: Int) = Athlete(AthleteId("a$n"), "Swimmer", "No$n", Gender.FEMALE, LocalDate(2014, 1, 1), team.id)
    private val free = Event(EventId("f"), 2, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE, qualifyingTime = SwimTime.parse("40.00"))
    private val relay = Event(EventId("r"), 1, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.MEDLEY, isRelay = true, round = Round.FINAL)
    private val empty = Event(EventId("e"), 3, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.BACKSTROKE)
    private fun entry(n: Int, time: String?, exhibition: Boolean = false, course: Course? = null) =
        Entry(EntryId("x$n"), free.id, Swimmer.Individual(AthleteId("a$n"), team.id), time?.let(SwimTime::parse), course, exhibition)
    private val small = MeetSession(
        MeetSnapshot(
            Meet("Small", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(6)),
            listOf(team), (1..5).map(::athlete), listOf(free, relay, empty),
            listOf(
                entry(1, "35.00"), entry(2, null), entry(3, "33.00", exhibition = true), entry(4, "35.00"), entry(5, "40.00", course = Course.LCM),
                Entry(EntryId("rA"), relay.id, Swimmer.Relay(team.id, 'A', listOf(AthleteId("a2"), AthleteId("a1")), listOf(AthleteId("a5"))), SwimTime.parse("2:30.00")),
            ),
        ),
    )

    @Test fun psychSheetRanksBySeedWithTiesAndNoTimesLast() {
        val report = Reports.build(small, ReportRequest(ReportKind.PSYCH_SHEET))
        assertTrue(report.headings(1).isEmpty(), "no sessions: no session headings")
        assertEquals(listOf("Event 1", "Event 2", "Event 3"), report.headings(2).map { it.text.substringBefore("  ") }, "by event number")
        assertEquals("Finals", report.headings(2)[0].detail)
        assertEquals("Qualifying time 40.00", report.headings(2)[1].detail)
        val rows = report.tables()[1].rows
        assertEquals(listOf("1", "2", "2", "4", ""), rows.map { it[0] }, "ties share a rank; NT has none")
        assertEquals(listOf("x33.00", "35.00", "35.00", "40.00 L", "NT"), rows.map { it.last() }, "exhibition marked, course shown")
        assertEquals(listOf("No3, Swimmer", "12", "AQ"), rows[0].subList(1, 4))
        assertEquals(listOf("#", "Relay", "Team", "Seed time"), report.tables()[0].columns.map { it.title })
        assertEquals(listOf("1", "Aqua Comets 'A'", "AQ", "2:30.00"), report.tables()[0].rows.single())
        assertEquals(listOf("1) No2, Swimmer  2) No1, Swimmer   Alternates: No5, Swimmer"), report.tables()[0].details, "relays list their swimmers")
        assertEquals(emptyList(), report.tables()[1].details)
        assertEquals(Block.Note("No entries"), report.blocks.last())
    }

    @Test fun aMeetWithoutEventsSaysSo() {
        val none = MeetSession(MeetSnapshot(small.meet))
        assertEquals(listOf<Block>(Block.Note("There are no events to print.")), Reports.build(none, ReportRequest(ReportKind.HEAT_SHEET)).blocks)
    }
}
