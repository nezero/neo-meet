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
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.time.SwimTime
import dev.neomeet.data.db.MeetDb
import kotlinx.datetime.LocalDate
import dev.neomeet.data.db.Athlete as AthleteRow
import dev.neomeet.data.db.Entry as EntryRow
import dev.neomeet.data.db.Event as EventRow
import dev.neomeet.data.db.Meet as MeetRow
import dev.neomeet.data.db.Team as TeamRow

/** Thrown when deleting a record that other records still refer to. */
class RecordInUseException(message: String) : IllegalStateException(message)

/**
 * Reads and writes one meet's data. Every write is committed immediately, so there is no separate
 * "save" step and a crash loses nothing that was already written.
 */
class MeetRepository(driver: SqlDriver) {
    private val db = MeetDb(driver)

    /** Runs [body] atomically: either all of its writes are committed or none are. */
    fun <R> transaction(body: () -> R): R = db.transactionWithResult { body() }

    // --- Meet -------------------------------------------------------------------------------

    fun meet(): Meet? = db.meetQueries.get().executeAsOneOrNull()?.toDomain()

    fun saveMeet(meet: Meet) {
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
        )
    }

    // --- Teams ------------------------------------------------------------------------------

    fun teams(): List<Team> = db.teamQueries.selectAll().executeAsList().map { it.toDomain() }

    fun saveTeam(team: Team) {
        db.teamQueries.upsert(team.id.value, team.code, team.name, team.lsc)
    }

    /** @throws RecordInUseException if the team still has athletes or entries. */
    fun deleteTeam(id: TeamId) = transaction {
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

    fun saveAthlete(athlete: Athlete) {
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
    fun deleteAthlete(id: AthleteId) = transaction {
        val uses = db.entryQueries.countForAthlete(id.value).executeAsOne()
        if (uses > 0) throw RecordInUseException("Athlete ${id.value} has $uses entry(ies) or relay leg(s)")
        db.athleteQueries.delete(id.value)
        Unit
    }

    // --- Events -----------------------------------------------------------------------------

    fun events(): List<Event> = db.eventQueries.selectAll().executeAsList().map { it.toDomain() }

    fun saveEvent(event: Event) {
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
        )
    }

    /** Deletes the event together with its entries and results. */
    fun deleteEvent(id: EventId) {
        db.eventQueries.delete(id.value)
    }

    // --- Entries ----------------------------------------------------------------------------

    fun entries(): List<Entry> {
        val legs = db.entryQueries.selectAllLegs().executeAsList()
            .groupBy({ it.entry_id }, { AthleteId(it.athlete_id) })
        return db.entryQueries.selectAll().executeAsList().map { it.toDomain(legs[it.id].orEmpty()) }
    }

    fun saveEntry(entry: Entry) = transaction {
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
        )
        db.entryQueries.deleteLegs(entry.id.value)
        if (swimmer is Swimmer.Relay) {
            swimmer.legs.forEachIndexed { i, athlete ->
                db.entryQueries.insertLeg(entry.id.value, (i + 1).toLong(), athlete.value)
            }
        }
    }

    /** Deletes the entry together with its result. */
    fun deleteEntry(id: EntryId) {
        db.entryQueries.delete(id.value)
    }

    // --- Results ----------------------------------------------------------------------------

    fun results(): List<Result> = results(entries().associateBy { it.id.value })

    private fun results(entriesById: Map<String, Entry>): List<Result> {
        val splits = db.resultQueries.selectAllSplits().executeAsList()
            .groupBy({ it.entry_id }, { SwimTime(it.time.toInt()) })
        return db.resultQueries.selectAll().executeAsList().map { row ->
            Result(
                entry = entriesById.getValue(row.entry_id),
                time = row.time?.let { SwimTime(it.toInt()) },
                status = ResultStatus.valueOf(row.status),
                splits = splits[row.entry_id].orEmpty(),
                dqReason = row.dq_reason,
            )
        }
    }

    /** Saves the result for `result.entry`, replacing any previous result and splits. */
    fun saveResult(result: Result) = transaction {
        val entryId = result.entry.id.value
        db.resultQueries.upsert(entryId, result.time?.hundredths?.toLong(), result.status.name, result.dqReason)
        db.resultQueries.deleteSplits(entryId)
        result.splits.forEachIndexed { i, split -> db.resultQueries.insertSplit(entryId, i.toLong(), split.hundredths.toLong()) }
    }

    fun deleteResult(entryId: EntryId) {
        db.resultQueries.delete(entryId.value)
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
        )
    }

    /** Writes (inserts or updates) every record in [snapshot] atomically. */
    fun saveAll(snapshot: MeetSnapshot) = transaction {
        saveMeet(snapshot.meet)
        snapshot.teams.forEach(::saveTeam)
        snapshot.athletes.forEach(::saveAthlete)
        snapshot.events.forEach(::saveEvent)
        snapshot.entries.forEach(::saveEntry)
        snapshot.results.forEach(::saveResult)
    }
}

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
)

private fun TeamRow.toDomain() = Team(TeamId(id), code, name, lsc)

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
)

private fun EntryRow.toDomain(legs: List<AthleteId>) = Entry(
    id = EntryId(id),
    eventId = EventId(event_id),
    swimmer = if (athlete_id != null) {
        Swimmer.Individual(AthleteId(athlete_id), TeamId(team_id))
    } else {
        Swimmer.Relay(TeamId(team_id), relay_letter!!.single(), legs)
    },
    seedTime = seed_time?.let { SwimTime(it.toInt()) },
    seedCourse = seed_course?.let(Course::valueOf),
    exhibition = exhibition == 1L,
)
