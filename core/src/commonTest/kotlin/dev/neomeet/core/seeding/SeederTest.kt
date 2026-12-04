package dev.neomeet.core.seeding

import dev.neomeet.core.Fixtures
import dev.neomeet.core.Fixtures.entries
import dev.neomeet.core.Fixtures.entry
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.PoolConfig
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeederTest {
    private val seeder = Seeder(PoolConfig(8), random = Random(42))

    private fun List<Heat>.ids(): List<List<String>> = map { heat -> heat.lanes.map { it.entry.id.value } }
    private fun Heat.laneOf(id: String): Int = lanes.single { it.entry.id.value == id }.lane

    @Test fun noEntriesNoHeats() = assertEquals(emptyList(), seeder.seed(emptyList()))

    @Test fun singlePartialHeat() {
        val heats = seeder.seed(entries(5))
        assertEquals(1, heats.size)
        val heat = heats.single()
        assertEquals(listOf(2, 3, 4, 5, 6), heat.lanes.map { it.lane })
        assertEquals(4, heat.laneOf("s1"))
        assertEquals(5, heat.laneOf("s2"))
        assertEquals(3, heat.laneOf("s3"))
        assertEquals(6, heat.laneOf("s4"))
        assertEquals(2, heat.laneOf("s5"))
    }

    @Test fun fullHeatUsesCenterOutLanes() {
        val heat = seeder.seed(entries(8)).single()
        val expected = mapOf("s1" to 4, "s2" to 5, "s3" to 3, "s4" to 6, "s5" to 2, "s6" to 7, "s7" to 1, "s8" to 8)
        expected.forEach { (id, lane) -> assertEquals(lane, heat.laneOf(id), id) }
    }

    @Test fun fastestSwimmersInLastHeat() {
        val heats = seeder.seed(entries(16))
        assertEquals(2, heats.size)
        assertEquals((1..8).map { "s$it" }.toSet(), heats[1].lanes.map { it.entry.id.value }.toSet())
        assertEquals((9..16).map { "s$it" }.toSet(), heats[0].lanes.map { it.entry.id.value }.toSet())
    }

    @Test fun heatsAreNumberedFromOne() = assertEquals(listOf(1, 2, 3), seeder.seed(entries(20)).map { it.number })

    @Test fun firstHeatIsToppedUpToThreeSwimmers() {
        // 17 entries in 8 lanes: naive sizes 1/8/8 become 3/6/8.
        val heats = seeder.seed(entries(17))
        assertEquals(listOf(3, 6, 8), heats.map { it.size })
        // The three slowest are in heat 1 and the borrowed swimmers are the slowest of heat 2.
        assertEquals(setOf("s15", "s16", "s17"), heats[0].lanes.map { it.entry.id.value }.toSet())
        assertEquals((9..14).map { "s$it" }.toSet(), heats[1].lanes.map { it.entry.id.value }.toSet())
    }

    @Test fun firstHeatWithTwoSwimmersBorrowsOne() =
        assertEquals(listOf(3, 7), seeder.seed(entries(10)).map { it.size })

    @Test fun minimumFirstHeatSizeIsConfigurable() {
        val lenient = Seeder(PoolConfig(8), minimumFirstHeatSize = 0, random = Random(1))
        assertEquals(listOf(1, 8), lenient.seed(entries(9)).map { it.size })
    }

    @Test fun neverBorrowsBelowMinimumInSecondHeat() {
        // 4 entries in a 3-lane pool: 1/3 cannot become 3/1.
        val small = Seeder(PoolConfig(3), random = Random(1))
        assertEquals(listOf(1, 3), small.seed(entries(4)).map { it.size })
    }

    @Test fun everyEntrySeededExactlyOnce() {
        for (count in 1..50) {
            val input = entries(count)
            val heats = seeder.seed(input)
            val seeded = heats.flatMap { h -> h.lanes.map { it.entry } }
            assertEquals(input.toSet(), seeded.toSet(), "count=$count")
            assertEquals(count, seeded.size)
            heats.forEach { h -> assertEquals(h.lanes.size, h.lanes.map { it.lane }.toSet().size, "duplicate lane") }
        }
    }

    @Test fun heatsGetFasterHeatByHeat() {
        val heats = seeder.seed(entries(30))
        val slowestPerHeat = heats.map { h -> h.lanes.maxOf { it.entry.seedTime!! } }
        val fastestPerHeat = heats.map { h -> h.lanes.minOf { it.entry.seedTime!! } }
        for (i in 0 until heats.lastIndex) assertTrue(fastestPerHeat[i] > slowestPerHeat[i + 1])
    }

    @Test fun noTimeEntriesSeededSlowest() {
        val input = listOf(entry("nt1"), entry("fast", "50.00"), entry("nt2"), entry("mid", "55.00")) + entries(8)
        val heats = seeder.seed(input)
        val firstHeat = heats.first().lanes.map { it.entry.id.value }
        assertTrue("nt1" in firstHeat && "nt2" in firstHeat)
        assertEquals(4, heats.last().laneOf("fast"))
    }

    @Test fun lanesSortedWithinHeat() {
        seeder.seed(entries(13)).forEach { h -> assertEquals(h.lanes.map { it.lane }.sorted(), h.lanes.map { it.lane }) }
    }

    @Test fun excludedLanesAreNeverUsed() {
        val pool = PoolConfig(10, firstLaneNumber = 0, excludedLanes = setOf(0, 9))
        val heats = Seeder(pool, random = Random(3)).seed(entries(20))
        assertTrue(heats.flatMap { h -> h.lanes.map { it.lane } }.none { it == 0 || it == 9 })
        assertEquals(listOf(4, 8, 8), heats.map { it.size })
    }

    @Test fun tiesAreBrokenByLotButDeterministicForASeed() {
        val tied = (1..8).map { entry("t$it", "1:00.00") }
        val a = Seeder(PoolConfig(8), random = Random(7)).seed(tied).ids()
        val b = Seeder(PoolConfig(8), random = Random(7)).seed(tied).ids()
        assertEquals(a, b)
        val distinct = (0 until 20).map { Seeder(PoolConfig(8), random = Random(it)).seed(tied).ids() }.toSet()
        assertTrue(distinct.size > 1, "tie-breaking should depend on the random source")
    }

    @Test fun customSeedTimeFunctionIsUsed() {
        // Reverse the natural order: slowest seed is treated as fastest.
        val input = entries(8)
        val heat = seeder.seed(input) { e -> Fixtures.t("10:00.00") - e.seedTime!! }.single()
        assertEquals(4, heat.laneOf("s8"))
    }

    @Test fun circleSeedsTopThreeHeats() {
        val heats = seeder.seed(entries(32), SeedingMethod.Circle(3))
        assertEquals(4, heats.size)
        fun heatOf(id: String): Int = heats.single { h -> h.lanes.any { it.entry.id.value == id } }.number
        // Fastest to last heat, 2nd to second-to-last, 3rd to third-to-last, 4th back to last heat…
        assertEquals(listOf(4, 3, 2, 4, 3, 2), (1..6).map { heatOf("s$it") })
        // Ranks 25..32 are standard-seeded in heat 1.
        assertTrue((25..32).all { heatOf("s$it") == 1 })
        // Each circle heat's fastest swimmer is in lane 4.
        assertEquals(4, heats[3].laneOf("s1"))
        assertEquals(4, heats[2].laneOf("s2"))
        assertEquals(4, heats[1].laneOf("s3"))
    }

    @Test fun circleSeedingWithFewerHeatsThanRequested() {
        val heats = seeder.seed(entries(16), SeedingMethod.Circle(3))
        assertEquals(2, heats.size)
        fun heatOf(id: String): Int = heats.single { h -> h.lanes.any { it.entry.id.value == id } }.number
        assertEquals(listOf(2, 1, 2, 1), (1..4).map { heatOf("s$it") })
    }

    @Test fun circleSeedingRespectsShortFirstHeat() {
        // 10 entries → sizes 3/7; circle over both heats must fill without overflowing heat 1.
        val heats = seeder.seed(entries(10), SeedingMethod.Circle(2))
        assertEquals(listOf(3, 7), heats.map { it.size })
        assertEquals(10, heats.sumOf { it.size })
    }

    @Test fun circleSeedingRequiresPositiveHeats() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { SeedingMethod.Circle(0) }
    }

    @Test fun heatSizesFormula() {
        assertEquals(emptyList(), seeder.heatSizes(0))
        assertEquals(listOf(1), seeder.heatSizes(1))
        assertEquals(listOf(8), seeder.heatSizes(8))
        assertEquals(listOf(3, 6), seeder.heatSizes(9))
        assertEquals(listOf(3, 8, 8, 8), seeder.heatSizes(27))
        assertEquals(listOf(5, 8), seeder.heatSizes(13))
    }

    @Test fun exhibitionEntriesAreSeededNormally() {
        val input: List<Entry> = entries(7) + entry("x", "59.00", exhibition = true)
        assertEquals(4, seeder.seed(input).single().laneOf("x"))
    }

    @Test fun exhibitionsCanFillTheSlowestHeats() {
        val input: List<Entry> = entries(15) + entry("x", "1.00", exhibition = true)
        val heats = seeder.seed(input, options = SeedingOptions(exhibitionsInSlowHeats = true))
        assertTrue(heats.first().lanes.any { it.entry.id.value == "x" }, "the fastest seed, but an exhibition swim: heat 1")
        assertTrue(seeder.seed(input).last().lanes.any { it.entry.id.value == "x" }, "normally in the fastest heat")
    }

    @Test fun fastestHeatFirst() {
        val normal = seeder.seed(entries(19))
        val reversed = Seeder(PoolConfig(8), random = Random(42)).seed(entries(19), options = SeedingOptions(fastestHeatFirst = true))
        assertEquals(normal.ids().reversed(), reversed.ids())
        assertEquals(listOf(1, 2, 3), reversed.map { it.number })
        assertTrue("s1" in reversed.first().lanes.map { it.entry.id.value }, "the fastest swimmer is in heat 1")
        assertEquals(3, reversed.last().size, "the slowest heat (now last) still has at least three swimmers")
    }
}

