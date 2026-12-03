package dev.neomeet.core.io

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/**
 * Individual entries from a spreadsheet saved as CSV, one entry per line. The first line names the
 * columns (any order, extra columns ignored):
 * `team,last_name,first_name,gender,birth_date,event,seed_time` are required;
 * `team_name,preferred_name,registration_id,seed_course,exhibition` are optional.
 * `event` is the meet's event number; gender F/M; birth date YYYY-MM-DD or MM/DD/YYYY; seed time
 * like 1:02.34, empty or NT for no time; seed course SCY/SCM/LCM (or Y/S/L); exhibition yes/no.
 * A swimmer's details are repeated on each of their lines.
 */
object EntriesCsv {
    val REQUIRED = listOf("team", "last_name", "first_name", "gender", "birth_date", "event", "seed_time")
    val OPTIONAL = listOf("team_name", "preferred_name", "registration_id", "seed_course", "exhibition")

    fun read(text: String): EntryFile {
        val teams = linkedMapOf<String, ImportedTeam>()
        val athletes = linkedMapOf<String, ImportedAthlete>()
        val (entries, problems) = RecordsCsv.readRows(text, REQUIRED + OPTIONAL, required = REQUIRED.size) { cell ->
            val team = cell("team").uppercase().ifEmpty { error("team is empty") }
            val gender = when (cell("gender").uppercase()) {
                "F", "W", "G", "FEMALE" -> Gender.FEMALE
                "M", "B", "MALE" -> Gender.MALE
                else -> error("gender must be F or M")
            }
            val birth = date(cell("birth_date")) ?: error("birth date \"${cell("birth_date")}\" must be YYYY-MM-DD or MM/DD/YYYY")
            val last = cell("last_name").ifEmpty { error("last name is empty") }
            val first = cell("first_name").ifEmpty { error("first name is empty") }
            val number = cell("event").removePrefix("#").toIntOrNull()?.takeIf { it > 0 } ?: error("event must be the meet's event number")
            val seed = cell("seed_time").let { if (it.isEmpty() || it.equals("NT", ignoreCase = true)) null else SwimTime.parseOrNull(it) ?: error("\"$it\" isn't a time") }
            val course = cell("seed_course").let { if (it.isEmpty()) null else Course.entries.firstOrNull { c -> c.name == it.uppercase() } ?: courseCode(it) ?: error("seed course must be SCY, SCM or LCM") }
            val exhibition = when (cell("exhibition").lowercase()) { "", "no", "n", "false", "0" -> false; "yes", "y", "x", "true", "1" -> true; else -> error("exhibition must be yes or no") }
            val key = listOf(team, last.lowercase(), first.lowercase(), birth.toString()).joinToString("|")
            teams.getOrPut(team) { ImportedTeam(team, cell("team_name").ifEmpty { team }, null) }
            athletes.getOrPut(key) {
                ImportedAthlete(key, team, first, last, gender, birth, cell("preferred_name").ifEmpty { null }, cell("registration_id").ifEmpty { null })
            }
            val event = ImportedEvent(number, if (gender == Gender.FEMALE) EventGender.FEMALE else EventGender.MALE, AgeGroup.OPEN, 0, Stroke.FREESTYLE, false, byNumberOnly = true)
            ImportedEntry.Individual(event, key, seed, if (seed == null) null else course, exhibition)
        }
        return EntryFile(null, teams.values.toList(), athletes.values.toList(), entries, problems)
    }

    private fun date(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()
        ?: Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""").matchEntire(text)?.destructured?.let { (m, d, y) -> runCatching { LocalDate(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
}
