package dev.neomeet.data.history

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
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Session
import dev.neomeet.core.model.SessionId
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One write recorded in the meet's change history. Replaying changes in order onto an empty meet
 * rebuilds it.
 *
 * **This is a stored file format.** The records here are deliberately separate from the domain
 * classes so that refactoring `:core` can't break old history. Rules:
 * - never rename or remove a `@SerialName` or a property;
 * - new properties must have a default value (old history doesn't have them);
 * - enums are stored by name, like in the tables.
 */
@Serializable
sealed interface Change {
    /** Id of the record written, or `null` for the meet itself. */
    val recordId: String?

    /** A short human-readable summary, used when a write isn't part of a described action. */
    fun summary(): String

    @Serializable @SerialName("meet.save")
    data class MeetSaved(val meet: MeetRecord) : Change {
        override val recordId: String? get() = null
        override fun summary() = "Save meet setup"
    }

    @Serializable @SerialName("team.save")
    data class TeamSaved(val team: TeamRecord) : Change {
        override val recordId get() = team.id
        override fun summary() = "Save team ${team.code}"
    }

    @Serializable @SerialName("team.delete")
    data class TeamDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete team $id"
    }

    @Serializable @SerialName("athlete.save")
    data class AthleteSaved(val athlete: AthleteRecord) : Change {
        override val recordId get() = athlete.id
        override fun summary() = "Save athlete ${athlete.firstName} ${athlete.lastName}"
    }

    @Serializable @SerialName("athlete.delete")
    data class AthleteDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete athlete $id"
    }

    @Serializable @SerialName("event.save")
    data class EventSaved(val event: EventRecord) : Change {
        override val recordId get() = event.id
        override fun summary() = "Save event ${event.number}"
    }

    @Serializable @SerialName("event.delete")
    data class EventDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete event $id"
    }

    @Serializable @SerialName("entry.save")
    data class EntrySaved(val entry: EntryRecord) : Change {
        override val recordId get() = entry.id
        override fun summary() = "Save entry ${entry.id}"
    }

    @Serializable @SerialName("entry.delete")
    data class EntryDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete entry $id"
    }

    @Serializable @SerialName("result.save")
    data class ResultSaved(val result: ResultRecord) : Change {
        override val recordId get() = result.entryId
        override fun summary() = "Save result for entry ${result.entryId}"
    }

    @Serializable @SerialName("result.delete")
    data class ResultDeleted(val entryId: String) : Change {
        override val recordId get() = entryId
        override fun summary() = "Delete result for entry $entryId"
    }

    @Serializable @SerialName("session.save")
    data class SessionSaved(val session: SessionRecord) : Change {
        override val recordId get() = session.id
        override fun summary() = "Save session ${session.number}"
    }

    @Serializable @SerialName("session.delete")
    data class SessionDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete session $id"
    }

    @Serializable @SerialName("record.save")
    data class RecordSaved(val record: SwimRecordRecord) : Change {
        override val recordId get() = record.id
        override fun summary() = "Save ${record.set} record"
    }

    @Serializable @SerialName("record.delete")
    data class RecordDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete record $id"
    }

    @Serializable @SerialName("standard.save")
    data class StandardSaved(val standard: TimeStandardRecord) : Change {
        override val recordId get() = standard.id
        override fun summary() = "Save ${standard.set} standard"
    }

    @Serializable @SerialName("standard.delete")
    data class StandardDeleted(val id: String) : Change {
        override val recordId get() = id
        override fun summary() = "Delete standard $id"
    }

    /** The `type` written into the JSON, also stored in the `op` column for querying. */
    val op: String get() = opOf(this)

    companion object {
        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        fun encode(change: Change): String = json.encodeToString(serializer(), change)
        fun decode(text: String): Change = json.decodeFromString(serializer(), text)

        private fun opOf(change: Change): String = when (change) {
            is MeetSaved -> "meet.save"
            is TeamSaved -> "team.save"
            is TeamDeleted -> "team.delete"
            is AthleteSaved -> "athlete.save"
            is AthleteDeleted -> "athlete.delete"
            is EventSaved -> "event.save"
            is EventDeleted -> "event.delete"
            is EntrySaved -> "entry.save"
            is EntryDeleted -> "entry.delete"
            is ResultSaved -> "result.save"
            is ResultDeleted -> "result.delete"
            is SessionSaved -> "session.save"
            is SessionDeleted -> "session.delete"
            is RecordSaved -> "record.save"
            is RecordDeleted -> "record.delete"
            is StandardSaved -> "standard.save"
            is StandardDeleted -> "standard.delete"
        }
    }
}

// --- Records: flat, primitive, stable -----------------------------------------------------------

