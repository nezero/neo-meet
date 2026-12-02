package dev.neomeet.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EventSeriesTest {
    private val ages = listOf(AgeGroup.andUnder(10), AgeGroup.range(11, 12))
    private val swims = listOf(Swim(50, Stroke.FREESTYLE), Swim(100, Stroke.BACKSTROKE))
    private val girlsAndBoys = listOf(EventGender.FEMALE, EventGender.MALE)
    private var ids = 0
    private val newId = { EventId("n${++ids}") }
    private fun Event.short() = "$number ${gender.name[0]} ${ageGroup.label} $distance ${stroke.name}"

    @Test fun strokeByStrokeWithGendersAlternating() {
        val out = EventSeries(girlsAndBoys, ages, swims, firstNumber = 5).generate(emptyList(), newId)
        assertEquals(
            listOf(
                "5 F 10 & Under 50 FREESTYLE", "6 M 10 & Under 50 FREESTYLE", "7 F 11-12 50 FREESTYLE", "8 M 11-12 50 FREESTYLE",
                "9 F 10 & Under 100 BACKSTROKE", "10 M 10 & Under 100 BACKSTROKE", "11 F 11-12 100 BACKSTROKE", "12 M 11-12 100 BACKSTROKE",
            ),
            out.created.map { it.short() },
        )
        assertEquals(8, out.created.map { it.id }.toSet().size, "each gets its own id")
    }

    @Test fun ageGroupByAgeGroup() {
        val out = EventSeries(listOf(EventGender.MIXED), ages, swims, firstNumber = 1, order = SeriesOrder.BY_AGE_GROUP).generate(emptyList(), newId)
        assertEquals(listOf("1 M 10 & Under 50 FREESTYLE", "2 M 10 & Under 100 BACKSTROKE", "3 M 11-12 50 FREESTYLE", "4 M 11-12 100 BACKSTROKE"), out.created.map { it.short() })
    }

    @Test fun existingSwimsAreSkippedWithoutUsingANumber() {
        val existing = listOf(Event(EventId("x"), 1, EventGender.MALE, AgeGroup.andUnder(10), 50, Stroke.FREESTYLE))
        val out = EventSeries(girlsAndBoys, ages.take(1), swims.take(1), firstNumber = 2).generate(existing, newId)
        assertEquals(listOf("2 F 10 & Under 50 FREESTYLE"), out.created.map { it.short() })
        assertEquals(1, out.skipped.size)
        val prelims = EventSeries(girlsAndBoys, ages.take(1), swims.take(1), round = Round.PRELIM, firstNumber = 1).generate(existing, newId)
        assertEquals(2, prelims.created.size, "another round is another event")
        assertEquals(listOf(1), prelims.created.let { EventSeries.Outcome(it, emptyList()) }.clashes(existing + Event(EventId("p"), 1, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.FREESTYLE, round = Round.PRELIM)))
        assertEquals(emptyList(), out.clashes(existing))
    }

    @Test fun distancesMustFitThePool() {
        assertNull(Event.distanceProblem(100, Stroke.MEDLEY, false, Course.SCY))
        assertEquals("An individual medley is at least 100", Event.distanceProblem(50, Stroke.MEDLEY, false, Course.SCY))
        assertEquals("The distance must be a whole number of 50 m lengths", Event.distanceProblem(25, Stroke.FREESTYLE, false, Course.LCM))
        assertEquals("Each leg must be a whole number of 50 m lengths", Event.distanceProblem(100, Stroke.FREESTYLE, true, Course.LCM))
        assertEquals("A relay distance must split into four equal legs", Event.distanceProblem(150, Stroke.FREESTYLE, true, Course.SCY))
        assertNull(Event.distanceProblem(200, Stroke.MEDLEY, true, Course.SCM))
    }
}
