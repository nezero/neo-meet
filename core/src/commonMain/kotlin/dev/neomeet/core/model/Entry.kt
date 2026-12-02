package dev.neomeet.core.model

import dev.neomeet.core.time.SwimTime

/** Who is swimming an entry: one athlete, or a team relay. */
sealed interface Swimmer {
    val teamId: TeamId

    data class Individual(val athleteId: AthleteId, override val teamId: TeamId) : Swimmer

    data class Relay(
        override val teamId: TeamId,
        /** Relay designation within the team: A, B, C… */
        val letter: Char = 'A',
        /** Leg order. May be empty (or partly filled) until the coach declares the swimmers. */
        val legs: List<AthleteId> = emptyList(),
        /** Swimmers who can replace a leg, in order of preference. */
        val alternates: List<AthleteId> = emptyList(),
    ) : Swimmer {
        init {
            require(letter.isLetter()) { "Relay letter must be a letter" }
            require(legs.size <= LEGS) { "A relay has at most four legs" }
            require(alternates.size <= MAX_ALTERNATES) { "A relay has at most $MAX_ALTERNATES alternates" }
            require(legs.toSet().size == legs.size) { "An athlete cannot swim two legs of a relay" }
            require((legs + alternates).toSet().size == legs.size + alternates.size) { "An athlete can't be both a leg and an alternate, or listed twice" }
        }

        /** Everyone named on the relay: legs, then alternates. */
        val swimmers: List<AthleteId> get() = legs + alternates

        /** This relay without [athlete] (as a leg or an alternate). */
        fun without(athlete: AthleteId) = copy(legs = legs - athlete, alternates = alternates - athlete)

        companion object {
            const val LEGS = 4
            const val MAX_ALTERNATES = 4
        }
    }
}

data class Entry(
    val id: EntryId,
    val eventId: EventId,
    val swimmer: Swimmer,
    /** `null` means No Time (NT). */
    val seedTime: SwimTime? = null,
    /** Course the seed time was achieved in; `null` means the meet's course. */
    val seedCourse: Course? = null,
    /** Exhibition swims are seeded and timed but neither placed nor scored. */
    val exhibition: Boolean = false,
) {
    val teamId: TeamId get() = swimmer.teamId
}