/** A stored scoring preset name; unknown or missing names mean the default. */
fun scoringPreset(name: String?): dev.neomeet.core.scoring.ScoringPreset =
    dev.neomeet.core.scoring.ScoringPreset.entries.firstOrNull { it.name == name } ?: dev.neomeet.core.scoring.ScoringPreset.DEFAULT

@Serializable
data class MeetRecord(
    val name: String,
    val startDate: String,
    val endDate: String,
    val ageUpDate: String,
    val course: String,
    val laneCount: Int,
    val firstLane: Int,
    val excludedLanes: List<Int>,
    val maxIndividualEntries: Int?,
    /** Added in schema 6. */
    val maxEntriesPerDay: Int? = null,
    /** Added in schema 6. */
    val maxRelays: Int? = null,
    /** Team scoring preset name. Added in schema 8; `null` = the default. */
    val scoring: String? = null,
    /** Entry fees in cents, and the currency symbol. Added in schema 11. */
    val feeIndividual: Int = 0,
    val feeRelay: Int = 0,
    val feeAthlete: Int = 0,
    val feeTeam: Int = 0,
    val currency: String = "$",
    /** Added in schema 17. */
    val masters: Boolean = false,
    /** Added in schema 21. */
    val entryDeadline: String? = null,
    val feeLate: Int = 0,
    /** Added in schema 23; `null` = OTHER (MASTERS for a Masters meet). */
    val type: String? = null,
    /** Added in schema 25: HighPointRelays name (`null` = NONE) and age groups as [AgeGroup.listCode]. */
    val highPointRelays: String? = null,
    val highPointAgeGroups: String = "",
    /** Added in schema 27: events in all per athlete. */
    val maxEvents: Int? = null,
) {
    fun toDomain() = Meet(
        name = name,
        startDate = LocalDate.parse(startDate),
        endDate = LocalDate.parse(endDate),
        course = Course.valueOf(course),
        pool = PoolConfig(laneCount, firstLane, excludedLanes.toSet()),
        ageUpDate = LocalDate.parse(ageUpDate),
        maxIndividualEntriesPerAthlete = maxIndividualEntries,
        maxIndividualEntriesPerDay = maxEntriesPerDay,
        maxRelaysPerAthlete = maxRelays,
        scoring = scoringPreset(scoring),
        fees = dev.neomeet.core.model.Fees(feeIndividual, feeRelay, feeAthlete, feeTeam, currency, feeLate),
        masters = masters,
        entryDeadline = entryDeadline?.let(LocalDate::parse),
        type = dev.neomeet.core.model.MeetType.of(type, masters),
        highPointRelays = highPointRelaysOf(highPointRelays),
        highPointAgeGroups = AgeGroup.parseListCode(highPointAgeGroups),
        maxEventsPerAthlete = maxEvents,
    )

    companion object {
        fun of(m: Meet) = MeetRecord(
            m.name, m.startDate.toString(), m.endDate.toString(), m.ageUpDate.toString(), m.course.name,
            m.pool.laneCount, m.pool.firstLaneNumber, m.pool.excludedLanes.sorted(), m.maxIndividualEntriesPerAthlete,
            m.maxIndividualEntriesPerDay, m.maxRelaysPerAthlete, m.scoring.name,
            m.fees.perIndividualEntry, m.fees.perRelayEntry, m.fees.perAthlete, m.fees.perTeam, m.fees.currency, m.masters,
            m.entryDeadline?.toString(), m.fees.perLateEntry, m.type.name,
            m.highPointRelays.name, AgeGroup.listCode(m.highPointAgeGroups), m.maxEventsPerAthlete,
        )
    }
}

/** A stored high-point relays name; `null` or unknown = NONE. */
internal fun highPointRelaysOf(name: String?): dev.neomeet.core.scoring.HighPointRelays =
    dev.neomeet.core.scoring.HighPointRelays.entries.firstOrNull { it.name == name } ?: dev.neomeet.core.scoring.HighPointRelays.NONE

@Serializable
data class TeamRecord(
    val id: String,
    val code: String,
    val name: String,
    val lsc: String?,
    /** Added in schema 20. */
    val coach: String? = null,
    val email: String? = null,
    val phone: String? = null,
    /** Added in schema 28: dual-meet lanes. */
    val lanes: List<Int> = emptyList(),
) {
    fun toDomain() = Team(TeamId(id), code, name, lsc, coach, email, phone, lanes)

    companion object {
        fun of(t: Team) = TeamRecord(t.id.value, t.code, t.name, t.lsc, t.coach, t.email, t.phone, t.lanes)
    }
}

