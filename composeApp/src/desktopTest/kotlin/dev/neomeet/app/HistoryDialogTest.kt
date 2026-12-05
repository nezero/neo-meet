package dev.neomeet.app

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.data.ChangeBatch
import dev.neomeet.data.MeetFile
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class HistoryDialogTest {
    @Test fun listsActionsAndRestoresOne() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            file.repository.origin = "One Meet 1.0 on TEST-PC"
            val editor = MeetEditor(RepositoryStore(file.repository))
            editor.saveTeam(dev.neomeet.core.model.Team(dev.neomeet.core.model.TeamId("nm"), "NM", "Neo Mariners"))
            var restored: ChangeBatch? = null
            setContent { HistoryDialog(file.repository, onRestore = { restored = it }, onClose = {}) }
            onNodeWithText("2 actions, newest first").assertExists()
            onNodeWithTag("batch 2").assertExists() // "Add team NM (Neo Mariners)", newest first
            onNodeWithTag("batchChanges").assertExists()
            onNodeWithTag("historySearch").performTextInput("create")
            onNodeWithTag("batch 1").performClick()
            onNodeWithTag("restoreHere").performClick()
            assertEquals(1L, restored!!.id)
        }
    }

    @Test fun anAthletesHistoryIncludesTheirEntriesEvenDeletedOnes() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val entry = editor.session.entries.first { it.swimmer is dev.neomeet.core.model.Swimmer.Individual }
            val athlete = editor.session.athlete((entry.swimmer as dev.neomeet.core.model.Swimmer.Individual).athleteId)!!
            val other = editor.session.athletes.first { it.id != athlete.id }
            kotlin.test.assertNull(editor.saveAthlete(athlete.copy(lastName = "Renamed")))
            kotlin.test.assertNull(editor.deleteEntry(entry.id))
            kotlin.test.assertNull(editor.saveAthlete(other.copy(lastName = "Elsewhere")))
            val changes = file.repository.changesForAthlete(athlete.id.value)
            val ops = changes.map { it.change.op }
            kotlin.test.assertTrue("athlete.save" in ops && "entry.delete" in ops, ops.toString())
            kotlin.test.assertTrue(changes.none { it.change.recordId == other.id.value })
            setContent { RecordHistoryDialog(file.repository, "Renamed", changes) {} }
            onNodeWithText("History of Renamed").assertExists()
            onNodeWithTag("recordBatch ${file.repository.lastBatchId()!! - 1}").assertExists() // the deletion, newest of this athlete's
            onNodeWithTag("recordBatch ${file.repository.lastBatchId()!!}").assertDoesNotExist()
        }
    }

    @Test fun timesAreLocal() = assertEquals("1970-01-01 01:00:00", historyTime(3_600_000, ZoneOffset.UTC))
}
