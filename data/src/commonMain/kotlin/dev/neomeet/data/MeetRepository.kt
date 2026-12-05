package dev.neomeet.data

import app.cash.sqldelight.db.SqlDriver
import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetDiff
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.time.SwimTime
import dev.neomeet.data.db.MeetDb
import dev.neomeet.data.history.AthleteRecord
import dev.neomeet.data.history.Change
import dev.neomeet.data.history.EntryRecord
import dev.neomeet.data.history.EventRecord
import dev.neomeet.data.history.MeetRecord
import dev.neomeet.data.history.ResultRecord
import dev.neomeet.data.history.SessionRecord
import dev.neomeet.data.history.SwimRecordRecord
import dev.neomeet.data.history.TimeStandardRecord
import dev.neomeet.data.history.StoredDiff
import dev.neomeet.data.history.TeamRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import dev.neomeet.data.db.Athlete as AthleteRow
import dev.neomeet.data.db.Entry as EntryRow
import dev.neomeet.data.db.Event as EventRow
import dev.neomeet.data.db.Meet as MeetRow
import dev.neomeet.data.db.Team as TeamRow

/** Thrown when deleting a record that other records still refer to. */
class RecordInUseException(message: String) : IllegalStateException(message)

/** One recorded action in the meet's history: a transaction that wrote something. */
data class ChangeBatch(
    val id: Long,
    val at: Long,
    val description: String,
    val schemaVersion: Long,
    val changeCount: Long,
    /** Where the action was made, e.g. "One Meet 1.2.0 on LAPTOP-7" (schema 12 on); `null` if unknown. */
    val origin: String? = null,
)

/** One write within a [ChangeBatch]. [seq] orders all changes of the meet. */
data class LoggedChange(val seq: Long, val batchId: Long, val change: Change)

/**
 * Reads and writes one meet's data. Every write is committed immediately, so there is no separate
 * "save" step and a crash loses nothing that was already written.
 *
 * Every write is also recorded in the meet's change history (`change_batch` / `change_log`), in the
 * same transaction. Replaying the history onto an empty meet rebuilds it at any point in time.
 *
 * Everyone using the meet can follow [revision] to hear about changes made by anyone else (another
 * window, an import), so all views stay in sync with the file.
 *
 * @param clock current time in Unix milliseconds, stamped on each history batch.
 */
class MeetRepository(driver: SqlDriver, private val clock: () -> Long) {
    private val db = MeetDb(driver)

    /** The action being recorded by the outermost open transaction. Created in the database on its first write. */
    /**
     * Recorded with every new action: which app and computer made it, e.g. "One Meet 1.2.0 on LAPTOP-7".
     * The app sets it after opening a meet; tools leave it `null`.
     */
    var origin: String? = null

    private class OpenBatch(val description: String, val at: Long?, val origin: String?) {
        var id: Long? = null
        /** Whether anything was written, including undo state (which isn't in the history). */
        var wrote = false
    }

    private var openBatch: OpenBatch? = null

    private val _revision = MutableStateFlow(0L)

    /**
     * Goes up by one each time a transaction that wrote something is committed (meet data or the saved
     * undo lists), right after the commit. Rolled-back and read-only transactions don't change it.
     * Collect it to reload when the meet changes; compare values to tell whether anything changed
     * since a value was read.
     */
    val revision: StateFlow<Long> = _revision.asStateFlow()

    /**
     * Runs [body] atomically: either all of its writes are committed or none are. Its writes are
     * recorded in the history as one action called [description]. Nested transactions join the
     * outer one (and its description). Transactions that only read leave no trace.
     */
    fun <R> transaction(description: String = "Change", body: () -> R): R = inBatch(description, null, body)

    private fun <R> inBatch(description: String, at: Long?, body: () -> R, batchOrigin: String? = origin): R = db.transactionWithResult {
        if (openBatch != null) {
            body()
        } else {
            val batch = OpenBatch(description, at, batchOrigin)
            openBatch = batch
            // Announced only once the data is on disk, so a listener that reloads sees the change.
            afterCommit { if (batch.wrote) _revision.update { it + 1 } }
            try {
                body()
            } finally {
                openBatch = null
            }
        }
    }

    /** Performs [write] and records [change], atomically. */
    private fun logged(change: Change, write: () -> Unit) = transaction(change.summary()) {
        write()
        record(change)
    }

