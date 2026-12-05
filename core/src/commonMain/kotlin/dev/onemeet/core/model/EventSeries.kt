package dev.onemeet.core.model

/** In which order a series of events is numbered. Genders always alternate innermost (girls, boys, …). */
enum class SeriesOrder(val label: String) {
    /** 50 free for every age group, then 100 free for every age group, … */
    BY_STROKE("Stroke by stroke"),

    /** Every swim for 8 & under, then every swim for 9-10, … */
    BY_AGE_GROUP("Age group by age group"),
}

/** One swim of a series: distance and stroke, and whether it's a relay (whatever the series' own type). */
data class Swim(val distance: Int, val stroke: Stroke, val isRelay: Boolean = false) {
    /** How it's typed in "Add several events": `50 free`, `200 IM`, `200 medley relay`. */
    val text: String
        get() {
            val word = when (stroke) {
                Stroke.FREESTYLE -> "free"
                Stroke.BACKSTROKE -> "back"
                Stroke.BREASTSTROKE -> "breast"
                Stroke.BUTTERFLY -> "fly"
                Stroke.MEDLEY -> if (isRelay) "medley" else "IM"
            }
            return "$distance $word" + if (isRelay) " relay" else ""
        }
}

/**
 * Many events at once: every combination of [swims], [ageGroups] and [genders], in the same round, numbered
 * from [firstNumber] in [order]. Every swim is a relay when [isRelay]; otherwise only swims marked as relays.
 */
data class EventSeries(
    val genders: List<EventGender>,
    val ageGroups: List<AgeGroup>,
    val swims: List<Swim>,
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    val firstNumber: Int,
    val order: SeriesOrder = SeriesOrder.BY_STROKE,
    /**
     * Combined events: timed finals are placed in these age groups (each event gets the ones within its own
     * ages), e.g. 25-29, 30-34… in a Masters 18 & over event. In a series of individual events and relays
     * only the individual events get them.
     */
    val resultAgeGroups: List<AgeGroup> = emptyList(),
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
        // Relay groups (summed ages in Masters) differ from individual ones: in a series of both, the groups
        // are for the individual events.
        val allRelays = isRelay || swims.all { it.isRelay }
        for ((swim, age, gender) in combos) {
            val event = Event(EventId("?"), number, gender, age, swim.distance, swim.stroke, isRelay || swim.isRelay, round).let { e ->
                if (e.canCombine && e.isRelay == allRelays) e.copy(resultAgeGroups = resultAgeGroups.filter { it.isWithin(age) }) else e
            }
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
