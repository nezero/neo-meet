package dev.onemeet.core.seeding

import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.EventId
import dev.onemeet.core.results.RankedResult

/** Selects finalists from ranked preliminary results. */
object FinalsSelector {

    data class Selection(
        /** Swimmers who qualified outright, in place order. */
        val finalists: List<RankedResult>,
        /** Swimmers tied for the last available spot(s); a swim-off is required. */
        val swimOffRequired: List<RankedResult>,
    ) {
        val needsSwimOff: Boolean get() = swimOffRequired.isNotEmpty()
    }

    fun select(prelims: List<RankedResult>, spots: Int): Selection {
        require(spots > 0) { "spots must be positive" }
        val placed = prelims.filter { it.place != null }.sortedBy { it.place }
        if (placed.size <= spots) return Selection(placed, emptyList())

        val lastIn = placed[spots - 1].place
        val firstOut = placed[spots].place
        if (lastIn != firstOut) return Selection(placed.take(spots), emptyList())

        return Selection(
            finalists = placed.filter { it.place!! < lastIn!! },
            swimOffRequired = placed.filter { it.place == lastIn },
        )
    }

    /**
     * Creates finals entries seeded with the preliminary time.
     * Seed these with a [Seeder] using `minimumFirstHeatSize = 0` so that the A final stays full.
     */
    fun toFinalsEntries(finalists: List<RankedResult>, finalsEventId: EventId): List<Entry> =
        finalists.map { ranked ->
            val prelim = ranked.result.entry
            prelim.copy(
                id = EntryId("${prelim.id.value}-F"),
                eventId = finalsEventId,
                seedTime = ranked.result.time,
                seedCourse = null,
            )
        }
}
