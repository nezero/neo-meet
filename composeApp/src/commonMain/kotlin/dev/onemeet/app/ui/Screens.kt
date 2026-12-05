package dev.onemeet.app.ui

import dev.onemeet.app.shown
import dev.onemeet.app.edit.display
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import dev.onemeet.app.MeetSession
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.reports.whenText
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.Team
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.formatSeed

@Composable
private fun ScreenTitle(text: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.headlineSmall)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
private fun AddButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.testTag(label)) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
private fun RowActions(name: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    IconButton(onClick = onEdit, modifier = Modifier.testTag("edit $name")) { Icon(Icons.Filled.Edit, contentDescription = "Edit $name") }
    IconButton(onClick = onDelete, modifier = Modifier.testTag("delete $name")) { Icon(Icons.Filled.Delete, contentDescription = "Delete $name") }
}

/** Which record's history to show. */
sealed interface HistoryRequest {
    val title: String

    data class OfAthlete(val id: dev.onemeet.core.model.AthleteId, override val title: String) : HistoryRequest
    data class OfEntry(val id: dev.onemeet.core.model.EntryId, override val title: String) : HistoryRequest
}

/** Shows a record's change history (the desktop app reads it from the meet file); `null` hides History buttons. */
val LocalRecordHistory = androidx.compose.runtime.staticCompositionLocalOf<((HistoryRequest) -> Unit)?> { null }

/** The entry grid is open, starting at [athleteId] (or the first swimmer). */
private data class GridStart(val athleteId: dev.onemeet.core.model.AthleteId?)

/** What a list screen is doing: nothing, adding/editing a record, or confirming a delete. */
private sealed interface Mode<out T> {
    data object Idle : Mode<Nothing>
    data class Editing<T>(val record: T?) : Mode<T>
    data class Deleting<T>(val record: T) : Mode<T>
}

private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

// --- Meet --------------------------------------------------------------------------------------

@Composable
fun MeetScreen(editor: MeetEditor, editing: Boolean, backupStatus: String? = null, onCheck: () -> Unit = {}, onRecords: () -> Unit = {}, onStandards: () -> Unit = {}, onEditingChange: (Boolean) -> Unit) {
    val session = editor.session
    val meet = session.meet
    Column(Modifier.fillMaxSize()) {
        val dates = if (meet.endDate == meet.startDate) meet.startDate.shown() else "${meet.startDate.shown()} – ${meet.endDate.shown()}"
        ScreenTitle(meet.name, dates) {
            OutlinedButton(onClick = onRecords, modifier = Modifier.testTag("Records")) { Text("Records") }
            OutlinedButton(onClick = onStandards, modifier = Modifier.testTag("Time standards")) { Text("Time standards") }
            OutlinedButton(onClick = onCheck, modifier = Modifier.testTag("Check meet")) { Text("Check meet") }
            OutlinedButton(onClick = { onEditingChange(true) }, modifier = Modifier.testTag("Edit meet")) {
                Icon(Icons.Filled.Edit, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Edit meet")
            }
        }
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StatCard("Course", meet.course.name)
            StatCard("Lanes", meet.pool.usableLanes.size.toString())
            StatCard("Teams", session.teams.size.toString())
            StatCard("Athletes", session.athletes.size.toString())
            StatCard("Events", session.events.size.toString())
            StatCard("Sessions", session.sessions.size.toString())
            StatCard("Entries", session.entries.size.toString())
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Detail("Meet type", meet.type.label + if (meet.masters) " (relay age groups by summed age)" else "")
            Detail("Age-up date", meet.ageUpDate.shown())
            Detail("Lanes used", meet.pool.usableLanes.joinToString(", "))
            Detail("Individual events per athlete", meet.maxIndividualEntriesPerAthlete?.toString() ?: "No limit")
            Detail("Individual events per day", meet.maxIndividualEntriesPerDay?.toString() ?: "No limit")
            Detail("Relays per athlete", meet.maxRelaysPerAthlete?.toString() ?: "No limit")
            Detail("Events in all per athlete", meet.maxEventsPerAthlete?.toString() ?: "No limit")
            Detail("Team scoring", meet.scoring.label)
            Detail(
                "Entry fees",
                if (meet.fees.isFree) "None" else listOfNotNull(
                    meet.fees.perIndividualEntry.takeIf { it > 0 }?.let { "${meet.fees.format(it)} per entry" },
                    meet.fees.perRelayEntry.takeIf { it > 0 }?.let { "${meet.fees.format(it)} per relay" },
                    meet.fees.perAthlete.takeIf { it > 0 }?.let { "${meet.fees.format(it)} per athlete" },
                    meet.fees.perTeam.takeIf { it > 0 }?.let { "${meet.fees.format(it)} per team" },
                ).joinToString(", "),
            )
            backupStatus?.let { Detail("Automatic backup", it) }
        }
    }
    if (editing) MeetDialog(editor) { onEditingChange(false) }
}

