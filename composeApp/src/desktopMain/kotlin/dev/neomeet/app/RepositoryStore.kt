package dev.neomeet.app

import dev.neomeet.app.edit.ActionStack
import dev.neomeet.app.edit.MeetStore
import dev.neomeet.app.edit.SavedAction
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import dev.neomeet.data.MeetRepository
import dev.neomeet.data.UndoAction
import dev.neomeet.data.UndoStack

/** [MeetStore] backed by the open meet file: every edit is committed to disk immediately. */
class RepositoryStore(private val repository: MeetRepository) : MeetStore {
    override val revision = repository.revision
    override fun snapshot(): MeetSnapshot = repository.snapshot()
    override fun <R> transaction(description: String, body: () -> R): R = repository.transaction(description, body)
    override fun saveMeet(meet: Meet) = repository.saveMeet(meet)
    override fun saveTeam(team: Team) = repository.saveTeam(team)
    override fun deleteTeam(id: TeamId) = repository.deleteTeam(id)
    override fun saveAthlete(athlete: Athlete) = repository.saveAthlete(athlete)
    override fun deleteAthlete(id: AthleteId) = repository.deleteAthlete(id)
    override fun saveEvent(event: Event) = repository.saveEvent(event)
    override fun deleteEvent(id: EventId) = repository.deleteEvent(id)
    override fun saveEntry(entry: Entry) = repository.saveEntry(entry)
    override fun deleteEntry(id: EntryId) = repository.deleteEntry(id)
    override fun saveResult(result: Result) = repository.saveResult(result)
    override fun deleteResult(entryId: EntryId) = repository.deleteResult(entryId)
    override fun saveSession(session: Session) = repository.saveSession(session)
    override fun deleteSession(id: SessionId) = repository.deleteSession(id)
    override fun saveRecord(record: dev.neomeet.core.model.SwimRecord) = repository.saveRecord(record)
    override fun deleteRecord(id: dev.neomeet.core.model.RecordId) = repository.deleteRecord(id)
    override fun saveStandard(standard: dev.neomeet.core.model.TimeStandard) = repository.saveStandard(standard)
    override fun deleteStandard(id: dev.neomeet.core.model.StandardId) = repository.deleteStandard(id)

    override fun savedActions(stack: ActionStack) = repository.undoActions(stack.stored).map { SavedAction(it.description, it.diff) }
    override fun pushAction(stack: ActionStack, action: SavedAction) = repository.pushUndoAction(stack.stored, UndoAction(action.description, action.diff))
    override fun popAction(stack: ActionStack) = repository.popUndoAction(stack.stored)
    override fun trimActions(stack: ActionStack, keep: Int) = repository.trimUndoActions(stack.stored, keep)
    override fun clearActions(stack: ActionStack) = repository.clearUndoActions(stack.stored)

    private val ActionStack.stored: UndoStack
        get() = when (this) {
            ActionStack.UNDO -> UndoStack.UNDO
            ActionStack.REDO -> UndoStack.REDO
        }
}
