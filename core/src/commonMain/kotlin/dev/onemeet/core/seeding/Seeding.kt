package dev.onemeet.core.seeding

import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.time.SwimTime
import kotlin.random.Random

sealed interface SeedingMethod {
    /** Fastest swimmers in the last heat, filling heats backwards. */
    data object Standard : SeedingMethod

    /**
     * The fastest [topHeats] heats are seeded round-robin: fastest swimmer to the last heat, next
     * to the second-to-last heat and so on; remaining heats are standard-seeded.
     */
    data class Circle(val topHeats: Int = 3) : SeedingMethod {
        init {
            require(topHeats >= 1) { "Circle seeding needs at least one heat" }
        }
    }
}

/**
 * Per-event seeding rules.
 *
 * @property fastestHeatFirst heat 1 is the fastest heat (e.g. distance events swum fastest-first);
 *   normally heat 1 is the slowest.
 * @property exhibitionsInSlowHeats exhibition swims are seeded after every scoring swim, so they fill
 *   the slowest heats whatever their seed time.
 */
data class SeedingOptions(val fastestHeatFirst: Boolean = false, val exhibitionsInSlowHeats: Boolean = false)

data class LaneAssignment(val lane: Int, val entry: Entry)

/** A seeded heat. Heat 1 is swum first and is the slowest heat (unless seeded fastest heat first). */
data class Heat(val number: Int, val lanes: List<LaneAssignment>) {
    val size: Int get() = lanes.size

    companion object {
        /** The heats stored on seeded entries (entries without a heat are left out), by heat and lane. */
        fun of(entries: List<Entry>): List<Heat> = entries.filter { it.isSeeded }
            .groupBy { it.heat!! }.entries.sortedBy { it.key }
            .map { group -> Heat(group.key, group.value.sortedBy { it.lane }.map { LaneAssignment(it.lane!!, it) }) }
    }
}

/** The entries of [heats] with their heat and lane stored on them, ready to save. */
fun List<Heat>.assigned(): List<Entry> = flatMap { heat -> heat.lanes.map { it.entry.seededAt(heat.number, it.lane) } }

/**
 * Seeds entries into heats and lanes.
 *
 * @param minimumFirstHeatSize the first (slowest) heat is topped up to this many swimmers by
 *   borrowing the slowest swimmers from heat 2, as required by most rule books (default 3).
 * @param random source for breaking seed-time ties (and ordering NT entries) by lot.
 */
