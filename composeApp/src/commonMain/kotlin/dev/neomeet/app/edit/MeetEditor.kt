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
import dev.neomeet.core.model.MeetDiff
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId

/**
 * The single way the UI changes a meet. Each edit checks the rules that span several records,
 * writes through [MeetStore] in one transaction, then reloads [session] from the store so every
 * screen shows exactly what is on disk.
 *
 * Edits never throw: they return `null` on success, or a message to show the user.
 *
 * Every edit can be undone and redone. Each action keeps the [MeetDiff] it made; undo applies the
 * reverse diff as a new action ("Undo: …"), so the meet's change history records undos too.
 * The undo and redo lists (up to [maxUndo] actions) are saved in the meet, in the same transaction as
 * each edit, so they're still there after the meet is closed and reopened.
 */
class MeetEditor(
    private val store: MeetStore,
    private val maxUndo: Int = 100,
    private val newId: () -> String = { randomId() },
) {
    /** Everything in the meet, as last read from the store (includes results, which [session] doesn't expose). */
    private var snapshot: MeetSnapshot = store.snapshot()

    var session: MeetSession by mutableStateOf(MeetSession(snapshot))
        private set

    /** An action that can be undone or redone. [notice] is set for destructive actions worth announcing. */
    data class Action(val description: String, val diff: MeetDiff, val notice: String? = null)

    private val undoStack = ArrayDeque<Action>()
    private val redoStack = ArrayDeque<Action>()

    /** What Undo would undo, e.g. "Delete athlete Ava Adams"; `null` if nothing. */
    var undoDescription: String? by mutableStateOf(null)
        private set

    /** What Redo would redo; `null` if nothing. */
    var redoDescription: String? by mutableStateOf(null)
        private set

    /** The latest completed action that has a notice (deletions), for an "Undo" prompt. Each one is a new object. */
    var lastNotice: Action? by mutableStateOf(null)
        private set

    init {
        loadSavedActions()
    }

    /**
     * Picks up the undo and redo lists saved in the meet. They're dropped if they can't be read or no
     * longer match the meet (for example, if it was changed by a tool that doesn't keep them): undoing
     * would then overwrite something else.
     */
    private fun loadSavedActions() {
        val saved = try {
            store.savedActions(ActionStack.UNDO) to store.savedActions(ActionStack.REDO)
        } catch (e: Exception) {
            null
        }
        val undo = saved?.first.orEmpty().takeLast(maxUndo)
        val redo = saved?.second.orEmpty().takeLast(maxUndo)
        val matches = undo.lastOrNull()?.diff?.isAppliedTo(snapshot) != false &&
            redo.lastOrNull()?.diff?.reversed()?.isAppliedTo(snapshot) != false
        if (saved == null || !matches) {
            if (undo.isNotEmpty() || redo.isNotEmpty()) clearUndo()
            return
        }
        undo.forEach { undoStack.addLast(Action(it.description, it.diff)) }
        redo.forEach { redoStack.addLast(Action(it.description, it.diff)) }
        updateLabels()
    }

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
        return write("Delete team ${team.code} (${team.name})", notice = "Deleted team ${team.code}") {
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
        return write("Delete athlete ${athlete.displayName}", notice = "Deleted ${athlete.displayName}") {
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
        return write("Delete event ${event.number}: ${event.title(session.meet.course)}", notice = "Deleted event ${event.number}") {
            store.deleteEvent(id)
        }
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
        val who = session.swimmerName(entry.swimmer)
        return write("Remove $who from event ${event?.number}", notice = "Removed $who from event ${event?.number}") { store.deleteEntry(id) }
    }

    // --- Plumbing -------------------------------------------------------------------------------

    // --- Undo / redo ----------------------------------------------------------------------------

    /** Whether [action] is the one Undo would undo next. */
    fun isNextUndo(action: Action): Boolean = undoStack.lastOrNull() === action

    /** Undoes the most recent action. Returns `null` on success or a message. */
    fun undo(): String? {
        val action = undoStack.lastOrNull() ?: return "There's nothing to undo"
        return replay(action, undoStack, redoStack, "Undo", action.diff.reversed())
    }

    /** Redoes the most recently undone action. Returns `null` on success or a message. */
    fun redo(): String? {
        val action = redoStack.lastOrNull() ?: return "There's nothing to redo"
        return replay(action, redoStack, undoStack, "Redo", action.diff)
    }

    private fun replay(action: Action, from: ArrayDeque<Action>, to: ArrayDeque<Action>, verb: String, diff: MeetDiff): String? {
        // The records must still be exactly as the action left them; otherwise applying the diff would
        // silently overwrite something else. (All edits go through this editor, so this is a safety net.)
        val expected = if (verb == "Undo") action.diff else action.diff.reversed()
        val current = try {
            store.snapshot()
        } catch (e: Exception) {
            return e.message ?: "The meet could not be read"
        }
        if (!expected.isAppliedTo(current)) {
            snapshot = current
            session = MeetSession(current)
            clearUndo()
            return "Can't ${verb.lowercase()} \"${action.description}\": the meet has changed since. Undo history was cleared."
        }
        val (fromStack, toStack) = if (verb == "Undo") ActionStack.UNDO to ActionStack.REDO else ActionStack.REDO to ActionStack.UNDO
        val failure = write("$verb: ${action.description}", record = false) {
            apply(diff)
            store.popAction(fromStack)
            store.pushAction(toStack, SavedAction(action.description, action.diff))
            store.trimActions(toStack, maxUndo)
        }
        if (failure == null) {
            from.removeLast()
            to.addLast(action)
            while (to.size > maxUndo) to.removeFirst()
            updateLabels()
        }
        return failure
    }

    /** Writes [diff] through the store in an order the database's references allow. */
    private fun apply(diff: MeetDiff) {
        // 1. Remove results and entries (they refer to everything else).
        diff.results.filter { it.isRemoved }.forEach { store.deleteResult(it.before!!.entry.id) }
        diff.entries.filter { it.isRemoved }.forEach { store.deleteEntry(it.before!!.id) }
        // 2. Add and update, parents before children.
        diff.meet?.after?.let(store::saveMeet)
        diff.teams.mapNotNull { it.after }.forEach(store::saveTeam)
        diff.athletes.mapNotNull { it.after }.forEach(store::saveAthlete)
        diff.events.mapNotNull { it.after }.forEach(store::saveEvent)
        diff.entries.mapNotNull { it.after }.forEach(store::saveEntry)
        diff.results.mapNotNull { it.after }.forEach(store::saveResult)
        // 3. Remove events, athletes and teams once nothing refers to them.
        diff.events.filter { it.isRemoved }.forEach { store.deleteEvent(it.before!!.id) }
        diff.athletes.filter { it.isRemoved }.forEach { store.deleteAthlete(it.before!!.id) }
        diff.teams.filter { it.isRemoved }.forEach { store.deleteTeam(it.before!!.id) }
    }

    private fun clearUndo() {
        undoStack.clear()
        redoStack.clear()
        updateLabels()
        try {
            store.transaction("Clear undo") {
                store.clearActions(ActionStack.UNDO)
                store.clearActions(ActionStack.REDO)
            }
        } catch (_: Exception) {
            // The saved lists are checked against the meet when it's next opened, so a stale copy is harmless.
        }
    }

    private fun updateLabels() {
        undoDescription = undoStack.lastOrNull()?.description
        redoDescription = redoStack.lastOrNull()?.description
    }

    // --- Plumbing -------------------------------------------------------------------------------

    /**
     * Runs [block] as one transaction, recorded in the change history as [action], then reloads the
     * meet. With [record], a successful change becomes undoable (and clears redo).
     */
    private fun write(action: String, notice: String? = null, record: Boolean = true, block: () -> Unit): String? {
        val before = snapshot
        var done: Action? = null
        val after = try {
            store.transaction(action) {
                block()
                val after = store.snapshot()
                if (record) {
                    val diff = MeetDiff.between(before, after)
                    if (!diff.isEmpty) {
                        // Saved in the same transaction, so the undo list always matches the meet.
                        store.pushAction(ActionStack.UNDO, SavedAction(action, diff))
                        store.trimActions(ActionStack.UNDO, maxUndo)
                        store.clearActions(ActionStack.REDO)
                        done = Action(action, diff, notice)
                    }
                }
                after
            }
        } catch (e: Exception) {
            // The transaction rolled back. Reload anyway: the view must match the file.
            try {
                snapshot = store.snapshot()
                session = MeetSession(snapshot)
            } catch (_: Exception) {
            }
            return e.message ?: "The change could not be saved"
        }
        snapshot = after
        session = MeetSession(after)
        done?.let {
            undoStack.addLast(it)
            while (undoStack.size > maxUndo) undoStack.removeFirst()
            redoStack.clear()
            updateLabels()
            if (notice != null) lastNotice = it
        }
        return null
    }

    private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"
}
