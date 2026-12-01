package dev.neomeet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.neomeet.app.MeetSession
import dev.neomeet.core.model.Event
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.formatSeed

@Composable
private fun ScreenTitle(text: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 24.dp, top = 20.dp, end = 24.dp, bottom = 12.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun MeetScreen(session: MeetSession) {
    val meet = session.meet
    Column(Modifier.fillMaxSize()) {
        ScreenTitle(meet.name, "${meet.startDate} – ${meet.endDate}")
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            StatCard("Course", meet.course.name)
            StatCard("Lanes", meet.pool.usableLanes.size.toString())
            StatCard("Teams", session.teams.size.toString())
            StatCard("Athletes", session.athletes.size.toString())
            StatCard("Events", session.events.size.toString())
            StatCard("Entries", session.entries.size.toString())
        }
    }
}

@Composable
private fun StatCard(label: String, value: String) {
    Card {
        Column(Modifier.padding(16.dp).width(110.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(session: MeetSession) {
    var selected by remember { mutableStateOf(session.events.firstOrNull()) }
    var circle by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(380.dp).fillMaxHeight()) {
            items(session.events, key = { it.id.value }) { event ->
                val isSelected = event == selected
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .clickable { selected = event }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("#${event.number}", Modifier.width(44.dp), fontWeight = FontWeight.SemiBold)
                    Text(event.title(session.meet.course), Modifier.weight(1f))
                    Text("${session.entriesFor(event.id).size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        VerticalDivider()
        val event = selected
        if (event == null) {
            Text("No events yet", Modifier.padding(24.dp))
        } else {
            Column(Modifier.fillMaxSize()) {
                ScreenTitle("Event ${event.number}", event.title(session.meet.course))
                Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !circle, onClick = { circle = false }, label = { Text("Standard seeding") })
                    FilterChip(selected = circle, onClick = { circle = true }, label = { Text("Circle seed top 3") })
                }
                HeatSheet(session, event, if (circle) SeedingMethod.Circle(3) else SeedingMethod.Standard)
            }
        }
    }
}

@Composable
private fun HeatSheet(session: MeetSession, event: Event, method: SeedingMethod) {
    val heats = remember(event, method) { session.seed(event.id, method) }
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        heats.forEach { heat ->
            item(key = "h${heat.number}") {
                Spacer(Modifier.height(16.dp))
                Text("Heat ${heat.number} of ${heats.size}", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }
            items(heat.lanes, key = { "h${heat.number}-${it.lane}" }) { (lane, entry) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("$lane", Modifier.width(40.dp), style = mono)
                    Text(session.swimmerName(entry.swimmer), Modifier.weight(1f))
                    Text(session.team(entry.teamId)?.code ?: "", Modifier.width(60.dp))
                    val seedLabel = entry.seedTime.formatSeed() + (entry.seedCourse?.let { " ${it.code}" } ?: "")
                    Text(seedLabel, Modifier.width(100.dp), style = mono)
                }
            }
        }
    }
}

@Composable
fun AthletesScreen(session: MeetSession) {
    var query by remember { mutableStateOf("") }
    val results = remember(query) { session.searchAthletes(query) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Athletes", "${results.size} of ${session.athletes.size}")
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search name or team") },
            singleLine = true,
            modifier = Modifier.padding(horizontal = 24.dp).width(360.dp),
        )
        LazyColumn(Modifier.fillMaxSize().padding(24.dp)) {
            items(results, key = { it.id.value }) { athlete ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(athlete.sortName, Modifier.weight(1f))
                    Text(athlete.gender.code.toString(), Modifier.width(40.dp))
                    Text(session.ageOf(athlete).toString(), Modifier.width(40.dp))
                    Text(session.team(athlete.teamId)?.code ?: "", Modifier.width(60.dp))
                }
            }
        }
    }
}

@Composable
fun TeamsScreen(session: MeetSession) {
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Teams", "${session.teams.size} teams")
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            items(session.teams, key = { it.id.value }) { team ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(team.code, Modifier.width(60.dp), fontWeight = FontWeight.SemiBold)
                    Text(team.name, Modifier.weight(1f))
                    Text(team.lsc ?: "", Modifier.width(60.dp))
                    Text("${session.athletesOf(team.id).size} athletes", Modifier.width(120.dp))
                }
            }
        }
    }
}
