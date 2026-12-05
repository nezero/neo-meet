package dev.onemeet.core.io

import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate

/**
 * What an entry file from a team (Hy-Tek Team Manager `.hy3`, or SDIF `.cl2`/`.sd3`) contains, before
 * it's matched against a meet: plain records keyed the way the file keys them.
 */
data class EntryFile(
    val meetName: String?,
    val teams: List<ImportedTeam>,
    val athletes: List<ImportedAthlete>,
    val entries: List<ImportedEntry>,
    /** Lines that couldn't be read, as messages for the user. */
    val problems: List<String> = emptyList(),
)

data class ImportedTeam(val code: String, val name: String, val lsc: String?)

data class ImportedAthlete(
    /** The file's own id for the swimmer, used by its entries. */
    val key: String,
    val teamCode: String,
    val firstName: String,
    val lastName: String,
    val gender: Gender,
    /** `null` when the file doesn't give it (the swimmer can't be added then). */
    val birthDate: LocalDate?,
    val preferredName: String? = null,
    val registrationId: String? = null,
)

/** An event as the file describes it. */
data class ImportedEvent(
    val number: Int?,
    val gender: EventGender,
    val ageGroup: AgeGroup,
    val distance: Int,
    val stroke: Stroke,
    val isRelay: Boolean,
    /** The file names only the meet's event number (a CSV): match by number, ignoring the swim. */
    val byNumberOnly: Boolean = false,
) {
    /** e.g. "#5 Girls 11-12 100 Freestyle" (unit-less: the file doesn't say which course the event is in). */
    fun describe(): String {
        if (byNumberOnly) return "event $number"
        val who = when (gender) {
            EventGender.MIXED -> "Mixed"
            EventGender.FEMALE -> if (ageGroup.isYouth) "Girls" else "Women"
            EventGender.MALE -> if (ageGroup.isYouth) "Boys" else "Men"
        }
        val ages = if (ageGroup.isOpen) "" else " ${ageGroup.label}"
        return "${number?.let { "#$it " }.orEmpty()}$who$ages $distance ${stroke.label(isRelay)}"
    }
}

sealed interface ImportedEntry {
    val event: ImportedEvent
    val seedTime: SwimTime?
    val seedCourse: Course?

    data class Individual(
        override val event: ImportedEvent,
        val athleteKey: String,
        override val seedTime: SwimTime?,
        override val seedCourse: Course?,
        val exhibition: Boolean = false,
    ) : ImportedEntry

    data class Relay(
        override val event: ImportedEvent,
        val teamCode: String,
        val letter: Char,
        override val seedTime: SwimTime?,
        override val seedCourse: Course?,
        /** Athlete keys in leg order (may be fewer than four). */
        val legs: List<String> = emptyList(),
        val alternates: List<String> = emptyList(),
    ) : ImportedEntry
}

/** Reads `.hy3` or SDIF text, telling them apart by their first record. */
object EntryFiles {
    fun read(text: String): EntryFile {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        return when {
            first.startsWith("A1") -> Hy3Reader.read(text)
            first.startsWith("A0") -> SdifReader.read(text)
            "last_name" in first.lowercase() && "," in first -> EntriesCsv.read(text)
            else -> throw IllegalArgumentException("This isn't a Hy-Tek (.hy3), SDIF (.cl2) or CSV entry file")
        }
    }
}

/** A fixed-width field: 1-based [start] column and [length], trimmed; empty if the line is short. */
internal fun String.field(start: Int, length: Int): String {
    val from = start - 1
    if (from >= this.length) return ""
    return substring(from, minOf(this.length, from + length)).trim()
}

/** MMDDYYYY, or `null`. */
internal fun mmddyyyy(text: String): LocalDate? = runCatching {
    LocalDate(text.substring(4, 8).toInt(), text.substring(0, 2).toInt(), text.substring(2, 4).toInt())
}.getOrNull()

/** Course letters and digits used by both formats: S/1 = SCM, Y/2 = SCY, L/3 = LCM. */
internal fun courseCode(code: String): Course? = when (code.uppercase()) {
    "S", "1", "M" -> Course.SCM
    "Y", "2" -> Course.SCY
    "L", "3" -> Course.LCM
    else -> null
}
