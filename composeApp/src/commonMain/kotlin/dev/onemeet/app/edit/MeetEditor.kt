package dev.onemeet.app.edit

import kotlinx.datetime.todayIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.app.MeetSession
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetDiff
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.seeding.assigned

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
 *
 * Several editors can share one meet (one per window). Each follows [MeetStore.revision] with
 * [followChanges] and reloads when another one writes; every edit also [refresh]es first, so its checks
 * see the latest meet. The undo lists live in the file, so Undo in any window undoes the meet's last
 * action, whichever window made it.
 */
class MeetEditor(
    private val store: MeetStore,
    private val maxUndo: Int = 100,
    private val newId: () -> String = { randomId() },
    /** Today's date, for the entry deadline (new entries after it are late). */
    private val today: () -> kotlinx.datetime.LocalDate = ::systemToday,
) {
    /** The store's [MeetStore.revision] that [snapshot] and the undo lists reflect. Read before the snapshot. */
    private var seenRevision: Long = store.revision.value

    /** Everything in the meet, as last read from the store (includes results, which [session] doesn't expose). */
    private var snapshot: MeetSnapshot = store.snapshot()

    /** How many of this editor's own writes are in progress (see [refresh]). */
    private var busy = 0

    /** Ids of records that disappeared in a [refresh]: deleted by someone else. Saving one must not re-create it. */
    private val goneElsewhere = mutableSetOf<String>()

    /** How swimmers' names are shown; changing it rebuilds [session]. */
    var nameFormat: dev.onemeet.core.model.NameFormat = dev.onemeet.core.model.NameFormat.LAST_FIRST
        set(value) {
            if (field == value) return
            field = value
            session = MeetSession(snapshot, value)
        }

    var session: MeetSession by mutableStateOf(MeetSession(snapshot, nameFormat))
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
        undoStack.clear()
        redoStack.clear()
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
            if (undo.isNotEmpty() || redo.isNotEmpty()) clearUndo() else updateLabels()
            return
        }
        undo.forEach { undoStack.addLast(Action(it.description, it.diff)) }
        redo.forEach { redoStack.addLast(Action(it.description, it.diff)) }
        updateLabels()
    }

    /**
     * Reloads the meet and the undo lists if someone else (another window) changed the file since this
     * editor last read it. Returns whether anything was reloaded.
     */
    fun refresh(): Boolean {
        // A change notification can arrive in the middle of this editor's own write (the commit announces
        // it at once); reloading then would swap the undo lists under the write. Its own writes are noted
        // when they finish.
        if (busy > 0) return false
        val revision = store.revision.value
        if (revision == seenRevision) return false
        val current = try {
            store.snapshot()
        } catch (_: Exception) {
            return false // keep showing what we have; the next change or edit tries again
        }
        seenRevision = revision
        goneElsewhere += snapshot.recordIds() - current.recordIds()
        snapshot = current
        session = MeetSession(current, nameFormat)
        loadSavedActions()
        return true
    }

    /** Goes up after every committed change to the meet, from any window (the store's revision). */
    val changes: kotlinx.coroutines.flow.StateFlow<Long> get() = store.revision

    /** Keeps this editor in sync with changes made by others, until the calling coroutine is cancelled. */
    suspend fun followChanges() {
        store.revision.collect { refresh() }
    }

    fun newTeamId() = TeamId(newId())
    fun newAthleteId() = AthleteId(newId())
    fun newEventId() = EventId(newId())
    fun newEntryId() = EntryId(newId())
    fun newSessionId() = SessionId(newId())

    // --- Meet -----------------------------------------------------------------------------------

    /**
     * Seed times are stored without a course when they were swum in the meet's course. When the
     * course changes, those entries are pinned to the old course so their times keep their meaning.
     */
    fun saveMeet(meet: Meet): String? {
        refresh()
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
        refresh()
        deletedElsewhere(team.id.value, session.team(team.id) != null, "Team ${team.code}")?.let { return it }
        session.teams.firstOrNull { it.id != team.id && it.code.equals(team.code, ignoreCase = true) }?.let {
            return "Team code ${team.code} is already used by ${it.name}"
        }
        session.teams.filter { it.id != team.id }.firstNotNullOfOrNull { other -> team.lanes.firstOrNull { it in other.lanes }?.let { other to it } }?.let { (other, lane) ->
            return "Lane $lane is already ${other.code}'s dual meet lane"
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
        refresh()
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
        refresh()
        deletedElsewhere(athlete.id.value, session.athlete(athlete.id) != null, athlete.displayName)?.let { return it }
        if (session.team(athlete.teamId) == null) return "Choose a team for ${athlete.displayName}"
        val before = session.athlete(athlete.id)
        val teamChanged = before != null && before.teamId != athlete.teamId
        if (teamChanged && session.relayEntriesWith(athlete.id).isNotEmpty()) {
            return "${athlete.displayName} is on a relay for their current team. Take them off the relay before changing team."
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
        refresh()
        val athlete = session.athlete(id) ?: return null
        return write("Delete athlete ${athlete.displayName}", notice = "Deleted ${athlete.displayName}") {
            session.individualEntriesOf(id).forEach { store.deleteEntry(it.id) }
            session.relayEntriesWith(id).forEach { entry ->
                store.saveEntry(entry.copy(swimmer = (entry.swimmer as Swimmer.Relay).without(id)))
            }
            store.deleteAthlete(id)
        }
    }

    /**
     * Merges [duplicate] into [keep] (the same person entered twice): [keep] takes over the duplicate's
     * entries (with their results) and relay places, keeps any details it lacks (preferred name,
     * registration id), and the duplicate is deleted. Where both are in the same event, [keep]'s entry
     * stays and the duplicate's is removed.
     */
    fun mergeAthletes(keep: AthleteId, duplicate: AthleteId): String? {
        refresh()
        if (keep == duplicate) return null
        val kept = session.athlete(keep) ?: return "That athlete no longer exists"
        val other = session.athlete(duplicate) ?: return "That athlete no longer exists"
        if (kept.gender != other.gender) return "${kept.displayName} and ${other.displayName} have different genders, so they can't be the same swimmer"
        return write("Merge ${other.displayName} into ${kept.displayName}") {
            store.saveAthlete(kept.copy(preferredName = kept.preferredName ?: other.preferredName, registrationId = kept.registrationId ?: other.registrationId))
            val keptEvents = session.individualEntriesOf(keep).map { it.eventId }.toSet()
            session.individualEntriesOf(duplicate).forEach { e ->
                if (e.eventId in keptEvents) store.deleteEntry(e.id)
                else store.saveEntry(e.copy(swimmer = Swimmer.Individual(keep, kept.teamId)))
            }
            session.relayEntriesWith(duplicate).forEach { e ->
                val r = e.swimmer as Swimmer.Relay
                val swap = { ids: List<AthleteId> -> if (keep in r.swimmers) ids - duplicate else ids.map { if (it == duplicate) keep else it } }
                store.saveEntry(e.copy(swimmer = r.copy(legs = swap(r.legs), alternates = swap(r.alternates))))
            }
            store.deleteAthlete(duplicate)
        }
    }

    // --- Events ---------------------------------------------------------------------------------

    fun saveEvent(event: Event): String? {
        refresh()
        deletedElsewhere(event.id.value, session.event(event.id) != null, "Event ${event.number}")?.let { return it }
        session.events.firstOrNull { it.id != event.id && it.number == event.number && it.round == event.round }?.let {
            return "Event ${event.number} (${event.round.label}) already exists: ${it.title(session.meet.course)}"
        }
        val before = session.event(event.id)
        val entries = session.entriesFor(event.id).size
        if (before != null && before.isRelay != event.isRelay && entries > 0) {
            return "This event has ${plural(entries, "entry", "entries")}. Remove them before switching between relay and individual."
        }
        val verb = if (before == null) "Add" else "Edit"
        // The event dialog knows nothing of official results: editing an event keeps its mark.
        val saved = if (before != null) event.copy(official = before.official) else event
        return write("$verb event ${event.number}: ${event.title(session.meet.course)}") { store.saveEvent(saved) }
    }

    /**
     * Adds several new events in one action (see `EventSeries`), optionally at the end of a session.
     * Refused if a number is already used in the same round.
     */
    fun addEvents(events: List<Event>, sessionId: SessionId? = null): String? {
        refresh()
        if (events.isEmpty()) return null
        val taken = session.events.map { it.number to it.round }.toSet()
        events.firstOrNull { (it.number to it.round) in taken }?.let { return "Event ${it.number} (${it.round.label}) already exists" }
        val target = sessionId?.let { findSession(it) ?: return "That session no longer exists" }
        val numbers = events.map { it.number }
        val range = if (numbers.size == 1) "${numbers.single()}" else "${numbers.min()}–${numbers.max()}"
        val action = "Add ${plural(events.size, "event")} ($range)" + (target?.let { " to session ${it.number}" } ?: "")
        return write(action) {
            events.forEach(store::saveEvent)
            target?.let { store.saveSession(it.withEvents(events.map { e -> e.id })) }
        }
    }

    // --- Importing ------------------------------------------------------------------------------

    /** Adds the events of an event schedule (see [EventImport.plan]) as one undoable action. */
    fun importEvents(plan: EventImportPlan): String? {
        refresh()
        if (plan.isEmpty) return null
        val taken = session.events.map { it.number to it.round }.toSet()
        plan.newEvents.firstOrNull { (it.number to it.round) in taken }?.let { return "Event ${it.number} (${it.round.label}) already exists" }
        return write("Import ${plural(plan.newEvents.size, "event")} from ${plan.source}") {
            plan.newEvents.forEach(store::saveEvent)
        }
    }

    /** Applies an entry-file import (see [EntryImport.plan]) as one undoable action. */
    fun importEntries(plan: ImportPlan): String? {
        refresh()
        if (plan.isEmpty) return null
        return write("Import entries from ${plan.source}") {
            plan.newTeams.forEach(store::saveTeam)
            plan.newAthletes.forEach(store::saveAthlete)
            val late = session.meet.isLate(today())
            plan.newEntries.forEach { store.saveEntry(if (late) it.copy(late = true) else it) }
            plan.changedEntries.forEach(store::saveEntry)
        }
    }

    // --- Results --------------------------------------------------------------------------------

    /** Saves the result of one swim (replacing any earlier one). A valid swim needs a time. */
    fun saveResult(
        entryId: EntryId,
        time: dev.onemeet.core.time.SwimTime?,
        status: dev.onemeet.core.results.ResultStatus,
        dqReason: String? = null,
        watches: List<dev.onemeet.core.time.SwimTime> = session.resultOf(entryId)?.watches.orEmpty(),
    ): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == entryId } ?: return "That entry no longer exists"
        officialLock(entry.eventId)?.let { return it }
        if (status == dev.onemeet.core.results.ResultStatus.OK && time == null) return "Type a time, or a code such as NS or DQ"
        val result = dev.onemeet.core.results.Result(
            entry, time, status, splits = session.resultOf(entryId)?.splits.orEmpty().filter { time == null || it <= time },
            dqReason = dqReason?.trim()?.ifEmpty { null }.takeIf { status == dev.onemeet.core.results.ResultStatus.DISQUALIFIED },
            watches = watches.take(dev.onemeet.core.results.BackupTimes.MAX_WATCHES),
        )
        if (result == session.resultOf(entryId)) return null
        val what = when (status) {
            dev.onemeet.core.results.ResultStatus.OK -> time!!.format()
            else -> status.code + (time?.let { " ${it.format()}" } ?: "")
        }
        return write("Result $what for ${session.swimmerName(entry.swimmer)} in event ${session.event(entry.eventId)?.number}") { store.saveResult(result) }
    }

    /** Removes the result of one swim. */
    fun deleteResult(entryId: EntryId): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == entryId } ?: return null
        if (session.resultOf(entryId) == null) return null
        officialLock(entry.eventId)?.let { return it }
        return write("Remove result of ${session.swimmerName(entry.swimmer)} in event ${session.event(entry.eventId)?.number}") { store.deleteResult(entryId) }
    }

    // --- Scratches and moving swimmers -----------------------------------------------------------

    /** Withdraws a swimmer from an event (an SCR result). After seeding their lane stays, empty. */
    fun scratch(entryId: EntryId): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == entryId } ?: return "That entry no longer exists"
        officialLock(entry.eventId)?.let { return it }
        val existing = session.resultOf(entryId)
        if (existing != null && existing.status != dev.onemeet.core.results.ResultStatus.SCRATCHED) return "${session.swimmerName(entry.swimmer)} has already swum this event"
        if (existing != null) return null
        return write("Scratch ${session.swimmerName(entry.swimmer)} from event ${session.event(entry.eventId)?.number}") {
            store.saveResult(dev.onemeet.core.results.Result(entry, null, dev.onemeet.core.results.ResultStatus.SCRATCHED))
        }
    }

    /** Takes a scratch back: the swimmer swims after all. */
    fun unscratch(entryId: EntryId): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == entryId } ?: return null
        if (!session.isScratched(entryId)) return null
        officialLock(entry.eventId)?.let { return it }
        return write("Undo scratch of ${session.swimmerName(entry.swimmer)} in event ${session.event(entry.eventId)?.number}") { store.deleteResult(entryId) }
    }

    /**
     * Puts a swimmer of a seeded event into [heat] and [lane]. If another swimmer is there, the two swap
     * places (a swimmer not yet in a heat can only go to an empty lane). Refused once either has swum.
     */
    fun moveEntry(entryId: EntryId, heat: Int, lane: Int): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == entryId } ?: return "That entry no longer exists"
        val event = session.event(entry.eventId) ?: return "That event no longer exists"
        officialLock(event.id)?.let { return it }
        if (!session.isSeeded(event.id)) return "Seed event ${event.number} first"
        if (heat < 1) return "Heats are numbered from 1"
        if (lane !in session.meet.pool.usableLanes) return "Lane $lane isn't used in this pool"
        if (entry.heat == heat && entry.lane == lane) return null
        val other = session.entriesFor(event.id).firstOrNull { it.id != entryId && it.heat == heat && it.lane == lane }
        fun swum(e: Entry) = session.resultOf(e.id)?.let { it.status != dev.onemeet.core.results.ResultStatus.SCRATCHED } == true
        if (swum(entry) || (other != null && swum(other))) return "This swim already has a result, so it can't move"
        if (other != null && !entry.isSeeded) return "Heat $heat lane $lane is taken. Choose an empty lane."
        val who = session.swimmerName(entry.swimmer)
        val action = if (other == null) "Move $who to heat $heat lane $lane in event ${event.number}"
        else "Swap $who and ${session.swimmerName(other.swimmer)} in event ${event.number}"
        return write(action) {
            other?.let { store.saveEntry(it.seededAt(entry.heat, entry.lane)) }
            store.saveEntry(entry.seededAt(heat, lane))
        }
    }

    // --- Prelims and finals ----------------------------------------------------------------------

    /** Creates the finals of a prelims event: same number and swim, round Finals, with [finalHeats] finals (A, B, C). */
    fun createFinals(prelimsId: EventId, finalHeats: Int, withSemis: Boolean = false): String? {
        refresh()
        val prelims = session.event(prelimsId) ?: return "That event no longer exists"
        if (prelims.round != dev.onemeet.core.model.Round.PRELIM) return "Only prelims events have finals"
        if (session.finalsOf(prelims) != null) return "Event ${prelims.number} already has finals"
        if (withSemis && session.semisOf(prelims) != null) return "Event ${prelims.number} already has semi-finals"
        val finals = prelims.copy(id = newEventId(), round = dev.onemeet.core.model.Round.FINAL, finalHeats = finalHeats, qualifyingTime = null, cutoffTime = null)
        val semis = prelims.copy(id = newEventId(), round = dev.onemeet.core.model.Round.SEMI_FINAL, finalHeats = 1, qualifyingTime = null, cutoffTime = null)
        return write(if (withSemis) "Create semi-finals and finals of event ${prelims.number}" else "Create finals of event ${prelims.number}") {
            if (withSemis) store.saveEvent(semis)
            store.saveEvent(finals)
        }
    }

    /**
     * Fills and seeds the semi-finals (two heats' worth) from the prelims, circle-seeded so the fastest
     * swimmers are spread over both semis. Needs every prelims result; refused once the semis are swum.
     */
    fun seedSemis(prelimsId: EventId): String? {
        refresh()
        val prelims = session.event(prelimsId) ?: return "That event no longer exists"
        val semis = session.semisOf(prelims) ?: return "Event ${prelims.number} has no semi-finals"
        officialLock(semis.id)?.let { return it }
        if (session.hasSwum(semis.id)) return "The semi-finals of event ${prelims.number} have been swum"
        val waiting = session.entriesFor(prelims.id).count { session.resultOf(it.id) == null }
        if (waiting > 0) return "${plural(waiting, "swimmer")} in the prelims of event ${prelims.number} ${if (waiting == 1) "has" else "have"} no result yet"
        val spots = session.poolFor(semis).usableLanes.size * 2
        val selection = dev.onemeet.core.seeding.FinalsSelector.select(session.ranked(prelims.id), spots)
        if (selection.needsSwimOff) {
            val names = selection.swimOffRequired.joinToString(" and ") { session.swimmerName(it.result.entry.swimmer) }
            return "$names are tied for the last place in the semi-finals. Decide who swims (a swim-off), then enter them in the semi-finals by hand."
        }
        if (selection.finalists.isEmpty()) return "Nobody in the prelims of event ${prelims.number} has a place"
        val entries = selection.finalists.map { ranked ->
            ranked.result.entry.copy(id = newEntryId(), eventId = semis.id, seedTime = ranked.result.time, seedCourse = null, exhibition = false, heat = null, lane = null)
        }
        val heats = dev.onemeet.core.seeding.Seeder(session.poolFor(semis), minimumFirstHeatSize = 0, random = kotlin.random.Random(semis.id.hashCode()))
            .seed(entries, dev.onemeet.core.seeding.SeedingMethod.Circle(2))
        return write("Seed semi-finals of event ${prelims.number}") {
            session.entriesFor(semis.id).forEach { store.deleteEntry(it.id) }
            heats.assigned().forEach(store::saveEntry)
        }
    }

    /**
     * Fills and seeds the finals from the prelims results: the fastest (lanes × final heats) swimmers,
     * seeded on their prelims times with the A final last. Refused until every prelims swim has a result,
     * when there's a tie for the last place (a swim-off decides it), or once the finals have been swum.
     */
    fun seedFinals(prelimsId: EventId): String? {
        refresh()
        val prelims = session.event(prelimsId) ?: return "That event no longer exists"
        val finals = session.finalsOf(prelims) ?: return "Create the finals of event ${prelims.number} first"
        officialLock(finals.id)?.let { return it }
        if (session.hasSwum(finals.id)) return "The finals of event ${prelims.number} have been swum"
        // With semi-finals, the finalists come from them; else from the prelims.
        val source = session.finalsSource(prelims)
        val round = if (source.id == prelims.id) "prelims" else "semi-finals"
        if (source.id != prelims.id && session.entriesFor(source.id).isEmpty()) return "Seed and swim the semi-finals of event ${prelims.number} first"
        val waiting = session.entriesFor(source.id).count { session.resultOf(it.id) == null }
        if (waiting > 0) return "${plural(waiting, "swimmer")} in the $round of event ${prelims.number} ${if (waiting == 1) "has" else "have"} no result yet"
        val spots = session.poolFor(finals).usableLanes.size * finals.finalHeats
        val selection = dev.onemeet.core.seeding.FinalsSelector.select(session.ranked(source.id), spots)
        var finalists = selection.finalists
        if (selection.needsSwimOff) {
            // A swim-off between the tied swimmers decides who takes the last places.
            val names = selection.swimOffRequired.joinToString(" and ") { session.swimmerName(it.result.entry.swimmer) }
            val swimOff = session.swimOffOf(prelims)
                ?: return "$names are tied for the last place in the finals. Click Create swim-off, enter its results on the Run screen, then seed the finals again."
            val swimOffEntries = session.entriesFor(swimOff.id)
            if (swimOffEntries.any { session.resultOf(it.id) == null }) return "Enter every result of the swim-off for event ${prelims.number} first"
            val need = spots - finalists.size
            val order = session.ranked(swimOff.id).filter { it.place != null }.sortedBy { it.place }
            if (order.size > need && order[need - 1].place == order[need].place) return "The swim-off for event ${prelims.number} is tied too. Hold another, or move the swimmers by hand."
            val winners = order.take(need).map { it.result.entry.swimmer }
            finalists = finalists + selection.swimOffRequired.filter { it.result.entry.swimmer in winners }
                .sortedBy { winners.indexOf(it.result.entry.swimmer) }
        }
        if (finalists.isEmpty()) return "Nobody in the prelims of event ${prelims.number} has a place"
        val entries = finalists.map { ranked ->
            ranked.result.entry.copy(
                id = newEntryId(), eventId = finals.id, seedTime = ranked.result.time, seedCourse = null,
                exhibition = false, heat = null, lane = null,
            )
        }
        val seeder = dev.onemeet.core.seeding.Seeder(session.poolFor(finals), minimumFirstHeatSize = 0, random = kotlin.random.Random(finals.id.hashCode()))
        var seeded = seeder.seed(entries, dev.onemeet.core.seeding.SeedingMethod.Standard).assigned()
        if (finals.bonusHeat) {
            // The next fastest swimmers after the finalists swim a bonus heat first (heat 1), for a time only.
            val inFinals = finalists.map { it.result.entry.id }.toSet()
            val bonus = session.ranked(source.id).filter { it.place != null && it.result.entry.id !in inFinals }.sortedBy { it.place }
                .take(session.poolFor(finals).usableLanes.size)
                .map { ranked ->
                    ranked.result.entry.copy(
                        id = newEntryId(), eventId = finals.id, seedTime = ranked.result.time, seedCourse = null,
                        exhibition = true, heat = null, lane = null,
                    )
                }
            if (bonus.isNotEmpty()) {
                seeded = seeder.seed(bonus, dev.onemeet.core.seeding.SeedingMethod.Standard).assigned() + seeded.map { it.copy(heat = it.heat!! + 1) }
            }
        }
        return write("Seed finals of event ${prelims.number}") {
            session.entriesFor(finals.id).forEach { store.deleteEntry(it.id) }
            seeded.forEach(store::saveEntry)
        }
    }

    /** Creates and seeds a swim-off between the swimmers tied for the last place in the finals of [prelimsId]. */
    fun createSwimOff(prelimsId: EventId): String? {
        refresh()
        val prelims = session.event(prelimsId) ?: return "That event no longer exists"
        val tied = session.finalsBubbleTie(prelims)
        if (tied.isEmpty()) return "Nobody is tied for the last place in the finals of event ${prelims.number}"
        if (session.swimOffOf(prelims) != null) return "Event ${prelims.number} already has a swim-off"
        val swimOff = prelims.copy(id = newEventId(), round = dev.onemeet.core.model.Round.SWIM_OFF, qualifyingTime = null, cutoffTime = null, finalHeats = 1)
        val entries = tied.map { e ->
            e.copy(id = newEntryId(), eventId = swimOff.id, seedTime = session.resultOf(e.id)?.time, seedCourse = null, exhibition = false, heat = null, lane = null)
        }
        val heats = dev.onemeet.core.seeding.Seeder(session.poolFor(swimOff), minimumFirstHeatSize = 0, random = kotlin.random.Random(swimOff.id.hashCode()))
            .seed(entries, dev.onemeet.core.seeding.SeedingMethod.Standard)
        return write("Create swim-off for event ${prelims.number}") {
            store.saveEvent(swimOff)
            heats.assigned().forEach(store::saveEntry)
        }
    }

    /** Checks swimmers in (or takes their check-in back) for an event with positive check-in. */
    fun setCheckedIn(entryIds: List<EntryId>, checkedIn: Boolean): String? {
        refresh()
        val entries = entryIds.mapNotNull { id -> session.entries.firstOrNull { it.id == id } }.filter { it.checkedIn != checkedIn }
        if (entries.isEmpty()) return null
        val event = session.event(entries.first().eventId)
        val who = if (entries.size == 1) session.swimmerName(entries.single().swimmer) else plural(entries.size, "swimmer")
        val action = (if (checkedIn) "Check in $who" else "Take back check-in of $who") + " for event ${event?.number}"
        return write(action) { entries.forEach { store.saveEntry(it.copy(checkedIn = checkedIn)) } }
    }

    // --- Official results -----------------------------------------------------------------------

    /** Why an event's results can't change: they're official. `null` when they aren't. */
    fun officialLock(eventId: EventId): String? = session.event(eventId)?.takeIf { it.official }?.let {
        "The results of event ${it.number} are official. Take the official mark back (Run screen) to change them."
    }

    /** Swimmers of a seeded event still without a result (scratches and swimmers not checked in don't count). */
    fun missingResults(eventId: EventId): List<Entry> = session.heats(eventId).flatMap { h -> h.lanes.map { it.entry } }
        .filter { session.resultOf(it.id) == null }

    /**
     * Makes an event's results official (locked against changes), or takes that back. Refused while a
     * seeded swimmer has no result yet.
     */
    fun setOfficial(eventId: EventId, official: Boolean): String? {
        refresh()
        val event = session.event(eventId) ?: return "That event no longer exists"
        if (event.official == official) return null
        if (official) {
            if (!session.isSeeded(eventId)) return "Event ${event.number} hasn't been seeded or swum yet"
            val missing = missingResults(eventId)
            if (missing.isNotEmpty()) {
                return "${plural(missing.size, "swimmer")} in event ${event.number} ${if (missing.size == 1) "has" else "have"} no result yet: " +
                    missing.joinToString(", ") { session.swimmerName(it.swimmer) } + ". Type a time or a code (NS, DQ…) for each first."
            }
        }
        val action = if (official) "Make results of event ${event.number} official" else "Take back official results of event ${event.number}"
        return write(action) { store.saveEvent(event.copy(official = official)) }
    }

    // --- Records --------------------------------------------------------------------------------

    fun newRecordId() = dev.onemeet.core.model.RecordId(newId())

    fun saveRecord(record: dev.onemeet.core.model.SwimRecord): String? {
        refresh()
        val verb = if (session.records.any { it.id == record.id }) "Edit" else "Add"
        return write("$verb ${record.set} record (${record.distance} ${record.stroke.label(record.isRelay)})") { store.saveRecord(record) }
    }

    fun deleteRecord(id: dev.onemeet.core.model.RecordId): String? {
        refresh()
        val record = session.records.firstOrNull { it.id == id } ?: return null
        return write("Delete ${record.set} record (${record.distance} ${record.stroke.label(record.isRelay)})") { store.deleteRecord(id) }
    }

    /** Adds many records in one action, e.g. from a CSV file. */
    fun importRecords(records: List<dev.onemeet.core.model.SwimRecord>, source: String): String? {
        refresh()
        if (records.isEmpty()) return null
        return write("Import ${plural(records.size, "record")} from $source") { records.forEach(store::saveRecord) }
    }

    /**
     * Updates every record broken in this meet to the fastest swim that broke it (time, holder, team,
     * date of its session or the meet's first day), in one action.
     */
    fun updateBrokenRecords(): String? {
        refresh()
        val broken = session.brokenRecords()
        if (broken.isEmpty()) return null
        return write("Update ${plural(broken.size, "broken record")}") {
            broken.forEach { (record, result) ->
                val entry = result.entry
                val team = session.team(entry.teamId)
                val day = session.schedule.sessionOf(entry.eventId)?.day ?: session.meet.startDate
                val holder = when (val s = entry.swimmer) {
                    is Swimmer.Individual -> session.athlete(s.athleteId)?.let { "${it.displayName}" } ?: session.swimmerName(s)
                    is Swimmer.Relay -> session.swimmerName(s)
                }
                store.saveRecord(record.copy(time = result.time!!, holder = holder, team = team?.code.orEmpty(), date = day))
            }
        }
    }

    // --- Time standards -------------------------------------------------------------------------

    fun newStandardId() = dev.onemeet.core.model.StandardId(newId())

    fun saveStandard(standard: dev.onemeet.core.model.TimeStandard): String? {
        refresh()
        val verb = if (session.standards.any { it.id == standard.id }) "Edit" else "Add"
        return write("$verb ${standard.set} standard (${standard.distance} ${standard.stroke.label(standard.isRelay)})") { store.saveStandard(standard) }
    }

    fun deleteStandard(id: dev.onemeet.core.model.StandardId): String? {
        refresh()
        val s = session.standards.firstOrNull { it.id == id } ?: return null
        return write("Delete ${s.set} standard (${s.distance} ${s.stroke.label(s.isRelay)})") { store.deleteStandard(id) }
    }

    /** Deletes every standard of a set (e.g. last season's "AAAA") in one action. */
    fun deleteStandardSet(set: String): String? {
        refresh()
        val doomed = session.standards.filter { it.set == set }
        if (doomed.isEmpty()) return null
        return write("Delete ${plural(doomed.size, "$set standard")}") { doomed.forEach { store.deleteStandard(it.id) } }
    }

    fun importStandards(standards: List<dev.onemeet.core.model.TimeStandard>, source: String): String? {
        refresh()
        if (standards.isEmpty()) return null
        return write("Import ${plural(standards.size, "time standard")} from $source") { standards.forEach(store::saveStandard) }
    }

    // --- Seeding --------------------------------------------------------------------------------

    /**
     * Seeds the events and stores their heats and lanes, in one action. From then on the heats stay as
     * they are until reseeded. Events that already have results are left alone (they've been swum).
     */
    fun seedEvents(eventIds: List<EventId>, method: SeedingMethod): String? {
        refresh()
        val events = eventIds.distinct().mapNotNull(session::event).filter { !session.hasSwum(it.id) && !it.official }
        if (events.isEmpty()) return null
        val action = if (events.size == 1) "Seed event ${events.single().number}" else "Seed ${plural(events.size, "event")}"
        return write(action) {
            events.forEach { event -> session.seed(event.id, method).assigned().forEach(store::saveEntry) }
        }
    }

    /** Forgets an event's heats, so it's seeded afresh next time. Refused once it has results. */
    fun clearSeeding(eventId: EventId): String? {
        refresh()
        val event = session.event(eventId) ?: return null
        officialLock(eventId)?.let { return it }
        if (session.hasSwum(eventId)) return "Event ${event.number} already has results, so its heats can't change"
        val seeded = session.entriesFor(eventId).filter { it.isSeeded }
        if (seeded.isEmpty()) return null
        return write("Clear seeding of event ${event.number}") { seeded.forEach { store.saveEntry(it.seededAt(null, null)) } }
    }

    /**
     * Removes results, seeding or entries from [eventIds] in one action (e.g. after a practice run, or to
     * start an event again). Results include scratches; purged events are no longer official. Events left
     * with nothing to remove are skipped.
     */
    fun purge(eventIds: List<EventId>, what: Purge): String? {
        refresh()
        val events = eventIds.distinct().mapNotNull(session::event)
        val plan = PurgePlan.of(session, events, what)
        if (plan.isEmpty) return "There's nothing to remove"
        val scope = if (plan.events.size == 1) "event ${plan.events.single().number}" else plural(plan.events.size, "event")
        return write("Purge ${what.label.lowercase()} of $scope") {
            plan.events.filter { it.official }.forEach { store.saveEvent(it.copy(official = false)) }
            when (what) {
                Purge.ENTRIES -> plan.entries.forEach { store.deleteEntry(it.id) }
                else -> {
                    plan.results.forEach { store.deleteResult(it.entry.id) }
                    if (what == Purge.RESULTS_AND_SEEDING) plan.seeded.forEach { store.saveEntry(it.seededAt(null, null)) }
                }
            }
        }
    }

    /** Deletes an event with all of its entries and results. */
    fun deleteEvent(id: EventId): String? {
        refresh()
        val event = session.event(id) ?: return null
        return write("Delete event ${event.number}: ${event.title(session.meet.course)}", notice = "Deleted event ${event.number}") {
            store.deleteEvent(id)
        }
    }

    // --- Entries --------------------------------------------------------------------------------

    fun saveEntry(edited: Entry): String? {
        refresh()
        // Editing an entry's details (the entry dialog knows nothing of heats or check-in) keeps its heat,
        // lane and check-in.
        // A new entry after the entry deadline is late (an edit keeps what the form says: the referee may waive it).
        val entry = session.entries.firstOrNull { it.id == edited.id }?.takeIf { it.eventId == edited.eventId }?.let { old ->
            (if (edited.heat == null) edited.seededAt(old.heat, old.lane) else edited).copy(checkedIn = edited.checkedIn || old.checkedIn)
        } ?: edited.copy(late = edited.late || (session.entries.none { it.id == edited.id } && session.meet.isLate(today())))
        val event = session.event(entry.eventId) ?: return "That event no longer exists"
        deletedElsewhere(entry.id.value, session.entries.any { it.id == entry.id }, "This entry")?.let { return it }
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
                for (id in s.swimmers) {
                    val athlete = session.athlete(id) ?: return "A swimmer on this relay no longer exists"
                    if (athlete.teamId != s.teamId) return "${athlete.displayName} swims for ${session.team(athlete.teamId)?.code}, not ${team.code}"
                    others.firstOrNull { (it.swimmer as? Swimmer.Relay)?.swimmers?.contains(id) == true }?.let {
                        return "${athlete.displayName} is already on ${session.swimmerName(it.swimmer)} in event ${event.number}"
                    }
                }
            }
        }
        val who = session.swimmerName(entry.swimmer)
        val action = if (others.size == session.entriesFor(event.id).size) "Enter $who in event ${event.number}" else "Edit entry of $who in event ${event.number}"
        return write(action) { store.saveEntry(entry) }
    }

    /**
     * The entry grid: sets [athleteId]'s individual entries in [events] to [entered] (event → seed time,
     * `null` = NT), as one action. New entries are added (late after the deadline), changed seed times saved
     * (in the meet's course), and entries in [events] that aren't in [entered] removed. A swim with a result
     * can't be removed here. Events the athlete joins or leaves lose their heats if not swum yet ([unseedsOnChange]).
     */
    fun saveAthleteEntries(athleteId: dev.onemeet.core.model.AthleteId, events: List<EventId>, entered: Map<EventId, dev.onemeet.core.time.SwimTime?>): String? {
        refresh()
        val athlete = session.athlete(athleteId) ?: return "That athlete no longer exists"
        val current = session.individualEntriesOf(athleteId).associateBy { it.eventId }
        val late = session.meet.isLate(today())
        val saves = mutableListOf<Entry>()
        val removes = mutableListOf<Entry>()
        for (eventId in events.distinct()) {
            val event = session.event(eventId) ?: return "That event no longer exists"
            val old = current[eventId]
            val wanted = eventId in entered
            val seed = entered[eventId]
            when {
                wanted && old == null -> {
                    if (event.isRelay) return "Event ${event.number} is a relay. Enter a relay team instead."
                    saves += Entry(newEntryId(), eventId, Swimmer.Individual(athleteId, athlete.teamId), seed, late = late)
                }
                wanted && old != null && old.seedTime != seed -> saves += old.copy(seedTime = seed, seedCourse = null)
                !wanted && old != null -> removes += old
            }
        }
        (saves + removes).map { it.eventId }.distinct().forEach { id -> officialLock(id)?.let { return it } }
        removes.firstOrNull { session.resultOf(it.id)?.let { r -> r.status != dev.onemeet.core.results.ResultStatus.SCRATCHED } == true }?.let {
            return "${athlete.displayName} has a result in event ${session.event(it.eventId)?.number}, so that entry stays. Delete the result on the Run screen first."
        }
        if (saves.isEmpty() && removes.isEmpty()) return null
        // Joining or leaving a seeded event that hasn't been swum clears its heats (a new seed time alone doesn't).
        val joinedOrLeft = (saves.filter { it.eventId !in current } + removes).map { it.eventId }.distinct()
        val removed = removes.map { it.id }.toSet()
        val unseed = joinedOrLeft.flatMap(::unseedsOnChange).filter { it.id !in removed }
        return write("Entries of ${athlete.displayName}") {
            saves.forEach(store::saveEntry)
            removes.forEach { store.deleteEntry(it.id) }
            unseed.forEach { store.saveEntry(it.seededAt(null, null)) }
        }
    }

    /**
     * Enters [athleteId] in the individual event [eventId] with [seedTime] (`null` = NT), from the Athletes
     * screen, as one action. If the event is seeded but not swum yet, its heats are cleared so it's seeded
     * again with the new swimmer ([unseedsOnChange]); once swum, the heats stay and the swimmer is unseeded.
     */
    fun enterAthlete(athleteId: dev.onemeet.core.model.AthleteId, eventId: EventId, seedTime: dev.onemeet.core.time.SwimTime?): String? {
        refresh()
        val athlete = session.athlete(athleteId) ?: return "That athlete no longer exists"
        val event = session.event(eventId) ?: return "That event no longer exists"
        if (event.isRelay) return "Event ${event.number} is a relay. Enter a relay team instead."
        officialLock(eventId)?.let { return it }
        if (session.individualEntriesOf(athleteId).any { it.eventId == eventId }) return "${athlete.displayName} is already entered in event ${event.number}"
        val entry = Entry(newEntryId(), eventId, Swimmer.Individual(athleteId, athlete.teamId), seedTime, late = session.meet.isLate(today()))
        val unseed = unseedsOnChange(eventId)
        val action = "Enter ${athlete.displayName} in event ${event.number}" + if (unseed.isNotEmpty()) " (seeding cleared)" else ""
        return write(action) {
            store.saveEntry(entry)
            unseed.forEach { store.saveEntry(it.seededAt(null, null)) }
        }
    }

    /**
     * Takes a swimmer out of an individual event from the Athletes screen, as one action with an Undo
     * prompt. A seeded event that hasn't been swum loses its heats, as with [enterAthlete]. A swim with a
     * result stays (scratch it or delete the result instead).
     */
    fun withdrawEntry(id: EntryId): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == id } ?: return null
        val event = session.event(entry.eventId) ?: return null
        officialLock(event.id)?.let { return it }
        val who = (entry.swimmer as? Swimmer.Individual)?.let { session.athlete(it.athleteId)?.displayName } ?: session.swimmerName(entry.swimmer)
        session.resultOf(id)?.takeIf { it.status != dev.onemeet.core.results.ResultStatus.SCRATCHED }?.let {
            return "$who has a result in event ${event.number}, so the entry stays. Delete the result on the Run screen first."
        }
        val unseed = unseedsOnChange(event.id).filter { it.id != id }
        val cleared = if (unseed.isNotEmpty() || (entry.isSeeded && session.isSeeded(event.id) && !session.hasSwum(event.id))) " (seeding cleared)" else ""
        return write("Remove $who from event ${event.number}$cleared", notice = "Removed $who from event ${event.number}$cleared") {
            store.deleteEntry(id)
            unseed.forEach { store.saveEntry(it.seededAt(null, null)) }
        }
    }

    /** The entries whose heats are cleared when a swimmer joins or leaves [eventId]: all of them if it's seeded and not yet swum. */
    fun unseedsOnChange(eventId: EventId): List<Entry> =
        if (session.hasSwum(eventId)) emptyList() else session.entriesFor(eventId).filter { it.isSeeded }

    /** Deletes an entry with its result. */
    fun deleteEntry(id: EntryId): String? {
        refresh()
        val entry = session.entries.firstOrNull { it.id == id } ?: return null
        officialLock(entry.eventId)?.let { return it }
        val event = session.event(entry.eventId)
        val who = session.swimmerName(entry.swimmer)
        return write("Remove $who from event ${event?.number}", notice = "Removed $who from event ${event?.number}") { store.deleteEntry(id) }
    }

    // --- Sessions -------------------------------------------------------------------------------

    /**
     * Adds or edits a session. Session numbers are unique. Events listed in it that are in another
     * session move here (an event is swum once); events that no longer exist are dropped.
     */
    fun saveSession(updated: Session): String? {
        refresh()
        deletedElsewhere(updated.id.value, findSession(updated.id) != null, "Session ${updated.number}")?.let { return it }
        session.sessions.firstOrNull { it.id != updated.id && it.number == updated.number }?.let {
            return "Session number ${updated.number} is already used by ${it.title}"
        }
        val cleaned = updated.copy(eventIds = updated.eventIds.filter { session.event(it) != null })
        val verb = if (findSession(updated.id) == null) "Add" else "Edit"
        return write("$verb ${label(cleaned)}") { saveWithEvents(cleaned) }
    }

    /** Deletes a session. Its events stay in the meet, unscheduled. */
    fun deleteSession(id: SessionId): String? {
        refresh()
        val s = findSession(id) ?: return null
        return write("Delete ${label(s)}", notice = "Deleted session ${s.number}") { store.deleteSession(id) }
    }

    /** Adds [eventIds] to the end of the session, in that order, moving them out of any other session. */
    fun addEventsToSession(id: SessionId, eventIds: List<EventId>): String? {
        refresh()
        val s = findSession(id) ?: return "That session no longer exists"
        val added = eventIds.distinct().filter { it !in s.eventIds && session.event(it) != null }
        if (added.isEmpty()) return null
        val what = if (added.size == 1) "event ${session.event(added.single())!!.number}" else "${added.size} events"
        return write("Add $what to session ${s.number}") { saveWithEvents(s.withEvents(added)) }
    }

    /** Takes an event out of its session; it stays in the meet, unscheduled. */
    fun removeEventFromSession(id: SessionId, eventId: EventId): String? {
        refresh()
        val s = findSession(id)?.takeIf { eventId in it.eventIds } ?: return null
        return write("Remove event ${session.event(eventId)?.number} from session ${s.number}") {
            store.saveSession(s.withoutEvents(listOf(eventId)))
        }
    }

    /** Moves an event [by] places within its session (negative = earlier). */
    fun moveEventInSession(id: SessionId, eventId: EventId, by: Int): String? {
        refresh()
        val s = findSession(id)?.takeIf { eventId in it.eventIds } ?: return null
        val moved = s.withEventMoved(eventId, by)
        if (moved == s) return null
        val direction = if (by < 0) "earlier" else "later"
        return write("Move event ${session.event(eventId)?.number} $direction in session ${s.number}") { store.saveSession(moved) }
    }

    /** How many events [renumberEventsInSwimmingOrder] would renumber. */
    fun eventsToRenumber(): Int {
        val numbers = session.schedule.numbersInSwimmingOrder()
        return session.events.count { numbers[it.id] != it.number }
    }

    /** Renumbers every event to follow the swimming order (see `Schedule.numbersInSwimmingOrder`). */
    fun renumberEventsInSwimmingOrder(): String? {
        refresh()
        val numbers = session.schedule.numbersInSwimmingOrder()
        val changed = session.events.filter { numbers[it.id] != it.number }.map { it.copy(number = numbers.getValue(it.id)) }
        if (changed.isEmpty()) return null
        return write("Renumber events in swimming order") {
            parkEvents(changed)
            changed.forEach(store::saveEvent)
        }
    }

    /**
     * Event number and round are unique together, so swapping numbers would clash halfway. Moves
     * [events] to unused numbers first; the caller then saves their real numbers.
     */
    private fun parkEvents(events: List<Event>) {
        var free = (snapshot.events.map { it.number } + events.map { it.number }).maxOrNull() ?: 0
        events.forEach { store.saveEvent(it.copy(number = ++free)) }
    }

    private fun findSession(id: SessionId) = session.session(id)

    private fun label(s: Session) = "session ${s.number}" + if (s.name.isBlank()) "" else " (${s.name.trim()})"

    /** Saves [s], first taking its events out of any other session (the file allows one session per event). */
    private fun saveWithEvents(s: Session) {
        session.sessions.filter { it.id != s.id && it.eventIds.any { e -> e in s.eventIds } }
            .forEach { store.saveSession(it.withoutEvents(s.eventIds)) }
        store.saveSession(s)
    }

    // --- Undo / redo ----------------------------------------------------------------------------

    /** Whether [action] is the one Undo would undo next (not, say, an action made since in another window). */
    fun isNextUndo(action: Action): Boolean {
        refresh()
        val next = undoStack.lastOrNull() ?: return false
        return next.description == action.description && next.diff == action.diff
    }

    /** Undoes the most recent action. Returns `null` on success or a message. */
    fun undo(): String? {
        refresh()
        val action = undoStack.lastOrNull() ?: return "There's nothing to undo"
        return replay(action, undoStack, redoStack, "Undo", action.diff.reversed())
    }

    /** Redoes the most recently undone action. Returns `null` on success or a message. */
    fun redo(): String? {
        refresh()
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
            session = MeetSession(current, nameFormat)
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
        // 1. Remove results and entries (they refer to everything else), and removed sessions.
        diff.results.filter { it.isRemoved }.forEach { store.deleteResult(it.before!!.entry.id) }
        diff.entries.filter { it.isRemoved }.forEach { store.deleteEntry(it.before!!.id) }
        diff.sessions.filter { it.isRemoved }.forEach { store.deleteSession(it.before!!.id) }
        diff.records.filter { it.isRemoved }.forEach { store.deleteRecord(it.before!!.id) }
        diff.standards.filter { it.isRemoved }.forEach { store.deleteStandard(it.before!!.id) }
        // Sessions that give events away let go of them first, so the session receiving one can take it.
        val released = diff.sessions.mapNotNull { c ->
            val before = c.before ?: return@mapNotNull null
            val after = c.after ?: return@mapNotNull null
            if (before.eventIds.all { it in after.eventIds }) null
            else after.copy(eventIds = after.eventIds.filter { it in before.eventIds }).also(store::saveSession)
        }
        // 2. Add and update, parents before children.
        diff.meet?.after?.let(store::saveMeet)
        parkEvents(diff.events.filter { it.before != null && it.after != null && it.before!!.number != it.after!!.number }.map { it.after!! })
        diff.teams.mapNotNull { it.after }.forEach(store::saveTeam)
        diff.athletes.mapNotNull { it.after }.forEach(store::saveAthlete)
        diff.events.mapNotNull { it.after }.forEach(store::saveEvent)
        diff.entries.mapNotNull { it.after }.forEach(store::saveEntry)
        diff.results.mapNotNull { it.after }.forEach(store::saveResult)
        diff.sessions.mapNotNull { it.after }.filter { it !in released }.forEach(store::saveSession)
        diff.records.mapNotNull { it.after }.forEach(store::saveRecord)
        diff.standards.mapNotNull { it.after }.forEach(store::saveStandard)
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
            ownTransaction("Clear undo") {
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
        var done: Action? = null
        var stale = false
        val after = try {
            ownTransaction(action) {
                // Normally fresh (edits refresh first); re-read if another writer slipped in since, so the
                // undo diff holds only this edit's changes.
                stale = store.revision.value != seenRevision
                val before = if (stale) store.snapshot() else snapshot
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
                seenRevision = store.revision.value
                snapshot = store.snapshot()
                session = MeetSession(snapshot, nameFormat)
            } catch (_: Exception) {
            }
            return e.message ?: "The change could not be saved"
        }
        snapshot = after
        session = MeetSession(after, nameFormat)
        if (stale) {
            // Someone else's change came first: take the undo lists from the file, which has both.
            seenRevision = -1
            refresh()
            lastNotice = done?.takeIf { notice != null }
            return null
        }
        done?.let {
            undoStack.addLast(it)
            while (undoStack.size > maxUndo) undoStack.removeFirst()
            redoStack.clear()
            updateLabels()
            if (notice != null) lastNotice = it
        }
        return null
    }

    /**
     * Runs [block] in a store transaction and notes that this editor has seen its own commit. If
     * someone else also committed meanwhile, [seenRevision] stays behind so the next [refresh] reloads.
     */
    private fun <R> ownTransaction(description: String, block: () -> R): R {
        var inside = 0L
        busy++
        try {
            val result = store.transaction(description) {
                inside = store.revision.value
                block()
            }
            if (inside == seenRevision && store.revision.value <= inside + 1) seenRevision = store.revision.value
            return result
        } finally {
            busy--
        }
    }

    /** Refuses to save a record someone else deleted: saving would silently bring it back. */
    private fun deletedElsewhere(id: String, exists: Boolean, name: String): String? =
        if (!exists && id in goneElsewhere) "$name was deleted in another window, so these changes can't be saved." else null

    private fun MeetSnapshot.recordIds(): Set<String> =
        (teams.map { it.id.value } + athletes.map { it.id.value } + events.map { it.id.value } + entries.map { it.id.value } + sessions.map { it.id.value }).toSet()

    private fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"
}

