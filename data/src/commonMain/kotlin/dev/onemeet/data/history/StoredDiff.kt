package dev.onemeet.data.history

import dev.onemeet.core.model.MeetDiff
import dev.onemeet.core.model.RecordChange
import dev.onemeet.core.results.Result
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.time.SwimTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A [MeetDiff] as stored in the `undo_action` table, so undo survives closing and reopening a meet.
 *
 * **This is a stored file format**, with the same rules as [Change]: never rename or remove a
 * property, and new properties need defaults. It reuses the history records.
 */
@Serializable
data class StoredDiff(
    val meet: StoredChange<MeetRecord>? = null,
    val teams: List<StoredChange<TeamRecord>> = emptyList(),
    val athletes: List<StoredChange<AthleteRecord>> = emptyList(),
    val events: List<StoredChange<EventRecord>> = emptyList(),
    val entries: List<StoredChange<EntryRecord>> = emptyList(),
    val results: List<StoredChange<StoredResult>> = emptyList(),
    val sessions: List<StoredChange<SessionRecord>> = emptyList(),
    val records: List<StoredChange<SwimRecordRecord>> = emptyList(),
    val standards: List<StoredChange<TimeStandardRecord>> = emptyList(),
) {
    fun toDomain() = MeetDiff(
        meet = meet?.map { it.toDomain() },
        teams = teams.map { c -> c.map { it.toDomain() } },
        athletes = athletes.map { c -> c.map { it.toDomain() } },
        events = events.map { c -> c.map { it.toDomain() } },
        entries = entries.map { c -> c.map { it.toDomain() } },
        results = results.map { c -> c.map { it.toDomain() } },
        sessions = sessions.map { c -> c.map { it.toDomain() } },
        records = records.map { c -> c.map { it.toDomain() } },
        standards = standards.map { c -> c.map { it.toDomain() } },
    )

    companion object {
        private val json = Json { encodeDefaults = false; ignoreUnknownKeys = true }

        fun of(diff: MeetDiff) = StoredDiff(
            meet = diff.meet?.let { StoredChange.of(it, MeetRecord::of) },
            teams = diff.teams.map { StoredChange.of(it, TeamRecord::of) },
            athletes = diff.athletes.map { StoredChange.of(it, AthleteRecord::of) },
            events = diff.events.map { StoredChange.of(it, EventRecord::of) },
            entries = diff.entries.map { StoredChange.of(it, EntryRecord::of) },
            results = diff.results.map { StoredChange.of(it, StoredResult::of) },
            sessions = diff.sessions.map { StoredChange.of(it, SessionRecord::of) },
            records = diff.records.map { StoredChange.of(it, SwimRecordRecord::of) },
            standards = diff.standards.map { StoredChange.of(it, TimeStandardRecord::of) },
        )

        fun encode(diff: MeetDiff): String = json.encodeToString(serializer(), of(diff))
        fun decode(text: String): MeetDiff = json.decodeFromString(serializer(), text).toDomain()
    }
}

/** One record before and after; `null` before = added, `null` after = removed. */
@Serializable
data class StoredChange<T>(val before: T? = null, val after: T? = null) {
    fun <R> map(f: (T) -> R) = RecordChange(before?.let(f), after?.let(f))

    companion object {
        fun <D, T> of(change: RecordChange<D>, f: (D) -> T) = StoredChange(change.before?.let(f), change.after?.let(f))
    }
}

/** A result together with the entry it belongs to (a domain [Result] carries its entry). */
@Serializable
data class StoredResult(val entry: EntryRecord, val result: ResultRecord) {
    fun toDomain() = Result(
        entry = entry.toDomain(),
        time = result.time?.let(::SwimTime),
        status = ResultStatus.valueOf(result.status),
        splits = result.splits.map(::SwimTime),
        dqReason = result.dqReason,
        watches = result.watches.map(::SwimTime),
    )

    companion object {
        fun of(r: Result) = StoredResult(EntryRecord.of(r.entry), ResultRecord.of(r))
    }
}
