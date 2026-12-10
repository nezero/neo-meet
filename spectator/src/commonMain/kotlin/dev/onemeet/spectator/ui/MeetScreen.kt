package dev.onemeet.spectator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.onemeet.live.LiveEventSummary
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LiveScores
import dev.onemeet.live.LiveStatus
import dev.onemeet.spectator.FollowedSwimmer
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.MeetState
import dev.onemeet.spectator.Swims

/** A meet: its name and how fresh it is, then the Events, Scores and Following tabs. */
@Composable
fun MeetScreen(
    state: MeetState,
    address: MeetAddress,
    tab: MeetTab,
    followed: Set<FollowedSwimmer>,
    onTab: (MeetTab) -> Unit,
    onEvent: (String) -> Unit,
    onToggleFollow: (FollowedSwimmer) -> Unit,
    onLeave: () -> Unit,
    onRefresh: () -> Unit,
) {
    val meet = state.meet
    Column(Modifier.fillMaxSize()) {
        TopBar(meet?.name ?: address.short, meet?.let(::subtitle), onBack = onLeave, backLabel = "All meets") {
            IconButton(onRefresh, Modifier.testTag("refresh")) { Icon(Icons.Filled.Refresh, "Check now") }
        }
        state.problem?.let { Problem(it) }
        if (meet == null) {
            Note(if (state.loading) "Loading…" else "", Modifier.padding(16.dp))
            return@Column
        }
        val tabs = MeetTab.entries.filter { it != MeetTab.SCORES || meet.scored }
        PrimaryTabRow(selectedTabIndex = tabs.indexOf(tab).coerceAtLeast(0)) {
            tabs.forEach { t -> Tab(t == tab, { onTab(t) }, Modifier.testTag("tab ${t.label}"), text = { Text(t.label) }) }
        }
        when (tab) {
            MeetTab.EVENTS -> EventsTab(meet, onEvent)
            MeetTab.SCORES -> ScoresTab(state.scores)
            MeetTab.FOLLOWING -> FollowingTab(state, followed, onEvent, onToggleFollow)
        }
    }
}

private fun subtitle(meet: LiveMeet): String {
    val days = if (meet.startDate == meet.endDate) meet.startDate else "${meet.startDate} – ${meet.endDate}"
    return "$days · ${meet.course} · updated ${meet.published.drop(11).take(5)}"
}

@Composable
internal fun TopBar(title: String, subtitle: String?, onBack: () -> Unit, backLabel: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack, Modifier.testTag("back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, backLabel) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("title"))
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        actions()
    }
}

@Composable
internal fun Problem(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 16.dp, vertical = 8.dp).testTag("problem"),
        color = MaterialTheme.colorScheme.onErrorContainer,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** "Seeded", "Swimming · 2 of 5 heats"… */
fun statusText(event: LiveEventSummary): String = when (event.status) {
    LiveStatus.NOT_SEEDED -> "Not seeded"
    LiveStatus.SEEDED -> "Seeded"
    LiveStatus.SWIMMING -> "Swimming · ${event.heatsSwum} of ${event.heats} heats"
    LiveStatus.DONE -> "Done"
    LiveStatus.OFFICIAL -> "Official"
}