    private fun record(change: Change) {
        val batch = checkNotNull(openBatch) { "writes must run inside a transaction" }
        batch.wrote = true
        val batchId = batch.id ?: run {
            db.changeLogQueries.insertBatch(batch.at ?: clock(), batch.description, MeetDb.Schema.version, batch.origin)
            db.changeLogQueries.lastInsertRowId().executeAsOne()
        }.also { batch.id = it }
        db.changeLogQueries.insertChange(batchId, change.op, change.recordId, Change.encode(change))
    }

    // --- Meet -------------------------------------------------------------------------------

    fun meet(): Meet? = db.meetQueries.get().executeAsOneOrNull()?.toDomain()

    fun saveMeet(meet: Meet) = logged(Change.MeetSaved(MeetRecord.of(meet))) {
        db.meetQueries.upsert(
            name = meet.name,
            start_date = meet.startDate.toString(),
            end_date = meet.endDate.toString(),
            age_up_date = meet.ageUpDate.toString(),
            course = meet.course.name,
            lane_count = meet.pool.laneCount.toLong(),
            first_lane = meet.pool.firstLaneNumber.toLong(),
            excluded_lanes = meet.pool.excludedLanes.sorted().joinToString(","),
            max_individual_entries = meet.maxIndividualEntriesPerAthlete?.toLong(),
            max_entries_per_day = meet.maxIndividualEntriesPerDay?.toLong(),
            max_relays = meet.maxRelaysPerAthlete?.toLong(),
            scoring = meet.scoring.name,
            fee_individual = meet.fees.perIndividualEntry.toLong(),
            fee_relay = meet.fees.perRelayEntry.toLong(),
            fee_athlete = meet.fees.perAthlete.toLong(),
            fee_team = meet.fees.perTeam.toLong(),
            currency = meet.fees.currency,
            masters = meet.masters.toLong(),
            entry_deadline = meet.entryDeadline?.toString(),
            fee_late = meet.fees.perLateEntry.toLong(),
            meet_type = meet.type.name,
            high_point_relays = meet.highPointRelays.name,
            high_point_age_groups = meet.highPointAgeGroups.takeIf { it.isNotEmpty() }?.let(AgeGroup::listCode),
            max_events = meet.maxEventsPerAthlete?.toLong(),
        )
    }

    // --- Teams ------------------------------------------------------------------------------

    fun teams(): List<Team> = db.teamQueries.selectAll().executeAsList().map { it.toDomain() }

    fun saveTeam(team: Team) = logged(Change.TeamSaved(TeamRecord.of(team))) {
        db.teamQueries.upsert(team.id.value, team.code, team.name, team.lsc, team.coach, team.email, team.phone, team.lanes.takeIf { it.isNotEmpty() }?.joinToString(","))
    }

    /** @throws RecordInUseException if the team still has athletes or entries. */
    fun deleteTeam(id: TeamId) = logged(Change.TeamDeleted(id.value)) {
        val athletes = db.athleteQueries.countForTeam(id.value).executeAsOne()
        val entries = db.entryQueries.countForTeam(id.value).executeAsOne()
        if (athletes > 0 || entries > 0) {
            throw RecordInUseException("Team ${id.value} still has $athletes athlete(s) and $entries entry(ies)")
        }
        db.teamQueries.delete(id.value)
        Unit
    }

    // --- Athletes ---------------------------------------------------------------------------

    fun athletes(): List<Athlete> = db.athleteQueries.selectAll().executeAsList().map { it.toDomain() }

    fun saveAthlete(athlete: Athlete) = logged(Change.AthleteSaved(AthleteRecord.of(athlete))) {
        db.athleteQueries.upsert(
            id = athlete.id.value,
            first_name = athlete.firstName,
            last_name = athlete.lastName,
            preferred_name = athlete.preferredName,
            gender = athlete.gender.name,
            birth_date = athlete.birthDate.toString(),
            team_id = athlete.teamId.value,
            registration_id = athlete.registrationId,
        )
    }

    /** @throws RecordInUseException if the athlete is entered in any event or relay. */
    fun deleteAthlete(id: AthleteId) = logged(Change.AthleteDeleted(id.value)) {
        val uses = db.entryQueries.countForAthlete(id.value).executeAsOne()
        if (uses > 0) throw RecordInUseException("Athlete ${id.value} has $uses entry(ies), relay leg(s) or alternate place(s)")
        db.athleteQueries.delete(id.value)
        Unit
    }

