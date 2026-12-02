package dev.neomeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.neomeet.app.MeetSession
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.app.edit.ResultInput
import dev.neomeet.app.edit.asInput
import dev.neomeet.app.edit.parseResultInput
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.formatSeed

/** Events in the order they're swum: through the sessions, then any not in a session (by number). */
private fun swimmingOrder(session: MeetSession): List<Event> =
    if (session.sessions.isEmpty()) session.events.sortedWith(compareBy({ it.number }, { it.round }))
    else session.sessions.flatMap { session.schedule.eventsOf(it) } + session.schedule.unscheduled

/**
 * Meet day: pick an event and heat, then type each lane's time (or a code such as NS or DQ) and press
 * Enter to save it and move to the next lane. Places update as results come in.
 */
@Composable
fun RunScreen(editor: MeetEditor) {
    val session = editor.session
    val events = swimmingOrder(session)
    var selectedId by remember { mutableStateOf(events.firstOrNull { session.ranked(it.id).size < session.entriesFor(it.id).size }?.id ?: events.firstOrNull()?.id) }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(320.dp).fillMaxHeight().testTag("runEvents")) {
            items(events, key = { it.id.value }) { event ->
                val entries = session.entriesFor(event.id).size
                val done = session.resultsFor(event.id).size
                val status = when {
                    entries == 0 -> "No entries"
                    !session.isSeeded(event.id) -> "Not seeded"
                    done == 0 -> "Ready"
                    done >= entries -> "Done"
                    else -> "$done of $entries swum"
                }
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (event.id == selectedId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable { selectedId = event.id }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("run ${eventTag(event)}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#${event.number}", Modifier.width(44.dp), fontWeight = FontWeight.SemiBold)
                    Column(Modifier.weight(1f)) {
                        Text(eventLabel(event, session.meet.course), style = MaterialTheme.typography.bodyMedium)
                        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        VerticalDivider()
        val event = selectedId?.let(session::event)
        if (event == null) {
            Text("No events yet.", Modifier.padding(24.dp))
        } else {
            androidx.compose.runtime.key(event.id) {
                RunEvent(editor, event, onNextEvent = {
                    val i = events.indexOfFirst { it.id == event.id }
                    events.getOrNull(i + 1)?.let { selectedId = it.id }
                })
            }
        }
    }
}

@Composable
private fun RunEvent(editor: MeetEditor, event: Event, onNextEvent: () -> Unit) {
    val session = editor.session
    val heats = session.heats(event.id)
    var heatNumber by remember { mutableStateOf(heats.firstOrNull { h -> h.lanes.any { session.resultOf(it.entry.id) == null } }?.number ?: heats.firstOrNull()?.number ?: 1) }
    var failure by remember { mutableStateOf<String?>(null) }
    // Where Enter moves to: index of a lane in the shown heat; set when changing heat.
    var focusLane by remember { mutableStateOf<Int?>(null) }
    val ranked = session.ranked(event.id)
    val places = ranked.associate { it.result.entry.id to it.place }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Event ${event.number}  ${eventLabel(event, session.meet.course)}", Modifier.padding(start = 24.dp, top = 20.dp), style = MaterialTheme.typography.headlineSmall)
        if (!session.isSeeded(event.id)) {
            Text(
                if (session.entriesFor(event.id).isEmpty()) "This event has no entries." else "Seed this event to fix its heats before entering times.",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            SeedingBar(editor, event, SeedingMethod.Standard)
            return@Column
        }
        Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            heats.forEach { heat ->
                val done = heat.lanes.count { session.resultOf(it.entry.id) != null }
                FilterChip(
                    selected = heat.number == heatNumber,
                    onClick = { heatNumber = heat.number },
                    label = { Text(session.heatLabel(event, heat.number, heats.size).substringBefore(" of") + if (done == heat.size) " ✓" else "") },
                    modifier = Modifier.testTag("heat ${heat.number}"),
                )
            }
        }
        Text(
            "Type a time (5987 = 59.87) or NS, DNF, DFS, SCR, DQ, then press Enter. Leave a box empty for no result.",
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val heat = heats.firstOrNull { it.number == heatNumber }
        if (heat != null) {
            val requesters = remember(heat.number, heat.lanes.size) { List(heat.lanes.size) { FocusRequester() } }
            LaunchedEffect(heat.number, focusLane) {
                focusLane?.let { requesters.getOrNull(it)?.requestFocus() }
                focusLane = null
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            heat.lanes.forEachIndexed { i, (lane, entry) ->
                LaneRow(editor, entry, lane, places[entry.id], requesters[i], onFailure = { failure = it }) {
                    when {
                        i < heat.lanes.lastIndex -> requesters[i + 1].requestFocus()
                        heats.any { it.number > heat.number } -> {
                            heatNumber = heats.first { it.number > heat.number }.number
                            focusLane = 0
                        }
                        else -> onNextEvent()
                    }
                }
            }
        }
        if (ranked.isNotEmpty()) {
            Text("Results", Modifier.padding(start = 24.dp, top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
            ranked.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp).testTag("result ${session.swimmerName(r.result.entry.swimmer)}")) {
                    Text(r.place?.toString() ?: "", Modifier.width(40.dp))
                    Text(session.swimmerName(r.result.entry.swimmer), Modifier.weight(1f))
                    Text(session.team(r.result.entry.teamId)?.code.orEmpty(), Modifier.width(60.dp))
                    Text(r.result.asInput() + if (r.result.entry.exhibition) "  x" else "", Modifier.width(120.dp), fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
    failure?.let { MessageDialog("Couldn't save the result", it) { failure = null } }
}

@Composable
private fun LaneRow(
    editor: MeetEditor,
    entry: Entry,
    lane: Int,
    place: Int?,
    focus: FocusRequester,
    onFailure: (String) -> Unit,
    onNext: () -> Unit,
) {
    val session = editor.session
    val saved = session.resultOf(entry.id)
    val savedText = saved?.asInput().orEmpty()
    var text by remember(entry.id, savedText) { mutableStateOf(savedText) }
    var reason by remember(entry.id, saved?.dqReason) { mutableStateOf(saved?.dqReason.orEmpty()) }
    val parsed = parseResultInput(text)
    val name = session.swimmerName(entry.swimmer)
    val reasonFocus = remember { FocusRequester() }
    val isDq = (parsed as? ResultInput.Value)?.status == ResultStatus.DISQUALIFIED

    fun commit(): Boolean = when (parsed) {
        ResultInput.Invalid -> false
        ResultInput.Clear -> { editor.deleteResult(entry.id)?.let(onFailure); true }
        is ResultInput.Value -> {
            val keepReason = reason.takeIf { parsed.status == ResultStatus.DISQUALIFIED }
            editor.saveResult(entry.id, parsed.time, parsed.status, keepReason)?.let(onFailure)
            true
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$lane", Modifier.width(40.dp), fontWeight = FontWeight.SemiBold)
        Column(Modifier.weight(1f)) {
            Text(name + if (entry.exhibition) "  (exhibition)" else "")
            Text(
                listOfNotNull(session.team(entry.teamId)?.code, "Seed " + entry.seedTime.formatSeed()).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            isError = parsed == ResultInput.Invalid,
            placeholder = { Text("Time") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            // After a DQ, Enter goes to its reason first.
            keyboardActions = KeyboardActions(onNext = { if (commit()) { if (isDq) reasonFocus.requestFocus() else onNext() } }),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.width(150.dp).focusRequester(focus)
                .onFocusChanged { if (!it.isFocused && text != savedText) commit() }
                .testTag("time $name"),
        )
        if (isDq || saved?.status == ResultStatus.DISQUALIFIED) {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                singleLine = true,
                placeholder = { Text("DQ reason") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { if (commit()) onNext() }),
                modifier = Modifier.padding(start = 8.dp).width(220.dp).focusRequester(reasonFocus)
                    .onFocusChanged { if (!it.isFocused && reason != saved?.dqReason.orEmpty()) commit() }
                    .testTag("reason $name"),
            )
        } else {
            // Keeps the time boxes in line whether or not a row has a DQ reason.
            androidx.compose.foundation.layout.Spacer(Modifier.width(228.dp))
        }
        Text(place?.let { "$it" } ?: "", Modifier.width(56.dp).padding(start = 16.dp).testTag("place $name"), style = MaterialTheme.typography.titleMedium)
    }
}
