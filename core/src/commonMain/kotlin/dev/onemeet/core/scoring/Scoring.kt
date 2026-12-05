package dev.onemeet.core.scoring

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.RankedResult

data class ScoringRules(
    /** Points for 1st, 2nd, 3rd… place in individual events. */
    val individualPoints: List<Double>,
    /** Points for 1st, 2nd, 3rd… place in relays. */
    val relayPoints: List<Double>,
    /** Maximum scorers per team in an individual event (`null` = unlimited). */
    val maxIndividualScorersPerTeam: Int? = null,
    /** Maximum scoring relays per team in a relay event (`null` = unlimited). */
    val maxRelayScorersPerTeam: Int? = null,
) {
    init {
        require(individualPoints.all { it >= 0 } && relayPoints.all { it >= 0 }) { "Points must be non-negative" }
        require(maxIndividualScorersPerTeam == null || maxIndividualScorersPerTeam > 0)
        require(maxRelayScorersPerTeam == null || maxRelayScorersPerTeam > 0)
    }

    companion object {
        private val SIXTEEN_PLACE = listOf(20, 17, 16, 15, 14, 13, 12, 11, 9, 7, 6, 5, 4, 3, 2, 1).map(Int::toDouble)

        /** 16-place championship scoring with double points for relays. */
        val CHAMPIONSHIP_16 = ScoringRules(
            individualPoints = SIXTEEN_PLACE,
            relayPoints = SIXTEEN_PLACE.map { it * 2 },
            maxIndividualScorersPerTeam = 4,
            maxRelayScorersPerTeam = 1,
        )

        /** 8-place scoring with double points for relays. */
        val CHAMPIONSHIP_8 = ScoringRules(
            individualPoints = listOf(9.0, 7.0, 6.0, 5.0, 4.0, 3.0, 2.0, 1.0),
            relayPoints = listOf(18.0, 14.0, 12.0, 10.0, 8.0, 6.0, 4.0, 2.0),
        )

        /** Typical high-school dual meet: individual 6-4-3-2-1, relays 8-4-2. */
        val DUAL_MEET = ScoringRules(
            individualPoints = listOf(6.0, 4.0, 3.0, 2.0, 1.0),
            relayPoints = listOf(8.0, 4.0, 2.0),
            maxIndividualScorersPerTeam = 3,
            maxRelayScorersPerTeam = 2,
        )

        /** Typical college (NCAA) dual meet: individual 9-4-3-2-1, relays 11-4-2. */
        val COLLEGE_DUAL_MEET = ScoringRules(
            individualPoints = listOf(9.0, 4.0, 3.0, 2.0, 1.0),
            relayPoints = listOf(11.0, 4.0, 2.0),
            maxIndividualScorersPerTeam = 3,
            maxRelayScorersPerTeam = 2,
        )
    }
}

/** The team scoring a meet uses, chosen in meet setup. */
enum class ScoringPreset(val label: String, val rules: ScoringRules?) {
    NONE("No team scoring", null),
    CHAMPIONSHIP_16("16 places (20-17-16…), relays double", ScoringRules.CHAMPIONSHIP_16),
    CHAMPIONSHIP_8("8 places (9-7-6…), relays double", ScoringRules.CHAMPIONSHIP_8),
    DUAL_MEET("Dual meet (6-4-3-2-1, relays 8-4-2)", ScoringRules.DUAL_MEET),
    COLLEGE_DUAL_MEET("College dual meet (9-4-3-2-1, relays 11-4-2)", ScoringRules.COLLEGE_DUAL_MEET),
    ;

    companion object {
        val DEFAULT = CHAMPIONSHIP_16
    }
}

/** Which events count towards a team score: all of them, or one gender's, or one age group's. */
data class ScoreFilter(val gender: EventGender? = null, val ageGroup: AgeGroup? = null) {
    fun includes(unit: ScoringUnit): Boolean = includes(unit.gender, unit.ageGroup)

    /** Whether the event, or any result group of a combined event, counts. */
    fun includes(event: Event): Boolean =
        event.resultGroups.ifEmpty { null }?.any { includes(it.gender, it.ageGroup) } ?: includes(event.gender, event.ageGroup)

    private fun includes(g: EventGender, a: AgeGroup) = (gender == null || g == gender) && (ageGroup == null || a == ageGroup)
}

/**
 * What is placed and scored as one: an event, or one group of a combined event (`Event.resultGroups`),
 * with its placed results.
 */
data class ScoringUnit(
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val isRelay: Boolean,
    val pointsFactor: Int,
    val ranked: List<RankedResult>,
) {
    companion object {
        fun of(event: Event, ranked: List<RankedResult>) = ScoringUnit(event.gender, event.ageGroup, event.isRelay, event.pointsFactor, ranked)
    }
}

/** A team's total, with how many of its swims scored. */
data class TeamStanding(val teamId: TeamId, val points: Double, val rank: Int, val scoringSwims: Int)

