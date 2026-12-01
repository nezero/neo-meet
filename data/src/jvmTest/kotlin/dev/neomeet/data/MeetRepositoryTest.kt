package dev.neomeet.data

import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Athlete
import dev.neomeet.core.model.AthleteId
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Entry
import dev.neomeet.core.model.EntryId
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventGender
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Gender
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.core.model.Round
import dev.neomeet.core.model.Stroke
import dev.neomeet.core.model.Swimmer
import dev.neomeet.core.model.Team
import dev.neomeet.core.model.TeamId
import dev.neomeet.core.results.Result
import dev.neomeet.core.results.ResultStatus
import dev.neomeet.core.time.SwimTime
import dev.neomeet.data.TestData.ava
import dev.neomeet.data.TestData.avaFree
import dev.neomeet.data.TestData.avaResult
import dev.neomeet.data.TestData.free100
import dev.neomeet.data.TestData.medleyRelay
import dev.neomeet.data.TestData.relayA
import dev.neomeet.data.TestData.sharks
import dev.neomeet.data.TestData.snapshot
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeetRepositoryTest {
    private val file = MeetFile.inMemory(snapshot)
    private val repo = file.repository

    @AfterTest fun close() = file.close()

    @Test fun roundTripsEveryRecordType() = assertSameMeet(snapshot, repo.snapshot())

    @Test fun meetWithoutOptionalFields() {
        val plain = snapshot.meet.copy(pool = PoolConfig(6), maxIndividualEntriesPerAthlete = null)
        repo.saveMeet(plain)
        assertEquals(plain, repo.meet())
    }

    @Test fun updatingMeetReplacesTheSingleRow() {
        repo.saveMeet(snapshot.meet.copy(name = "Renamed", course = Course.LCM))
        assertEquals("Renamed", repo.meet()!!.name)
        assertEquals(Course.LCM, repo.meet()!!.course)
    }

    @Test fun everyEnumValueRoundTrips() {
        repo.saveTeam(Team(TeamId("X"), "X", "Extra"))
        Gender.entries.forEachIndexed { i, gender ->
            val a = Athlete(AthleteId("g$i"), "F", "L", gender, ava.birthDate, TeamId("X"))
            repo.saveAthlete(a)
            assertTrue(a in repo.athletes())
        }
        var number = 100
        for (gender in EventGender.entries) for (stroke in Stroke.entries) for (round in Round.entries) {
            val e = Event(EventId("x$number"), number, gender, AgeGroup.OPEN, 400, stroke, isRelay = true, round = round)
            number++
            repo.saveEvent(e)
            assertTrue(e in repo.events(), "$e")
        }
        Course.entries.forEachIndexed { i, course ->
            val entry = avaFree.copy(id = EntryId("c$i"), eventId = EventId("x${100 + i}"), seedCourse = course)
            repo.saveEntry(entry)
        }
        assertEquals(Course.entries.toSet(), repo.entries().mapNotNull { it.seedCourse }.toSet())
        ResultStatus.entries.forEachIndexed { i, status ->
            val r = Result(repo.entries().single { it.id == EntryId("c${i % Course.entries.size}") }, SwimTime(100 + i), status)
            repo.saveResult(r)
            assertTrue(r in repo.results())
        }
    }

    @Test fun updatingAnEventKeepsItsEntriesAndResults() {
        // Guards against INSERT OR REPLACE, which would delete and cascade.
        repo.saveEvent(free100.copy(qualifyingTime = null, number = 42))
        assertEquals(42, repo.events().single { it.id == free100.id }.number)
        assertEquals(2, repo.entries().count { it.eventId == free100.id })
        assertEquals(2, repo.results().count { it.entry.eventId == free100.id })
    }

    @Test fun updatingAnEntryKeepsItsResult() {
        repo.saveEntry(avaFree.copy(seedTime = SwimTime.parse("1:00.00")))
        assertEquals(SwimTime.parse("1:00.00"), repo.results().single { it.entry.id == avaFree.id }.entry.seedTime)
    }

    @Test fun relayLegsCanBeReordered() {
        val swapped = relayA.copy(swimmer = (relayA.swimmer as Swimmer.Relay).let { it.copy(legs = it.legs.reversed()) })
        repo.saveEntry(swapped)
        assertEquals(swapped, repo.entries().single { it.id == relayA.id })
    }

    @Test fun relayCanBecomeIndividualAndLosesLegs() {
        val individual = relayA.copy(swimmer = Swimmer.Individual(ava.id, sharks.id), eventId = free100.id)
        // ava is already entered in free100 under another entry id → unique index.
        assertFails { repo.saveEntry(individual) }
        repo.saveEntry(individual.copy(eventId = TestData.back50.id))
        assertEquals(individual.copy(eventId = TestData.back50.id), repo.entries().single { it.id == relayA.id })
    }

    @Test fun resultSplitsAreReplaced() {
        val updated = avaResult.copy(splits = listOf(SwimTime.parse("1:04.10")))
        repo.saveResult(updated)
        assertEquals(updated, repo.results().single { it.entry.id == avaFree.id })
        repo.saveResult(updated.copy(splits = emptyList()))
        assertEquals(emptyList(), repo.results().single { it.entry.id == avaFree.id }.splits)
    }

    @Test fun deleteResult() {
        repo.deleteResult(avaFree.id)
        assertTrue(repo.results().none { it.entry.id == avaFree.id })
        assertTrue(repo.entries().any { it.id == avaFree.id })
    }

    @Test fun deletingAnEventDeletesItsEntriesResultsAndSplits() {
        repo.deleteEvent(free100.id)
        assertTrue(repo.events().none { it.id == free100.id })
        assertTrue(repo.entries().none { it.eventId == free100.id })
        assertTrue(repo.results().none { it.entry.eventId == free100.id })
        // Other events untouched.
        assertEquals(3, repo.entries().size)
    }

    @Test fun deletingARelayEntryDeletesItsLegsSoAthletesCanBeDeleted() {
        repo.deleteEntry(relayA.id)
        repo.deleteEntry(TestData.miaFreeLcm.id)
        repo.deleteAthlete(TestData.zoe.id)
        repo.deleteAthlete(TestData.mia.id)
        assertTrue(repo.athletes().none { it.id == TestData.zoe.id || it.id == TestData.mia.id })
    }

    @Test fun cannotDeleteAthleteWithEntries() {
        assertFailsWith<RecordInUseException> { repo.deleteAthlete(ava.id) }
        assertTrue(ava in repo.athletes())
    }

    @Test fun cannotDeleteAthleteWhoSwimsARelayLeg() {
        assertFailsWith<RecordInUseException> { repo.deleteAthlete(TestData.zoe.id) }
    }

    @Test fun cannotDeleteTeamWithAthletes() {
        assertFailsWith<RecordInUseException> { repo.deleteTeam(sharks.id) }
    }

    @Test fun deleteUnusedTeam() {
        repo.saveTeam(Team(TeamId("NEW"), "NEW", "New Team"))
        repo.deleteTeam(TeamId("NEW"))
        assertTrue(repo.teams().none { it.id == TeamId("NEW") })
    }

    @Test fun foreignKeysAreEnforced() {
        assertFails { repo.saveAthlete(ava.copy(id = AthleteId("zz"), teamId = TeamId("missing"))) }
        assertFails { repo.saveEntry(avaFree.copy(id = EntryId("zz"), eventId = EventId("missing"))) }
        assertFails { repo.saveResult(avaResult.copy(entry = avaFree.copy(id = EntryId("missing")))) }
    }

    @Test fun athleteCanOnlyBeEnteredOnceInAnEvent() {
        assertFails { repo.saveEntry(avaFree.copy(id = EntryId("dup"))) }
    }

    @Test fun relayLetterIsUniquePerTeamAndEvent() {
        assertFails { repo.saveEntry(relayA.copy(id = EntryId("dup"))) }
    }

    @Test fun eventNumberAndRoundAreUnique() {
        assertFails { repo.saveEvent(free100.copy(id = EventId("dup"))) }
        repo.saveEvent(free100.copy(id = EventId("e1-final"), round = Round.FINAL))
    }

    @Test fun failedTransactionWritesNothing() {
        val before = repo.snapshot()
        assertFails {
            repo.transaction {
                repo.saveTeam(Team(TeamId("T"), "T", "Temporary"))
                repo.saveEntry(avaFree.copy(id = EntryId("dup"))) // violates unique index
            }
        }
        assertSameMeet(before, repo.snapshot())
    }

    @Test fun failedSaveAllWritesNothing() {
        val bad = MeetSnapshot(
            meet = snapshot.meet.copy(name = "Should not be saved"),
            entries = listOf(Entry(EntryId("orphan"), EventId("missing"), Swimmer.Individual(ava.id, sharks.id))),
        )
        assertFails { repo.saveAll(bad) }
        assertEquals(snapshot.meet.name, repo.meet()!!.name)
    }

    @Test fun saveAllIsAnUpsert() {
        repo.saveAll(snapshot)
        assertSameMeet(snapshot, repo.snapshot())
    }

    @Test fun relayWithoutLegs() {
        val entry = repo.entries().single { it.id == TestData.relayBUndeclared.id }
        assertEquals(emptyList(), (entry.swimmer as Swimmer.Relay).legs)
    }

    @Test fun ntSeedAndNullTimeResultRoundTrip() {
        assertNull(repo.entries().single { it.id == TestData.leoBackNt.id }.seedTime)
        assertNull(repo.results().single { it.entry.id == TestData.leoBackNt.id }.time)
    }

    @Test fun relayEventEntriesAreListed() =
        assertEquals(2, repo.entries().count { it.eventId == medleyRelay.id })
}
