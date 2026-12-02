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
) {
    init {
        require(maxIndividualEntriesPerDay == null || maxIndividualEntriesPerDay > 0)
        require(maxRelaysPerAthlete == null || maxRelaysPerAthlete > 0)
        require(name.isNotBlank()) { "Meet name must not be blank" }
        require(endDate >= startDate) { "Meet cannot end before it starts" }
        require(maxIndividualEntriesPerAthlete == null || maxIndividualEntriesPerAthlete > 0)
    }
}
