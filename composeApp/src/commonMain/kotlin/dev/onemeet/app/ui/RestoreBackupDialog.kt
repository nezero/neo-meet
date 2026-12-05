package dev.onemeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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

/** A backup as listed in [RestoreBackupDialog], e.g. "Today 09:35" with "after change 123 · 1.2 MB". */
data class BackupChoice(val label: String, val detail: String)

/**
 * Lists the open meet's automatic backups, newest first. [onRestore] gets the index of the chosen
 * backup; the caller then asks where to save the restored copy.
 */
@Composable
fun RestoreBackupDialog(
    choices: List<BackupChoice>,
    onRestore: (Int) -> Unit,
    onOpenFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    OpenDialogs.Track()
    var selected by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restore from backup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "One Meet backs up this meet automatically while you work. Restoring saves the backup as a new " +
                        "meet file and opens it; the current meet file isn't changed.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (choices.isEmpty()) {
                    Text("There are no backups of this meet yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 320.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)),
                    ) {
                        itemsIndexed(choices) { index, choice ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (index == selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable { selected = index }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("backup $index"),
                            ) {
                                Text(choice.label, Modifier.weight(1f))
                                Text(choice.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { selected?.let(onRestore) }, enabled = selected != null, modifier = Modifier.testTag("restore")) {
                Text("Restore as new file…")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onOpenFolder) { Text("Open backups folder") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
