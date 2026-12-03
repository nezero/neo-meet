package dev.neomeet.app.ui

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
import androidx.compose.material3.HorizontalDivider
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
import dev.neomeet.app.edit.FormResult
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.app.edit.RecordForm
import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.SwimRecord

/** Reading and writing records files; the desktop app shows its file dialogs. */
interface RecordFiles {
    /** Lets the user pick a CSV file; its name and text, or `null` if cancelled. */
    fun pickCsv(): Pair<String, String>?

    /** Saves [text] as a CSV file the user picks. Returns an error message, or `null`. */
    fun saveCsv(suggestedName: String, text: String): String?
}

/** "Girls 11-12 50 Freestyle SCY" for a record. */
fun recordSwim(r: SwimRecord): String {
    val who = when (r.gender) {
        EventGender.MIXED -> "Mixed"
        EventGender.FEMALE -> if (r.ageGroup.isYouth) "Girls" else "Women"
        EventGender.MALE -> if (r.ageGroup.isYouth) "Boys" else "Men"
    }
    return "$who${if (r.ageGroup.isOpen) "" else " " + r.ageGroup.label} ${r.distance} ${r.stroke.label(r.isRelay)} ${r.course.name}"
}

/** Meet → Records: the records to beat, records broken in this meet, and CSV import/export. */
@Composable
fun RecordsDialog(editor: MeetEditor, files: RecordFiles?, onClose: () -> Unit) {
    OpenDialogs.Track()
    val session = editor.session
    var editing by remember { mutableStateOf<SwimRecord?>(null) }
    var adding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val broken = session.brokenRecords()
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.width(900.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Records") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { adding = true }, modifier = Modifier.testTag("Add record")) { Text("Add record") }
                    if (files != null) {
                        OutlinedButton(onClick = {
                            files.pickCsv()?.let { (name, text) ->
                                val read = dev.neomeet.core.io.RecordsCsv.read(text, editor::newRecordId)
                                message = editor.importRecords(read.records, name)
                                    ?: "Imported ${read.records.size} records from $name." + if (read.problems.isEmpty()) "" else "\n\nNot imported:\n" + read.problems.joinToString("\n")
                            }
                        }, modifier = Modifier.testTag("Import records")) { Text("Import CSV…") }
                        OutlinedButton(onClick = {
                            message = files.saveCsv("${session.meet.name} records.csv", dev.neomeet.core.io.RecordsCsv.write(session.records))
                        }, enabled = session.records.isNotEmpty(), modifier = Modifier.testTag("Export records")) { Text("Export CSV…") }
                    }
                }
                if (broken.isNotEmpty()) {
                    Text("Broken in this meet", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    broken.forEach { (record, result) ->
                        Text(
                            "${record.set}: ${recordSwim(record)}: ${result.time!!.format()} by ${session.swimmerName(result.entry.swimmer)} (was ${record.time.format()})",
                            Modifier.testTag("broken ${record.id.value}"),
                        )
                    }
                    OutlinedButton(onClick = { message = editor.updateBrokenRecords() }, modifier = Modifier.testTag("Update records")) {
                        Text("Update ${broken.size} record${if (broken.size == 1) "" else "s"} to the new times")
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                if (session.records.isEmpty()) {
                    Text("No records yet. Add them one by one, or import a CSV file.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                session.records.groupBy { it.set }.forEach { (set, records) ->
                    Text("$set records", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    records.sortedWith(compareBy({ it.course }, { it.distance }, { it.stroke }, { it.ageGroup.minAge ?: 0 }, { it.gender })).forEach { r ->
                        Row(Modifier.fillMaxWidth().testTag("record ${r.id.value}"), verticalAlignment = Alignment.CenterVertically) {
                            Text(recordSwim(r), Modifier.weight(1f))
                            Text(r.time.format(), Modifier.width(90.dp))
                            Text(listOfNotNull(r.holder.ifBlank { null }, r.team.ifBlank { null }, r.date?.toString()).joinToString(", "), Modifier.width(300.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { editing = r }) { Text("Edit") }
                            TextButton(onClick = { message = editor.deleteRecord(r.id) }, modifier = Modifier.testTag("delete record ${r.id.value}")) { Text("Delete") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
    if (adding || editing != null) RecordDialog(editor, editing) { adding = false; editing = null }
    message?.let { MessageDialog("Records", it) { message = null } }
}

@Composable
private fun RecordDialog(editor: MeetEditor, record: SwimRecord?, onClose: () -> Unit) {
    var form by remember { mutableStateOf(record?.let(RecordForm::of) ?: RecordForm(course = editor.session.meet.course)) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    val id = remember { record?.id ?: editor.newRecordId() }
    fun save() {
        when (val r = form.validate(id)) {
            is FormResult.Invalid -> { errors = r.errors; message = "Please correct the highlighted fields" }
            is FormResult.Valid -> { message = editor.saveRecord(r.value); if (message == null) onClose() }
        }
    }
    FormDialog(if (record == null) "Add record" else "Edit record", onClose, ::save, message) {
        FormField("Record set", form.set, { form = form.copy(set = it) }, errors[RecordForm.SET_FIELD], ::save, hint = "e.g. Meet, Pool, Team")
        ChoiceChips("Gender", EventGender.entries, form.gender, { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }, { form = form.copy(gender = it) })
        FieldRow { m ->
            FormField("Minimum age", form.minAge, { form = form.copy(minAge = it) }, errors[RecordForm.MIN_AGE_FIELD], ::save, m, "None")
            FormField("Maximum age", form.maxAge, { form = form.copy(maxAge = it) }, errors[RecordForm.MAX_AGE_FIELD], ::save, m, "None")
            FormField("Distance", form.distance, { form = form.copy(distance = it) }, errors[RecordForm.DISTANCE_FIELD], ::save, m)
        }
        ChoiceChips("Type", listOf(false, true), form.isRelay, { if (it) "Relay" else "Individual" }, { form = form.copy(isRelay = it) })
        ChoiceChips("Stroke", Stroke.entries, form.stroke, { it.label(form.isRelay) }, { form = form.copy(stroke = it) })
        ChoiceChips("Course", Course.entries, form.course, { it.name }, { form = form.copy(course = it) })
        FieldRow { m ->
            FormField("Time", form.time, { form = form.copy(time = it) }, errors[RecordForm.TIME_FIELD], ::save, m, "1:02.34")
            FormField("Date", form.date, { form = form.copy(date = it) }, errors[RecordForm.DATE_FIELD], ::save, m, "YYYY-MM-DD")
        }
        FieldRow { m ->
            FormField("Holder", form.holder, { form = form.copy(holder = it) }, null, ::save, m, "Swimmer or relay")
            FormField("Record team", form.team, { form = form.copy(team = it) }, null, ::save, m, "Team code")
        }
    }
}
