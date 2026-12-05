package dev.onemeet.app

import dev.onemeet.app.edit.EntryImport
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.io.EntryFile
import dev.onemeet.core.io.ImportedAthlete
import dev.onemeet.core.io.ImportedEntry
import dev.onemeet.core.io.ImportedEvent
import dev.onemeet.core.io.ImportedTeam
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.time.SwimTime
import dev.onemeet.data.MeetFile
import kotlinx.datetime.LocalDate
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.outputStream
import kotlin.io.path.writeBytes
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class EntryImportTest {
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))
    private val session get() = editor.session
    private var ids = 0
    private val newId = { "imp${++ids}" }
    private val dir: Path = createTempDirectory("onemeet-import")

    @AfterTest fun cleanUp() {
        file.close()
        dir.deleteRecursively()
    }

    @Test fun csvEntriesMatchEventsByNumber() {
        val csv = dir.resolve("entries.csv")
        // A spreadsheet saved as UTF-8 with a byte-order mark, and an accented name.
        csv.toFile().writeText(
            "\uFEFFteam,last_name,first_name,gender,birth_date,event,seed_time\n" +
                "NM,Novák,Nina,F,2014-02-03,3,1:05.32\n" +
                "NM,Novák,Nina,F,2014-02-03,41,1:00.00\n",
            Charsets.UTF_8,
        )
        val read = EntryFileLoader.load(csv)
        val plan = EntryImport.plan(session, read, "entries.csv", newId)
        assertEquals(listOf("Novák"), plan.newAthletes.map { it.lastName })
        assertEquals(listOf(3), plan.newEntries.map { session.event(it.eventId)!!.number })
        assertEquals(listOf("Novák, Nina: no event 41 in this meet"), plan.skipped)
        assertNull(editor.importEntries(plan))
        assertNull(file.verifyHistory())
    }

    @Test fun csvRelaysMatchTheirLegs() {
        val relayEvent = dev.onemeet.core.model.Event(dev.onemeet.core.model.EventId("R1"), 90, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true)
        assertNull(editor.saveEvent(relayEvent))
        val team = session.teams.first()
        val (a, b) = session.athletes.filter { it.teamId == team.id && it.gender == Gender.FEMALE }
        val csv = dir.resolve("relays.csv")
        csv.toFile().writeText(
            "team,last_name,first_name,gender,birth_date,event,seed_time,relay,leg1,leg2,leg3\n" +
                "${team.code},,,,,90,1:59.00,A,\"${a.lastName}, ${a.firstName}\",${b.firstName} ${b.lastName},Nobody Here\n" +
                "${team.code},,,,,3,,B,,,\n",
        )
        val plan = EntryImport.plan(session, EntryFileLoader.load(csv), "relays.csv", newId)
        val relay = plan.newEntries.single().swimmer as Swimmer.Relay
        assertEquals(listOf(a.id, b.id), relay.legs)
        assertEquals(team.id to 'A', relay.teamId to relay.letter)
        assertEquals(SwimTime.parse("1:59.00"), plan.newEntries.single().seedTime)
        assertTrue(plan.newAthletes.isEmpty())
        assertTrue(plan.skipped.any { "Nobody Here (${team.code}): not in the meet" in it }, plan.skipped.toString())
        assertTrue(plan.skipped.any { "event 3 is an individual event" in it }, plan.skipped.toString())
        assertNull(editor.importEntries(plan))
        assertNull(file.verifyHistory())
    }

    // Sample meet: event 3 is Girls 11-12 100 Yard Freestyle; there's no 400 IM.
    private val free = ImportedEvent(3, EventGender.FEMALE, AgeGroup.range(11, 12), 100, Stroke.FREESTYLE, false)
    private val missing = ImportedEvent(40, EventGender.FEMALE, AgeGroup.range(11, 12), 400, Stroke.MEDLEY, false)
    private val known = SampleMeet.create().athletes.first { it.gender == Gender.FEMALE }

    private fun entryFile(seed: String = "1:05.32") = EntryFile(
        "Winter", listOf(ImportedTeam("NM", "Neo Mariners", "PC"), ImportedTeam("AQ", "Aqua Comets", null)),
        listOf(
            ImportedAthlete("1", "NM", "Nina", "Novak", Gender.FEMALE, LocalDate(2014, 2, 3)),
            ImportedAthlete("2", "NM", "Olga", "Orr", Gender.FEMALE, null),
            ImportedAthlete("3", "AQ", known.firstName, known.lastName.uppercase(), known.gender, known.birthDate),
        ),
        listOf(
            ImportedEntry.Individual(free.copy(number = 99), "1", SwimTime.parse(seed), Course.SCY), // number differs: matched by swim
            ImportedEntry.Individual(free, "2", null, null),
            ImportedEntry.Individual(missing, "1", null, null),
            ImportedEntry.Individual(free, "3", SwimTime.parse("1:10.00"), Course.LCM),
        ),
    )

    @Test fun plansTeamsSwimmersAndEntries() {
        val plan = EntryImport.plan(session, entryFile(), "NM.hy3", newId)
        assertEquals(listOf("NM"), plan.newTeams.map { it.code }, "AQ is already in the meet")
        assertEquals(listOf("Novak"), plan.newAthletes.map { it.lastName })
        assertEquals(1, plan.knownAthletes, "matched by name (any case) and birth date")
        val nina = plan.newAthletes.single().id
        assertEquals("E3", plan.newEntries.single { (it.swimmer as Swimmer.Individual).athleteId == nina }.eventId.value, "event 99 in the file is event 3 here")
        // The known swimmer's entry is new, or an update of the one they have.
        assertEquals(1, (plan.newEntries + plan.changedEntries).count { (it.swimmer as Swimmer.Individual).athleteId == known.id })
        assertTrue(plan.skipped.any { "Olga Orr (NM): not in the meet, and the file has no birth date" in it })
        assertTrue(plan.skipped.any { "Novak, Nina: no #40 Girls 11-12 400 IM in this meet" in it }, "${plan.skipped}")
    }

    @Test fun importingIsOneActionAndImportingAgainOnlyUpdates() {
        val plan = EntryImport.plan(session, entryFile(), "NM.hy3", newId)
        assertNull(editor.importEntries(plan))
        assertEquals("Import entries from NM.hy3", editor.undoDescription)
        val nina = session.athletes.single { it.lastName == "Novak" }
        val entry = session.individualEntriesOf(nina.id).single()
        assertEquals(SwimTime.parse("1:05.32"), entry.seedTime)
        assertNull(entry.seedCourse, "the meet's course is stored as none")

        val again = EntryImport.plan(session, entryFile(), "NM.hy3", newId)
        assertTrue(again.isEmpty, "nothing new the second time")
        editor.seedEvents(listOf(entry.eventId), dev.onemeet.core.seeding.SeedingMethod.Standard)
        val updated = EntryImport.plan(session, entryFile(seed = "1:04.00"), "NM.hy3", newId)
        assertEquals(1, updated.changedEntries.size)
        editor.importEntries(updated)
        val after = session.individualEntriesOf(nina.id).single()
        assertEquals(SwimTime.parse("1:04.00"), after.seedTime)
        assertTrue(after.isSeeded, "an update keeps the entry's heat")
        assertNull(editor.undo())
        assertNull(editor.undo())
        assertNull(editor.undo())
        assertTrue(session.athletes.none { it.lastName == "Novak" }, "one undo per import")
        assertNull(file.verifyHistory())
    }

    @Test fun relaysKeepOnlyTeamSwimmers() {
        val relay = ImportedEvent(null, EventGender.FEMALE, AgeGroup.range(11, 12), 200, Stroke.MEDLEY, true)
        editor.saveEvent(dev.onemeet.core.model.Event(editor.newEventId(), 30, EventGender.FEMALE, AgeGroup.range(11, 12), 200, Stroke.MEDLEY, isRelay = true))
        val f = entryFile().copy(entries = listOf(ImportedEntry.Relay(relay, "NM", 'A', SwimTime.parse("2:30.00"), Course.SCY, legs = listOf("1", "3"))))
        val plan = EntryImport.plan(session, f, "NM.hy3", newId)
        val r = plan.newEntries.single().swimmer as Swimmer.Relay
        assertEquals(1, r.legs.size, "the AQ swimmer is left off an NM relay")
        assertTrue(plan.skipped.any { "left off relay 'A' in event 30: on another team" in it })
    }

    @Test fun loadsFromAZipInLatin1() {
        val hy3 = listOf(
            "A1".padEnd(130),
            "C1AQ   Aqua Comets".padEnd(130),
            ("D1F  101" + "Müller".padEnd(20) + "Zoë".padEnd(20)).padEnd(88) + "06152014",
        ).joinToString("\r\n").toByteArray(Charsets.ISO_8859_1)
        val zip = dir.resolve("entries.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("readme.txt")); z.write("hi".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("AQ-Entries.hy3")); z.write(hy3); z.closeEntry()
        }
        val read = EntryFileLoader.load(zip)
        assertEquals("Müller" to "Zoë", read.athletes.single().let { it.lastName to it.firstName })
        dir.resolve("plain.hy3").writeBytes(hy3)
        assertEquals(read, EntryFileLoader.load(dir.resolve("plain.hy3")))
    }
}

