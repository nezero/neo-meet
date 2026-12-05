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
 * The Masters record files Hy-Tek Meet Manager reads (USMS and World Aquatics Masters records): comma-separated
 * lines, the course given by the file's extension (`.scy`, `.scm`, `.lcm`). The file name says which records:
 * `IWRL`/`RWRL` World, `INAT`/`RNAT` National (I = individual, R = relay); others are named after the file.
 *
 * - Individual, national: `WOMEN,25-29,50 M. FREE,SARA SHAND, 08-18-91, 26.68`
 * - Individual, world (adds a country): `WOMEN,25-29, 50 M. FREE,SARA SHAND,USA ,08-18-91, 26.68`
 * - Relay: `WOMEN,200 M. FREE,100-119,OREGON, name, name, name, name, 08-23-92, 1:52.47`
 *
 * Dates are MM-DD-YY (an unknown month and day are dashes); ages are ranges like `25-29` or `360+`.
 * Source: Hy-Tek's "Masters Record File Format" help page.
 */
object MastersRecords {
    private val EXTENSIONS = mapOf("scy" to Course.SCY, "scm" to Course.SCM, "lcm" to Course.LCM)

    /** The course a Masters record file is for, from its name, or `null` if it isn't one. */
    fun courseOf(fileName: String): Course? = EXTENSIONS[fileName.substringAfterLast('.', "").lowercase()]

    /** "World", "National", or the file's name without extension. */
    fun setName(fileName: String): String {
        val base = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
        return when (base.uppercase()) {
            "IWRL", "RWRL" -> "World"
            "INAT", "RNAT" -> "National"
            else -> base.ifBlank { "Masters" }
        }
    }

    fun read(text: String, fileName: String, newId: () -> RecordId): RecordsCsv.ReadResult {
        val course = courseOf(fileName) ?: return RecordsCsv.ReadResult(emptyList(), listOf("$fileName isn't a Masters record file (.scy, .scm or .lcm)"))
        val set = setName(fileName)
        val records = mutableListOf<SwimRecord>()
        val problems = mutableListOf<String>()
        text.lineSequence().map { it.trimEnd('\r') }.forEachIndexed { i, line ->
            if (line.isBlank()) return@forEachIndexed
            runCatching { records += readLine(line, course, set, newId) }.onFailure { problems += "Line ${i + 1}: ${it.message}" }
        }
        return RecordsCsv.ReadResult(records, problems)
    }

    private fun readLine(line: String, course: Course, set: String, newId: () -> RecordId): SwimRecord {
        val f = line.split(',').map { it.trim() }
        require(f.size >= 6) { "expected at least 6 fields" }
        val gender = when (f[0].uppercase()) {
            "WOMEN", "WOMAN", "W", "F", "FEMALE" -> EventGender.FEMALE
            "MEN", "MAN", "M", "MALE" -> EventGender.MALE
            "MIXED", "X" -> EventGender.MIXED
            else -> error("gender must be WOMEN, MEN or MIXED")
        }
        val time = SwimTime.parseOrNull(f.last()) ?: error("\"${f.last()}\" isn't a time")
        val date = date(f[f.size - 2])
        val ageFirst = ageGroup(f[1])
        return if (ageFirst != null) {
            // Individual: gender, ages, swim, name, [country,] date, time.
            val (distance, stroke) = swim(f[2])
            val country = if (f.size >= 7) f[4] else ""
            SwimRecord(newId(), set, gender, ageFirst, distance, stroke, false, course, time, f[3], country, date)
        } else {
            // Relay: gender, swim, summed ages, team, four names, date, time.
            require(f.size >= 6) { "a relay needs its age group, team, date and time" }
            val (distance, stroke) = swim(f[1])
            val ages = ageGroup(f[2]) ?: error("\"${f[2]}\" isn't an age group")
            val names = f.subList(4, f.size - 2).filter { it.isNotEmpty() }
            SwimRecord(newId(), set, gender, ages, distance, stroke, true, course, time, names.joinToString(", "), f[3], date)
        }
    }

    /** `50 M. FREE`, `200 Y. IM`, `400 M MEDLEY`. */
    private fun swim(text: String): Pair<Int, Stroke> {
        val m = Regex("""^(\d+)\s*(?:[MY]\.?)?\s*([A-Z. ]+)$""").matchEntire(text.uppercase().trim()) ?: error("\"$text\" isn't a swim like 50 M. FREE")
        val stroke = when (m.groupValues[2].replace(".", "").replace(" ", "")) {
            "FREE", "FR", "FREESTYLE" -> Stroke.FREESTYLE
            "BACK", "BK", "BACKSTROKE" -> Stroke.BACKSTROKE
            "BREAST", "BR", "BREASTSTROKE" -> Stroke.BREASTSTROKE
            "FLY", "FL", "BUTTERFLY" -> Stroke.BUTTERFLY
            "IM", "MEDLEY", "INDMEDLEY" -> Stroke.MEDLEY
            else -> error("unknown stroke in \"$text\"")
        }
        return m.groupValues[1].toInt() to stroke
    }

    /** `25-29`, `360+`, `100 & OVER`; `null` if it isn't an age range. */
    internal fun ageGroup(text: String): AgeGroup? {
        val t = text.uppercase().replace(" ", "")
        Regex("""^(\d{1,3})-(\d{1,3})$""").matchEntire(t)?.let { m ->
            val (a, b) = m.groupValues[1].toInt() to m.groupValues[2].toInt()
            return if (a <= b) AgeGroup(a, b) else null
        }
        Regex("""^(\d{1,3})(?:\+|&OVER|&O|ANDOVER)$""").matchEntire(t)?.let { return AgeGroup.andOver(it.groupValues[1].toInt()) }
        return null
    }

    /** MM-DD-YY (or YYYY); `null` when unknown or unreadable. Two-digit years from 50 are 1900s. */
    internal fun date(text: String): LocalDate? {
        val m = Regex("""^(\d{1,2})-(\d{1,2})-(\d{2}|\d{4})$""").matchEntire(text.replace(" ", "")) ?: return null
        val y = m.groupValues[3].toInt().let { if (m.groupValues[3].length == 4) it else if (it >= 50) 1900 + it else 2000 + it }
        return runCatching { LocalDate(y, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
    }
}