@Composable
private fun Detail(label: String, value: String) {
    Row {
        Text(label, Modifier.width(240.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@Composable
private fun StatCard(label: String, value: String) {
    Card {
        Column(Modifier.padding(16.dp).width(110.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

// --- Events ------------------------------------------------------------------------------------

@Composable
fun EventsScreen(editor: MeetEditor, navigator: Navigator? = null) {
    val session = editor.session
    var selectedId by remember { mutableStateOf(session.events.firstOrNull()?.id) }
    var mode by remember { mutableStateOf<Mode<Event>>(Mode.Idle) }
    var addingSeries by remember { mutableStateOf(false) }
    var seedingMany by remember { mutableStateOf(false) }
    var purging by remember { mutableStateOf(false) }
    LaunchedEffect(navigator?.request) {
        val n = navigator ?: return@LaunchedEffect
        n.take<ScreenRequest.AddEvent>()?.let { mode = Mode.Editing(null) }
        n.take<ScreenRequest.AddSeveralEvents>()?.let { addingSeries = true }
        n.take<ScreenRequest.SeedEvents>()?.let { seedingMany = true }
        n.take<ScreenRequest.Purge>()?.let { purging = true }
        n.take<ScreenRequest.ShowEvent>()?.let { selectedId = it.id }
    }
    var failure by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    // Bring the selected event into view, e.g. a new one that sorts above the top of the list.
    LaunchedEffect(selectedId) {
        val index = editor.session.events.indexOfFirst { it.id == selectedId }
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(380.dp).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${plural(session.events.size, "event")}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                AddButton("Add event") { mode = Mode.Editing(null) }
            }
            HorizontalDivider()
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("eventList"), state = listState) {
                items(session.events, key = { it.id.value }) { event ->
                    val isSelected = event.id == selectedId
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .clickable { selectedId = event.id }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("#${event.number}", Modifier.width(44.dp), fontWeight = FontWeight.SemiBold)
                        Text(event.title(session.meet.course), Modifier.weight(1f))
                        Text("${session.entriesFor(event.id).size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider()
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(Modifier.padding(4.dp)) {
                TextButton(onClick = { addingSeries = true }, modifier = Modifier.testTag("Add several events")) { Text("Add several…") }
                TextButton(onClick = { seedingMany = true }, enabled = session.events.isNotEmpty(), modifier = Modifier.testTag("Seed events")) { Text("Seed events…") }
                TextButton(onClick = { purging = true }, enabled = session.events.isNotEmpty(), modifier = Modifier.testTag("Purge")) { Text("Purge…") }
                LocalPrint.current?.let { print ->
                    val selected = selectedId?.let(session::event)
                    TextButton(
                        onClick = {
                            val e = selected ?: return@TextButton
                            val kind = if (session.events.any { it.number == e.number && session.hasSwum(it.id) }) dev.onemeet.app.reports.ReportKind.RESULTS else dev.onemeet.app.reports.ReportKind.HEAT_SHEET
                            print(dev.onemeet.app.reports.ReportRequest(kind, eventNumber = e.number))
                        },
                        enabled = selected != null,
                        modifier = Modifier.testTag("printEvent"),
                    ) { Text("Print…") }
                }
            }
        }
        VerticalDivider()
        val event = selectedId?.let(session::event)
        if (event == null) {
            Text(if (session.events.isEmpty()) "No events yet. Click Add event to create one." else "Select an event", Modifier.padding(24.dp))
        } else {
            EventDetail(editor, event, onEdit = { mode = Mode.Editing(event) }, onDelete = { mode = Mode.Deleting(event) })
        }
    }
    when (val m = mode) {
        Mode.Idle -> {}
        is Mode.Editing -> EventDialog(editor, m.record, onClose = { mode = Mode.Idle }, onSaved = { selectedId = it.id })
        is Mode.Deleting -> {
            val entries = session.entriesFor(m.record.id).size
            ConfirmDialog(
                "Delete event ${m.record.number}?",
                m.record.title(session.meet.course) + if (entries > 0) "\n\nIts ${plural(entries, "entry", "entries")} and any results will be deleted too." else "",
                "Delete",
                onConfirm = {
                    failure = editor.deleteEvent(m.record.id)
                    if (failure == null && selectedId == m.record.id) selectedId = nextSelection(session.events, m.record.id)
                    mode = Mode.Idle
                },
                onDismiss = { mode = Mode.Idle },
            )
        }
    }
    if (addingSeries) EventSeriesDialog(editor, onAdded = { selectedId = it.firstOrNull()?.id ?: selectedId }) { addingSeries = false }
    if (seedingMany) SeedEventsDialog(editor) { seedingMany = false }
    if (purging) PurgeDialog(editor, selectedId?.let(session::event)) { purging = false }
    failure?.let { MessageDialog("Couldn't delete event", it) { failure = null } }
}

/** On a prelims event: its finals, with Create finals… / Seed finals. */
@Composable
private fun FinalsBar(editor: MeetEditor, event: Event) {
    val session = editor.session
    val finals = session.finalsOf(event)
    val semis = session.semisOf(event)
    val source = session.finalsSource(event)
    var creating by remember { mutableStateOf(false) }
    var heats by remember { mutableStateOf(1) }
    var withSemis by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val lanes = session.meet.pool.usableLanes.size
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                finals == null -> "No finals yet."
                else -> listOfNotNull(
                    semis?.let { s -> "Semi-finals: " + (session.entriesFor(s.id).size.takeIf { it > 0 }?.let { "$it swimmers seeded" } ?: "to be seeded once the prelims are swum") },
                    "Finals: ${Event.finalsLabel(finals.finalHeats)}, " +
                        (session.entriesFor(finals.id).size.takeIf { it > 0 }?.let { "$it swimmers seeded" } ?: "to be seeded once the ${if (semis != null) "semi-finals" else "prelims"} are swum"),
                ).joinToString(". ") + "."
            },
            Modifier.weight(1f).testTag("finalsState"), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (finals == null) {
            OutlinedButton(onClick = { creating = true }, modifier = Modifier.testTag("Create finals")) { Text("Create finals…") }
        } else {
            if (semis != null) {
                OutlinedButton(onClick = { message = editor.seedSemis(event.id) }, enabled = !session.hasSwum(semis.id), modifier = Modifier.padding(end = 8.dp).testTag("Seed semi-finals")) {
                    Text(if (session.entriesFor(semis.id).isEmpty()) "Seed semi-finals" else "Reseed semi-finals")
                }
            }
            val sourceSwum = session.entriesFor(source.id).isNotEmpty() && session.entriesFor(source.id).all { session.resultOf(it.id) != null }
            if (session.swimOffOf(event) == null && sourceSwum && session.finalsBubbleTie(event).isNotEmpty()) {
                OutlinedButton(onClick = { message = editor.createSwimOff(event.id) }, modifier = Modifier.padding(end = 8.dp).testTag("Create swim-off")) { Text("Create swim-off") }
            }
            OutlinedButton(onClick = { message = editor.seedFinals(event.id) }, enabled = !session.hasSwum(finals.id), modifier = Modifier.testTag("Seed finals")) {
                Text(if (session.entriesFor(finals.id).isEmpty()) "Seed finals" else "Reseed finals")
            }
        }
    }
    if (creating) {
        FormDialog("Finals of event ${event.number}", { creating = false }, {
            message = editor.createFinals(event.id, heats, withSemis)
            creating = false
        }, saveLabel = "Create") {
            Text("A finals event ${event.number} is added, round Finals. Once every prelims swim has a result, Seed finals fills it with the fastest swimmers.")
            ChoiceChips("Finals", (1..Event.MAX_FINAL_HEATS).toList(), heats, Event::finalsLabel, { heats = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(withSemis, { withSemis = it }, Modifier.testTag("withSemis"))
                Text("With semi-finals: two semi-finals of $lanes swimmers between the prelims and the finals")
            }
            Hint("${lanes * heats} swimmers make the finals ($lanes lanes × $heats)" + (if (withSemis) ", from the fastest in the semi-finals" else "") + ". Places go by final: the A final takes the top places.")
        }
    }
    message?.let { MessageDialog("Finals", it) { message = null } }
}

/** Seeding state of one event, with Seed / Reseed / Clear seeding. */
@Composable
internal fun SeedingBar(editor: MeetEditor, event: Event, method: SeedingMethod) {
    val session = editor.session
    var failure by remember { mutableStateOf<String?>(null) }
    val seeded = session.isSeeded(event.id)
    val hasResults = session.hasSwum(event.id)
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                hasResults -> "Seeded and swum: the heats are fixed."
                seeded -> "Seeded: these heats stay as they are until you reseed."
                session.entriesFor(event.id).isEmpty() -> "Nothing to seed yet."
                else -> "Preview: not seeded yet. Seeding fixes these heats and lanes."
            },
            Modifier.weight(1f).testTag("seedingState"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!hasResults && session.entriesFor(event.id).isNotEmpty()) {
            if (seeded) {
                TextButton(onClick = { failure = editor.clearSeeding(event.id) }, modifier = Modifier.testTag("Clear seeding")) { Text("Clear seeding") }
                OutlinedButton(onClick = { failure = editor.seedEvents(listOf(event.id), method) }, modifier = Modifier.testTag("Reseed")) { Text("Reseed") }
            } else {
                Button(onClick = { failure = editor.seedEvents(listOf(event.id), method) }, modifier = Modifier.testTag("Seed event")) { Text("Seed event") }
            }
        }
    }
    failure?.let { MessageDialog("Couldn't seed", it) { failure = null } }
}

/** After deleting [deleted], select the event that took its place in the list. */
private fun nextSelection(events: List<Event>, deleted: EventId): EventId? {
    val i = events.indexOfFirst { it.id == deleted }
    val rest = events.filter { it.id != deleted }
    return rest.getOrNull(i.coerceAtMost(rest.lastIndex))?.id
}

@Composable
private fun EventDetail(editor: MeetEditor, event: Event, onEdit: () -> Unit, onDelete: () -> Unit) {
    val session = editor.session
    var heatSheet by remember { mutableStateOf(false) }
    var circle by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        // Once the meet has sessions, say which one the event is swum in.
        val inSession = if (session.sessions.isEmpty()) "" else " · " + (session.schedule.sessionOf(event.id)?.title ?: "Not in a session")
        ScreenTitle("Event ${event.number}", event.title(session.meet.course) + " · ${event.round.label}" + inSession) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("Edit event")) { Text("Edit event") }
            OutlinedButton(onClick = onDelete, modifier = Modifier.testTag("Delete event")) { Text("Delete event") }
        }
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !heatSheet, onClick = { heatSheet = false }, label = { Text("Entries (${session.entriesFor(event.id).size})") })
            FilterChip(selected = heatSheet, onClick = { heatSheet = true }, label = { Text("Heat sheet") })
            if (heatSheet) {
                VerticalDivider(Modifier.height(32.dp).padding(horizontal = 8.dp))
                FilterChip(selected = !circle, onClick = { circle = false }, label = { Text("Standard seeding") })
                FilterChip(selected = circle, onClick = { circle = true }, label = { Text("Circle seed top 3") })
            }
        }
        if (event.round == dev.onemeet.core.model.Round.PRELIM) FinalsBar(editor, event)
        if (heatSheet) {
            val method = if (circle) SeedingMethod.Circle(3) else SeedingMethod.Standard
            SeedingBar(editor, event, method)
            HeatSheet(editor, event, method)
        } else {
            EntryList(editor, event)
        }
    }
}

