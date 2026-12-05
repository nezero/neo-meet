package dev.onemeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

/**
 * How many dialogs are open. While one is, the window's Undo/Redo menu items are disabled so a
 * shortcut can't change the meet underneath a half-filled form.
 */
object OpenDialogs {
    var count by mutableStateOf(0)
        private set

    val any: Boolean get() = count > 0

    /** Call at the top of every dialog. */
    @Composable
    fun Track() {
        DisposableEffect(Unit) {
            count++
            onDispose { count-- }
        }
    }
}

/**
 * A dialog holding an editing form. Pressing Enter in a text field saves; Escape or Cancel closes
 * without saving. [error] is shown above the buttons, and the dialog stays open so it can be fixed.
 */
@Composable
fun FormDialog(
    title: String,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    error: String? = null,
    saveLabel: String = "Save",
    content: @Composable () -> Unit,
) {
    OpenDialogs.Track()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier
                    .onPreviewKeyEvent { event ->
                        (event.type == KeyEventType.KeyDown && event.key == Key.Escape).also { if (it) onDismiss() }
                    }
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content()
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("formError"))
                }
            }
        },
        confirmButton = { TextButton(onClick = onSave, modifier = Modifier.testTag("save")) { Text(saveLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Single-line text field with its validation message underneath. Enter runs [onSubmit]. */
@Composable
fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    hint: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = hint?.let { { Text(it) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = modifier.testTag(label),
    )
}

/**
 * A date box: typed in this computer's date style ([dev.onemeet.app.DateSetting]), or chosen from a calendar
 * with the button at its end. The placeholder shows the style (e.g. MM/DD/YYYY) unless [hint] says otherwise.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    hint: String? = null,
) {
    val style = dev.onemeet.app.DateSetting.style
    var picking by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(hint ?: style.pattern) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        trailingIcon = {
            androidx.compose.material3.IconButton(onClick = { picking = true }, modifier = Modifier.testTag("pick $label")) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.DateRange, contentDescription = "Choose a date")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = modifier.testTag(label),
    )
    if (picking) {
        // The picker works in UTC milliseconds at midnight.
        val state = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = style.parse(value)?.let { it.toEpochDays().toLong() * MILLIS_PER_DAY })
        fun choose() {
            state.selectedDateMillis?.let { onValueChange(style.format(kotlinx.datetime.LocalDate.fromEpochDays(it / MILLIS_PER_DAY))) }
            picking = false
        }
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = ::choose, modifier = Modifier.testTag("pickDate")) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            androidx.compose.material3.DatePicker(
                state,
                Modifier.onPreviewKeyEvent { e -> (e.type == KeyEventType.KeyDown && e.key == Key.Escape).also { if (it) picking = false } }.testTag("datePicker"),
            )
        }
    }
}

private const val MILLIS_PER_DAY = 86_400_000L

/** A labelled row of chips; exactly one can be selected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    error: String? = null,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(optionLabel(option)) },
                    modifier = Modifier.testTag("$label=${optionLabel(option)}"),
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** A labelled row of chips; any number can be selected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> MultiChoiceChips(
    label: String,
    options: List<T>,
    selected: Set<T>,
    optionLabel: (T) -> String,
    onChange: (Set<T>) -> Unit,
    error: String? = null,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { option ->
                FilterChip(
                    selected = option in selected,
                    onClick = { onChange(if (option in selected) selected - option else selected + option) },
                    label = { Text(optionLabel(option)) },
                    modifier = Modifier.testTag("$label=${optionLabel(option)}"),
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

/** Type to filter, then click a row. For lists too long for chips (teams, athletes). */
@Composable
fun <T> SearchPicker(
    label: String,
    items: List<T>,
    selected: T?,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit,
    error: String? = null,
    itemDetail: (T) -> String = { "" },
    emptyText: String = "No matches",
    /** Shown under the field when nothing is selected (or when picking adds to a list). */
    noSelectionText: String = "Nothing selected",
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(items, query) { items.filter { itemLabel(it).contains(query.trim(), ignoreCase = true) || itemDetail(it).contains(query.trim(), ignoreCase = true) } }
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) } // show the best matches, not the old scroll position
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(label) },
            placeholder = { Text("Type to search") },
            supportingText = { Text(error ?: selected?.let { "Selected: ${itemLabel(it)}" } ?: noSelectionText) },
            isError = error != null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag(label),
        )
        val shape = RoundedCornerShape(4.dp)
        LazyColumn(Modifier.fillMaxWidth().height(160.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape), state = listState) {
            items(shown) { item ->
                val isSelected = item == selected
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable { onSelect(item) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(itemLabel(item), Modifier.weight(1f))
                    Text(itemDetail(item), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (shown.isEmpty()) item { Text(emptyText, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Asks before a destructive action. */
@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm")) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows a message with an OK button, e.g. why something couldn't be deleted. */
@Composable
fun MessageDialog(title: String, message: String, onDismiss: () -> Unit) {
    OpenDialogs.Track()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/** Two fields side by side. */
@Composable
fun FieldRow(content: @Composable (Modifier) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { content(Modifier.weight(1f)) }
}
