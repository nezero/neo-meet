package dev.onemeet.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** The pages of a laid-out report, drawn one at a time (the desktop app draws its PDF). */
interface PagePreview {
    val pageCount: Int

    /** Width ÷ height of the pages. */
    val aspectRatio: Float

    /** Draws page [index] (from 0), or `null` if it can't. May be slow: call it from a coroutine. */
    suspend fun render(index: Int): ImageBitmap?
}

/**
 * Shows a report's pages as they'll print, before printing or saving. [title] names the report, e.g.
 * "Heat Sheet · Session 1"; [saveLabel] is the save button, e.g. "Save as PDF…".
 */
@Composable
fun PrintPreviewDialog(
    title: String,
    preview: PagePreview,
    saveLabel: String,
    onPrint: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    /** A line under the page count, e.g. that a web page has no page breaks. */
    note: String? = null,
) {
    OpenDialogs.Track()
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxSize().padding(24.dp).onPreviewKeyEvent { e ->
                (e.type == KeyEventType.KeyDown && e.key == Key.Escape).also { if (it) onBack() }
            },
            shape = MaterialTheme.shapes.large,
        ) {
            Column(Modifier.fillMaxSize()) {
                val listState = rememberLazyListState()
                val shown by remember { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Preview: $title", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (preview.pageCount == 1) "1 page" else "Page $shown of ${preview.pageCount}",
                            Modifier.testTag("previewPages"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        note?.let { Text(it, Modifier.testTag("previewNote"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onBack, modifier = Modifier.testTag("previewBack")) { Text("Back") }
                        TextButton(onClick = onSave, modifier = Modifier.testTag("previewSave")) { Text(saveLabel) }
                        Button(onClick = onPrint, modifier = Modifier.testTag("previewPrint")) { Text("Print…") }
                    }
                }
                HorizontalDivider()
                LazyColumn(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).testTag("previewPageList"),
                    state = listState,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(preview.pageCount) { index ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 12.dp)) {
                            PreviewPage(preview, index)
                            Text("${index + 1}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item { Spacer(Modifier.padding(8.dp)) }
                }
            }
        }
    }
}

/** One page: white paper the page's shape, the drawing filled in once it's ready. */
@Composable
private fun PreviewPage(preview: PagePreview, index: Int) {
    val image by produceState<ImageBitmap?>(null, preview, index) { value = preview.render(index) }
    Box(
        Modifier.widthIn(max = 820.dp).fillMaxWidth(0.94f).aspectRatio(preview.aspectRatio).background(Color.White).testTag("previewPage ${index + 1}"),
        contentAlignment = Alignment.Center,
    ) {
        image?.let { Image(it, contentDescription = "Page ${index + 1}", Modifier.fillMaxSize()) }
            ?: Text("…", color = Color.Gray)
    }
}

/** What the preview doesn't show for [format]: web pages and spreadsheets have no pages. */
fun previewNote(format: dev.onemeet.app.reports.ReportFormat): String? = when (format) {
    dev.onemeet.app.reports.ReportFormat.PDF -> null
    dev.onemeet.app.reports.ReportFormat.HTML -> "These are the printed pages. The web page has the same headings and tables, without page breaks."
    dev.onemeet.app.reports.ReportFormat.CSV -> "These are the printed pages. The spreadsheet has the same tables, a line per row, without the notes."
}
