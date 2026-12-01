package dev.neomeet.core.model

/**
 * Physical lane configuration.
 *
 * @param laneCount number of physical lanes.
 * @param firstLaneNumber `1` for lanes 1..n, `0` for pools numbered 0..n-1.
 * @param excludedLanes lanes that must not be used for seeding (e.g. outside lanes, bulkhead side).
 */
data class PoolConfig(
    val laneCount: Int,
    val firstLaneNumber: Int = 1,
    val excludedLanes: Set<Int> = emptySet(),
) {
    init {
        require(laneCount in 1..12) { "Lane count must be 1..12: $laneCount" }
        require(firstLaneNumber == 0 || firstLaneNumber == 1) { "First lane must be 0 or 1" }
        require(usableLanes.isNotEmpty()) { "At least one lane must be usable" }
    }

    val usableLanes: List<Int>
        get() = (firstLaneNumber until firstLaneNumber + laneCount).filterNot { it in excludedLanes }

    /**
     * Lanes in seeding order: the fastest swimmer gets the centre lane (the lane right of centre
     * when there is an even number of lanes), then alternating outward — e.g. 4, 5, 3, 6, 2, 7, 1, 8.
     */
    val centerOutLaneOrder: List<Int>
        get() {
            val lanes = usableLanes
            val n = lanes.size
            val start = (n + 1) / 2 - 1
            return List(n) { k ->
                val offset = when {
                    k == 0 -> 0
                    k % 2 == 1 -> (k + 1) / 2
                    else -> -(k / 2)
                }
                lanes[start + offset]
            }
        }
}
