package dev.neomeet.core.io

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.RecordId
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.SwimRecord
import dev.neomeet.core.time.SwimTime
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
        val lines = text.lineSequence().map { it.trimEnd('\r') }.filter { it.isNotBlank() }.toList()
        if (lines.isEmpty()) return ReadResult(emptyList(), listOf("The file is empty"))
        val header = split(lines.first()).map { it.trim().lowercase() }
        val missing = HEADER.take(9).filter { it !in header }
        if (missing.isNotEmpty()) return ReadResult(emptyList(), listOf("The first line must name the columns; missing: ${missing.joinToString(", ")}"))
        val records = mutableListOf<SwimRecord>()
        val problems = mutableListOf<String>()
        lines.drop(1).forEachIndexed { i, line ->
            val cells = split(line)
            fun cell(name: String) = header.indexOf(name).takeIf { it >= 0 }?.let { cells.getOrNull(it)?.trim() }.orEmpty()
            val record = runCatching {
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
                SwimRecord(
                    newId(), cell("set").ifEmpty { error("set is empty") }, gender,
                    AgeGroup(cell("min_age").takeIf { it.isNotEmpty() }?.toInt(), cell("max_age").takeIf { it.isNotEmpty() }?.toInt()),
                    cell("distance").toIntOrNull() ?: error("distance must be a number"), stroke, relay, course, time,
                    cell("holder"), cell("team"), cell("date").takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                )
            }
            record.onSuccess { records += it }.onFailure { problems += "Line ${i + 2}: ${it.message}" }
        }
        return ReadResult(records, problems)
    }

    fun write(records: List<SwimRecord>): String = buildString {
        appendLine(HEADER.joinToString(","))
        records.forEach { r ->
            val stroke = when (r.stroke) {
                Stroke.FREESTYLE -> "free"; Stroke.BACKSTROKE -> "back"; Stroke.BREASTSTROKE -> "breast"; Stroke.BUTTERFLY -> "fly"; Stroke.MEDLEY -> "IM"
            }
            val gender = when (r.gender) { EventGender.FEMALE -> "F"; EventGender.MALE -> "M"; EventGender.MIXED -> "X" }
            appendLine(
                listOf(
                    r.set, gender, r.ageGroup.minAge?.toString().orEmpty(), r.ageGroup.maxAge?.toString().orEmpty(), r.distance.toString(), stroke,
                    if (r.isRelay) "yes" else "no", r.course.name, r.time.format(), r.holder, r.team, r.date?.toString().orEmpty(),
                ).joinToString(",") { quote(it) },
            )
        }
    }

    private fun quote(s: String) = if (s.any { it == ',' || it == '"' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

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
