package dev.onemeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.window.DialogProperties
import dev.onemeet.app.edit.FormResult
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.edit.RecordForm
import dev.onemeet.core.io.StandardsCsv
import dev.onemeet.core.model.TimeStandard

/** Meet → Time Standards: the cuts swims are measured against, by set, with CSV import/export. */
@Composable
fun StandardsDialog(editor: MeetEditor, files: CsvFiles?, onClose: () -> Unit) {
    OpenDialogs.Track()
    val session = editor.session
    var editing by remember { mutableStateOf<TimeStandard?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var deletingSet by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.width(760.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Time Standards") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { adding = true }, modifier = Modifier.testTag("Add standard")) { Text("Add standard") }
                    if (files != null) {
                        OutlinedButton(onClick = {
                            files.pickCsv()?.let { (name, text) ->
                                val read = StandardsCsv.read(text, editor::newStandardId)
                                message = editor.importStandards(read.standards, name)
                                    ?: "Imported ${read.standards.size} time standards from $name." + if (read.problems.isEmpty()) "" else "\n\nNot imported:\n" + read.problems.joinToString("\n")
                            }
                        }, modifier = Modifier.testTag("Import standards")) { Text("Import CSV…") }
                        OutlinedButton(onClick = {
                            message = files.saveCsv("${session.meet.name} standards.csv", StandardsCsv.write(session.standards))
                        }, enabled = session.standards.isNotEmpty(), modifier = Modifier.testTag("Export standards")) { Text("Export CSV…") }
                    }
                }
                Text(
                    "A swim at or under a standard's time achieves it. The Run screen and results show the hardest standard achieved; heat and psych sheets show the one each seed time meets.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (session.standards.isEmpty()) {
                    Text("No time standards yet. Add them one by one, or import a CSV file.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                session.standards.groupBy { it.set }.forEach { (set, standards) ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$set (${standards.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { deletingSet = set }, modifier = Modifier.testTag("delete set $set")) { Text("Delete all $set") }
                    }
                    standards.sortedWith(compareBy({ it.course }, { it.distance }, { it.stroke }, { it.ageGroup.minAge ?: 0 }, { it.gender })).forEach { s ->
                        Row(Modifier.fillMaxWidth().testTag("standard ${s.id.value}"), verticalAlignment = Alignment.CenterVertically) {
                            Text(standardSwim(s), Modifier.weight(1f))
                            Text(s.time.format(), Modifier.width(90.dp))
                            TextButton(onClick = { editing = s }) { Text("Edit") }
                            TextButton(onClick = { message = editor.deleteStandard(s.id) }) { Text("Delete") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
    if (adding || editing != null) {
        val standard = editing
        val id = remember(standard) { standard?.id ?: editor.newStandardId() }
        SwimTimeDialog(
            if (standard == null) "Add time standard" else "Edit time standard", "Standard", "e.g. AAAA, Sectionals, Champs",
            standard?.let(RecordForm::of) ?: RecordForm(set = session.standards.lastOrNull()?.set ?: "", course = session.meet.course),
            withHolder = false, onClose = { adding = false; editing = null },
        ) { form ->
            when (val r = form.validateStandard(id)) {
                is FormResult.Invalid -> r.errors to "Please correct the highlighted fields"
                is FormResult.Valid -> emptyMap<String, String>() to editor.saveStandard(r.value)
            }
        }
    }
    deletingSet?.let { set ->
        ConfirmDialog(
            "Delete the $set standards?",
            "All ${session.standards.count { it.set == set }} $set time standards will be removed from this meet. You can undo this.",
            "Delete", onConfirm = { message = editor.deleteStandardSet(set); deletingSet = null }, onDismiss = { deletingSet = null },
        )
    }
    message?.let { MessageDialog("Time Standards", it) { message = null } }
}
