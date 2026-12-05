package dev.onemeet.app.edit

import dev.onemeet.app.shown
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.results.Result
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.time.SwimTime
import dev.onemeet.core.model.EventSeries
import dev.onemeet.core.model.SeriesOrder
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.Swim
import dev.onemeet.core.model.SessionId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.random.Random

/**
 * Editing forms. Each form holds exactly what the user typed (as text) and turns it into a domain
 * object with [FormResult.Valid], or explains every problem per field with [FormResult.Invalid].
 * They are plain classes, so all validation is unit-tested without a UI.
 */
sealed interface FormResult<out T> {
    data class Valid<T>(val value: T) : FormResult<T>

    /** Field name → message. Field names are the `*_FIELD` constants of each form. */
    data class Invalid(val errors: Map<String, String>) : FormResult<Nothing>
}

/** A new random record id (16 hex digits). */
fun randomId(random: Random = Random.Default): String =
    buildString { repeat(16) { append("0123456789abcdef"[random.nextInt(16)]) } }

private class Problems {
    val errors = linkedMapOf<String, String>()
    fun add(field: String, message: String) {
        errors.getOrPut(field) { message }
    }

    fun <T> result(build: () -> T): FormResult<T> {
        if (errors.isNotEmpty()) return FormResult.Invalid(errors)
        // Domain constructors still check their own invariants; report any we didn't anticipate.
        return try {
            FormResult.Valid(build())
        } catch (e: IllegalArgumentException) {
            FormResult.Invalid(mapOf(GENERAL_FIELD to (e.message ?: "Invalid value")))
        }
    }
}

/** Errors that don't belong to a single field. */
const val GENERAL_FIELD = "general"

private fun String.blankToNull(): String? = trim().ifEmpty { null }

private fun Problems.date(field: String, text: String, label: String): LocalDate? {
    val t = text.trim()
    if (t.isEmpty()) {
        add(field, "$label is required")
        return null
    }
    // In this computer's date style; year-first (2026-12-31) always works too.
    return dev.onemeet.app.DateSetting.style.parse(t) ?: run {
        add(field, dev.onemeet.app.DateSetting.style.hint)
        null
    }
}

/** Parses a whole number. Blank gives `null` when [required] is false. */
private fun Problems.int(field: String, text: String, label: String, range: IntRange, required: Boolean = true): Int? {
    val t = text.trim()
    if (t.isEmpty()) {
        if (required) add(field, "$label is required")
        return null
    }
    val n = t.toIntOrNull()
    if (n == null || n !in range) {
        add(field, "$label must be a whole number from ${range.first} to ${range.last}")
        return null
    }
    return n
}

/**
 * Parses a time of day: `8:30`, `08:30`, `17:45`, `8.30`, `8:30 am`, `5:45 PM`, `9am`. Blank gives
 * `null` (times are optional).
 */
fun parseTimeOfDay(text: String): LocalTime? {
    val t = text.trim().lowercase().replace(" ", "")
    val m = Regex("""^(\d{1,2})(?:[:.](\d{2}))?(am|pm|a|p)?$""").matchEntire(t) ?: return null
    var hour = m.groupValues[1].toInt()
    val minute = m.groupValues[2].ifEmpty { if (m.groupValues[3].isEmpty()) return null else "0" }.toInt()
    val suffix = m.groupValues[3]
    if (suffix.isNotEmpty()) {
        if (hour !in 1..12) return null
        hour = hour % 12 + if (suffix.startsWith("p")) 12 else 0
    }
    if (hour !in 0..23 || minute !in 0..59) return null
    return LocalTime(hour, minute)
}

