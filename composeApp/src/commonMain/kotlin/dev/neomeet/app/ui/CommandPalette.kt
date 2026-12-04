package dev.neomeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.neomeet.app.Screen
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.TeamId

/** Something a screen is asked to do when the user picks it in the command palette (or a menu). */
sealed interface ScreenRequest {
    data object EditMeet : ScreenRequest
    data object CheckMeet : ScreenRequest
    data object Records : ScreenRequest
    data object Standards : ScreenRequest
    data object AddEvent : ScreenRequest
    data object AddSeveralEvents : ScreenRequest
    data object SeedEvents : ScreenRequest
    data object Purge : ScreenRequest
    data object AddSession : ScreenRequest
    data object AddAthlete : ScreenRequest
    data object EntryGrid : ScreenRequest
    data object AddTeam : ScreenRequest
    data class ShowEvent(val id: EventId) : ScreenRequest
    data class ShowSession(val id: SessionId) : ScreenRequest
    data class ShowAthlete(val id: AthleteId) : ScreenRequest
    data class ShowTeam(val id: TeamId) : ScreenRequest
}

/**
 * Which screen a window shows, and what it has been asked to do. Kept outside the screens so menus and
 * the command palette can drive them; a screen handles its request with [take].
 */
class Navigator(initial: Screen = Screen.EVENTS) {
    var screen by mutableStateOf(initial)
    var request by mutableStateOf<ScreenRequest?>(null)
        private set
    var paletteOpen by mutableStateOf(false)

    fun go(screen: Screen, request: ScreenRequest? = null) {
        this.screen = screen
        this.request = request
    }

    /** The pending request if it's a [T] (then it's cleared), else `null`. */
    inline fun <reified T : ScreenRequest> take(): T? = (request as? T)?.also { clear() }

    fun clear() {
        request = null
    }
}

/** One entry in the command palette. [shortcut] is shown, e.g. "Ctrl+P"; [keywords] help it match. */
data class Command(val label: String, val group: String, val shortcut: String = "", val keywords: String = "", val run: () -> Unit)

/** Commands matching [query]: every word must appear in the label, group or keywords; label prefix matches first. */
fun filterCommands(commands: List<Command>, query: String, limit: Int = 60): List<Command> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return commands.take(limit)
    val matching = commands.filter { c ->
        val text = "${c.label} ${c.group} ${c.keywords}".lowercase()
        words.all { it in text }
    }
    val q = query.trim().lowercase()
    return (matching.filter { it.label.lowercase().startsWith(q) } + matching.filterNot { it.label.lowercase().startsWith(q) }).take(limit)
}

/**
 * Ctrl+K: type to find any command, screen, event, athlete, team or session; ↑/↓ choose, Enter runs,
 * Esc closes.
 */
@Composable
fun CommandPalette(commands: List<Command>, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(0) }
    val shown = remember(commands, query) { filterCommands(commands, query) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    // The dialog is laid out a frame later; focusing before that does nothing.
    LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    LaunchedEffect(query) { selected = 0; listState.scrollToItem(0) }
    LaunchedEffect(selected) { if (shown.isNotEmpty()) listState.animateScrollToItem(selected.coerceIn(0, shown.lastIndex)) }
    fun run(command: Command) {
        onDismiss()
        command.run()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        text = {
            Column(Modifier.width(560.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Type a command, event, athlete, team or session") },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("paletteQuery").onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key) {
                            Key.DirectionDown -> { if (shown.isNotEmpty()) selected = (selected + 1).coerceAtMost(shown.lastIndex); true }
                            Key.DirectionUp -> { selected = (selected - 1).coerceAtLeast(0); true }
                            Key.Enter, Key.NumPadEnter -> { shown.getOrNull(selected)?.let(::run); true }
                            Key.Escape -> { onDismiss(); true }
                            else -> false
                        }
                    },
                )
                LazyColumn(Modifier.fillMaxWidth().height(380.dp).padding(top = 8.dp), state = listState) {
                    itemsIndexed(shown) { i, c ->
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (i == selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                .clickable { run(c) }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("command ${c.label}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(c.label, Modifier.weight(1f))
                            if (c.shortcut.isNotEmpty()) Text(c.shortcut, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(c.group, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (shown.isEmpty()) item { Text("Nothing matches.", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        },
    )
}

/** The palette's commands for the open meet: screens, adding things, and every event, session, athlete and team. */
fun meetCommands(session: dev.neomeet.app.MeetSession, navigator: Navigator): List<Command> = buildList {
    Screen.entries.forEach { s -> add(Command("Go to ${s.label}", "Screen") { navigator.go(s) }) }
    add(Command("Edit meet setup…", "Meet", keywords = "settings course lanes scoring limits") { navigator.go(Screen.MEET, ScreenRequest.EditMeet) })
    add(Command("Check meet…", "Meet", keywords = "problems duplicates merge integrity errors") { navigator.go(Screen.MEET, ScreenRequest.CheckMeet) })
    add(Command("Records…", "Meet", keywords = "meet pool team records broken import export csv") { navigator.go(Screen.MEET, ScreenRequest.Records) })
    add(Command("Time standards…", "Meet", keywords = "cuts qualifying motivational AAAA standards import export csv") { navigator.go(Screen.MEET, ScreenRequest.Standards) })
    add(Command("Add event…", "Events", keywords = "new") { navigator.go(Screen.EVENTS, ScreenRequest.AddEvent) })
    add(Command("Add several events…", "Events", keywords = "bulk many series new") { navigator.go(Screen.EVENTS, ScreenRequest.AddSeveralEvents) })
    add(Command("Seed events…", "Events", keywords = "heats lanes seeding") { navigator.go(Screen.EVENTS, ScreenRequest.SeedEvents) })
    add(Command("Purge results, seeding or entries…", "Events", keywords = "clear delete remove reset results heats entries practice") { navigator.go(Screen.EVENTS, ScreenRequest.Purge) })
    add(Command("Add session…", "Sessions", keywords = "new") { navigator.go(Screen.SESSIONS, ScreenRequest.AddSession) })
    add(Command("Add athlete…", "Athletes", keywords = "new swimmer") { navigator.go(Screen.ATHLETES, ScreenRequest.AddAthlete) })
    add(Command("Entry grid…", "Athletes", keywords = "enter entries quick fast keyboard seed times") { navigator.go(Screen.ATHLETES, ScreenRequest.EntryGrid) })
    add(Command("Add team…", "Teams", keywords = "new club") { navigator.go(Screen.TEAMS, ScreenRequest.AddTeam) })
    session.events.sortedWith(compareBy({ it.number }, { it.round })).forEach { e ->
        add(Command("Event ${e.number}: ${eventLabel(e, session.meet.course)}", "Event") { navigator.go(Screen.EVENTS, ScreenRequest.ShowEvent(e.id)) })
    }
    session.sessions.forEach { s -> add(Command(s.title, "Session") { navigator.go(Screen.SESSIONS, ScreenRequest.ShowSession(s.id)) }) }
    session.athletes.sortedBy { it.sortName }.forEach { a ->
        add(Command(session.nameOf(a), "Athlete", keywords = "${session.team(a.teamId)?.code.orEmpty()} ${a.preferredName.orEmpty()} ${a.firstName} ${a.lastName}") {
            navigator.go(Screen.ATHLETES, ScreenRequest.ShowAthlete(a.id))
        })
    }
    session.teams.sortedBy { it.code }.forEach { t -> add(Command("${t.code} — ${t.name}", "Team") { navigator.go(Screen.TEAMS, ScreenRequest.ShowTeam(t.id)) }) }
}