@Composable
private fun EntryList(editor: MeetEditor, event: Event) {
    val session = editor.session
    var mode by remember(event.id) { mutableStateOf<Mode<Entry>>(Mode.Idle) }
    var failure by remember { mutableStateOf<String?>(null) }
    val entries = session.entriesFor(event.id).sortedBy { session.swimmerName(it.swimmer) }
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            AddButton("Add entry") { mode = Mode.Editing(null) }
            if (event.checkInRequired) {
                val waiting = session.notCheckedIn(event.id)
                val active = entries.count { !session.isScratched(it.id) }
                Text(
                    "Checked in: ${active - waiting.size} of $active",
                    Modifier.padding(start = 24.dp).weight(1f).testTag("checkInCount"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { failure = editor.setCheckedIn(waiting.map { it.id }, true) }, enabled = waiting.isNotEmpty(), modifier = Modifier.testTag("Check in all")) {
                    Text("Check in all")
                }
            }
        }
        if (entries.isEmpty()) Text("No entries yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.fillMaxSize()) {
            items(entries, key = { it.id.value }) { entry ->
                val name = session.swimmerName(entry.swimmer)
                Row(Modifier.fillMaxWidth().clickable { mode = Mode.Editing(entry) }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val scratched = session.isScratched(entry.id)
                        Text(
                            name + (if (entry.exhibition) "  (exhibition)" else "") + (if (entry.late) "  (late)" else "") + (if (scratched) "  (scratched)" else ""),
                            color = if (scratched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        (entry.swimmer as? dev.onemeet.core.model.Swimmer.Relay)?.let { relay ->
                            Text(
                                session.relaySwimmers(relay) ?: "Swimmers not chosen yet",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("swimmers $name"),
                            )
                        }
                    }
                    Text(session.team(entry.teamId)?.code ?: "", Modifier.width(60.dp))
                    Text(entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: ""), Modifier.width(100.dp), style = mono)
                    val swum = session.resultOf(entry.id)?.let { it.status != dev.onemeet.core.results.ResultStatus.SCRATCHED } == true
                    if (event.checkInRequired) {
                        androidx.compose.material3.Checkbox(
                            entry.checkedIn, { failure = editor.setCheckedIn(listOf(entry.id), it) },
                            enabled = !session.isScratched(entry.id), modifier = Modifier.testTag("checkin $name"),
                        )
                    }
                    TextButton(
                        onClick = { failure = if (session.isScratched(entry.id)) editor.unscratch(entry.id) else editor.scratch(entry.id) },
                        enabled = !swum,
                        modifier = Modifier.testTag("scratch $name"),
                    ) { Text(if (session.isScratched(entry.id)) "Unscratch" else "Scratch") }
                    LocalRecordHistory.current?.let { show ->
                        TextButton(onClick = { show(HistoryRequest.OfEntry(entry.id, "$name in event ${event.number}")) }, modifier = Modifier.testTag("history $name")) { Text("History") }
                    }
                    RowActions(name, onEdit = { mode = Mode.Editing(entry) }, onDelete = { mode = Mode.Deleting(entry) })
                }
            }
        }
    }
    when (val m = mode) {
        Mode.Idle -> {}
        is Mode.Editing -> EntryDialog(editor, event, m.record) { mode = Mode.Idle }
        is Mode.Deleting -> ConfirmDialog(
            "Remove entry?",
            "Remove ${session.swimmerName(m.record.swimmer)} from event ${event.number}? Any result for this swim is deleted too.",
            "Remove",
            onConfirm = { failure = editor.deleteEntry(m.record.id); mode = Mode.Idle },
            onDismiss = { mode = Mode.Idle },
        )
    }
    failure?.let { MessageDialog("Couldn't remove entry", it) { failure = null } }
}