@Serializable
data class AthleteRecord(
    val id: String,
    val firstName: String,
    val lastName: String,
    val preferredName: String?,
    val gender: String,
    val birthDate: String,
    val teamId: String,
    val registrationId: String?,
) {
    fun toDomain() = Athlete(
        AthleteId(id), firstName, lastName, Gender.valueOf(gender), LocalDate.parse(birthDate), TeamId(teamId), preferredName, registrationId,
    )

    companion object {
        fun of(a: Athlete) = AthleteRecord(
            a.id.value, a.firstName, a.lastName, a.preferredName, a.gender.name, a.birthDate.toString(), a.teamId.value, a.registrationId,
        )
    }
}

@Serializable
data class EventRecord(
    val id: String,
    val number: Int,
    val gender: String,
    val minAge: Int?,
    val maxAge: Int?,
    val distance: Int,
    val stroke: String,
    val relay: Boolean,
    val round: String,
    val qualifyingTime: Int?,
    /** Added in schema 9. */
    val finalHeats: Int = 1,
    /** Added in schema 13. */
    val checkIn: Boolean = false,
    /** Added in schema 15. */
    val official: Boolean = false,
    /** Added in schema 18. */
    val fastestHeatFirst: Boolean = false,
    val exhibitionsInSlowHeats: Boolean = false,
    /** Added in schema 19. */
    val pointsFactor: Int = 1,
    /** Added in schema 22. */
    val circleHeats: Int? = null,
    val excludedLanes: List<Int> = emptyList(),
    val alternateLanes: Boolean = false,
    /** Age groups as [AgeGroup.listCode]. */
    val seedAgeGroups: String = "",
    /** Added in schema 24. Age groups as [AgeGroup.listCode]. */
    val resultsByGender: Boolean = false,
    val resultAgeGroups: String = "",
    /** Added in schema 26. */
    val cutoffTime: Int? = null,
    val bonusHeat: Boolean = false,
) {
    fun toDomain() = Event(
        EventId(id), number, EventGender.valueOf(gender), AgeGroup(minAge, maxAge), distance, Stroke.valueOf(stroke),
        relay, Round.valueOf(round), qualifyingTime?.let(::SwimTime), finalHeats, checkIn, official, fastestHeatFirst, exhibitionsInSlowHeats, pointsFactor,
        circleHeats, excludedLanes.toSet(), alternateLanes, AgeGroup.parseListCode(seedAgeGroups),
        resultsByGender, AgeGroup.parseListCode(resultAgeGroups), cutoffTime?.let(::SwimTime), bonusHeat,
    )

    companion object {
        fun of(e: Event) = EventRecord(
            e.id.value, e.number, e.gender.name, e.ageGroup.minAge, e.ageGroup.maxAge, e.distance, e.stroke.name,
            e.isRelay, e.round.name, e.qualifyingTime?.hundredths, e.finalHeats, e.checkInRequired, e.official, e.fastestHeatFirst, e.exhibitionsInSlowHeats, e.pointsFactor,
            e.circleHeats, e.excludedLanes.sorted(), e.alternateLanes, AgeGroup.listCode(e.seedAgeGroups),
            e.resultsByGender, AgeGroup.listCode(e.resultAgeGroups), e.cutoffTime?.hundredths, e.bonusHeat,
        )
    }
}

/** A record to beat (schema 14). Enums by name; time in hundredths; date ISO. */
@Serializable
data class SwimRecordRecord(
    val id: String,
    val set: String,
    val gender: String,
    val minAge: Int?,
    val maxAge: Int?,
    val distance: Int,
    val stroke: String,
    val relay: Boolean,
    val course: String,
    val time: Int,
    val holder: String = "",
    val team: String = "",
    val date: String? = null,
) {
    fun toDomain() = dev.neomeet.core.model.SwimRecord(
        dev.neomeet.core.model.RecordId(id), set, EventGender.valueOf(gender), AgeGroup(minAge, maxAge), distance, Stroke.valueOf(stroke),
        relay, Course.valueOf(course), SwimTime(time), holder, team, date?.let(LocalDate::parse),
    )

    companion object {
        fun of(r: dev.neomeet.core.model.SwimRecord) = SwimRecordRecord(
            r.id.value, r.set, r.gender.name, r.ageGroup.minAge, r.ageGroup.maxAge, r.distance, r.stroke.name, r.isRelay,
            r.course.name, r.time.hundredths, r.holder, r.team, r.date?.toString(),
        )
    }
}

