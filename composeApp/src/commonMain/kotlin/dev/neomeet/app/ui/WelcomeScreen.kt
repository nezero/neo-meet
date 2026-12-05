package dev.neomeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A recently opened meet, as shown on the welcome screen. */
data class RecentMeet(val name: String, val location: String)

/** Shown when no meet is open. */
@Composable
fun WelcomeScreen(
    recent: List<RecentMeet>,
    onNew: () -> Unit,
    onNewSample: () -> Unit,
    onOpen: () -> Unit,
    onOpenRecent: (Int) -> Unit,
    onOpenGuide: () -> Unit,
) {
    NeoMeetTheme {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(Modifier.width(480.dp).padding(24.dp)) {
                    Text("One Meet", style = MaterialTheme.typography.displaySmall)
                    Text(
                        "Each meet is saved as one .neomeet file. Changes are saved as you go.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onNew) { Text("New meet…") }
                        OutlinedButton(onClick = onOpen) { Text("Open meet…") }
                    }
                    TextButton(onClick = onNewSample) { Text("Try One Meet with sample data…") }
                    TextButton(onClick = onOpenGuide) { Text("New to One Meet? Open the user guide (F1)") }
                    if (recent.isNotEmpty()) {
                        Spacer(Modifier.height(32.dp))
                        Text("Recent meets", style = MaterialTheme.typography.titleMedium)
                        recent.forEachIndexed { index, meet ->
                            TextButton(onClick = { onOpenRecent(index) }) {
                                Column {
                                    Text(meet.name)
                                    Text(
                                        meet.location,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
