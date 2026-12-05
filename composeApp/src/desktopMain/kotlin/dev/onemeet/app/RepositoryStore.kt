package dev.onemeet.app

import dev.onemeet.app.edit.ActionStack
import dev.onemeet.app.edit.MeetStore
import dev.onemeet.app.edit.SavedAction
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.Result
import dev.onemeet.data.MeetRepository
import dev.onemeet.data.UndoAction
import dev.onemeet.data.UndoStack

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
    override fun saveRecord(record: dev.onemeet.core.model.SwimRecord) = repository.saveRecord(record)
    override fun deleteRecord(id: dev.onemeet.core.model.RecordId) = repository.deleteRecord(id)
    override fun saveStandard(standard: dev.onemeet.core.model.TimeStandard) = repository.saveStandard(standard)
    override fun deleteStandard(id: dev.onemeet.core.model.StandardId) = repository.deleteStandard(id)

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
