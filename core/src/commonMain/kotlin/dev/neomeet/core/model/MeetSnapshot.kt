package dev.neomeet.core.model

import dev.neomeet.core.results.Result

/** Everything in one meet, as plain immutable data. Used to load, save, import and export a meet. */
data class MeetSnapshot(
    val meet: Meet,
    val teams: List<Team> = emptyList(),
    val athletes: List<Athlete> = emptyList(),
    val events: List<Event> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val results: List<Result> = emptyList(),
    /** Sessions and the events swum in each. Last, so older positional calls keep working. */
    val sessions: List<Session> = emptyList(),
    /** Records to beat (meet, pool, team…). */
    val records: List<SwimRecord> = emptyList(),
    /** Time standards (cuts) swims are measured against. */
    val standards: List<TimeStandard> = emptyList(),
) {
    val schedule: Schedule get() = Schedule(sessions, events)
}