@Composable
private fun HeatSheet(editor: MeetEditor, event: Event, method: SeedingMethod) {
    val session = editor.session
    val heats = remember(session, event, method) { session.heats(event.id, method) }
    val waiting = remember(session, event) { session.notInAHeat(event.id) }
    val seeded = session.isSeeded(event.id)
    var moving by remember { mutableStateOf<Entry?>(null) }
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        if (heats.isEmpty() && waiting.isEmpty()) item { Text("No entries to seed.", Modifier.padding(top = 16.dp)) }
        val notCheckedIn = session.notCheckedIn(event.id)
        if (notCheckedIn.isNotEmpty()) item(key = "checkin") {
            Text(
                "Positive check-in: ${plural(notCheckedIn.size, "swimmer")} not checked in ${if (seeded) "are" else "will be"} left out of the heats: " +
                    notCheckedIn.joinToString(", ") { session.swimmerName(it.swimmer) } + ". Check them in on the Entries tab" + if (seeded) ", then reseed." else ".",
                Modifier.padding(top = 12.dp).testTag("notCheckedIn"), color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (waiting.isNotEmpty()) {
            item(key = "waiting") {
                Text(
                    "Not in a heat yet (entered after seeding). Place them in an empty lane, or reseed.",
                    Modifier.padding(top = 12.dp).testTag("notInAHeat"), color = MaterialTheme.colorScheme.tertiary,
                )
            }
            items(waiting, key = { "w-${it.id.value}" }) { entry ->
                val name = session.swimmerName(entry.swimmer)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f))
                    TextButton(onClick = { moving = entry }, modifier = Modifier.testTag("move $name")) { Text("Place in a lane…") }
                }
            }
        }
        heats.forEach { heat ->
            item(key = "h${heat.number}") {
                Spacer(Modifier.height(16.dp))
                Text(session.heatLabel(event, heat.number, heats.size), style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
            items(heat.lanes, key = { "h${heat.number}-${it.lane}" }) { (lane, entry) ->
                val name = session.swimmerName(entry.swimmer)
                val scratched = session.isScratched(entry.id)
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("$lane", Modifier.width(40.dp), style = mono)
                    Text(name + if (scratched) "  (scratched)" else "", Modifier.weight(1f), color = if (scratched) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    Text(session.team(entry.teamId)?.code ?: "", Modifier.width(60.dp))
                    val seedLabel = if (scratched) "SCR" else entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "")
                    Text(seedLabel, Modifier.width(100.dp), style = mono)
                    if (seeded) {
                        TextButton(onClick = { moving = entry }, enabled = !session.hasSwum(event.id), modifier = Modifier.testTag("move $name")) { Text("Move…") }
                    }
                }
            }
        }
    }
    moving?.let { entry -> MoveEntryDialog(editor, event, entry) { moving = null } }
}