    // --- Events -----------------------------------------------------------------------------

    fun events(): List<Event> = db.eventQueries.selectAll().executeAsList().map { it.toDomain() }

    fun saveEvent(event: Event) = logged(Change.EventSaved(EventRecord.of(event))) {
        db.eventQueries.upsert(
            id = event.id.value,
            number = event.number.toLong(),
            gender = event.gender.name,
            min_age = event.ageGroup.minAge?.toLong(),
            max_age = event.ageGroup.maxAge?.toLong(),
            distance = event.distance.toLong(),
            stroke = event.stroke.name,
            is_relay = event.isRelay.toLong(),
            round = event.round.name,
            qualifying_time = event.qualifyingTime?.hundredths?.toLong(),
            final_heats = event.finalHeats.toLong(),
            check_in = event.checkInRequired.toLong(),
            official = event.official.toLong(),
            fastest_first = event.fastestHeatFirst.toLong(),
            exhibition_slow = event.exhibitionsInSlowHeats.toLong(),
            points_factor = event.pointsFactor.toLong(),
            circle_heats = event.circleHeats?.toLong(),
            excluded_lanes = event.excludedLanes.sorted().joinToString(",").ifEmpty { null },
            alternate_lanes = event.alternateLanes.toLong(),
            seed_age_groups = event.seedAgeGroups.takeIf { it.isNotEmpty() }?.let(AgeGroup::listCode),
            results_by_gender = event.resultsByGender.toLong(),
            result_age_groups = event.resultAgeGroups.takeIf { it.isNotEmpty() }?.let(AgeGroup::listCode),
            cutoff_time = event.cutoffTime?.hundredths?.toLong(),
            bonus_heat = event.bonusHeat.toLong(),
        )
    }

    /** Deletes the event together with its entries and results. */
    fun deleteEvent(id: EventId) = logged(Change.EventDeleted(id.value)) {
        db.eventQueries.delete(id.value)
    }

    // --- Entries ----------------------------------------------------------------------------

    fun entries(): List<Entry> {
        val legs = db.entryQueries.selectAllLegs().executeAsList()
            .groupBy({ it.entry_id }, { AthleteId(it.athlete_id) })
        val alternates = db.entryQueries.selectAllAlternates().executeAsList()
            .groupBy({ it.entry_id }, { AthleteId(it.athlete_id) })
        return db.entryQueries.selectAll().executeAsList().map { it.toDomain(legs[it.id].orEmpty(), alternates[it.id].orEmpty()) }
    }

    fun saveEntry(entry: Entry) = logged(Change.EntrySaved(EntryRecord.of(entry))) {
        val swimmer = entry.swimmer
        db.entryQueries.upsert(
            id = entry.id.value,
            event_id = entry.eventId.value,
            team_id = swimmer.teamId.value,
            athlete_id = (swimmer as? Swimmer.Individual)?.athleteId?.value,
            relay_letter = (swimmer as? Swimmer.Relay)?.letter?.toString(),
            seed_time = entry.seedTime?.hundredths?.toLong(),
            seed_course = entry.seedCourse?.name,
            exhibition = entry.exhibition.toLong(),
            heat = entry.heat?.toLong(),
            lane = entry.lane?.toLong(),
            checked_in = entry.checkedIn.toLong(),
            late = entry.late.toLong(),
        )
        db.entryQueries.deleteLegs(entry.id.value)
        db.entryQueries.deleteAlternates(entry.id.value)
        if (swimmer is Swimmer.Relay) {
            swimmer.legs.forEachIndexed { i, athlete ->
                db.entryQueries.insertLeg(entry.id.value, (i + 1).toLong(), athlete.value)
            }
            swimmer.alternates.forEachIndexed { i, athlete ->
                db.entryQueries.insertAlternate(entry.id.value, (i + 1).toLong(), athlete.value)
            }
        }
    }

    /** Deletes the entry together with its result. */
    fun deleteEntry(id: EntryId) = logged(Change.EntryDeleted(id.value)) {
        db.entryQueries.delete(id.value)
    }

    // --- Results ----------------------------------------------------------------------------

