package dev.neomeet.core.model

/** Pool course. The single-letter code matches the one used in SDIF / Hy-Tek files. */
enum class Course(val code: Char, val poolLength: Int, val unitLabel: String) {
    /** Short course yards (25 yd). */
    SCY('Y', 25, "Yard"),

    /** Short course meters (25 m). */
    SCM('S', 25, "Meter"),

    /** Long course meters (50 m). */
    LCM('L', 50, "Meter");

    val isYards: Boolean get() = this == SCY

    companion object {
        fun fromCode(code: Char): Course? = entries.firstOrNull { it.code == code.uppercaseChar() }
    }
}
