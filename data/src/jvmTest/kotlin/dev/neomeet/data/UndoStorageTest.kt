package dev.neomeet.data

import dev.neomeet.core.model.MeetDiff
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.data.history.StoredDiff
import java.nio.file.Path
import java.sql.DriverManager
import kotlin.io.path.copyTo
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Undo/redo stacks stored in the meet file (`undo_action`). */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class UndoStorageTest {
    private val dir: Path = createTempDirectory("neomeet-undo")

    @AfterTest fun cleanUp() = dir.deleteRecursively()

    /** Adding everything in the test meet: a diff that uses every kind of record and optional field. */
    private val everything = MeetDiff.between(MeetSnapshot(TestData.meet.copy(name = "Empty")), TestData.snapshot)

    private fun action(name: String) = UndoAction(name, MeetDiff(teams = listOf(dev.neomeet.core.model.RecordChange(null, Team(TeamId(name), name, name)))))

    @Test fun diffsSurviveTheRoundTrip() {
        assertEquals(everything, StoredDiff.decode(StoredDiff.encode(everything)))
        assertEquals(everything.reversed(), StoredDiff.decode(StoredDiff.encode(everything.reversed())))
        assertTrue(everything.results.isNotEmpty() && everything.entries.any { it.after!!.swimmer is dev.neomeet.core.model.Swimmer.Relay })
    }

    @Test fun storedFormatIsStable() {
        // Written by this version; must keep decoding in later versions.
        val json = """{"teams":[{"after":{"id":"T","code":"T","name":"Tee","lsc":null}}],"futureField":1}"""
        assertEquals(MeetDiff(teams = listOf(dev.neomeet.core.model.RecordChange(null, Team(TeamId("T"), "T", "Tee")))), StoredDiff.decode(json))
    }

    @Test fun stacksAreLastInFirstOutAndTrimmedFromTheBottom() = MeetFile.inMemory(TestData.snapshot).use { file ->
        val repo = file.repository
        listOf("a", "b", "c").forEach { repo.pushUndoAction(UndoStack.UNDO, action(it)) }
        repo.pushUndoAction(UndoStack.REDO, action("r"))
        repo.popUndoAction(UndoStack.UNDO)
        assertEquals(listOf("a", "b"), repo.undoActions(UndoStack.UNDO).map { it.description })
        repo.pushUndoAction(UndoStack.UNDO, action("d"))
        repo.trimUndoActions(UndoStack.UNDO, 2)
        assertEquals(listOf("b", "d"), repo.undoActions(UndoStack.UNDO).map { it.description })
        assertEquals(listOf("r"), repo.undoActions(UndoStack.REDO).map { it.description }, "stacks are separate")
        repo.clearUndoActions(UndoStack.REDO)
        assertEquals(emptyList(), repo.undoActions(UndoStack.REDO))
        repo.popUndoAction(UndoStack.REDO) // empty: no-op
    }

    @Test fun undoStateIsNotPartOfTheHistory() = MeetFile.inMemory(TestData.snapshot).use { file ->
        val batches = file.repository.batches()
        file.repository.transaction("Push") { file.repository.pushUndoAction(UndoStack.UNDO, UndoAction("x", everything)) }
        assertEquals(batches, file.repository.batches())
        assertEquals(null, file.verifyHistory())
    }

    @Test fun stacksAreKeptInTheFile() {
        val path = dir.resolve("meet.neomeet")
        MeetFile.create(path, TestData.snapshot).use { it.repository.pushUndoAction(UndoStack.UNDO, UndoAction("Big", everything)) }
        MeetFile.open(path).use { assertEquals(listOf(UndoAction("Big", everything)), it.repository.undoActions(UndoStack.UNDO)) }
    }

    @Test fun version2FileIsMigrated() {
        val path = dir.resolve("v2.neomeet")
        Path.of("src/commonMain/sqldelight/databases/2.db").copyTo(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { c ->
            val st = c.createStatement()
            st.execute("PRAGMA application_id = ${MeetFile.APPLICATION_ID}")
            st.execute("PRAGMA user_version = 2")
            st.execute("INSERT INTO meet (id, name, start_date, end_date, age_up_date, course, lane_count, first_lane) VALUES (1, 'V2 Meet', '2026-01-10', '2026-01-10', '2026-01-10', 'SCM', 6, 1)")
        }
        MeetFile.open(path).use { file ->
            assertTrue(dir.resolve("v2.v2.neomeet").exists(), "copy kept before upgrading")
            assertEquals(emptyList(), file.repository.undoActions(UndoStack.UNDO))
            file.repository.pushUndoAction(UndoStack.UNDO, action("a"))
            assertEquals(1, file.repository.undoActions(UndoStack.UNDO).size)
        }
    }
}
