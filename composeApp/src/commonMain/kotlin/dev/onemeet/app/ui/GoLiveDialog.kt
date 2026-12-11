package dev.onemeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.onemeet.app.live.LiveDestination
import dev.onemeet.app.live.LiveSettings
import dev.onemeet.app.live.LiveSettingsForm
import dev.onemeet.app.live.LiveState
import dev.onemeet.app.live.PublishStatus
import dev.onemeet.app.live.describe

/**
 * File → Go Live…: publish the meet's heats, results and scores as it runs, to phones on this computer's
 * network, into a folder or to a results server. While the meet is [live] it shows where to find it and how it's going instead.
 * [onStart] returns why it couldn't start (e.g. the port is in use), or `null`.
 */
@Composable
fun GoLiveDialog(
    settings: LiveSettings,
    live: LiveState?,
    onChooseFolder: () -> String?,
    onStart: (LiveSettings) -> String?,
    onStop: () -> Unit,
    onClose: () -> Unit,
    /** Gives a meet on a results server a new address; returns why it couldn't, or `null`. */
    onNewAddress: () -> String? = { null },
    /** The QR code of an address, for phones to scan (the desktop's `qrCodeOf`); `null` shows none. */
    qrCode: (String) -> QrMatrix? = { null },
) {
    if (live != null) LiveNowDialog(live, onStop, onClose, onNewAddress, qrCode) else GoLiveForm(settings, onChooseFolder, onStart, onClose)
}

@Composable
private fun GoLiveForm(settings: LiveSettings, onChooseFolder: () -> String?, onStart: (LiveSettings) -> String?, onClose: () -> Unit) {
    var form by remember { mutableStateOf(LiveSettingsForm.of(settings)) }
    var errors by remember { mutableStateOf(emptyMap<String, String>()) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun start() {
        val (valid, found) = form.validate()
        errors = found
        problem = valid?.let(onStart)
    }

    FormDialog("Go live", onClose, ::start, problem, saveLabel = "Go live") {
        Hint("Spectators see the heats, results and team scores on their phones as the meet runs. Only what a heat sheet or results sheet shows is published: never birth dates or contact details.")
        ChoiceChips("Publish to", LiveDestination.entries, form.destination, { it.label }, { form = form.copy(destination = it); errors = emptyMap(); problem = null })
        when (form.destination) {
            LiveDestination.NETWORK -> {
                FormField(LiveSettingsForm.PORT_FIELD, form.port, { form = form.copy(port = it); errors = emptyMap() }, errors[LiveSettingsForm.PORT_FIELD], ::start)
                Hint("Phones on the same network (the pool's Wi-Fi) open the address shown once you go live. No internet is needed. Your computer may ask whether One Meet can accept connections: allow it.")
            }
            LiveDestination.FOLDER -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(form.folder ?: "No folder chosen", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("liveFolder"))
                OutlinedButton(onClick = { onChooseFolder()?.let { form = form.copy(folder = it); errors = emptyMap() } }, Modifier.testTag("chooseLiveFolder")) {
                    Text(if (form.folder == null) "Choose folder…" else "Change folder…")
                }
                errors[LiveSettingsForm.FOLDER_FIELD]?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Hint("The results page (index.html) and its data files go into this folder, for example a folder a web host serves or one that's shared or synced.")
            }
            LiveDestination.INTERNET -> {
                FormField(LiveSettingsForm.SERVER_FIELD, form.server, { form = form.copy(server = it); errors = emptyMap(); problem = null }, errors[LiveSettingsForm.SERVER_FIELD], ::start, hint = "https://live.example.org")
                FormField(LiveSettingsForm.KEY_FIELD, form.accessKey, { form = form.copy(accessKey = it); problem = null }, null, ::start, hint = "Only if the server asks for one")
                Hint("A One Meet results server gives the meet an address anyone can open, on any network. The meet file keeps its address each time it goes live from this computer.")
            }
        }
        ChoiceChips("DQ reasons", listOf(false, true), form.dqReasons, { if (it) "Shown" else "Hidden" }, { form = form.copy(dqReasons = it) })
        Hint(if (form.dqReasons) "Disqualified swims show the rule and reason, as on printed results." else "Disqualified swims show only DQ.")
    }
}

