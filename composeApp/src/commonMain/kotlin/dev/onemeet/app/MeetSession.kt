package dev.onemeet.app

import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.Schedule
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.seeding.Heat
import dev.onemeet.core.results.Result
import dev.onemeet.core.seeding.Seeder
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.AgeCalculator
import dev.onemeet.core.time.CourseConverter
import dev.onemeet.core.time.SwimTime
import dev.onemeet.core.validation.EntryProblem
import dev.onemeet.core.validation.EntryValidator
import kotlin.random.Random

/**
 * Read-only, indexed view of one meet's data, built from a [MeetSnapshot] loaded from the meet file.
 * Edits go through `MeetEditor`, which builds a fresh session after every change.
 */
class MeetSession(
    val meet: Meet,
    val teams: List<Team>,
    val athletes: List<Athlete>,
    val events: List<Event>,
    val entries: List<Entry>,
    sessions: List<Session> = emptyList(),
    /** Results of swims so far, one per entry. */
    val results: List<Result> = emptyList(),
    /** Records to beat. */
    val records: List<dev.onemeet.core.model.SwimRecord> = emptyList(),
    /** Time standards (cuts). */
    val standards: List<dev.onemeet.core.model.TimeStandard> = emptyList(),
    /** How swimmers' names are shown (a preference of this computer). */
    val nameFormat: dev.onemeet.core.model.NameFormat = dev.onemeet.core.model.NameFormat.LAST_FIRST,
    private val converter: CourseConverter = CourseConverter(),
) {
    constructor(snapshot: MeetSnapshot, nameFormat: dev.onemeet.core.model.NameFormat = dev.onemeet.core.model.NameFormat.LAST_FIRST) : this(
        snapshot.meet, snapshot.teams, snapshot.athletes, snapshot.events, snapshot.entries, snapshot.sessions, snapshot.results, snapshot.records, snapshot.standards, nameFormat,
    )

    /** An athlete's name as [nameFormat] says: "Adams, Ava" or "Ava Adams". */
    fun nameOf(athlete: Athlete): String = athlete.name(nameFormat)

    /** The time standards for an event in the meet's course, hardest first. */
    fun standardsFor(event: Event): List<dev.onemeet.core.model.TimeStandard> = dev.onemeet.core.model.Standards.forEvent(standards, event, meet.course)

    /** The standards a valid swim achieves, hardest first. */
    fun standardsAchievedBy(result: Result): List<dev.onemeet.core.model.TimeStandard> {
        if (!result.isValidSwim) return emptyList()
        val event = swumAs(result.entry) ?: return emptyList()
        return dev.onemeet.core.model.Standards.achievedBy(result.time!!, standardsFor(event))
    }

    /** The hardest standard a seed time already meets ("AAAA"), for heat sheets and psych sheets. */
    fun seedStandard(entry: Entry): dev.onemeet.core.model.TimeStandard? {
        val event = swumAs(entry) ?: return null
        val seed = effectiveSeed(entry) ?: return null
        return dev.onemeet.core.model.Standards.achievedBy(seed, standardsFor(event)).firstOrNull()
    }

    /** The records for an event in the meet's course, fastest first. */
    fun recordsFor(event: Event): List<dev.onemeet.core.model.SwimRecord> = dev.onemeet.core.model.Records.forEvent(records, event, meet.course)

    /** The records a result breaks: a valid, non-exhibition swim faster than the record. */
    fun recordsBrokenBy(result: Result): List<dev.onemeet.core.model.SwimRecord> {
        if (!result.isValidSwim || result.entry.exhibition) return emptyList()
        val event = swumAs(result.entry) ?: return emptyList()
        return dev.onemeet.core.model.Records.brokenBy(result.time!!, recordsFor(event))
    }

    /**
     * The event an entry is in, as far as records and standards go: in a combined event, the swimmer's
     * result group (a 9-10 girl in a mixed 9-12 event counts as Girls 9-10).
     */
    private fun swumAs(entry: Entry): Event? {
        val event = event(entry.eventId) ?: return null
        val group = resultGroupOf(event, entry) ?: return event
        return event.copy(gender = group.gender, ageGroup = group.ageGroup)
    }

    /** A record broken in this meet, and the fastest swim that broke it. */
    data class BrokenRecord(val record: dev.onemeet.core.model.SwimRecord, val result: Result)

    /** Every record broken so far, with the fastest swim that broke each. */
    fun brokenRecords(): List<BrokenRecord> = results.flatMap { r -> recordsBrokenBy(r).map { it to r } }
        .groupBy({ it.first }, { it.second }).map { (record, swims) -> BrokenRecord(record, swims.minBy { it.time!!.hundredths }) }
        .sortedWith(compareBy({ it.record.set }, { it.record.distance }))

    private val resultsByEntry = results.associateBy { it.entry.id }

    fun resultOf(entryId: EntryId): Result? = resultsByEntry[entryId]

    /** Results of the event's swims, in no particular order. */
    fun resultsFor(eventId: EventId): List<Result> = entriesFor(eventId).mapNotNull { resultsByEntry[it.id] }

    /**
     * The event's results with places (valid swims by time; ties share a place; exhibition and DQ etc. unplaced).
     * In a combined event places are within each result group, group after group (see [rankedGroups]).
     */
    fun ranked(eventId: EventId): List<dev.onemeet.core.results.RankedResult> {
        val event = event(eventId)
        if (event != null && event.isCombined) return rankedGroups(eventId).flatMap { it.ranked }
        // Several finals rank by final; a bonus heat (heat 1, exhibition swims) comes last, unplaced.
        if (event != null && event.round == dev.onemeet.core.model.Round.FINAL && (event.finalHeats > 1 || event.bonusHeat) && isSeeded(eventId)) {
            val perHeat = entriesFor(eventId).filter { it.isSeeded }.groupingBy { it.heat!! }.eachCount()
            return dev.onemeet.core.results.Ranker.rankByFinal(resultsFor(eventId), { it.entry.heat }, { perHeat[it] ?: 0 })
        }
        return dev.onemeet.core.results.Ranker.rank(resultsFor(eventId))
    }

    /**
     * Which result group of a combined event [entry] is placed in, or `null` (not combined, or in no group;
     * a relay until all four legs are named, see [Event.relayResultGroup]).
     */
    fun resultGroupOf(event: Event, entry: Entry): dev.onemeet.core.model.ResultGroup? {
        if (!event.isCombined) return null
        (entry.swimmer as? Swimmer.Relay)?.let { relay ->
            val legs = relay.legs.map { athlete(it) ?: return null }
            return event.relayResultGroup(legs.map { it.gender to ageOf(it) }, meet.masters)
        }
        val athlete = (entry.swimmer as? Swimmer.Individual)?.let { athlete(it.athleteId) } ?: return null
        val age = ageOf(athlete)
        return event.resultGroups.firstOrNull { it.includes(athlete.gender, age) }
    }

    /**
     * The event's results by result group: for a combined event one ranking per group that has results
     * (plus swimmers in no group, unplaced, last); otherwise one ranking with group `null`.
     */
    fun rankedGroups(eventId: EventId): List<dev.onemeet.core.results.GroupRanking> {
        val event = event(eventId) ?: return emptyList()
        if (!event.isCombined) return listOf(dev.onemeet.core.results.GroupRanking(null, ranked(eventId))).filter { it.ranked.isNotEmpty() }
        return dev.onemeet.core.results.Ranker.rankInGroups(resultsFor(eventId), event.resultGroups) { resultGroupOf(event, it.entry) }
    }

    /** What scores as one in [event]: the event, or each group of a combined event. */
    fun scoringUnits(event: Event): List<dev.onemeet.core.scoring.ScoringUnit> =
        if (!event.isCombined) listOf(dev.onemeet.core.scoring.ScoringUnit.of(event, ranked(event.id)))
        else rankedGroups(event.id).mapNotNull { g ->
            g.group?.let { dev.onemeet.core.scoring.ScoringUnit(it.gender, it.ageGroup, event.isRelay, event.pointsFactor, g.ranked) }
        }

    /** The finals of a prelims event (same number, round Finals), if they've been created. */
    fun finalsOf(prelims: Event): Event? =
        if (prelims.round != dev.onemeet.core.model.Round.PRELIM) null
        else events.firstOrNull { it.number == prelims.number && it.round == dev.onemeet.core.model.Round.FINAL }

    /** The swim-off of a prelims event (same number, round Swim-off), if there is one. */
    fun swimOffOf(prelims: Event): Event? =
        if (prelims.round != dev.onemeet.core.model.Round.PRELIM) null
        else events.firstOrNull { it.number == prelims.number && it.round == dev.onemeet.core.model.Round.SWIM_OFF }

    /** The semi-finals of a prelims event (same number, round Semi-Finals), if there are any. */
    fun semisOf(prelims: Event): Event? =
        if (prelims.round != dev.onemeet.core.model.Round.PRELIM) null
        else events.firstOrNull { it.number == prelims.number && it.round == dev.onemeet.core.model.Round.SEMI_FINAL }

    /** Where the finalists of [prelims] come from: its semi-finals if it has them, else the prelims. */
    fun finalsSource(prelims: Event): Event = semisOf(prelims) ?: prelims

    /** Who's tied for the last place in the finals of [prelims] (empty if nobody, or no finals yet). */
    fun finalsBubbleTie(prelims: Event): List<Entry> {
        val finals = finalsOf(prelims) ?: return emptyList()
        val spots = poolFor(finals).usableLanes.size * finals.finalHeats
        return dev.onemeet.core.seeding.FinalsSelector.select(ranked(finalsSource(prelims).id), spots).swimOffRequired.map { it.result.entry }
    }

    /** "A final", "B final"… for a finals event with several final heats, else "Heat 2 of 3". */
    fun heatLabel(event: Event, heat: Int, heatCount: Int): String {
        if (!hasBonusHeat(event)) return heatLabel(event, heat, heatCount, 0)
        return if (heat == 1) "Bonus heat" else heatLabel(event, heat - 1, heatCount - 1, 1)
    }

    /** Whether [event]'s finals are seeded with a bonus heat (heat 1, of exhibition swims). */
    fun hasBonusHeat(event: Event): Boolean =
        event.round == dev.onemeet.core.model.Round.FINAL && event.bonusHeat && entriesFor(event.id).any { it.heat == 1 && it.exhibition }

    private fun heatLabel(event: Event, heat: Int, heatCount: Int, bonus: Int): String = when {
        event.round == dev.onemeet.core.model.Round.FINAL && heatCount == 1 && bonus > 0 -> "Final"
        event.round == dev.onemeet.core.model.Round.FINAL && event.finalHeats > 1 && heatCount <= event.finalHeats -> "${'A' + (heatCount - heat)} final"
        event.round == dev.onemeet.core.model.Round.SEMI_FINAL && heatCount > 1 -> "Semi-final $heat of $heatCount"
        else -> "Heat $heat of $heatCount"
    }

    /** Team standings under the meet's scoring (empty if it has none), for all events or those [filter] picks. */
    fun teamStandings(filter: dev.onemeet.core.scoring.ScoreFilter = dev.onemeet.core.scoring.ScoreFilter()): List<dev.onemeet.core.scoring.TeamStanding> {
        val rules = meet.scoring.rules ?: return emptyList()
        return dev.onemeet.core.scoring.TeamScores.standings(scoringEvents.flatMap(::scoringUnits), rules, teams.map { it.id }, filter)
    }

    /**
     * Head-to-head scores (dual, tri and quad meets): every pair of the teams with entries, in team-code order,
     * scored as a dual meet of its own under the meet's scoring (empty if it has none, or fewer than two teams).
     */
    fun headToHead(filter: dev.onemeet.core.scoring.ScoreFilter = dev.onemeet.core.scoring.ScoreFilter()): List<dev.onemeet.core.scoring.DualScore> {
        val rules = meet.scoring.rules ?: return emptyList()
        return dev.onemeet.core.scoring.HeadToHead.scores(scoringEvents.flatMap(::scoringUnits), rules, dualTeams, filter)
    }

    /** The teams in head-to-head scores: those with entries, by code. */
    val dualTeams: List<dev.onemeet.core.model.TeamId> by lazy {
        val entered = entries.map { it.teamId }.toSet()
        teams.filter { it.id in entered }.sortedBy { it.code }.map { it.id }
    }

    /**
     * The events that score. Where an event has finals, the finals score, not the prelims: only the last
     * round scores (not prelims or semi-finals with finals), and never swim-offs.
     */
    private val scoringEvents: List<Event> by lazy {
        val hasFinals = events.filter { it.round == dev.onemeet.core.model.Round.FINAL }.map { it.number }.toSet()
        events.filter { e ->
            e.round != dev.onemeet.core.model.Round.SWIM_OFF &&
                !((e.round == dev.onemeet.core.model.Round.PRELIM || e.round == dev.onemeet.core.model.Round.SEMI_FINAL) && e.number in hasFinals)
        }
    }

    /**
     * High-point awards under the meet's scoring (empty if it has none): swimmers' points by gender and age
     * group (the meet's high-point options say whether relays count and which groups), ranked with ties
     * broken by first places, then seconds…
     */
    fun highPoint(): List<Pair<dev.onemeet.core.scoring.HighPointCategory, List<dev.onemeet.core.scoring.HighPointStanding>>> {
        val rules = meet.scoring.rules ?: return emptyList()
        return dev.onemeet.core.scoring.HighPoint.standings(scoringEvents.flatMap(::scoringUnits), rules, meet.highPointRelays, meet.highPointAgeGroups) { id ->
            athlete(id)?.let { it.gender to ageOf(it) }
        }
    }

    /** Points each scored swim earned, by entry, under the meet's scoring. */
    fun pointsOf(eventId: EventId): Map<EntryId, Double> {
        val rules = meet.scoring.rules ?: return emptyMap()
        val event = event(eventId) ?: return emptyMap()
        return scoringUnits(event).flatMap { u -> dev.onemeet.core.scoring.Scorer.scoreEvent(u.ranked, u.isRelay, rules) }
            .associate { it.ranked.result.entry.id to it.points * event.pointsFactor }
    }

    /** One swim of an athlete in a meet: an individual entry or a relay they're named on. */
    data class Swim(val event: Event, val entry: Entry, val result: Result?, val place: Int?, val points: Double, val relayRole: String?)

    /** Every event in swimming order: by session, else by number. */
    val eventsInOrder: List<Event> by lazy {
        if (sessions.isEmpty()) events.sortedWith(compareBy({ it.number }, { it.round }))
        else sessions.flatMap { schedule.eventsOf(it) } + schedule.unscheduled
    }

    /**
     * The entry grid's events for [athlete], in swimming order: first-round individual events whose gender
     * and age fit them ([all]: every first-round individual event), plus any they're already entered in.
     */
    fun gridEvents(athlete: Athlete, all: Boolean = false): List<Event> {
        val entered = individualEntriesOf(athlete.id).map { it.eventId }.toSet()
        return eventsInOrder.filter { e ->
            !e.isRelay && (e.round == dev.onemeet.core.model.Round.TIMED_FINAL || e.round == dev.onemeet.core.model.Round.PRELIM) &&
                (e.id in entered || all || isEligible(athlete, e))
        }
    }

    /**
     * Warnings for one row of the entry grid: [athleteId] in [eventId] with [seedTime], counting the
     * athlete's other events as the grid has them ([otherEvents]) for the entry limits.
     */
    fun gridWarnings(athleteId: AthleteId, eventId: EventId, seedTime: SwimTime?, otherEvents: List<EventId>): List<String> {
        val athlete = athlete(athleteId) ?: return emptyList()
        val event = event(eventId) ?: return emptyList()
        val course = individualEntriesOf(athleteId).firstOrNull { it.eventId == eventId }?.takeIf { it.seedTime == seedTime }?.seedCourse
        return EntryValidator(meet, converter)
            .validate(athlete, event, seedTime, course ?: meet.course, otherEvents.mapNotNull(::event), schedule, relayEventsOf(athleteId))
            .filterNot { it is EntryProblem.AlreadyEntered || it is EntryProblem.RelayEventForIndividual }
            .map { it.describe(athlete) }
    }

    /** Every event the athlete is in (individually or on a relay), in swimming order, with results so far. */
    fun swimsOf(athleteId: AthleteId): List<Swim> {
        val order = eventsInOrder
        val mine = individualEntriesOf(athleteId) + relayEntriesWith(athleteId)
        return order.flatMap { event -> mine.filter { it.eventId == event.id } .map { event to it } }.map { (event, entry) ->
            val ranked = ranked(event.id).firstOrNull { it.result.entry.id == entry.id }
            val role = (entry.swimmer as? Swimmer.Relay)?.let { r ->
                r.legs.indexOf(athleteId).takeIf { it >= 0 }?.let { "Leg ${it + 1}" } ?: "Alternate"
            }
            Swim(event, entry, resultOf(entry.id), ranked?.place, pointsOf(event.id)[entry.id] ?: 0.0, role)
        }
    }

    /**
     * What a swim achieved, in words: the time dropped from the seed time ("−1.23 from seed", in the
     * meet's course), the hardest standard achieved, and records broken.
     */
    fun achievements(swim: Swim): List<String> {
        val result = swim.result?.takeIf { it.isValidSwim } ?: return emptyList()
        val time = result.time!!
        val drop = effectiveSeed(swim.entry)?.let { seed ->
            val diff = seed.hundredths - time.hundredths
            when {
                diff > 0 -> "−${dev.onemeet.core.time.SwimTime(diff).format()} from seed"
                diff < 0 -> "+${dev.onemeet.core.time.SwimTime(-diff).format()} on seed"
                else -> "same as seed"
            }
        }
        return listOfNotNull(drop, standardsAchievedBy(result).firstOrNull()?.let { "Achieved ${it.set}" }) +
            recordsBrokenBy(result).map { "New ${it.set} record" }
    }

    /** How many of an athlete's individual swims achieved each standard (the hardest one per swim), hardest first. */
    fun standardsAchieved(athleteId: AthleteId): List<Pair<String, Int>> = swimsOf(athleteId).filter { it.relayRole == null }
        .mapNotNull { s -> s.result?.let(::standardsAchievedBy)?.firstOrNull() }
        .groupBy { it.set }.entries.sortedBy { e -> e.value.minOf { it.time.hundredths } }.map { it.key to it.value.size }

    /** Whether the event's heats are stored (seeded); until then heat sheets are a preview. */
    fun isSeeded(eventId: EventId): Boolean = entriesFor(eventId).any { it.isSeeded }

    /** The heats as they'll be swum: the stored ones once the event is seeded, else a preview seeded with [method]. */
    fun heats(eventId: EventId, method: SeedingMethod = SeedingMethod.Standard): List<Heat> =
        if (isSeeded(eventId)) Heat.of(entriesFor(eventId)) else seed(eventId, method)

    /** Entries of a seeded event that aren't in a heat (added after seeding). */
    fun notInAHeat(eventId: EventId): List<Entry> =
        if (!isSeeded(eventId)) emptyList() else entriesFor(eventId).filter { !it.isSeeded && !isScratched(it.id) && !missingCheckIn(it) }

    /**
     * A rough timeline of a session: each event's start (seconds after the session starts) and length,
     * from its heats (stored, or a preview) and seed times in the meet's course.
     */
    fun timeline(session: dev.onemeet.core.model.Session): dev.onemeet.core.model.SessionTimeline =
        dev.onemeet.core.model.Timeline.estimate(
            schedule.eventsOf(session).map { event ->
                Triple(event.id, event.distance, heats(event.id).map { heat -> heat.lanes.map { effectiveSeed(it.entry) } })
            },
        )

    /** Sessions and the events in each. */
    val schedule = Schedule(sessions, events)

    /** Sessions in the order they're swum. */
    val sessions: List<Session> get() = schedule.sessions

    fun session(id: SessionId): Session? = sessions.firstOrNull { it.id == id }

    private val teamsById = teams.associateBy { it.id }
    private val athletesById = athletes.associateBy { it.id }
    private val eventsById = events.associateBy { it.id }
    private val entriesByEvent = entries.groupBy { it.eventId }

    fun team(id: TeamId): Team? = teamsById[id]
    fun athlete(id: AthleteId): Athlete? = athletesById[id]
    fun event(id: EventId): Event? = eventsById[id]

    /** The athlete's individual entries. */
    fun individualEntriesOf(id: AthleteId): List<Entry> =
        entries.filter { (it.swimmer as? Swimmer.Individual)?.athleteId == id }

    /** Relay entries the athlete swims a leg of or is an alternate on. */
    fun relayEntriesWith(id: AthleteId): List<Entry> =
        entries.filter { (it.swimmer as? Swimmer.Relay)?.swimmers?.contains(id) == true }

    /**
     * Swimmers who can be named on a relay of [teamId] in [event]: the team's athletes not already on
     * another relay of the event (the relay being edited, [editing], doesn't count), sorted by name.
     */
    fun relayCandidates(event: Event, teamId: TeamId, editing: EntryId? = null): List<Athlete> {
        val taken = entriesFor(event.id).filter { it.id != editing }.flatMap { (it.swimmer as? Swimmer.Relay)?.swimmers.orEmpty() }.toSet()
        return athletesOf(teamId).filter { it.id !in taken }.sortedBy { it.sortName }
    }

    /**
     * Whether the athlete's gender and age fit a relay event (the event's age group applies to each
     * swimmer, except in Masters meets, where it's for the summed age).
     */
    fun fitsRelay(athlete: Athlete, event: Event): Boolean = event.gender.accepts(athlete.gender) && event.ageFits(ageOf(athlete), meet.masters)

    /**
     * Warnings about a relay's swimmers: age or gender outside the event, or a leg swimmer over the meet's
     * relay limit. The referee may allow them. [editing] is the relay entry being edited, if any.
     */
    fun relayWarnings(event: Event, relay: Swimmer.Relay, editing: EntryId? = null): List<String> {
        val fit = relay.swimmers.mapNotNull(::athlete).mapNotNull { a ->
            when {
                !event.gender.accepts(a.gender) -> "${a.displayName} doesn't match this event's gender"
                !event.ageFits(ageOf(a), meet.masters) -> if (meet.masters) "${a.displayName} is ${ageOf(a)}, under the Masters minimum of ${Event.MASTERS_MIN_AGE}"
                    else "${a.displayName} is ${ageOf(a)}, outside the ${event.ageGroup.label} age group"
                else -> null
            }
        }
        val summed = if (!meet.masters) emptyList() else listOfNotNull(
            event.summedAgeProblem(relay.legs.mapNotNull(::athlete).map(::ageOf))?.replaceFirstChar { it.uppercase() },
        )
        val mixed = listOfNotNull(event.mixedRelayProblem(relay.legs.mapNotNull { athlete(it)?.gender })) + summed
        val overLimit = meet.maxRelaysPerAthlete?.let { limit ->
            relay.legs.mapNotNull(::athlete).mapNotNull { a ->
                val others = entries.count { it.id != editing && (it.swimmer as? Swimmer.Relay)?.legs?.contains(a.id) == true }
                if (others >= limit) "${a.displayName} already swims the maximum of $limit relays" else null
            }
        }.orEmpty()
        val overTotal = meet.maxEventsPerAthlete?.let { limit ->
            relay.legs.mapNotNull(::athlete).mapNotNull { a ->
                if (dev.onemeet.core.validation.Limits.eventsInAll(eventsSwumBy(a.id, ignoring = editing), except = event) >= limit) {
                    "${a.displayName} already swims the maximum of $limit events (individual and relay)"
                } else {
                    null
                }
            }
        }.orEmpty()
        return fit + mixed + overLimit + overTotal
    }

    /** Events [id] swims: individually, or a leg of a relay. [ignoring] is an entry being edited. */
    private fun eventsSwumBy(id: AthleteId, ignoring: EntryId? = null): List<Event> =
        entries.filter { e ->
            e.id != ignoring && when (val s = e.swimmer) {
                is Swimmer.Individual -> s.athleteId == id
                is Swimmer.Relay -> id in s.legs
            }
        }.mapNotNull { event(it.eventId) }

    /** Relay events [id] swims a leg of. */
    private fun relayEventsOf(id: AthleteId): List<Event> =
        entries.filter { (it.swimmer as? Swimmer.Relay)?.legs?.contains(id) == true }.mapNotNull { event(it.eventId) }

    /** "Adams, Chen, Diaz, Evans" with alternates in brackets, or `null` if none are named. */
    fun relaySwimmers(relay: Swimmer.Relay): String? {
        if (relay.swimmers.isEmpty()) return null
        fun name(id: AthleteId) = athlete(id)?.let(::nameOf) ?: id.value
        val legs = relay.legs.mapIndexed { i, id -> "${i + 1}) ${name(id)}" }.joinToString("  ")
        val alternates = relay.alternates.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Alternates: ") { name(it) }
        return listOf(legs, alternates).filter { !it.isNullOrEmpty() }.joinToString("   ")
    }

    /** Whether the athlete's gender and age (on the age-up date) fit the event. */
    fun isEligible(athlete: Athlete, event: Event): Boolean =
        !event.isRelay && event.gender.accepts(athlete.gender) && ageOf(athlete) in event.ageGroup

    /**
     * Athletes who can be added to an individual event, sorted by name: not already entered (except in
     * [editing]), and eligible unless [includeIneligible] is set.
     */
    fun entryCandidates(event: Event, includeIneligible: Boolean = false, editing: EntryId? = null): List<Athlete> {
        val entered = entriesFor(event.id).filter { it.id != editing }.mapNotNull { (it.swimmer as? Swimmer.Individual)?.athleteId }.toSet()
        return athletes.filter { it.id !in entered && (includeIneligible || isEligible(it, event)) }.sortedBy { it.sortName }
    }

    /** The first relay letter (A, B, …) the team hasn't used in the event yet. */
    fun nextRelayLetter(eventId: EventId, teamId: TeamId): Char {
        val used = entriesFor(eventId).mapNotNull { (it.swimmer as? Swimmer.Relay)?.takeIf { r -> r.teamId == teamId }?.letter }.toSet()
        return ('A'..'Z').firstOrNull { it !in used } ?: 'A'
    }

    /**
     * Eligibility warnings for entering [athleteId] in [eventId] (age, gender, entry limit, qualifying time).
     * They are warnings, not errors: the meet referee may allow an exception. [ignoring] is the entry being edited.
     */
    fun entryWarnings(athleteId: AthleteId, eventId: EventId, seedTime: SwimTime?, seedCourse: Course?, ignoring: EntryId? = null): List<String> {
        val athlete = athlete(athleteId) ?: return emptyList()
        val event = event(eventId) ?: return emptyList()
        val current = individualEntriesOf(athleteId).filter { it.id != ignoring }.mapNotNull { event(it.eventId) }
        return EntryValidator(meet, converter)
            .validate(athlete, event, seedTime, seedCourse ?: meet.course, current, schedule, relayEventsOf(athleteId))
            .filterNot { it is EntryProblem.AlreadyEntered || it is EntryProblem.RelayEventForIndividual }
            .map { it.describe(athlete) }
    }

    private fun EntryProblem.describe(athlete: Athlete): String = when (this) {
        is EntryProblem.AgeNotEligible -> "${athlete.displayName} is $age, outside the ${ageGroup.label} age group"
        is EntryProblem.GenderNotEligible -> "${athlete.displayName} doesn't match this event's gender"
        is EntryProblem.IndividualEntryLimitExceeded -> "${athlete.displayName} already has the maximum of $limit individual events"
        is EntryProblem.TotalEntryLimitExceeded -> "${athlete.displayName} already swims the maximum of $limit events (individual and relay)"
        is EntryProblem.DailyEntryLimitExceeded -> "${athlete.displayName} already has the maximum of $limit individual events on $day"
        is EntryProblem.SessionEntryLimitExceeded -> "${athlete.displayName} already has the maximum of $limit individual events in $session"
        is EntryProblem.NoQualifyingTime -> "This event has a qualifying time of ${qualifyingTime.format()} and the entry has no time"
        is EntryProblem.SlowerThanQualifyingTime -> "The seed time (${seedTime.format()} in ${meet.course.name}) is slower than the qualifying time of ${qualifyingTime.format()}"
        is EntryProblem.NotSlowerThanCutoff -> "The seed time (${seedTime.format()} in ${meet.course.name}) isn't slower than the event's cut-off of ${cutoffTime.format()}"
        is EntryProblem.AlreadyEntered -> "${athlete.displayName} is already entered in event $eventNumber"
        is EntryProblem.RelayEventForIndividual -> "Event $eventNumber is a relay"
    }
    fun entriesFor(eventId: EventId): List<Entry> = entriesByEvent[eventId].orEmpty()
    fun ageOf(athlete: Athlete): Int = AgeCalculator.ageOn(athlete.birthDate, meet.ageUpDate)
    fun athletesOf(teamId: TeamId): List<Athlete> = athletes.filter { it.teamId == teamId }

    fun swimmerName(swimmer: Swimmer): String = when (swimmer) {
        is Swimmer.Individual -> athlete(swimmer.athleteId)?.let(::nameOf) ?: swimmer.athleteId.value
        is Swimmer.Relay -> "${team(swimmer.teamId)?.name ?: swimmer.teamId.value} '${swimmer.letter}'"
    }

    /** Seed time converted into the meet's course, so mixed-course entries seed fairly. */
    fun effectiveSeed(entry: Entry): SwimTime? {
        val seed = entry.seedTime ?: return null
        val from = entry.seedCourse ?: return seed
        val event = eventsById.getValue(entry.eventId)
        val distance = converter.equivalentDistance(event.distance, meet.course, from)
        return converter.convert(seed, distance, event.stroke, from, meet.course)
    }

    /** Seeds the event's entries (scratched ones are left out). Deterministic per event. */
    fun seed(eventId: EventId, method: SeedingMethod, random: Random = Random(eventId.hashCode())): List<Heat> {
        // Finals keep the A final full: no borrowing to top up the first heat.
        val event = event(eventId)
        val minimumFirstHeat = if (event?.round == dev.onemeet.core.model.Round.FINAL) 0 else 3
        // The event's own seeding rules apply to first rounds; finals, semis and swim-offs have theirs.
        val firstRound = event?.round == dev.onemeet.core.model.Round.TIMED_FINAL || event?.round == dev.onemeet.core.model.Round.PRELIM
        val options = if (event == null || !firstRound) dev.onemeet.core.seeding.SeedingOptions()
            else dev.onemeet.core.seeding.SeedingOptions(event.fastestHeatFirst, event.exhibitionsInSlowHeats)
        val circle = event?.circleHeats.takeIf { firstRound }
        val eventMethod = when {
            circle == null -> method
            circle == 0 -> SeedingMethod.Standard
            else -> SeedingMethod.Circle(circle)
        }
        val entries = entriesFor(eventId).filter { !isScratched(it.id) && !missingCheckIn(it) }
        val seeder = Seeder(poolFor(event), minimumFirstHeat, random)
        val teamLanes = teams.filter { it.lanes.isNotEmpty() }.associate { it.id to it.lanes }
        return if (event != null && firstRound && teamLanes.isNotEmpty()) {
            seeder.seedByTeam(entries, teamLanes, options, ::effectiveSeed)
        } else if (event != null && firstRound && !event.isRelay && event.seedAgeGroups.isNotEmpty()) {
            seeder.seedInGroups(byAgeGroup(entries, event.seedAgeGroups), eventMethod, options, ::effectiveSeed)
        } else {
            seeder.seed(entries, eventMethod, options, ::effectiveSeed)
        }
    }

    /** The lanes [event] is seeded into: the pool's, less the event's own exclusions (and every other one). */
    fun poolFor(event: Event?): dev.onemeet.core.model.PoolConfig =
        if (event == null) meet.pool else meet.pool.forEvent(event.excludedLanes, event.alternateLanes)

    /** [entries] split by the swimmer's age into [groups] (first that fits), then those in none. */
    fun byAgeGroup(entries: List<Entry>, groups: List<dev.onemeet.core.model.AgeGroup>): List<List<Entry>> {
        val groupOf = entries.associateWith { entry ->
            val age = (entry.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.let { athlete(it.athleteId) }?.let(::ageOf)
            groups.indexOfFirst { age != null && age in it }.takeIf { it >= 0 } ?: groups.size
        }
        return (0..groups.size).map { i -> entries.filter { groupOf[it] == i } }
    }

    /** An entry of an event with positive check-in that hasn't checked in (it isn't seeded). */
    fun missingCheckIn(entry: Entry): Boolean = event(entry.eventId)?.checkInRequired == true && !entry.checkedIn

    /** Entries of the event still to check in (empty if it doesn't use check-in). */
    fun notCheckedIn(eventId: EventId): List<Entry> = entriesFor(eventId).filter { missingCheckIn(it) && !isScratched(it.id) }

    /** Scratched: withdrawn from the event (an SCR result), before or after seeding. */
    fun isScratched(entryId: EntryId): Boolean = resultOf(entryId)?.status == dev.onemeet.core.results.ResultStatus.SCRATCHED

    /** Whether the event has been (partly) swum: any result other than a scratch. Its heats are then fixed. */
    fun hasSwum(eventId: EventId): Boolean = resultsFor(eventId).any { it.status != dev.onemeet.core.results.ResultStatus.SCRATCHED }

    /** Case-insensitive search on name, team code and team name. */
    fun searchAthletes(query: String): List<Athlete> {
        val q = query.trim()
        val sorted = athletes.sortedBy { it.sortName }
        if (q.isEmpty()) return sorted
        return sorted.filter { a ->
            val team = team(a.teamId)
            listOfNotNull(a.firstName, a.lastName, a.preferredName, team?.code, team?.name).any { it.contains(q, ignoreCase = true) }
        }
    }
}
