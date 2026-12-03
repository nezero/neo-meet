package dev.neomeet.app.edit

import dev.neomeet.app.MeetSession
import dev.neomeet.core.io.EntryFile
import dev.neomeet.core.io.ImportedEntry
import dev.neomeet.core.io.ImportedEvent
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId

/**
 * What importing an entry file would change in the meet, worked out before anything is saved, so the
 * user can read it first. Applying it ([MeetEditor.importEntries]) is one undoable action.
 */
data class ImportPlan(
    /** e.g. "AQ entries.hy3". */
    val source: String,
    val newTeams: List<Team>,
    val newAthletes: List<Athlete>,
    /** Swimmers in the file who are already in the meet. */
    val knownAthletes: Int,
    val newEntries: List<Entry>,
    /** Entries already in the meet whose seed time, course, exhibition or relay swimmers changed. */
    val changedEntries: List<Entry>,
    /** Entries already in the meet exactly as in the file. */
    val unchangedEntries: Int,
    /** What wasn't imported, and why, for the user. */
    val skipped: List<String>,
) {
    val isEmpty: Boolean get() = newTeams.isEmpty() && newAthletes.isEmpty() && newEntries.isEmpty() && changedEntries.isEmpty()
}

/** Matches an [EntryFile] against the meet. */
object EntryImport {
    /**
     * Teams match by code, swimmers by registration id or else by name and birth date, events by number
     * and swim (or by swim alone), always the first round. Existing entries are updated, so importing a
     * corrected file again is safe.
     */
    fun plan(session: MeetSession, file: EntryFile, source: String, newId: () -> String): ImportPlan {
        val skipped = file.problems.toMutableList()
        val meetCourse = session.meet.course

        // Teams.
        val teamIds = mutableMapOf<String, TeamId>()
        val newTeams = mutableListOf<Team>()
        for (t in file.teams) {
            val code = t.code.take(TeamForm.MAX_CODE_LENGTH)
            if (code.uppercase() in teamIds.keys.map { it.uppercase() }) continue
            val existing = session.teams.firstOrNull { it.code.equals(code, ignoreCase = true) }
            teamIds[code.uppercase()] = existing?.id ?: Team(TeamId(newId()), code, t.name, t.lsc).also { newTeams += it }.id
        }
        fun teamOf(code: String): TeamId? = teamIds[code.take(TeamForm.MAX_CODE_LENGTH).uppercase()]

        // Swimmers.
        val athleteIds = mutableMapOf<String, AthleteId>()
        val newAthletes = mutableListOf<Athlete>()
        var known = 0
        for (a in file.athletes) {
            val existing = session.athletes.firstOrNull { m ->
                (a.registrationId != null && m.registrationId.equals(a.registrationId, ignoreCase = true)) ||
                    (m.lastName.equals(a.lastName, ignoreCase = true) && m.firstName.equals(a.firstName, ignoreCase = true) &&
                        // Without a birth date (a relay leg named in a CSV), the team has to match instead.
                        (m.birthDate == a.birthDate || a.birthDate == null && m.teamId == teamOf(a.teamCode)))
            }
            when {
                existing != null -> { athleteIds[a.key] = existing.id; known++ }
                a.birthDate == null -> skipped += "${a.firstName} ${a.lastName} (${a.teamCode}): not in the meet, and the file has no birth date to add them with"
                teamOf(a.teamCode) == null -> skipped += "${a.firstName} ${a.lastName}: their team ${a.teamCode} isn't in the file"
                else -> {
                    val athlete = Athlete(AthleteId(newId()), a.firstName, a.lastName, a.gender, a.birthDate!!, teamOf(a.teamCode)!!, a.preferredName, a.registrationId)
                    newAthletes += athlete
                    athleteIds[a.key] = athlete.id
                }
            }
        }
        val allAthletes = (session.athletes + newAthletes).associateBy { it.id }
        fun nameOf(id: AthleteId) = allAthletes[id]?.sortName ?: id.value

        // Entries.
        val newEntries = mutableListOf<Entry>()
        val changed = mutableListOf<Entry>()
        var unchanged = 0
        val planned = session.entries.associateBy { it.id }.toMutableMap()
        for (imported in file.entries) {
            val event = findEvent(session.events, imported.event) ?: run {
                skipped += "${describe(imported, file, ::nameOf, athleteIds)}: no ${imported.event.describe()} in this meet"
                null
            } ?: continue
            if (event.isRelay != (imported is ImportedEntry.Relay)) {
                skipped += "${describe(imported, file, ::nameOf, athleteIds)}: event ${event.number} is ${if (event.isRelay) "a relay" else "an individual event"}"
                continue
            }
            val inEvent = planned.values.filter { it.eventId == event.id }
            val course = imported.seedCourse?.takeIf { it != meetCourse }
            when (imported) {
                is ImportedEntry.Individual -> {
                    val athleteId = athleteIds[imported.athleteKey] ?: continue // reported above
                    val athlete = allAthletes.getValue(athleteId)
                    val existing = inEvent.firstOrNull { (it.swimmer as? Swimmer.Individual)?.athleteId == athleteId }
                    val entry = (existing ?: Entry(EntryId(newId()), event.id, Swimmer.Individual(athleteId, athlete.teamId)))
                        .copy(seedTime = imported.seedTime, seedCourse = course, exhibition = imported.exhibition)
                    when {
                        existing == null -> newEntries += entry
                        entry != existing -> changed += entry
                        else -> unchanged++
                    }
                    planned[entry.id] = entry
                }
                is ImportedEntry.Relay -> {
                    val teamId = teamOf(imported.teamCode) ?: run {
                        skipped += "Relay ${imported.teamCode} '${imported.letter}': its team isn't in the file"
                        null
                    } ?: continue
                    val existing = inEvent.firstOrNull { (it.swimmer as? Swimmer.Relay)?.let { r -> r.teamId == teamId && r.letter == imported.letter } == true }
                    // Swimmers must be on the team and on one relay per event; others are left off.
                    val elsewhere = inEvent.filter { it.id != existing?.id }.flatMap { (it.swimmer as? Swimmer.Relay)?.swimmers.orEmpty() }.toSet()
                    fun usable(keys: List<String>) = keys.mapNotNull { key ->
                        val id = athleteIds[key] ?: return@mapNotNull null
                        when {
                            allAthletes[id]?.teamId != teamId -> { skipped += "${nameOf(id)} left off relay '${imported.letter}' in event ${event.number}: on another team"; null }
                            id in elsewhere -> { skipped += "${nameOf(id)} left off relay '${imported.letter}' in event ${event.number}: already on another relay"; null }
                            else -> id
                        }
                    }.distinct()
                    val legs = usable(imported.legs).take(Swimmer.Relay.LEGS)
                    val alternates = usable(imported.alternates).filter { it !in legs }.take(Swimmer.Relay.MAX_ALTERNATES)
                    val old = existing?.swimmer as? Swimmer.Relay
                    // A file without swimmers keeps the ones already chosen in the meet.
                    val relay = if (legs.isEmpty() && alternates.isEmpty() && old != null) old else Swimmer.Relay(teamId, imported.letter, legs, alternates)
                    val entry = (existing ?: Entry(EntryId(newId()), event.id, relay)).copy(swimmer = relay, seedTime = imported.seedTime, seedCourse = course)
                    when {
                        existing == null -> newEntries += entry
                        entry != existing -> changed += entry
                        else -> unchanged++
                    }
                    planned[entry.id] = entry
                }
            }
        }
        return ImportPlan(source, newTeams, newAthletes, known, newEntries, changed, unchanged, skipped)
    }

