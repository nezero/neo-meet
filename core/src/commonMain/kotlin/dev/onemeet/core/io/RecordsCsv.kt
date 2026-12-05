package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.RecordId
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.SwimRecord
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/**
 * Records as CSV, one per line, with this header (columns in any order; extra columns ignored):
 * `set,gender,min_age,max_age,distance,stroke,relay,course,time,holder,team,date`.
 * gender F/M/X; ages empty for no limit; stroke free/back/breast/fly/IM; relay yes/no; course SCY/SCM/LCM;
 * time like 1:02.34; date YYYY-MM-DD (optional). Fields may be quoted ("Adams, Ava").
 */
object RecordsCsv {
    val HEADER = listOf("set", "gender", "min_age", "max_age", "distance", "stroke", "relay", "course", "time", "holder", "team", "date")

    data class ReadResult(val records: List<SwimRecord>, val problems: List<String>)

    fun read(text: String, newId: () -> RecordId): ReadResult {
        val (records, problems) = readRows(text, HEADER, required = 9) { cell ->
            val swim = swim(cell)
            SwimRecord(
                newId(), swim.set, swim.gender, swim.ageGroup, swim.distance, swim.stroke, swim.relay, swim.course, swim.time,
                cell("holder"), cell("team"), cell("date").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
            )
        }
        return ReadResult(records, problems)
    }

    fun write(records: List<SwimRecord>): String = buildString {
        appendLine(HEADER.joinToString(","))
        records.forEach { r ->
            appendLine(
                (swimCells(r.set, r.gender, r.ageGroup, r.distance, r.stroke, r.isRelay, r.course, r.time) + listOf(r.holder, r.team, r.date?.toString().orEmpty()))
                    .joinToString(",") { quote(it) },
            )
        }
    }

    /** The columns a record and a standard share, read from one line. */
    internal class Swim(
        val set: String, val gender: EventGender, val ageGroup: AgeGroup, val distance: Int, val stroke: Stroke,
        val relay: Boolean, val course: Course, val time: SwimTime,
    )

    internal fun swim(cell: (String) -> String): Swim {
        val gender = when (cell("gender").uppercase()) {
            "F", "W", "G", "FEMALE" -> EventGender.FEMALE
            "M", "B", "MALE" -> EventGender.MALE
            "X", "MIXED" -> EventGender.MIXED
            else -> error("gender must be F, M or X")
        }
        val stroke = when (cell("stroke").lowercase()) {
            "free", "freestyle", "fr" -> Stroke.FREESTYLE
            "back", "backstroke", "bk" -> Stroke.BACKSTROKE
            "breast", "breaststroke", "br" -> Stroke.BREASTSTROKE
            "fly", "butterfly", "fl" -> Stroke.BUTTERFLY
            "im", "medley" -> Stroke.MEDLEY
            else -> error("unknown stroke \"${cell("stroke")}\"")
        }
        val relay = when (cell("relay").lowercase()) { "", "no", "n", "false", "0" -> false; "yes", "y", "true", "1" -> true; else -> error("relay must be yes or no") }
        val course = Course.entries.firstOrNull { it.name == cell("course").uppercase() } ?: error("course must be SCY, SCM or LCM")
        val time = SwimTime.parseOrNull(cell("time")) ?: error("\"${cell("time")}\" isn't a time")
        return Swim(
            cell("set").ifEmpty { error("set is empty") }, gender,
            AgeGroup(cell("min_age").takeIf { it.isNotEmpty() }?.toInt(), cell("max_age").takeIf { it.isNotEmpty() }?.toInt()),
            cell("distance").toIntOrNull() ?: error("distance must be a number"), stroke, relay, course, time,
        )
    }

    internal fun swimCells(set: String, g: EventGender, age: AgeGroup, distance: Int, s: Stroke, relay: Boolean, course: Course, time: SwimTime): List<String> {
        val stroke = when (s) {
            Stroke.FREESTYLE -> "free"; Stroke.BACKSTROKE -> "back"; Stroke.BREASTSTROKE -> "breast"; Stroke.BUTTERFLY -> "fly"; Stroke.MEDLEY -> "IM"
        }
        val gender = when (g) { EventGender.FEMALE -> "F"; EventGender.MALE -> "M"; EventGender.MIXED -> "X" }
        return listOf(set, gender, age.minAge?.toString().orEmpty(), age.maxAge?.toString().orEmpty(), distance.toString(), stroke, if (relay) "yes" else "no", course.name, time.format())
    }

    /** Reads lines of [header]-named columns (the first [required] of them required) with [row]. */
    internal fun <T> readRows(text: String, header: List<String>, required: Int, row: ((String) -> String) -> T): Pair<List<T>, List<String>> {
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return emptyList<T>() to listOf("The file is empty")
        val names = split(lines.first()).map { it.trim().lowercase() }
        val missing = header.take(required).filter { it !in names }
        if (missing.isNotEmpty()) return emptyList<T>() to listOf("The first line must name the columns; missing: ${missing.joinToString(", ")}")
        val rows = mutableListOf<T>()
        val problems = mutableListOf<String>()
        lines.drop(1).forEachIndexed { i, line ->
            val cells = split(line)
            fun cell(name: String) = names.indexOf(name).takeIf { it >= 0 }?.let { cells.getOrNull(it)?.trim() }.orEmpty()
            runCatching { row(::cell) }.onSuccess { rows += it }.onFailure { problems += "Line ${i + 2}: ${it.message}" }
        }
        return rows to problems
    }

    internal fun quote(s: String) = if (s.any { it == ',' || it == '"' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** Splits one CSV line, honouring quotes ("a, b" and "" for a quote). */
    internal fun split(line: String): List<String> {
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { cells += cell.toString(); cell.clear() }
                else -> cell.append(c)
            }
            i++
        }
        cells += cell.toString()
        return cells
    }
}
