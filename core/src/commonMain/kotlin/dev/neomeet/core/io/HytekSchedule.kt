package dev.neomeet.core.io

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Stroke

/** One event of a Hy-Tek event schedule file, as the file has it. */
data class ScheduledEvent(
    val number: Int,
    /** The event's name in Hy-Tek, e.g. "Female 12-13 100 SC Meter Breaststroke". */
    val name: String,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean,
    val round: Round,
    /** For a relay named like "8x50M Free", the number of swimmers (8); `null` when the name doesn't say. */
    val relaySwimmers: Int? = null,
    /** The course the name mentions ("SC Meter", "LC Meter", "Yard"), or `null`. */
    val namedCourse: Course? = null,
)

data class ScheduleFile(val events: List<ScheduledEvent>, val problems: List<String>)

/**
 * Reads the event schedule Hy-Tek Meet Manager writes for timing consoles (`generic.sch`, from Set-up →
 * Timing Console Interface): one event per line, semicolon-separated:
 *
 * `number;name;splits;gender;min age;max age;distance;stroke;I|R;round`
 *
 * e.g. `13;Female 12-13 100 SC Meter Breaststroke;2;F;0;109;100;C;I;F`. Hy-Tek doesn't publish the layout;
 * it was worked out from real files:
 * - splits: the number of 50s (not used);
 * - gender: F, M, or X for mixed;
 * - ages: 0 and 109 mean no limit. Real files leave them at 0;109 even for age-group events, so the age
 *   group is then read from the name ("12-13", "16+", "10 & Under", "15 & Over");
 * - stroke: Hy-Tek's letters, A free, B back, C breast, D fly, E medley (IM or medley relay);
 * - round: F finals, P prelims. A number with a P line has prelims and finals; F alone is a timed final.
 *
 * Lines that can't be read become [ScheduleFile.problems].
 */
object HytekSchedule {
    /** "No upper age limit" in Hy-Tek. */
    const val NO_MAX_AGE = 109

    fun read(text: String): ScheduleFile {
        val problems = mutableListOf<String>()
        data class Line(val lineNo: Int, val event: ScheduledEvent, val roundCode: Char)
        val lines = mutableListOf<Line>()
        text.removePrefix("﻿").lineSequence().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            val lineNo = i + 1
            val f = line.split(';').map { it.trim() }
            fun problem(why: String) { problems += "Line $lineNo (${f.getOrElse(1) { line }}): $why" }
            if (f.size < 10) return@forEachIndexed problem("expected 10 fields separated by ';', found ${f.size}")
            val number = f[0].toIntOrNull()?.takeIf { it > 0 } ?: return@forEachIndexed problem("event number '${f[0]}' isn't a whole number")
            val name = f[1]
            val gender = when (f[3].uppercase()) {
                "F", "W", "G" -> EventGender.FEMALE
                "M", "B" -> EventGender.MALE
                "X" -> EventGender.MIXED
                else -> return@forEachIndexed problem("gender '${f[3]}' isn't F, M or X")
            }
            val min = f[4].toIntOrNull()
            val max = f[5].toIntOrNull()
            if (min == null || max == null || min > max) return@forEachIndexed problem("ages '${f[4]}' to '${f[5]}' aren't an age range")
            val ageGroup = if (min <= 0 && max >= NO_MAX_AGE) ageGroupIn(name) ?: AgeGroup.OPEN
            else AgeGroup(min.takeIf { it > 0 }, max.takeIf { it < NO_MAX_AGE })
            val distance = f[6].toIntOrNull()?.takeIf { it > 0 } ?: return@forEachIndexed problem("distance '${f[6]}' isn't a number")
            val stroke = when (f[7].uppercase()) {
                "A" -> Stroke.FREESTYLE
                "B" -> Stroke.BACKSTROKE
                "C" -> Stroke.BREASTSTROKE
                "D" -> Stroke.BUTTERFLY
                "E" -> Stroke.MEDLEY
                else -> return@forEachIndexed problem("stroke '${f[7]}' isn't A to E")
            }
            val relay = when (f[8].uppercase()) {
                "I" -> false
                "R" -> true
                else -> return@forEachIndexed problem("'${f[8]}' isn't I (individual) or R (relay)")
            }
            val round = f[9].uppercase().singleOrNull()?.takeIf { it == 'F' || it == 'P' }
                ?: return@forEachIndexed problem("round '${f[9]}' isn't F (finals) or P (prelims)")
            val swimmers = if (relay) RELAY_LEGS.find(name)?.groupValues?.get(1)?.toInt() else null
            val event = ScheduledEvent(number, name, gender, ageGroup, distance, stroke, relay, Round.TIMED_FINAL, swimmers, courseIn(name))
            lines += Line(lineNo, event, round)
        }
        val withPrelims = lines.filter { it.roundCode == 'P' }.map { it.event.number }.toSet()
        val events = lines.map { (_, e, code) ->
            e.copy(round = when {
                code == 'P' -> Round.PRELIM
                e.number in withPrelims -> Round.FINAL
                else -> Round.TIMED_FINAL
            })
        }
        return ScheduleFile(events, problems)
    }

    private val RELAY_LEGS = Regex("""\b(\d+)\s*[xX]\s*\d+""")
    private val RANGE = Regex("""(?<![\dxX])(\d{1,2})\s*-\s*(\d{1,2})(?!\d)""")
    private val AND_OVER = Regex("""(?<![\dxX])(\d{1,2})\s*(?:\+|&\s*(?:over|o)\b|and\s+over\b|\s+over\b)""", RegexOption.IGNORE_CASE)
    private val AND_UNDER = Regex("""(?<![\dxX])(\d{1,2})\s*(?:&\s*(?:under|u)\b|and\s+under\b|\s+under\b)""", RegexOption.IGNORE_CASE)

    /** The age group a Hy-Tek event name gives ("Female 12-13 …", "Male 16+ …", "Girls 10 & Under …"), or `null`. */
    fun ageGroupIn(name: String): AgeGroup? {
        RANGE.find(name)?.let { m ->
            val (a, b) = m.destructured
            if (a.toInt() <= b.toInt()) return AgeGroup(a.toInt(), b.toInt())
        }
        AND_UNDER.find(name)?.let { return AgeGroup.andUnder(it.groupValues[1].toInt()) }
        AND_OVER.find(name)?.let { return AgeGroup.andOver(it.groupValues[1].toInt()) }
        return null
    }

    /** The course an event name mentions: "SC Meter" short course meters, "LC Meter" long course, "Yard" yards. */
    fun courseIn(name: String): Course? {
        val n = name.lowercase()
        return when {
            "yard" in n || Regex("""\d\s*y\b""").containsMatchIn(n) -> Course.SCY
            Regex("""\blc\b|long course""").containsMatchIn(n) -> Course.LCM
            Regex("""\bsc\s*(meter|metre|m)\b""").containsMatchIn(n) -> Course.SCM
            else -> null
        }
    }
}
