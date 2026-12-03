package dev.neomeet.data.history

import dev.neomeet.core.time.SwimTime

/**
 * Describes history changes in words a person reads ("Result 1:02.34 for Adams, Ava in event 1")
 * instead of record ids. Names come from every change in [history], so records deleted since still
 * have their names.
 */
class ChangeDescriber(history: List<Change>) {
    private val athletes = mutableMapOf<String, String>()
    private val teams = mutableMapOf<String, String>()
    private val events = mutableMapOf<String, Int>()
    private val entries = mutableMapOf<String, EntryRecord>()
    private val sessions = mutableMapOf<String, Int>()

    init {
        history.forEach { c ->
            when (c) {
                is Change.AthleteSaved -> athletes[c.athlete.id] = "${c.athlete.lastName}, ${c.athlete.firstName}"
                is Change.TeamSaved -> teams[c.team.id] = c.team.code
                is Change.EventSaved -> events[c.event.id] = c.event.number
                is Change.EntrySaved -> entries[c.entry.id] = c.entry
                is Change.SessionSaved -> sessions[c.session.id] = c.session.number
                else -> {}
            }
        }
    }

    private fun athlete(id: String) = athletes[id] ?: id
    private fun team(id: String) = teams[id] ?: id
    private fun event(id: String) = events[id]?.let { "event $it" } ?: "event $id"

    private fun swimmer(entry: EntryRecord): String =
        entry.athleteId?.let(::athlete) ?: "${team(entry.teamId)} '${entry.relayLetter}'"

    /** "Adams, Ava in event 1", or the id if the entry is unknown. */
    private fun entry(id: String): String = entries[id]?.let { "${swimmer(it)} in ${event(it.eventId)}" } ?: "entry $id"

    private fun time(hundredths: Int?) = hundredths?.let { SwimTime(it).format() }

    fun describe(change: Change): String = when (change) {
        is Change.MeetSaved -> "Meet setup: ${change.meet.name}"
        is Change.TeamSaved -> "Team ${change.team.code} (${change.team.name})"
        is Change.TeamDeleted -> "Team ${team(change.id)} deleted"
        is Change.AthleteSaved -> "Athlete ${change.athlete.lastName}, ${change.athlete.firstName}"
        is Change.AthleteDeleted -> "Athlete ${athlete(change.id)} deleted"
        is Change.EventSaved -> "Event ${change.event.number}"
        is Change.EventDeleted -> "${event(change.id).replaceFirstChar { it.uppercase() }} deleted"
        is Change.EntrySaved -> {
            val e = change.entry
            val details = listOfNotNull(
                "seed ${time(e.seedTime) ?: "NT"}",
                e.heat?.let { "heat $it lane ${e.lane}" },
                e.legs.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "legs ") { athlete(it) },
            )
            "Entry: ${swimmer(e)} in ${event(e.eventId)} (${details.joinToString(", ")})"
        }
        is Change.EntryDeleted -> "Entry removed: ${entry(change.id)}"
        is Change.ResultSaved -> {
            val r = change.result
            val what = if (r.status == "OK") time(r.time) else listOfNotNull(dev.neomeet.core.results.ResultStatus.valueOf(r.status).code, time(r.time)).joinToString(" ")
            "Result $what for ${entry(r.entryId)}" + (r.dqReason?.let { " ($it)" } ?: "")
        }
        is Change.ResultDeleted -> "Result removed for ${entry(change.entryId)}"
        is Change.SessionSaved -> "Session ${change.session.number}" + (change.session.name.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            ": ${change.session.eventIds.size} events"
        is Change.SessionDeleted -> "Session ${sessions[change.id] ?: change.id} deleted"
        is Change.RecordSaved -> change.record.toDomain().let { r -> "${r.set} record: ${r.distance} ${r.stroke.label(r.isRelay)} ${r.course.name}, ${r.time.format()}" + if (r.holder.isBlank()) "" else " (${r.holder})" }
        is Change.RecordDeleted -> "Record deleted"
        is Change.StandardSaved -> change.standard.toDomain().let { s -> "${s.set} standard: ${s.distance} ${s.stroke.label(s.isRelay)} ${s.course.name}, ${s.time.format()}" }
        is Change.StandardDeleted -> "Time standard deleted"
    }
}
