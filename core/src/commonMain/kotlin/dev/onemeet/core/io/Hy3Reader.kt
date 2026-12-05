package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.time.SwimTime

/**
 * Reads Hy-Tek `.hy3` entry files (as exported by Team Manager). Column positions follow the
 * open-source hytek-parser (SwimComm), 1-based:
 * - C1 team: code 3–7, name 8–37, LSC 54–55.
 * - D1 swimmer: gender 3, swimmer id 4–8, last 9–28, first 29–48, preferred 49–68, USA Swimming id 70–83, birth date 89–96 (MMDDYYYY).
 * - E1 entry: swimmer id 4–8, event gender 14 / gender-age 15, distance 16–21, stroke 22 (A–E or 1–5),
 *   ages 23–25 and 26–28, event number 39–42, seed time 52–59 (seconds, e.g. 65.32), seed course 60, exhibition 84 = X.
 * - F1 relay: team 3–7, letter 8, then the event and seed fields as in E1.
 * - F3 relay swimmers: eight slots of 13 columns: swimmer id at 4+13n (5 long), leg at 15+13n.
 * The two checksum digits at the end of each line are ignored.
 */
object Hy3Reader {
    fun read(text: String): EntryFile {
        var meetName: String? = null
        var team: String? = null
        val teams = mutableListOf<ImportedTeam>()
        val athletes = mutableListOf<ImportedAthlete>()
        val entries = mutableListOf<ImportedEntry>()
        val problems = mutableListOf<String>()
        var relay: ImportedEntry.Relay? = null

        fun finishRelay() {
            relay?.let { entries += it }
            relay = null
        }

        text.lineSequence().forEachIndexed { index, line ->
            val type = line.take(2)
            if (type != "F3") finishRelay()
            when (type) {
                "B1" -> meetName = line.field(3, 45).ifEmpty { null }
                "C1" -> {
                    val code = line.field(3, 5)
                    team = code
                    teams += ImportedTeam(code, line.field(8, 30).ifEmpty { code }, line.field(54, 2).ifEmpty { null })
                }
                "D1" -> {
                    val gender = gender(line.field(3, 1))
                    val first = line.field(29, 20)
                    val last = line.field(9, 20)
                    if (gender == null || first.isEmpty() || last.isEmpty() || team == null) {
                        problems += "Line ${index + 1}: a swimmer without a name, gender or team"
                    } else {
                        athletes += ImportedAthlete(
                            key = "id:" + line.field(4, 5), teamCode = team!!, firstName = first, lastName = last, gender = gender,
                            birthDate = mmddyyyy(line.field(89, 8)), preferredName = line.field(49, 20).ifEmpty { null },
                            registrationId = line.field(70, 14).ifEmpty { null },
                        )
                    }
                }
                "E1" -> {
                    val event = event(line, isRelay = false)
                    if (event == null) problems += "Line ${index + 1}: an entry whose event can't be read"
                    else entries += ImportedEntry.Individual(
                        event, "id:" + line.field(4, 5), time(line.field(52, 8)), courseCode(line.field(60, 1)), line.field(84, 1) == "X",
                    )
                }
                "F1" -> {
                    val event = event(line, isRelay = true)
                    val letter = line.field(8, 1).firstOrNull()
                    if (event == null || letter == null) problems += "Line ${index + 1}: a relay whose event or letter can't be read"
                    else relay = ImportedEntry.Relay(event, line.field(3, 5), letter, time(line.field(52, 8)), courseCode(line.field(60, 1)))
                }
                "F3" -> relay = relay?.let { r ->
                    val slots = (0 until 8).mapNotNull { n ->
                        val id = line.field(4 + 13 * n, 5).toIntOrNull() ?: return@mapNotNull null
                        val leg = line.field(15 + 13 * n, 1).toIntOrNull() ?: return@mapNotNull null
                        leg to "id:$id"
                    }
                    val legs = slots.filter { it.first in 1..4 }.sortedBy { it.first }.map { it.second }
                    val alternates = slots.filter { it.first > 4 }.sortedBy { it.first }.map { it.second }
                    r.copy(legs = r.legs + legs, alternates = r.alternates + alternates)
                }
            }
        }
        finishRelay()
        return EntryFile(meetName, teams, athletes, entries, problems)
    }

    private fun gender(code: String): Gender? = when (code.uppercase()) {
        "F", "W", "G" -> Gender.FEMALE
        "M", "B" -> Gender.MALE
        else -> null
    }

    private fun event(line: String, isRelay: Boolean): ImportedEvent? {
        val gender = when (line.field(14, 1).ifEmpty { line.field(15, 1) }.uppercase()) {
            "F", "W", "G" -> EventGender.FEMALE
            "M", "B" -> EventGender.MALE
            "X" -> EventGender.MIXED
            else -> return null
        }
        val distance = line.field(16, 6).toDoubleOrNull()?.toInt()?.takeIf { it > 0 } ?: return null
        val stroke = when (line.field(22, 1).uppercase()) {
            "A", "1" -> Stroke.FREESTYLE
            "B", "2" -> Stroke.BACKSTROKE
            "C", "3" -> Stroke.BREASTSTROKE
            "D", "4" -> Stroke.BUTTERFLY
            "E", "5" -> Stroke.MEDLEY
            else -> return null
        }
        val min = line.field(23, 3).toIntOrNull()?.takeIf { it > 0 }
        val max = line.field(26, 3).toIntOrNull()?.takeIf { it in 1..98 }
        return ImportedEvent(line.field(39, 4).toIntOrNull(), gender, AgeGroup(min, max), distance, stroke, isRelay)
    }

    /** Seconds with hundredths ("65.32"); blank, 0 or NT means no time. */
    private fun time(text: String): SwimTime? {
        val seconds = text.toDoubleOrNull() ?: return SwimTime.parseOrNull(text)
        return if (seconds <= 0.0) null else SwimTime.fromSeconds(seconds)
    }
}
