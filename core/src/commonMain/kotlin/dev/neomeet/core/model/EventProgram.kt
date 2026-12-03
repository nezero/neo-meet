package dev.neomeet.core.model

/**
 * One part of a meet type's typical event program: what "Add several events" fills in. Swims are in the
 * order they're usually swum; relays are marked on the swim.
 */
data class ProgramPart(
    val label: String,
    val genders: List<EventGender>,
    val ageGroups: List<AgeGroup>,
    val swims: List<Swim>,
    /** Combined events: the individual events' results are placed in these age groups. */
    val resultAgeGroups: List<AgeGroup> = emptyList(),
)

/**
 * Typical event programs per [MeetType]. They are common starting points, not any governing body's official
 * order of events: every meet changes them, so they only fill in the "Add several events" form.
 */
object EventPrograms {
    private val girlsAndBoys = listOf(EventGender.FEMALE, EventGender.MALE)

    fun of(type: MeetType, course: Course): List<ProgramPart> {
        val yards = course.isYards
        val distance500 = if (yards) 500 else 400
        val distance1000 = if (yards) 1000 else 800
        val distance1650 = if (yards) 1650 else 1500
        // A 100 IM needs 25-length laps; in a long course pool the shortest IM is the 200.
        val shortIm = if (course.poolLength <= 25) 100 else 200
        return when (type) {
            MeetType.OTHER -> emptyList()
            MeetType.AGE_GROUP -> listOf(
                ProgramPart(
                    "10 & under", girlsAndBoys, listOf(AgeGroup.andUnder(8), AgeGroup.range(9, 10)),
                    swims("50 F", "50 K", "50 B", "50 Y", "$shortIm I", "100 F", "200 F R", "200 I R"),
                ),
                ProgramPart(
                    "11 & over", girlsAndBoys, listOf(AgeGroup.range(11, 12), AgeGroup.range(13, 14), AgeGroup.andOver(15)),
                    swims("50 F", "100 F", "200 F", "$distance500 F", "100 K", "100 B", "100 Y", "200 I", "400 I", "200 F R", "200 I R"),
                ),
            )
            MeetType.SENIOR -> listOf(
                ProgramPart(
                    "Open", girlsAndBoys, listOf(AgeGroup.OPEN),
                    swims(
                        "50 F", "100 F", "200 F", "$distance500 F", "$distance1000 F", "$distance1650 F", "100 K", "200 K", "100 B", "200 B",
                        "100 Y", "200 Y", "200 I", "400 I", "400 F R", "800 F R", "400 I R",
                    ),
                ),
            )
            MeetType.HIGH_SCHOOL -> listOf(
                // The usual high-school order of events (diving, if any, comes after the 50 free).
                ProgramPart(
                    "Varsity", girlsAndBoys, listOf(AgeGroup.OPEN),
                    swims("200 I R", "200 F", "200 I", "50 F", "100 Y", "100 F", "$distance500 F", "200 F R", "100 K", "100 B", "400 F R"),
                ),
            )
            MeetType.COLLEGE -> listOf(
                ProgramPart(
                    "Championship", girlsAndBoys, listOf(AgeGroup.OPEN),
                    swims(
                        "200 F R", "$distance500 F", "200 I", "50 F", "200 I R", "400 I", "100 Y", "200 F", "100 B", "100 K", "800 F R",
                        "$distance1650 F", "200 K", "100 F", "200 B", "200 Y", "400 F R", "400 I R",
                    ),
                ),
            )
            MeetType.MASTERS -> listOf(
                ProgramPart(
                    "Individual", girlsAndBoys, listOf(AgeGroup.andOver(18)),
                    swims(
                        "50 F", "100 F", "200 F", "$distance500 F", "$distance1000 F", "$distance1650 F", "50 K", "100 K", "200 K",
                        "50 B", "100 B", "200 B", "50 Y", "100 Y", "200 Y", "$shortIm I", "200 I", "400 I",
                    ).distinct(),
                    // Masters swimmers are placed in five-year age groups within the one event.
                    resultAgeGroups = listOf(AgeGroup.range(18, 24)) + (25..100 step 5).map { AgeGroup.range(it, it + 4) },
                ),
                // Relays are placed by the swimmers' summed age (72-99, 100-119…) within the one event.
                ProgramPart(
                    "Relays", listOf(EventGender.FEMALE, EventGender.MALE, EventGender.MIXED), listOf(AgeGroup.andOver(72)),
                    swims("200 F R", "200 I R"),
                    resultAgeGroups = Event.MASTERS_RELAY_AGE_GROUPS,
                ),
            )
        }
    }

    /** `"50 F"`, `"200 I R"`: distance, stroke letter (F K B Y I), and R for a relay. */
    private fun swims(vararg codes: String): List<Swim> = codes.map { code ->
        val bits = code.split(' ')
        val stroke = when (bits[1]) {
            "F" -> Stroke.FREESTYLE
            "K" -> Stroke.BACKSTROKE
            "B" -> Stroke.BREASTSTROKE
            "Y" -> Stroke.BUTTERFLY
            else -> Stroke.MEDLEY
        }
        Swim(bits[0].toInt(), stroke, isRelay = bits.getOrNull(2) == "R")
    }
}