class TeamScoresAppTest {
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))

    @AfterTest fun close() = file.close()

    /** Event 1 (girls 10 & under): every swimmer gets a time, fastest first in entry order. */
    private fun swimEvent1() {
        val e1 = dev.onemeet.core.model.EventId("E1")
        editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.session.entriesFor(e1).forEachIndexed { i, e ->
            editor.saveResult(e.id, SwimTime.of(1, 10 + i), dev.onemeet.core.results.ResultStatus.OK)
        }
    }

    @Test fun standingsFollowTheMeetsScoring() {
        swimEvent1()
        val session = editor.session
        val standings = session.teamStandings()
        assertEquals(session.teams.size, standings.size, "every team is listed")
        val e1 = session.entriesFor(dev.onemeet.core.model.EventId("E1"))
        val winner = e1.first().teamId
        assertEquals(winner, standings.first().teamId)
        // 16-place scoring, at most 4 scorers per team: the totals add up to the points handed out.
        assertEquals(session.pointsOf(dev.onemeet.core.model.EventId("E1")).values.sum(), standings.sumOf { it.points })
        assertTrue(session.teamStandings(dev.onemeet.core.scoring.ScoreFilter(gender = dev.onemeet.core.model.EventGender.MALE)).all { it.points == 0.0 })

        assertNull(editor.saveMeet(session.meet.copy(scoring = dev.onemeet.core.scoring.ScoringPreset.NONE)))
        assertEquals(emptyList(), editor.session.teamStandings())
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.NONE, file.repository.meet()!!.scoring)
    }

    @Test fun headToHeadScores() {
        swimEvent1()
        val session = editor.session
        val teams = session.dualTeams
        assertTrue(teams.size >= 3, "the sample is a multi-team meet")
        val scores = session.headToHead()
        assertEquals(teams.size * (teams.size - 1) / 2, scores.size, "every pair once")
        // Each pair's points are those of its own two teams' swims, placed among themselves.
        val e1 = dev.onemeet.core.model.EventId("E1")
        val first = scores.first()
        val pair = setOf(first.teamA, first.teamB)
        val ranked = dev.onemeet.core.results.Ranker.replace(session.ranked(e1).filter { it.result.entry.teamId in pair })
        val expected = dev.onemeet.core.scoring.Scorer.scoreEvent(ranked, false, session.meet.scoring.rules!!).groupBy { it.ranked.result.entry.teamId }.mapValues { (_, v) -> v.sumOf { it.points } }
        assertEquals(expected[first.teamA] ?: 0.0, first.pointsA)
        assertEquals(expected[first.teamB] ?: 0.0, first.pointsB)
        // The Team Scores printout adds the pairs and the records.
        val report = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.TEAM_SCORES))
        val tables = report.blocks.filterIsInstance<dev.onemeet.app.reports.Block.Table>()
        assertEquals(scores.size, tables.first { it.caption == "Head to head" }.rows.size)
        assertEquals(teams.size, tables.first { it.caption == "Dual meet records" }.rows.size)
        assertEquals("2 wins, 1 loss", dev.onemeet.app.ui.recordText(dev.onemeet.core.scoring.DualRecord(first.teamA, 2, 1, 0)))
        assertEquals("1 win, 0 losses, 1 tie", dev.onemeet.app.ui.recordText(dev.onemeet.core.scoring.DualRecord(first.teamA, 1, 0, 1)))
    }

    @Test fun teamScoresReport() {
        swimEvent1()
        val report = dev.onemeet.app.reports.Reports.build(editor.session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.TEAM_SCORES))
        val headings = report.blocks.filterIsInstance<dev.onemeet.app.reports.Block.Heading>()
        assertEquals("All events", headings.first().text)
        assertEquals("1 of 24 events scored · 16 places (20-17-16…), relays double", headings.first().detail)
        assertTrue(headings.any { it.text == "Girls" } && headings.any { it.text == "10 & Under" })
        val table = report.blocks.filterIsInstance<dev.onemeet.app.reports.Block.Table>().first()
        assertEquals(editor.session.teams.size, table.rows.size)
    }
}