    fun results(): List<Result> = results(entries().associateBy { it.id.value })

    private fun results(entriesById: Map<String, Entry>): List<Result> {
        val splits = db.resultQueries.selectAllSplits().executeAsList()
            .groupBy({ it.entry_id }, { SwimTime(it.time.toInt()) })
        val watches = db.resultQueries.selectAllWatches().executeAsList()
            .groupBy({ it.entry_id }, { SwimTime(it.time.toInt()) })
        return db.resultQueries.selectAll().executeAsList().map { row ->
            Result(
                entry = entriesById.getValue(row.entry_id),
                time = row.time?.let { SwimTime(it.toInt()) },
                status = ResultStatus.valueOf(row.status),
                splits = splits[row.entry_id].orEmpty(),
                dqReason = row.dq_reason,
                watches = watches[row.entry_id].orEmpty(),
            )
        }
    }

    /** Saves the result for `result.entry`, replacing any previous result and splits. */
    fun saveResult(result: Result) = saveResultRecord(ResultRecord.of(result))

    private fun saveResultRecord(r: ResultRecord) = logged(Change.ResultSaved(r)) {
        db.resultQueries.upsert(r.entryId, r.time?.toLong(), r.resultStatus.name, r.dqReason)
        db.resultQueries.deleteSplits(r.entryId)
        r.splits.forEachIndexed { i, split -> db.resultQueries.insertSplit(r.entryId, i.toLong(), split.toLong()) }
        db.resultQueries.deleteWatches(r.entryId)
        r.watches.forEachIndexed { i, watch -> db.resultQueries.insertWatch(r.entryId, i.toLong(), watch.toLong()) }
    }

    fun deleteResult(entryId: EntryId) = logged(Change.ResultDeleted(entryId.value)) {
        db.resultQueries.delete(entryId.value)
    }

    // --- Sessions ---------------------------------------------------------------------------

    /** Every session, by number, each with its events in swimming order. */
    fun sessions(): List<Session> {
        val events = db.sessionQueries.selectAllEvents().executeAsList()
            .groupBy({ it.session_id }, { EventId(it.event_id) })
        return db.sessionQueries.selectAll().executeAsList().map { s ->
            SessionRecord(s.id, s.number.toInt(), s.day, s.name, s.warm_up_start, s.warm_up_end, s.start_time, emptyList(), s.max_individual_entries?.toInt())
                .toDomain().copy(eventIds = events[s.id].orEmpty())
        }
    }

    /**
     * Saves a session and its list of events (replacing the old list).
     * Fails if one of the events is in another session: take it out of that one first.
     */
    fun saveSession(session: Session) = logged(Change.SessionSaved(SessionRecord.of(session))) {
        val r = SessionRecord.of(session)
        db.sessionQueries.upsert(r.id, r.number.toLong(), r.day, r.name, r.warmUpStart, r.warmUpEnd, r.startTime, r.maxIndividualEntries?.toLong())
        db.sessionQueries.deleteEvents(r.id)
        r.eventIds.forEachIndexed { i, event -> db.sessionQueries.insertEvent(r.id, (i + 1).toLong(), event) }
    }

    /** Deletes a session. Its events stay in the meet, unscheduled. */
    fun deleteSession(id: SessionId) = logged(Change.SessionDeleted(id.value)) {
        db.sessionQueries.delete(id.value)
    }

    // --- Records ----------------------------------------------------------------------------

    fun records(): List<dev.neomeet.core.model.SwimRecord> = db.recordQueries.selectAll().executeAsList().map {
        SwimRecordRecord(
            it.id, it.record_set, it.gender, it.min_age?.toInt(), it.max_age?.toInt(), it.distance.toInt(), it.stroke, it.is_relay == 1L,
            it.course, it.time.toInt(), it.holder, it.team, it.record_date,
        ).toDomain()
    }

    fun saveRecord(record: dev.neomeet.core.model.SwimRecord) = logged(Change.RecordSaved(SwimRecordRecord.of(record))) {
        val r = SwimRecordRecord.of(record)
        db.recordQueries.upsert(
            r.id, r.set, r.gender, r.minAge?.toLong(), r.maxAge?.toLong(), r.distance.toLong(), r.stroke, if (r.relay) 1L else 0L,
            r.course, r.time.toLong(), r.holder, r.team, r.date,
        )
    }

