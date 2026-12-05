package dev.onemeet.core.scoring

import dev.onemeet.core.Fixtures.result
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.Ranker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeadToHeadTest {
    private val rules = ScoringRules(individualPoints = listOf(5.0, 3.0, 1.0), relayPoints = listOf(10.0, 6.0, 2.0))
    private val a = TeamId("A")
    private val b = TeamId("B")
    private val c = TeamId("C")

    private fun unit(relay: Boolean, vararg swims: dev.onemeet.core.results.Result) =
        ScoringUnit(EventGender.FEMALE, AgeGroup.OPEN, relay, 1, Ranker.rank(swims.toList()))

    private val units = listOf(
        unit(false, result("a1", "1:00.00", "A"), result("b1", "1:01.00", "B"), result("c1", "1:02.00", "C"), result("a2", "1:03.00", "A")),
        unit(true, result("cr", "2:00.00", "C"), result("br", "2:01.00", "B"), result("ar", "2:02.00", "A")),
    )

    @Test fun placesAgainAmongASubset() {
        val ranked = Ranker.rank(listOf(result("x", "1:00.00"), result("y", "1:01.00"), result("z", "1:01.00"), result("w", "1:02.00")))
        assertEquals(listOf(1, 1, 3), Ranker.replace(ranked.drop(1)).map { it.place }, "ties stay ties")
    }

    @Test fun everyPairIsADualMeet() {
        val scores = HeadToHead.scores(units, rules, listOf(a, b, c))
        // A–B: A 1st and 3rd (5 + 1), B 2nd (3); relay B 10, A 6.
        assertEquals(listOf(DualScore(a, 12.0, b, 13.0), DualScore(a, 12.0, c, 13.0), DualScore(b, 11.0, c, 13.0)), scores)
        assertEquals(listOf(b, c, c), scores.map { it.winner })
        assertEquals(listOf(DualRecord(c, 2, 0, 0), DualRecord(b, 1, 1, 0), DualRecord(a, 0, 2, 0)), HeadToHead.records(scores, listOf(a, b, c)))
        assertNull(DualScore(a, 5.0, b, 5.0).winner)
        // A filter leaves out events, as for team standings.
        assertEquals(listOf(0.0, 0.0), HeadToHead.scores(units, rules, listOf(a, b), ScoreFilter(gender = EventGender.MALE)).single().let { listOf(it.pointsA, it.pointsB) })
    }

    @Test fun collegeDualMeetScoring() {
        assertEquals(listOf(9.0, 4.0, 3.0, 2.0, 1.0), ScoringPreset.COLLEGE_DUAL_MEET.rules!!.individualPoints)
        assertEquals(listOf(11.0, 4.0, 2.0), ScoringPreset.COLLEGE_DUAL_MEET.rules!!.relayPoints)
    }
}
