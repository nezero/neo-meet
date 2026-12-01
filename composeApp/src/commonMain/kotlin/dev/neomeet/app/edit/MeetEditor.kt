package dev.neomeet.app.edit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.neomeet.app.MeetSession
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId

/**
 * The single way the UI changes a meet. Each edit checks the rules that span several records,
 * writes through [MeetStore] in one transaction, then reloads [session] from the store so every
 * screen shows exactly what is on disk.
 *
 * Edits never throw: they return `null` on success, or a message to show the user.
 */
class MeetEditor(
    private val store: MeetStore,
    private val newId: () -> String = { randomId() },
) {
    var session: MeetSession by mutableStateOf(MeetSession(store.snapshot()))
        private set

    fun newTeamId() = TeamId(newId())
    fun newAthleteId() = AthleteId(newId())
    fun newEventId() = EventId(newId())
    fun newEntryId() = EntryId(newId())

    // --- Meet -----------------------------------------------------------------------------------

    /**
     * Seed times are stored without a course when they were swum in the meet's course. When the
     * course changes, those entries are pinned to the old course so their times keep their meaning.
     */
    fun saveMeet(meet: Meet): String? {
        val oldCourse = session.meet.course
        return write("Edit meet setup") {
            if (meet.course != oldCourse) {
                session.entries.filter { it.seedTime != null && it.seedCourse == null }
                    .forEach { store.saveEntry(it.copy(seedCourse = oldCourse)) }
            }
            store.saveMeet(meet)
        }
    }

    // --- Teams ----------------------------------------------------------------------------------

    fun saveTeam(team: Team): String? {
        session.teams.firstOrNull { it.id != team.id && it.code.equals(team.code, ignoreCase = true) }?.let {
            return "Team code ${team.code} is already used by ${it.name}"
        }
        val verb = if (session.team(team.id) == null) "Add" else "Edit"
        return write("$verb team ${team.code} (${team.name})") { store.saveTeam(team) }
    }

    /** Why the team can't be deleted, or `null` if it can. */
    fun teamDeleteBlocker(id: TeamId): String? {
        val team = session.team(id) ?: return null
        val athletes = session.athletesOf(id).size
        return if (athletes == 0) null
        else "${team.name} still has ${plural(athletes, "athlete")}. Move them to another team or delete them first."
    }

    /** Deletes a team that has no athletes, together with its relay entries. */
    fun deleteTeam(id: TeamId): String? {
        val team = session.team(id) ?: return null
        teamDeleteBlocker(id)?.let { return it }
        return write("Delete team ${team.code} (${team.name})") {
            session.entries.filter { it.teamId == id }.forEach { store.deleteEntry(it.id) }
            store.deleteTeam(id)
        }
    }

    // --- Athletes -------------------------------------------------------------------------------

    /** Saves an athlete. Moving an athlete to another team moves their individual entries too. */
    fun saveAthlete(athlete: Athlete): String? {
        if (session.team(athlete.teamId) == null) return "Choose a team for ${athlete.displayName}"
        val before = session.athlete(athlete.id)
        val teamChanged = before != null && before.teamId != athlete.teamId
        if (teamChanged && session.relayEntriesWith(athlete.id).isNotEmpty()) {
            return "${athlete.displayName} swims on a relay for their current team. Take them off the relay before changing team."
        }
        val action = when {
            before == null -> "Add athlete ${athlete.displayName}"
            teamChanged -> "Edit athlete ${athlete.displayName}, moving to team ${session.team(athlete.teamId)?.code}"
            else -> "Edit athlete ${athlete.displayName}"
        }
        return write(action) {
            store.saveAthlete(athlete)
            if (teamChanged) {
                session.individualEntriesOf(athlete.id).forEach {
                    store.saveEntry(it.copy(swimmer = Swimmer.Individual(athlete.id, athlete.teamId)))
                }
            }
        }
    }

    /** Deletes an athlete together with their individual entries, and takes them off any relay. */
    fun deleteAthlete(id: AthleteId): String? {
        val athlete = session.athlete(id) ?: return null
        return write("Delete athlete ${athlete.displayName}") {
            session.individualEntriesOf(id).forEach { store.deleteEntry(it.id) }
            session.relayEntriesWith(id).forEach { entry ->
                val relay = entry.swimmer as Swimmer.Relay
                store.saveEntry(entry.copy(swimmer = relay.copy(legs = relay.legs - id)))
            }
            store.deleteAthlete(id)
        }
    }

    // --- Events ---------------------------------------------------------------------------------

    fun saveEvent(event: Event): String? {
        session.events.firstOrNull { it.id != event.id && it.number == event.number && it.round == event.round }?.let {
            return "Event ${event.number} (${event.round.label}) already exists: ${it.title(session.meet.course)}"
        }
        val before = session.event(event.id)
        val entries = session.entriesFor(event.id).size
        if (before != null && before.isRelay != event.isRelay && entries > 0) {
            return "This event has ${plural(entries, "entry", "entries")}. Remove them before switching between relay and individual."
        }
        val verb = if (before == null) "Add" else "Edit"
        return write("$verb event ${event.number}: ${event.title(session.meet.course)}") { store.saveEvent(event) }
    }

    /** Deletes an event with all of its entries and results. */
    fun deleteEvent(id: EventId): String? {
        val event = session.event(id) ?: return null
        return write("Delete event ${event.number}: ${event.title(session.meet.course)}") { store.deleteEvent(id) }
    }

    // --- Entries --------------------------------------------------------------------------------

    fun saveEntry(entry: Entry): String? {
        val event = session.event(entry.eventId) ?: return "That event no longer exists"
        val others = session.entriesFor(event.id).filter { it.id != entry.id }
        when (val s = entry.swimmer) {
            is Swimmer.Individual -> {
                if (event.isRelay) return "Event ${event.number} is a relay. Enter a relay team instead."
                val athlete = session.athlete(s.athleteId) ?: return "That athlete no longer exists"
                if (others.any { (it.swimmer as? Swimmer.Individual)?.athleteId == s.athleteId }) {
                    return "${athlete.displayName} is already entered in event ${event.number}"
                }
            }
            is Swimmer.Relay -> {
                if (!event.isRelay) return "Event ${event.number} is an individual event. Enter an athlete instead."
                val team = session.team(s.teamId) ?: return "That team no longer exists"
                if (others.any { (it.swimmer as? Swimmer.Relay)?.let { r -> r.teamId == s.teamId && r.letter == s.letter } == true }) {
                    return "${team.code} '${s.letter}' is already entered in event ${event.number}"
                }
            }
        }
        val who = session.swimmerName(entry.swimmer)
        val action = if (others.size == session.entriesFor(event.id).size) "Enter $who in event ${event.number}" else "Edit entry of $who in event ${event.number}"
        return write(action) { store.saveEntry(entry) }
    }

    /** Deletes an entry with its result. */
    fun deleteEntry(id: EntryId): String? {
        val entry = session.entries.firstOrNull { it.id == id } ?: return null
        val event = session.event(entry.eventId)
        return write("Remove ${session.swimmerName(entry.swimmer)} from event ${event?.number}") { store.deleteEntry(id) }
    }

    // --- Plumbing -------------------------------------------------------------------------------

    /** Runs [block] as one transaction, recorded in the change history as [action]. */
    private fun write(action: String, block: () -> Unit): String? {
        val failure = try {
            store.transaction(action, block)
            null
        } catch (e: Exception) {
            e.message ?: "The change could not be saved"
        }
        // Reload even after a failure: the transaction rolled back, and the view must match the file.
        return try {
            session = MeetSession(store.snapshot())
            failure
        } catch (e: Exception) {
            failure ?: (e.message ?: "The meet could not be reloaded")
        }
    }

    private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"
}
