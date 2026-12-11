package dev.onemeet.spectator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.onemeet.live.MeetListing
import dev.onemeet.spectator.LiveUnavailable
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.MeetDirectory
import dev.onemeet.spectator.SpectatorStore
import io.ktor.client.HttpClient

/**
 * The start: type or paste a meet's link (or its code), scan its QR code ([onScan], where there's a camera),
 * reopen a recent meet, or pick one live today. [scanProblem] says why the last scan opened nothing.
 */
@Composable
fun FindMeetScreen(
    store: SpectatorStore,
    http: HttpClient,
    defaultServer: String?,
    onOpen: (MeetAddress) -> Unit,
    onScan: (() -> Unit)? = null,
    scanProblem: String? = null,
) {
    var typed by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var today by remember { mutableStateOf<List<MeetListing>?>(null) }
    var todayProblem by remember { mutableStateOf<String?>(null) }
    val recent = remember { store.recent() }

    if (defaultServer != null) {
        LaunchedEffect(defaultServer) {
            try {
                today = MeetDirectory(http, defaultServer).meets()
            } catch (e: LiveUnavailable) {
                todayProblem = e.message
            }
        }
    }

    fun open() {
        val address = MeetAddress.parse(typed, defaultServer)
        if (address == null) {
            problem = if (defaultServer == null) "Type the meet's link, for example live.example.org/meets/K7WQ3P" else "Type the meet's link or its six-letter code"
        } else {
            onOpen(address)
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(Modifier.padding(top = 24.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Live Results", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Follow a swim meet as it happens: heats, results and team scores. The meet's link and QR code are on the heat sheet or the noticeboard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    typed, { typed = it; problem = null },
                    Modifier.fillMaxWidth().testTag("meetAddress"),
                    label = { Text(if (defaultServer == null) "Meet link" else "Meet link or code") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = problem?.let { { Text(it, Modifier.testTag("findProblem")) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { open() }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(::open, Modifier.testTag("openMeet")) { Text("Follow this meet") }
                    if (onScan != null) OutlinedButton(onScan, Modifier.testTag("scanQr")) { Text("Scan QR code") }
                }
                scanProblem?.let { Text(it, Modifier.testTag("scanProblem"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Recent") }
            items(recent, key = { "recent " + it.address.base }) { meet ->
                MeetRow(meet.name, meet.address.short, "recent ${meet.name}") { onOpen(meet.address) }
            }
        }
        if (defaultServer != null) {
            item { SectionTitle("Live today") }
            val listed = today
            when {
                todayProblem != null -> item { Note(todayProblem!!) }
                listed == null -> item { Note("Looking for today's meets…") }
                listed.isEmpty() -> item { Note("No meets are live today.") }
                else -> items(listed, key = { "today " + it.code }) { meet ->
                    val days = if (meet.startDate == meet.endDate) meet.startDate else "${meet.startDate} – ${meet.endDate}"
                    MeetRow(meet.name, days, "today ${meet.name}") { MeetAddress.parse(meet.url)?.let(onOpen) }
                }
            }
        }
    }
}

@Composable
private fun MeetRow(title: String, detail: String, tag: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(tag).padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
