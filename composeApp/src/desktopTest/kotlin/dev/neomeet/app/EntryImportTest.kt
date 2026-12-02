package dev.neomeet.app

import dev.neomeet.app.edit.EntryImport
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.io.EntryFile
import dev.neomeet.core.io.ImportedAthlete
import dev.neomeet.core.io.ImportedEntry
import dev.neomeet.core.io.ImportedEvent
import dev.neomeet.core.io.ImportedTeam
import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.time.SwimTime
import dev.neomeet.data.MeetFile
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
    private val dir: Path = createTempDirectory("neomeet-import")

    @AfterTest fun cleanUp() {
        file.close()
        dir.deleteRecursively()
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
        assertTrue(plan.skipped.any { "Olga Orr: no birth date" in it })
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
        editor.seedEvents(listOf(entry.eventId), dev.neomeet.core.seeding.SeedingMethod.Standard)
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
        editor.saveEvent(dev.neomeet.core.model.Event(editor.newEventId(), 30, EventGender.FEMALE, AgeGroup.range(11, 12), 200, Stroke.MEDLEY, isRelay = true))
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
        val e1 = dev.neomeet.core.model.EventId("E1")
        editor.seedEvents(listOf(e1), dev.neomeet.core.seeding.SeedingMethod.Standard)
        editor.session.entriesFor(e1).forEachIndexed { i, e ->
            editor.saveResult(e.id, SwimTime.of(1, 10 + i), dev.neomeet.core.results.ResultStatus.OK)
        }
    }

    @Test fun standingsFollowTheMeetsScoring() {
        swimEvent1()
        val session = editor.session
        val standings = session.teamStandings()
        assertEquals(session.teams.size, standings.size, "every team is listed")
        val e1 = session.entriesFor(dev.neomeet.core.model.EventId("E1"))
        val winner = e1.first().teamId
        assertEquals(winner, standings.first().teamId)
        // 16-place scoring, at most 4 scorers per team: the totals add up to the points handed out.
        assertEquals(session.pointsOf(dev.neomeet.core.model.EventId("E1")).values.sum(), standings.sumOf { it.points })
        assertTrue(session.teamStandings(dev.neomeet.core.scoring.ScoreFilter(gender = dev.neomeet.core.model.EventGender.MALE)).all { it.points == 0.0 })

        assertNull(editor.saveMeet(session.meet.copy(scoring = dev.neomeet.core.scoring.ScoringPreset.NONE)))
        assertEquals(emptyList(), editor.session.teamStandings())
        assertEquals(dev.neomeet.core.scoring.ScoringPreset.NONE, file.repository.meet()!!.scoring)
    }

    @Test fun teamScoresReport() {
        swimEvent1()
        val report = dev.neomeet.app.reports.Reports.build(editor.session, dev.neomeet.app.reports.ReportRequest(dev.neomeet.app.reports.ReportKind.TEAM_SCORES))
        val headings = report.blocks.filterIsInstance<dev.neomeet.app.reports.Block.Heading>()
        assertEquals("All events", headings.first().text)
        assertEquals("1 of 24 events scored · 16 places (20-17-16…), relays double", headings.first().detail)
        assertTrue(headings.any { it.text == "Girls" } && headings.any { it.text == "10 & Under" })
        val table = report.blocks.filterIsInstance<dev.neomeet.app.reports.Block.Table>().first()
        assertEquals(editor.session.teams.size, table.rows.size)
    }
}
