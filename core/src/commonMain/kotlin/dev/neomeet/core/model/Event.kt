package dev.neomeet.core.model

import dev.neomeet.core.time.SwimTime

enum class Round(val label: String) {
    TIMED_FINAL("Timed Finals"),
    PRELIM("Preliminaries"),
    SEMI_FINAL("Semi-Finals"),
    FINAL("Finals"),
    SWIM_OFF("Swim-off"),
}

data class Event(
    val id: EventId,
    val number: Int,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean = false,
    val round: Round = Round.TIMED_FINAL,
    /** Entry must be at least this fast (in the meet's course) to be accepted. */
    val qualifyingTime: SwimTime? = null,
) {
    init {
        require(number > 0) { "Event number must be positive" }
        require(distance > 0) { "Distance must be positive" }
        require(!isRelay || distance % 4 == 0) { "Relay distance must split into four legs: $distance" }
        require(isRelay || stroke != Stroke.MEDLEY || distance >= 100) { "Individual medley must be at least 100" }
    }

    val legDistance: Int get() = if (isRelay) distance / 4 else distance

    val genderLabel: String
        get() = when (gender) {
            EventGender.MIXED -> "Mixed"
            EventGender.FEMALE -> if (ageGroup.isYouth) "Girls" else "Women"
            EventGender.MALE -> if (ageGroup.isYouth) "Boys" else "Men"
        }

    /** e.g. "Girls 11-12 100 Yard Freestyle" or "Women 400 Meter Medley Relay". */
    fun title(course: Course): String = buildString {
        append(genderLabel)
        if (!ageGroup.isOpen) append(' ').append(ageGroup.label)
        append(' ').append(distance).append(' ').append(course.unitLabel)
        append(' ').append(stroke.label(isRelay))
    }
}
