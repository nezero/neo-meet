package dev.neomeet.app

import dev.neomeet.core.model.Course
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.AgeCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MeetSessionTest {
    private val session = SampleMeet.create()

    @Test fun sampleDataIsDeterministic() {
        val again = SampleMeet.create()
        assertEquals(session.athletes, again.athletes)
        assertEquals(session.entries, again.entries)
    }

    @Test fun sampleEntriesAreEligible() {
        session.entries.forEach { entry ->
            val event = session.events.single { it.id == entry.eventId }
            val athlete = session.athlete((entry.swimmer as dev.neomeet.core.model.Swimmer.Individual).athleteId)!!
            assertTrue(event.gender.accepts(athlete.gender))
            assertTrue(AgeCalculator.ageOn(athlete.birthDate, session.meet.ageUpDate) in event.ageGroup)
        }
    }

    @Test fun seedingIncludesEveryEntry() {
        session.events.forEach { event ->
            for (method in listOf(SeedingMethod.Standard, SeedingMethod.Circle(3))) {
                val seeded = session.seed(event.id, method).flatMap { h -> h.lanes.map { it.entry } }
                assertEquals(session.entriesFor(event.id).toSet(), seeded.toSet())
            }
        }
    }

    @Test fun seedingIsStableForAnEvent() {
        val event = session.events.first()
        assertEquals(session.seed(event.id, SeedingMethod.Standard), session.seed(event.id, SeedingMethod.Standard))
    }

    @Test fun longCourseSeedsAreConvertedToMeetCourse() {
        val lcm = session.entries.first { it.seedCourse == Course.LCM }
        val effective = session.effectiveSeed(lcm)!!
        assertNotEquals(lcm.seedTime, effective)
        assertTrue(effective < lcm.seedTime!!, "SCY equivalent of an LCM time is faster")
    }

    @Test fun searchMatchesNameAndTeamCaseInsensitively() {
        val someone = session.athletes.first()
        assertTrue(someone in session.searchAthletes(someone.lastName.lowercase()))
        val team = session.teams.first()
        assertTrue(session.searchAthletes(team.name.uppercase()).all { it.teamId == team.id })
        assertEquals(session.athletes.size, session.searchAthletes("  ").size)
        assertEquals(emptyList(), session.searchAthletes("zzzz-nobody"))
    }

    @Test fun swimmerNamesResolve() {
        session.entries.take(20).forEach { assertTrue(session.swimmerName(it.swimmer).contains(",")) }
    }
}
