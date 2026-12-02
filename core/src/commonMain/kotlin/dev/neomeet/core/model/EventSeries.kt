package dev.neomeet.core.model

/** In which order a series of events is numbered. Genders always alternate innermost (girls, boys, …). */
enum class SeriesOrder(val label: String) {
    /** 50 free for every age group, then 100 free for every age group, … */
    BY_STROKE("Stroke by stroke"),

    /** Every swim for 8 & under, then every swim for 9-10, … */
    BY_AGE_GROUP("Age group by age group"),
}

/** One swim of a series: distance and stroke. */
data class Swim(val distance: Int, val stroke: Stroke)

/**
 * Many events at once: every combination of [swims], [ageGroups] and [genders], with the same type and
 * round, numbered from [firstNumber] in [order].
 */
data class EventSeries(
    val genders: List<EventGender>,
    val ageGroups: List<AgeGroup>,
    val swims: List<Swim>,
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    val firstNumber: Int,
    val order: SeriesOrder = SeriesOrder.BY_STROKE,
) {
    /** What [generate] makes: the new events, and the combinations skipped because the meet has them already. */
    data class Outcome(val created: List<Event>, val skipped: List<Event>) {
        /** Numbers of the new events that are already used by another event in the same round. */
        fun clashes(existing: List<Event>): List<Int> {
            val taken = existing.map { it.number to it.round }.toSet()
            return created.filter { (it.number to it.round) in taken }.map { it.number }
        }
    }

    /**
     * The events of this series that [existing] doesn't have yet, numbered consecutively from
     * [firstNumber] (skipped ones don't use a number). [newId] makes each new event's id.
     */
    fun generate(existing: List<Event>, newId: () -> EventId): Outcome {
        val combos = when (order) {
            SeriesOrder.BY_STROKE -> swims.flatMap { swim -> ageGroups.flatMap { age -> genders.map { Triple(swim, age, it) } } }
            SeriesOrder.BY_AGE_GROUP -> ageGroups.flatMap { age -> swims.flatMap { swim -> genders.map { Triple(swim, age, it) } } }
        }.distinct()
        val created = mutableListOf<Event>()
        val skipped = mutableListOf<Event>()
        var number = firstNumber
        for ((swim, age, gender) in combos) {
            val event = Event(EventId("?"), number, gender, age, swim.distance, swim.stroke, isRelay, round)
            if (existing.any { it.sameSwimAs(event) }) {
                skipped += event
            } else {
                created += event.copy(id = newId())
                number++
            }
        }
        return Outcome(created, skipped)
    }
}
