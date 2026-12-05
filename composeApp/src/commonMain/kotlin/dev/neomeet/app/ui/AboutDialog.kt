package dev.neomeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/** The version and the details support needs, which [AboutDialog] shows and can copy. */
data class AboutInfo(val version: String, val details: List<Pair<String, String>>) {
    /** Plain text to paste into an email or bug report. */
    fun asText(): String = (listOf("One Meet $version") + details.map { (k, v) -> "$k: $v" }).joinToString("\n")
}

/** Help → About One Meet: the version, and "Copy details" for support. */
@Composable
fun AboutDialog(info: AboutInfo, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("One Meet") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Version ${info.version}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("aboutVersion"))
                Text("A swim meet manager that works offline on Windows, macOS and Linux.")
                Text(
                    info.details.joinToString("\n") { (k, v) -> "$k: $v" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("aboutDetails"),
                )
                if (copied) Text("Copied. Paste the details into your email or report.", color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        dismissButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(info.asText())); copied = true }, modifier = Modifier.testTag("copyDetails")) {
                Text("Copy details")
            }
        },
    )
}
