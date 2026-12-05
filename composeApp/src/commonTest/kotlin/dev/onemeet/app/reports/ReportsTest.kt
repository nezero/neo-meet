package dev.onemeet.app.reports

import dev.onemeet.app.MeetSession
import dev.onemeet.app.SampleMeet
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
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.time.SwimTime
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
        assertEquals("Heat 1 of ${sample.seed(EventId("E1"), dev.onemeet.core.seeding.SeedingMethod.Standard).size}", first.caption)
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
        assertEquals("Starts about 09:00", headings[0].detail, "event 1 is seeded, and the session's first")
        assertTrue(headings[1].detail!!.startsWith("Starts about ") && headings[1].detail!!.endsWith(" · Not seeded yet"), headings[1].detail)
        val i = report.blocks.indexOf(headings[0])
        assertEquals(Block.Note("Not in a heat: ${session.swimmerName(e1.last().swimmer)}"), report.blocks[i + 1])
        val heat = report.blocks[i + 2] as Block.Table
        assertEquals("Heat 1 of 1", heat.caption)
        assertEquals((1 until e1.size).map { "$it" }, heat.rows.map { it[0] })
    }

    @Test fun heatSheetsGiveEachEventsEstimatedStart() {
        val report = Reports.build(sample, ReportRequest(ReportKind.HEAT_SHEET))
        val s1 = sample.sessions.first()
        val timeline = sample.timeline(s1)
        val expected = sample.schedule.eventsOf(s1).map { "Starts about " + timeline.startOf(it.id, s1.startTime!!)!!.let { t -> "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}" } }
        val details = report.headings(2).take(expected.size).map { it.detail!!.substringBefore(" · ") }
        assertEquals(expected, details)
        assertEquals("Starts about 09:00", details.first())
        assertTrue(details.zipWithNext().all { (a, b) -> a <= b }, "in swimming order")
        // Only heat sheets, and only sessions with a start time.
        assertTrue(Reports.build(sample, ReportRequest(ReportKind.PSYCH_SHEET)).headings(2).none { it.detail.orEmpty().startsWith("Starts") })
        val noStart = MeetSession(SampleMeet.create().let { m -> m.copy(sessions = m.sessions.map { it.copy(startTime = null) }) })
        assertTrue(Reports.build(noStart, ReportRequest(ReportKind.HEAT_SHEET)).headings(2).none { it.detail.orEmpty().startsWith("Starts") })
    }

    @Test fun oneEventOnly() {
        val heat = Reports.build(sample, ReportRequest(ReportKind.HEAT_SHEET, eventNumber = 3))
        assertEquals("Heat Sheet · Event 3", heat.title)
        assertEquals(listOf("Event 3  Girls 11-12 100 Yard Freestyle"), heat.headings(2).map { it.text })
        assertEquals(listOf("Session 1: Saturday Morning"), heat.headings(1).map { it.text }, "under its session")
        assertEquals(sample.entriesFor(EventId("E3")).size, heat.tables().sumOf { it.rows.size })

        val none = Reports.build(sample, ReportRequest(ReportKind.RESULTS, eventNumber = 3))
        assertEquals("Results · Event 3", none.title)
        assertEquals(listOf<Block>(Block.Note("Event 3 has no results yet.")), none.blocks)
        assertEquals(listOf<Block>(Block.Note("There's no event 99.")), Reports.build(sample, ReportRequest(ReportKind.HEAT_SHEET, eventNumber = 99)).blocks)
        // Reports of the whole meet ignore it.
        assertEquals("Team Scores", Reports.build(sample, ReportRequest(ReportKind.TEAM_SCORES, eventNumber = 3)).title)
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

    /** The sample meet with event 1 seeded and swum: three times and a DQ. */
    private fun swum(): MeetSession {
        val snapshot = SampleMeet.create()
        val seeded = MeetSession(snapshot).seed(EventId("E1"), dev.onemeet.core.seeding.SeedingMethod.Standard)
        val entries = seeded.flatMap { h -> h.lanes.map { it.entry.seededAt(h.number, it.lane) } }
        val results = entries.take(4).mapIndexed { i, e ->
            if (i == 3) dev.onemeet.core.results.Result(e, SwimTime.parse("1:15.00"), dev.onemeet.core.results.ResultStatus.DISQUALIFIED, dqReason = "One-hand touch")
            else dev.onemeet.core.results.Result(e, SwimTime.parse(listOf("1:20.00", "1:18.00", "1:20.00")[i]))
        }
        return MeetSession(snapshot.copy(entries = snapshot.entries.filter { it.eventId != EventId("E1") } + entries, results = results))
    }

    @Test fun resultsListPlacesAndOnlyEventsWithResults() {
        val session = swum()
        val report = Reports.build(session, ReportRequest(ReportKind.RESULTS))
        assertEquals(listOf("Session 1: Saturday Morning"), report.headings(1).map { it.text }, "a session with no results is left out")
        assertEquals(listOf("Event 1  Girls 10 & Under 100 Yard Freestyle"), report.headings(2).map { it.text })
        val table = report.tables().single()
        assertEquals(listOf("Place", "Name", "Age", "Team", "Seed", "Time"), table.columns.map { it.title })
        assertEquals(listOf("1", "2", "2", ""), table.rows.map { it[0] }, "ties share a place; a DQ has none")
        assertEquals("DQ 1:15.00", table.rows.last().last())
        assertEquals("DQ: One-hand touch", table.details.last())
        assertEquals(listOf<Block>(Block.Note("There are no results yet.")), Reports.build(sample, ReportRequest(ReportKind.RESULTS)).blocks)
        assertTrue(Block.Note("Unofficial results") in report.blocks)
        val official = MeetSession(MeetSnapshot(session.meet, session.teams, session.athletes, session.events.map { it.copy(official = true) }, session.entries, session.results, session.sessions))
        assertTrue(Block.Note("Unofficial results") !in Reports.build(official, ReportRequest(ReportKind.RESULTS)).blocks)
    }

    @Test fun laneTimerSheetsHaveAPagePerLane() {
        val session = swum()
        val report = Reports.build(session, ReportRequest(ReportKind.LANE_TIMER_SHEETS, SessionId("S1")))
        assertEquals("Lane Timer Sheets · Session 1", report.title)
        assertEquals(Block.Note("Not seeded yet, so not on these sheets: event " + (2..12).joinToString(", ")), report.blocks.first())
        val lanes = report.headings(1).map { it.text }
        val used = session.heats(EventId("E1")).flatMap { h -> h.lanes.map { it.lane } }.toSet().sorted()
        assertEquals(used.map { "Lane $it" }, lanes, "only lanes with a swimmer")
        val firstLane = report.tables().first()
        assertEquals(listOf("Event", "Heat", "Swimmer", "Team", "Watch 1", "Watch 2", "Watch 3"), firstLane.columns.map { it.title })
        assertTrue(firstLane.rows.all { it[0] == "1" && it[4] == "________" })
        assertEquals(session.entriesFor(EventId("E1")).size, report.tables().sumOf { it.rows.size })
    }

    @Test fun invoicesAndEntriesByTeam() {
        val snapshot = SampleMeet.create()
        val priced = MeetSession(snapshot.copy(meet = snapshot.meet.copy(fees = dev.onemeet.core.model.Fees(perIndividualEntry = 500, perTeam = 2000))))
        val invoices = Reports.build(priced, ReportRequest(ReportKind.INVOICES))
        assertEquals(priced.teams.size, invoices.headings(1).size, "a page per team with entries")
        val aq = invoices.tables().first()
        val entries = priced.entries.count { it.teamId.value == "AQ" }
        val fees = priced.meet.fees
        assertEquals(listOf("Individual entries", "$entries", fees.format(500), fees.format(entries * 500)), aq.rows[0])
        assertEquals(listOf("Total", "", "", fees.format(entries * 500 + 2000)), aq.rows.last())
        assertEquals(listOf<Block>(Block.Note("This meet has no entry fees. Set them in meet setup.")), Reports.build(sample, ReportRequest(ReportKind.INVOICES)).blocks)

        val byTeam = Reports.build(sample, ReportRequest(ReportKind.ENTRIES_BY_TEAM))
        assertEquals(sample.teams.sortedBy { it.code }.map { "${it.code}  ${it.name}" }, byTeam.headings(1).map { it.text })
        val swimmer = byTeam.tables().first()
        assertTrue(swimmer.caption!!.endsWith(")") && ", " in swimmer.caption!!, swimmer.caption)
        assertEquals(sample.entries.size, byTeam.tables().sumOf { it.rows.size })
    }

    @Test fun teamContactsOnInvoicesAndEntryLists() {
        val snapshot = SampleMeet.create()
        val withCoach = snapshot.copy(
            meet = snapshot.meet.copy(fees = dev.onemeet.core.model.Fees(perIndividualEntry = 500)),
            teams = snapshot.teams.mapIndexed { i, t -> if (i == 0) t.copy(coach = "Sam Lee", email = "sam@aq.org") else t },
        )
        val session = MeetSession(withCoach)
        val note = Block.Note("Coach: Sam Lee · sam@aq.org")
        for (kind in listOf(ReportKind.INVOICES, ReportKind.ENTRIES_BY_TEAM)) {
            val blocks = Reports.build(session, ReportRequest(kind)).blocks
            assertEquals(1, blocks.count { it == note }, "$kind: only the team with contact details")
            assertTrue(blocks[blocks.indexOf(note) - 1] is Block.Heading, "$kind: right under the team's heading")
        }
    }

    @Test fun awardLabelsForPlacedSwimmers() {
        val session = swum()
        val labels = (Reports.build(session, ReportRequest(ReportKind.AWARD_LABELS, labelPlaces = 1)).blocks.single() as Block.Labels).labels
        assertEquals(1, labels.size, "only 1st place")
        assertEquals("1st place", labels[0][0])
        assertTrue(labels[0][3].startsWith("Event 1 · Girls 10 & Under 100 Yard Freestyle"))
        assertEquals("1:18.00", labels[0][4])
        val all = (Reports.build(session, ReportRequest(ReportKind.AWARD_LABELS, labelPlaces = null)).blocks.single() as Block.Labels).labels
        assertEquals(listOf("1st place", "2nd place", "2nd place"), all.map { it[0] }, "ties share; the DQ gets no label")
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "101st"), listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 101).map(Reports::ordinal))
        assertEquals(listOf<Block>(Block.Note("There are no placed results yet.")), Reports.build(sample, ReportRequest(ReportKind.AWARD_LABELS)).blocks)
    }

    @Test fun recordsOnHeatSheetsAndResults() {
        val snapshot = swum().let { MeetSnapshot(it.meet, it.teams, it.athletes, it.events, it.entries, it.results, emptyList()) }
        val record = dev.onemeet.core.model.SwimRecord(
            dev.onemeet.core.model.RecordId("r"), "Meet", EventGender.FEMALE, AgeGroup.andUnder(10), 100, Stroke.FREESTYLE, false, Course.SCY,
            SwimTime.parse("1:19.00"), "Old Holder",
        )
        val session = MeetSession(snapshot.copy(records = listOf(record)))
        val heats = Reports.build(session, ReportRequest(ReportKind.HEAT_SHEET))
        assertEquals(Block.Note("Meet record 1:19.00, Old Holder"), heats.blocks[1], "the record is printed under the event")
        val results = Reports.build(session, ReportRequest(ReportKind.RESULTS)).tables().single()
        assertEquals("New Meet record (was 1:19.00)", results.details.first(), "1st place swam 1:18.00")
    }

    @Test fun standardsOnSheetsAndResults() {
        val base = swum()
        val snapshot = MeetSnapshot(base.meet, base.teams, base.athletes, base.events, base.entries, base.results, emptyList())
        val standard = dev.onemeet.core.model.TimeStandard(
            dev.onemeet.core.model.StandardId("s"), "BB", EventGender.FEMALE, AgeGroup.andUnder(10), 100, Stroke.FREESTYLE, false, Course.SCY, SwimTime.parse("1:20.00"),
        )
        val session = MeetSession(snapshot.copy(standards = listOf(standard)))
        val results = Reports.build(session, ReportRequest(ReportKind.RESULTS)).tables().single()
        assertEquals("Achieved BB", results.details.first(), "1st place swam 1:18.00")
        val psych = Reports.build(session, ReportRequest(ReportKind.PSYCH_SHEET)).tables().first()
        assertTrue(psych.rows.any { it.last().endsWith(" BB") }, "seed times under 1:20.00 show the standard")
        assertTrue(psych.rows.any { !it.last().endsWith(" BB") })
    }

    @Test fun resultsByTeam() {
        val session = swum()
        val report = Reports.build(session, ReportRequest(ReportKind.RESULTS_BY_TEAM))
        val swimmers = session.results.map { it.entry.teamId }.toSet()
        assertEquals(session.teams.filter { it.id in swimmers }.sortedBy { it.code }.map { "${it.code}  ${it.name}" }, report.headings(1).map { it.text }, "teams with results, a page each")
        assertEquals(4, report.tables().sumOf { it.rows.size }, "every swim with a result")
        assertEquals(listOf("Event", "Swim", "Time", "Place", "Points"), report.tables().first().columns.map { it.title })
        val rows = report.tables().flatMap { it.rows }
        assertEquals(setOf("1:18.00", "1:20.00", "DQ 1:15.00"), rows.map { it[2] }.toSet())
        val winner = rows.single { it[2] == "1:18.00" }
        assertEquals("1", winner[3])
        assertTrue(winner[4].isNotEmpty(), "the winner scored")
        assertEquals("", rows.single { it[2].startsWith("DQ") }[3])
        assertTrue(report.tables().flatMap { it.details }.contains("DQ: One-hand touch"))
        assertTrue(report.headings(1).first().detail!!.contains("points"))
        assertEquals(listOf<Block>(Block.Note("There are no results yet.")), Reports.build(sample, ReportRequest(ReportKind.RESULTS_BY_TEAM)).blocks)
    }

    @Test fun standardsAchievedByTeam() {
        val base = swum()
        val snapshot = MeetSnapshot(base.meet, base.teams, base.athletes, base.events, base.entries, base.results, emptyList())
        assertEquals(
            listOf<Block>(Block.Note("This meet has no time standards. Add them in Meet → Time standards.")),
            Reports.build(MeetSession(snapshot), ReportRequest(ReportKind.STANDARDS_ACHIEVED)).blocks,
        )
        fun std(id: String, set: String, time: String) = dev.onemeet.core.model.TimeStandard(
            dev.onemeet.core.model.StandardId(id), set, EventGender.FEMALE, AgeGroup.andUnder(10), 100, Stroke.FREESTYLE, false, Course.SCY, SwimTime.parse(time),
        )
        val session = MeetSession(snapshot.copy(standards = listOf(std("b", "B", "1:25.00"), std("bb", "BB", "1:19.00"))))
        val report = Reports.build(session, ReportRequest(ReportKind.STANDARDS_ACHIEVED))
        val rows = report.tables().flatMap { it.rows }
        assertEquals(listOf("1:18.00" to "BB", "1:20.00" to "B", "1:20.00" to "B").sortedBy { it.toString() }, rows.map { it[2] to it[3] }.sortedBy { it.toString() }, "the hardest standard each valid swim made; not the DQ")
        val winner = session.results.single { it.time == SwimTime.parse("1:18.00") }.entry.swimmer as Swimmer.Individual
        val caption = report.tables().single { t -> t.rows.any { it[2] == "1:18.00" } }.caption!!
        assertEquals("${session.nameOf(session.athlete(winner.athleteId)!!)} (${session.ageOf(session.athlete(winner.athleteId)!!)}): BB", caption)
        assertTrue(report.headings(2).isNotEmpty() && report.headings(1).isEmpty(), "team headings don't start pages")
        val none = MeetSession(snapshot.copy(standards = listOf(std("x", "AAAA", "0:30.00"))))
        assertEquals(listOf<Block>(Block.Note("No swimmer has achieved a time standard yet.")), Reports.build(none, ReportRequest(ReportKind.STANDARDS_ACHIEVED)).blocks)
    }

    @Test fun aMeetWithoutEventsSaysSo() {
        val none = MeetSession(MeetSnapshot(small.meet))
        assertEquals(listOf<Block>(Block.Note("There are no events to print.")), Reports.build(none, ReportRequest(ReportKind.HEAT_SHEET)).blocks)
    }
}
