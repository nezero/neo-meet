package dev.neomeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.neomeet.app.MeetSession
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.scoring.ScoreFilter

/** "45", "12.5": points without a needless ".0". */
fun formatPoints(points: Double): String = if (points % 1.0 == 0.0) points.toLong().toString() else points.toString().trimEnd('0')

/** Groups of events a team score can be shown for: everything, each gender, each age group. */
fun scoreFilters(session: MeetSession): List<Pair<String, ScoreFilter>> {
    // A combined event counts as each of its result groups.
    val kinds = session.events.flatMap { e -> e.resultGroups.map { it.gender to it.ageGroup }.ifEmpty { listOf(e.gender to e.ageGroup) } }
    val genders = kinds.map { it.first }.distinct().sortedBy { it.ordinal }.map { g ->
        val youth = kinds.filter { it.first == g }.all { it.second.isYouth }
        val label = when (g) {
            EventGender.FEMALE -> if (youth) "Girls" else "Women"
            EventGender.MALE -> if (youth) "Boys" else "Men"
            EventGender.MIXED -> "Mixed"
        }
        label to ScoreFilter(gender = g)
    }
    val ages = kinds.map { it.second }.distinct().sortedBy { it.minAge ?: 0 }
        .map { (if (it.isOpen) "Open" else it.label) to ScoreFilter(ageGroup = it) }
    return listOf("All events" to ScoreFilter()) + (if (genders.size > 1) genders else emptyList()) + (if (ages.size > 1) ages else emptyList())
}

/** Team standings, updated as results come in. */
@Composable
fun ScoresScreen(editor: MeetEditor) {
    val session = editor.session
    val filters = scoreFilters(session)
    var chosen by remember { mutableStateOf("All events") }
    var highPoint by remember { mutableStateOf(false) }
    val filter = filters.firstOrNull { it.first == chosen }?.second ?: ScoreFilter()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (highPoint) "High-point awards" else "Team scores", style = MaterialTheme.typography.headlineSmall)
        val rules = session.meet.scoring.rules
        if (rules == null) {
            Text("This meet has no team scoring. Choose a scoring in meet setup (Meet → Edit meet) to see team scores and high-point awards.")
            return@Column
        }
        ChoiceChips("Show", listOf(false, true), highPoint, { if (it) "High-point swimmers" else "Teams" }, { highPoint = it })
        if (highPoint) {
            HighPointStandings(session)
            return@Column
        }
        val counted = session.events.filter(filter::includes)
        val withResults = counted.count { session.resultsFor(it.id).isNotEmpty() }
        Text("${session.meet.scoring.label}. Scored so far: $withResults of ${counted.size} events.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips("Events", filters.map { it.first }, chosen, { it }, { chosen = it })
        val standings = session.teamStandings(filter)
        Column(Modifier.padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("Place", Modifier.width(64.dp), fontWeight = FontWeight.SemiBold)
                Text("Team", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Scoring swims", Modifier.width(130.dp), fontWeight = FontWeight.SemiBold)
                Text("Points", Modifier.width(90.dp), fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider()
            standings.forEach { s ->
                val team = session.team(s.teamId)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("score ${team?.code}")) {
                    Text("${s.rank}", Modifier.width(64.dp))
                    Text(team?.let { "${it.code}  ${it.name}" } ?: s.teamId.value, Modifier.weight(1f))
                    Text("${s.scoringSwims}", Modifier.width(130.dp))
                    Text(formatPoints(s.points), Modifier.width(90.dp).testTag("points ${team?.code}"), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** "1st ×2, 3rd": a swimmer's scoring places, from [dev.neomeet.core.scoring.HighPointStanding.places]. */
fun placesSummary(places: List<Int>): String = places.withIndex().filter { it.value > 0 }
    .joinToString(", ") { (i, n) -> dev.neomeet.app.reports.Reports.ordinal(i + 1) + if (n > 1) " ×$n" else "" }

/** Each age group's high-point swimmers, under the meet's scoring. */
@Composable
private fun HighPointStandings(session: MeetSession) {
    Text(
        "Each swimmer's points from individual events, in their age group. Ties go to the swimmer with more first places, then more seconds, and so on.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val categories = session.highPoint()
    if (categories.isEmpty()) {
        Text("No swimmer has scored yet.", Modifier.testTag("noHighPoint"))
        return
    }
    categories.forEach { (category, standings) ->
        Text(category.label, Modifier.padding(top = 8.dp).testTag("highPoint ${category.label}"), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text("Place", Modifier.width(64.dp), fontWeight = FontWeight.SemiBold)
            Text("Swimmer", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text("Team", Modifier.width(80.dp), fontWeight = FontWeight.SemiBold)
            Text("Places", Modifier.width(200.dp), fontWeight = FontWeight.SemiBold)
            Text("Points", Modifier.width(90.dp), fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider()
        standings.forEach { s ->
            val athlete = session.athlete(s.athleteId)
            val name = athlete?.let(session::nameOf) ?: s.athleteId.value
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("hp $name")) {
                Text("${s.rank}", Modifier.width(64.dp))
                Text(name, Modifier.weight(1f))
                Text(session.team(s.teamId)?.code.orEmpty(), Modifier.width(80.dp))
                Text(placesSummary(s.places), Modifier.width(200.dp))
                Text(formatPoints(s.points), Modifier.width(90.dp), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
