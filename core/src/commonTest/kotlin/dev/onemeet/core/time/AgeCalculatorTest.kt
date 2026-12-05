package dev.onemeet.core.time

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AgeCalculatorTest {
    private val birth = LocalDate(2014, 6, 15)

    @Test fun dayBeforeBirthday() = assertEquals(11, AgeCalculator.ageOn(birth, LocalDate(2026, 6, 14)))

    @Test fun onBirthday() = assertEquals(12, AgeCalculator.ageOn(birth, LocalDate(2026, 6, 15)))

    @Test fun laterInYear() = assertEquals(12, AgeCalculator.ageOn(birth, LocalDate(2026, 12, 1)))

    @Test fun earlierMonth() = assertEquals(11, AgeCalculator.ageOn(birth, LocalDate(2026, 1, 31)))

    @Test fun dayOfBirthIsZero() = assertEquals(0, AgeCalculator.ageOn(birth, birth))

    @Test fun leapDayBirthdayInLeapYear() {
        val leap = LocalDate(2012, 2, 29)
        assertEquals(11, AgeCalculator.ageOn(leap, LocalDate(2024, 2, 28)))
        assertEquals(12, AgeCalculator.ageOn(leap, LocalDate(2024, 2, 29)))
    }

    @Test fun leapDayBirthdayInNonLeapYearAgesOnMarchFirst() {
        val leap = LocalDate(2012, 2, 29)
        assertEquals(13, AgeCalculator.ageOn(leap, LocalDate(2026, 3, 1)) - 1)
        assertEquals(13, AgeCalculator.ageOn(leap, LocalDate(2025, 3, 1)))
        assertEquals(12, AgeCalculator.ageOn(leap, LocalDate(2025, 2, 28)))
    }

    @Test fun rejectsDateBeforeBirth() {
        assertFailsWith<IllegalArgumentException> { AgeCalculator.ageOn(birth, LocalDate(2014, 6, 14)) }
    }

    @Test fun leapYears() {
        assertTrue(AgeCalculator.isLeapYear(2024))
        assertTrue(AgeCalculator.isLeapYear(2000))
        assertFalse(AgeCalculator.isLeapYear(1900))
        assertFalse(AgeCalculator.isLeapYear(2026))
    }
}
