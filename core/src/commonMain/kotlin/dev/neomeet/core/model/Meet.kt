package dev.neomeet.core.model

import kotlinx.datetime.LocalDate

data class Meet(
    val name: String,
    val startDate: LocalDate,
    val endDate: LocalDate = startDate,
    val course: Course,
    val pool: PoolConfig,
    /** Date on which athletes' competition ages are computed. Usually the first day of the meet. */
    val ageUpDate: LocalDate = startDate,
    /** Maximum individual events per athlete for the whole meet, if limited. */
    val maxIndividualEntriesPerAthlete: Int? = null,
    /** Maximum individual events per athlete on any one day (events in sessions only), if limited. */
    val maxIndividualEntriesPerDay: Int? = null,
    /** Maximum relays an athlete swims a leg of, for the whole meet, if limited. */
    val maxRelaysPerAthlete: Int? = null,
    /**
     * Maximum events per athlete in all, individual events and relays they swim a leg of (high school:
     * four), if limited. Rounds of one event (prelims and finals) count once.
     */
    val maxEventsPerAthlete: Int? = null,
    /** How team scores are counted. */
    val scoring: dev.neomeet.core.scoring.ScoringPreset = dev.neomeet.core.scoring.ScoringPreset.DEFAULT,
    /** Entry fees, for team invoices. */
    val fees: Fees = Fees(),
    /**
     * A Masters meet: a relay event's age group is the sum of its four swimmers' ages (72-99, 100-119…),
     * and each relay swimmer must be at least [Event.MASTERS_MIN_AGE]. Masters ages are usually taken on
     * December 31 ([ageUpDate]).
     */
    val masters: Boolean = false,
    /** The last day entries are accepted at the normal fee; later ones are marked late. `null` = none. */
    val entryDeadline: kotlinx.datetime.LocalDate? = null,
    /** The kind of meet, whose typical rules were offered when it was chosen. */
    val type: MeetType = if (masters) MeetType.MASTERS else MeetType.OTHER,
    /** High-point awards: whether and how relay points count. */
    val highPointRelays: dev.neomeet.core.scoring.HighPointRelays = dev.neomeet.core.scoring.HighPointRelays.NONE,
    /** High-point awards: the age groups awarded (girls and boys in each); empty = those of the events. */
    val highPointAgeGroups: List<AgeGroup> = emptyList(),
) {
    /** Whether an entry made on [day] is late. */
    fun isLate(day: kotlinx.datetime.LocalDate): Boolean = entryDeadline != null && day > entryDeadline

    init {
        require(maxIndividualEntriesPerDay == null || maxIndividualEntriesPerDay > 0)
        require(maxRelaysPerAthlete == null || maxRelaysPerAthlete > 0)
        require(maxEventsPerAthlete == null || maxEventsPerAthlete > 0)
        require(name.isNotBlank()) { "Meet name must not be blank" }
        require(endDate >= startDate) { "Meet cannot end before it starts" }
        require(maxIndividualEntriesPerAthlete == null || maxIndividualEntriesPerAthlete > 0)
    }
}
