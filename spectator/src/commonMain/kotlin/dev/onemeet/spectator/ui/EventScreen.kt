package dev.onemeet.spectator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.onemeet.live.LiveSwimmer
import dev.onemeet.spectator.FollowedSwimmer
import dev.onemeet.spectator.MeetState

/** One event round: its results (places and times), then each heat with its lanes. */
@Composable
fun EventScreen(state: MeetState, key: String, followed: Set<FollowedSwimmer>, onBack: () -> Unit) {
    val summary = state.meet?.events?.firstOrNull { it.key == key }
    val event = state.event(key)
    val now = state.meet?.now
    fun isFollowed(s: LiveSwimmer) = followed.any { it.team == s.team && (it.name == s.name || it.name in s.legs) }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            summary?.let { "Event ${it.number} ${it.title}" } ?: "Event",
            summary?.let { listOfNotNull(it.round, statusText(it), it.estimatedStart?.let { s -> "about $s" }).joinToString(" · ") },
            onBack = onBack, backLabel = "Events",
        )
        state.problem?.let { Problem(it) }
        if (summary == null) {
            Note("This event isn't in the meet any more.", Modifier.padding(16.dp))
            return@Column
        }
        if (event == null) {
            Note("Loading…", Modifier.padding(16.dp))
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (event.records.isNotEmpty()) item(key = "records") { Note(event.records.joinToString("\n")) }
            val hasResults = event.results.any { it.results.isNotEmpty() }
            if (hasResults) {
                item(key = "results") { SectionTitle(if (event.official) "Results" else "Results (unofficial)") }
                event.results.forEachIndexed { g, group ->
                    if (group.results.isEmpty()) return@forEachIndexed
                    group.label?.let { label -> item(key = "group $g") { Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge) } }
                    group.results.forEachIndexed { i, r ->
                        item(key = "result $g $i") {
                            val mine = isFollowed(r.swimmer)
                            Column(Modifier.fillMaxWidth().highlight(mine).padding(vertical = 8.dp).semantics(mergeDescendants = true) {}.testTag("result ${r.swimmer.name}")) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(r.place?.toString() ?: "", Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium)
                                    SwimmerText(r.swimmer, Modifier.weight(1f))
                                    Text(r.result.time, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                                }
                                val extra = listOfNotNull(
                                    r.dqReason,
                                    r.records.joinToString(", ").ifEmpty { null },
                                    r.standard?.let { "Achieved $it" },
                                    r.splits.joinToString(", ").ifEmpty { null }?.let { "Splits $it" },
                                    r.points?.let { "${points(it)} points" },
                                )
                                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), Modifier.padding(start = 32.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
            event.heats.forEach { heat ->
                val swimming = now != null && now.event == key && now.heat == heat.number
                item(key = "heat ${heat.number}") {
                    SectionTitle(heat.label + if (swimming) " · swimming now" else "", Modifier.testTag("heat ${heat.number}"))
                }
                heat.lanes.forEach { lane ->
                    item(key = "lane ${heat.number} ${lane.lane}") {
                        val mine = isFollowed(lane.swimmer)
                        Row(Modifier.fillMaxWidth().highlight(mine).padding(vertical = 8.dp).semantics(mergeDescendants = true) {}.testTag("lane ${heat.number} ${lane.lane}"), verticalAlignment = Alignment.CenterVertically) {
                            Text("${lane.lane}", Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            SwimmerText(lane.swimmer, Modifier.weight(1f))
                            Text(
                                lane.result?.time ?: lane.swimmer.seed,
                                style = if (lane.result != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                color = if (lane.result != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
            if (event.heats.isEmpty() && !hasResults) item { Note("Not seeded yet.") }
            if (event.notInAHeat.isNotEmpty()) {
                item(key = "waiting") { SectionTitle("Not in a heat yet") }
                item(key = "waiting list") { Note(event.notInAHeat.joinToString("\n") { "${it.name} · ${it.team} · ${it.seed}" }) }
            }
        }
    }
}

@Composable
private fun SwimmerText(s: LiveSwimmer, modifier: Modifier) {
    Column(modifier) {
        Text(s.name + (s.age?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.bodyLarge)
        val detail = listOfNotNull(s.teamName.ifEmpty { s.team }, if (s.exhibition) "exhibition" else null, s.legs.joinToString(", ").ifEmpty { null })
        Text(detail.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Modifier.highlight(on: Boolean): Modifier =
    if (on) background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 4.dp) else this
