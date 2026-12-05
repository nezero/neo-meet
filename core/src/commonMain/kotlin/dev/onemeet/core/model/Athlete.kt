package dev.onemeet.core.model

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

    /** The name in lists, heat sheets and results, as [format] says. */
    fun name(format: NameFormat): String = when (format) {
        NameFormat.LAST_FIRST -> sortName
        NameFormat.FIRST_LAST -> displayName
    }
}

/** How swimmers' names are shown in lists, heat sheets and results. */
enum class NameFormat(val label: String) {
    LAST_FIRST("Last, First"),
    FIRST_LAST("First Last"),
}
