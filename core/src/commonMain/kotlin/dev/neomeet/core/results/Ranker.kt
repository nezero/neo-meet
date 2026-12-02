package dev.neomeet.core.results

import dev.neomeet.core.time.SwimTime

/**
 * Assigns places. Valid swims are ordered by time; swimmers with identical times share a place and
 * the following place(s) are skipped (1, 2, 2, 4). Exhibition swims appear in time order but take no
 * place. Swims without a valid time follow, grouped by status.
 */
object Ranker {

    /**
     * Ranks a finals event with several final heats (A, B, C…): the A final (the last heat) takes the
     * first places, then the B final, whatever the times. Each final's places follow on from the number
     * of swimmers seeded in the finals above it. [heatOf] gives each entry's heat; [seededInHeat] how many
     * swimmers each heat holds.
     */
    fun rankByFinal(results: List<Result>, heatOf: (Result) -> Int?, seededInHeat: (Int) -> Int): List<RankedResult> {
        val byHeat = results.groupBy(heatOf).filterKeys { it != null }.mapKeys { it.key!! }
        val unseeded = results.filter { heatOf(it) == null }
        var offset = 0
        val ranked = mutableListOf<RankedResult>()
        for (heat in byHeat.keys.sortedDescending()) {
            ranked += rank(byHeat.getValue(heat)).map { r -> r.copy(place = r.place?.let { it + offset }) }
            offset += seededInHeat(heat)
        }
        return ranked + rank(unseeded).map { it.copy(place = null) }
    }

    fun rank(results: List<Result>): List<RankedResult> {
        val valid = results.filter { it.isValidSwim }.sortedBy { it.time }
        val others = results.filterNot { it.isValidSwim }.sortedBy { it.status.ordinal }

        val ranked = ArrayList<RankedResult>(results.size)
        var placedCount = 0
        var lastPlace = 0
        var lastTime: SwimTime? = null
        for (r in valid) {
            if (r.entry.exhibition) {
                ranked += RankedResult(r, null)
                continue
            }
            placedCount++
            if (r.time != lastTime) {
                lastPlace = placedCount
                lastTime = r.time
            }
            ranked += RankedResult(r, lastPlace)
        }
        others.mapTo(ranked) { RankedResult(it, null) }
        return ranked
    }
}
