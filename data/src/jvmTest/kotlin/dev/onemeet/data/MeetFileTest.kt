package dev.onemeet.data

import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MeetFileTest {
    private val dir: Path = createTempDirectory("onemeet-test")
    private val path: Path = dir.resolve("winter.onemeet")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    @Test fun createThenReopenKeepsEverything() {
        MeetFile.create(path, TestData.snapshot).use { }
        MeetFile.open(path).use { assertSameMeet(TestData.snapshot, it.repository.snapshot()) }
    }

    @Test fun changesAreDurableWithoutAnExplicitSave() {
        MeetFile.create(path, TestData.meet).use { it.repository.saveTeam(TestData.sharks) }
        MeetFile.open(path).use { assertEquals(listOf(TestData.sharks), it.repository.teams()) }
    }

    @Test fun meetIsASingleSelfContainedFile() {
        MeetFile.create(path, TestData.snapshot).use { file ->
            file.repository.saveTeam(Team(TeamId("Z"), "Z", "Zeta"))
            // No WAL/SHM side files that would be left behind when copying the meet.
            assertEquals(listOf(path.name), dir.listDirectoryEntries().map { it.name })
        }
    }

    @Test fun createDoesNotOverwrite() {
        MeetFile.create(path, TestData.meet).use { }
        assertFailsWith<MeetFileException.AlreadyExists> { MeetFile.create(path, TestData.meet) }
    }

    @Test fun createMakesParentDirectories() {
        val nested = dir.resolve("a/b/meet.onemeet")
        MeetFile.create(nested, TestData.meet).use { }
        assertTrue(nested.exists())
    }

    @Test fun failedCreateLeavesNoFile() {
        val broken = TestData.snapshot.copy(teams = emptyList()) // athletes reference missing teams
        assertFailsWith<Exception> { MeetFile.create(path, broken) }
        assertFalse(path.exists())
    }

    @Test fun openMissingFile() {
        assertFailsWith<MeetFileException.NotFound> { MeetFile.open(path) }
    }

    @Test fun openRejectsNonSqliteFile() {
        path.writeText("this is not a database, it is a heat sheet")
        assertFailsWith<MeetFileException.NotAMeetFile> { MeetFile.open(path) }
    }

    @Test fun openRejectsOtherSqliteDatabases() {
        DriverManager.getConnection("jdbc:sqlite:$path").use { it.createStatement().execute("CREATE TABLE x (y)") }
        assertFailsWith<MeetFileException.NotAMeetFile> { MeetFile.open(path) }
    }

    @Test fun openRejectsFilesFromNewerVersions() {
        MeetFile.create(path, TestData.meet).use { }
        DriverManager.getConnection("jdbc:sqlite:$path").use {
            it.createStatement().execute("PRAGMA user_version = ${MeetFile.SCHEMA_VERSION + 1}")
        }
        val e = assertFailsWith<MeetFileException.TooNew> { MeetFile.open(path) }
        assertEquals(MeetFile.SCHEMA_VERSION + 1, e.fileVersion)
    }

    @Test fun headerIdentifiesTheFile() {
        MeetFile.create(path, TestData.meet).use { }
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            fun pragma(name: String) = c.createStatement().executeQuery("PRAGMA $name").use { it.next(); it.getLong(1) }
            assertEquals(MeetFile.APPLICATION_ID.toLong(), pragma("application_id"))
            assertEquals(MeetFile.SCHEMA_VERSION, pragma("user_version"))
        }
    }

    @Test fun saveCopyAsProducesAnIndependentMeetFile() {
        val copy = dir.resolve("copy.onemeet")
        MeetFile.create(path, TestData.snapshot).use { original ->
            original.saveCopyAs(copy)
            original.repository.saveTeam(Team(TeamId("LATE"), "LATE", "Added after copy"))
        }
        MeetFile.open(copy).use { assertSameMeet(TestData.snapshot, it.repository.snapshot()) }
    }

    @Test fun saveCopyAsFromMemory() {
        val copy = dir.resolve("from-memory.onemeet")
        MeetFile.inMemory(TestData.snapshot).use { it.saveCopyAs(copy) }
        MeetFile.open(copy).use { assertSameMeet(TestData.snapshot, it.repository.snapshot()) }
    }

    @Test fun saveCopyAsDoesNotOverwrite() {
        MeetFile.create(path, TestData.meet).use { file ->
            assertFailsWith<MeetFileException.AlreadyExists> { file.saveCopyAs(path) }
        }
    }

    @Test fun schemaVersionIsTwentyEight() = assertEquals(28, MeetFile.SCHEMA_VERSION, "2 change history, 3 saved undo, 4 sessions, 5 relay alternates, 6 entry limits, 7 stored seeding, 8 team scoring, 9 final heats, 10 watch times, 11 entry fees, 12 action origin, 13 check-in, 14 records, 15 official results, 16 time standards, 17 Masters, 18 seeding rules, 19 event scoring, 20 team contacts, 21 entry deadline, 22 lane and age-group seeding, 23 meet type, 24 combined events, 25 high-point options, 26 cut-off times and bonus heats, 27 events in all, 28 dual-meet lanes")

    @Test fun actionsRecordWhereTheyWereMadeAndReplaysKeepIt() = MeetFile.inMemory(TestData.snapshot).use { file ->
        assertEquals(null, file.repository.batches().single().origin, "tools leave it unknown")
        file.repository.origin = "One Meet 9.9 on TEST-PC"
        file.repository.saveTeam(TestData.sharks.copy(name = "Renamed"))
        assertEquals("One Meet 9.9 on TEST-PC", file.repository.batches().last().origin)
        file.rebuildAt(file.repository.batches().last().id).use { copy ->
            assertEquals(listOf(null, "One Meet 9.9 on TEST-PC"), copy.repository.batches().map { it.origin }, "a rebuilt copy keeps each action's origin")
        }
    }

    @Test fun unknownScoringMeansTheDefault() {
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.DEFAULT, dev.onemeet.data.history.scoringPreset(null))
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.DEFAULT, dev.onemeet.data.history.scoringPreset("SOMETHING_NEW"))
        assertEquals(dev.onemeet.core.scoring.ScoringPreset.NONE, dev.onemeet.data.history.scoringPreset("NONE"))
    }
}
