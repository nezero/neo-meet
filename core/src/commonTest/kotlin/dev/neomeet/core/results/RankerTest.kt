package dev.neomeet.core.results

import dev.neomeet.core.Fixtures.entry
import dev.neomeet.core.Fixtures.result
import dev.neomeet.core.time.SwimTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RankerTest {
    private fun List<RankedResult>.summary() = map { "${it.result.entry.id.value}:${it.place ?: "-"}" }

    @Test fun combinedEventsArePlacedPerGroup() {
        val young = dev.neomeet.core.model.ResultGroup(dev.neomeet.core.model.EventGender.FEMALE, dev.neomeet.core.model.AgeGroup.range(9, 10))
        val old = dev.neomeet.core.model.ResultGroup(dev.neomeet.core.model.EventGender.FEMALE, dev.neomeet.core.model.AgeGroup.range(11, 12))
        val unused = dev.neomeet.core.model.ResultGroup(dev.neomeet.core.model.EventGender.MALE, dev.neomeet.core.model.AgeGroup.range(9, 10))
        val groupOf = mapOf("y1" to young, "y2" to young, "o1" to old, "o2" to old)
        val ranked = Ranker.rankInGroups(
            listOf(result("o1", "30.00"), result("y1", "33.00"), result("y2", "31.00"), result("o2", "32.00"), result("lost", "29.00")),
            listOf(old, unused, young),
        ) { groupOf[it.entry.id.value] }
        assertEquals(listOf(old, young, null), ranked.map { it.group }, "in the groups' order; empty groups left out; no group last")
        assertEquals(listOf("o1:1", "o2:2"), ranked[0].ranked.summary())
        assertEquals(listOf("y2:1", "y1:2"), ranked[1].ranked.summary())
        assertEquals(listOf("lost:-"), ranked[2].ranked.summary(), "fastest, but in no group: not placed")
    }

    @Test fun ordersByTime() = assertEquals(
        listOf("b:1", "c:2", "a:3"),
        Ranker.rank(listOf(result("a", "1:02.00"), result("b", "1:00.00"), result("c", "1:01.00"))).summary(),
    )

    @Test fun tiesSharePlaceAndSkipNext() = assertEquals(
        listOf("a:1", "b:2", "c:2", "d:4"),
        Ranker.rank(listOf(result("a", "59.00"), result("b", "1:00.00"), result("c", "1:00.00"), result("d", "1:01.00"))).summary(),
    )

    @Test fun exhibitionSwimsTakeNoPlace() = assertEquals(
        listOf("x:-", "a:1", "b:2"),
        Ranker.rank(listOf(result("a", "1:00.00"), result("x", "59.00", exhibition = true), result("b", "1:01.00"))).summary(),
    )

    @Test fun invalidSwimsFollowValidOnesGroupedByStatus() {
        val ranked = Ranker.rank(
            listOf(
                result("ns", null, status = ResultStatus.NO_SHOW),
                result("dq", "58.00", status = ResultStatus.DISQUALIFIED),
                result("ok", "1:05.00"),
                result("scr", null, status = ResultStatus.SCRATCHED),
                result("dnf", null, status = ResultStatus.DID_NOT_FINISH),
            ),
        )
        assertEquals(listOf("ok:1", "dq:-", "dnf:-", "ns:-", "scr:-"), ranked.summary())
    }

    @Test fun emptyInput() = assertEquals(emptyList(), Ranker.rank(emptyList()))

    @Test fun allDisqualified() =
        Ranker.rank(listOf(result("a", null, status = ResultStatus.DISQUALIFIED))).forEach { assertNull(it.place) }

    @Test fun validSwimRequiresTime() {
        assertFailsWith<IllegalArgumentException> { Result(entry("a"), null) }
    }

    @Test fun splitsMustBeCumulativeAndWithinFinalTime() {
        val e = entry("a")
        Result(e, SwimTime.parse("1:00.00"), splits = listOf(SwimTime.parse("29.00"), SwimTime.parse("1:00.00")))
        assertFailsWith<IllegalArgumentException> {
            Result(e, SwimTime.parse("1:00.00"), splits = listOf(SwimTime.parse("31.00"), SwimTime.parse("30.00")))
        }
        assertFailsWith<IllegalArgumentException> {
            Result(e, SwimTime.parse("1:00.00"), splits = listOf(SwimTime.parse("1:01.00")))
        }
    }
}

