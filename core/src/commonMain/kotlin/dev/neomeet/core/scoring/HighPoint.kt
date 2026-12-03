package dev.neomeet.core.scoring

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.TeamId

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
 * One swimmer's high-point total. [places] counts their scoring places: `places[0]` firsts, `places[1]`
 * seconds, and so on (used to break ties).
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
 *   groups); a mixed event counts for both genders.
 * - A swimmer is in the narrowest category that fits their gender and age (a 10-year-old is in 9-10, not
 *   10 & Under or Open, when both exist), and all their individual points count there.
 * - Ties are broken by more first places, then more seconds, and so on; swimmers still equal share the rank.
 * - Relays don't count.
 */
object HighPoint {
    fun categories(units: List<ScoringUnit>): List<HighPointCategory> = units.filter { !it.isRelay }.flatMap { u ->
        val genders = when (u.gender) {
            EventGender.FEMALE -> listOf(Gender.FEMALE)
            EventGender.MALE -> listOf(Gender.MALE)
            EventGender.MIXED -> Gender.entries
        }
        genders.map { HighPointCategory(it, u.ageGroup) }
    }.distinct().sortedWith(compareBy({ it.ageGroup.minAge ?: -1 }, { it.ageGroup.maxAge ?: Int.MAX_VALUE }, { it.gender.ordinal }))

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
        swimmer: (AthleteId) -> Pair<Gender, Int>?,
    ): List<Pair<HighPointCategory, List<HighPointStanding>>> {
        val categories = categories(units)
        val points = mutableMapOf<AthleteId, Double>()
        val teams = mutableMapOf<AthleteId, TeamId>()
        val places = mutableMapOf<AthleteId, MutableList<Int>>()
        for (unit in units) {
            if (unit.isRelay || unit.pointsFactor == 0) continue
            for (scored in Scorer.scoreEvent(unit.ranked, false, rules)) {
                if (scored.points <= 0) continue
                val entry = scored.ranked.result.entry
                val athlete = (entry.swimmer as? Swimmer.Individual)?.athleteId ?: continue
                points[athlete] = (points[athlete] ?: 0.0) + scored.points * unit.pointsFactor
                teams[athlete] = entry.teamId
                places.getOrPut(athlete) { mutableListOf() } += scored.ranked.place!!
            }
        }
        val byCategory = points.keys.groupBy { id -> swimmer(id)?.let { (g, age) -> categoryOf(categories, g, age) } }
        return categories.mapNotNull { category ->
            val athletes = byCategory[category] ?: return@mapNotNull null
            val maxPlace = athletes.maxOf { places.getValue(it).max() }
            fun counts(id: AthleteId) = (1..maxPlace).map { p -> places.getValue(id).count { it == p } }
            val sorted = athletes.sortedWith { a, b -> compare(points.getValue(a), counts(a), points.getValue(b), counts(b)) }
            var rank = 0
            category to sorted.mapIndexed { i, id ->
                if (i == 0 || compare(points.getValue(sorted[i - 1]), counts(sorted[i - 1]), points.getValue(id), counts(id)) != 0) rank = i + 1
                HighPointStanding(id, teams.getValue(id), points.getValue(id), rank, counts(id), places.getValue(id).size)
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
