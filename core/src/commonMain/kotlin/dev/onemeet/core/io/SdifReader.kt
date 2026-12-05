package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.time.SwimTime

/**
 * Reads SDIF v3 (`.cl2`, `.sd3`) entry files, following the USA Swimming / USMS specification
 * ("Standard Data Interchange Format", version 3.0, 1998). Columns are 1-based start/length:
 * - C1 team: TEAM code 12/6 (2-letter LSC + team code), name 18/30.
 * - D0 individual event: name 12/28 ("Last, First M"), USS# 40/12, birth date 56/8, sex 66, event sex 67,
 *   distance 68/4, stroke 72 (1–5), event number 73/4, event age 77/4 ("UN10", "1112", "13OV", "UNOV"),
 *   seed time 89/8, course 97. A D0 without event fields is a relay-only swimmer.
 * - D3: preferred first name 17/15 (for the D0 before it).
 * - E0 relay event: letter 12, team 13/6, event sex 21, distance 22/4, stroke 26 (6 free, 7 medley relay),
 *   event number 27/4, event age 31/4, seed time 46/8, course 54.
 * - F0 relay swimmer: team 16/6, letter 22, name 23/28, USS# 51/12, birth date 66/8, sex 76,
 *   leg order 77 (prelims) and 79 (finals): 1–4 = leg, A = alternate, 0 = not swimming.
 */
object SdifReader {
    fun read(text: String): EntryFile {
        var meetName: String? = null
        var team: String? = null
        val teams = mutableListOf<ImportedTeam>()
        val athletes = linkedMapOf<String, ImportedAthlete>()
        val entries = mutableListOf<ImportedEntry>()
        val problems = mutableListOf<String>()
        var lastAthlete: String? = null
        var relay: ImportedEntry.Relay? = null
        val legs = mutableListOf<Pair<Int, String>>()
        val alternates = mutableListOf<String>()

        fun finishRelay() {
            relay?.let { entries += it.copy(legs = legs.sortedBy { l -> l.first }.map { l -> l.second }, alternates = alternates.toList()) }
            relay = null
            legs.clear()
            alternates.clear()
        }

        /** Adds (or finds) the swimmer named on a D0 or F0 record; returns their key. */
        fun athlete(line: String, teamCode: String, nameAt: Int, ussAt: Int, birthAt: Int, sexAt: Int, index: Int): String? {
            val (last, first) = splitName(line.field(nameAt, 28)) ?: run {
                problems += "Line ${index + 1}: a swimmer without a name"
                return null
            }
            val gender = when (line.field(sexAt, 1).uppercase()) {
                "F" -> Gender.FEMALE
                "M" -> Gender.MALE
                else -> null
            } ?: run {
                problems += "Line ${index + 1}: $first $last has no gender"
                return null
            }
            val uss = line.field(ussAt, 12).ifEmpty { null }
            val birth = mmddyyyy(line.field(birthAt, 8))
            val key = uss?.let { "uss:$it" } ?: "name:$last,$first,$birth"
            athletes.getOrPut(key) { ImportedAthlete(key, teamCode, first, last, gender, birth, registrationId = uss) }
            return key
        }

        text.lineSequence().forEachIndexed { index, line ->
            val type = line.take(2)
            if (type != "F0") finishRelay()
            when (type) {
                "B1" -> meetName = line.field(12, 30).ifEmpty { null }
                "C1" -> {
                    val raw = line.field(12, 6)
                    val code = raw.drop(2).trim().ifEmpty { raw }
                    team = code
                    teams += ImportedTeam(code, line.field(18, 30).ifEmpty { code }, raw.take(2).trim().ifEmpty { null })
                }
                "D0" -> {
                    val t = team ?: run { problems += "Line ${index + 1}: a swimmer before any team"; return@forEachIndexed }
                    val key = athlete(line, t, 12, 40, 56, 66, index) ?: return@forEachIndexed
                    lastAthlete = key
                    if (line.field(67, 1).isNotEmpty()) {
                        val event = event(line, sexAt = 67, distanceAt = 68, strokeAt = 72, numberAt = 73, ageAt = 77)
                        if (event == null || event.isRelay) problems += "Line ${index + 1}: an entry whose event can't be read"
                        else entries += ImportedEntry.Individual(event, key, time(line.field(89, 8)), courseCode(line.field(97, 1)))
                    }
                }
                "D3" -> lastAthlete?.let { key ->
                    line.field(17, 15).ifEmpty { null }?.let { preferred -> athletes[key] = athletes.getValue(key).copy(preferredName = preferred) }
                }
                "E0" -> {
                    val event = event(line, sexAt = 21, distanceAt = 22, strokeAt = 26, numberAt = 27, ageAt = 31)
                    val letter = line.field(12, 1).firstOrNull()
                    val raw = line.field(13, 6)
                    if (event == null || !event.isRelay || letter == null) problems += "Line ${index + 1}: a relay whose event or letter can't be read"
                    else relay = ImportedEntry.Relay(event, raw.drop(2).trim().ifEmpty { raw }, letter, time(line.field(46, 8)), courseCode(line.field(54, 1)))
                }
                "F0" -> if (relay != null) {
                    val key = athlete(line, relay!!.teamCode, 23, 51, 66, 76, index) ?: return@forEachIndexed
                    val order = line.field(79, 1).takeIf { it.isNotEmpty() && it != "0" } ?: line.field(77, 1)
                    when {
                        order.uppercase() == "A" -> alternates += key
                        order.toIntOrNull() in 1..4 -> legs += order.toInt() to key
                    }
                }
            }
        }
        finishRelay()
        return EntryFile(meetName, teams, athletes.values.toList(), entries, problems)
    }

