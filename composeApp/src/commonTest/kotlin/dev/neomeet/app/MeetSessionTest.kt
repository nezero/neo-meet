package dev.neomeet.app

import dev.neomeet.core.model.Course
import dev.neomeet.core.seeding.SeedingMethod
import dev.neomeet.core.time.AgeCalculator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MeetSessionTest {
    private val session = MeetSession(SampleMeet.create())

    @Test fun sampleDataIsDeterministic() = assertEquals(SampleMeet.create(), SampleMeet.create())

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

class RelayHelpersTest {
    private val sample = SampleMeet.create()
    private val relay = dev.neomeet.core.model.Event(
        dev.neomeet.core.model.EventId("R"), 99, dev.neomeet.core.model.EventGender.FEMALE, dev.neomeet.core.model.AgeGroup.range(11, 12), 200, dev.neomeet.core.model.Stroke.MEDLEY, isRelay = true,
    )
    private val team = sample.teams.first().id
    private fun session(vararg entries: dev.neomeet.core.model.Entry) = MeetSession(sample.copy(events = sample.events + relay, entries = sample.entries + entries))

    @Test fun candidatesAreTheTeamLessThoseOnAnotherRelay() {
        val base = session()
        val teamAthletes = base.athletesOf(team)
        val onB = teamAthletes.take(2).map { it.id }
        val withB = session(dev.neomeet.core.model.Entry(dev.neomeet.core.model.EntryId("b"), relay.id, dev.neomeet.core.model.Swimmer.Relay(team, 'B', onB.take(1), onB.drop(1))))
        assertEquals(teamAthletes.size - 2, withB.relayCandidates(relay, team).size)
        assertEquals(teamAthletes.size, withB.relayCandidates(relay, team, editing = dev.neomeet.core.model.EntryId("b")).size, "the relay being edited keeps its swimmers")
        assertEquals(teamAthletes.sortedBy { it.sortName }, base.relayCandidates(relay, team))
    }

    @Test fun warningsAndTheSwimmersLine() {
        val base = session()
        val boy = base.athletes.first { it.gender == dev.neomeet.core.model.Gender.MALE } // (the warning doesn't check the team)
        val girl = base.athletesOf(team).first { it.gender == dev.neomeet.core.model.Gender.FEMALE && base.ageOf(it) in 11..12 }
        val r = dev.neomeet.core.model.Swimmer.Relay(team, 'A', listOf(girl.id, boy.id))
        assertEquals(listOf("${boy.displayName} doesn't match this event's gender"), base.relayWarnings(relay, r))
        assertTrue(base.fitsRelay(girl, relay))
        assertEquals("1) ${girl.sortName}  2) ${boy.sortName}", base.relaySwimmers(r))
        assertEquals(null, base.relaySwimmers(dev.neomeet.core.model.Swimmer.Relay(team, 'A')))
    }
}
