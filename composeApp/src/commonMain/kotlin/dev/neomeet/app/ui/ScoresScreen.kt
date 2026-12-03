package dev.neomeet.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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

/** What the Scores screen shows. */
enum class ScoresView(val label: String) {
    TEAMS("Teams"),
    HEAD_TO_HEAD("Head to head"),
    HIGH_POINT("High-point swimmers"),
}

/** Team standings, updated as results come in. */
@Composable
fun ScoresScreen(editor: MeetEditor) {
    val session = editor.session
    val filters = scoreFilters(session)
    var chosen by remember { mutableStateOf("All events") }
    var view by remember { mutableStateOf(ScoresView.TEAMS) }
    val filter = filters.firstOrNull { it.first == chosen }?.second ?: ScoreFilter()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (view == ScoresView.HIGH_POINT) "High-point awards" else "Team scores", style = MaterialTheme.typography.headlineSmall)
        val rules = session.meet.scoring.rules
        if (rules == null) {
            Text("This meet has no team scoring. Choose a scoring in meet setup (Meet → Edit meet) to see team scores and high-point awards.")
            return@Column
        }
        // Head to head needs two teams with entries.
        val views = ScoresView.entries.filter { it != ScoresView.HEAD_TO_HEAD || session.dualTeams.size >= 2 }
        ChoiceChips("Show", views, view.takeIf { it in views } ?: ScoresView.TEAMS, { it.label }, { view = it })
        if (view == ScoresView.HIGH_POINT) {
            HighPointStandings(session)
            return@Column
        }
        val counted = session.events.filter(filter::includes)
        val withResults = counted.count { session.resultsFor(it.id).isNotEmpty() }
        Text("${session.meet.scoring.label}. Scored so far: $withResults of ${counted.size} events.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        ChoiceChips("Events", filters.map { it.first }, chosen, { it }, { chosen = it })
        if (view == ScoresView.HEAD_TO_HEAD && session.dualTeams.size >= 2) {
            HeadToHeadScores(session, filter)
            return@Column
        }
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

/** Every pair of teams scored as a dual meet, and each team's record when there are more than two. */
@Composable
private fun HeadToHeadScores(session: MeetSession, filter: ScoreFilter) {
    Text(
        "Each pair of teams scored as a dual meet: only their swims count, placed among themselves.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val scores = session.headToHead(filter)
    fun code(id: dev.neomeet.core.model.TeamId) = session.team(id)?.code ?: id.value
    Column(Modifier.padding(top = 8.dp).widthIn(max = 760.dp)) {
        scores.forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("dual ${code(d.teamA)}-${code(d.teamB)}")) {
                Text(session.team(d.teamA)?.let { "${it.code}  ${it.name}" } ?: d.teamA.value, Modifier.weight(1f), fontWeight = if (d.winner == d.teamA) FontWeight.SemiBold else null)
                Text("${formatPoints(d.pointsA)} – ${formatPoints(d.pointsB)}", Modifier.width(120.dp).testTag("dualScore ${code(d.teamA)}-${code(d.teamB)}"), style = MaterialTheme.typography.titleMedium)
                Text(session.team(d.teamB)?.let { "${it.code}  ${it.name}" } ?: d.teamB.value, Modifier.weight(1f), fontWeight = if (d.winner == d.teamB) FontWeight.SemiBold else null)
            }
        }
    }
    if (session.dualTeams.size > 2) {
        Text("Records", style = MaterialTheme.typography.titleMedium)
        dev.neomeet.core.scoring.HeadToHead.records(scores, session.dualTeams).forEach { r ->
            Row(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(vertical = 4.dp).testTag("record ${code(r.teamId)}")) {
                Text(session.team(r.teamId)?.let { "${it.code}  ${it.name}" } ?: r.teamId.value, Modifier.weight(1f))
                Text(recordText(r), Modifier.width(200.dp))
            }
        }
    }
}

/** "2 wins, 1 loss", "1 win, 0 losses, 1 tie". */
fun recordText(r: dev.neomeet.core.scoring.DualRecord): String {
    fun n(count: Int, one: String, many: String) = "$count ${if (count == 1) one else many}"
    return listOfNotNull(n(r.wins, "win", "wins"), n(r.losses, "loss", "losses"), n(r.ties, "tie", "ties").takeIf { r.ties > 0 }).joinToString(", ")
}

/** "1st ×2, 3rd": a swimmer's scoring places, from [dev.neomeet.core.scoring.HighPointStanding.places]. */
fun placesSummary(places: List<Int>): String = places.withIndex().filter { it.value > 0 }
    .joinToString(", ") { (i, n) -> dev.neomeet.app.reports.Reports.ordinal(i + 1) + if (n > 1) " ×$n" else "" }

/** Each age group's high-point swimmers, under the meet's scoring. */
@Composable
private fun HighPointStandings(session: MeetSession) {
    Text(
        dev.neomeet.app.reports.Reports.highPointNote(session.meet),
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
