package dev.neomeet.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PoolConfigTest {
    @Test fun eightLanes() = assertEquals(listOf(4, 5, 3, 6, 2, 7, 1, 8), PoolConfig(8).centerOutLaneOrder)

    @Test fun sixLanes() = assertEquals(listOf(3, 4, 2, 5, 1, 6), PoolConfig(6).centerOutLaneOrder)

    @Test fun fiveLanes() = assertEquals(listOf(3, 4, 2, 5, 1), PoolConfig(5).centerOutLaneOrder)

    @Test fun tenLanes() = assertEquals(listOf(5, 6, 4, 7, 3, 8, 2, 9, 1, 10), PoolConfig(10).centerOutLaneOrder)

    @Test fun singleLane() = assertEquals(listOf(1), PoolConfig(1).centerOutLaneOrder)

    @Test fun zeroBasedTenLanePool() =
        assertEquals(listOf(4, 5, 3, 6, 2, 7, 1, 8, 0, 9), PoolConfig(10, firstLaneNumber = 0).centerOutLaneOrder)

    @Test fun excludedOutsideLanesBehaveLikeSmallerPool() =
        assertEquals(listOf(4, 5, 3, 6, 2, 7, 1, 8), PoolConfig(10, firstLaneNumber = 0, excludedLanes = setOf(0, 9)).centerOutLaneOrder)

    @Test fun orderIsAPermutationOfUsableLanes() {
        for (n in 1..12) {
            val pool = PoolConfig(n)
            assertEquals(pool.usableLanes.toSet(), pool.centerOutLaneOrder.toSet())
            assertEquals(n, pool.centerOutLaneOrder.size)
        }
    }

    @Test fun rejectsInvalidConfigs() {
        assertFailsWith<IllegalArgumentException> { PoolConfig(0) }
        assertFailsWith<IllegalArgumentException> { PoolConfig(13) }
        assertFailsWith<IllegalArgumentException> { PoolConfig(4, firstLaneNumber = 2) }
        assertFailsWith<IllegalArgumentException> { PoolConfig(2, excludedLanes = setOf(1, 2)) }
    }
}
