package dev.neomeet.core.results

import dev.neomeet.core.time.SwimTime

/**
 * Assigns places. Valid swims are ordered by time; swimmers with identical times share a place and
 * the following place(s) are skipped (1, 2, 2, 4). Exhibition swims appear in time order but take no
 * place. Swims without a valid time follow, grouped by status.
 */
object Ranker {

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
