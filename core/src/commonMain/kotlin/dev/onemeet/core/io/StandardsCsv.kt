package dev.onemeet.core.io

import dev.onemeet.core.model.StandardId
import dev.onemeet.core.model.TimeStandard

/**
 * Time standards as CSV: the records format without holder, team and date:
 * `set,gender,min_age,max_age,distance,stroke,relay,course,time` (see [RecordsCsv]).
 */
object StandardsCsv {
    val HEADER = RecordsCsv.HEADER.take(9)

    data class ReadResult(val standards: List<TimeStandard>, val problems: List<String>)

    fun read(text: String, newId: () -> StandardId): ReadResult {
        val (standards, problems) = RecordsCsv.readRows(text, HEADER, required = HEADER.size) { cell ->
            val s = RecordsCsv.swim(cell)
            TimeStandard(newId(), s.set, s.gender, s.ageGroup, s.distance, s.stroke, s.relay, s.course, s.time)
        }
        return ReadResult(standards, problems)
    }

    fun write(standards: List<TimeStandard>): String = buildString {
        appendLine(HEADER.joinToString(","))
        standards.forEach { s ->
            appendLine(RecordsCsv.swimCells(s.set, s.gender, s.ageGroup, s.distance, s.stroke, s.isRelay, s.course, s.time).joinToString(",") { RecordsCsv.quote(it) })
        }
    }
}