class StoredHeatsTest {
    private val pool = dev.neomeet.core.model.PoolConfig(6)
    private fun entry(n: Int, seconds: Int?) = dev.neomeet.core.model.Entry(
        dev.neomeet.core.model.EntryId("x$n"), dev.neomeet.core.model.EventId("e"),
        dev.neomeet.core.model.Swimmer.Individual(dev.neomeet.core.model.AthleteId("a$n"), dev.neomeet.core.model.TeamId("T")),
        seconds?.let { dev.neomeet.core.time.SwimTime.of(seconds = it) },
    )

    @Test fun seedingIsStoredOnTheEntriesAndReadBack() {
        val entries = (1..8).map { entry(it, 30 + it) }
        val heats = Seeder(pool, random = kotlin.random.Random(1)).seed(entries)
        val stored = heats.assigned()
        assertTrue(stored.all { it.isSeeded })
        assertEquals(heats.map { h -> h.number to h.lanes.map { it.lane to it.entry.id } }, Heat.of(stored).map { h -> h.number to h.lanes.map { it.lane to it.entry.id } })
        // An entry added later has no heat and isn't in any; one removed leaves its lane empty.
        val later = Heat.of(stored.drop(1) + entry(9, 20))
        assertEquals(7, later.sumOf { it.size })
        assertTrue(later.none { h -> h.lanes.any { it.entry.id.value == "x9" } })
    }

