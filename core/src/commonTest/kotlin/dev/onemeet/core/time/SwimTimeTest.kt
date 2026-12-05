package dev.onemeet.core.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SwimTimeTest {

    @Test fun parsesSecondsAndHundredths() = assertEquals(5_987, SwimTime.parse("59.87").hundredths)

    @Test fun parsesMinutes() = assertEquals(6_234, SwimTime.parse("1:02.34").hundredths)

    @Test fun parsesHours() = assertEquals(372_345, SwimTime.parse("1:02:03.45").hundredths)

    @Test fun parsesTenthsAsTenths() = assertEquals(5_980, SwimTime.parse("59.8").hundredths)

    @Test fun parsesWholeSeconds() = assertEquals(5_900, SwimTime.parse("59").hundredths)

    @Test fun trimsWhitespace() = assertEquals(SwimTime.parse("28.10"), SwimTime.parse("  28.10 "))

    @Test fun parsesDigitOnlyQuickEntry() {
        assertEquals(SwimTime.parse("59.87"), SwimTime.parse("5987"))
        assertEquals(SwimTime.parse("1:02.34"), SwimTime.parse("10234"))
        assertEquals(SwimTime.parse("17:45.12"), SwimTime.parse("174512"))
        assertEquals(SwimTime.parse("5.99"), SwimTime.parse("599"))
    }

    @Test fun digitOnlyRejectsSecondsOver59WhenMinutesPresent() = assertNull(SwimTime.parseOrNull("17012"))

    @Test fun rejectsGarbage() {
        listOf("abc", "1:2:3:4.00", "1:60.00", "59.123", "1..2", "1:.50", ":30.00", "-1.00", "12.3a")
            .forEach { assertNull(SwimTime.parseOrNull(it), "expected '$it' to be rejected") }
    }

    @Test fun parseThrowsOnGarbage() {
        assertFailsWith<IllegalArgumentException> { SwimTime.parse("fast") }
    }

    @Test fun blankParsesToNull() = assertNull(SwimTime.parseOrNull("   "))

    @Test fun formatsBelowOneMinute() = assertEquals("59.87", SwimTime(5_987).format())

    @Test fun formatsPadsSecondsAndHundredths() = assertEquals("1:02.05", SwimTime(6_205).format())

    @Test fun formatsSubTenSeconds() = assertEquals("9.05", SwimTime(905).format())

    @Test fun formatsHours() = assertEquals("1:00:00.00", SwimTime(360_000).format())

    @Test fun formatRoundTrips() {
        listOf(0, 1, 99, 100, 5_999, 6_000, 6_001, 59_999, 106_512, 360_001).forEach {
            assertEquals(it, SwimTime.parse(SwimTime(it).format()).hundredths)
        }
    }

    @Test fun seedParsingTreatsNtAndBlankAsNoTime() {
        assertNull(SwimTime.parseSeed("NT").getOrThrow())
        assertNull(SwimTime.parseSeed("nt").getOrThrow())
        assertNull(SwimTime.parseSeed("").getOrThrow())
        assertEquals(SwimTime(2_810), SwimTime.parseSeed("28.10").getOrThrow())
        assertTrue(SwimTime.parseSeed("x").isFailure)
    }

    @Test fun formatSeedRendersNullAsNt() {
        assertEquals("NT", (null as SwimTime?).formatSeed())
        assertEquals("28.10", SwimTime(2_810).formatSeed())
    }

    @Test fun ordersByTime() {
        val times = listOf("1:00.00", "59.99", "1:00.01").map(SwimTime::parse).sorted()
        assertEquals(listOf("59.99", "1:00.00", "1:00.01"), times.map { it.format() })
    }

    @Test fun arithmetic() {
        assertEquals(SwimTime.parse("1:00.50"), SwimTime.parse("30.25") + SwimTime.parse("30.25"))
        assertEquals(SwimTime.parse("29.75"), SwimTime.parse("1:00.00") - SwimTime.parse("30.25"))
    }

    @Test fun rejectsNegative() {
        assertFailsWith<IllegalArgumentException> { SwimTime(-1) }
        assertFailsWith<IllegalArgumentException> { SwimTime.parse("10.00") - SwimTime.parse("20.00") }
    }

    @Test fun ofBuildsFromComponents() {
        assertEquals(SwimTime.parse("2:03.45"), SwimTime.of(2, 3, 45))
        assertFailsWith<IllegalArgumentException> { SwimTime.of(1, 60, 0) }
        assertFailsWith<IllegalArgumentException> { SwimTime.of(0, 1, 100) }
    }

    @Test fun fromSecondsRounds() {
        assertEquals(SwimTime(5_988), SwimTime.fromSeconds(59.876))
        assertFailsWith<IllegalArgumentException> { SwimTime.fromSeconds(Double.NaN) }
    }
}