class Seeder(
    private val pool: PoolConfig,
    private val minimumFirstHeatSize: Int = 3,
    private val random: Random = Random.Default,
) {
    private val laneCount = pool.usableLanes.size

    init {
        require(minimumFirstHeatSize >= 0) { "minimumFirstHeatSize must be >= 0" }
    }

    fun seed(
        entries: List<Entry>,
        method: SeedingMethod = SeedingMethod.Standard,
        options: SeedingOptions = SeedingOptions(),
        seedTimeOf: (Entry) -> SwimTime? = { it.seedTime },
    ): List<Heat> {
        if (entries.isEmpty()) return emptyList()
        val ordered = orderBySeed(entries, seedTimeOf).let { byTime ->
            if (options.exhibitionsInSlowHeats) byTime.filter { !it.exhibition } + byTime.filter { it.exhibition } else byTime
        }
        val sizes = heatSizes(ordered.size)
        val heatCount = sizes.size
        val buckets = List(heatCount) { mutableListOf<Entry>() }

        val circleHeats = when (method) {
            SeedingMethod.Standard -> 0
            is SeedingMethod.Circle -> minOf(method.topHeats, heatCount)
        }
        // Heat indices from fastest (last) to slowest (first).
        val fastestFirst = (heatCount - 1 downTo 0).toList()
        val circleIndices = fastestFirst.take(circleHeats)
        val circleCount = circleIndices.sumOf { sizes[it] }

        var turn = 0
        for (entry in ordered.take(circleCount)) {
            while (buckets[circleIndices[turn % circleHeats]].size >= sizes[circleIndices[turn % circleHeats]]) turn++
            buckets[circleIndices[turn % circleHeats]] += entry
            turn++
        }

        val remaining = ordered.drop(circleCount).iterator()
        for (heatIndex in fastestFirst.drop(circleHeats)) {
            repeat(sizes[heatIndex]) { buckets[heatIndex] += remaining.next() }
        }

        val laneOrder = pool.centerOutLaneOrder
        // Buckets run slowest to fastest; fastest heat first swims them the other way round.
        val swimOrder = if (options.fastestHeatFirst) buckets.reversed() else buckets
        return swimOrder.mapIndexed { index, heatEntries ->
            // Buckets are filled fastest-first, so position i takes the i-th lane in centre-out order.
            Heat(
                number = index + 1,
                lanes = heatEntries.mapIndexed { i, e -> LaneAssignment(laneOrder[i], e) }.sortedBy { it.lane },
            )
        }
    }

    /**
     * Seeds each group of entries on its own (e.g. by age group) and swims the groups one after the other
     * in the order given: the heats are numbered on from group to group. Empty groups are skipped.
     */
    fun seedInGroups(
        groups: List<List<Entry>>,
        method: SeedingMethod = SeedingMethod.Standard,
        options: SeedingOptions = SeedingOptions(),
        seedTimeOf: (Entry) -> SwimTime? = { it.seedTime },
    ): List<Heat> {
        val heats = mutableListOf<Heat>()
        for (group in groups) {
            seed(group, method, options, seedTimeOf).forEach { heats += it.copy(number = heats.size + 1) }
        }
        return heats
    }

    /**
     * Dual-meet seeding: each team's swimmers go in the team's own lanes ([teamLanes]), its fastest in the
     * fastest heat, in the team's most central lane. A team with more swimmers than lanes swims in more
     * heats. Swimmers of teams without lanes take the lanes no team has, then any lane left empty. Lanes the
     * pool doesn't use are ignored. Heat 1 is the slowest heat unless [SeedingOptions.fastestHeatFirst].
     */
    fun seedByTeam(
        entries: List<Entry>,
        teamLanes: Map<dev.onemeet.core.model.TeamId, List<Int>>,
        options: SeedingOptions = SeedingOptions(),
        seedTimeOf: (Entry) -> SwimTime? = { it.seedTime },
    ): List<Heat> {
        if (entries.isEmpty()) return emptyList()
        val centreOut = pool.centerOutLaneOrder
        val lanesOf = teamLanes.mapValues { (_, lanes) -> centreOut.filter { it in lanes } }.filterValues { it.isNotEmpty() }
        fun ordered(list: List<Entry>) = orderBySeed(list, seedTimeOf).let { byTime ->
            if (options.exhibitionsInSlowHeats) byTime.filter { !it.exhibition } + byTime.filter { it.exhibition } else byTime
        }
        // Heats from the fastest (index 0) down.
        val heats = mutableListOf<MutableMap<Int, Entry>>()
        fun heat(i: Int): MutableMap<Int, Entry> {
            while (heats.size <= i) heats += mutableMapOf<Int, Entry>()
            return heats[i]
        }
        val others = mutableListOf<Entry>()
        entries.groupBy { it.teamId }.forEach { (team, list) ->
            val lanes = lanesOf[team]
            if (lanes == null) others += list else ordered(list).forEachIndexed { k, e -> heat(k / lanes.size)[lanes[k % lanes.size]] = e }
        }
        val free = centreOut.filter { lane -> lanesOf.values.none { lane in it } }
        val anyLane = free + centreOut.filter { it !in free }
        val rest = ordered(others).iterator()
        var i = 0
        while (rest.hasNext()) {
            val h = heat(i++)
            anyLane.filter { it !in h }.forEach { lane -> if (rest.hasNext()) h[lane] = rest.next() }
        }
        val count = heats.size
        return heats.mapIndexed { index, h ->
            Heat(if (options.fastestHeatFirst) index + 1 else count - index, h.entries.map { LaneAssignment(it.key, it.value) }.sortedBy { it.lane })
        }.sortedBy { it.number }
    }

    /** Fastest first, NT last; ties are broken randomly. */
    internal fun orderBySeed(entries: List<Entry>, seedTimeOf: (Entry) -> SwimTime?): List<Entry> =
        entries.shuffled(random).sortedWith(compareBy(nullsLast()) { seedTimeOf(it) })

    /** Heat sizes ordered from heat 1 (slowest) to the last heat (fastest). */
    internal fun heatSizes(entryCount: Int): List<Int> {
        if (entryCount == 0) return emptyList()
        val heatCount = (entryCount + laneCount - 1) / laneCount
        val sizes = MutableList(heatCount) { laneCount }
        sizes[0] = entryCount - (heatCount - 1) * laneCount
        if (heatCount > 1) {
            val minimum = minOf(minimumFirstHeatSize, laneCount)
            val borrow = minOf(minimum - sizes[0], sizes[1] - minimum).coerceAtLeast(0)
            sizes[0] += borrow
            sizes[1] -= borrow
        }
        return sizes
    }
}