    fun deleteRecord(id: dev.neomeet.core.model.RecordId) = logged(Change.RecordDeleted(id.value)) {
        db.recordQueries.delete(id.value)
    }

    // --- Time standards -----------------------------------------------------------------------

    fun standards(): List<dev.neomeet.core.model.TimeStandard> = db.standardQueries.selectAll().executeAsList().map {
        TimeStandardRecord(
            it.id, it.standard_set, it.gender, it.min_age?.toInt(), it.max_age?.toInt(), it.distance.toInt(), it.stroke, it.is_relay == 1L, it.course, it.time.toInt(),
        ).toDomain()
    }

    fun saveStandard(standard: dev.neomeet.core.model.TimeStandard) = logged(Change.StandardSaved(TimeStandardRecord.of(standard))) {
        val s = TimeStandardRecord.of(standard)
        db.standardQueries.upsert(
            s.id, s.set, s.gender, s.minAge?.toLong(), s.maxAge?.toLong(), s.distance.toLong(), s.stroke, if (s.relay) 1L else 0L, s.course, s.time.toLong(),
        )
    }

    fun deleteStandard(id: dev.neomeet.core.model.StandardId) = logged(Change.StandardDeleted(id.value)) {
        db.standardQueries.delete(id.value)
    }

    // --- Whole meet -------------------------------------------------------------------------

    /** Reads the whole meet consistently (inside one transaction). */
    fun snapshot(): MeetSnapshot = transaction {
        val meet = meet() ?: error("Database contains no meet")
        val entries = entries()
        MeetSnapshot(
            meet = meet,
            teams = teams(),
            athletes = athletes(),
            events = events(),
            entries = entries,
            results = results(entries.associateBy { it.id.value }),
            sessions = sessions(),
            records = records(),
            standards = standards(),
        )
    }

    /** Writes (inserts or updates) every record in [snapshot] atomically, as one history action. */
    fun saveAll(snapshot: MeetSnapshot, description: String = "Save whole meet") = transaction(description) {
        saveMeet(snapshot.meet)
        snapshot.teams.forEach(::saveTeam)
        snapshot.athletes.forEach(::saveAthlete)
        snapshot.events.forEach(::saveEvent)
        snapshot.entries.forEach(::saveEntry)
        snapshot.results.forEach(::saveResult)
        snapshot.sessions.forEach(::saveSession)
        snapshot.records.forEach(::saveRecord)
        snapshot.standards.forEach(::saveStandard)
    }

    // --- History ----------------------------------------------------------------------------

    /** Whether any change has been recorded. */
    fun hasHistory(): Boolean = db.changeLogQueries.countBatches().executeAsOne() > 0

    /** Id of the latest recorded action, or `null` if there's none. Changes whenever the meet changes. */
    fun lastBatchId(): Long? = db.changeLogQueries.lastBatchId().executeAsOne().last_id

    /** Every recorded action, oldest first. */
    fun batches(): List<ChangeBatch> = db.changeLogQueries.batches().executeAsList().map {
        ChangeBatch(it.id, it.at, it.description, it.schema_version, it.changes, it.origin)
    }

    /** Every change up to and including batch [lastBatch], in the order they were made. */
    fun changes(lastBatch: Long = Long.MAX_VALUE): List<LoggedChange> =
        db.changeLogQueries.changesUpTo(lastBatch).executeAsList().map { LoggedChange(it.seq, it.batch_id, Change.decode(it.payload)) }

    fun changesOfBatch(batchId: Long): List<LoggedChange> =
        db.changeLogQueries.changesOfBatch(batchId).executeAsList().map { LoggedChange(it.seq, it.batch_id, Change.decode(it.payload)) }

    /** Every change to one record (team, athlete, event or entry id; a result uses its entry id). */
    fun changesFor(recordId: String): List<LoggedChange> =
        db.changeLogQueries.changesForRecord(recordId).executeAsList().map { LoggedChange(it.seq, it.batch_id, Change.decode(it.payload)) }

