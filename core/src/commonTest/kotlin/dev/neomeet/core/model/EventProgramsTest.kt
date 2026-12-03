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

    @Test fun combinedEventGroups() {
        val e = Event(EventId("e"), 1, EventGender.MIXED, AgeGroup.range(9, 12), 50, Stroke.BUTTERFLY, resultsByGender = true, resultAgeGroups = listOf(AgeGroup.range(9, 10), AgeGroup.range(11, 12)))
        assertEquals(listOf("Girls 9-10", "Boys 9-10", "Girls 11-12", "Boys 11-12"), e.resultGroups.map { it.label })
        assertEquals(listOf("Girls 9-12", "Boys 9-12"), e.copy(resultAgeGroups = emptyList()).resultGroups.map { it.label })
        assertEquals(listOf("Mixed 9-10", "Mixed 11-12"), e.copy(resultsByGender = false).resultGroups.map { it.label })
        assertEquals(emptyList(), e.copy(resultsByGender = false, resultAgeGroups = emptyList()).resultGroups, "not combined")
        assertEquals(emptyList(), e.copy(round = Round.PRELIM).resultGroups, "timed finals only")
        assertEquals(listOf("Women 25-29"), Event(EventId("m"), 2, EventGender.FEMALE, AgeGroup.andOver(18), 50, Stroke.FREESTYLE, resultsByGender = true, resultAgeGroups = listOf(AgeGroup.range(25, 29))).resultGroups.map { it.label }, "by gender only splits a mixed event")
        assertTrue(e.resultGroups[1].includes(Gender.MALE, 10))
        assertEquals(false, e.resultGroups[1].includes(Gender.FEMALE, 10))
    }

    @Test fun ageGroupsWithinAndOverlapping() {
        assertTrue(AgeGroup.range(9, 10).isWithin(AgeGroup.andUnder(12)))
        assertTrue(AgeGroup.range(25, 29).isWithin(AgeGroup.andOver(18)))
        assertEquals(false, AgeGroup.andOver(13).isWithin(AgeGroup.range(13, 14)))
        assertEquals(false, AgeGroup.range(8, 10).isWithin(AgeGroup.range(9, 12)))
        assertTrue(AgeGroup.range(9, 10).overlaps(AgeGroup.range(10, 11)))
        assertEquals(false, AgeGroup.range(9, 10).overlaps(AgeGroup.range(11, 12)))
        assertTrue(AgeGroup.andOver(15).overlaps(AgeGroup.andUnder(15)))
        assertEquals(false, AgeGroup.andOver(16).overlaps(AgeGroup.andUnder(15)))
    }

    @Test fun mastersEventsArePlacedInFiveYearGroups() {
        val part = EventPrograms.of(MeetType.MASTERS, Course.SCY).first()
        assertEquals("18-24", part.resultAgeGroups.first().label)
        assertEquals("100-104", part.resultAgeGroups.last().label)
        val series = EventSeries(listOf(EventGender.FEMALE), listOf(AgeGroup.andOver(18), AgeGroup.range(25, 34)), listOf(Swim(50, Stroke.FREESTYLE), Swim(200, Stroke.FREESTYLE, isRelay = true)), firstNumber = 1, resultAgeGroups = part.resultAgeGroups)
        val (open, narrow, relay) = series.generate(emptyList()) { EventId("x") }.created
        assertEquals(part.resultAgeGroups, open.resultAgeGroups)
        assertEquals(listOf("25-29", "30-34"), narrow.resultAgeGroups.map { it.label }, "only the groups within the event's ages")
        assertTrue(relay.isRelay && relay.resultAgeGroups.isEmpty(), "in a series with individual events, the groups are theirs")
        val relays = EventSeries(listOf(EventGender.MIXED), listOf(AgeGroup.andOver(72)), listOf(Swim(200, Stroke.FREESTYLE)), isRelay = true, firstNumber = 1, resultAgeGroups = Event.MASTERS_RELAY_AGE_GROUPS)
        assertEquals(Event.MASTERS_RELAY_AGE_GROUPS, relays.generate(emptyList()) { EventId("r") }.created.single().resultAgeGroups)
    }

    @Test fun mastersRelaysArePlacedBySummedAge() {
        val part = EventPrograms.of(MeetType.MASTERS, Course.SCY).last()
        assertEquals(AgeGroup.andOver(72), part.ageGroups.single())
        assertEquals(Event.MASTERS_RELAY_AGE_GROUPS, part.resultAgeGroups)
    }

    @Test fun relaysArePlacedByTheirSwimmers() {
        val relay = Event(EventId("r"), 1, EventGender.MIXED, AgeGroup.andOver(72), 200, Stroke.FREESTYLE, isRelay = true,
            resultsByGender = true, resultAgeGroups = listOf(AgeGroup.range(72, 99), AgeGroup.range(100, 119)))
        assertEquals(listOf("Women 72-99", "Men 72-99", "Mixed 72-99", "Women 100-119", "Men 100-119", "Mixed 100-119"), relay.resultGroups.map { it.label })
        val f = Gender.FEMALE
        val m = Gender.MALE
        assertEquals("Women 100-119", relay.relayResultGroup(listOf(f to 25, f to 25, f to 25, f to 30), masters = true)?.label, "summed age 105")
        assertEquals("Mixed 72-99", relay.relayResultGroup(listOf(f to 18, m to 18, f to 18, m to 20), masters = true)?.label)
        assertEquals("Men 72-99", relay.relayResultGroup(listOf(m to 18, m to 18, m to 18, m to 20), masters = true)?.label)
        assertNull(relay.relayResultGroup(listOf(f to 30, f to 30, f to 30, f to 30), masters = true), "120 is in no group")
        assertNull(relay.relayResultGroup(listOf(f to 25, f to 25, f to 25), masters = true), "until all four legs are named")
        // Outside Masters the oldest swimmer decides; without "by gender" any relay fits the group.
        val youth = Event(EventId("y"), 2, EventGender.FEMALE, AgeGroup.andUnder(10), 200, Stroke.FREESTYLE, isRelay = true,
            resultAgeGroups = listOf(AgeGroup.andUnder(8), AgeGroup.range(9, 10)))
        assertEquals("Girls 9-10", youth.relayResultGroup(listOf(f to 7, f to 8, f to 9, f to 8), masters = false)?.label)
        assertEquals("Girls 8 & Under", youth.relayResultGroup(listOf(f to 7, f to 8, f to 7, f to 8), masters = false)?.label)
        assertNull(Event(EventId("p"), 3, EventGender.FEMALE, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true, round = Round.PRELIM,
            resultAgeGroups = listOf(AgeGroup.andUnder(8))).relayResultGroup(listOf(f to 7, f to 7, f to 7, f to 7), false), "timed finals only")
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