class RankByFinalTest {
    private fun r(id: String, time: String, status: ResultStatus = ResultStatus.OK) = dev.neomeet.core.Fixtures.result(id, time).copy(status = status)

    @Test fun theAFinalPlacesFirstWhateverTheTimes() {
        // Heat 2 = A final (3 lanes), heat 1 = B final (3 lanes). The B final's winner is faster than all of A.
        val heats = mapOf("a1" to 2, "a2" to 2, "a3" to 2, "b1" to 1, "b2" to 1, "b3" to 1)
        val results = listOf(r("a1", "1:00.00"), r("a2", "1:01.00"), r("a3", "1:02.00", ResultStatus.DISQUALIFIED), r("b1", "59.00"), r("b2", "1:03.00"), r("b3", "1:03.00"))
        val ranked = Ranker.rankByFinal(results, { heats.getValue(it.entry.id.value) }, { 3 })
        assertEquals(
            mapOf("a1" to 1, "a2" to 2, "a3" to null, "b1" to 4, "b2" to 5, "b3" to 5),
            ranked.associate { it.result.entry.id.value to it.place },
            "B places start after the A final's 3 lanes, even with a DQ in A",
        )
    }
}

class BackupTimesTest {
    private fun t(s: String) = SwimTime.parse(s)

    @Test fun officialTimeFromWatches() {
        assertNull(BackupTimes.official(emptyList()))
        assertEquals(t("1:02.34"), BackupTimes.official(listOf(t("1:02.34"))))
        assertEquals(t("1:02.35"), BackupTimes.official(listOf(t("1:02.34"), t("1:02.37"))), "average 1:02.355 → .35 (thousandths dropped)")
        assertEquals(t("1:02.40"), BackupTimes.official(listOf(t("1:02.51"), t("1:02.40"), t("1:02.33"))), "the middle of three")
        assertEquals(t("1:02.40"), BackupTimes.official(listOf(t("1:02.40"), t("1:02.90"), t("1:02.40"))), "two agree")
    }

    @Test fun atMostThreeWatches() {
        assertFailsWith<IllegalArgumentException> {
            dev.neomeet.core.Fixtures.result("a", "1:00.00").copy(watches = List(4) { t("1:00.00") })
        }
    }
}

class DqReasonsTest {
    private fun event(stroke: dev.neomeet.core.model.Stroke, relay: Boolean = false) = dev.neomeet.core.model.Event(
        dev.neomeet.core.model.EventId("e"), 1, dev.neomeet.core.model.EventGender.FEMALE, dev.neomeet.core.model.AgeGroup.OPEN,
        if (relay) 200 else 100, stroke, isRelay = relay,
    )

    @Test fun reasonsFitTheEvent() {
        val breast = DqReasons.forEvent(event(dev.neomeet.core.model.Stroke.BREASTSTROKE))
        assertEquals("Breaststroke: one-hand touch", breast.first())
        assertTrue(breast.none { it.startsWith("Butterfly") || it.startsWith("Relay") })
        assertTrue("False start" in breast)
        val im = DqReasons.forEvent(event(dev.neomeet.core.model.Stroke.MEDLEY))
        assertTrue(im.any { it.startsWith("Butterfly") } && im.first().startsWith("Individual medley"))
        val medleyRelay = DqReasons.forEvent(event(dev.neomeet.core.model.Stroke.MEDLEY, relay = true))
        assertEquals("Relay: early take-off", medleyRelay.first())
        assertTrue(medleyRelay.none { it.startsWith("Individual medley") })
        assertEquals(DqReasons.forEvent(event(dev.neomeet.core.model.Stroke.FREESTYLE)).size, DqReasons.forEvent(event(dev.neomeet.core.model.Stroke.FREESTYLE)).toSet().size)
    }
}
