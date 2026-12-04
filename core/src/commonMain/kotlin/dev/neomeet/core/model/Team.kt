package dev.neomeet.core.model

/** A club or school. [code] is the short team abbreviation printed on heat sheets. */
data class Team(
    val id: TeamId,
    val code: String,
    val name: String,
    /** Local Swimming Committee / region, e.g. "PC". */
    val lsc: String? = null,
    /** Who to contact about the team's entries and invoice: usually the head coach. */
    val coach: String? = null,
    val email: String? = null,
    val phone: String? = null,
    /**
     * Dual-meet lanes: the lanes the team's swimmers are seeded into, whatever the other teams' times
     * (high school dual meets). Empty = seeded by time with everyone else. See `Seeder.seedByTeam`.
     */
    val lanes: List<Int> = emptyList(),
) {
    /** "Coach: Sam Lee · sam@aq.org · 555-0100", or `null` without contact details. */
    val contactLine: String?
        get() = listOfNotNull(coach?.let { "Coach: $it" }, email, phone).takeIf { it.isNotEmpty() }?.joinToString(" · ")

    init {
        require(code.isNotBlank()) { "Team code must not be blank" }
        require(name.isNotBlank()) { "Team name must not be blank" }
    }
}
