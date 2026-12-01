package dev.neomeet.core.model

/** A club or school. [code] is the short team abbreviation printed on heat sheets. */
data class Team(
    val id: TeamId,
    val code: String,
    val name: String,
    /** Local Swimming Committee / region, e.g. "PC". */
    val lsc: String? = null,
) {
    init {
        require(code.isNotBlank()) { "Team code must not be blank" }
        require(name.isNotBlank()) { "Team name must not be blank" }
    }
}
