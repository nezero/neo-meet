package dev.neomeet.core.time

import kotlin.jvm.JvmInline
import kotlin.math.roundToInt

/**
 * A swim time with hundredth-of-a-second precision, the resolution used by
 * touchpad timing systems and governing-body results files.
 *
 * "No Time" (NT) is modelled as a `null` [SwimTime] rather than a sentinel value.
 */
@JvmInline
value class SwimTime(val hundredths: Int) : Comparable<SwimTime> {

    init {
        require(hundredths >= 0) { "Swim time cannot be negative: $hundredths" }
    }

    val seconds: Double get() = hundredths / 100.0

    override fun compareTo(other: SwimTime): Int = hundredths.compareTo(other.hundredths)

    operator fun plus(other: SwimTime): SwimTime = SwimTime(hundredths + other.hundredths)

    operator fun minus(other: SwimTime): SwimTime = SwimTime(hundredths - other.hundredths)

    /** Formats as `ss.hh` below one minute, `m:ss.hh` below one hour, `h:mm:ss.hh` otherwise. */
    fun format(): String {
        val hours = hundredths / 360_000
        val minutes = (hundredths / 6_000) % 60
        val secs = (hundredths / 100) % 60
        val hund = hundredths % 100
        return when {
            hours > 0 -> "$hours:${minutes.pad2()}:${secs.pad2()}.${hund.pad2()}"
            minutes > 0 -> "$minutes:${secs.pad2()}.${hund.pad2()}"
            else -> "$secs.${hund.pad2()}"
        }
    }

    override fun toString(): String = format()

    companion object {
        private val NO_TIME_TOKENS = setOf("", "NT", "NS", "-")

        fun of(minutes: Int = 0, seconds: Int, hundredths: Int = 0): SwimTime {
            require(minutes >= 0) { "minutes must be >= 0" }
            require(seconds in 0..59 || minutes == 0) { "seconds must be 0..59 when minutes are given" }
            require(hundredths in 0..99) { "hundredths must be 0..99" }
            return SwimTime(minutes * 6_000 + seconds * 100 + hundredths)
        }

        fun fromSeconds(seconds: Double): SwimTime {
            require(seconds >= 0.0 && seconds.isFinite()) { "Invalid seconds: $seconds" }
            return SwimTime((seconds * 100).roundToInt())
        }

        /**
         * Parses a swim time. Accepted forms:
         * - `59.87`, `1:02.34`, `1:02:03.45`, `59.8` (tenths), `59` (whole seconds)
         * - three or more digits only, for fast keyboard entry: the last two digits are hundredths,
         *   the two before are seconds and the rest minutes — `5987` → 59.87, `10234` → 1:02.34.
         *   One or two digits are whole seconds.
         *
         * @throws IllegalArgumentException if the text is not a valid time.
         */
        fun parse(text: String): SwimTime =
            parseOrNull(text) ?: throw IllegalArgumentException("Not a valid swim time: '$text'")

        fun parseOrNull(text: String): SwimTime? {
            val t = text.trim()
            if (t.isEmpty()) return null
            return if (t.length >= 3 && t.all { it.isDigit() }) parseDigits(t) else parsePunctuated(t)
        }

        /** Parses a seed time where blank or `NT` means "no time". Returns `Result.failure` on garbage. */
        fun parseSeed(text: String): Result<SwimTime?> {
            val t = text.trim().uppercase()
            if (t in NO_TIME_TOKENS) return Result.success(null)
            return parseOrNull(t)?.let { Result.success(it) }
                ?: Result.failure(IllegalArgumentException("Not a valid seed time: '$text'"))
        }

        private fun parseDigits(t: String): SwimTime? {
            if (t.length > 8) return null
            val padded = t.padStart(4, '0')
            val hund = padded.takeLast(2).toInt()
            val secs = padded.dropLast(2).takeLast(2).toInt()
            val mins = padded.dropLast(4).ifEmpty { "0" }.toInt()
            if (mins > 0 && secs > 59) return null
            return SwimTime(mins * 6_000 + secs * 100 + hund)
        }

        private fun parsePunctuated(t: String): SwimTime? {
            val dot = t.indexOf('.')
            if (dot != t.lastIndexOf('.')) return null
            val wholePart = if (dot >= 0) t.substring(0, dot) else t
            val fractionPart = if (dot >= 0) t.substring(dot + 1) else ""
            if (fractionPart.length > 2 || !fractionPart.all { it.isDigit() }) return null
            val hund = when (fractionPart.length) {
                0 -> 0
                1 -> fractionPart.toInt() * 10
                else -> fractionPart.toInt()
            }

            val parts = wholePart.split(':')
            if (parts.size > 3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) || it.length > 3 }) return null
            val numbers = parts.map { it.toInt() }
            // Every component after the first is bounded to 0..59.
            if (numbers.drop(1).any { it > 59 }) return null
            val totalSeconds = numbers.fold(0L) { acc, n -> acc * 60 + n }
            val total = totalSeconds * 100 + hund
            if (total > Int.MAX_VALUE) return null
            return SwimTime(total.toInt())
        }
    }
}

/** Formats a nullable seed time, rendering `null` as `NT`. */
fun SwimTime?.formatSeed(): String = this?.format() ?: "NT"

private fun Int.pad2(): String = toString().padStart(2, '0')
