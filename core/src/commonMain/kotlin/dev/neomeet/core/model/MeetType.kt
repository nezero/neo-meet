package dev.neomeet.core.model

import dev.neomeet.core.scoring.ScoringPreset

/**
 * The kind of meet, which sets typical rules when it's chosen: Masters relay ages, the age-up date, team
 * scoring and entry limits. They are starting points (every meet's own rules can differ) and stay editable.
 *
 * @property masters relay age groups by summed age, ages on December 31.
 * @property scoring team scoring, or `null` to leave it as it is.
 * @property maxIndividual individual events per athlete for the meet; `null` = no limit.
 * @property maxPerDay individual events per athlete per day; `null` = no limit.
 * @property maxRelays relays per athlete; `null` = no limit.
 * @property maxEvents events in all (individual and relays) per athlete; `null` = no limit.
 */
enum class MeetType(
    val label: String,
    val masters: Boolean = false,
    val scoring: ScoringPreset? = null,
    val maxIndividual: Int? = null,
    val maxPerDay: Int? = null,
    val maxRelays: Int? = null,
    val maxEvents: Int? = null,
) {
    /** Choosing it changes nothing. */
    OTHER("Other"),

    /** USA Swimming age-group meet: commonly three individual events a day. */
    AGE_GROUP("Age group", scoring = ScoringPreset.CHAMPIONSHIP_16, maxPerDay = 3),

    /** Senior or open meet. */
    SENIOR("Senior / open", scoring = ScoringPreset.CHAMPIONSHIP_16),

    /** NFHS high-school meet: dual-meet scoring, two individual events (four events in all). */
    HIGH_SCHOOL("High school", scoring = ScoringPreset.DUAL_MEET, maxIndividual = 2, maxEvents = 4),

    /** College (NCAA) meet: championship scoring (20-17-16…). */
    COLLEGE("College", scoring = ScoringPreset.CHAMPIONSHIP_16),

    /** Masters meet: relay age groups by summed age, ages on December 31. */
    MASTERS("Masters", masters = true),
    ;

    companion object {
        /** The stored [name], or [OTHER] (a Masters meet from before meet types counts as [MASTERS]). */
        fun of(name: String?, masters: Boolean): MeetType = entries.firstOrNull { it.name == name } ?: if (masters) MASTERS else OTHER
    }
}
