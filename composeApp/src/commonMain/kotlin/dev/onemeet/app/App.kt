package dev.onemeet.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import dev.onemeet.app.live.describe
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.vector.ImageVector
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.app.ui.AthletesScreen
import dev.onemeet.app.ui.MessageDialog
import dev.onemeet.app.ui.EventsScreen
import dev.onemeet.app.ui.MeetScreen
import dev.onemeet.app.ui.SessionsScreen
import dev.onemeet.app.ui.RunScreen
import dev.onemeet.app.ui.ScoresScreen
import dev.onemeet.app.ui.OneMeetTheme
import dev.onemeet.app.ui.TeamsScreen
import dev.onemeet.app.ui.Command
import dev.onemeet.app.ui.CommandPalette
import dev.onemeet.app.ui.Navigator
import dev.onemeet.app.ui.ScreenRequest
import dev.onemeet.app.ui.meetCommands
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.Key

/** The app's main screens, with the user-guide page (and section) that explains each one. */
enum class Screen(val label: String, val icon: ImageVector, val helpPage: String) {
    MEET("Meet", Icons.Filled.Home, "main-window.html#meet"),
    EVENTS("Events", Icons.AutoMirrored.Filled.List, "main-window.html#events"),
    SESSIONS("Sessions", Icons.Filled.DateRange, "meet-setup.html#sessions"),
    RUN("Run", Icons.Filled.PlayArrow, "run.html"),
    SCORES("Scores", Icons.Filled.Star, "scores.html"),
    ATHLETES("Athletes", Icons.Filled.Person, "main-window.html#athletes"),
    TEAMS("Teams", Icons.Filled.Face, "main-window.html#teams"),
}

/**
 * The main window for an open meet. [startWithSetup] opens meet setup first, for a meet that was just
 * created. Otherwise it starts on [initialScreen] (Events if `null`), and reports moves with
 * [onScreenChange] so the window can keep its screen when the meet file changes (Save As).
 * [backupStatus] describes the latest automatic backup, shown on the Meet screen.
 */
@Composable
fun App(
    editor: MeetEditor,
    startWithSetup: Boolean = false,
    backupStatus: String? = null,
    navigator: Navigator = remember { Navigator() },
    /** More commands for the palette, from the window (File, Edit and Help menu items). */
    windowCommands: List<Command> = emptyList(),
    /** Opens a user-guide page, e.g. "run.html" or "main-window.html#events". */
    openHelp: (String) -> Unit = {},
    /** Reading and saving CSV files (records, standards; desktop file dialogs); `null` hides import/export. */
    csvFiles: dev.onemeet.app.ui.CsvFiles? = null,
    /** Shows a record's change history; `null` hides the History buttons. */
    recordHistory: ((dev.onemeet.app.ui.HistoryRequest) -> Unit)? = null,
    /** Opens Print or save with a report already chosen (e.g. one event's results); `null` hides those buttons. */
    print: ((dev.onemeet.app.reports.ReportRequest) -> Unit)? = null,
    /** How live publishing is going (File → Go Live…), or `null` when the meet isn't live: shows "Live" in the rail. */
    liveStatus: dev.onemeet.app.live.PublishStatus? = null,
    /** Opens the Go Live dialog (the rail's Live item). */
    onLive: () -> Unit = {},
) = androidx.compose.runtime.CompositionLocalProvider(
    dev.onemeet.app.ui.LocalRecordHistory provides recordHistory,
    dev.onemeet.app.ui.LocalPrint provides print,
) {
    OneMeetTheme {
        Surface(
            Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                // Ctrl+K / Cmd+K opens the command palette (the menu item does too).
                val open = e.type == KeyEventType.KeyDown && e.key == Key.K && (e.isCtrlPressed || e.isMetaPressed)
                if (open) navigator.paletteOpen = true
                open
            },
        ) {
            LaunchedEffect(Unit) { if (startWithSetup) navigator.go(Screen.MEET) }
            val screen = navigator.screen
            var editingMeet by remember { mutableStateOf(startWithSetup) }
            var checking by remember { mutableStateOf(false) }
            var showingRecords by remember { mutableStateOf(false) }
            var showingStandards by remember { mutableStateOf(false) }
            LaunchedEffect(navigator.request) {
                navigator.take<ScreenRequest.EditMeet>()?.let { editingMeet = true }
                navigator.take<ScreenRequest.CheckMeet>()?.let { checking = true }
                navigator.take<ScreenRequest.Records>()?.let { showingRecords = true }
                navigator.take<ScreenRequest.Standards>()?.let { showingStandards = true }
            }
            var undoFailure by remember { mutableStateOf<String?>(null) }
            val snackbar = remember { SnackbarHostState() }

            // Reload when another window (with its own editor on the same meet) changes it.
            LaunchedEffect(editor) { editor.followChanges() }

            // After a deletion, offer to undo it straight away.
            val notice = editor.lastNotice
            LaunchedEffect(notice) {
                if (notice?.notice == null) return@LaunchedEffect
                val result = snackbar.showSnackbar(notice.notice, actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed && editor.isNextUndo(notice)) undoFailure = editor.undo()
            }

            Box(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxSize()) {
                    NavigationRail {
                        Screen.entries.forEach { s ->
                            NavigationRailItem(
                                selected = s == screen,
                                onClick = { navigator.go(s) },
                                icon = { Icon(s.icon, contentDescription = s.label) },
                                label = { Text(s.label) },
                                modifier = Modifier.testTag("nav ${s.label}"),
                            )
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        liveStatus?.let { status ->
                            val failing = status is dev.onemeet.app.live.PublishStatus.Failing
                            val color = if (failing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            NavigationRailItem(
                                selected = false,
                                onClick = onLive,
                                icon = { Icon(if (failing) Icons.Filled.Warning else Icons.Filled.Share, contentDescription = status.describe(), tint = color) },
                                label = { Text(if (failing) "Offline" else "Live", color = color) },
                                modifier = Modifier.testTag("liveIndicator"),
                            )
                        }
                        NavigationRailItem(
                            selected = false,
                            onClick = { openHelp(screen.helpPage) },
                            icon = { Icon(Icons.Filled.Info, contentDescription = "Help for this screen") },
                            label = { Text("Help") },
                            modifier = Modifier.testTag("screenHelp"),
                        )
                    }
                    VerticalDivider()
                    when (screen) {
                        Screen.MEET -> MeetScreen(editor, editingMeet, backupStatus, onCheck = { checking = true }, onRecords = { showingRecords = true }, onStandards = { showingStandards = true }) { editingMeet = it }
                        Screen.EVENTS -> EventsScreen(editor, navigator)
                        Screen.SESSIONS -> SessionsScreen(editor, navigator)
                        Screen.RUN -> RunScreen(editor)
                        Screen.SCORES -> ScoresScreen(editor)
                        Screen.ATHLETES -> AthletesScreen(editor, navigator)
                        Screen.TEAMS -> TeamsScreen(editor, navigator)
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
            undoFailure?.let { MessageDialog("Couldn't undo", it) { undoFailure = null } }
            if (checking) dev.onemeet.app.ui.CheckMeetDialog(editor) { checking = false }
            if (showingRecords) dev.onemeet.app.ui.RecordsDialog(editor, csvFiles) { showingRecords = false }
            if (showingStandards) dev.onemeet.app.ui.StandardsDialog(editor, csvFiles) { showingStandards = false }
            if (navigator.paletteOpen) {
                CommandPalette(windowCommands + meetCommands(editor.session, navigator)) { navigator.paletteOpen = false }
            }
        }
    }
}
