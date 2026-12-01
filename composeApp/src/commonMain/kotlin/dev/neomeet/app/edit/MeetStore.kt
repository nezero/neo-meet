package dev.neomeet.app.edit

import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result

/**
 * Where edits are written. On the desktop this is the open meet file's `MeetRepository`, so every
 * edit is on disk as soon as the call returns. Kept as an interface because `commonMain` can't see `:data`.
 */
interface MeetStore {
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
}
