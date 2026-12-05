package dev.onemeet.core.time

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DateStyleTest {
    private val date = LocalDate(2026, 3, 7)

    @Test fun formats() {
        assertEquals("2026-03-07", DateStyle.ISO.format(date))
        assertEquals("03/07/2026", DateStyle.MONTH_FIRST.format(date))
        assertEquals("07/03/2026", DateStyle.DAY_FIRST.format(date))
    }

    @Test fun parsesItsOwnFormAndYearFirstAlways() {
        for (style in DateStyle.entries) {
            assertEquals(date, style.parse(style.format(date)), "$style round trip")
            assertEquals(date, style.parse(" 2026-3-7 "), "$style reads year first")
            assertEquals(date, style.parse("2026/03/07"))
        }
        assertEquals(date, DateStyle.MONTH_FIRST.parse("3/7/2026"))
        assertEquals(date, DateStyle.DAY_FIRST.parse("7.3.2026"))
        assertEquals(LocalDate(2026, 12, 31), DateStyle.MONTH_FIRST.parse("12-31-2026"))
    }

    @Test fun rejectsWhatIsntADate() {
        assertNull(DateStyle.ISO.parse("07/03/2026"), "ambiguous without a day-or-month-first style")
        assertNull(DateStyle.MONTH_FIRST.parse("31/12/2026"), "no month 31")
        assertNull(DateStyle.DAY_FIRST.parse("1/2/26"), "two-digit years aren't guessed")
        assertNull(DateStyle.DAY_FIRST.parse("30/02/2026"))
        assertNull(DateStyle.ISO.parse("tomorrow"))
        assertEquals("Use the form DD/MM/YYYY, e.g. 31/12/2026", DateStyle.DAY_FIRST.hint)
    }

    @Test fun countryDefaults() {
        assertEquals(DateStyle.MONTH_FIRST, DateStyle.forCountry("US"))
        assertEquals(DateStyle.DAY_FIRST, DateStyle.forCountry("gb"))
        assertEquals(DateStyle.ISO, DateStyle.forCountry("JP"))
        assertEquals(DateStyle.ISO, DateStyle.forCountry(""))
    }
}
