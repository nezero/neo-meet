package dev.onemeet.core.scoring

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.TeamId

/** Whether relay points count towards high-point awards, and how. */
enum class HighPointRelays(val label: String) {
    NONE("Relays don't count"),
    SHARED("Each relay swimmer gets a quarter of the points"),
    FULL("Each relay swimmer gets all the points"),
}

/** A high-point award: one gender and age group, e.g. Girls 9-10. */
data class HighPointCategory(val gender: Gender, val ageGroup: AgeGroup) {
    /** "Girls 9-10", "Women 18 & Over", "Boys" (open). */
    val label: String
        get() {
            val youth = ageGroup.isYouth
            val who = when (gender) {
                Gender.FEMALE -> if (youth) "Girls" else "Women"
                Gender.MALE -> if (youth) "Boys" else "Men"
            }
            return if (ageGroup.isOpen) who else "$who ${ageGroup.label}"
        }
}

/**
 * One swimmer's high-point total. [places] counts their scoring places in individual events: `places[0]`
 * firsts, `places[1]` seconds, and so on (used to break ties). [scoringSwims] counts relays that scored too.
 */
data class HighPointStanding(
    val athleteId: AthleteId,
    val teamId: TeamId,
    val points: Double,
    val rank: Int,
    val places: List<Int>,
    val scoringSwims: Int,
)

/**
 * High-point awards: each swimmer's individual-event points (as scored for their team, with each event's
 * points factor) added up, ranked within their age group and gender.
 *
 * - The categories are the genders and age groups of the individual events (and of combined events'
 *   groups; a mixed event counts for both genders), or, when the meet chooses them, girls and boys in each
 *   of the chosen age groups.
 * - A swimmer is in the narrowest category that fits their gender and age (a 10-year-old is in 9-10, not
 *   10 & Under or Open, when both exist), and all their points count there.
 * - Ties are broken by more first places in individual events, then more seconds, and so on; swimmers still
 *   equal share the rank.
 * - Relays count as [HighPointRelays] says: not at all (the default), a quarter of the relay's points to
 *   each of its four swimmers, or all of them to each.
 */
object HighPoint {
    /** The categories: girls and boys in each of [ageGroups] when given, else those of the individual [units]. */
    fun categories(units: List<ScoringUnit>, ageGroups: List<AgeGroup> = emptyList()): List<HighPointCategory> {
        val all = if (ageGroups.isNotEmpty()) {
            ageGroups.flatMap { a -> Gender.entries.map { HighPointCategory(it, a) } }
        } else {
            units.filter { !it.isRelay }.flatMap { u ->
                val genders = when (u.gender) {
                    EventGender.FEMALE -> listOf(Gender.FEMALE)
                    EventGender.MALE -> listOf(Gender.MALE)
                    EventGender.MIXED -> Gender.entries
                }
                genders.map { HighPointCategory(it, u.ageGroup) }
            }
        }
        return all.distinct().sortedWith(compareBy({ it.ageGroup.minAge ?: -1 }, { it.ageGroup.maxAge ?: Int.MAX_VALUE }, { it.gender.ordinal }))
    }

    /** The narrowest of [categories] that fits a swimmer of [gender] and [age], or `null`. */
    fun categoryOf(categories: List<HighPointCategory>, gender: Gender, age: Int): HighPointCategory? =
        categories.filter { it.gender == gender && age in it.ageGroup }.minByOrNull { span(it.ageGroup) }

    private fun span(a: AgeGroup): Int = (a.maxAge ?: 200) - (a.minAge ?: 0)

    /**
     * Standings per category, in [categories] order; categories without points are left out, and only
     * swimmers with points are listed. [swimmer] gives an athlete's gender and age (`null` if unknown).
     */
    fun standings(
        units: List<ScoringUnit>,
        rules: ScoringRules,
        relays: HighPointRelays = HighPointRelays.NONE,
        ageGroups: List<AgeGroup> = emptyList(),
        swimmer: (AthleteId) -> Pair<Gender, Int>?,
    ): List<Pair<HighPointCategory, List<HighPointStanding>>> {
        val categories = categories(units, ageGroups)
        val points = mutableMapOf<AthleteId, Double>()
        val teams = mutableMapOf<AthleteId, TeamId>()
        val places = mutableMapOf<AthleteId, MutableList<Int>>()
        val swims = mutableMapOf<AthleteId, Int>()
        fun add(athlete: AthleteId, team: TeamId, earned: Double) {
            points[athlete] = (points[athlete] ?: 0.0) + earned
            teams[athlete] = team
            swims[athlete] = (swims[athlete] ?: 0) + 1
        }
        for (unit in units) {
            if (unit.pointsFactor == 0 || (unit.isRelay && relays == HighPointRelays.NONE)) continue
            for (scored in Scorer.scoreEvent(unit.ranked, unit.isRelay, rules)) {
                if (scored.points <= 0) continue
                val entry = scored.ranked.result.entry
                val earned = scored.points * unit.pointsFactor
                when (val s = entry.swimmer) {
                    is Swimmer.Individual -> {
                        add(s.athleteId, entry.teamId, earned)
                        places.getOrPut(s.athleteId) { mutableListOf() } += scored.ranked.place!!
                    }
                    is Swimmer.Relay -> {
                        val share = if (relays == HighPointRelays.SHARED) earned / Swimmer.Relay.LEGS else earned
                        s.legs.forEach { add(it, entry.teamId, share) }
                    }
                }
            }
        }
        val byCategory = points.keys.groupBy { id -> swimmer(id)?.let { (g, age) -> categoryOf(categories, g, age) } }
        fun placesOf(id: AthleteId): List<Int> = places[id].orEmpty()
        return categories.mapNotNull { category ->
            val athletes = byCategory[category] ?: return@mapNotNull null
            val maxPlace = athletes.maxOf { placesOf(it).maxOrNull() ?: 0 }
            fun counts(id: AthleteId) = (1..maxPlace).map { p -> placesOf(id).count { it == p } }
            val sorted = athletes.sortedWith { a, b -> compare(points.getValue(a), counts(a), points.getValue(b), counts(b)) }
            var rank = 0
            category to sorted.mapIndexed { i, id ->
                if (i == 0 || compare(points.getValue(sorted[i - 1]), counts(sorted[i - 1]), points.getValue(id), counts(id)) != 0) rank = i + 1
                HighPointStanding(id, teams.getValue(id), points.getValue(id), rank, counts(id), swims.getValue(id))
            }
        }
    }

    /** Negative when the first swimmer ranks higher: more points, then more firsts, more seconds… */
    private fun compare(pointsA: Double, placesA: List<Int>, pointsB: Double, placesB: List<Int>): Int {
        if (pointsA != pointsB) return pointsB.compareTo(pointsA)
        for (i in placesA.indices) if (placesA[i] != placesB[i]) return placesB[i].compareTo(placesA[i])
        return 0
    }
}