@Composable
private fun LiveNowDialog(live: LiveState, onStop: () -> Unit, onClose: () -> Unit, onNewAddress: () -> String?, qrCode: (String) -> QrMatrix?) {
    OpenDialogs.Track()
    var confirmingNew by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Live results") },
        text = {
            Column(
                Modifier.onPreviewKeyEvent { e -> (e.type == KeyEventType.KeyDown && e.key == Key.Escape).also { if (it) onClose() } },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val failing = live.status is PublishStatus.Failing
                Text(
                    live.status.describe(),
                    Modifier.testTag("liveStatus"),
                    color = if (failing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                // A meet going to several copies of a results server (one per hosting provider): how each is doing.
                live.servers.forEach { (host, status) ->
                    Text(
                        "$host: ${status.describe()}",
                        Modifier.testTag("liveServer $host"),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status is PublishStatus.Failing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when (live.settings.destination) {
                    LiveDestination.NETWORK -> {
                        Text("Open on a phone on the same network, or scan the code:", style = MaterialTheme.typography.titleSmall)
                        Addresses(live.where, qrCode)
                        if (live.where.isEmpty()) Text("This computer isn't on a network.", color = MaterialTheme.colorScheme.error)
                        Hint("If a phone can't open it, check it's on the same Wi-Fi, and that this computer's firewall lets One Meet accept connections.")
                    }
                    LiveDestination.FOLDER -> {
                        Text("Publishing into:", style = MaterialTheme.typography.titleSmall)
                        SelectionContainer { Text(live.where.joinToString("\n"), Modifier.testTag("liveAddress")) }
                    }
                    LiveDestination.INTERNET -> {
                        Text("Share this address, or let people scan the code:", style = MaterialTheme.typography.titleSmall)
                        Addresses(live.where, qrCode)
                        Hint("Anyone can open it on any phone or computer, in the browser or the Live Results app. It stays the same each time this meet file goes live from this computer.")
                        OutlinedButton(onClick = { confirmingNew = true }, Modifier.testTag("newLiveAddress")) { Text("New address…") }
                        problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("formError")) }
                    }
                }
                Hint("Every change is sent within a few seconds. Publishing stops when the meet is closed or One Meet quits." + if (live.settings.dqReasons) " DQ reasons are shown." else " DQ reasons are hidden.")
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.testTag("closeLive")) { Text("Close") } },
        dismissButton = {
            Row { TextButton(onClick = onStop, modifier = Modifier.testTag("stopLive")) { Text("Stop publishing", color = MaterialTheme.colorScheme.error) } }
        },
    )
    if (confirmingNew) {
        ConfirmDialog(
            "Give the meet a new address?",
            "The meet gets a new address on the results server, and the old one stops updating. Use it if the server no longer has the meet, or the address was shared with people who shouldn't have it.",
            "New address",
            onConfirm = { confirmingNew = false; problem = onNewAddress() },
            onDismiss = { confirmingNew = false },
        )
    }
}

/**
 * The meet's addresses, with a QR code to scan beside them. A computer on two networks (Wi-Fi and a cable)
 * has two addresses: chips pick the one the code shows.
 */
@Composable
private fun Addresses(where: List<String>, qrCode: (String) -> QrMatrix?) {
    var shown by remember(where) { mutableStateOf(where.firstOrNull()) }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectionContainer {
                Column { where.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("liveAddress")) } }
            }
            if (where.size > 1) ChoiceChips("QR code for", where, shown, { it.substringAfter("://").removeSuffix("/") }, { shown = it })
        }
        val address = shown
        val matrix = address?.let { remember(it) { qrCode(it) } }
        if (address != null && matrix != null) QrCode(matrix, address, Modifier.testTag("liveQrCode"))
    }
}