class FinalsTest {
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))
    private val session get() = editor.session
    private val ok = dev.onemeet.core.results.ResultStatus.OK

    @AfterTest fun close() = file.close()

    /** Event 5 (Girls 13 & Over 100 free, 22 swimmers) as prelims, all swum: swimmer i swims 1:00 + i seconds. */
    private fun swumPrelims(): dev.onemeet.core.model.Event {
        val e5 = session.events.single { it.number == 5 }
        assertNull(editor.saveEvent(e5.copy(round = dev.onemeet.core.model.Round.PRELIM)))
        editor.seedEvents(listOf(e5.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        session.entriesFor(e5.id).sortedBy { it.id.value }.forEachIndexed { i, e -> editor.saveResult(e.id, SwimTime.of(1, i), ok) }
        return session.event(e5.id)!!
    }

    @Test fun finalsAreFilledFromThePrelimsWithTheAFinalLast() {
        val prelims = swumPrelims()
        assertEquals("Create the finals of event 5 first", editor.seedFinals(prelims.id))
        assertNull(editor.createFinals(prelims.id, 2))
        val finals = session.finalsOf(prelims)!!
        assertEquals(dev.onemeet.core.model.Round.FINAL to 2, finals.round to finals.finalHeats)
        assertNull(editor.seedFinals(prelims.id))
        assertEquals("Seed finals of event 5", editor.undoDescription)
        val heats = session.heats(finals.id)
        assertEquals(listOf(8, 8), heats.map { it.size }, "8 lanes × A and B finals")
        val prelimTime = { e: dev.onemeet.core.model.Entry -> e.seedTime!! }
        assertTrue(heats[1].lanes.maxOf { prelimTime(it.entry) } < heats[0].lanes.minOf { prelimTime(it.entry) }, "the A final (last heat) has the fastest 8")
        assertEquals("A final", session.heatLabel(finals, 2, 2))
        assertEquals("B final", session.heatLabel(finals, 1, 2))

        // The B final's winner swims faster than everyone in the A final, but still places 9th.
        heats[1].lanes.forEachIndexed { i, l -> editor.saveResult(l.entry.id, SwimTime.of(1, 10 + i), ok) }
        heats[0].lanes.forEachIndexed { i, l -> editor.saveResult(l.entry.id, SwimTime.of(0, 50 + i), ok) }
        val places = session.ranked(finals.id).associate { it.result.entry.id to it.place }
        assertEquals(9, places[heats[0].lanes.first().entry.id])
        assertEquals((1..16).toSet(), places.values.filterNotNull().toSet())
        // Team scores count the finals, not the prelims.
        assertEquals(session.pointsOf(finals.id).values.sum(), session.teamStandings().sumOf { it.points })
        assertEquals("The finals of event 5 have been swum", editor.seedFinals(prelims.id))
        assertNull(file.verifyHistory())
    }

    @Test fun bonusHeatSwimsBeforeTheFinalsForATimeOnly() {
        val prelims = swumPrelims()
        assertNull(editor.createFinals(prelims.id, 1))
        assertNull(editor.saveEvent(session.finalsOf(prelims)!!.copy(bonusHeat = true)))
        val finals = session.finalsOf(prelims)!!
        assertNull(editor.seedFinals(prelims.id))
        val heats = session.heats(finals.id)
        assertEquals(listOf(8, 8), heats.map { it.size }, "a bonus heat of the next 8, then the final")
        assertTrue(heats[0].lanes.all { it.entry.exhibition } && heats[1].lanes.none { it.entry.exhibition })
        assertTrue(heats[0].lanes.minOf { it.entry.seedTime!! } > heats[1].lanes.maxOf { it.entry.seedTime!! }, "places 9-16 of the prelims")
        assertEquals("Bonus heat", session.heatLabel(finals, 1, 2))
        assertEquals("Final", session.heatLabel(finals, 2, 2))
        // A bonus swim faster than the final still takes no place or points.
        heats[0].lanes.forEachIndexed { i, l -> editor.saveResult(l.entry.id, SwimTime.of(0, 40 + i), ok) }
        heats[1].lanes.forEachIndexed { i, l -> editor.saveResult(l.entry.id, SwimTime.of(0, 50 + i), ok) }
        val ranked = session.ranked(finals.id)
        assertEquals((1..8).toList() + List(8) { null }, ranked.map { it.place })
        assertTrue(session.pointsOf(finals.id).filterKeys { id -> heats[0].lanes.any { it.entry.id == id } }.values.all { it == 0.0 })
        // With A and B finals, the bonus heat follows the B final.
        val two = session.event(finals.id)!!.copy(finalHeats = 2)
        assertEquals("Bonus heat", session.heatLabel(two, 1, 3))
        assertEquals("B final", session.heatLabel(two, 2, 3))
        assertEquals("A final", session.heatLabel(two, 3, 3))
        assertNull(file.verifyHistory())
    }

    @Test fun cutoffTimeWarnsFastEntries() {
        val e = session.events.first { !it.isRelay }
        assertNull(editor.saveEvent(e.copy(cutoffTime = SwimTime.parse("40.00"))))
        val athlete = session.athletes.first { session.isEligible(it, e) }
        val warnings = { seed: String? -> session.entryWarnings(athlete.id, e.id, seed?.let(SwimTime::parse), null) }
        assertTrue(warnings("39.99").any { "isn't slower than the event's cut-off of 40.00" in it })
        assertTrue(warnings("40.00").any { "cut-off" in it }, "at the cut-off is too fast")
        assertTrue(warnings("40.01").none { "cut-off" in it })
        assertTrue(warnings(null).none { "cut-off" in it }, "NT is fine")
        val heading = dev.onemeet.app.reports.Reports.build(session, dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.PSYCH_SHEET))
            .blocks.filterIsInstance<dev.onemeet.app.reports.Block.Heading>().first { it.text.startsWith("Event ${e.number} ") }
        assertTrue("Slower than 40.00" in heading.detail.orEmpty())
    }

    @Test fun prelimsSemiFinalsAndFinals() {
        val prelims = swumPrelims()
        assertNull(editor.createFinals(prelims.id, 1, withSemis = true))
        assertEquals("Create semi-finals and finals of event 5", editor.undoDescription)
        val semis = session.semisOf(prelims)!!
        val finals = session.finalsOf(prelims)!!
        assertEquals("Seed and swim the semi-finals of event 5 first", editor.seedFinals(prelims.id))
        assertNull(editor.seedSemis(prelims.id))
        val semiHeats = session.heats(semis.id)
        assertEquals(listOf(8, 8), semiHeats.map { it.size }, "two semi-finals of 8")
        assertEquals("Semi-final 1 of 2", session.heatLabel(semis, 1, 2))
        // Circle-seeded: the fastest two prelims swimmers are in different semis.
        val byPrelimTime = semiHeats.flatMap { h -> h.lanes.map { it.entry.seedTime!! to h.number } }.sortedBy { it.first.hundredths }
        assertTrue(byPrelimTime[0].second != byPrelimTime[1].second)
        assertEquals("16 swimmers in the semi-finals of event 5 have no result yet", editor.seedFinals(prelims.id))
        // The semis reverse the prelims order: the slowest qualifier swims fastest.
        semiHeats.flatMap { it.lanes }.sortedByDescending { it.entry.seedTime!!.hundredths }.forEachIndexed { i, l ->
            editor.saveResult(l.entry.id, SwimTime.of(0, 50 + i), ok)
        }
        assertNull(editor.seedFinals(prelims.id))
        val fastestEightInSemis = session.ranked(semis.id).sortedBy { it.place }.take(8).map { it.result.entry.swimmer }.toSet()
        assertEquals(fastestEightInSemis, session.entriesFor(finals.id).map { it.swimmer }.toSet(), "finalists come from the semis")
        assertTrue(session.teamStandings().all { it.points == 0.0 }, "prelims and semis don't score when there are finals")
    }

    @Test fun finalsWaitForEveryPrelimsResultAndForSwimOffs() {
        val prelims = swumPrelims()
        editor.createFinals(prelims.id, 1)
        val last = session.entriesFor(prelims.id).sortedBy { it.id.value }
        editor.deleteResult(last.last().id)
        assertEquals("1 swimmer in the prelims of event 5 has no result yet", editor.seedFinals(prelims.id))
        editor.saveResult(last.last().id, SwimTime.of(2, 0), ok)
        // 8th and 9th tie: a swim-off decides.
        editor.saveResult(last[8].id, SwimTime.of(1, 7), ok)
        val message = editor.seedFinals(prelims.id)!!
        assertTrue("are tied for the last place in the finals. Click Create swim-off" in message, message)
        val finals = session.finalsOf(prelims)!!
        assertTrue(session.entriesFor(finals.id).isEmpty())

        // A swim-off decides: the tied swimmers swim again; the faster takes the last place.
        val tied = session.finalsBubbleTie(prelims)
        assertEquals(2, tied.size)
        assertNull(editor.createSwimOff(prelims.id))
        assertEquals("Create swim-off for event 5", editor.undoDescription)
        val swimOff = session.swimOffOf(prelims)!!
        assertEquals(dev.onemeet.core.model.Round.SWIM_OFF, swimOff.round)
        assertEquals(tied.map { it.swimmer }.toSet(), session.entriesFor(swimOff.id).map { it.swimmer }.toSet())
        assertEquals("Event 5 already has a swim-off", editor.createSwimOff(prelims.id))
        assertEquals("Enter every result of the swim-off for event 5 first", editor.seedFinals(prelims.id))
        val (winner, loser) = session.entriesFor(swimOff.id).sortedBy { it.id.value }
        editor.saveResult(winner.id, SwimTime.of(1, 6), ok)
        editor.saveResult(loser.id, SwimTime.of(1, 8), ok)
        assertNull(editor.seedFinals(prelims.id))
        val inFinals = session.entriesFor(finals.id).map { it.swimmer }
        assertEquals(8, inFinals.size)
        assertTrue(winner.swimmer in inFinals && loser.swimmer !in inFinals)
        assertTrue(session.teamStandings().sumOf { it.points } == 0.0, "nothing has scored: the finals aren't swum, and swim-offs don't score")
    }
}

