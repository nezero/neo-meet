package dev.neomeet.core.model

/**
 * An inclusive age range. `null` bounds are open: `AgeGroup(null, 8)` is "8 & Under",
 * `AgeGroup(15, null)` is "15 & Over" and `AgeGroup(null, null)` is "Open".
 */
data class AgeGroup(val minAge: Int? = null, val maxAge: Int? = null) {

    init {
        require(minAge == null || minAge >= 0) { "minAge must be >= 0" }
        require(maxAge == null || maxAge >= 0) { "maxAge must be >= 0" }
        require(minAge == null || maxAge == null || minAge <= maxAge) { "minAge ($minAge) > maxAge ($maxAge)" }
    }

    operator fun contains(age: Int): Boolean =
        (minAge == null || age >= minAge) && (maxAge == null || age <= maxAge)

    val isOpen: Boolean get() = minAge == null && maxAge == null

    /** Youth groups are labelled Girls/Boys, adult/open groups Women/Men. */
    val isYouth: Boolean get() = !isOpen && (minAge ?: 0) < 18

    val label: String
        get() = when {
            minAge == null && maxAge == null -> "Open"
            minAge == null -> "$maxAge & Under"
            maxAge == null -> "$minAge & Over"
            minAge == maxAge -> "$minAge"
            else -> "$minAge-$maxAge"
        }

    override fun toString(): String = label

    companion object {
        val OPEN = AgeGroup()
        fun andUnder(age: Int) = AgeGroup(maxAge = age)
        fun andOver(age: Int) = AgeGroup(minAge = age)
        fun range(min: Int, max: Int) = AgeGroup(min, max)
    }
}