/** A time of day as the app shows it: `08:30` (24-hour). */
fun LocalTime.display(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

private fun Problems.time(field: String, text: String): LocalTime? {
    if (text.isBlank()) return null
    return parseTimeOfDay(text) ?: run {
        add(field, "Use a time like 08:30, 17:45 or 5:45 PM")
        null
    }
}

/** "6.50", "6,5", "12" or "$6.50" → cents; `null` if it isn't an amount. */
fun parseMoney(text: String): Int? {
    // Strip a currency symbol, but not a minus sign: fees can't be negative.
    val t = text.trim().trimStart { !it.isDigit() && it != '-' }.replace(',', '.')
    val m = Regex("""^(\d{1,6})(?:\.(\d{1,2}))?$""").matchEntire(t) ?: return null
    return m.groupValues[1].toInt() * 100 + m.groupValues[2].padEnd(2, '0').ifEmpty { "0" }.toInt()
}

/** Cents as typed in a form: 650 → "6.50", 0 → "". */
fun moneyText(cents: Int): String = if (cents == 0) "" else "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"

// --- Meet --------------------------------------------------------------------------------------

data class MeetForm(
    val name: String = "",
    val startDate: String = "",
    val endDate: String = "",
    /** Blank means the start date. */
    val ageUpDate: String = "",
    val course: Course = Course.SCY,
    val laneCount: String = "8",
    val firstLane: Int = 1,
    /** Comma- or space-separated lane numbers, e.g. "1, 8". */
    val excludedLanes: String = "",
    /** Blank means no limit. */
    val maxIndividualEntries: String = "",
    /** Blank means no limit. */
    val maxEntriesPerDay: String = "",
    /** Blank means no limit. */
    val maxRelays: String = "",
    /** Events in all, individual and relays. Blank means no limit. */
    val maxEvents: String = "",
    val scoring: dev.onemeet.core.scoring.ScoringPreset = dev.onemeet.core.scoring.ScoringPreset.DEFAULT,
    /** Entry fees as typed, e.g. "6.50"; blank means none. */
    val feeIndividual: String = "",
    val feeRelay: String = "",
    val feeAthlete: String = "",
    val feeTeam: String = "",
    val currency: String = "$",
    val masters: Boolean = false,
    /** Blank means no deadline. */
    val entryDeadline: String = "",
    val feeLate: String = "",
    val type: dev.onemeet.core.model.MeetType = dev.onemeet.core.model.MeetType.OTHER,
    val highPointRelays: dev.onemeet.core.scoring.HighPointRelays = dev.onemeet.core.scoring.HighPointRelays.NONE,
    /** High-point age groups, e.g. `8&U, 9-10`; blank = those of the events. */
    val highPointAgeGroups: String = "",
) {
    /**
     * The form with [type] chosen and its typical rules filled in (Masters, team scoring, entry limits).
     * [MeetType.OTHER] only changes the type. When Masters is switched on or off, the age-up date goes back
     * to its default (December 31 for Masters, else the start date).
     */
    fun withType(type: dev.onemeet.core.model.MeetType): MeetForm {
        if (type == dev.onemeet.core.model.MeetType.OTHER) return copy(type = type)
        fun limit(n: Int?) = n?.toString() ?: ""
        return copy(
            type = type,
            masters = type.masters,
            ageUpDate = if (type.masters != masters) "" else ageUpDate,
            scoring = type.scoring ?: scoring,
            maxIndividualEntries = limit(type.maxIndividual),
            maxEntriesPerDay = limit(type.maxPerDay),
            maxRelays = limit(type.maxRelays),
            maxEvents = limit(type.maxEvents),
        )
    }

    fun validate(): FormResult<Meet> {
        val p = Problems()
        if (name.isBlank()) p.add(NAME_FIELD, "Meet name is required")
        val start = p.date(START_FIELD, startDate, "Start date")
        val end = if (endDate.isBlank()) start else p.date(END_FIELD, endDate, "End date")
        if (start != null && end != null && end < start) p.add(END_FIELD, "The meet can't end before it starts")
        // Blank: the start date, or December 31 of the meet's year for Masters.
        val ageUp = if (ageUpDate.isNotBlank()) p.date(AGE_UP_FIELD, ageUpDate, "Age-up date")
            else if (masters) start?.let { kotlinx.datetime.LocalDate(it.year, 12, 31) } else start
        val lanes = p.int(LANES_FIELD, laneCount, "Lanes", 1..12)
        val excluded = excludedLanes.split(',', ' ', ';').filter { it.isNotBlank() }.mapNotNull { token ->
            token.trim().toIntOrNull().also { if (it == null) p.add(EXCLUDED_FIELD, "'${token.trim()}' isn't a lane number") }
        }.toSet()
        if (lanes != null) {
            val valid = firstLane until firstLane + lanes
            excluded.firstOrNull { it !in valid }?.let { p.add(EXCLUDED_FIELD, "Lane $it isn't in this pool (lanes ${valid.first}–${valid.last})") }
            if (excluded.containsAll(valid.toList())) p.add(EXCLUDED_FIELD, "At least one lane must stay in use")
        }
        val max = p.int(MAX_ENTRIES_FIELD, maxIndividualEntries, "Entry limit", 1..99, required = false)
        val perDay = p.int(MAX_PER_DAY_FIELD, maxEntriesPerDay, "Daily limit", 1..99, required = false)
        val relays = p.int(MAX_RELAYS_FIELD, maxRelays, "Relay limit", 1..99, required = false)
        val total = p.int(MAX_EVENTS_FIELD, maxEvents, "Limit of events in all", 1..99, required = false)
        if (total != null && max != null && max > total) p.add(MAX_EVENTS_FIELD, "Lower than the individual event limit ($max)")
        fun money(field: String, text: String): Int {
            if (text.isBlank()) return 0
            return parseMoney(text) ?: 0.also { p.add(field, "Type an amount like 6.50, or leave it empty") }
        }
        val fees = dev.onemeet.core.model.Fees(
            money(FEE_INDIVIDUAL_FIELD, feeIndividual), money(FEE_RELAY_FIELD, feeRelay), money(FEE_ATHLETE_FIELD, feeAthlete), money(FEE_TEAM_FIELD, feeTeam),
            currency.trim().take(3).ifEmpty { "$" }, money(FEE_LATE_FIELD, feeLate),
        )
        val deadline = if (entryDeadline.isBlank()) null else p.date(DEADLINE_FIELD, entryDeadline, "Entry deadline")
        if (deadline != null && start != null && deadline > start) p.add(DEADLINE_FIELD, "The entry deadline is after the meet starts")
        val hpTexts = highPointAgeGroups.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val hpGroups = hpTexts.map(::parseAgeGroup)
        when {
            hpGroups.any { it == null } -> p.add(HIGH_POINT_GROUPS_FIELD, "Couldn't read \"${hpTexts[hpGroups.indexOf(null)]}\". Type age groups like 8&U, 9-10, 11-12")
            hpGroups.withIndex().any { (i, g) -> hpGroups.drop(i + 1).any { it!!.overlaps(g!!) } } ->
                p.add(HIGH_POINT_GROUPS_FIELD, "The age groups overlap: each swimmer must fit one")
        }
        return p.result {
            Meet(
                name = name.trim(),
                startDate = start!!,
                endDate = end!!,
                course = course,
                pool = PoolConfig(lanes!!, firstLane, excluded),
                ageUpDate = ageUp!!,
                maxIndividualEntriesPerAthlete = max,
                maxIndividualEntriesPerDay = perDay,
                maxRelaysPerAthlete = relays,
                maxEventsPerAthlete = total,
                scoring = scoring,
                fees = fees,
                masters = masters,
                entryDeadline = deadline,
                // The Masters flag and the Masters type go together.
                type = when {
                    masters -> dev.onemeet.core.model.MeetType.MASTERS
                    type == dev.onemeet.core.model.MeetType.MASTERS -> dev.onemeet.core.model.MeetType.OTHER
                    else -> type
                },
                highPointRelays = highPointRelays,
                highPointAgeGroups = hpGroups.filterNotNull(),
            )
        }
    }

    companion object {
        const val NAME_FIELD = "name"
        const val START_FIELD = "startDate"
        const val END_FIELD = "endDate"
        const val AGE_UP_FIELD = "ageUpDate"
        const val LANES_FIELD = "laneCount"
        const val EXCLUDED_FIELD = "excludedLanes"
        const val MAX_ENTRIES_FIELD = "maxIndividualEntries"
        const val MAX_PER_DAY_FIELD = "maxEntriesPerDay"
        const val MAX_RELAYS_FIELD = "maxRelays"
        const val MAX_EVENTS_FIELD = "maxEvents"
        const val FEE_INDIVIDUAL_FIELD = "feeIndividual"
        const val FEE_RELAY_FIELD = "feeRelay"
        const val FEE_ATHLETE_FIELD = "feeAthlete"
        const val FEE_TEAM_FIELD = "feeTeam"
        const val FEE_LATE_FIELD = "feeLate"
        const val DEADLINE_FIELD = "entryDeadline"
        const val HIGH_POINT_GROUPS_FIELD = "highPointAgeGroups"

        fun of(meet: Meet) = MeetForm(
            name = meet.name,
            startDate = meet.startDate.shown(),
            endDate = meet.endDate.shown(),
            ageUpDate = meet.ageUpDate.shown(),
            course = meet.course,
            laneCount = meet.pool.laneCount.toString(),
            firstLane = meet.pool.firstLaneNumber,
            excludedLanes = meet.pool.excludedLanes.sorted().joinToString(", "),
            maxIndividualEntries = meet.maxIndividualEntriesPerAthlete?.toString() ?: "",
            maxEntriesPerDay = meet.maxIndividualEntriesPerDay?.toString() ?: "",
            maxRelays = meet.maxRelaysPerAthlete?.toString() ?: "",
            maxEvents = meet.maxEventsPerAthlete?.toString() ?: "",
            scoring = meet.scoring,
            feeIndividual = moneyText(meet.fees.perIndividualEntry),
            feeRelay = moneyText(meet.fees.perRelayEntry),
            feeAthlete = moneyText(meet.fees.perAthlete),
            feeTeam = moneyText(meet.fees.perTeam),
            currency = meet.fees.currency,
            masters = meet.masters,
            entryDeadline = meet.entryDeadline?.shown().orEmpty(),
            feeLate = moneyText(meet.fees.perLateEntry),
            type = meet.type,
            highPointRelays = meet.highPointRelays,
            highPointAgeGroups = meet.highPointAgeGroups.joinToString(", ") { it.label },
        )
    }
}

// --- Team --------------------------------------------------------------------------------------

data class TeamForm(
    val code: String = "",
    val name: String = "",
    val lsc: String = "",
    val coach: String = "",
    val email: String = "",
    val phone: String = "",
    /** Dual-meet lanes, e.g. "4, 2, 6"; blank = none (seeded by time). */
    val lanes: String = "",
) {
    /** @param pool the meet's pool, to check the dual-meet lanes are in it. */
    fun validate(id: TeamId, pool: dev.onemeet.core.model.PoolConfig? = null): FormResult<Team> {
        val p = Problems()
        val c = code.trim()
        when {
            c.isEmpty() -> p.add(CODE_FIELD, "Team code is required")
            c.length > MAX_CODE_LENGTH -> p.add(CODE_FIELD, "Team code can be at most $MAX_CODE_LENGTH characters")
            c.any { it.isWhitespace() } -> p.add(CODE_FIELD, "Team code can't contain spaces")
        }
        if (name.isBlank()) p.add(NAME_FIELD, "Team name is required")
        val mail = email.trim()
        if (mail.isNotEmpty() && !Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""").matches(mail)) p.add(EMAIL_FIELD, "Type an email address like coach@club.org, or leave it empty")
        val laneTexts = lanes.split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val laneNumbers = laneTexts.mapNotNull { it.toIntOrNull() }
        when {
            laneNumbers.size < laneTexts.size -> p.add(LANES_FIELD, "'${laneTexts.first { it.toIntOrNull() == null }}' isn't a lane number")
            laneNumbers.size != laneNumbers.toSet().size -> p.add(LANES_FIELD, "A lane is listed twice")
            pool != null && laneNumbers.any { it !in pool.usableLanes } ->
                p.add(LANES_FIELD, "Lane ${laneNumbers.first { it !in pool.usableLanes }} isn't in use in this pool (lanes ${pool.usableLanes.joinToString(", ")})")
        }
        return p.result { Team(id, c, name.trim(), lsc.blankToNull(), coach.blankToNull(), mail.ifEmpty { null }, phone.blankToNull(), laneNumbers.sorted()) }
    }

    companion object {
        const val CODE_FIELD = "code"
        const val NAME_FIELD = "name"
        const val EMAIL_FIELD = "email"
        const val LANES_FIELD = "lanes"
        const val MAX_CODE_LENGTH = 6

        fun of(team: Team) = TeamForm(team.code, team.name, team.lsc ?: "", team.coach.orEmpty(), team.email.orEmpty(), team.phone.orEmpty(), team.lanes.joinToString(", "))
    }
}

// --- Athlete -----------------------------------------------------------------------------------

data class AthleteForm(
    val firstName: String = "",
    val lastName: String = "",
    val preferredName: String = "",
    val gender: Gender? = null,
    val birthDate: String = "",
    val teamId: TeamId? = null,
    val registrationId: String = "",
) {
    /** @param meet used to reject birth dates after the meet starts. */
    fun validate(id: AthleteId, meet: Meet): FormResult<Athlete> {
        val p = Problems()
        if (firstName.isBlank()) p.add(FIRST_FIELD, "First name is required")
        if (lastName.isBlank()) p.add(LAST_FIELD, "Last name is required")
        if (gender == null) p.add(GENDER_FIELD, "Choose F or M")
        val born = p.date(BIRTH_FIELD, birthDate, "Birth date")
        if (born != null && born > meet.startDate) p.add(BIRTH_FIELD, "Birth date is after the meet starts")
        if (teamId == null) p.add(TEAM_FIELD, "Choose a team")
        return p.result {
            Athlete(
                id = id,
                firstName = firstName.trim(),
                lastName = lastName.trim(),
                gender = gender!!,
                birthDate = born!!,
                teamId = teamId!!,
                preferredName = preferredName.blankToNull(),
                registrationId = registrationId.blankToNull(),
            )
        }
    }

    companion object {
        const val FIRST_FIELD = "firstName"
        const val LAST_FIELD = "lastName"
        const val GENDER_FIELD = "gender"
        const val BIRTH_FIELD = "birthDate"
        const val TEAM_FIELD = "team"

        fun of(athlete: Athlete) = AthleteForm(
            firstName = athlete.firstName,
            lastName = athlete.lastName,
            preferredName = athlete.preferredName ?: "",
            gender = athlete.gender,
            birthDate = athlete.birthDate.shown(),
            teamId = athlete.teamId,
            registrationId = athlete.registrationId ?: "",
        )
    }
}

// --- Event -------------------------------------------------------------------------------------

data class EventForm(
    val number: String = "",
    val gender: EventGender = EventGender.FEMALE,
    /** Blank means no lower limit ("& Under"). */
    val minAge: String = "",
    /** Blank means no upper limit ("& Over"). */
    val maxAge: String = "",
    val distance: String = "",
    val stroke: Stroke = Stroke.FREESTYLE,
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    /** Blank or NT means no qualifying time. */
    val qualifyingTime: String = "",
    /** Finals only: 1 = A final, 2 = A and B, 3 = A, B and C. */
    val finalHeats: Int = 1,
    val checkInRequired: Boolean = false,
    val fastestHeatFirst: Boolean = false,
    val exhibitionsInSlowHeats: Boolean = false,
    val pointsFactor: Int = 1,
    /** `null` = as chosen when seeding, 0 = never, N = the top N heats. */
    val circleHeats: Int? = null,
    /** Lanes the event doesn't use, e.g. `1, 8`. */
    val excludedLanes: String = "",
    val alternateLanes: Boolean = false,
    /** Age groups seeded separately, in order, e.g. `11-12, 13-14`. */
    val seedAgeGroups: String = "",
    /** Combined event: girls and boys placed separately (mixed individual timed finals). */
    val resultsByGender: Boolean = false,
    /** Combined event: age groups placed separately, e.g. `9-10, 11-12`. */
    val resultAgeGroups: String = "",
    /** "Slower than" cut-off, individual events; blank or NT = none. */
    val cutoffTime: String = "",
    /** Finals only: a bonus heat for the next fastest swimmers. */
    val bonusHeat: Boolean = false,
) {
    /** @param course the meet's course; distances must be whole lengths of that pool. */
    fun validate(id: EventId, course: Course): FormResult<Event> {
        val p = Problems()
        val num = p.int(NUMBER_FIELD, number, "Event number", 1..9999)
        val min = p.int(MIN_AGE_FIELD, minAge, "Minimum age", 0..120, required = false)
        val max = p.int(MAX_AGE_FIELD, maxAge, "Maximum age", 0..120, required = false)
        if (min != null && max != null && min > max) p.add(MAX_AGE_FIELD, "Maximum age is below the minimum age")
        val dist = p.int(DISTANCE_FIELD, distance, "Distance", 1..10_000)
        if (dist != null) Event.distanceProblem(dist, stroke, isRelay, course)?.let { p.add(DISTANCE_FIELD, it) }
        val qt = SwimTime.parseSeed(qualifyingTime).getOrElse {
            p.add(QUALIFYING_FIELD, "Not a valid time. Type it like 1:05.39, or leave blank")
            null
        }
        val cutoff = SwimTime.parseSeed(cutoffTime).getOrElse {
            p.add(CUTOFF_FIELD, "Not a valid time. Type it like 1:05.39, or leave blank")
            null
        }
        if (cutoff != null && qt != null && !isRelay && cutoff >= qt) p.add(CUTOFF_FIELD, "The cut-off must be faster than the qualifying time (${qt.format()})")
        val lanes = excludedLanes.split(',', ' ', ';').filter { it.isNotBlank() }.map { it.toIntOrNull() }
        if (lanes.any { it == null || it !in 0..12 }) p.add(LANES_FIELD, "List lane numbers separated by commas, like 1, 8")
        val groupTexts = seedAgeGroups.split(',', ';').filter { it.isNotBlank() }
        val groups = groupTexts.map(::parseAgeGroup)
        if (groups.any { it == null }) p.add(AGE_GROUPS_FIELD, "Type age groups like 11-12, 13-14, 15&O")
        // Seeding rules apply to the first round; finals, semis and swim-offs seed their own way.
        val firstRound = round == Round.TIMED_FINAL || round == Round.PRELIM
        // Combined events: timed finals only.
        val combinable = round == Round.TIMED_FINAL
        val resultTexts = resultAgeGroups.split(',', ';').filter { it.isNotBlank() }
        val resultGroups = if (combinable) resultTexts.map(::parseAgeGroup) else emptyList()
        val eventAges = if (min != null && max != null && min > max) null else AgeGroup(min, max)
        when {
            resultGroups.any { it == null } -> p.add(RESULT_GROUPS_FIELD, "Type age groups like 9-10, 11-12")
            eventAges != null && resultGroups.any { !it!!.isWithin(eventAges) } ->
                p.add(RESULT_GROUPS_FIELD, "${resultGroups.first { !it!!.isWithin(eventAges) }!!.label} isn't within the event's ages (${eventAges.label})")
            resultGroups.withIndex().any { (i, g) -> resultGroups.drop(i + 1).any { it!!.overlaps(g!!) } } ->
                p.add(RESULT_GROUPS_FIELD, "The age groups overlap: each swimmer must fit one")
        }
        return p.result { Event(id, num!!, gender, AgeGroup(min, max), dist!!, stroke, isRelay, round, qt, if (round == Round.FINAL) finalHeats else 1, checkInRequired,
            fastestHeatFirst = fastestHeatFirst && firstRound, exhibitionsInSlowHeats = exhibitionsInSlowHeats && firstRound, pointsFactor = pointsFactor,
            circleHeats = circleHeats.takeIf { firstRound }, excludedLanes = lanes.filterNotNull().toSet(), alternateLanes = alternateLanes,
            seedAgeGroups = if (firstRound && !isRelay) groups.filterNotNull() else emptyList(),
            resultsByGender = resultsByGender && combinable && gender == EventGender.MIXED, resultAgeGroups = resultGroups.filterNotNull(),
            cutoffTime = cutoff.takeIf { !isRelay }, bonusHeat = bonusHeat && round == Round.FINAL) }
    }

    companion object {
        const val NUMBER_FIELD = "number"
        const val MIN_AGE_FIELD = "minAge"
        const val MAX_AGE_FIELD = "maxAge"
        const val DISTANCE_FIELD = "distance"
        const val QUALIFYING_FIELD = "qualifyingTime"
        const val LANES_FIELD = "excludedLanes"
        const val AGE_GROUPS_FIELD = "seedAgeGroups"
        const val RESULT_GROUPS_FIELD = "resultAgeGroups"
        const val CUTOFF_FIELD = "cutoffTime"

        fun of(event: Event) = EventForm(
            number = event.number.toString(),
            gender = event.gender,
            minAge = event.ageGroup.minAge?.toString() ?: "",
            maxAge = event.ageGroup.maxAge?.toString() ?: "",
            distance = event.distance.toString(),
            stroke = event.stroke,
            isRelay = event.isRelay,
            round = event.round,
            qualifyingTime = event.qualifyingTime?.format() ?: "",
            finalHeats = event.finalHeats,
            checkInRequired = event.checkInRequired,
            fastestHeatFirst = event.fastestHeatFirst,
            exhibitionsInSlowHeats = event.exhibitionsInSlowHeats,
            pointsFactor = event.pointsFactor,
            circleHeats = event.circleHeats,
            excludedLanes = event.excludedLanes.sorted().joinToString(", "),
            alternateLanes = event.alternateLanes,
            seedAgeGroups = event.seedAgeGroups.joinToString(", ") { it.label },
            resultsByGender = event.resultsByGender,
            resultAgeGroups = event.resultAgeGroups.joinToString(", ") { it.label },
            cutoffTime = event.cutoffTime?.format() ?: "",
            bonusHeat = event.bonusHeat,
        )

        /** A blank form for a new event, numbered after the last one. */
        fun next(events: List<Event>) = EventForm(number = ((events.maxOfOrNull { it.number } ?: 0) + 1).toString())
    }
}

// --- Entry grid --------------------------------------------------------------------------------

/**
 * One athlete's individual entries in the entry grid: the seed time typed for each event. Empty = not
 * entered, `NT` = entered without a time.
 */
data class EntryGridForm(val athleteId: dev.onemeet.core.model.AthleteId, val times: Map<dev.onemeet.core.model.EventId, String>) {
    /** The events entered, each with its seed time (`null` = NT). Errors are keyed by the event id. */
    fun validate(): FormResult<Map<dev.onemeet.core.model.EventId, SwimTime?>> {
        val p = Problems()
        val entered = linkedMapOf<dev.onemeet.core.model.EventId, SwimTime?>()
        times.forEach { (id, text) ->
            if (text.isBlank()) return@forEach
            SwimTime.parseSeed(text).onSuccess { entered[id] = it }.onFailure { p.add(id.value, "Type a time like 1:05.39, or NT") }
        }
        return p.result { entered }
    }

    /** Events entered as typed so far (a row that isn't a time yet counts as entered). */
    val enteredEvents: List<dev.onemeet.core.model.EventId> get() = times.filterValues { it.isNotBlank() }.keys.toList()

    companion object {
        /** The grid as the meet has it: each entry's seed time (NT without one), empty where not entered. */
        fun of(session: dev.onemeet.app.MeetSession, athleteId: dev.onemeet.core.model.AthleteId, events: List<Event>): EntryGridForm {
            val entries = session.individualEntriesOf(athleteId).associateBy { it.eventId }
            return EntryGridForm(athleteId, events.associate { e -> e.id to (entries[e.id]?.let { it.seedTime?.format() ?: "NT" } ?: "") })
        }
    }
}

// --- Entry -------------------------------------------------------------------------------------

data class EntryForm(
    /** Individual events: who swims. */
    val athleteId: AthleteId? = null,
    /** Relay events: which team. */
    val teamId: TeamId? = null,
    /** Relay events: A, B, C… */
    val relayLetter: String = "A",
    /** Blank or NT means no time. */
    val seedTime: String = "",
    /** Course of the seed time; `null` means the meet's course. */
    val seedCourse: Course? = null,
    val exhibition: Boolean = false,
    /** Relay events: who swims each leg, in order. */
    val legs: List<AthleteId> = emptyList(),
    /** Relay events: alternates, in order of preference. */
    val alternates: List<AthleteId> = emptyList(),
    /** Made after the entry deadline (the referee can waive it). */
    val late: Boolean = false,
) {
    /** Adds a swimmer to the relay: the next free leg, or else the alternates. */
    fun withSwimmer(id: AthleteId): EntryForm = when {
        id in legs || id in alternates -> this
        legs.size < Swimmer.Relay.LEGS -> copy(legs = legs + id)
        alternates.size < Swimmer.Relay.MAX_ALTERNATES -> copy(alternates = alternates + id)
        else -> this
    }

    fun withoutSwimmer(id: AthleteId) = copy(legs = legs - id, alternates = alternates - id)

    /** Moves a leg [by] places (negative = earlier). */
    fun withLegMoved(id: AthleteId, by: Int): EntryForm {
        val from = legs.indexOf(id).takeIf { it >= 0 } ?: return this
        val to = (from + by).coerceIn(0, legs.lastIndex)
        return copy(legs = legs.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Swaps a leg to the alternates, or an alternate to the legs (if there's a free leg). */
    fun withSwimmerSwitched(id: AthleteId): EntryForm = when {
        id in legs && alternates.size < Swimmer.Relay.MAX_ALTERNATES -> copy(legs = legs - id, alternates = listOf(id) + alternates)
        id in alternates && legs.size < Swimmer.Relay.LEGS -> copy(legs = legs + id, alternates = alternates - id)
        else -> this
    }

    /**
     * @param teamOf the team of an athlete, used for individual entries.
     * @param meetCourse a seed course equal to the meet's course is stored as `null` ("the meet's course").
     */
    fun validate(id: EntryId, event: Event, meetCourse: Course, teamOf: (AthleteId) -> TeamId?): FormResult<Entry> {
        val p = Problems()
        var swimmer: Swimmer? = null
        if (event.isRelay) {
            val letter = relayLetter.trim().uppercase()
            if (teamId == null) p.add(TEAM_FIELD, "Choose a team")
            if (letter.length != 1 || !letter[0].isLetter()) p.add(LETTER_FIELD, "Use one letter, e.g. A")
            if (teamId != null && letter.length == 1 && letter[0].isLetter()) swimmer = Swimmer.Relay(teamId, letter[0], legs, alternates)
        } else {
            if (athleteId == null) {
                p.add(ATHLETE_FIELD, "Choose an athlete")
            } else {
                val team = teamOf(athleteId)
                if (team == null) p.add(ATHLETE_FIELD, "That athlete no longer exists") else swimmer = Swimmer.Individual(athleteId, team)
            }
        }
        val seed = SwimTime.parseSeed(seedTime).getOrElse {
            p.add(SEED_FIELD, "Not a valid time. Type it like 1:05.39 or 10539, or NT")
            null
        }
        return p.result {
            Entry(id, event.id, swimmer!!, seed, seedCourse?.takeIf { it != meetCourse }, exhibition, late = late)
        }
    }

    companion object {
        const val ATHLETE_FIELD = "athlete"
        const val TEAM_FIELD = "team"
        const val LETTER_FIELD = "relayLetter"
        const val SEED_FIELD = "seedTime"

        fun of(entry: Entry) = when (val s = entry.swimmer) {
            is Swimmer.Individual -> EntryForm(athleteId = s.athleteId)
            is Swimmer.Relay -> EntryForm(teamId = s.teamId, relayLetter = s.letter.toString(), legs = s.legs, alternates = s.alternates)
        }.copy(seedTime = entry.seedTime?.format() ?: "", seedCourse = entry.seedCourse, exhibition = entry.exhibition, late = entry.late)
    }
}

// --- Backup settings ---------------------------------------------------------------------------

data class BackupSettingsForm(val interval: String = "", val keep: String = "", val secondFolder: String? = null) {
    fun validate(): FormResult<dev.onemeet.app.BackupSettings> {
        val p = Problems()
        val range = dev.onemeet.app.BackupSettings.INTERVAL_RANGE
        val keepRange = dev.onemeet.app.BackupSettings.KEEP_RANGE
        val minutes = interval.trim().toIntOrNull()
        if (minutes == null || minutes !in range) p.add(INTERVAL_FIELD, "Enter a number of minutes from ${range.first} to ${range.last}")
        val kept = keep.trim().toIntOrNull()
        if (kept == null || kept !in keepRange) p.add(KEEP_FIELD, "Enter a number from ${keepRange.first} to ${keepRange.last}")
        return p.result { dev.onemeet.app.BackupSettings(minutes!!, kept!!, secondFolder?.blankToNull()) }
    }

    companion object {
        const val INTERVAL_FIELD = "interval"
        const val KEEP_FIELD = "keep"

        fun of(s: dev.onemeet.app.BackupSettings) = BackupSettingsForm(s.intervalMinutes.toString(), s.keep.toString(), s.secondFolder)
    }
}

// --- Session -----------------------------------------------------------------------------------

/** A session's details. Its events are kept as they were; they're arranged on the Sessions screen. */
data class SessionForm(
    val number: String = "",
    val name: String = "",
    val day: String = "",
    val warmUpStart: String = "",
    val warmUpEnd: String = "",
    val startTime: String = "",
    /** Blank means no limit. */
    val maxEntries: String = "",
) {
    fun validate(id: SessionId, meet: Meet, eventIds: List<EventId> = emptyList()): FormResult<Session> {
        val p = Problems()
        val n = p.int(NUMBER_FIELD, number, "Session number", 1..999)
        val d = p.date(DAY_FIELD, day, "Day")
        if (d != null && (d < meet.startDate || d > meet.endDate)) {
            p.add(DAY_FIELD, if (meet.startDate == meet.endDate) "The meet is on ${meet.startDate.shown()}" else "Choose a day from ${meet.startDate.shown()} to ${meet.endDate.shown()}")
        }
        val ws = p.time(WARM_UP_START_FIELD, warmUpStart)
        val we = p.time(WARM_UP_END_FIELD, warmUpEnd)
        val st = p.time(START_FIELD, startTime)
        Session.timeOrderProblem(ws, we, st)?.let { p.add(if (st != null) START_FIELD else WARM_UP_END_FIELD, it) }
        val max = p.int(MAX_ENTRIES_FIELD, maxEntries, "Session limit", 1..99, required = false)
        return p.result { Session(id, n!!, d!!, name.trim(), ws, we, st, eventIds, max) }
    }

    companion object {
        const val NUMBER_FIELD = "number"
        const val DAY_FIELD = "day"
        const val WARM_UP_START_FIELD = "warmUpStart"
        const val WARM_UP_END_FIELD = "warmUpEnd"
        const val START_FIELD = "start"
        const val MAX_ENTRIES_FIELD = "maxEntries"

        fun of(s: Session) = SessionForm(
            s.number.toString(), s.name, s.day.shown(),
            s.warmUpStart?.display().orEmpty(), s.warmUpEnd?.display().orEmpty(), s.startTime?.display().orEmpty(),
            s.maxIndividualEntries?.toString().orEmpty(),
        )

        /** A new session: the next number, on the same day as the last session (or the meet's first day). */
        fun next(sessions: List<Session>, meet: Meet) = SessionForm(
            number = ((sessions.maxOfOrNull { it.number } ?: 0) + 1).toString(),
            day = (sessions.maxByOrNull { it.number }?.day ?: meet.startDate).shown(),
        )
    }
}

// --- Several events at once --------------------------------------------------------------------

/** Reads one age group: `8&U`, `8 & under`, `9-10`, `13&O`, `15+`, `10`, `Open`. `null` if it can't. */
fun parseAgeGroup(text: String): AgeGroup? {
    val t = text.trim().lowercase().replace(" ", "")
    if (t == "open") return AgeGroup.OPEN
    Regex("""^(\d{1,3})(?:&u|&under|andunder|u|under)$""").matchEntire(t)?.let { return AgeGroup.andUnder(it.groupValues[1].toInt()) }
    Regex("""^(\d{1,3})(?:&o|&over|andover|o|over|\+)$""").matchEntire(t)?.let { return AgeGroup.andOver(it.groupValues[1].toInt()) }
    Regex("""^(\d{1,3})-(\d{1,3})$""").matchEntire(t)?.let {
        val (a, b) = it.groupValues[1].toInt() to it.groupValues[2].toInt()
        return if (a <= b) AgeGroup.range(a, b) else null
    }
    Regex("""^(\d{1,3})$""").matchEntire(t)?.let { val n = it.groupValues[1].toInt(); return AgeGroup.range(n, n) }
    return null
}

/** Reads one swim: `50 free`, `100back`, `200 IM`, `100 fly`, `400 free relay`, `200 medley`. `null` if it can't. */
fun parseSwim(text: String): Swim? {
    val m = Regex("""^(\d{1,5})\s*([a-z .]+?)(\s*relay)?$""").matchEntire(text.trim().lowercase()) ?: return null
    val stroke = when (m.groupValues[2].trim().replace(".", "")) {
        "free", "fr", "freestyle" -> Stroke.FREESTYLE
        "back", "bk", "backstroke" -> Stroke.BACKSTROKE
        "breast", "br", "breaststroke" -> Stroke.BREASTSTROKE
        "fly", "fl", "butterfly" -> Stroke.BUTTERFLY
        "im", "medley", "individual medley" -> Stroke.MEDLEY
        else -> return null
    }
    return Swim(m.groupValues[1].toInt(), stroke, isRelay = m.groupValues[3].isNotEmpty())
}

private fun items(text: String) = text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

/** "Add several events": every combination of genders, age groups and swims, numbered in one go. */
data class EventSeriesForm(
    val genders: Set<EventGender> = setOf(EventGender.FEMALE, EventGender.MALE),
    val ageGroups: String = "",
    val swims: String = "",
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    val firstNumber: String = "",
    val order: SeriesOrder = SeriesOrder.BY_STROKE,
    /** Combined events: individual timed finals placed in these age groups, e.g. `25-29, 30-34`. */
    val resultAgeGroups: String = "",
) {
    fun validate(course: Course, existing: List<Event>, newId: () -> EventId): FormResult<EventSeries.Outcome> {
        val p = Problems()
        if (genders.isEmpty()) p.add(GENDERS_FIELD, "Choose at least one gender")
        val ages = items(ageGroups).map { it to parseAgeGroup(it) }
        when {
            ages.isEmpty() -> p.add(AGES_FIELD, "Type at least one age group, e.g. 8&U, 9-10, 11-12, 13&O or Open")
            ages.any { it.second == null } -> p.add(AGES_FIELD, "Couldn't read \"${ages.first { it.second == null }.first}\". Use forms like 8&U, 9-10, 15&O or Open")
        }
        val swimList = items(swims).map { it to parseSwim(it) }
        when {
            swimList.isEmpty() -> p.add(SWIMS_FIELD, "Type at least one swim, e.g. 50 free, 100 back, 200 IM")
            swimList.any { it.second == null } -> p.add(SWIMS_FIELD, "Couldn't read \"${swimList.first { it.second == null }.first}\". Use forms like 50 free, 100 back, 100 breast, 100 fly, 200 IM")
            else -> swimList.firstNotNullOfOrNull { (text, swim) ->
                Event.distanceProblem(swim!!.distance, swim.stroke, isRelay || swim.isRelay, course)?.let { "$text: $it" }
            }?.let { p.add(SWIMS_FIELD, it) }
        }
        val first = p.int(FIRST_NUMBER_FIELD, firstNumber, "First event number", 1..9999)
        val resultGroups = items(resultAgeGroups).map { it to parseAgeGroup(it) }
        when {
            resultGroups.any { it.second == null } -> p.add(RESULT_GROUPS_FIELD, "Couldn't read \"${resultGroups.first { it.second == null }.first}\". Use forms like 25-29, 30-34")
            resultGroups.withIndex().any { (i, g) -> resultGroups.drop(i + 1).any { it.second!!.overlaps(g.second!!) } } ->
                p.add(RESULT_GROUPS_FIELD, "The age groups overlap: each swimmer must fit one")
        }
        if (p.errors.isNotEmpty()) return FormResult.Invalid(p.errors)
        val outcome = EventSeries(genders.sortedBy { it.ordinal }, ages.map { it.second!! }.distinct(), swimList.map { it.second!! }.distinct(), isRelay, round, first!!, order, resultGroups.map { it.second!! })
            .generate(existing, newId)
        when {
            outcome.created.isEmpty() -> p.add(GENERAL_FIELD, "All of these events are already in the meet")
            outcome.clashes(existing).isNotEmpty() -> p.add(
                FIRST_NUMBER_FIELD,
                "Event ${outcome.clashes(existing).first()} (${round.label}) already exists. Start at ${(existing.filter { it.round == round }.maxOfOrNull { it.number } ?: 0) + 1} or choose free numbers",
            )
        }
        return p.result { outcome }
    }

    /** Fills in one part of a typical program, keeping the round, numbering and first number. */
    fun withProgram(part: dev.onemeet.core.model.ProgramPart) = copy(
        genders = part.genders.toSet(),
        ageGroups = part.ageGroups.joinToString(", ") { it.label },
        swims = part.swims.joinToString(", ") { it.text },
        isRelay = false,
        resultAgeGroups = part.resultAgeGroups.joinToString(", ") { it.label },
    )

    companion object {
        const val GENDERS_FIELD = "genders"
        const val AGES_FIELD = "ageGroups"
        const val SWIMS_FIELD = "swims"
        const val FIRST_NUMBER_FIELD = "firstNumber"
        const val RESULT_GROUPS_FIELD = "resultAgeGroups"

        /** Starts numbering after the last event. */
        fun next(events: List<Event>) = EventSeriesForm(firstNumber = ((events.maxOfOrNull { it.number } ?: 0) + 1).toString())
    }
}

// --- Result entry ------------------------------------------------------------------------------

/** What was typed in a lane's result box on the Run screen. */
sealed interface ResultInput {
    /** Empty box: no result (removes one that was saved). */
    data object Clear : ResultInput

    data class Value(val time: SwimTime?, val status: ResultStatus) : ResultInput

    data object Invalid : ResultInput
}

/**
 * Reads a result as typed: a time (`5987` = 59.87, `1:02.34`), or a status code (`NS`, `DNF`, `DFS`,
 * `SCR`, `DQ`), optionally followed by the time swum (`DQ 1:02.34`). A plain time is a valid swim.
 */
fun parseResultInput(text: String): ResultInput {
    val t = text.trim().uppercase()
    if (t.isEmpty()) return ResultInput.Clear
    val code = t.takeWhile { it.isLetter() }
    val rest = t.drop(code.length).trim()
    if (code.isEmpty()) return SwimTime.parseOrNull(t)?.let { ResultInput.Value(it, ResultStatus.OK) } ?: ResultInput.Invalid
    val status = ResultStatus.entries.firstOrNull { it != ResultStatus.OK && it.code == code } ?: return ResultInput.Invalid
    if (rest.isEmpty()) return ResultInput.Value(null, status)
    return SwimTime.parseOrNull(rest)?.let { ResultInput.Value(it, status) } ?: ResultInput.Invalid
}

/** A saved result as it's shown in its box (the reverse of [parseResultInput]). */
fun Result.asInput(): String = when (status) {
    ResultStatus.OK -> time!!.format()
    else -> status.code + (time?.let { " ${it.format()}" } ?: "")
}

// --- Record ------------------------------------------------------------------------------------

/** A record to beat, as typed. */
data class RecordForm(
    val set: String = "Meet",
    val gender: EventGender = EventGender.FEMALE,
    val minAge: String = "",
    val maxAge: String = "",
    val distance: String = "",
    val stroke: Stroke = Stroke.FREESTYLE,
    val isRelay: Boolean = false,
    val course: Course = Course.SCY,
    val time: String = "",
    val holder: String = "",
    val team: String = "",
    val date: String = "",
) {
    /** Validates the form as a time standard (holder, team and date are ignored). */
    fun validateStandard(id: dev.onemeet.core.model.StandardId): FormResult<dev.onemeet.core.model.TimeStandard> =
        when (val r = copy(holder = "", team = "", date = "").validate(dev.onemeet.core.model.RecordId(id.value))) {
            is FormResult.Invalid -> r.errors[SET_FIELD]?.let { FormResult.Invalid(r.errors + (SET_FIELD to "Name the standard, e.g. AAAA or Sectionals")) } ?: r
            is FormResult.Valid -> r.value.let { FormResult.Valid(dev.onemeet.core.model.TimeStandard(id, it.set, it.gender, it.ageGroup, it.distance, it.stroke, it.isRelay, it.course, it.time)) }
        }

    fun validate(id: dev.onemeet.core.model.RecordId): FormResult<dev.onemeet.core.model.SwimRecord> {
        val p = Problems()
        if (set.isBlank()) p.add(SET_FIELD, "Name the record set, e.g. Meet or Pool")
        val min = p.int(MIN_AGE_FIELD, minAge, "Minimum age", 0..120, required = false)
        val max = p.int(MAX_AGE_FIELD, maxAge, "Maximum age", 0..120, required = false)
        if (min != null && max != null && min > max) p.add(MAX_AGE_FIELD, "Maximum age is below the minimum age")
        val dist = p.int(DISTANCE_FIELD, distance, "Distance", 1..10_000)
        if (dist != null) Event.distanceProblem(dist, stroke, isRelay, course)?.let { p.add(DISTANCE_FIELD, it) }
        val t = SwimTime.parseOrNull(time.trim())
        if (t == null) p.add(TIME_FIELD, "Type the record time, like 1:02.34")
        val d = if (date.isBlank()) null else p.date(DATE_FIELD, date, "Date")
        return p.result {
            dev.onemeet.core.model.SwimRecord(id, set.trim(), gender, AgeGroup(min, max), dist!!, stroke, isRelay, course, t!!, holder.trim(), team.trim(), d)
        }
    }

    companion object {
        const val SET_FIELD = "set"
        const val MIN_AGE_FIELD = "minAge"
        const val MAX_AGE_FIELD = "maxAge"
        const val DISTANCE_FIELD = "distance"
        const val TIME_FIELD = "time"
        const val DATE_FIELD = "date"

        /** A standard is a record without holder, team and date. */
        fun of(s: dev.onemeet.core.model.TimeStandard) = RecordForm(
            s.set, s.gender, s.ageGroup.minAge?.toString().orEmpty(), s.ageGroup.maxAge?.toString().orEmpty(), s.distance.toString(),
            s.stroke, s.isRelay, s.course, s.time.format(),
        )

        fun of(r: dev.onemeet.core.model.SwimRecord) = RecordForm(
            r.set, r.gender, r.ageGroup.minAge?.toString().orEmpty(), r.ageGroup.maxAge?.toString().orEmpty(), r.distance.toString(),
            r.stroke, r.isRelay, r.course, r.time.format(), r.holder, r.team, r.date?.shown().orEmpty(),
        )
    }
}

// --- Next meet ---------------------------------------------------------------------------------

/** The name and start date of a meet started from this one (File → New Meet from This One). */
data class NextMeetForm(val name: String, val startDate: String) {
    fun validate(): FormResult<Pair<String, kotlinx.datetime.LocalDate>> {
        val p = Problems()
        if (name.isBlank()) p.add(NAME_FIELD, "Meet name is required")
        val start = p.date(START_FIELD, startDate, "Start date")
        return p.result { name.trim() to start!! }
    }

    companion object {
        const val NAME_FIELD = "name"
        const val START_FIELD = "startDate"

        fun after(meet: Meet): NextMeetForm {
            val start = dev.onemeet.core.model.MeetTemplate.nextStart(meet)
            return NextMeetForm(dev.onemeet.core.model.MeetTemplate.nextName(meet, start), start.shown())
        }
    }
}
