package dev.neomeet.core.model

import dev.neomeet.core.Fixtures
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgeGroupTest {
    @Test fun labels() {
        assertEquals("Open", AgeGroup.OPEN.label)
        assertEquals("8 & Under", AgeGroup.andUnder(8).label)
        assertEquals("15 & Over", AgeGroup.andOver(15).label)
        assertEquals("11-12", AgeGroup.range(11, 12).label)
        assertEquals("10", AgeGroup.range(10, 10).label)
    }

    @Test fun containsIsInclusive() {
        val group = AgeGroup.range(11, 12)
        assertFalse(10 in group)
        assertTrue(11 in group)
        assertTrue(12 in group)
        assertFalse(13 in group)
    }

    @Test fun openBounds() {
        assertTrue(5 in AgeGroup.andUnder(8) && 8 in AgeGroup.andUnder(8) && 9 !in AgeGroup.andUnder(8))
        assertTrue(99 in AgeGroup.andOver(15) && 14 !in AgeGroup.andOver(15))
        assertTrue(0 in AgeGroup.OPEN && 120 in AgeGroup.OPEN)
    }

    @Test fun youth() {
        assertTrue(AgeGroup.andUnder(10).isYouth)
        assertTrue(AgeGroup.andOver(15).isYouth)
        assertFalse(AgeGroup.range(25, 29).isYouth)
        assertFalse(AgeGroup.OPEN.isYouth)
    }

    @Test fun rejectsInvertedRange() {
        assertFailsWith<IllegalArgumentException> { AgeGroup(12, 11) }
        assertFailsWith<IllegalArgumentException> { AgeGroup(-1, null) }
    }
}

class EventTest {
    @Test fun youthIndividualTitle() = assertEquals(
        "Girls 11-12 100 Yard Freestyle",
        Fixtures.event(ageGroup = AgeGroup.range(11, 12)).title(Course.SCY),
    )

    @Test fun openRelayTitle() = assertEquals(
        "Men 400 Meter Medley Relay",
        Fixtures.event(gender = EventGender.MALE, distance = 400, stroke = Stroke.MEDLEY, isRelay = true).title(Course.LCM),
    )

    @Test fun mixedTitle() = assertEquals(
        "Mixed 10 & Under 200 Yard Freestyle Relay",
        Fixtures.event(gender = EventGender.MIXED, ageGroup = AgeGroup.andUnder(10), distance = 200, isRelay = true).title(Course.SCY),
    )

    @Test fun individualMedleyTitle() = assertEquals(
        "Boys 13-14 200 Meter IM",
        Fixtures.event(gender = EventGender.MALE, ageGroup = AgeGroup.range(13, 14), distance = 200, stroke = Stroke.MEDLEY).title(Course.SCM),
    )

    @Test fun relayLegDistance() {
        assertEquals(50, Fixtures.event(distance = 200, isRelay = true).legDistance)
        assertEquals(200, Fixtures.event(distance = 200).legDistance)
    }

    @Test fun validation() {
        assertFailsWith<IllegalArgumentException> { Fixtures.event(number = 0) }
        assertFailsWith<IllegalArgumentException> { Fixtures.event(distance = 0) }
        assertFailsWith<IllegalArgumentException> { Fixtures.event(distance = 150, isRelay = true) }
        assertFailsWith<IllegalArgumentException> { Fixtures.event(distance = 50, stroke = Stroke.MEDLEY) }
    }
}

class GenderTest {
    @Test fun eventGenderAcceptance() {
        assertTrue(EventGender.FEMALE.accepts(Gender.FEMALE))
        assertFalse(EventGender.FEMALE.accepts(Gender.MALE))
        assertTrue(EventGender.MALE.accepts(Gender.MALE))
        assertFalse(EventGender.MALE.accepts(Gender.FEMALE))
        assertTrue(Gender.entries.all { EventGender.MIXED.accepts(it) })
    }
}

class CourseTest {
    @Test fun codesRoundTrip() {
        Course.entries.forEach { assertEquals(it, Course.fromCode(it.code)) }
        assertEquals(Course.SCY, Course.fromCode('y'))
        assertNull(Course.fromCode('X'))
    }
}

class AthleteTest {
    @Test fun names() {
        val a = Athlete(AthleteId("1"), "Katherine", "Ledecky", Gender.FEMALE, LocalDate(1997, 3, 17), TeamId("t"), preferredName = "Katie")
        assertEquals("Ledecky, Katie", a.sortName)
        assertEquals("Katie Ledecky", a.displayName)
        assertEquals("Ledecky, Katherine", a.copy(preferredName = null).sortName)
    }

    @Test fun rejectsBlankNames() {
        assertFailsWith<IllegalArgumentException> { Fixtures.athlete().copy(firstName = " ") }
    }
}

class RelayTest {
    @Test fun relayRules() {
        assertFailsWith<IllegalArgumentException> {
            Swimmer.Relay(TeamId("t"), legs = List(5) { AthleteId("$it") })
        }
        assertFailsWith<IllegalArgumentException> {
            Swimmer.Relay(TeamId("t"), legs = listOf(AthleteId("1"), AthleteId("1")))
        }
        assertFailsWith<IllegalArgumentException> { Swimmer.Relay(TeamId("t"), letter = '1') }
    }
}

class MeetTest {
    @Test fun ageUpDateDefaultsToStart() {
        val meet = Meet("Winter Champs", LocalDate(2026, 12, 4), LocalDate(2026, 12, 6), course = Course.SCY, pool = PoolConfig(8))
        assertEquals(meet.startDate, meet.ageUpDate)
    }

    @Test fun rejectsEndBeforeStart() {
        assertFailsWith<IllegalArgumentException> {
            Meet("x", LocalDate(2026, 12, 4), LocalDate(2026, 12, 3), course = Course.SCY, pool = PoolConfig(8))
        }
    }

    @Test fun ageGroupListCodeRoundTrips() {
        val groups = listOf(AgeGroup.range(11, 12), AgeGroup.andUnder(8), AgeGroup.andOver(15), AgeGroup.OPEN)
        assertEquals("11-12;-8;15-;-", AgeGroup.listCode(groups))
        assertEquals(groups, AgeGroup.parseListCode(AgeGroup.listCode(groups)))
        assertEquals(emptyList(), AgeGroup.parseListCode(null))
        assertEquals(listOf(AgeGroup.range(9, 10)), AgeGroup.parseListCode("x;9-10;12-11"))
    }

    @Test fun nameFormats() {
        val a = Athlete(AthleteId("a"), "Ava", "Adams", Gender.FEMALE, LocalDate(2014, 1, 1), TeamId("T"), preferredName = "Avie")
        assertEquals("Adams, Avie", a.name(NameFormat.LAST_FIRST))
        assertEquals("Avie Adams", a.name(NameFormat.FIRST_LAST))
    }

    @Test fun meetTypeFromStoredName() {
        assertEquals(MeetType.COLLEGE, MeetType.of("COLLEGE", masters = false))
        assertEquals(MeetType.MASTERS, MeetType.of(null, masters = true), "a Masters meet from before meet types")
        assertEquals(MeetType.OTHER, MeetType.of("WATER_POLO", masters = false))
        assertEquals(MeetType.MASTERS, Meet("M", LocalDate(2026, 1, 1), course = Course.SCM, pool = PoolConfig(8), masters = true).type)
    }
}