class AthleteSwimsTest {
    private val file = MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))

    @AfterTest fun close() = file.close()

    @Test fun swimsInSwimmingOrderWithResultsAndRelays() {
        val session0 = editor.session
        val athlete = session0.athletes.first { session0.individualEntriesOf(it.id).size >= 2 }
        val relay = dev.onemeet.core.model.Event(editor.newEventId(), 30, dev.onemeet.core.model.EventGender.MIXED, dev.onemeet.core.model.AgeGroup.OPEN, 200, dev.onemeet.core.model.Stroke.FREESTYLE, isRelay = true)
        editor.saveEvent(relay)
        editor.saveEntry(dev.onemeet.core.model.Entry(editor.newEntryId(), relay.id, dev.onemeet.core.model.Swimmer.Relay(athlete.teamId, 'A', alternates = listOf(athlete.id))))
        val first = editor.session.individualEntriesOf(athlete.id).minBy { editor.session.event(it.eventId)!!.number }
        editor.seedEvents(listOf(first.eventId), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.saveResult(first.id, SwimTime.of(0, 50), dev.onemeet.core.results.ResultStatus.OK)

        val swims = editor.session.swimsOf(athlete.id)
        assertEquals(editor.session.individualEntriesOf(athlete.id).size + 1, swims.size)
        assertEquals(swims.map { it.event.number }.dropLast(1).sorted(), swims.map { it.event.number }.dropLast(1), "swimming order (the relay is in no session: last)")
        val swum = swims.first { it.entry.id == first.id }
        assertEquals(1, swum.place)
        assertEquals(20.0, swum.points, "first place, 16-place scoring")
        assertEquals("Alternate", swims.last().relayRole)
    }

    @Test fun achievementsOfASwim() {
        val session0 = editor.session
        val entry = session0.entries.first { it.swimmer is dev.onemeet.core.model.Swimmer.Individual && session0.effectiveSeed(it) != null }
        val event = session0.event(entry.eventId)!!
        val athleteId = (entry.swimmer as dev.onemeet.core.model.Swimmer.Individual).athleteId
        val seed = session0.effectiveSeed(entry)!!
        val time = SwimTime(seed.hundredths - 123)
        editor.importStandards(
            listOf("B" to seed, "A" to SwimTime(seed.hundredths - 100), "AA" to SwimTime(seed.hundredths - 200)).map { (set, t) ->
                dev.onemeet.core.model.TimeStandard(editor.newStandardId(), set, event.gender, event.ageGroup, event.distance, event.stroke, false, session0.meet.course, t)
            },
            "test",
        )
        editor.seedEvents(listOf(event.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.saveResult(entry.id, time, dev.onemeet.core.results.ResultStatus.OK)
        val swim = editor.session.swimsOf(athleteId).single { it.entry.id == entry.id }
        assertEquals(listOf("−1.23 from seed", "Achieved A"), editor.session.achievements(swim))
        assertEquals(listOf("A" to 1), editor.session.standardsAchieved(athleteId))
        editor.saveResult(entry.id, SwimTime(seed.hundredths + 50), dev.onemeet.core.results.ResultStatus.OK)
        assertEquals(listOf("+0.50 on seed"), editor.session.achievements(editor.session.swimsOf(athleteId).single { it.entry.id == entry.id }))
    }
}
