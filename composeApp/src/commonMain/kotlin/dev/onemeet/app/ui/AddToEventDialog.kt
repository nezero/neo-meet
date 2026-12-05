package dev.onemeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.EventId
import dev.onemeet.core.time.SwimTime

/**
 * Athletes screen → Add to event…: picks one individual event for [athlete] and a seed time. Says
 * beforehand when the event's seeding will be cleared, and shows the entry warnings.
 */
@Composable
fun AddToEventDialog(editor: MeetEditor, athlete: Athlete, onClose: () -> Unit) {
    val session = editor.session
    var showAll by remember { mutableStateOf(false) }
    var eventId by remember { mutableStateOf<EventId?>(null) }
    var seedText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val entered = session.individualEntriesOf(athlete.id).map { it.eventId }.toSet()
    val events = session.gridEvents(athlete, showAll).filter { it.id !in entered }
    val seed = if (seedText.isBlank()) Result.success(null) else SwimTime.parseSeed(seedText)
    val name = session.nameOf(athlete)

    fun save() {
        val id = eventId ?: run { error = "Choose an event"; return }
        val time = seed.getOrElse { error = "Type a time like 1:05.39, or NT"; return }
        error = editor.enterAthlete(athlete.id, id, time)
        if (error == null) onClose()
    }

    FormDialog("Add $name to an event", onDismiss = onClose, onSave = ::save, error = error, saveLabel = "Add") {
        ChoiceChips("Events", listOf(false, true), showAll, { if (it) "Every event" else "Events they fit" }, { showAll = it })
        if (events.isEmpty()) {
            Text("There are no more events for $name.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().heightIn(max = 260.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp)),
            ) {
                items(events, key = { it.id.value }) { e ->
                    Text(
                        "#${e.number}  ${eventLabel(e, session.meet.course)}",
                        Modifier.fillMaxWidth()
                            .background(if (e.id == eventId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                            .clickable { eventId = e.id; error = null }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("pick event ${e.number}"),
                    )
                }
            }
        }
        FormField("Seed time", seedText, { seedText = it; error = null }, null, ::save, hint = "NT")
        val event = eventId?.let(session::event)
        if (event != null) {
            Column {
                val time = seed.getOrNull()
                val warnings = if (seed.isFailure) emptyList() else session.gridWarnings(athlete.id, event.id, time, (entered + event.id).toList())
                val seeding = when {
                    session.hasSwum(event.id) ->
                        "Event ${event.number} has already been swum, so its heats stay. Put $name in an empty lane on its Heat sheet."
                    session.isSeeded(event.id) ->
                        "Event ${event.number} is seeded. Adding $name clears its seeding, so seed it again."
                    else -> null
                }
                (warnings + listOfNotNull(seeding)).forEach {
                    Text(it, Modifier.testTag("addWarning"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}
