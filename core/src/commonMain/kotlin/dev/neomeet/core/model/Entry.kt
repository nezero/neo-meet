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
        /** Leg order. May be empty until the coach declares the swimmers. */
        val legs: List<AthleteId> = emptyList(),
    ) : Swimmer {
        init {
            require(letter.isLetter()) { "Relay letter must be a letter" }
            require(legs.size <= 4) { "A relay has at most four legs" }
            require(legs.toSet().size == legs.size) { "An athlete cannot swim two legs of a relay" }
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
