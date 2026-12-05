package dev.onemeet.app.ui

import dev.onemeet.app.shown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.validation.MeetCheck
import dev.onemeet.core.validation.MeetProblem

/** Meet → Check meet: everything [MeetCheck] finds, with "Merge…" for duplicate athletes. */
@Composable
fun CheckMeetDialog(editor: MeetEditor, onClose: () -> Unit) {
    OpenDialogs.Track()
    val session = editor.session
    val problems = MeetCheck.check(
        MeetSnapshot(session.meet, session.teams, session.athletes, session.events, session.entries, session.results, session.sessions),
    )
    var merging by remember { mutableStateOf<MeetProblem.PossibleDuplicate?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Check meet") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (problems.isEmpty()) Text("Nothing to report: no duplicates, lane clashes, ineligible swimmers or loose ends.", Modifier.testTag("checkClean"))
                problems.forEach { p ->
                    Row(Modifier.fillMaxWidth().testTag("problem ${p.message}"), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.describe { it.shown() }, Modifier.weight(1f))
                        if (p is MeetProblem.PossibleDuplicate) {
                            TextButton(onClick = { merging = p }, modifier = Modifier.testTag("merge ${p.message}")) { Text("Merge…") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
    merging?.let { dup ->
        var keepFirst by remember(dup) { mutableStateOf(true) }
        val (a, b) = dup.first to dup.second
        fun describe(x: dev.onemeet.core.model.Athlete) =
            "${session.nameOf(x)}, ${session.team(x.teamId)?.code}, born ${x.birthDate.shown()}, ${session.individualEntriesOf(x.id).size} events"
        FormDialog("Merge duplicate athletes", { merging = null }, {
            val keep = if (keepFirst) a else b
            val drop = if (keepFirst) b else a
            failure = editor.mergeAthletes(keep.id, drop.id)
            merging = null
        }, saveLabel = "Merge") {
            Text("Keep one record; the other's entries, results and relay places move to it, and the other is deleted. You can undo this.")
            ChoiceChips("Keep", listOf(true, false), keepFirst, { if (it) describe(a) else describe(b) }, { keepFirst = it })
            if (a.birthDate != b.birthDate) Hint("The birth dates differ. Only merge if they're the same swimmer.")
        }
    }
    failure?.let { MessageDialog("Couldn't merge", it) { failure = null } }
}