/** Picks a heat and lane for a swimmer of a seeded event; a taken lane swaps the two swimmers. */
@Composable
private fun MoveEntryDialog(editor: MeetEditor, event: Event, entry: Entry, onClose: () -> Unit) {
    val session = editor.session
    val heats = session.heats(event.id)
    val lastHeat = heats.maxOfOrNull { it.number } ?: 0
    var heat by remember { mutableStateOf(entry.heat ?: 1) }
    var lane by remember { mutableStateOf(entry.lane) }
    var message by remember { mutableStateOf<String?>(null) }
    val name = session.swimmerName(entry.swimmer)
    FormDialog("Move $name", onClose, onSave = {
        val chosen = lane
        if (chosen == null) message = "Choose a lane" else {
            message = editor.moveEntry(entry.id, heat, chosen)
            if (message == null) onClose()
        }
    }, error = message, saveLabel = "Move") {
        ChoiceChips("Heat", (1..lastHeat + 1).toList(), heat, { if (it > lastHeat) "New heat $it" else "Heat $it" }, { heat = it })
        Text("Lane", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val inHeat = heats.firstOrNull { it.number == heat }?.lanes.orEmpty().associate { it.lane to it.entry }
        session.meet.pool.usableLanes.forEach { l ->
            val occupant = inHeat[l]
            val selected = l == lane
            Row(
                Modifier.fillMaxWidth()
                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                    .clickable { lane = l }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("lane $l"),
            ) {
                Text("Lane $l", Modifier.width(80.dp))
                Text(
                    when {
                        occupant == null -> "Empty"
                        occupant.id == entry.id -> "$name (now)"
                        !entry.isSeeded -> session.swimmerName(occupant.swimmer) + " (taken)"
                        else -> session.swimmerName(occupant.swimmer) + " (swaps)"
                    },
                    color = if (occupant == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// --- Athletes ----------------------------------------------------------------------------------

@Composable
fun AthletesScreen(editor: MeetEditor, navigator: Navigator? = null) {
    val session = editor.session
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<dev.onemeet.core.model.AthleteId?>(null) }
    var mode by remember { mutableStateOf<Mode<Athlete>>(Mode.Idle) }
    var grid by remember { mutableStateOf<GridStart?>(null) }
    grid?.let { g -> EntryGridDialog(editor, onClose = { grid = null }, start = g.athleteId) }
    var addingTo by remember { mutableStateOf<dev.onemeet.core.model.AthleteId?>(null) }
    addingTo?.let(session::athlete)?.let { a -> AddToEventDialog(editor, a) { addingTo = null } }
    var refusedEntry by remember { mutableStateOf<String?>(null) }
    refusedEntry?.let { MessageDialog("Couldn't remove the entry", it) { refusedEntry = null } }
    LaunchedEffect(navigator?.request) {
        val n = navigator ?: return@LaunchedEffect
        n.take<ScreenRequest.AddAthlete>()?.let { mode = Mode.Editing(null) }
        n.take<ScreenRequest.EntryGrid>()?.let { grid = GridStart(null) }
        n.take<ScreenRequest.ShowAthlete>()?.let { r -> session.athlete(r.id)?.let { query = it.sortName; selectedId = it.id } }
    }
    var failure by remember { mutableStateOf<String?>(null) }
    val results = remember(session, query) { session.searchAthletes(query) }
    val listState = rememberLazyListState()
    // A keyed list keeps its scroll position on the first visible row, so after the search changes
    // (e.g. is cleared) it would stay on the old first match instead of showing the top.
    LaunchedEffect(query) { listState.scrollToItem(0) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            ScreenTitle("Athletes", "${results.size} of ${session.athletes.size}") {
                OutlinedButton(onClick = { grid = GridStart(null) }, modifier = Modifier.testTag("Entry grid")) { Text("Entry grid") }
                Spacer(Modifier.width(8.dp))
                AddButton("Add athlete") { mode = Mode.Editing(null) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search name or team") },
                singleLine = true,
                modifier = Modifier.padding(horizontal = 24.dp).width(360.dp).testTag("athleteSearch"),
            )
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), state = listState) {
                items(results, key = { it.id.value }) { athlete ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (athlete.id == selectedId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .clickable { selectedId = athlete.id }
                            .testTag("athlete ${athlete.sortName}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(session.nameOf(athlete), Modifier.weight(1f).padding(start = 8.dp))
                        Text(athlete.gender.code.toString(), Modifier.width(40.dp))
                        Text(session.ageOf(athlete).toString(), Modifier.width(40.dp))
                        Text(session.team(athlete.teamId)?.code ?: "", Modifier.width(60.dp))
                        Text(plural(session.individualEntriesOf(athlete.id).size, "event"), Modifier.width(80.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RowActions(athlete.sortName, onEdit = { mode = Mode.Editing(athlete) }, onDelete = { mode = Mode.Deleting(athlete) })
                    }
                }
            }
        }
        selectedId?.let(session::athlete)?.let { athlete ->
            VerticalDivider()
            AthleteDetail(
                session, athlete, Modifier.width(560.dp).fillMaxHeight(),
                onEdit = { mode = Mode.Editing(athlete) }, onClose = { selectedId = null }, onEntries = { grid = GridStart(athlete.id) },
                onAddToEvent = { addingTo = athlete.id },
                onRemove = { entryId -> editor.withdrawEntry(entryId)?.let { refusedEntry = it } },
            )
        }
    }
    when (val m = mode) {
        Mode.Idle -> {}
        is Mode.Editing -> AthleteDialog(editor, m.record) { mode = Mode.Idle }
        is Mode.Deleting -> {
            val entries = session.individualEntriesOf(m.record.id).size
            val relays = session.relayEntriesWith(m.record.id).size
            val impact = buildList {
                if (entries > 0) add("their ${plural(entries, "entry", "entries")} will be deleted")
                if (relays > 0) add("they will be taken off ${plural(relays, "relay")}")
            }
            ConfirmDialog(
                "Delete ${m.record.displayName}?",
                if (impact.isEmpty()) "${m.record.displayName} has no entries." else impact.joinToString(" and ").replaceFirstChar { it.uppercase() } + ".",
                "Delete",
                onConfirm = { failure = editor.deleteAthlete(m.record.id); if (failure == null && selectedId == m.record.id) selectedId = null; mode = Mode.Idle },
                onDismiss = { mode = Mode.Idle },
            )
        }
    }
    failure?.let { MessageDialog("Couldn't delete athlete", it) { failure = null } }
}

/** An athlete's details and every swim in the meet: event, seed, heat and lane, result, place and points. */
@Composable
private fun AthleteDetail(
    session: MeetSession, athlete: Athlete, modifier: Modifier, onEdit: () -> Unit, onClose: () -> Unit, onEntries: () -> Unit = {},
    onAddToEvent: () -> Unit = {}, onRemove: (dev.onemeet.core.model.EntryId) -> Unit = {},
) {
    val swims = session.swimsOf(athlete.id)
    val team = session.team(athlete.teamId)
    Column(modifier.verticalScroll(rememberScrollState()).testTag("athleteDetail")) {
        ScreenTitle(session.nameOf(athlete), listOfNotNull(team?.let { "${it.code} ${it.name}" }, "${if (athlete.gender == dev.onemeet.core.model.Gender.FEMALE) "Female" else "Male"}, age ${session.ageOf(athlete)}", "born ${athlete.birthDate.shown()}").joinToString(" · ")) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("Edit athlete")) { Text("Edit") }
            TextButton(onClick = onEntries, modifier = Modifier.testTag("Athlete entries")) { Text("Entries…") }
            LocalRecordHistory.current?.let { show ->
                TextButton(onClick = { show(HistoryRequest.OfAthlete(athlete.id, session.nameOf(athlete))) }, modifier = Modifier.testTag("Athlete history")) { Text("History") }
            }
            TextButton(onClick = onClose) { Text("Close") }
        }
        listOfNotNull(athlete.preferredName?.let { "Goes by $it" }, athlete.registrationId?.let { "Registration $it" }).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val points = swims.sumOf { it.points }
        Text(
            "${plural(swims.count { it.relayRole == null }, "individual event")}, ${plural(swims.count { it.relayRole != null }, "relay")}" +
                if (session.meet.scoring.rules != null && points > 0) " · ${formatPoints(points)} points" else "",
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall,
        )
        session.standardsAchieved(athlete.id).takeIf { it.isNotEmpty() }?.let { achieved ->
            Text(
                "Standards achieved: " + achieved.joinToString(", ") { (set, n) -> if (n == 1) set else "$set ×$n" },
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).testTag("standardsAchieved"),
            )
        }
        OutlinedButton(onClick = onAddToEvent, modifier = Modifier.padding(start = 24.dp, bottom = 8.dp).testTag("Add to event")) { Text("Add to event…") }
        HorizontalDivider()
        if (swims.isEmpty()) Text("Not entered in any event.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        swims.forEach { s ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).testTag("swim ${s.event.number}")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${s.event.number}  ${eventLabel(s.event, session.meet.course)}" + (s.relayRole?.let { "  ($it)" } ?: ""), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    // Individual swims without a result can be taken out here; relays are changed on the relay entry.
                    val swum = s.result?.let { it.status != dev.onemeet.core.results.ResultStatus.SCRATCHED } == true
                    if (s.relayRole == null && !swum && !s.event.official) {
                        TextButton(onClick = { onRemove(s.entry.id) }, modifier = Modifier.testTag("remove swim ${s.event.number}")) { Text("Remove") }
                    }
                }
                val where = s.entry.heat?.let { h -> session.heatLabel(s.event, h, session.heats(s.event.id).size).substringBefore(" of") + ", lane ${s.entry.lane}" } ?: "Not seeded yet"
                val seed = "Seed " + s.entry.seedTime.formatSeed() + (s.entry.seedCourse?.let { " ${it.code}" } ?: "")
                val result = s.result?.let { r ->
                    listOfNotNull(
                        "Result " + if (r.status == dev.onemeet.core.results.ResultStatus.OK) r.time!!.format() else r.status.code + (r.time?.let { " ${it.format()}" } ?: ""),
                        s.place?.let { "place $it" },
                        s.points.takeIf { it > 0 }?.let { "${formatPoints(it)} pts" },
                    ).joinToString(", ")
                }
                Text(listOfNotNull(seed, where, result).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                session.achievements(s).takeIf { it.isNotEmpty() }?.let {
                    Text(it.joinToString(" · "), Modifier.testTag("achieved ${s.event.number}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// --- Teams -------------------------------------------------------------------------------------

@Composable
fun TeamsScreen(editor: MeetEditor, navigator: Navigator? = null) {
    val session = editor.session
    var mode by remember { mutableStateOf<Mode<Team>>(Mode.Idle) }
    LaunchedEffect(navigator?.request) {
        val n = navigator ?: return@LaunchedEffect
        n.take<ScreenRequest.AddTeam>()?.let { mode = Mode.Editing(null) }
        n.take<ScreenRequest.ShowTeam>()?.let { r -> session.team(r.id)?.let { mode = Mode.Editing(it) } }
    }
    var refusal by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Teams", plural(session.teams.size, "team")) {
            AddButton("Add team") { mode = Mode.Editing(null) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            items(session.teams, key = { it.id.value }) { team ->
                Row(Modifier.fillMaxWidth().clickable { mode = Mode.Editing(team) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(team.code, Modifier.width(60.dp), fontWeight = FontWeight.SemiBold)
                    Text(team.name, Modifier.weight(1f))
                    Text(team.coach.orEmpty(), Modifier.width(180.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(team.lsc ?: "", Modifier.width(60.dp))
                    Text(team.lanes.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Lanes ").orEmpty(), Modifier.width(110.dp).testTag("lanes ${team.code}"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(plural(session.athletesOf(team.id).size, "athlete"), Modifier.width(120.dp))
                    RowActions(team.code, onEdit = { mode = Mode.Editing(team) }, onDelete = {
                        editor.teamDeleteBlocker(team.id)?.let { refusal = it } ?: run { mode = Mode.Deleting(team) }
                    })
                }
            }
        }
    }
    when (val m = mode) {
        Mode.Idle -> {}
        is Mode.Editing -> TeamDialog(editor, m.record) { mode = Mode.Idle }
        is Mode.Deleting -> {
            val relays = session.entries.count { it.teamId == m.record.id }
            ConfirmDialog(
                "Delete ${m.record.name}?",
                if (relays > 0) "Its ${plural(relays, "relay entry", "relay entries")} will be deleted too." else "This team has no entries.",
                "Delete",
                onConfirm = {
                    refusal = editor.deleteTeam(m.record.id)
                    mode = Mode.Idle
                },
                onDismiss = { mode = Mode.Idle },
            )
        }
    }
    refusal?.let { MessageDialog("Can't delete team", it) { refusal = null } }
}

// --- Sessions ----------------------------------------------------------------------------------

@Composable
fun SessionsScreen(editor: MeetEditor, navigator: Navigator? = null) {
    val session = editor.session
    val schedule = session.schedule
    var selectedId by remember { mutableStateOf(session.sessions.firstOrNull()?.id) }
    var mode by remember { mutableStateOf<Mode<Session>>(Mode.Idle) }
    LaunchedEffect(navigator?.request) {
        val n = navigator ?: return@LaunchedEffect
        n.take<ScreenRequest.AddSession>()?.let { mode = Mode.Editing(null) }
        n.take<ScreenRequest.ShowSession>()?.let { selectedId = it.id }
    }
    var addingEvents by remember { mutableStateOf<Session?>(null) }
    var renumbering by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(380.dp).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(plural(session.sessions.size, "session"), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                AddButton("Add session") { mode = Mode.Editing(null) }
            }
            HorizontalDivider()
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(session.sessions, key = { it.id.value }) { s ->
                    Row(
                        Modifier.fillMaxWidth()
                            .background(if (s.id == selectedId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .clickable { selectedId = s.id }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("session ${s.number}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("#${s.number}", Modifier.width(44.dp), fontWeight = FontWeight.SemiBold)
                        Column(Modifier.weight(1f)) {
                            Text(s.name.ifBlank { "Session ${s.number}" })
                            Text(sessionWhen(s, short = true), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${s.eventIds.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider()
            val unscheduled = schedule.unscheduled.size
            Text(
                if (unscheduled == 0) "Every event is in a session" else "${plural(unscheduled, "event")} not in a session yet",
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).testTag("unscheduled"),
                color = if (unscheduled == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary,
            )
            TextButton(
                onClick = { renumbering = true },
                enabled = session.sessions.isNotEmpty(),
                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp).testTag("Renumber events"),
            ) { Text("Renumber events in swimming order…") }
        }
        VerticalDivider()
        val selected = selectedId?.let(session::session)
        if (selected == null) {
            Text(
                if (session.sessions.isEmpty()) "No sessions yet. Click Add session to create one, then add its events." else "Select a session",
                Modifier.padding(24.dp),
            )
        } else {
            SessionDetail(
                editor, selected,
                onAddEvents = { addingEvents = selected },
                onEdit = { mode = Mode.Editing(selected) },
                onDelete = { mode = Mode.Deleting(selected) },
                onFailure = { failure = it },
            )
        }
    }
    when (val m = mode) {
        Mode.Idle -> {}
        is Mode.Editing -> SessionDialog(editor, m.record, onClose = { mode = Mode.Idle }, onSaved = { selectedId = it.id })
        is Mode.Deleting -> {
            val events = m.record.eventIds.size
            ConfirmDialog(
                "Delete session ${m.record.number}?",
                m.record.title + if (events > 0) "\n\nIts ${plural(events, "event")} stay in the meet, without a session." else "",
                "Delete",
                onConfirm = {
                    failure = editor.deleteSession(m.record.id)
                    if (failure == null) selectedId = session.sessions.filter { it.id != m.record.id }.let { rest ->
                        rest.lastOrNull { it.number < m.record.number } ?: rest.firstOrNull()
                    }?.id
                    mode = Mode.Idle
                },
                onDismiss = { mode = Mode.Idle },
            )
        }
    }
    addingEvents?.let { target -> AddEventsDialog(editor, target) { addingEvents = null } }
    if (renumbering) {
        val count = editor.eventsToRenumber()
        if (count == 0) {
            MessageDialog("Renumber events", "The events are already numbered in swimming order.") { renumbering = false }
        } else {
            ConfirmDialog(
                "Renumber events?",
                "Events get the numbers 1, 2, 3… in the order they're swum: session 1 first, then session 2 and so on. " +
                    "Events in no session come last. Prelims and finals that share a number keep sharing one.\n\n" +
                    "${plural(count, "event")} will get a new number. You can undo this.",
                "Renumber",
                onConfirm = {
                    failure = editor.renumberEventsInSwimmingOrder()
                    renumbering = false
                },
                onDismiss = { renumbering = false },
            )
        }
    }
    failure?.let { MessageDialog("Couldn't change the session", it) { failure = null } }
}

private fun sessionWhen(s: Session, short: Boolean = false) = s.whenText(short)

@Composable
private fun SessionDetail(
    editor: MeetEditor,
    s: Session,
    onAddEvents: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onFailure: (String) -> Unit,
) {
    val session = editor.session
    val events = session.schedule.eventsOf(s)
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(s.title, sessionWhen(s)) {
            Button(onClick = onAddEvents, modifier = Modifier.testTag("Add events")) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add events")
            }
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("Edit session")) { Text("Edit session") }
            OutlinedButton(onClick = onDelete, modifier = Modifier.testTag("Delete session")) { Text("Delete session") }
        }
        s.maxIndividualEntries?.let {
            Text("Up to ${plural(it, "individual event")} per athlete in this session", Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        session.schedule.warnings(s, session.meet) { it.shown() }.forEach {
            Text(it, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.error)
        }
        val timeline = session.timeline(s)
        Text(
            if (events.isEmpty()) "No events in this session yet. Click Add events." else "${plural(events.size, "event")} in swimming order",
            Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (timeline.totalSeconds > 0) {
            Text(
                "Estimated length ${dev.onemeet.core.model.durationText(timeline.totalSeconds)}" +
                    (s.startTime?.let { " · ends about ${timeline.endTime(it).display()}" } ?: " (set a start time to see the times of day)"),
                Modifier.padding(horizontal = 24.dp).testTag("sessionEstimate"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            items(events.size, key = { events[it].id.value }) { i ->
                val event = events[i]
                val tag = eventTag(event)
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", Modifier.width(36.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("#${event.number}", Modifier.width(52.dp), fontWeight = FontWeight.SemiBold)
                    Text(eventLabel(event, session.meet.course), Modifier.weight(1f))
                    Text(plural(session.entriesFor(event.id).size, "entry", "entries"), Modifier.padding(end = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val slot = timeline.events.firstOrNull { it.eventId == event.id }?.takeIf { it.heats > 0 }
                    Text(
                        slot?.let { sl -> s.startTime?.let { "~" + timeline.startOf(event.id, it)!!.display() } ?: if (sl.startSeconds == 0) "start" else "+" + dev.onemeet.core.model.durationText(sl.startSeconds) }.orEmpty(),
                        Modifier.width(104.dp).testTag("eventStart $tag"), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { editor.moveEventInSession(s.id, event.id, -1)?.let(onFailure) }, enabled = i > 0, modifier = Modifier.testTag("earlier $tag")) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move event ${event.number} earlier")
                    }
                    IconButton(onClick = { editor.moveEventInSession(s.id, event.id, 1)?.let(onFailure) }, enabled = i < events.lastIndex, modifier = Modifier.testTag("later $tag")) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move event ${event.number} later")
                    }
                    IconButton(onClick = { editor.removeEventFromSession(s.id, event.id)?.let(onFailure) }, modifier = Modifier.testTag("remove $tag")) {
                        Icon(Icons.Filled.Close, contentDescription = "Take event ${event.number} out of this session")
                    }
                }
            }
        }
    }
}
