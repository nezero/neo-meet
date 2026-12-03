package dev.neomeet.core.io

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/**
 * Entries from a spreadsheet saved as CSV, one entry per line. The first line names the
 * columns (any order, extra columns ignored):
 * `team,last_name,first_name,gender,birth_date,event,seed_time` are required;
 * `team_name,preferred_name,registration_id,seed_course,exhibition,relay,leg1,leg2,leg3,leg4` are optional.
 * `event` is the meet's event number; gender F/M; birth date YYYY-MM-DD or MM/DD/YYYY; seed time
 * like 1:02.34, empty or NT for no time; seed course SCY/SCM/LCM (or Y/S/L); exhibition yes/no.
 * A swimmer's details are repeated on each of their lines.
 *
 * A line with a `relay` letter (A, B…) is a relay entry for its team: the swimmer columns stay empty and
 * `leg1`–`leg4` name the swimmers in order, as `Last, First` or `First Last` (optional). A leg is matched to
 * a swimmer of the team elsewhere in the file, or else to one already in the meet.
 */
object EntriesCsv {
    val REQUIRED = listOf("team", "last_name", "first_name", "gender", "birth_date", "event", "seed_time")
    val OPTIONAL = listOf("team_name", "preferred_name", "registration_id", "seed_course", "exhibition", "relay", "leg1", "leg2", "leg3", "leg4")

    /** A relay line, before its legs are matched to swimmers (they may come later in the file). */
    private class RelayLine(val team: String, val letter: Char, val number: Int, val seed: SwimTime?, val course: Course?, val legs: List<Pair<String, String>>)

    fun read(text: String): EntryFile {
        val teams = linkedMapOf<String, ImportedTeam>()
        val athletes = linkedMapOf<String, ImportedAthlete>()
        val relayLines = mutableListOf<RelayLine>()
        val (rows, problems) = RecordsCsv.readRows(text, REQUIRED + OPTIONAL, required = REQUIRED.size) { cell ->
            val team = cell("team").uppercase().ifEmpty { error("team is empty") }
            val relay = cell("relay").uppercase()
            if (relay.isNotEmpty()) {
                val letter = relay.singleOrNull()?.takeIf { it in 'A'..'Z' } ?: error("relay must be a letter, like A")
                val number = cell("event").removePrefix("#").toIntOrNull()?.takeIf { it > 0 } ?: error("event must be the meet's event number")
                val seed = seedTime(cell("seed_time"))
                teams.getOrPut(team) { ImportedTeam(team, cell("team_name").ifEmpty { team }, null) }
                val legs = (1..4).map { cell("leg$it") }.filter { it.isNotEmpty() }.map(::legName)
                relayLines += RelayLine(team, letter, number, seed, if (seed == null) null else course(cell("seed_course")), legs)
                return@readRows null
            }
            val gender = when (cell("gender").uppercase()) {
                "F", "W", "G", "FEMALE" -> Gender.FEMALE
                "M", "B", "MALE" -> Gender.MALE
                else -> error("gender must be F or M")
            }
            val birth = date(cell("birth_date")) ?: error("birth date \"${cell("birth_date")}\" must be YYYY-MM-DD or MM/DD/YYYY")
            val last = cell("last_name").ifEmpty { error("last name is empty") }
            val first = cell("first_name").ifEmpty { error("first name is empty") }
            val number = cell("event").removePrefix("#").toIntOrNull()?.takeIf { it > 0 } ?: error("event must be the meet's event number")
            val seed = seedTime(cell("seed_time"))
            val course = course(cell("seed_course"))
            val exhibition = when (cell("exhibition").lowercase()) { "", "no", "n", "false", "0" -> false; "yes", "y", "x", "true", "1" -> true; else -> error("exhibition must be yes or no") }
            val key = listOf(team, last.lowercase(), first.lowercase(), birth.toString()).joinToString("|")
            teams.getOrPut(team) { ImportedTeam(team, cell("team_name").ifEmpty { team }, null) }
            athletes.getOrPut(key) {
                ImportedAthlete(key, team, first, last, gender, birth, cell("preferred_name").ifEmpty { null }, cell("registration_id").ifEmpty { null })
            }
            val event = ImportedEvent(number, if (gender == Gender.FEMALE) EventGender.FEMALE else EventGender.MALE, AgeGroup.OPEN, 0, Stroke.FREESTYLE, false, byNumberOnly = true)
            ImportedEntry.Individual(event, key, seed, if (seed == null) null else course, exhibition)
        }
        val relays = relayLines.map { line ->
            val legKeys = line.legs.map { (first, last) ->
                athletes.values.firstOrNull { it.teamCode == line.team && it.firstName.equals(first, true) && it.lastName.equals(last, true) }?.key
                    // Not in the file: a name-only swimmer, matched to the meet's swimmers by team and name.
                    ?: listOf(line.team, last.lowercase(), first.lowercase(), "").joinToString("|").also { key ->
                        athletes.getOrPut(key) { ImportedAthlete(key, line.team, first, last, Gender.FEMALE, null) }
                    }
            }
            val event = ImportedEvent(line.number, EventGender.MIXED, AgeGroup.OPEN, 0, Stroke.FREESTYLE, true, byNumberOnly = true)
            ImportedEntry.Relay(event, line.team, line.letter, line.seed, line.course, legKeys)
        }
        return EntryFile(null, teams.values.toList(), athletes.values.toList(), rows.filterNotNull() + relays, problems)
    }

    private fun seedTime(text: String): SwimTime? =
        if (text.isEmpty() || text.equals("NT", ignoreCase = true)) null else SwimTime.parseOrNull(text) ?: error("\"$text\" isn't a time")

    private fun course(text: String): Course? =
        if (text.isEmpty()) null else Course.entries.firstOrNull { c -> c.name == text.uppercase() } ?: courseCode(text) ?: error("seed course must be SCY, SCM or LCM")

    /** `Last, First` or `First Last` → first and last name. */
    private fun legName(text: String): Pair<String, String> =
        if (',' !in text && ' ' !in text.trim()) error("relay swimmer \"$text\" needs a first and last name")
        else if (',' in text) text.substringAfter(',').trim() to text.substringBefore(',').trim()
        else text.substringBeforeLast(' ').trim() to text.substringAfterLast(' ').trim()

    private fun date(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()
        ?: Regex("""(\d{1,2})/(\d{1,2})/(\d{4})""").matchEntire(text)?.destructured?.let { (m, d, y) -> runCatching { LocalDate(y.toInt(), m.toInt(), d.toInt()) }.getOrNull() }
}