    /**
     * Every change to an athlete, and to every entry (with its result) they were ever in: individually, on a
     * relay leg or as a relay alternate, including entries deleted since. In the order they were made.
     */
    fun changesForAthlete(athleteId: String): List<LoggedChange> {
        val all = changes()
        val entryIds = all.mapNotNull { (it.change as? Change.EntrySaved)?.entry }
            .filter { it.athleteId == athleteId || athleteId in it.legs || athleteId in it.alternates }
            .mapTo(mutableSetOf()) { it.id }
        return all.filter { it.change.recordId == athleteId || it.change.recordId in entryIds }
    }

    /** The last batch recorded at or before [millis] (Unix ms), or `null` if the meet didn't exist yet. */
    fun lastBatchAtOrBefore(millis: Long): Long? = db.changeLogQueries.lastBatchAtOrBefore(millis).executeAsOne().last_id

    /** Applies one recorded change, exactly as the original write did (and records it again here). */
    fun apply(change: Change) {
        when (change) {
            is Change.MeetSaved -> saveMeet(change.meet.toDomain())
            is Change.TeamSaved -> saveTeam(change.team.toDomain())
            is Change.TeamDeleted -> deleteTeam(TeamId(change.id))
            is Change.AthleteSaved -> saveAthlete(change.athlete.toDomain())
            is Change.AthleteDeleted -> deleteAthlete(AthleteId(change.id))
            is Change.EventSaved -> saveEvent(change.event.toDomain())
            is Change.EventDeleted -> deleteEvent(EventId(change.id))
            is Change.EntrySaved -> saveEntry(change.entry.toDomain())
            is Change.EntryDeleted -> deleteEntry(EntryId(change.id))
            is Change.ResultSaved -> saveResultRecord(change.result)
            is Change.ResultDeleted -> deleteResult(EntryId(change.entryId))
            is Change.SessionSaved -> saveSession(change.session.toDomain())
            is Change.SessionDeleted -> deleteSession(SessionId(change.id))
            is Change.RecordSaved -> saveRecord(change.record.toDomain())
            is Change.RecordDeleted -> deleteRecord(dev.neomeet.core.model.RecordId(change.id))
            is Change.StandardSaved -> saveStandard(change.standard.toDomain())
            is Change.StandardDeleted -> deleteStandard(dev.neomeet.core.model.StandardId(change.id))
        }
    }

    /** Replays an action from another meet's history here, keeping its time and description. */
    fun replay(batch: ChangeBatch, changes: List<Change>) = inBatch(batch.description, batch.at, { changes.forEach(::apply) }, batch.origin)

    // --- Undo / redo ------------------------------------------------------------------------
    // Kept in the file so undo survives closing and reopening the meet. This is working state, not
    // history: these writes are never recorded in the change history. The app pushes and pops in the
    // same transaction as the edit, so the stacks always match the meet.

    /** The actions on [stack], oldest first (the last one is the top). */
    fun undoActions(stack: UndoStack): List<UndoAction> =
        db.undoQueries.undoActions(stack.name).executeAsList().map { UndoAction(it.description, StoredDiff.decode(it.diff)) }

    /** Puts [action] on top of [stack]. */
    fun pushUndoAction(stack: UndoStack, action: UndoAction) = undoWrite {
        db.undoQueries.pushUndoAction(stack.name, action.description, StoredDiff.encode(action.diff))
    }

    /** Removes the top action of [stack], if any. */
    fun popUndoAction(stack: UndoStack) = undoWrite { db.undoQueries.popUndoAction(stack.name) }

    /** Keeps only the newest [keep] actions of [stack]. */
    fun trimUndoActions(stack: UndoStack, keep: Int) = undoWrite { db.undoQueries.trimUndoActions(stack.name, keep.toLong()) }

    fun clearUndoActions(stack: UndoStack) = undoWrite { db.undoQueries.clearUndoActions(stack.name) }

    /** A write to the undo lists: joins the open transaction (or makes one) without recording history. */
    private fun undoWrite(write: () -> Unit) = transaction {
        write()
        openBatch!!.wrote = true
    }
}

/** Which list an [UndoAction] is on. */
enum class UndoStack { UNDO, REDO }

/** An action that can be undone (or redone): what it was called and every record it changed. */
data class UndoAction(val description: String, val diff: MeetDiff)

// --- Row ↔ domain mapping ----------------------------------------------------------------------

private fun Boolean.toLong(): Long = if (this) 1L else 0L

