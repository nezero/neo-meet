package dev.neomeet.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.neomeet.app.edit.EventImportPlan
import dev.neomeet.app.edit.ImportPlan
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Round

/** Shows what importing an entry file will change, before anything is saved. */
@Composable
fun ImportDialog(plan: ImportPlan, onImport: () -> Unit, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import entries from ${plan.source}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val lines = buildList {
                    if (plan.newTeams.isNotEmpty()) add("New teams: " + plan.newTeams.joinToString(", ") { "${it.code} (${it.name})" })
                    add("New swimmers: ${plan.newAthletes.size}" + if (plan.knownAthletes > 0) " (${plan.knownAthletes} already in the meet)" else "")
                    add("New entries: ${plan.newEntries.size}")
                    if (plan.changedEntries.isNotEmpty()) add("Entries updated (seed time, course or relay swimmers): ${plan.changedEntries.size}")
                    if (plan.unchangedEntries > 0) add("Entries already in the meet as in the file: ${plan.unchangedEntries}")
                }
                Text(lines.joinToString("\n"), Modifier.testTag("importSummary"))
                if (plan.isEmpty) Text("There's nothing new to import.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (plan.skipped.isNotEmpty()) {
                    Text("Not imported (${plan.skipped.size}):", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                    Text(
                        plan.skipped.joinToString("\n"),
                        Modifier.fillMaxWidth().heightIn(max = 220.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                            .verticalScroll(rememberScrollState()).padding(8.dp).testTag("importSkipped"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Add any missing events in the meet first, then import the file again: entries already imported are just updated.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { Button(onClick = onImport, enabled = !plan.isEmpty, modifier = Modifier.testTag("import")) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows the events an event schedule file will add, before anything is saved. */
@Composable
fun EventImportDialog(plan: EventImportPlan, course: Course, onImport: () -> Unit, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import events from ${plan.source}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (plan.isEmpty) {
                    Text("There are no new events to import.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("New events: ${plan.newEvents.size}", Modifier.testTag("importSummary"))
                    ScrollingText(plan.newEvents.joinToString("\n") { e -> "#${e.number}  ${e.title(course)}" + if (e.round == Round.TIMED_FINAL) "" else " (${e.round.label})" }, "importEvents")
                }
                plan.notes.forEach { Text(it, Modifier.testTag("importNote"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
                if (plan.skipped.isNotEmpty()) {
                    Text("Not imported (${plan.skipped.size}):", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                    ScrollingText(plan.skipped.joinToString("\n"), "importSkipped")
                }
            }
        },
        confirmButton = { Button(onClick = onImport, enabled = !plan.isEmpty, modifier = Modifier.testTag("import")) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ScrollingText(text: String, tag: String) {
    Text(
        text,
        Modifier.fillMaxWidth().heightIn(max = 220.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
            .verticalScroll(rememberScrollState()).padding(8.dp).testTag(tag),
        style = MaterialTheme.typography.bodySmall,
    )
}
