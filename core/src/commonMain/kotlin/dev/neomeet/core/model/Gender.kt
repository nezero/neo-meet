package dev.neomeet.core.model

/** Competition gender category of an athlete. */
enum class Gender(val code: Char) {
    FEMALE('F'),
    MALE('M'),
}

/** Gender restriction of an event. */
enum class EventGender {
    FEMALE,
    MALE,
    MIXED;

    fun accepts(gender: Gender): Boolean = when (this) {
        MIXED -> true
        FEMALE -> gender == Gender.FEMALE
        MALE -> gender == Gender.MALE
    }
}
