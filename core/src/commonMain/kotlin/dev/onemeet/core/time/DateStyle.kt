package dev.onemeet.core.time

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/**
 * How dates are typed and shown. Whatever the style, a date written year first (`2026-12-31`) is always
 * understood; the separator can be `-`, `/` or `.`, and days and months can have one digit.
 */
enum class DateStyle(val label: String, val pattern: String) {
    /** 2026-12-31 */
    ISO("2026-12-31", "YYYY-MM-DD"),

    /** 12/31/2026, as in the United States. */
    MONTH_FIRST("12/31/2026", "MM/DD/YYYY"),

    /** 31/12/2026, as in most of the world. */
    DAY_FIRST("31/12/2026", "DD/MM/YYYY"),
    ;

    fun format(date: LocalDate): String {
        val d = date.day.toString().padStart(2, '0')
        val m = date.month.number.toString().padStart(2, '0')
        return when (this) {
            ISO -> date.toString()
            MONTH_FIRST -> "$m/$d/${date.year}"
            DAY_FIRST -> "$d/$m/${date.year}"
        }
    }

    /** The date in [text], or `null` if it isn't one (years need four digits). */
    fun parse(text: String): LocalDate? {
        val t = text.trim()
        YEAR_FIRST.matchEntire(t)?.let { m ->
            val (y, mo, d) = m.destructured
            return date(y.toInt(), mo.toInt(), d.toInt())
        }
        val m = YEAR_LAST.matchEntire(t) ?: return null
        val (a, b, y) = m.destructured
        return when (this) {
            ISO -> null
            MONTH_FIRST -> date(y.toInt(), a.toInt(), b.toInt())
            DAY_FIRST -> date(y.toInt(), b.toInt(), a.toInt())
        }
    }

    /** "Use the form MM/DD/YYYY, e.g. 12/31/2026". */
    val hint: String get() = "Use the form $pattern, e.g. $label"

    companion object {
        private val YEAR_FIRST = Regex("""^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})$""")
        private val YEAR_LAST = Regex("""^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})$""")

        private fun date(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate(year, month, day) }.getOrNull()

        /**
         * The usual style in a country (ISO 3166 code, e.g. "US"): month first in the United States and a few
         * others, year first in East Asia and a few others, otherwise day first.
         */
        fun forCountry(country: String): DateStyle = when (country.uppercase()) {
            "US", "PH", "FM", "MH", "PW", "BZ" -> MONTH_FIRST
            "CN", "JP", "KR", "KP", "TW", "HU", "LT", "MN", "SE", "CA", "IR" -> ISO
            "" -> ISO
            else -> DAY_FIRST
        }
    }
}