    /** "Adams, Ava M" → ("Adams", "Ava"): a trailing single-letter middle initial is dropped. */
    internal fun splitName(name: String): Pair<String, String>? {
        val last = name.substringBefore(',').trim()
        val rest = name.substringAfter(',', "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val first = (if (rest.size > 1 && rest.last().trimEnd('.').length == 1) rest.dropLast(1) else rest).joinToString(" ")
        return if (last.isEmpty() || first.isEmpty()) null else last to first
    }

    private fun event(line: String, sexAt: Int, distanceAt: Int, strokeAt: Int, numberAt: Int, ageAt: Int): ImportedEvent? {
        val gender = when (line.field(sexAt, 1).uppercase()) {
            "F" -> EventGender.FEMALE
            "M" -> EventGender.MALE
            "X" -> EventGender.MIXED
            else -> return null
        }
        val distance = line.field(distanceAt, 4).toIntOrNull()?.takeIf { it > 0 } ?: return null
        val (stroke, relay) = when (line.field(strokeAt, 1)) {
            "1" -> Stroke.FREESTYLE to false
            "2" -> Stroke.BACKSTROKE to false
            "3" -> Stroke.BREASTSTROKE to false
            "4" -> Stroke.BUTTERFLY to false
            "5" -> Stroke.MEDLEY to false
            "6" -> Stroke.FREESTYLE to true
            "7" -> Stroke.MEDLEY to true
            else -> return null
        }
        val age = line.field(ageAt, 4).uppercase()
        if (age.length != 4) return null
        val min = age.take(2).let { if (it == "UN") null else it.toIntOrNull()?.takeIf { a -> a > 0 } ?: return null }
        val max = age.drop(2).let { if (it == "OV") null else it.toIntOrNull() ?: return null }
        return ImportedEvent(line.field(numberAt, 4).toIntOrNull(), gender, AgeGroup(min, max), distance, stroke, relay)
    }

    /** mm:ss.ss, or blank / NT / NS / DQ … (no time). */
    private fun time(text: String): SwimTime? = SwimTime.parseOrNull(text.trim())?.takeIf { it.hundredths > 0 }
}