private fun MeetRow.toDomain() = Meet(
    name = name,
    startDate = LocalDate.parse(start_date),
    endDate = LocalDate.parse(end_date),
    course = Course.valueOf(course),
    pool = PoolConfig(
        laneCount = lane_count.toInt(),
        firstLaneNumber = first_lane.toInt(),
        excludedLanes = excluded_lanes.split(',').filter { it.isNotBlank() }.map { it.trim().toInt() }.toSet(),
    ),
    ageUpDate = LocalDate.parse(age_up_date),
    maxIndividualEntriesPerAthlete = max_individual_entries?.toInt(),
    maxIndividualEntriesPerDay = max_entries_per_day?.toInt(),
    maxRelaysPerAthlete = max_relays?.toInt(),
    scoring = dev.neomeet.data.history.scoringPreset(scoring),
    fees = dev.neomeet.core.model.Fees(
        fee_individual?.toInt() ?: 0, fee_relay?.toInt() ?: 0, fee_athlete?.toInt() ?: 0, fee_team?.toInt() ?: 0, currency ?: "$", fee_late?.toInt() ?: 0,
    ),
    masters = masters == 1L,
    entryDeadline = entry_deadline?.let(LocalDate::parse),
    type = dev.neomeet.core.model.MeetType.of(meet_type, masters == 1L),
    highPointRelays = dev.neomeet.data.history.highPointRelaysOf(high_point_relays),
    highPointAgeGroups = AgeGroup.parseListCode(high_point_age_groups),
    maxEventsPerAthlete = max_events?.toInt(),
)

private fun TeamRow.toDomain() = Team(TeamId(id), code, name, lsc, coach, email, phone, lanesOf(lanes))

/** "4,2,6" → lanes; `null` or blank = none. */
private fun lanesOf(text: String?): List<Int> = text.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }

private fun AthleteRow.toDomain() = Athlete(
    id = AthleteId(id),
    firstName = first_name,
    lastName = last_name,
    gender = Gender.valueOf(gender),
    birthDate = LocalDate.parse(birth_date),
    teamId = TeamId(team_id),
    preferredName = preferred_name,
    registrationId = registration_id,
)

private fun EventRow.toDomain() = Event(
    id = EventId(id),
    number = number.toInt(),
    gender = EventGender.valueOf(gender),
    ageGroup = AgeGroup(min_age?.toInt(), max_age?.toInt()),
    distance = distance.toInt(),
    stroke = Stroke.valueOf(stroke),
    isRelay = is_relay == 1L,
    round = Round.valueOf(round),
    qualifyingTime = qualifying_time?.let { SwimTime(it.toInt()) },
    finalHeats = final_heats?.toInt()?.coerceIn(1, Event.MAX_FINAL_HEATS) ?: 1,
    checkInRequired = check_in == 1L,
    official = official == 1L,
    fastestHeatFirst = fastest_first == 1L,
    exhibitionsInSlowHeats = exhibition_slow == 1L,
    pointsFactor = points_factor?.toInt()?.coerceIn(0, Event.MAX_POINTS_FACTOR) ?: 1,
    circleHeats = circle_heats?.toInt()?.coerceIn(0, Event.MAX_CIRCLE_HEATS),
    excludedLanes = excluded_lanes.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet(),
    alternateLanes = alternate_lanes == 1L,
    seedAgeGroups = AgeGroup.parseListCode(seed_age_groups),
    resultsByGender = results_by_gender == 1L,
    resultAgeGroups = AgeGroup.parseListCode(result_age_groups),
    cutoffTime = cutoff_time?.let { SwimTime(it.toInt()) },
    bonusHeat = bonus_heat == 1L,
)

private fun EntryRow.toDomain(legs: List<AthleteId>, alternates: List<AthleteId>) = Entry(
    id = EntryId(id),
    eventId = EventId(event_id),
    swimmer = if (athlete_id != null) {
        Swimmer.Individual(AthleteId(athlete_id), TeamId(team_id))
    } else {
        Swimmer.Relay(TeamId(team_id), relay_letter!!.single(), legs, alternates)
    },
    seedTime = seed_time?.let { SwimTime(it.toInt()) },
    seedCourse = seed_course?.let(Course::valueOf),
    exhibition = exhibition == 1L,
    heat = heat?.toInt(),
    lane = lane?.toInt(),
    checkedIn = checked_in == 1L,
    late = late == 1L,
)
