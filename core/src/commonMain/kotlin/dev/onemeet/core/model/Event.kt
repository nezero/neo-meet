package dev.onemeet.core.model

import dev.onemeet.core.time.SwimTime

enum class Round(val label: String) {
    TIMED_FINAL("Timed Finals"),
    PRELIM("Preliminaries"),
    SEMI_FINAL("Semi-Finals"),
    FINAL("Finals"),
    SWIM_OFF("Swim-off"),
}

data class Event(
    val id: EventId,
    val number: Int,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    /** Entry must be at least this fast (in the meet's course) to be accepted. */
    val qualifyingTime: SwimTime? = null,
    /**
     * Finals only: how many final heats there are: 1 = A final, 2 = A and B finals, 3 = A, B and C. The
     * A final is the last heat; places go by final (A final 1–8, B final 9–16…), not by time.
     */
    val finalHeats: Int = 1,
    /** Positive check-in: only entries that checked in are seeded. */
    val checkInRequired: Boolean = false,
    /** The referee has made the results official: they're locked until this is taken back. */
    val official: Boolean = false,
    /** Seeding: heat 1 is the fastest heat. Timed finals and prelims only. */
    val fastestHeatFirst: Boolean = false,
    /** Seeding: exhibition swims fill the slowest heats. Timed finals and prelims only. */
    val exhibitionsInSlowHeats: Boolean = false,
    /** Team points are multiplied by this: 0 = the event doesn't score, 1 = normal, 2 = double points. */
    val pointsFactor: Int = 1,
    /**
     * Seeding: how many of the fastest heats are circle-seeded. `null` = as chosen when seeding, 0 = never,
     * N = always the top N heats. Timed finals and prelims only.
     */
    val circleHeats: Int? = null,
    /** Seeding: lanes this event doesn't use, on top of the pool's (e.g. a lane kept for a para swimmer). */
    val excludedLanes: Set<Int> = emptySet(),
    /** Seeding: only every other lane is used (the centre lane and every second lane from it). */
    val alternateLanes: Boolean = false,
    /**
     * Seeding: swimmers are seeded separately by age, in these groups and in this order (e.g. 13-14 then
     * 15-18 in an open event). Swimmers outside every group are seeded last. Individual events only.
     */
    val seedAgeGroups: List<AgeGroup> = emptyList(),
    /**
     * Combined event: girls and boys are placed and scored separately (a mixed timed final; in a relay,
     * women's, men's and mixed relays). See [resultGroups].
     */
    val resultsByGender: Boolean = false,
    /**
     * Combined event: swimmers are placed and scored separately in these age groups (timed finals; a
     * relay goes by its oldest swimmer, or in a Masters meet by the swimmers' summed age). See [resultGroups].
     */
    val resultAgeGroups: List<AgeGroup> = emptyList(),
    /**
     * "Slower than" cut-off: entries must be slower than this (in the meet's course), e.g. a B-C meet
     * that A-time swimmers can't enter. A seed time at or under it gets a warning; NT is fine.
     */
    val cutoffTime: SwimTime? = null,
    /**
     * Finals only: a bonus heat for the next fastest swimmers after the finalists, swum before the finals.
     * They swim for a time, not a place: they're seeded as exhibition swims.
     */
    val bonusHeat: Boolean = false,
) {
    init {
        require(circleHeats == null || circleHeats in 0..MAX_CIRCLE_HEATS) { "Circle-seeded heats must be 0 to $MAX_CIRCLE_HEATS" }
        require(pointsFactor in 0..MAX_POINTS_FACTOR) { "Points factor must be 0 to $MAX_POINTS_FACTOR" }
        require(finalHeats in 1..MAX_FINAL_HEATS) { "An event has 1 to $MAX_FINAL_HEATS final heats" }
        require(number > 0) { "Event number must be positive" }
        require(distance > 0) { "Distance must be positive" }
        require(!isRelay || distance % 4 == 0) { "Relay distance must split into four legs: $distance" }
        require(isRelay || stroke != Stroke.MEDLEY || distance >= 100) { "Individual medley must be at least 100" }
    }

    val legDistance: Int get() = if (isRelay) distance / 4 else distance

    /** Whether results can be split into groups: timed finals only (individual or relay). */
    val canCombine: Boolean get() = round == Round.TIMED_FINAL

    /**
     * For a combined event, the groups its swimmers are placed and scored in, oldest-last and girls before
     * boys (e.g. Girls 9-10, Boys 9-10, Girls 11-12, Boys 11-12; relays by gender add Mixed after them);
     * empty when the event isn't combined.
     */
    val resultGroups: List<ResultGroup>
        get() {
            if (!canCombine) return emptyList()
            if (!byGender && resultAgeGroups.isEmpty()) return emptyList()
            val genders = when {
                !byGender -> listOf(gender)
                isRelay -> listOf(EventGender.FEMALE, EventGender.MALE, EventGender.MIXED)
                else -> listOf(EventGender.FEMALE, EventGender.MALE)
            }
            return resultAgeGroups.ifEmpty { listOf(ageGroup) }.flatMap { age -> genders.map { ResultGroup(it, age) } }
        }

    /** The heading of a combined event's swims that are in none of its groups (they aren't placed). */
    val outsideGroupsLabel: String
        get() = if (isRelay) "Not all swimmers named, or in no group (not placed)" else "In no age group (not placed)"

    private val byGender: Boolean get() = resultsByGender && gender == EventGender.MIXED

    /**
     * The result group a relay is placed in, from its four swimmers' genders and ages: the oldest swimmer's
     * age, or in a Masters meet ([masters]) the summed age; by gender, four women make a women's relay, four
     * men a men's, anything else a mixed one. `null` until all four legs are named, or when no group fits.
     */
    fun relayResultGroup(legs: List<Pair<Gender, Int>>, masters: Boolean): ResultGroup? {
        if (!isRelay || legs.size != Swimmer.Relay.LEGS) return null
        val age = if (masters) legs.sumOf { it.second } else legs.maxOf { it.second }
        val relayGender = when {
            legs.all { it.first == Gender.FEMALE } -> EventGender.FEMALE
            legs.all { it.first == Gender.MALE } -> EventGender.MALE
            else -> EventGender.MIXED
        }
        return resultGroups.firstOrNull { age in it.ageGroup && (!byGender || it.gender == relayGender) }
    }

    val isCombined: Boolean get() = resultGroups.isNotEmpty()

    /**
     * For a mixed relay, why its legs' genders aren't the usual two women and two men, or `null` if they
     * are (or the event isn't a mixed relay, or not all four legs are named yet).
     */
    fun mixedRelayProblem(legGenders: List<Gender>): String? {
        if (!isRelay || gender != EventGender.MIXED || legGenders.size != 4) return null
        val women = legGenders.count { it == Gender.FEMALE }
        return if (women == 2) null else "A mixed relay has two women and two men; this one has $women and ${4 - women}"
    }

    /**
     * Whether a swimmer of [age] fits this event's age group. In a Masters meet ([masters]) a relay's age
     * group is for the swimmers' summed age, so each swimmer only needs to be [MASTERS_MIN_AGE] or older.
     */
    fun ageFits(age: Int, masters: Boolean): Boolean = if (masters && isRelay) age >= MASTERS_MIN_AGE else age in ageGroup

    /**
     * For a Masters relay, why its swimmers' summed age is outside the event's age group, or `null` if it
     * isn't (or this isn't a relay, or not all four legs are named yet).
     */
    fun summedAgeProblem(legAges: List<Int>): String? {
        if (!isRelay || legAges.size != Swimmer.Relay.LEGS) return null
        val sum = legAges.sum()
        return if (sum in ageGroup) null else "the swimmers' ages add up to $sum, outside the ${ageGroup.label} age group"
    }

    val genderLabel: String
        get() = when (gender) {
            EventGender.MIXED -> "Mixed"
            EventGender.FEMALE -> if (ageGroup.isYouth) "Girls" else "Women"
            EventGender.MALE -> if (ageGroup.isYouth) "Boys" else "Men"
        }

    /** e.g. "Girls 11-12 100 Yard Freestyle" or "Women 400 Meter Medley Relay". */
    fun title(course: Course): String = buildString {
        append(genderLabel)
        if (!ageGroup.isOpen) append(' ').append(ageGroup.label)
        append(' ').append(distance).append(' ').append(course.unitLabel)
        append(' ').append(stroke.label(isRelay))
    }

    /** Same swim as [other] (gender, ages, distance, stroke, relay, round), whatever the number. */
    fun sameSwimAs(other: Event): Boolean =
        gender == other.gender && ageGroup == other.ageGroup && distance == other.distance &&
            stroke == other.stroke && isRelay == other.isRelay && round == other.round

    companion object {
        const val MAX_FINAL_HEATS = 3

        /** The most heats an event can circle-seed. */
        const val MAX_CIRCLE_HEATS = 9

        /** The largest [pointsFactor]: triple points. */
        const val MAX_POINTS_FACTOR = 3

        fun pointsFactorLabel(factor: Int): String = when (factor) {
            0 -> "Doesn't score"
            1 -> "Normal points"
            2 -> "Double points"
            else -> "Points ×$factor"
        }

        /** The youngest age for a Masters swimmer. */
        const val MASTERS_MIN_AGE = 18

        /** The usual Masters relay age groups, by summed age. */
        val MASTERS_RELAY_AGE_GROUPS: List<AgeGroup> = listOf(
            AgeGroup(72, 99), AgeGroup(100, 119), AgeGroup(120, 159), AgeGroup(160, 199), AgeGroup(200, 239),
            AgeGroup(240, 279), AgeGroup(280, 319), AgeGroup(320, 359), AgeGroup(360, null),
        )

        /** "A", "A and B", "A, B and C". */
        fun finalsLabel(finalHeats: Int): String = when (finalHeats) {
            1 -> "A final"
            2 -> "A and B finals"
            else -> "A, B and C finals"
        }

        /**
         * Why [distance] can't be swum in [course], or `null` if it can: it must be whole pool lengths
         * (per leg for relays), relays split into four legs, and an individual medley is at least 100.
         */
        fun distanceProblem(distance: Int, stroke: Stroke, isRelay: Boolean, course: Course): String? {
            val unit = if (course.isYards) "yards" else "m"
            return when {
                distance <= 0 -> "The distance must be more than 0"
                isRelay && distance % 4 != 0 -> "A relay distance must split into four equal legs"
                (if (isRelay) distance / 4 else distance) % course.poolLength != 0 ->
                    "${if (isRelay) "Each leg" else "The distance"} must be a whole number of ${course.poolLength} $unit lengths"
                !isRelay && stroke == Stroke.MEDLEY && distance < 100 -> "An individual medley is at least 100"
                else -> null
            }
        }
    }
}

/** One group of a combined event's results: placed and scored as if it were an event of its own. */
data class ResultGroup(val gender: EventGender, val ageGroup: AgeGroup) {
    fun includes(swimmerGender: Gender, age: Int): Boolean = gender.accepts(swimmerGender) && age in ageGroup

    /** "Girls 9-10", "Women 25-29", "Boys", "Mixed 11-12". */
    val label: String
        get() {
            val who = when (gender) {
                EventGender.MIXED -> "Mixed"
                EventGender.FEMALE -> if (ageGroup.isYouth) "Girls" else "Women"
                EventGender.MALE -> if (ageGroup.isYouth) "Boys" else "Men"
            }
            return if (ageGroup.isOpen) who else "$who ${ageGroup.label}"
        }
}
