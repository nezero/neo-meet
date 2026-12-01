package dev.neomeet.app.ui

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
import androidx.compose.ui.unit.dp
import dev.neomeet.app.MeetSession
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Team
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.formatSeed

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

/** What a list screen is doing: nothing, adding/editing a record, or confirming a delete. */
private sealed interface Mode<out T> {
    data object Idle : Mode<Nothing>
    data class Editing<T>(val record: T?) : Mode<T>
    data class Deleting<T>(val record: T) : Mode<T>
}

private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

// --- Meet --------------------------------------------------------------------------------------

@Composable
fun MeetScreen(editor: MeetEditor, editing: Boolean, backupStatus: String? = null, onEditingChange: (Boolean) -> Unit) {
    val session = editor.session
    val meet = session.meet
    Column(Modifier.fillMaxSize()) {
        val dates = if (meet.endDate == meet.startDate) "${meet.startDate}" else "${meet.startDate} – ${meet.endDate}"
        ScreenTitle(meet.name, dates) {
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
            StatCard("Entries", session.entries.size.toString())
        }
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Detail("Age-up date", meet.ageUpDate.toString())
            Detail("Lanes used", meet.pool.usableLanes.joinToString(", "))
            Detail("Individual events per athlete", meet.maxIndividualEntriesPerAthlete?.toString() ?: "No limit")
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
fun EventsScreen(editor: MeetEditor) {
    val session = editor.session
    var selectedId by remember { mutableStateOf(session.events.firstOrNull()?.id) }
    var mode by remember { mutableStateOf<Mode<Event>>(Mode.Idle) }
    var failure by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(380.dp).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${plural(session.events.size, "event")}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                AddButton("Add event") { mode = Mode.Editing(null) }
            }
            HorizontalDivider()
            LazyColumn(Modifier.fillMaxSize()) {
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
    failure?.let { MessageDialog("Couldn't delete event", it) { failure = null } }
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
        ScreenTitle("Event ${event.number}", event.title(session.meet.course) + " · ${event.round.label}") {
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
        if (heatSheet) {
            HeatSheet(session, event, if (circle) SeedingMethod.Circle(3) else SeedingMethod.Standard)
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
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            AddButton("Add entry") { mode = Mode.Editing(null) }
        }
        if (entries.isEmpty()) Text("No entries yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.fillMaxSize()) {
            items(entries, key = { it.id.value }) { entry ->
                val name = session.swimmerName(entry.swimmer)
                Row(Modifier.fillMaxWidth().clickable { mode = Mode.Editing(entry) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(name + if (entry.exhibition) "  (exhibition)" else "", Modifier.weight(1f))
                    Text(session.team(entry.teamId)?.code ?: "", Modifier.width(60.dp))
                    Text(entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: ""), Modifier.width(100.dp), style = mono)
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
private fun HeatSheet(session: MeetSession, event: Event, method: SeedingMethod) {
    val heats = remember(session, event, method) { session.seed(event.id, method) }
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        if (heats.isEmpty()) item { Text("No entries to seed.", Modifier.padding(top = 16.dp)) }
        heats.forEach { heat ->
            item(key = "h${heat.number}") {
                Spacer(Modifier.height(16.dp))
                Text("Heat ${heat.number} of ${heats.size}", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
            items(heat.lanes, key = { "h${heat.number}-${it.lane}" }) { (lane, entry) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("$lane", Modifier.width(40.dp), style = mono)
                    Text(session.swimmerName(entry.swimmer), Modifier.weight(1f))
                    Text(session.team(entry.teamId)?.code ?: "", Modifier.width(60.dp))
                    val seedLabel = entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "")
                    Text(seedLabel, Modifier.width(100.dp), style = mono)
                }
            }
        }
    }
}

// --- Athletes ----------------------------------------------------------------------------------

@Composable
fun AthletesScreen(editor: MeetEditor) {
    val session = editor.session
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf<Mode<Athlete>>(Mode.Idle) }
    var failure by remember { mutableStateOf<String?>(null) }
    val results = remember(session, query) { session.searchAthletes(query) }
    val listState = rememberLazyListState()
    // A keyed list keeps its scroll position on the first visible row, so after the search changes
    // (e.g. is cleared) it would stay on the old first match instead of showing the top.
    LaunchedEffect(query) { listState.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Athletes", "${results.size} of ${session.athletes.size}") {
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
                Row(Modifier.fillMaxWidth().clickable { mode = Mode.Editing(athlete) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(athlete.sortName, Modifier.weight(1f))
                    Text(athlete.gender.code.toString(), Modifier.width(40.dp))
                    Text(session.ageOf(athlete).toString(), Modifier.width(40.dp))
                    Text(session.team(athlete.teamId)?.code ?: "", Modifier.width(60.dp))
                    Text(plural(session.individualEntriesOf(athlete.id).size, "event"), Modifier.width(80.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    RowActions(athlete.sortName, onEdit = { mode = Mode.Editing(athlete) }, onDelete = { mode = Mode.Deleting(athlete) })
                }
            }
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
                onConfirm = { failure = editor.deleteAthlete(m.record.id); mode = Mode.Idle },
                onDismiss = { mode = Mode.Idle },
            )
        }
    }
    failure?.let { MessageDialog("Couldn't delete athlete", it) { failure = null } }
}

// --- Teams -------------------------------------------------------------------------------------

@Composable
fun TeamsScreen(editor: MeetEditor) {
    val session = editor.session
    var mode by remember { mutableStateOf<Mode<Team>>(Mode.Idle) }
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
                    Text(team.lsc ?: "", Modifier.width(60.dp))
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
