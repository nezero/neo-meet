package dev.neomeet.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventProgramsTest {
    @Test fun everyProgramIsValidInEveryCourse() {
        for (type in MeetType.entries) for (course in Course.entries) {
            for (part in EventPrograms.of(type, course)) {
                assertTrue(part.swims.isNotEmpty() && part.genders.isNotEmpty() && part.ageGroups.isNotEmpty(), "$type ${part.label}")
                assertEquals(part.swims, part.swims.distinct(), "$type ${part.label} $course: no swim twice")
                part.swims.forEach { assertNull(Event.distanceProblem(it.distance, it.stroke, it.isRelay, course), "$type $course ${it.text}") }
            }
        }
        assertEquals(emptyList(), EventPrograms.of(MeetType.OTHER, Course.SCY))
    }

    @Test fun distancesFollowTheCourse() {
        val yards = EventPrograms.of(MeetType.SENIOR, Course.SCY).single().swims.map { it.text }
        val metres = EventPrograms.of(MeetType.SENIOR, Course.LCM).single().swims.map { it.text }
        assertTrue("1650 free" in yards && "500 free" in yards)
        assertTrue("1500 free" in metres && "400 free" in metres && "500 free" !in metres)
        val tens = EventPrograms.of(MeetType.AGE_GROUP, Course.LCM).first().swims.map { it.text }
        assertTrue("200 IM" in tens && "100 IM" !in tens, "no 100 IM in a 50 m pool")
    }

    @Test fun swimsCanMixRelays() {
        val series = EventSeries(listOf(EventGender.FEMALE), listOf(AgeGroup.OPEN), listOf(Swim(200, Stroke.MEDLEY, isRelay = true), Swim(200, Stroke.MEDLEY)), firstNumber = 1)
        val (relay, im) = series.generate(emptyList()) { EventId("x") }.created
        assertTrue(relay.isRelay)
        assertEquals(false, im.isRelay)
        assertEquals("200 medley relay", Swim(200, Stroke.MEDLEY, isRelay = true).text)
        assertEquals("200 IM", Swim(200, Stroke.MEDLEY).text)
    }
}
