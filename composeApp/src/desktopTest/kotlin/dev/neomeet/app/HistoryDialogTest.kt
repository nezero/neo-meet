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
            file.repository.origin = "Neo Meet 1.0 on TEST-PC"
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

    @Test fun timesAreLocal() = assertEquals("1970-01-01 01:00:00", historyTime(3_600_000, ZoneOffset.UTC))
}
