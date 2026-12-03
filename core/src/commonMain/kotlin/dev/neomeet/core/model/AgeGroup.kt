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

    /** Every age of this group is in [other]. */
    fun isWithin(other: AgeGroup): Boolean =
        (other.minAge == null || (minAge != null && minAge >= other.minAge)) && (other.maxAge == null || (maxAge != null && maxAge <= other.maxAge))

    /** Some age is in both groups. */
    fun overlaps(other: AgeGroup): Boolean =
        (maxAge == null || other.minAge == null || other.minAge <= maxAge) && (other.maxAge == null || minAge == null || minAge <= other.maxAge)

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

        /** Stored form of a list of groups: `11-12;-8;15-;` (`min-max`, blank for no limit). */
        fun listCode(groups: List<AgeGroup>): String = groups.joinToString(";") { "${it.minAge ?: ""}-${it.maxAge ?: ""}" }

        /** Reads [listCode]; parts it can't read are skipped. */
        fun parseListCode(code: String?): List<AgeGroup> = code.orEmpty().split(';').mapNotNull { part ->
            val bits = part.trim().split('-')
            if (bits.size != 2) return@mapNotNull null
            val min = bits[0].takeIf { it.isNotBlank() }?.let { it.toIntOrNull() ?: return@mapNotNull null }
            val max = bits[1].takeIf { it.isNotBlank() }?.let { it.toIntOrNull() ?: return@mapNotNull null }
            runCatching { AgeGroup(min, max) }.getOrNull()
        }
    }
}
