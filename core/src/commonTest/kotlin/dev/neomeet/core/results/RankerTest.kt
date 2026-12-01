package dev.neomeet.core.results

import dev.neomeet.core.Fixtures.entry
import dev.neomeet.core.Fixtures.result
import dev.neomeet.core.time.SwimTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RankerTest {
    private fun List<RankedResult>.summary() = map { "${it.result.entry.id.value}:${it.place ?: "-"}" }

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
