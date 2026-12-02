package dev.neomeet.data

import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.data.TestData.ava
import dev.neomeet.data.TestData.sharks
import dev.neomeet.data.TestData.snapshot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** [MeetRepository.revision]: the change notification that keeps several windows in sync. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class RevisionTest {
    private val file = MeetFile.inMemory(snapshot)
    private val repo = file.repository
    private val dir: Path = createTempDirectory("neomeet-revision")

    @AfterTest fun cleanUp() {
        file.close()
        dir.deleteRecursively()
    }

    private val extra = Team(TeamId("X"), "X", "Extra")

    @Test fun eachCommittedWriteCountsOnce() {
        val start = repo.revision.value
        repo.saveTeam(extra)
        assertEquals(start + 1, repo.revision.value)
        repo.transaction("Several") {
            repo.saveTeam(extra.copy(name = "Renamed"))
            repo.transaction("Nested joins the outer one") { repo.deleteTeam(extra.id) }
        }
        assertEquals(start + 2, repo.revision.value, "one transaction, one notification")
    }

    @Test fun readsAndRollbacksDontCount() {
        val start = repo.revision.value
        repo.snapshot()
        repo.transaction("Read only") { repo.teams() }
        assertFails { repo.transaction("Fails") { repo.saveTeam(extra); repo.deleteTeam(sharks.id) } }
        assertEquals(start, repo.revision.value)
        assertEquals(null, repo.teams().firstOrNull { it.id == extra.id }, "rolled back")
    }

    @Test fun announcedOnlyAfterTheCommit() {
        val start = repo.revision.value
        repo.transaction("Edit") {
            repo.saveAthlete(ava.copy(firstName = "Avery"))
            assertEquals(start, repo.revision.value, "not while the transaction is still open")
        }
        assertEquals(start + 1, repo.revision.value)
    }

    @Test fun undoListChangesCountToo() {
        val start = repo.revision.value
        repo.pushUndoAction(UndoStack.UNDO, UndoAction("x", dev.neomeet.core.model.MeetDiff()))
        assertEquals(start + 1, repo.revision.value)
        repo.transaction("Edit with its undo entry") {
            repo.saveTeam(extra)
            repo.pushUndoAction(UndoStack.UNDO, UndoAction("y", dev.neomeet.core.model.MeetDiff()))
        }
        assertEquals(start + 2, repo.revision.value)
    }

    @Test fun collectorsSeeTheNewMeet() = runBlocking {
        MeetFile.create(dir.resolve("meet.neomeet"), snapshot).use { onDisk ->
            val r = onDisk.repository
            val before = r.revision.value
            r.saveTeam(extra)
            r.revision.first { it > before }
            assertEquals("Extra", r.teams().first { it.id == extra.id }.name)
        }
    }
}
