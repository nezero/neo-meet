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
) {
    init {
        require(name.isNotBlank()) { "Meet name must not be blank" }
        require(endDate >= startDate) { "Meet cannot end before it starts" }
        require(maxIndividualEntriesPerAthlete == null || maxIndividualEntriesPerAthlete > 0)
    }
}
