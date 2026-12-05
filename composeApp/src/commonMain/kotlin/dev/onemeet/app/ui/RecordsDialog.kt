package dev.onemeet.app.ui

import dev.onemeet.app.shown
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
import dev.onemeet.app.edit.FormResult
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.edit.RecordForm
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.SwimRecord

/** Reading and writing records files; the desktop app shows its file dialogs. */
interface CsvFiles {
    /** Lets the user pick a file with one of [extensions]; its name and text, or `null` if cancelled. */
    fun pickCsv(extensions: List<String> = listOf("csv")): Pair<String, String>?

    /** Saves [text] as a CSV file the user picks. Returns an error message, or `null`. */
    fun saveCsv(suggestedName: String, text: String): String?
}

/** "Girls 11-12 50 Freestyle SCY" for a record. */
fun recordSwim(r: SwimRecord): String = swimLabel(r.gender, r.ageGroup, r.distance, r.stroke, r.isRelay, r.course)

/** "Girls 11-12 50 Freestyle SCY" for a time standard. */
fun standardSwim(s: dev.onemeet.core.model.TimeStandard): String = swimLabel(s.gender, s.ageGroup, s.distance, s.stroke, s.isRelay, s.course)

private fun swimLabel(gender: EventGender, age: AgeGroup, distance: Int, stroke: Stroke, relay: Boolean, course: Course): String {
    val who = when (gender) {
        EventGender.MIXED -> "Mixed"
        EventGender.FEMALE -> if (age.isYouth) "Girls" else "Women"
        EventGender.MALE -> if (age.isYouth) "Boys" else "Men"
    }
    return "$who${if (age.isOpen) "" else " " + age.label} $distance ${stroke.label(relay)} ${course.name}"
}

/** Meet → Records: the records to beat, records broken in this meet, and CSV import/export. */
@Composable
fun RecordsDialog(editor: MeetEditor, files: CsvFiles?, onClose: () -> Unit) {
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
                            files.pickCsv(listOf("csv", "scy", "scm", "lcm"))?.let { (name, text) ->
                                // Masters record files (INAT.scy, IWRL.lcm…) are named by course; anything else is CSV.
                                val read = if (dev.onemeet.core.io.MastersRecords.courseOf(name) != null) dev.onemeet.core.io.MastersRecords.read(text, name, editor::newRecordId)
                                    else dev.onemeet.core.io.RecordsCsv.read(text, editor::newRecordId)
                                message = editor.importRecords(read.records, name)
                                    ?: "Imported ${read.records.size} records from $name." + if (read.problems.isEmpty()) "" else "\n\nNot imported:\n" + read.problems.joinToString("\n")
                            }
                        }, modifier = Modifier.testTag("Import records")) { Text("Import…") }
                        OutlinedButton(onClick = {
                            message = files.saveCsv("${session.meet.name} records.csv", dev.onemeet.core.io.RecordsCsv.write(session.records))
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
                            Text(listOfNotNull(r.holder.ifBlank { null }, r.team.ifBlank { null }, r.date?.shown()).joinToString(", "), Modifier.width(300.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val id = remember { record?.id ?: editor.newRecordId() }
    SwimTimeDialog(
        if (record == null) "Add record" else "Edit record", "Record set", "e.g. Meet, Pool, Team",
        record?.let(RecordForm::of) ?: RecordForm(course = editor.session.meet.course), withHolder = true, onClose,
    ) { form ->
        when (val r = form.validate(id)) {
            is FormResult.Invalid -> r.errors to "Please correct the highlighted fields"
            is FormResult.Valid -> emptyMap<String, String>() to editor.saveRecord(r.value)
        }
    }
}

/**
 * The form for a record or a time standard: a swim (gender, ages, distance, stroke, course) and a time,
 * plus the holder, team and date for records. [save] returns field errors and a message; the dialog
 * closes when both are empty.
 */
@Composable
internal fun SwimTimeDialog(
    title: String,
    setLabel: String,
    setHint: String,
    initial: RecordForm,
    withHolder: Boolean,
    onClose: () -> Unit,
    save: (RecordForm) -> Pair<Map<String, String>, String?>,
) {
    var form by remember { mutableStateOf(initial) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var message by remember { mutableStateOf<String?>(null) }
    fun save() {
        val (e, m) = save(form)
        errors = e
        message = m
        if (e.isEmpty() && m == null) onClose()
    }
    FormDialog(title, onClose, ::save, message) {
        FormField(setLabel, form.set, { form = form.copy(set = it) }, errors[RecordForm.SET_FIELD], ::save, hint = setHint)
        ChoiceChips("Gender", EventGender.entries, form.gender, { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }, { form = form.copy(gender = it) })
        FieldRow { m ->
            FormField("Minimum age", form.minAge, { form = form.copy(minAge = it) }, errors[RecordForm.MIN_AGE_FIELD], ::save, m, "None")
            FormField("Maximum age", form.maxAge, { form = form.copy(maxAge = it) }, errors[RecordForm.MAX_AGE_FIELD], ::save, m, "None")
            FormField("Distance", form.distance, { form = form.copy(distance = it) }, errors[RecordForm.DISTANCE_FIELD], ::save, m)
        }
        ChoiceChips("Type", listOf(false, true), form.isRelay, { if (it) "Relay" else "Individual" }, { form = form.copy(isRelay = it) })
        ChoiceChips("Stroke", Stroke.entries, form.stroke, { it.label(form.isRelay) }, { form = form.copy(stroke = it) })
        ChoiceChips("Course", Course.entries, form.course, { it.name }, { form = form.copy(course = it) })
        if (withHolder) {
            FieldRow { m ->
                FormField("Time", form.time, { form = form.copy(time = it) }, errors[RecordForm.TIME_FIELD], ::save, m, "1:02.34")
                DateField("Date", form.date, { form = form.copy(date = it) }, errors[RecordForm.DATE_FIELD], ::save, m)
            }
            FieldRow { m ->
                FormField("Holder", form.holder, { form = form.copy(holder = it) }, null, ::save, m, "Swimmer or relay")
                FormField("Record team", form.team, { form = form.copy(team = it) }, null, ::save, m, "Team code")
            }
        } else {
            FormField("Time", form.time, { form = form.copy(time = it) }, errors[RecordForm.TIME_FIELD], ::save, hint = "1:02.34")
        }
    }
}
