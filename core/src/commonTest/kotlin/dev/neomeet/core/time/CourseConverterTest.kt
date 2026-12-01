package dev.neomeet.core.time

import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Stroke
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CourseConverterTest {
    private val converter = CourseConverter()
    private val t = SwimTime::parse

    @Test fun sameCourseIsIdentity() {
        Course.entries.forEach { assertEquals(t("1:00.00"), converter.convert(t("1:00.00"), 100, Stroke.FREESTYLE, it, it)) }
    }

    @Test fun yardsToShortCourseMetersAppliesFactor() =
        assertEquals(t("55.50"), converter.convert(t("50.00"), 100, Stroke.FREESTYLE, Course.SCY, Course.SCM))

    @Test fun shortCourseToLongCourseAddsTurnIncrement() =
        assertEquals(t("1:01.60"), converter.convert(t("1:00.00"), 200, Stroke.FREESTYLE, Course.SCM, Course.LCM))

    @Test fun longCourseIsSlowerThanShortCourseMetersWhichIsSlowerThanYards() {
        Stroke.entries.forEach { stroke ->
            val scy = t("1:00.00")
            val scm = converter.convert(scy, 100, stroke, Course.SCY, Course.SCM)
            val lcm = converter.convert(scy, 100, stroke, Course.SCY, Course.LCM)
            assertTrue(scy < scm && scm < lcm, "$stroke: $scy < $scm < $lcm")
        }
    }

    @Test fun roundTripsWithinOneHundredth() {
        val distances = mapOf(50 to Stroke.FREESTYLE, 100 to Stroke.BACKSTROKE, 200 to Stroke.MEDLEY, 500 to Stroke.FREESTYLE, 1650 to Stroke.FREESTYLE)
        for ((distance, stroke) in distances) {
            for (from in Course.entries) for (to in Course.entries) {
                val original = t("2:13.37")
                val toDistance = converter.equivalentDistance(distance, Course.SCY, from)
                val there = converter.convert(original, toDistance, stroke, from, to)
                val back = converter.convert(there, converter.equivalentDistance(toDistance, from, to), stroke, to, from)
                assertTrue(abs(back.hundredths - original.hundredths) <= 1, "$distance $stroke $from→$to→$from: $original vs $back")
            }
        }
    }

    @Test fun distanceFreestyleMapsToMetricEquivalents() {
        assertEquals(400, converter.equivalentDistance(500, Course.SCY, Course.LCM))
        assertEquals(800, converter.equivalentDistance(1000, Course.SCY, Course.SCM))
        assertEquals(1500, converter.equivalentDistance(1650, Course.SCY, Course.LCM))
        assertEquals(1650, converter.equivalentDistance(1500, Course.LCM, Course.SCY))
        assertEquals(100, converter.equivalentDistance(100, Course.SCY, Course.LCM))
        assertEquals(400, converter.equivalentDistance(400, Course.SCM, Course.LCM))
    }

    @Test fun fiveHundredYardsUsesDistanceFactor() =
        assertEquals(t("4:09.90"), converter.convert(t("4:40.00"), 500, Stroke.FREESTYLE, Course.SCY, Course.SCM))

    @Test fun customFactorsAreHonoured() {
        val custom = CourseConverter(yardsToMetersFactor = 1.0, lcmIncrementPer100 = emptyMap())
        assertEquals(t("1:00.00"), custom.convert(t("1:00.00"), 100, Stroke.BUTTERFLY, Course.SCY, Course.LCM))
    }
}
