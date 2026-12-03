package dev.neomeet.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import dev.neomeet.app.ui.OpenDialogs
import dev.neomeet.data.ChangeBatch
import dev.neomeet.data.MeetRepository
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

/** "2026-12-12 09:14:02" in this computer's time zone. */
fun historyTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String = timeFormat.withZone(zone).format(Instant.ofEpochMilli(millis))

/**
 * File → Change History: every recorded action, newest first, with what it changed, and "Save a copy as
 * it was after this…", which writes the meet at that moment to a new file ([onRestore]).
 */
@Composable
fun HistoryDialog(repository: MeetRepository, onRestore: (ChangeBatch) -> Unit, onClose: () -> Unit) {
    OpenDialogs.Track()
    val batches = remember(repository.lastBatchId()) { repository.batches().reversed() }
    val describer = remember(repository.lastBatchId()) { dev.neomeet.data.history.ChangeDescriber(repository.changes().map { it.change }) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(batches.firstOrNull()) }
    val shown = batches.filter { query.isBlank() || it.description.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onClose,
        // Two columns don't fit the standard dialog width.
        modifier = Modifier.width(920.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Change history") },
        text = {
            Row {
                Column(Modifier.width(460.dp)) {
                    OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search actions") }, modifier = Modifier.fillMaxWidth().testTag("historySearch"))
                    Text("${batches.size} actions, newest first", Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(Modifier.height(420.dp).fillMaxWidth()) {
                        items(shown, key = { it.id }) { b ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(if (b == selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable { selected = b }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("batch ${b.id}"),
                            ) {
                                Text(b.description)
                                Text(
                                    listOfNotNull(historyTime(b.at), b.origin).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    val b = selected
                    if (b == null) {
                        Text("No actions recorded yet.")
                    } else {
                        Text(b.description, style = MaterialTheme.typography.titleSmall)
                        Text(
                            listOfNotNull(historyTime(b.at), b.origin, "${b.changeCount} change${if (b.changeCount == 1L) "" else "s"}").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        val changes = remember(b.id) { repository.changesOfBatch(b.id) }
                        LazyColumn(Modifier.height(320.dp).testTag("batchChanges")) {
                            items(changes, key = { it.seq }) { c -> Text(describer.describe(c.change), style = MaterialTheme.typography.bodySmall) }
                        }
                        TextButton(onClick = { onRestore(b) }, modifier = Modifier.testTag("restoreHere")) { Text("Save a copy as it was after this…") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/**
 * The history of one record (an athlete with their entries, or one entry): every action that changed it,
 * newest first, with what changed.
 */
@Composable
fun RecordHistoryDialog(repository: MeetRepository, title: String, changes: List<dev.neomeet.data.LoggedChange>, onClose: () -> Unit) {
    OpenDialogs.Track()
    val batches = remember(repository.lastBatchId()) { repository.batches().associateBy { it.id } }
    val describer = remember(repository.lastBatchId()) { dev.neomeet.data.history.ChangeDescriber(repository.changes().map { it.change }) }
    val groups = changes.groupBy { it.batchId }.toList().sortedByDescending { it.first }
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.width(720.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("History of $title") },
        text = {
            if (groups.isEmpty()) {
                Text("No changes recorded.")
            } else {
                LazyColumn(Modifier.height(460.dp).fillMaxWidth().testTag("recordHistory")) {
                    items(groups, key = { it.first }) { (batchId, inBatch) ->
                        val b = batches[batchId]
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("recordBatch $batchId")) {
                            Text(b?.description ?: "Action $batchId", style = MaterialTheme.typography.titleSmall)
                            b?.let {
                                Text(listOfNotNull(historyTime(it.at), it.origin).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inBatch.forEach { c -> Text(describer.describe(c.change), style = MaterialTheme.typography.bodySmall) }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
