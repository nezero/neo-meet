package dev.onemeet.core.model

import dev.onemeet.core.results.Result

/**
 * One record's change: [before] is `null` when the record was added, [after] is `null` when it was
 * removed, and both are set when it was edited.
 */
data class RecordChange<T>(val before: T?, val after: T?) {
    init {
        require(before != null || after != null) { "A change needs a before or an after" }
    }

    val isAdded: Boolean get() = before == null
    val isRemoved: Boolean get() = after == null

    fun reversed(): RecordChange<T> = RecordChange(after, before)
}

/**
 * The difference between two states of a meet, record by record. It's what undo and redo apply:
 * undo applies [reversed], redo applies the diff itself.
 *
 * Records are matched by id (results by entry id). Lists keep a stable order (by id) so diffs are
 * deterministic.
 */
data class MeetDiff(
    val meet: RecordChange<Meet>? = null,
    val teams: List<RecordChange<Team>> = emptyList(),
    val athletes: List<RecordChange<Athlete>> = emptyList(),
    val events: List<RecordChange<Event>> = emptyList(),
    val entries: List<RecordChange<Entry>> = emptyList(),
    val results: List<RecordChange<Result>> = emptyList(),
    val sessions: List<RecordChange<Session>> = emptyList(),
    val records: List<RecordChange<SwimRecord>> = emptyList(),
    val standards: List<RecordChange<TimeStandard>> = emptyList(),
) {
    val isEmpty: Boolean
        get() = meet == null && teams.isEmpty() && athletes.isEmpty() && events.isEmpty() && entries.isEmpty() && results.isEmpty() && sessions.isEmpty() && records.isEmpty() && standards.isEmpty()

    /** Number of records changed. */
    val size: Int get() = (if (meet == null) 0 else 1) + teams.size + athletes.size + events.size + entries.size + results.size + sessions.size + records.size + standards.size

    fun reversed(): MeetDiff = MeetDiff(
        meet?.reversed(),
        teams.map { it.reversed() },
        athletes.map { it.reversed() },
        events.map { it.reversed() },
        entries.map { it.reversed() },
        results.map { it.reversed() },
        sessions.map { it.reversed() },
        records.map { it.reversed() },
        standards.map { it.reversed() },
    )

    /**
     * Whether [snapshot] is in the state this diff leads to: every touched record currently equals
     * its `after` value (or is absent if it was removed). Undo checks this before applying.
     */
    fun isAppliedTo(snapshot: MeetSnapshot): Boolean {
        fun <T, K> matches(changes: List<RecordChange<T>>, current: List<T>, key: (T) -> K): Boolean {
            val byKey = current.associateBy(key)
            return changes.all { c -> byKey[key((c.after ?: c.before)!!)] == c.after }
        }
        return (meet == null || meet.after == snapshot.meet) &&
            matches(teams, snapshot.teams) { it.id } &&
            matches(athletes, snapshot.athletes) { it.id } &&
            matches(events, snapshot.events) { it.id } &&
            matches(entries, snapshot.entries) { it.id } &&
            matches(results, snapshot.results) { it.entry.id } &&
            matches(sessions, snapshot.sessions) { it.id } &&
            matches(records, snapshot.records) { it.id } &&
            matches(standards, snapshot.standards) { it.id }
    }

    /** Applies the diff to [snapshot] in memory. (The app applies it through the meet store instead.) */
    fun applyTo(snapshot: MeetSnapshot): MeetSnapshot {
        fun <T, K> apply(changes: List<RecordChange<T>>, current: List<T>, key: (T) -> K): List<T> {
            val byKey = LinkedHashMap<K, T>().apply { current.forEach { put(key(it), it) } }
            changes.forEach { c ->
                val k = key((c.after ?: c.before)!!)
                if (c.after == null) byKey.remove(k) else byKey[k] = c.after
            }
            return byKey.values.toList()
        }
        return MeetSnapshot(
            meet = meet?.after ?: snapshot.meet,
            teams = apply(teams, snapshot.teams) { it.id },
            athletes = apply(athletes, snapshot.athletes) { it.id },
            events = apply(events, snapshot.events) { it.id },
            entries = apply(entries, snapshot.entries) { it.id },
            results = apply(results, snapshot.results) { it.entry.id },
            sessions = apply(sessions, snapshot.sessions) { it.id },
            records = apply(records, snapshot.records) { it.id },
            standards = apply(standards, snapshot.standards) { it.id },
        )
    }

    companion object {
        /** What changed from [before] to [after]. */
        fun between(before: MeetSnapshot, after: MeetSnapshot): MeetDiff = MeetDiff(
            meet = if (before.meet == after.meet) null else RecordChange(before.meet, after.meet),
            teams = diff(before.teams, after.teams) { it.id.value },
            athletes = diff(before.athletes, after.athletes) { it.id.value },
            events = diff(before.events, after.events) { it.id.value },
            entries = diff(before.entries, after.entries) { it.id.value },
            results = diff(before.results, after.results) { it.entry.id.value },
            sessions = diff(before.sessions, after.sessions) { it.id.value },
            records = diff(before.records, after.records) { it.id.value },
            standards = diff(before.standards, after.standards) { it.id.value },
        )

        private fun <T> diff(before: List<T>, after: List<T>, key: (T) -> String): List<RecordChange<T>> {
            val old = before.associateBy(key)
            val new = after.associateBy(key)
            return (old.keys + new.keys).sorted().mapNotNull { k ->
                val b = old[k]
                val a = new[k]
                if (b == a) null else RecordChange(b, a)
            }
        }
    }
}