    /**
     * The meet's event for a swim in the file: same number and swim, else the only first-round event with
     * that swim. A CSV names only the number: then the first-round event with that number.
     */
    private fun findEvent(events: List<Event>, wanted: ImportedEvent): Event? {
        if (wanted.byNumberOnly) return events.firstOrNull { it.number == wanted.number && (it.round == Round.TIMED_FINAL || it.round == Round.PRELIM) }
        val firstRound = events.filter { it.round == Round.TIMED_FINAL || it.round == Round.PRELIM }
            .filter { it.gender == wanted.gender && it.ageGroup == wanted.ageGroup && it.distance == wanted.distance && it.stroke == wanted.stroke && it.isRelay == wanted.isRelay }
        return firstRound.firstOrNull { it.number == wanted.number } ?: firstRound.singleOrNull()
    }

    private fun describe(entry: ImportedEntry, file: EntryFile, nameOf: (AthleteId) -> String, ids: Map<String, AthleteId>): String = when (entry) {
        is ImportedEntry.Individual -> ids[entry.athleteKey]?.let(nameOf)
            ?: file.athletes.firstOrNull { it.key == entry.athleteKey }?.let { "${it.lastName}, ${it.firstName}" } ?: "A swimmer"
        is ImportedEntry.Relay -> "Relay ${entry.teamCode} '${entry.letter}'"
    }
}
