package dev.neomeet.core.seeding

import dev.neomeet.core.Fixtures.result
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.results.Ranker
import dev.neomeet.core.results.ResultStatus
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FinalsSelectorTest {
    private fun prelims(vararg times: String?) =
        Ranker.rank(times.mapIndexed { i, t -> result("p${i + 1}", t, status = if (t == null) ResultStatus.DISQUALIFIED else ResultStatus.OK) })

    @Test fun fewerSwimmersThanSpots() {
        val selection = FinalsSelector.select(prelims("1:00.00", "1:01.00"), 8)
        assertEquals(2, selection.finalists.size)
        assertFalse(selection.needsSwimOff)
    }

    @Test fun takesTopPlaces() {
        val selection = FinalsSelector.select(prelims("1:03.00", "1:00.00", "1:02.00", "1:01.00"), 2)
        assertEquals(listOf("p2", "p4"), selection.finalists.map { it.result.entry.id.value })
    }

    @Test fun tieOnTheBubbleRequiresSwimOff() {
        val selection = FinalsSelector.select(prelims("1:00.00", "1:01.00", "1:02.00", "1:02.00", "1:03.00"), 3)
        assertEquals(listOf("p1", "p2"), selection.finalists.map { it.result.entry.id.value })
        assertEquals(setOf("p3", "p4"), selection.swimOffRequired.map { it.result.entry.id.value }.toSet())
        assertTrue(selection.needsSwimOff)
    }

    @Test fun tieInsideTheFinalIsNotASwimOff() {
        val selection = FinalsSelector.select(prelims("1:00.00", "1:00.00", "1:02.00", "1:03.00"), 3)
        assertEquals(3, selection.finalists.size)
        assertFalse(selection.needsSwimOff)
    }

    @Test fun disqualifiedSwimmersNeverQualify() {
        val selection = FinalsSelector.select(prelims(null, "1:01.00"), 8)
        assertEquals(listOf("p2"), selection.finalists.map { it.result.entry.id.value })
    }

    @Test fun finalsEntriesCarryPrelimTimeAndSeedFullAFinal() {
        val times = (0 until 16).map { "1:0${it / 10}.${(it % 10)}0" }.toTypedArray()
        val selection = FinalsSelector.select(prelims(*times), 16)
        val finalsEvent = EventId("e1F")
        val entries = FinalsSelector.toFinalsEntries(selection.finalists, finalsEvent)
        assertTrue(entries.all { it.eventId == finalsEvent })
        assertEquals(selection.finalists.map { it.result.time }, entries.map { it.seedTime })

        val heats = Seeder(PoolConfig(8), minimumFirstHeatSize = 0, random = Random(0)).seed(entries)
        assertEquals(listOf(8, 8), heats.map { it.size })
        val aFinalWinner = heats.last().lanes.single { it.lane == 4 }.entry
        assertEquals("p1-F", aFinalWinner.id.value)
    }
}