/** Team standings over a whole meet (or part of it, see [ScoreFilter]). */
object TeamScores {
    /**
     * @param units each event (or group of a combined event) that scores, with its places.
     * @param teams every team, so teams without points are listed too (with 0).
     */
    fun standings(
        units: List<ScoringUnit>,
        rules: ScoringRules,
        teams: List<TeamId>,
        filter: ScoreFilter = ScoreFilter(),
    ): List<TeamStanding> {
        // Each event's points are multiplied by its factor (0 = doesn't score, 2 = double points).
        val scored = units.filter(filter::includes).filter { it.pointsFactor > 0 }
            .flatMap { u -> Scorer.scoreEvent(u.ranked, u.isRelay, rules).map { it to u.pointsFactor } }
        val points = teams.associateWith { 0.0 }.toMutableMap()
        val swims = teams.associateWith { 0 }.toMutableMap()
        scored.forEach { (it, factor) ->
            val team = it.ranked.result.entry.teamId
            points[team] = (points[team] ?: 0.0) + it.points * factor
            if (it.points > 0) swims[team] = (swims[team] ?: 0) + 1
        }
        val sorted = points.entries.sortedByDescending { it.value }
        var rank = 0
        var previous: Double? = null
        return sorted.mapIndexed { index, (team, total) ->
            if (total != previous) {
                rank = index + 1
                previous = total
            }
            TeamStanding(team, total, rank, swims[team] ?: 0)
        }
    }
}

/** One pair of teams scored as a dual meet: only their swims count, placed among themselves. */
data class DualScore(val teamA: TeamId, val pointsA: Double, val teamB: TeamId, val pointsB: Double) {
    /** The team with more points, or `null` for a tie. */
    val winner: TeamId? get() = when {
        pointsA > pointsB -> teamA
        pointsB > pointsA -> teamB
        else -> null
    }
}

/** A team's dual meet record over every pair it's in. */
data class DualRecord(val teamId: TeamId, val wins: Int, val losses: Int, val ties: Int)

/**
 * Head-to-head scoring for dual, tri and quad meets: every pair of teams is scored as if it were a dual meet
 * of its own. In each event (or group of a combined event) only the two teams' swims count, placed again
 * among themselves (a 3rd and a 5th place become 1st and 2nd when the swimmers between are from other teams),
 * then scored with the meet's rules and each event's points factor.
 */
object HeadToHead {
    /** Every pair of [teams], in the order given (A–B, A–C, B–C…). */
    fun scores(units: List<ScoringUnit>, rules: ScoringRules, teams: List<TeamId>, filter: ScoreFilter = ScoreFilter()): List<DualScore> =
        teams.indices.flatMap { i -> (i + 1 until teams.size).map { j -> teams[i] to teams[j] } }.map { (a, b) ->
            val pair = setOf(a, b)
            val dual = units.map { u -> u.copy(ranked = dev.onemeet.core.results.Ranker.replace(u.ranked.filter { it.result.entry.teamId in pair })) }
            val points = TeamScores.standings(dual, rules, listOf(a, b), filter).associate { it.teamId to it.points }
            DualScore(a, points.getValue(a), b, points.getValue(b))
        }

    /** Each team's wins, losses and ties, best record first (most wins, then fewest losses). */
    fun records(scores: List<DualScore>, teams: List<TeamId>): List<DualRecord> = teams.map { t ->
        val mine = scores.filter { it.teamA == t || it.teamB == t }
        DualRecord(t, mine.count { it.winner == t }, mine.count { it.winner != null && it.winner != t }, mine.count { it.winner == null })
    }.sortedWith(compareByDescending<DualRecord> { it.wins }.thenBy { it.losses })
}

data class ScoredResult(val ranked: RankedResult, val points: Double)

data class TeamScore(val teamId: TeamId, val points: Double, val rank: Int)

object Scorer {

    /**
     * Awards points for one event. Only placed (non-exhibition, valid) swims score. Swimmers beyond a
     * team's scorer limit score nothing and do not occupy a scoring position. Tied swimmers share the
     * points of the positions they occupy equally.
     *
     * The returned list preserves the order of [ranked].
     */
    fun scoreEvent(ranked: List<RankedResult>, isRelay: Boolean, rules: ScoringRules): List<ScoredResult> {
        val table = if (isRelay) rules.relayPoints else rules.individualPoints
        val limit = if (isRelay) rules.maxRelayScorersPerTeam else rules.maxIndividualScorersPerTeam

        val perTeam = mutableMapOf<TeamId, Int>()
        val eligible = ranked.filter { it.place != null }.sortedBy { it.place }.filter { r ->
            val team = r.result.entry.teamId
            val count = perTeam.getOrElse(team) { 0 }
            (limit == null || count < limit).also { if (it) perTeam[team] = count + 1 }
        }

        val points = HashMap<RankedResult, Double>()
        var position = 0
        for (group in eligible.groupBy { it.place }.values) {
            val share = (position until position + group.size).sumOf { table.getOrElse(it) { 0.0 } } / group.size
            group.forEach { points[it] = share }
            position += group.size
        }
        return ranked.map { ScoredResult(it, points[it] ?: 0.0) }
    }

    /** Sums points by team, highest first. Teams with equal points share a rank. */
    fun teamStandings(scored: Iterable<ScoredResult>): List<TeamScore> {
        val totals = scored.groupBy { it.ranked.result.entry.teamId }
            .mapValues { (_, results) -> results.sumOf { it.points } }
            .entries.sortedByDescending { it.value }
        var rank = 0
        var previous: Double? = null
        return totals.mapIndexed { index, (team, total) ->
            if (total != previous) {
                rank = index + 1
                previous = total
            }
            TeamScore(team, total, rank)
        }
    }
}