@Composable
private fun EventsTab(meet: LiveMeet, onEvent: (String) -> Unit) {
    val byKey = meet.events.associateBy { it.key }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        meet.now?.let { now ->
            val event = byKey[now.event]
            if (event != null) item(key = "now") {
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp).background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(12.dp))
                        .clickable { onEvent(event.key) }.padding(12.dp).testTag("nowSwimming"),
                ) {
                    Text("Now swimming", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("Event ${event.number} ${event.title}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text(now.heatLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        val listed = mutableSetOf<String>()
        for (session in meet.sessions) {
            val rows = session.events.mapNotNull { byKey[it] }
            listed += rows.map { it.key }
            item(key = "session ${session.number}") {
                SectionTitle(listOfNotNull(session.title, session.day, session.start?.let { "starts $it" }).joinToString(" · "))
            }
            eventRows(rows, meet, onEvent)
        }
        val rest = meet.events.filter { it.key !in listed }
        if (rest.isNotEmpty()) {
            if (meet.sessions.isNotEmpty()) item(key = "other") { SectionTitle("Other events") }
            eventRows(rest, meet, onEvent)
        }
        if (meet.events.isEmpty()) item { Note("No events yet.") }
    }
}

private fun LazyListScope.eventRows(rows: List<LiveEventSummary>, meet: LiveMeet, onEvent: (String) -> Unit) {
    items(rows, key = { "event " + it.key }) { event ->
        val now = meet.now?.event == event.key
        Row(
            Modifier.fillMaxWidth().clickable { onEvent(event.key) }.testTag("event ${event.key}").padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${event.number}", Modifier.width(36.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(event.title + if (event.round != "Timed Finals") " · ${event.round}" else "", style = MaterialTheme.typography.bodyLarge)
                Text(
                    listOfNotNull(statusText(event), event.estimatedStart?.let { "about $it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (now) FontWeight.Bold else null,
                )
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ScoresTab(scores: LiveScores?) {
    if (scores == null) {
        Note("Loading…", Modifier.padding(16.dp))
        return
    }
    var chosen by remember { mutableStateOf(0) }
    val table = scores.tables.getOrNull(chosen) ?: scores.tables.firstOrNull()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { Note(scores.scoring) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                scores.tables.take(4).forEachIndexed { i, t ->
                    FilterChip(i == chosen, { chosen = i }, { Text(t.label) }, Modifier.testTag("scores ${t.label}"))
                }
            }
        }
        if (table == null) {
            item { Note("No scores yet.") }
        } else {
            item { Note("${table.eventsScored} of ${table.events} events scored") }
            items(table.standings, key = { "standing " + it.team }) { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}.testTag("standing ${s.team}"), verticalAlignment = Alignment.CenterVertically) {
                    Text("${s.rank}", Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.weight(1f)) {
                        Text(s.teamName.ifEmpty { s.team }, style = MaterialTheme.typography.bodyLarge)
                        Text(s.team, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(points(s.points), style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider()
            }
        }
    }
}

/** 12 or 12.5 points. */
internal fun points(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

@Composable
private fun FollowingTab(state: MeetState, followed: Set<FollowedSwimmer>, onEvent: (String) -> Unit, onToggle: (FollowedSwimmer) -> Unit) {
    val teams = state.teams
    if (teams == null) {
        Note("Loading…", Modifier.padding(16.dp))
        return
    }
    var search by remember { mutableStateOf("") }
    val mine = Swims.followed(state, followed)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (mine.isEmpty()) {
            item { Note("Follow swimmers to see their heats, lanes and results here. They stay followed at the next meet too.") }
        }
        mine.forEach { f ->
            item(key = "followed ${f.team.code}/${f.athlete.name}") {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("followed ${f.athlete.name}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(f.athlete.name, style = MaterialTheme.typography.titleMedium)
                            Text("${f.athlete.age} · ${f.team.name.ifEmpty { f.team.code }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ onToggle(FollowedSwimmer.of(f.team, f.athlete)) }) { Icon(Icons.Filled.Favorite, "Stop following", tint = MaterialTheme.colorScheme.primary) }
                    }
                    f.swims.forEach { swim ->
                        Row(Modifier.fillMaxWidth().clickable { onEvent(swim.event.key) }.testTag("swim ${f.athlete.name} ${swim.event.key}").padding(vertical = 6.dp)) {
                            Text("${swim.event.number}", Modifier.width(36.dp), color = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(swim.event.title, style = MaterialTheme.typography.bodyMedium)
                                val detail = when {
                                    swim.result != null -> listOfNotNull(swim.result.place?.let { "${ordinal(it)} place" }, swim.result.result.time).joinToString(" · ")
                                    swim.swimmingNow -> "Swimming now · ${swim.heatAndLane}"
                                    swim.heatAndLane != null -> listOfNotNull(swim.heatAndLane, swim.event.estimatedStart?.let { "event about $it" }).joinToString(" · ")
                                    else -> statusText(swim.event)
                                }
                                Text(
                                    detail, style = MaterialTheme.typography.bodySmall,
                                    color = if (swim.swimmingNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (swim.result != null || swim.swimmingNow) FontWeight.Bold else null,
                                )
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            OutlinedTextField(
                search, { search = it },
                Modifier.fillMaxWidth().padding(top = 16.dp).testTag("swimmerSearch"),
                label = { Text("Find a swimmer or team") }, singleLine = true,
            )
        }
        if (search.length >= 2) {
            val found = teams.teams.flatMap { t -> t.swimmers.map { t to it } }
                .filter { (t, a) -> a.name.contains(search, ignoreCase = true) || t.name.contains(search, ignoreCase = true) || t.code.equals(search, ignoreCase = true) }
                .take(50)
            if (found.isEmpty()) item { Note("Nobody by that name in this meet.") }
            items(found, key = { (t, a) -> "found ${t.code}/${a.name}" }) { (team, athlete) ->
                val swimmer = FollowedSwimmer.of(team, athlete)
                val on = swimmer in followed
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(athlete.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${athlete.age} · ${team.name.ifEmpty { team.code }} · ${athlete.events.size} events", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton({ onToggle(swimmer) }, Modifier.testTag("follow ${team.code}/${athlete.name}")) {
                        Icon(if (on) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (on) "Stop following" else "Follow", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

/** 1st, 2nd, 3rd, 11th, 22nd… */
fun ordinal(n: Int): String = "$n" + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}
