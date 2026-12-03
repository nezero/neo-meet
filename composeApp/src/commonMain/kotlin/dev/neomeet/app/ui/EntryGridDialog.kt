package dev.neomeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.neomeet.app.edit.EntryGridForm
import dev.neomeet.app.edit.FormResult
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId

/**
 * The entry grid: pick a swimmer, then type a seed time (or NT) next to each event to enter them, or clear it
 * to take them out. <kbd>Enter</kbd> moves down; on the last event it saves and moves to the next swimmer.
 * Choosing another swimmer saves the one shown first. Each swimmer's changes are one undoable action.
 */
@Composable
fun EntryGridDialog(editor: MeetEditor, onClose: () -> Unit, start: AthleteId? = null) {
    OpenDialogs.Track()
    val session = editor.session
    var query by remember { mutableStateOf("") }
    val athletes = remember(session, query) { session.searchAthletes(query) }
    var athleteId by remember { mutableStateOf(start ?: athletes.firstOrNull()?.id) }
    var showAll by remember { mutableStateOf(false) }
    val athlete = athleteId?.let(session::athlete)
    val events = remember(session, athleteId, showAll) { athlete?.let { session.gridEvents(it, showAll) }.orEmpty() }
    // The grid as saved, and as typed; reset when another swimmer is chosen (not when the meet changes).
    var saved by remember(athleteId, showAll) { mutableStateOf(athlete?.let { EntryGridForm.of(session, it.id, events) }) }
    var form by remember(athleteId, showAll) { mutableStateOf(saved) }
    var errors by remember(athleteId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var message by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    /** Saves the swimmer shown; `true` if there was nothing to save or it saved. */
    fun save(): Boolean {
        val f = form ?: return true
        if (f == saved) return true
        return when (val r = f.validate()) {
            is FormResult.Invalid -> { errors = r.errors; message = "Fix the times marked in red first."; false }
            is FormResult.Valid -> {
                errors = emptyMap()
                val failure = editor.saveAthleteEntries(f.athleteId, f.times.keys.toList(), r.value)
                message = failure
                if (failure == null) saved = f
                failure == null
            }
        }
    }

    fun choose(next: Athlete) {
        if (next.id == athleteId || save()) { athleteId = next.id; message = null }
    }

    fun saveAndNext() {
        if (!save()) return
        val i = athletes.indexOfFirst { it.id == athleteId }
        athletes.getOrNull(i + 1)?.let { athleteId = it.id; message = null } ?: run { message = "Saved. That was the last swimmer in the list." }
    }

    AlertDialog(
        onDismissRequest = { if (save()) onClose() },
        modifier = Modifier.width(1040.dp).onPreviewKeyEvent { e ->
            (e.type == KeyEventType.KeyDown && e.key == Key.Escape).also { if (it && save()) onClose() }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Entry grid") },
        text = {
            Row {
                Column(Modifier.width(300.dp)) {
                    OutlinedTextField(
                        query, { query = it }, singleLine = true, placeholder = { Text("Search name or team") },
                        modifier = Modifier.fillMaxWidth().testTag("gridSearch"),
                    )
                    LazyColumn(Modifier.height(480.dp).fillMaxWidth().testTag("gridAthletes")) {
                        items(athletes, key = { it.id.value }) { a ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(if (a.id == athleteId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable { choose(a) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("grid athlete ${a.sortName}"),
                            ) {
                                Text(session.nameOf(a))
                                Hint("${session.team(a.teamId)?.code.orEmpty()} · ${a.gender.code} ${session.ageOf(a)} · ${session.individualEntriesOf(a.id).size} events")
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (athlete == null || form == null) {
                        Text("No swimmers match.")
                        return@Column
                    }
                    val f = form!!
                    Text(session.nameOf(athlete), style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("gridAthleteName"))
                    Hint("${session.team(athlete.teamId)?.name.orEmpty()} · age ${session.ageOf(athlete)}. Type a seed time or NT to enter an event; clear it to take the swimmer out.")
                    ChoiceChips("Events", listOf(false, true), showAll, { if (it) "Every event" else "Events they fit" }, { if (save()) showAll = it })
                    val entered = f.enteredEvents
                    LazyColumn(Modifier.height(380.dp).fillMaxWidth().testTag("gridEvents")) {
                        items(events, key = { it.id.value }) { event ->
                            val text = f.times[event.id].orEmpty()
                            val seed = dev.neomeet.core.time.SwimTime.parseSeed(text).getOrNull()
                            val warnings = if (text.isBlank()) emptyList()
                                else session.gridWarnings(athlete.id, event.id, seed, entered.filter { it != event.id })
                            val last = event == events.last()
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("#${event.number}  ${event.title(session.meet.course)}")
                                    (errors[event.id.value]?.let { listOf(it) } ?: warnings).forEach { w ->
                                        Text(
                                            w, style = MaterialTheme.typography.bodySmall,
                                            color = if (event.id.value in errors) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    text, { form = f.copy(times = f.times + (event.id to it)) }, singleLine = true,
                                    placeholder = { Text("—") }, isError = event.id.value in errors,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { if (last) saveAndNext() else focus.moveFocus(FocusDirection.Down) }),
                                    modifier = Modifier.width(130.dp).testTag("grid seed ${event.number}"),
                                )
                            }
                        }
                    }
                    Text(
                        "${entered.size} individual event${if (entered.size == 1) "" else "s"}" + if (form != saved) " · not saved yet" else "",
                        Modifier.testTag("gridCount"), style = MaterialTheme.typography.bodySmall,
                    )
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("formError")) }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { save() }, modifier = Modifier.testTag("save")) { Text("Save") }
                OutlinedButton(onClick = ::saveAndNext, modifier = Modifier.testTag("saveNext")) { Text("Save and next swimmer") }
                TextButton(onClick = { if (save()) onClose() }) { Text("Close") }
            }
        },
    )
}