/** Today in the computer's time zone. */
@OptIn(kotlin.time.ExperimentalTime::class)
fun systemToday(): kotlinx.datetime.LocalDate =
    kotlin.time.Clock.System.todayIn(kotlinx.datetime.TimeZone.currentSystemDefault())

/** What [MeetEditor.purge] removes. */
enum class Purge(val label: String) {
    /** Results and scratches; the heats stay. */
    RESULTS("Results"),

    /** Results, scratches and heats: the events are as before seeding. */
    RESULTS_AND_SEEDING("Results and seeding"),

    /** Entries, with their results and heats. */
    ENTRIES("Entries"),
}

/** What a purge of [events] would remove: results, seeded entries, entries. */
data class PurgePlan(val events: List<Event>, val results: List<dev.onemeet.core.results.Result>, val seeded: List<Entry>, val entries: List<Entry>) {
    val isEmpty: Boolean get() = events.isEmpty()

    /** "34 results, 6 seeded events", in words. */
    fun summary(what: Purge): String = when (what) {
        Purge.RESULTS -> "Removes ${amount(results.size, "result")} (scratches included) from ${amount(events.size, "event")}. The heats stay."
        Purge.RESULTS_AND_SEEDING -> "Removes ${amount(results.size, "result")} (scratches included) and the heats of ${amount(events.size, "event")}."
        Purge.ENTRIES -> "Deletes ${amount(entries.size, "entry", "entries")}, with their results and heats, from ${amount(events.size, "event")}."
    }

    companion object {
        fun of(session: dev.onemeet.app.MeetSession, events: List<Event>, what: Purge): PurgePlan {
            val results = events.flatMap { session.resultsFor(it.id) }
            val seeded = events.flatMap { session.entriesFor(it.id) }.filter { it.isSeeded }
            val entries = events.flatMap { session.entriesFor(it.id) }
            val touched = events.filter { e ->
                when (what) {
                    Purge.RESULTS -> results.any { it.entry.eventId == e.id }
                    Purge.RESULTS_AND_SEEDING -> results.any { it.entry.eventId == e.id } || seeded.any { it.eventId == e.id }
                    Purge.ENTRIES -> entries.any { it.eventId == e.id }
                }
            }
            return PurgePlan(touched, results, seeded, entries)
        }
    }
}

private fun amount(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"
