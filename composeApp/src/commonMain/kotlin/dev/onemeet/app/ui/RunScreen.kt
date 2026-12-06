package dev.onemeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.ArrowDropDown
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
import dev.onemeet.app.MeetSession
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.edit.ResultInput
import dev.onemeet.app.edit.asInput
import dev.onemeet.app.edit.parseResultInput
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.formatSeed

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
                    event.official -> "Official"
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
    var withWatches by remember { mutableStateOf(heats.any { h -> h.lanes.any { session.resultOf(it.entry.id)?.watches?.isNotEmpty() == true } }) }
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
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (withWatches) "Type each lane's watch times; the official time is the middle of three, or the average of two. Or type a time or code yourself."
                else "Type a time (5987 = 59.87) or NS, DNF, DFS, SCR, DQ, then press Enter. Leave a box empty for no result.",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilterChip(selected = withWatches, onClick = { withWatches = !withWatches }, label = { Text("Watch times") }, modifier = Modifier.testTag("watchMode"))
        }
        val heat = heats.firstOrNull { it.number == heatNumber }
        if (heat != null) {
            val requesters = remember(heat.number, heat.lanes.size) { List(heat.lanes.size) { FocusRequester() } }
            LaunchedEffect(heat.number, focusLane) {
                focusLane?.let { requesters.getOrNull(it)?.requestFocus() }
                focusLane = null
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            heat.lanes.forEachIndexed { i, (lane, entry) ->
                LaneRow(editor, entry, lane, places[entry.id], requesters[i], withWatches, event.official, onFailure = { failure = it }) {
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
        // When every lane has a result, the referee makes them official (locking them) and moves on.
        val allIn = editor.missingResults(event.id).isEmpty()
        val print = LocalPrint.current
        Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (print != null) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { print(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS, eventNumber = event.number)) },
                    enabled = session.hasSwum(event.id),
                    modifier = Modifier.padding(end = 16.dp).testTag("printEventResults"),
                ) { Text("Print results…") }
            }
            if (event.official) {
                Text("✓ Results official", Modifier.testTag("officialMark"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                androidx.compose.material3.TextButton(onClick = { failure = editor.setOfficial(event.id, false) }, modifier = Modifier.padding(start = 12.dp).testTag("takeBackOfficial")) {
                    Text("Take back")
                }
            } else {
                androidx.compose.material3.Button(
                    onClick = { editor.setOfficial(event.id, true)?.let { failure = it } ?: onNextEvent() },
                    enabled = allIn,
                    modifier = Modifier.testTag("makeOfficial"),
                ) { Text("Results official, next event") }
                if (!allIn) {
                    Text(
                        "Every lane needs a time or a code first.", Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (ranked.isNotEmpty()) {
            Text("Results" + if (event.official) "" else " (unofficial)", Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
            session.rankedGroups(event.id).forEach { g ->
              if (event.isCombined) {
                  Text(g.group?.label ?: event.outsideGroupsLabel, Modifier.padding(start = 24.dp, top = 6.dp).testTag("resultGroup ${g.group?.label}"), style = MaterialTheme.typography.titleSmall)
              }
              g.ranked.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp).testTag("result ${session.swimmerName(r.result.entry.swimmer)}")) {
                    Text(r.place?.toString() ?: "", Modifier.width(40.dp))
                    Text(session.swimmerName(r.result.entry.swimmer), Modifier.weight(1f))
                    Text(session.team(r.result.entry.teamId)?.code.orEmpty(), Modifier.width(60.dp))
                    Text(r.result.asInput() + if (r.result.entry.exhibition) "  x" else "", Modifier.width(120.dp), fontFamily = FontFamily.Monospace)
                }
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
    withWatches: Boolean,
    /** Official results can't be typed over. */
    locked: Boolean,
    onFailure: (String) -> Unit,
    onNext: () -> Unit,
) {
    val session = editor.session
    val saved = session.resultOf(entry.id)
    // A time worked out from the watches isn't "typed": the box stays empty (showing it greyed) so it
    // follows the watches if one is corrected.
    val fromWatches = saved != null && saved.status == ResultStatus.OK && saved.watches.isNotEmpty() &&
        saved.time == dev.onemeet.core.results.BackupTimes.official(saved.watches)
    val savedText = if (fromWatches) "" else saved?.asInput().orEmpty()
    var text by remember(entry.id, savedText) { mutableStateOf(savedText) }
    var reason by remember(entry.id, saved?.dqReason) { mutableStateOf(saved?.dqReason.orEmpty()) }
    val savedWatches = saved?.watches.orEmpty()
    val watchTexts = remember(entry.id, savedWatches) { androidx.compose.runtime.mutableStateListOf(*Array(3) { savedWatches.getOrNull(it)?.format().orEmpty() }) }
    val watches = watchTexts.map { it.trim() }.filter { it.isNotEmpty() }.map { dev.onemeet.core.time.SwimTime.parseOrNull(it) }
    val watchesValid = watches.all { it != null }
    val official = dev.onemeet.core.results.BackupTimes.official(watches.filterNotNull())
    // With watches and nothing typed in the time box, the watches give the time.
    val parsed = if (text.isBlank() && official != null) ResultInput.Value(official, ResultStatus.OK) else parseResultInput(text)
    val name = session.swimmerName(entry.swimmer)
    val watchFocus = remember { List(3) { FocusRequester() } }
    val reasonFocus = remember { FocusRequester() }
    val isDq = (parsed as? ResultInput.Value)?.status == ResultStatus.DISQUALIFIED

    fun commit(): Boolean = when {
        locked -> true
        !watchesValid -> false
        parsed == ResultInput.Invalid -> false
        parsed == ResultInput.Clear -> { editor.deleteResult(entry.id)?.let(onFailure); true }
        else -> {
            val value = parsed as ResultInput.Value
            // A rule number typed on its own ("7.7") becomes that infraction, code and words.
            val keepReason = reason.takeIf { value.status == ResultStatus.DISQUALIFIED }
                ?.let { r -> session.event(entry.eventId)?.let { dev.onemeet.core.results.DqReasons.expand(r, it) } ?: r }
            editor.saveResult(entry.id, value.time, value.status, keepReason, watches.filterNotNull())?.let(onFailure)
            true
        }
    }

    val watchesChanged = watchTexts.map { it.trim() } != List(3) { savedWatches.getOrNull(it)?.format().orEmpty() }
    val changed = text != savedText || reason != saved?.dqReason.orEmpty() || watchesChanged
    // Leaving the row saves what was typed in it, once, however many of its boxes were used. Focus moving
    // between the row's own boxes passes through "nothing focused", so this waits for the next frame.
    val focusedBoxes = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val rowFocused = focusedBoxes.values.any { it }
    LaunchedEffect(rowFocused) { if (!rowFocused && changed) commit() }
    fun Modifier.box(id: String) = onFocusChanged { focusedBoxes[id] = it.isFocused }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$lane", Modifier.width(40.dp), fontWeight = FontWeight.SemiBold)
        Column(Modifier.weight(1f)) {
            Text(name + if (entry.exhibition) "  (exhibition)" else "")
            Text(
                listOfNotNull(session.team(entry.teamId)?.code, "Seed " + entry.seedTime.formatSeed()).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (withWatches) {
            (0 until 3).forEach { w ->
                val wText = watchTexts[w]
                OutlinedTextField(
                    value = wText,
                    onValueChange = { watchTexts[w] = it },
                    singleLine = true,
                    isError = wText.isNotBlank() && dev.onemeet.core.time.SwimTime.parseOrNull(wText.trim()) == null,
                    enabled = !locked,
                    placeholder = { Text("Watch ${w + 1}") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    // Enter moves along the watches; after the last one, saves and goes to the next lane.
                    keyboardActions = KeyboardActions(onNext = { if (w < 2) watchFocus[w + 1].requestFocus() else if (commit()) onNext() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.padding(end = 6.dp).width(110.dp)
                        .let { if (w == 0) it.focusRequester(focus) else it }
                        .focusRequester(watchFocus[w])
                        .box("watch$w")
                        .testTag("watch ${w + 1} $name"),
                )
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            isError = parsed == ResultInput.Invalid,
            enabled = !locked,
            placeholder = { Text(official?.format() ?: "Time") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            // After a DQ, Enter goes to its reason first.
            keyboardActions = KeyboardActions(onNext = { if (commit()) { if (isDq) reasonFocus.requestFocus() else onNext() } }),
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.width(150.dp).let { if (withWatches) it else it.focusRequester(focus) }.box("time")
                .testTag("time $name"),
        )
        if (isDq || saved?.status == ResultStatus.DISQUALIFIED) {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                singleLine = true,
                placeholder = { Text("DQ reason or rule") },
                enabled = !locked,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { if (commit()) onNext() }),
                modifier = Modifier.padding(start = 8.dp).width(220.dp).focusRequester(reasonFocus).box("reason")
                    .testTag("reason $name"),
                trailingIcon = {
                    var open by remember { mutableStateOf(false) }
                    androidx.compose.material3.IconButton(onClick = { open = true }, modifier = Modifier.testTag("reasons $name")) {
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.ArrowDropDown, "Common DQ reasons")
                    }
                    androidx.compose.material3.DropdownMenu(open, { open = false }) {
                        var section: dev.onemeet.core.results.DqCode.Section? = null
                        session.event(entry.eventId)?.let(dev.onemeet.core.results.DqReasons::forEvent).orEmpty().forEach { r ->
                            if (r.section != section) {
                                section = r.section
                                Text(
                                    r.section.title, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            // Material's menu items stop at 280 dp; these rows are wider so a reason fits on a line or two.
                            Row(
                                Modifier.width(560.dp)
                                    .clickable {
                                        open = false
                                        reason = r.text
                                        reasonFocus.requestFocus()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("reason option ${r.text}"),
                            ) {
                                Text(r.code, Modifier.width(120.dp).padding(end = 12.dp), fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                                Text(r.reason, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
            )
        } else {
            // Keeps the time boxes in line whether or not a row has a DQ reason.
            androidx.compose.foundation.layout.Spacer(Modifier.width(228.dp))
        }
        Text(place?.let { "$it" } ?: "", Modifier.width(56.dp).padding(start = 16.dp).testTag("place $name"), style = MaterialTheme.typography.titleMedium)
        // The hardest standard the time achieves, and any record it beats, show straight away.
        saved?.let(session::standardsAchievedBy)?.firstOrNull()?.let {
            Text(it.set, Modifier.padding(start = 8.dp).testTag("standard $name"), color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
        }
        val records = saved?.let(session::recordsBrokenBy).orEmpty()
        if (records.isNotEmpty()) {
            Text(
                records.joinToString(", ") { "New ${it.set} record!" },
                Modifier.padding(start = 8.dp).testTag("newRecord $name"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
