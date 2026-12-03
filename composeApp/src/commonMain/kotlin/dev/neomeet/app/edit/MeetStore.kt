package dev.neomeet.app.edit

import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetDiff
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import kotlinx.coroutines.flow.StateFlow

/**
 * Where edits are written. On the desktop this is the open meet file's `MeetRepository`, so every
 * edit is on disk as soon as the call returns. Kept as an interface because `commonMain` can't see `:data`.
 */
interface MeetStore {
    /**
     * Goes up after every committed transaction that wrote something, whoever wrote it (another
     * window's editor, an import). Editors follow it to stay in sync with the file.
     */
    val revision: StateFlow<Long>

    fun snapshot(): MeetSnapshot
    /** Runs [body] atomically, recorded in the meet's change history as one action called [description]. */
    fun <R> transaction(description: String, body: () -> R): R

    fun saveMeet(meet: Meet)
    fun saveTeam(team: Team)
    fun deleteTeam(id: TeamId)
    fun saveAthlete(athlete: Athlete)
    fun deleteAthlete(id: AthleteId)
    fun saveEvent(event: Event)
    fun deleteEvent(id: EventId)
    fun saveEntry(entry: Entry)
    fun deleteEntry(id: EntryId)
    fun saveResult(result: Result)
    fun deleteResult(entryId: EntryId)
    /** Saves a session with its events. An event in another session must be taken out of it first. */
    fun saveSession(session: Session)
    fun deleteSession(id: SessionId)
    fun saveRecord(record: dev.neomeet.core.model.SwimRecord)
    fun deleteRecord(id: dev.neomeet.core.model.RecordId)
    fun saveStandard(standard: dev.neomeet.core.model.TimeStandard)
    fun deleteStandard(id: dev.neomeet.core.model.StandardId)

    // Undo and redo are kept with the meet so they survive closing and reopening it. These writes are
    // not part of the change history. The editor calls them inside the edit's own transaction.

    /** The actions on [stack], oldest first. */
    fun savedActions(stack: ActionStack): List<SavedAction>
    fun pushAction(stack: ActionStack, action: SavedAction)
    /** Removes the top action of [stack]. */
    fun popAction(stack: ActionStack)
    /** Keeps only the newest [keep] actions of [stack]. */
    fun trimActions(stack: ActionStack, keep: Int)
    fun clearActions(stack: ActionStack)
}

enum class ActionStack { UNDO, REDO }

/** An undoable action as kept with the meet. */
data class SavedAction(val description: String, val diff: MeetDiff)