    @Test fun heatAndLaneGoTogether() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { entry(1, 30).copy(heat = 1) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { entry(1, 30).seededAt(0, 3) }
        assertEquals(null, entry(1, 30).seededAt(2, 4).seededAt(null, null).heat)
    }

    @Test fun groupsAreSeededOneAfterTheOther() {
        val all = entries(10)
        val heats = Seeder(PoolConfig(8), random = Random(42)).seedInGroups(listOf(all.drop(5), emptyList(), all.take(5)))
        assertEquals(listOf(1, 2), heats.map { it.number })
        assertEquals(setOf("s6", "s7", "s8", "s9", "s10"), heats[0].lanes.map { it.entry.id.value }.toSet())
        assertEquals(setOf("s1", "s2", "s3", "s4", "s5"), heats[1].lanes.map { it.entry.id.value }.toSet())
    }

    @Test fun dualMeetSeedingGivesEachTeamItsLanes() {
        val pool = PoolConfig(6)
        assertEquals(listOf(3, 4, 2, 5, 1, 6), pool.centerOutLaneOrder)
        val lanes = mapOf(dev.neomeet.core.model.TeamId("H") to listOf(2, 4, 6), dev.neomeet.core.model.TeamId("A") to listOf(1, 3, 5))
        val entries = listOf(
            entry("h1", "1:00.00", "H"), entry("h2", "1:01.00", "H"), entry("h3", "1:02.00", "H"), entry("h4", "1:03.00", "H"),
            entry("a1", "1:05.00", "A"), entry("a2", "1:06.00", "A"),
            entry("g1", "0:50.00", "G"),
        )
        val heats = Seeder(pool, random = Random(1)).seedByTeam(entries, lanes)
        assertEquals(listOf(1, 2), heats.map { it.number })
        val fastest = heats[1]
        assertEquals(mapOf(4 to "h1", 2 to "h2", 6 to "h3", 3 to "a1", 5 to "a2", 1 to "g1"), fastest.lanes.associate { it.lane to it.entry.id.value }, "each team in its own lanes, best in the most central; a team without lanes fills the gap")
        assertEquals(listOf(4 to "h4"), heats[0].lanes.map { it.lane to it.entry.id.value }, "the fourth home swimmer swims in the slower heat")
        val first = Seeder(pool, random = Random(1)).seedByTeam(entries, lanes, SeedingOptions(fastestHeatFirst = true))
        assertEquals("h1", first[0].lanes.single { it.lane == 4 }.entry.id.value)
    }

    @Test fun dualMeetSeedingUsesFreeLanesForOtherTeams() {
        val lanes = mapOf(dev.neomeet.core.model.TeamId("H") to listOf(3, 4, 9))
        val entries = listOf(entry("h1", "1:00.00", "H"), entry("g1", "1:00.00", "G"), entry("g2", "1:01.00", "G"), entry("x", null, "H", exhibition = true))
        val heat = Seeder(PoolConfig(6), random = Random(1)).seedByTeam(entries, lanes, SeedingOptions(exhibitionsInSlowHeats = true)).single()
        assertEquals(mapOf(3 to "h1", 4 to "x", 2 to "g1", 5 to "g2"), heat.lanes.associate { it.lane to it.entry.id.value }, "lane 9 isn't in the pool; other teams start in the lanes no team has")
    }
}