/** A time standard (schema 16). Enums by name; time in hundredths. */
@Serializable
data class TimeStandardRecord(
    val id: String,
    val set: String,
    val gender: String,
    val minAge: Int?,
    val maxAge: Int?,
    val distance: Int,
    val stroke: String,
    val relay: Boolean,
    val course: String,
    val time: Int,
) {
    fun toDomain() = dev.neomeet.core.model.TimeStandard(
        dev.neomeet.core.model.StandardId(id), set, EventGender.valueOf(gender), AgeGroup(minAge, maxAge), distance, Stroke.valueOf(stroke),
        relay, Course.valueOf(course), SwimTime(time),
    )

    companion object {
        fun of(s: dev.neomeet.core.model.TimeStandard) = TimeStandardRecord(
            s.id.value, s.set, s.gender.name, s.ageGroup.minAge, s.ageGroup.maxAge, s.distance, s.stroke.name, s.isRelay, s.course.name, s.time.hundredths,
        )
    }
}

/** A session with its events in swimming order. Dates are ISO (`2026-12-12`), times `HH:MM`. */
@Serializable
data class SessionRecord(
    val id: String,
    val number: Int,
    val day: String,
    val name: String,
    val warmUpStart: String?,
    val warmUpEnd: String?,
    val startTime: String?,
    val eventIds: List<String>,
    /** Added in schema 6. */
    val maxIndividualEntries: Int? = null,
) {
    fun toDomain() = Session(
        SessionId(id), number, LocalDate.parse(day), name,
        warmUpStart?.let(LocalTime::parse), warmUpEnd?.let(LocalTime::parse), startTime?.let(LocalTime::parse),
        eventIds.map(::EventId), maxIndividualEntries,
    )

    companion object {
        fun of(s: Session) = SessionRecord(
            s.id.value, s.number, s.day.toString(), s.name,
            s.warmUpStart?.toString(), s.warmUpEnd?.toString(), s.startTime?.toString(),
            s.eventIds.map { it.value }, s.maxIndividualEntries,
        )
    }
}

@Serializable
data class EntryRecord(
    val id: String,
    val eventId: String,
    val teamId: String,
    /** Set for individual entries. */
    val athleteId: String?,
    /** Set for relay entries. */
    val relayLetter: String?,
    /** Relay legs in order (athlete ids). */
    val legs: List<String> = emptyList(),
    val seedTime: Int?,
    val seedCourse: String?,
    val exhibition: Boolean,
    /** Relay alternates in order (athlete ids). Added in schema 5; older history has none. */
    val alternates: List<String> = emptyList(),
    /** Seeded heat and lane. Added in schema 7. */
    val heat: Int? = null,
    val lane: Int? = null,
    /** Added in schema 13. */
    val checkedIn: Boolean = false,
    /** Added in schema 21. */
    val late: Boolean = false,
) {
    fun toDomain() = Entry(
        id = EntryId(id),
        eventId = EventId(eventId),
        swimmer = if (athleteId != null) Swimmer.Individual(AthleteId(athleteId), TeamId(teamId))
        else Swimmer.Relay(TeamId(teamId), relayLetter!!.single(), legs.map(::AthleteId), alternates.map(::AthleteId)),
        seedTime = seedTime?.let(::SwimTime),
        seedCourse = seedCourse?.let(Course::valueOf),
        exhibition = exhibition,
        heat = heat,
        lane = lane,
        checkedIn = checkedIn,
        late = late,
    )

    companion object {
        fun of(e: Entry): EntryRecord {
            val s = e.swimmer
            return EntryRecord(
                id = e.id.value,
                eventId = e.eventId.value,
                teamId = s.teamId.value,
                athleteId = (s as? Swimmer.Individual)?.athleteId?.value,
                relayLetter = (s as? Swimmer.Relay)?.letter?.toString(),
                legs = (s as? Swimmer.Relay)?.legs?.map { it.value }.orEmpty(),
                seedTime = e.seedTime?.hundredths,
                seedCourse = e.seedCourse?.name,
                exhibition = e.exhibition,
                alternates = (s as? Swimmer.Relay)?.alternates?.map { it.value }.orEmpty(),
                heat = e.heat,
                lane = e.lane,
                checkedIn = e.checkedIn,
                late = e.late,
            )
        }
    }
}

@Serializable
data class ResultRecord(
    val entryId: String,
    val time: Int?,
    val status: String,
    val splits: List<Int> = emptyList(),
    val dqReason: String?,
    /** Backup watch times. Added in schema 10. */
    val watches: List<Int> = emptyList(),
) {
    val resultStatus: ResultStatus get() = ResultStatus.valueOf(status)

    companion object {
        fun of(r: dev.neomeet.core.results.Result) =
            ResultRecord(r.entry.id.value, r.time?.hundredths, r.status.name, r.splits.map { it.hundredths }, r.dqReason, r.watches.map { it.hundredths })
    }
}
