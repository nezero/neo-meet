package dev.neomeet.core.model

import kotlinx.datetime.LocalDate

data class Athlete(
    val id: AthleteId,
    val firstName: String,
    val lastName: String,
    val gender: Gender,
    val birthDate: LocalDate,
    val teamId: TeamId,
    val preferredName: String? = null,
    /** Governing-body registration number, e.g. a USA Swimming member id. */
    val registrationId: String? = null,
) {
    init {
        require(firstName.isNotBlank()) { "First name must not be blank" }
        require(lastName.isNotBlank()) { "Last name must not be blank" }
    }

    /** "Last, First" — the conventional heat sheet / results format. */
    val sortName: String get() = "$lastName, ${preferredName ?: firstName}"

    val displayName: String get() = "${preferredName ?: firstName} $lastName"
}
