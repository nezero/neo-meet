package dev.onemeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.onemeet.app.MeetSession
import dev.onemeet.app.reports.ReportKind
import dev.onemeet.app.reports.ReportRequest
import dev.onemeet.core.model.Session

/**
 * Chooses a report, for the whole meet, one session or one event (reports made event by event), then
 * prints it ([onPrint]) or saves it as a PDF, web page or CSV ([onSave]). Both close the dialog.
 */
@Composable
fun PrintDialog(
    session: MeetSession,
    onPrint: (ReportRequest) -> Unit,
    onSave: (ReportRequest, dev.onemeet.app.reports.ReportFormat) -> Unit,
    onDismiss: () -> Unit,
    /** What to start with, e.g. the results of one event from the Run screen. */
    initial: ReportRequest? = null,
    initialFormat: dev.onemeet.app.reports.ReportFormat = dev.onemeet.app.reports.ReportFormat.PDF,
    /** Shows the pages before printing or saving; `null` hides Preview. */
    onPreview: ((ReportRequest, dev.onemeet.app.reports.ReportFormat) -> Unit)? = null,
) {
    OpenDialogs.Track()
    var kind by remember { mutableStateOf(initial?.kind ?: ReportKind.HEAT_SHEET) }
    // Which events: the whole meet (null), a session, or one event (by number).
    var scope by remember {
        mutableStateOf<PrintScope>(
            initial?.eventNumber?.let { PrintScope.OneEvent } ?: initial?.sessionId?.let(session::session)?.let { PrintScope.OfSession(it) } ?: PrintScope.WholeMeet,
        )
    }
    var eventText by remember { mutableStateOf(initial?.eventNumber?.toString().orEmpty()) }
    var circle by remember { mutableStateOf(false) }
    var places by remember { mutableStateOf<Int?>(8) }
    var highPointPlaces by remember { mutableStateOf<Int?>(3) }
    var format by remember { mutableStateOf(initialFormat) }
    val eventNumber = eventText.trim().toIntOrNull()
    val eventProblem = when {
        scope != PrintScope.OneEvent || !kind.perEvent -> null
        eventNumber == null -> "Type an event number"
        session.events.none { it.number == eventNumber } -> "There's no event $eventNumber"
        else -> null
    }
    fun request() = ReportRequest(
        kind, (scope as? PrintScope.OfSession)?.session?.id, circle && kind == ReportKind.HEAT_SHEET, places, highPointPlaces,
        eventNumber = eventNumber.takeIf { scope == PrintScope.OneEvent && kind.perEvent },
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Print or save") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChoiceChips("Report", ReportKind.entries, kind, { it.title }, { kind = it })
                if (kind.perEvent) {
                    val scopes = listOf(PrintScope.WholeMeet) + session.sessions.map { PrintScope.OfSession(it) } + PrintScope.OneEvent
                    ChoiceChips("Events", scopes, scope, { it.label }, { scope = it })
                    if (scope == PrintScope.OneEvent) {
                        val title = eventNumber?.let { n -> session.events.filter { it.number == n }.minByOrNull { it.round }?.title(session.meet.course) }
                        FormField("Event number", eventText, { eventText = it.filter(Char::isDigit) }, eventProblem, {}, Modifier.width(200.dp), hint = "e.g. 12")
                        title?.let { Text(it, Modifier.testTag("printEventTitle"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                if (kind == ReportKind.AWARD_LABELS) {
                    ChoiceChips("Labels for", listOf<Int?>(3, 6, 8, null), places, { it?.let { n -> "Places 1–$n" } ?: "Every place" }, { places = it })
                }
                if (kind == ReportKind.HIGH_POINT_LABELS) {
                    ChoiceChips("Labels for", listOf<Int?>(1, 3, 5, null), highPointPlaces, { it?.let { n -> if (n == 1) "The winner" else "The top $n" } ?: "Everyone who scored" }, { highPointPlaces = it })
                }
                if (kind == ReportKind.HEAT_SHEET) {
                    ChoiceChips("Seeding", listOf(false, true), circle, { if (it) "Circle seed fastest 3 heats" else "Standard" }, { circle = it })
                }
                Text(
                    when (kind) {
                        ReportKind.HEAT_SHEET -> "Heats and lanes for every event, in swimming order. Seeded the same way as the heat sheet on the Events screen."
                        ReportKind.PSYCH_SHEET -> "Every event's entries ranked by seed time, fastest first. Times from other courses are converted for ranking."
                        ReportKind.RESULTS -> "Places and times of every event that has results, with DQ reasons."
                        ReportKind.LANE_TIMER_SHEETS -> "A page for each lane listing every heat swum in it, with space for three watch times. Only seeded events are included."
                        ReportKind.RESULTS_BY_TEAM -> "A page per team: each swimmer's times, places and points, then the relays, with records broken and standards achieved. Always the whole meet."
                        ReportKind.STANDARDS_ACHIEVED -> "By team, every swimmer who achieved a time standard, with each swim and the hardest standard it made. Always the whole meet."
                        ReportKind.TEAM_SCORES -> "Team standings for all events, then by gender and by age group; with three or more teams, also each pair head to head. Always the whole meet."
                        ReportKind.HIGH_POINT -> "The swimmers with the most points in each gender and age group, with their places. Always the whole meet."
                        ReportKind.HIGH_POINT_LABELS -> "A label for each of the top high-point swimmers in each gender and age group (ties included), on the same label sheets as award labels. Always the whole meet."
                        ReportKind.ENTRIES_BY_TEAM -> "A page per team: each swimmer's events with seed times (and heat and lane once seeded), then the relays. For coaches to check."
                        ReportKind.INVOICES -> "A page per team with its entry fees and total, using the fees in meet setup."
                        ReportKind.AWARD_LABELS -> "A label for each placed swimmer: place, name, team, event, time and meet. Printed on sheets of 3 × 10 labels (Avery 5160) on Letter paper, or 3 × 7 (Avery L7160) on A4."
                    },
                )
                ChoiceChips("Save as", dev.onemeet.app.reports.ReportFormat.entries, format, { it.label }, { format = it })
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onPreview?.let { preview ->
                    TextButton(onClick = { preview(request(), format) }, enabled = eventProblem == null, modifier = Modifier.testTag("preview")) { Text("Preview…") }
                }
                TextButton(onClick = { onSave(request(), format) }, enabled = eventProblem == null, modifier = Modifier.testTag("saveReport")) {
                    Text(saveLabel(format))
                }
                Button(onClick = { onPrint(request()) }, enabled = eventProblem == null, modifier = Modifier.testTag("print")) { Text("Print…") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Which events a per-event report covers. */
sealed interface PrintScope {
    val label: String

    data object WholeMeet : PrintScope { override val label = "Whole meet" }

    data class OfSession(val session: Session) : PrintScope { override val label = "Session ${session.number}" }

    data object OneEvent : PrintScope { override val label = "One event" }
}

/** Opens Print or save from a screen with a report already chosen; `null` where printing isn't available (tests). */
val LocalPrint = androidx.compose.runtime.staticCompositionLocalOf<((ReportRequest) -> Unit)?> { null }

/** "Save as PDF…", "Save as web page…", "Save as spreadsheet…". */
fun saveLabel(format: dev.onemeet.app.reports.ReportFormat): String =
    if (format == dev.onemeet.app.reports.ReportFormat.PDF) "Save as PDF…" else "Save as ${format.label.lowercase().substringBefore(" (")}…"
