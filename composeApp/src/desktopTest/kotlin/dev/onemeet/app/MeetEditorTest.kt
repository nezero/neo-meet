package dev.onemeet.app

import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.model.AgeGroup
import dev.onemeet.core.model.Athlete
import dev.onemeet.core.model.AthleteId
import dev.onemeet.core.model.Course
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EntryId
import dev.onemeet.core.model.Event
import dev.onemeet.core.model.EventGender
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.Gender
import dev.onemeet.core.model.Meet
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.PoolConfig
import dev.onemeet.core.model.Round
import dev.onemeet.core.model.Session
import dev.onemeet.core.model.SessionId
import dev.onemeet.core.model.Stroke
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.core.model.TeamId
import dev.onemeet.core.time.SwimTime
import dev.onemeet.data.MeetFile
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Edits go through the real repository of an in-memory meet file, so constraints and cascades are real. */
class MeetEditorTest {
    private val aq = Team(TeamId("AQ"), "AQ", "Aqua Comets")
    private val bs = Team(TeamId("BS"), "BS", "Bay Sharks")
    private val ava = Athlete(AthleteId("ava"), "Ava", "Adams", Gender.FEMALE, LocalDate(2014, 5, 1), aq.id)
    private val mia = Athlete(AthleteId("mia"), "Mia", "Baker", Gender.FEMALE, LocalDate(2014, 6, 1), aq.id)
    private val free = Event(EventId("free"), 1, EventGender.FEMALE, AgeGroup(11, 12), 100, Stroke.FREESTYLE)
    private val relay = Event(EventId("relay"), 2, EventGender.FEMALE, AgeGroup(11, 12), 200, Stroke.FREESTYLE, isRelay = true)
    private val avaFree = Entry(EntryId("x1"), free.id, Swimmer.Individual(ava.id, aq.id), SwimTime.of(1, 5))
    private val aqRelay = Entry(EntryId("x2"), relay.id, Swimmer.Relay(aq.id, 'A', listOf(ava.id, mia.id)))
    private val meet = Meet("Test", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(6))

    private val file = MeetFile.inMemory(MeetSnapshot(meet, listOf(aq, bs), listOf(ava, mia), listOf(free, relay), listOf(avaFree, aqRelay)))
    private var ids = 0
    private val editor = MeetEditor(RepositoryStore(file.repository), newId = { "new${++ids}" })
    private val session get() = editor.session

    @AfterTest fun close() = file.close()

    /** The view must always equal what is in the file. */
    private fun assertViewMatchesFile() {
        val disk = file.repository.snapshot()
        assertEquals(disk.teams, session.teams)
        assertEquals(disk.athletes, session.athletes)
        assertEquals(disk.events, session.events)
        assertEquals(disk.entries.toSet(), session.entries.toSet())
        assertEquals(disk.meet, session.meet)
    }

    @Test fun newIdsComeFromTheGenerator() {
        assertEquals(TeamId("new1"), editor.newTeamId())
        assertEquals(EntryId("new2"), editor.newEntryId())
    }

    @Test fun savingAMeetWritesAndRefreshes() {
        assertNull(editor.saveMeet(meet.copy(name = "Renamed", pool = PoolConfig(8, excludedLanes = setOf(1)))))
        assertEquals("Renamed", session.meet.name)
        assertEquals(7, session.meet.pool.usableLanes.size)
        assertViewMatchesFile()
    }

    @Test fun changingCoursePinsSeedTimesToTheOldCourse() {
        assertNull(editor.saveMeet(meet.copy(course = Course.LCM)))
        assertEquals(Course.SCY, session.entries.single { it.id == avaFree.id }.seedCourse)
        assertNull(session.entries.single { it.id == aqRelay.id }.seedCourse, "entries without a time are left alone")
        assertViewMatchesFile()
    }

    @Test fun addAndEditTeam() {
        val team = Team(editor.newTeamId(), "RT", "Riptide", "SI")
        assertNull(editor.saveTeam(team))
        assertEquals(team, session.team(team.id))
        assertNull(editor.saveTeam(team.copy(name = "Riptide Swim Club")))
        assertEquals("Riptide Swim Club", session.team(team.id)!!.name)
        assertViewMatchesFile()
    }

    @Test fun teamCodesAreUniqueIgnoringCase() {
        val message = editor.saveTeam(Team(TeamId("t"), "aq", "Another"))
        assertTrue(message!!.contains("Aqua Comets"))
        assertNull(session.team(TeamId("t")))
        assertNull(editor.saveTeam(aq.copy(name = "Same code, same team")), "a team keeps its own code")
    }

    @Test fun dualMeetLanesSeedEachTeamInItsOwnLanes() {
        assertNull(editor.saveTeam(aq.copy(lanes = listOf(1, 3, 5))))
        assertEquals("Lane 3 is already AQ's dual meet lane", editor.saveTeam(bs.copy(lanes = listOf(2, 3))))
        assertNull(editor.saveTeam(bs.copy(lanes = listOf(2, 4, 6))))
        assertEquals(listOf(1, 3, 5), file.repository.snapshot().teams.single { it.id == aq.id }.lanes, "stored in the file")
        // Ava is AQ's only swimmer: lane 3 (AQ's most central) even though lane 4 is free in a 6-lane pool.
        assertEquals(3, session.heats(free.id, dev.onemeet.core.seeding.SeedingMethod.Standard).single().lanes.single().lane)
        assertViewMatchesFile()
        assertNull(file.verifyHistory())
    }

    @Test fun teamWithAthletesCannotBeDeleted() {
        assertTrue(editor.teamDeleteBlocker(aq.id)!!.contains("2 athletes"))
        assertTrue(editor.deleteTeam(aq.id)!!.contains("2 athletes"))
        assertNotNull(session.team(aq.id))
    }

    @Test fun deletingATeamDeletesItsRelayEntries() {
        val bsRelay = Entry(EntryId("r"), relay.id, Swimmer.Relay(bs.id, 'A'))
        assertNull(editor.saveEntry(bsRelay))
        assertNull(editor.teamDeleteBlocker(bs.id))
        assertNull(editor.deleteTeam(bs.id))
        assertNull(session.team(bs.id))
        assertTrue(session.entries.none { it.teamId == bs.id })
        assertViewMatchesFile()
    }

    @Test fun addAthlete() {
        val zoe = Athlete(editor.newAthleteId(), "Zoe", "Chen", Gender.FEMALE, LocalDate(2013, 1, 1), bs.id)
        assertNull(editor.saveAthlete(zoe))
        assertEquals(zoe, session.athlete(zoe.id))
        assertEquals(listOf(zoe), session.athletesOf(bs.id))
    }

    @Test fun athleteNeedsAnExistingTeam() {
        val ghost = ava.copy(id = AthleteId("g"), teamId = TeamId("nope"))
        assertNotNull(editor.saveAthlete(ghost))
        assertNull(session.athlete(ghost.id))
    }

    @Test fun movingAnAthleteMovesTheirIndividualEntries() {
        val bsOnly = mia.copy(id = AthleteId("solo"))
        assertNull(editor.saveAthlete(bsOnly))
        val entry = Entry(EntryId("s"), free.id, Swimmer.Individual(bsOnly.id, aq.id))
        assertNull(editor.saveEntry(entry))
        assertNull(editor.saveAthlete(bsOnly.copy(teamId = bs.id)))
        assertEquals(bs.id, session.entries.single { it.id == entry.id }.teamId)
        assertViewMatchesFile()
    }

    @Test fun relaySwimmersMustBeOnTheTeamAndOnOneRelayPerEvent() {
        val zed = Athlete(AthleteId("zed"), "Zed", "Young", Gender.FEMALE, LocalDate(2014, 1, 1), bs.id)
        editor.saveAthlete(zed)
        val relayOf = { e: Entry -> e.swimmer as Swimmer.Relay }
        assertEquals("Zed Young swims for BS, not AQ", editor.saveEntry(aqRelay.copy(swimmer = relayOf(aqRelay).copy(alternates = listOf(zed.id)))))
        val bRelay = Entry(EntryId("b"), relay.id, Swimmer.Relay(aq.id, 'B', listOf(ava.id)))
        assertEquals("Ava Adams is already on Aqua Comets 'A' in event 2", editor.saveEntry(bRelay))
        assertNull(editor.saveEntry(bRelay.copy(swimmer = Swimmer.Relay(aq.id, 'B'))))
        assertUndoable("Edit entry of Aqua Comets 'A' in event 2") {
            editor.saveEntry(aqRelay.copy(swimmer = relayOf(aqRelay).copy(legs = listOf(mia.id), alternates = listOf(ava.id))))
        }
        assertEquals(listOf(aqRelay.id), session.relayEntriesWith(ava.id).map { it.id })
    }

    @Test fun deletingAnAlternateTakesThemOffTheRelay() {
        editor.saveEntry(aqRelay.copy(swimmer = Swimmer.Relay(aq.id, 'A', listOf(mia.id), listOf(ava.id))))
        assertUndoable("Delete athlete Ava Adams") { editor.deleteAthlete(ava.id) }
        editor.deleteAthlete(ava.id)
        assertEquals(Swimmer.Relay(aq.id, 'A', listOf(mia.id)), session.entries.single { it.id == aqRelay.id }.swimmer)
    }

    @Test fun athleteOnARelayCannotChangeTeam() {
        val message = editor.saveAthlete(ava.copy(teamId = bs.id))
        assertTrue(message!!.contains("relay"))
        assertEquals(aq.id, session.athlete(ava.id)!!.teamId)
    }

    @Test fun deletingAnAthleteRemovesEntriesAndRelayLegs() {
        assertNull(editor.deleteAthlete(ava.id))
        assertNull(session.athlete(ava.id))
        assertTrue(session.entries.none { it.id == avaFree.id })
        assertEquals(listOf(mia.id), (session.entries.single { it.id == aqRelay.id }.swimmer as Swimmer.Relay).legs)
        assertViewMatchesFile()
    }

    @Test fun addEditAndDeleteEvent() {
        val back = Event(editor.newEventId(), 3, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.BACKSTROKE)
        assertNull(editor.saveEvent(back))
        assertEquals(back, session.event(back.id))
        assertNull(editor.saveEvent(back.copy(distance = 100)))
        assertEquals(100, session.event(back.id)!!.distance)
        assertNull(editor.deleteEvent(back.id))
        assertNull(session.event(back.id))
        assertViewMatchesFile()
    }

    @Test fun eventNumberAndRoundAreUnique() {
        assertTrue(editor.saveEvent(free.copy(id = EventId("dup")))!!.contains("already exists"))
        assertNull(editor.saveEvent(free.copy(id = EventId("final"), round = Round.FINAL)), "finals share the prelim number")
    }

    @Test fun eventWithEntriesCannotSwitchRelayType() {
        assertTrue(editor.saveEvent(free.copy(distance = 200, isRelay = true))!!.contains("1 entry"))
        assertEquals(false, session.event(free.id)!!.isRelay)
    }

    @Test fun deletingAnEventDeletesItsEntries() {
        assertNull(editor.deleteEvent(free.id))
        assertTrue(session.entriesFor(free.id).isEmpty())
        assertTrue(session.entries.none { it.id == avaFree.id })
    }

    @Test fun addEditAndDeleteEntry() {
        val miaFree = Entry(editor.newEntryId(), free.id, Swimmer.Individual(mia.id, aq.id), null)
        assertNull(editor.saveEntry(miaFree))
        assertEquals(2, session.entriesFor(free.id).size)
        assertNull(editor.saveEntry(miaFree.copy(seedTime = SwimTime.of(1, 2, 3), seedCourse = Course.LCM)))
        assertEquals(SwimTime.of(1, 2, 3), session.entries.single { it.id == miaFree.id }.seedTime)
        assertNull(editor.deleteEntry(miaFree.id))
        assertEquals(listOf(avaFree), session.entriesFor(free.id))
        assertViewMatchesFile()
    }

    @Test fun entryRulesAcrossRecords() {
        assertTrue(editor.saveEntry(avaFree.copy(id = EntryId("again")))!!.contains("already entered"))
        assertTrue(editor.saveEntry(Entry(EntryId("r"), free.id, Swimmer.Relay(aq.id)))!!.contains("individual event"))
        assertTrue(editor.saveEntry(Entry(EntryId("i"), relay.id, Swimmer.Individual(mia.id, aq.id)))!!.contains("relay"))
        assertTrue(editor.saveEntry(aqRelay.copy(id = EntryId("r2")))!!.contains("AQ 'A' is already entered"))
        assertNull(editor.saveEntry(Entry(EntryId("r3"), relay.id, Swimmer.Relay(aq.id, session.nextRelayLetter(relay.id, aq.id)))))
        assertEquals('C', session.nextRelayLetter(relay.id, aq.id))
        assertNotNull(editor.saveEntry(avaFree.copy(id = EntryId("e"), eventId = EventId("gone"))))
        assertEquals(3, session.entries.size)
    }

    @Test fun editingAnEntryDoesNotCountItAsADuplicate() {
        assertNull(editor.saveEntry(avaFree.copy(exhibition = true)))
        assertTrue(session.entries.single { it.id == avaFree.id }.exhibition)
    }

    @Test fun entryWarningsComeFromTheValidator() {
        val boy = Athlete(AthleteId("b"), "Max", "Moe", Gender.MALE, LocalDate(2005, 1, 1), bs.id)
        assertNull(editor.saveAthlete(boy))
        val warnings = session.entryWarnings(boy.id, free.id, null, null)
        assertEquals(2, warnings.size, warnings.toString())
        assertTrue(warnings.any { "age group" in it } && warnings.any { "gender" in it })
        assertEquals(emptyList(), session.entryWarnings(ava.id, free.id, SwimTime.of(1, 0), null, ignoring = avaFree.id))
    }

    @Test fun eachEditIsOneDescribedActionInTheHistory() {
        val before = file.repository.batches().size
        assertNull(editor.saveTeam(Team(TeamId("nm"), "NM", "Neo Mariners")))
        assertNull(editor.deleteAthlete(ava.id))
        assertNull(editor.saveEntry(Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id))))
        assertNull(editor.saveEntry(Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 1))))
        assertNotNull(editor.saveTeam(Team(TeamId("dup"), "NM", "Refused")))
        val batches = file.repository.batches().drop(before)
        assertEquals(
            listOf("Add team NM (Neo Mariners)", "Delete athlete Ava Adams", "Enter Baker, Mia in event 1", "Edit entry of Baker, Mia in event 1"),
            batches.map { it.description },
        )
        // Deleting an athlete is one action made of several writes, in order.
        assertEquals(listOf("entry.delete", "entry.save", "athlete.delete"), file.repository.changesOfBatch(batches[1].id).map { it.change.op })
        assertNull(file.verifyHistory())
    }

    // --- Undo / redo ---------------------------------------------------------------------------

    private fun fileState() = file.repository.snapshot().let {
        listOf(it.meet, it.teams.toSet(), it.athletes.toSet(), it.events.toSet(), it.entries.toSet(), it.results.toSet(), it.sessions.toSet(), it.records.toSet(), it.standards.toSet())
    }

    /** Runs [edit], then checks undo restores the file exactly and redo brings the edit back. */
    private fun assertUndoable(description: String, edit: () -> String?) {
        val before = fileState()
        assertNull(edit())
        val after = fileState()
        assertTrue(before != after, "the edit changed something")
        assertEquals(description, editor.undoDescription)
        assertNull(editor.undo())
        assertEquals(before, fileState(), "undo restores the meet exactly")
        assertEquals(description, editor.redoDescription)
        assertNull(editor.redo())
        assertEquals(after, fileState(), "redo brings the edit back")
        assertNull(editor.undo())
        assertEquals(before, fileState())
        assertViewMatchesFile()
        assertNull(file.verifyHistory())
    }

    @Test fun everyKindOfEditCanBeUndoneAndRedone() {
        assertUndoable("Edit meet setup") { editor.saveMeet(meet.copy(name = "Renamed", course = Course.LCM)) }
        assertUndoable("Add team RT (Riptide)") { editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide")) }
        assertUndoable("Edit team AQ (Aqua)") { editor.saveTeam(aq.copy(name = "Aqua")) }
        assertUndoable("Delete team BS (Bay Sharks)") { editor.deleteTeam(bs.id) }
        assertUndoable("Add athlete Zoe Chen") { editor.saveAthlete(Athlete(AthleteId("z"), "Zoe", "Chen", Gender.FEMALE, LocalDate(2013, 1, 1), bs.id)) }
        assertUndoable("Edit athlete Mia Baker") { editor.saveAthlete(mia.copy(registrationId = "R1")) }
        assertUndoable("Delete athlete Ava Adams") { editor.deleteAthlete(ava.id) }
        assertUndoable("Add event 3: Men 50 Yard Backstroke") { editor.saveEvent(Event(EventId("b"), 3, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.BACKSTROKE)) }
        assertUndoable("Delete event 1: Girls 11-12 100 Yard Freestyle") { editor.deleteEvent(free.id) }
        assertUndoable("Enter Baker, Mia in event 1") { editor.saveEntry(Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id))) }
        assertUndoable("Remove Adams, Ava from event 1") { editor.deleteEntry(avaFree.id) }
    }

    // --- Sessions ----------------------------------------------------------------------------

    private val day = meet.startDate
    private val back = Event(EventId("back"), 3, EventGender.FEMALE, AgeGroup(11, 12), 50, Stroke.BACKSTROKE)
    private fun morning() = Session(SessionId("am"), 1, day, "Morning", eventIds = listOf(free.id, relay.id))

    private fun withSessions() {
        assertNull(editor.saveEvent(back))
        assertNull(editor.saveSession(morning()))
        assertNull(editor.saveSession(Session(SessionId("pm"), 2, day)))
    }

    @Test fun sessionEditsCanBeUndoneAndRedone() {
        assertUndoable("Add session 1 (Morning)") { editor.saveSession(morning()) }
        withSessions()
        assertUndoable("Edit session 2") { editor.saveSession(session.session(SessionId("pm"))!!.copy(startTime = LocalTime(14, 0))) }
        assertUndoable("Add event 3 to session 2") { editor.addEventsToSession(SessionId("pm"), listOf(back.id)) }
        assertUndoable("Move event 2 earlier in session 1") { editor.moveEventInSession(SessionId("am"), relay.id, -1) }
        assertUndoable("Remove event 1 from session 1") { editor.removeEventFromSession(SessionId("am"), free.id) }
        assertUndoable("Delete session 1 (Morning)") { editor.deleteSession(SessionId("am")) }
        assertUndoable("Delete event 1: Girls 11-12 100 Yard Freestyle") { editor.deleteEvent(free.id) }
    }

    @Test fun movingEventsBetweenSessionsCanBeUndone() {
        withSessions()
        assertUndoable("Add 2 events to session 2") { editor.addEventsToSession(SessionId("pm"), listOf(relay.id, back.id)) }
        assertNull(editor.addEventsToSession(SessionId("pm"), listOf(relay.id, back.id)))
        assertEquals(listOf(free.id), session.session(SessionId("am"))!!.eventIds, "moved out of the morning")
        assertEquals(listOf(relay.id, back.id), session.session(SessionId("pm"))!!.eventIds)
        // Saving a session that lists another session's event moves it too.
        assertUndoable("Edit session 1 (Morning)") { editor.saveSession(session.session(SessionId("am"))!!.withEvents(listOf(back.id))) }
    }

    @Test fun renumberingFollowsTheSwimmingOrderAndCanBeUndone() {
        withSessions() // morning swims 1 (free), 2 (relay); 3 (back) is in no session
        editor.moveEventInSession(SessionId("am"), relay.id, -1)
        editor.addEventsToSession(SessionId("pm"), listOf(back.id))
        editor.addEventsToSession(SessionId("am"), listOf(back.id)) // morning: relay, free, back
        assertEquals(2, editor.eventsToRenumber(), "relay and free swap; back stays 3")
        assertUndoable("Renumber events in swimming order") { editor.renumberEventsInSwimmingOrder() }
        assertNull(editor.renumberEventsInSwimmingOrder())
        assertEquals(mapOf(relay.id to 1, free.id to 2, back.id to 3), session.events.associate { it.id to it.number })
        assertEquals(0, editor.eventsToRenumber())
        assertNull(editor.renumberEventsInSwimmingOrder(), "nothing to do")
    }

    @Test fun severalEventsAreOneUndoableAction() {
        withSessions()
        val series = dev.onemeet.core.model.EventSeries(
            listOf(EventGender.FEMALE, EventGender.MALE), listOf(AgeGroup(9, 10)), listOf(dev.onemeet.core.model.Swim(50, Stroke.BUTTERFLY)), firstNumber = 4,
        ).generate(session.events, editor::newEventId).created
        assertUndoable("Add 2 events (4–5) to session 2") { editor.addEvents(series, SessionId("pm")) }
        assertNull(editor.addEvents(series, SessionId("pm")))
        assertEquals(series.map { it.id }, session.session(SessionId("pm"))!!.eventIds)
        assertEquals("Event 4 (Timed Finals) already exists", editor.addEvents(listOf(series.first().copy(id = EventId("other"))), null))
    }

    // --- Seeding -------------------------------------------------------------------------------

    @Test fun seedingStoresTheHeatsAndKeepsThem() {
        val mia2 = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(mia2)
        val preview = session.heats(free.id)
        assertTrue(!session.isSeeded(free.id))
        assertUndoable("Seed event 1") { editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        assertTrue(session.isSeeded(free.id))
        assertEquals(preview.map { h -> h.lanes.map { it.lane to it.entry.id } }, session.heats(free.id).map { h -> h.lanes.map { it.lane to it.entry.id } })
        // Editing an entry keeps its lane; a new entry waits outside the heats.
        val lane = session.entries.single { it.id == avaFree.id }.lane
        assertNull(editor.saveEntry(avaFree.copy(seedTime = SwimTime.of(seconds = 50))))
        assertEquals(lane, session.entries.single { it.id == avaFree.id }.lane, "edited, still in its lane")
        val newcomer = Athlete(AthleteId("n"), "New", "Comer", Gender.FEMALE, LocalDate(2014, 1, 1), aq.id)
        editor.saveAthlete(newcomer)
        editor.saveEntry(Entry(EntryId("late"), free.id, Swimmer.Individual(newcomer.id, aq.id), SwimTime.of(seconds = 40)))
        assertEquals(listOf(EntryId("late")), session.notInAHeat(free.id).map { it.id })
        assertUndoable("Clear seeding of event 1") { editor.clearSeeding(free.id) }
        assertNull(file.verifyHistory())
    }

    @Test fun resultsAreUndoableAndPlaced() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        val ok = dev.onemeet.core.results.ResultStatus.OK
        assertUndoable("Result 1:02.10 for Adams, Ava in event 1") { editor.saveResult(avaFree.id, SwimTime.of(1, 2, 10), ok) }
        editor.saveResult(avaFree.id, SwimTime.of(1, 2, 10), ok)
        assertNull(editor.saveResult(avaFree.id, SwimTime.of(1, 2, 10), ok), "the same again: nothing to do")
        assertEquals("Type a time, or a code such as NS or DQ", editor.saveResult(miaFree.id, null, ok))
        assertUndoable("Result DQ 59.00 for Baker, Mia in event 1") {
            editor.saveResult(miaFree.id, SwimTime.of(seconds = 59), dev.onemeet.core.results.ResultStatus.DISQUALIFIED, " Did not touch ")
        }
        editor.saveResult(miaFree.id, SwimTime.of(seconds = 59), dev.onemeet.core.results.ResultStatus.DISQUALIFIED, "Did not touch")
        assertEquals("Did not touch", session.resultOf(miaFree.id)!!.dqReason)
        assertEquals(listOf(1, null), session.ranked(free.id).map { it.place }, "a DQ takes no place")
        assertUndoable("Remove result of Adams, Ava in event 1") { editor.deleteResult(avaFree.id) }
    }

    @Test fun scratchesBeforeAndAfterSeeding() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        assertUndoable("Scratch Baker, Mia from event 1") { editor.scratch(miaFree.id) }
        editor.scratch(miaFree.id)
        assertTrue(session.isScratched(miaFree.id))
        assertTrue(!session.hasSwum(free.id), "a scratch isn't a swim")
        assertNull(editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard))
        assertEquals(listOf(avaFree.id), session.heats(free.id).flatMap { h -> h.lanes.map { it.entry.id } }, "left out of seeding")
        assertTrue(session.notInAHeat(free.id).isEmpty(), "and not waiting for a lane")
        assertUndoable("Undo scratch of Baker, Mia in event 1") { editor.unscratch(miaFree.id) }
        // After seeding, a deck scratch keeps the lane.
        editor.unscratch(miaFree.id)
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.scratch(avaFree.id)
        assertTrue(session.entries.single { it.id == avaFree.id }.isSeeded)
        editor.saveResult(miaFree.id, SwimTime.of(1, 9), dev.onemeet.core.results.ResultStatus.OK)
        assertEquals("Baker, Mia has already swum this event", editor.scratch(miaFree.id))
    }

    @Test fun movingSwimmersBetweenLanesAndHeats() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        val ava0 = session.entries.single { it.id == avaFree.id }
        val mia0 = session.entries.single { it.id == miaFree.id }
        assertUndoable("Swap Adams, Ava and Baker, Mia in event 1") { editor.moveEntry(avaFree.id, mia0.heat!!, mia0.lane!!) }
        editor.moveEntry(avaFree.id, mia0.heat!!, mia0.lane!!)
        assertEquals(mia0.lane, session.entries.single { it.id == avaFree.id }.lane)
        assertEquals(ava0.lane, session.entries.single { it.id == miaFree.id }.lane)
        assertUndoable("Move Adams, Ava to heat 2 lane 1 in event 1") { editor.moveEntry(avaFree.id, 2, 1) }
        assertEquals("Lane 9 isn't used in this pool", editor.moveEntry(avaFree.id, 1, 9))
        // A late entry can go to an empty lane only.
        val zoe = Athlete(AthleteId("z"), "Zoe", "Chen", Gender.FEMALE, LocalDate(2014, 1, 1), aq.id)
        editor.saveAthlete(zoe)
        editor.saveEntry(Entry(EntryId("late"), free.id, Swimmer.Individual(zoe.id, aq.id)))
        val taken = session.entries.single { it.id == miaFree.id }
        assertEquals("Heat ${taken.heat} lane ${taken.lane} is taken. Choose an empty lane.", editor.moveEntry(EntryId("late"), taken.heat!!, taken.lane!!))
        assertNull(editor.moveEntry(EntryId("late"), 1, 6))
        assertTrue(session.notInAHeat(free.id).isEmpty())
        editor.saveResult(avaFree.id, SwimTime.of(1, 2), dev.onemeet.core.results.ResultStatus.OK)
        assertEquals("This swim already has a result, so it can't move", editor.moveEntry(avaFree.id, 1, 2))
        assertNull(file.verifyHistory())
    }

    @Test fun mergingDuplicateAthletes() {
        // Ava entered twice: the copy is in the free (as is Ava) and on the relay, with a registration id.
        val copy = ava.copy(id = AthleteId("ava2"), teamId = bs.id, registrationId = "REG1")
        editor.saveAthlete(copy)
        editor.saveEntry(Entry(EntryId("c1"), free.id, Swimmer.Individual(copy.id, bs.id)))
        val back = Event(EventId("bk"), 3, EventGender.FEMALE, AgeGroup(11, 12), 50, Stroke.BACKSTROKE)
        editor.saveEvent(back)
        editor.saveEntry(Entry(EntryId("c2"), back.id, Swimmer.Individual(copy.id, bs.id), SwimTime.of(seconds = 40)))
        assertUndoable("Merge Ava Adams into Ava Adams") { editor.mergeAthletes(ava.id, copy.id) }
        editor.mergeAthletes(ava.id, copy.id)
        assertNull(session.athlete(copy.id))
        assertEquals("REG1", session.athlete(ava.id)!!.registrationId, "details it lacked are kept")
        assertEquals(setOf(avaFree.id, EntryId("c2")), session.individualEntriesOf(ava.id).map { it.id }.toSet(), "the shared event keeps Ava's own entry")
        assertEquals(Swimmer.Individual(ava.id, aq.id), session.entries.single { it.id == EntryId("c2") }.swimmer, "moved to the kept athlete's team")
        assertEquals("Ava Adams and Zed Young have different genders, so they can't be the same swimmer",
            editor.saveAthlete(Athlete(AthleteId("z"), "Zed", "Young", Gender.MALE, LocalDate(2014, 1, 1), aq.id)).let { editor.mergeAthletes(ava.id, AthleteId("z")) })
        assertNull(file.verifyHistory())
    }

    @Test fun purgeResultsSeedingOrEntries() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.saveResult(avaFree.id, SwimTime.of(1, 5), dev.onemeet.core.results.ResultStatus.OK)
        editor.scratch(miaFree.id)
        assertNull(editor.setOfficial(free.id, true))
        val all = listOf(free.id, relay.id)
        assertEquals(
            "Removes 2 results (scratches included) from 1 event. The heats stay.",
            dev.onemeet.app.edit.PurgePlan.of(session, session.events, dev.onemeet.app.edit.Purge.RESULTS).summary(dev.onemeet.app.edit.Purge.RESULTS),
        )
        assertUndoable("Purge results of event 1") { editor.purge(all, dev.onemeet.app.edit.Purge.RESULTS) }
        assertUndoable("Purge results and seeding of event 1") { editor.purge(all, dev.onemeet.app.edit.Purge.RESULTS_AND_SEEDING) }
        assertUndoable("Purge entries of 2 events") { editor.purge(all, dev.onemeet.app.edit.Purge.ENTRIES) }

        assertNull(editor.purge(all, dev.onemeet.app.edit.Purge.RESULTS))
        assertTrue(session.resultsFor(free.id).isEmpty())
        assertTrue(session.isSeeded(free.id), "the heats stay")
        assertTrue(!session.event(free.id)!!.official, "no longer official")
        assertEquals("There's nothing to remove", editor.purge(all, dev.onemeet.app.edit.Purge.RESULTS))
        assertNull(editor.purge(all, dev.onemeet.app.edit.Purge.RESULTS_AND_SEEDING))
        assertTrue(!session.isSeeded(free.id))
        assertNull(editor.purge(all, dev.onemeet.app.edit.Purge.ENTRIES))
        assertTrue(session.entries.isEmpty())
        assertViewMatchesFile()
        assertNull(file.verifyHistory())
    }

    @Test fun addingOrRemovingASwimmerFromTheAthletesScreenClearsSeeding() {
        val back = Event(EventId("back"), 3, EventGender.FEMALE, AgeGroup(11, 12), 100, Stroke.BACKSTROKE)
        assertNull(editor.saveEvent(back))
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        assertTrue(session.isSeeded(free.id))

        // Joining a seeded event clears its heats, so it's seeded again with everyone.
        assertUndoable("Enter Mia Baker in event 1 (seeding cleared)") { editor.enterAthlete(mia.id, free.id, SwimTime.of(1, 10)) }
        assertNull(editor.enterAthlete(mia.id, free.id, SwimTime.of(1, 10)))
        assertTrue(!session.isSeeded(free.id))
        assertEquals("Mia Baker is already entered in event 1", editor.enterAthlete(mia.id, free.id, null))
        assertEquals("Event 2 is a relay. Enter a relay team instead.", editor.enterAthlete(mia.id, relay.id, null))

        // An unseeded event just gets the entry.
        assertNull(editor.enterAthlete(mia.id, back.id, null))
        assertEquals("Enter Mia Baker in event 3", editor.undoDescription)

        // Leaving a seeded event clears its heats too.
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        val miaFree = session.individualEntriesOf(mia.id).single { it.eventId == free.id }
        assertUndoable("Remove Mia Baker from event 1 (seeding cleared)") { editor.withdrawEntry(miaFree.id) }
        assertNull(editor.withdrawEntry(miaFree.id))
        assertTrue(!session.isSeeded(free.id))
        assertEquals("Removed Mia Baker from event 1 (seeding cleared)", editor.lastNotice?.notice)

        // Once the event has been swum, the heats stay and a swim with a result can't be removed.
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.saveResult(avaFree.id, SwimTime.of(1, 4), dev.onemeet.core.results.ResultStatus.OK)
        assertNull(editor.enterAthlete(mia.id, free.id, null))
        assertTrue(session.entriesFor(free.id).single { it.id == avaFree.id }.isSeeded, "the swum heats stay")
        assertEquals("Ava Adams has a result in event 1, so the entry stays. Delete the result on the Run screen first.", editor.withdrawEntry(avaFree.id))
        assertViewMatchesFile()
        assertNull(file.verifyHistory())
    }

    @Test fun theEntryGridClearsSeedingOfEventsJoinedOrLeft() {
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        // A new seed time alone keeps the heats.
        assertNull(editor.saveAthleteEntries(ava.id, listOf(free.id), mapOf(free.id to SwimTime.of(1, 2))))
        assertTrue(session.isSeeded(free.id))
        // Joining clears them.
        assertNull(editor.saveAthleteEntries(mia.id, listOf(free.id), mapOf(free.id to null)))
        assertTrue(!session.isSeeded(free.id))
        assertNull(file.verifyHistory())
    }

    @Test fun officialResultsAreLocked() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        assertEquals("Event 1 hasn't been seeded or swum yet", editor.setOfficial(free.id, true))
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        editor.saveResult(avaFree.id, SwimTime.of(1, 5), dev.onemeet.core.results.ResultStatus.OK)
        assertEquals(
            "1 swimmer in event 1 has no result yet: Baker, Mia. Type a time or a code (NS, DQ…) for each first.",
            editor.setOfficial(free.id, true),
        )
        editor.saveResult(miaFree.id, null, dev.onemeet.core.results.ResultStatus.NO_SHOW)
        assertUndoable("Make results of event 1 official") { editor.setOfficial(free.id, true) }
        editor.setOfficial(free.id, true)
        val locked = "The results of event 1 are official. Take the official mark back (Run screen) to change them."
        assertEquals(locked, editor.saveResult(avaFree.id, SwimTime.of(1, 4), dev.onemeet.core.results.ResultStatus.OK))
        assertEquals(locked, editor.deleteResult(avaFree.id))
        assertEquals(locked, editor.deleteEntry(avaFree.id))
        assertEquals(locked, editor.clearSeeding(free.id))
        assertEquals(locked, editor.moveEntry(avaFree.id, 1, 1))
        // Editing the event (the dialog knows nothing of it) keeps the mark.
        assertNull(editor.saveEvent(free.copy(qualifyingTime = SwimTime.of(2, 0))))
        assertTrue(session.event(free.id)!!.official)
        assertNull(editor.setOfficial(free.id, false))
        assertNull(editor.saveResult(avaFree.id, SwimTime.of(1, 4), dev.onemeet.core.results.ResultStatus.OK))
        assertNull(file.verifyHistory())
    }

    @Test fun timeStandardsAreUndoableAndAchievedAtOrUnderTheTime() {
        fun std(set: String, time: SwimTime) = dev.onemeet.core.model.TimeStandard(
            editor.newStandardId(), set, EventGender.FEMALE, AgeGroup(11, 12), 100, Stroke.FREESTYLE, false, Course.SCY, time,
        )
        val a = std("A", SwimTime.of(1, 5))
        val b = std("B", SwimTime.of(1, 10))
        assertUndoable("Import 2 time standards from cuts.csv") { editor.importStandards(listOf(a, b), "cuts.csv") }
        editor.importStandards(listOf(a, b), "cuts.csv")
        assertEquals(listOf(a, b), session.standardsFor(free))
        assertEquals(a, session.seedStandard(avaFree.copy(seedTime = SwimTime.of(1, 4))))
        editor.saveResult(avaFree.id, SwimTime.of(1, 5), dev.onemeet.core.results.ResultStatus.OK)
        assertEquals(listOf(a, b), session.standardsAchievedBy(session.resultOf(avaFree.id)!!), "equalling the A time achieves it")
        assertUndoable("Delete 1 B standard") { editor.deleteStandardSet("B") }
        assertNull(file.verifyHistory())
    }

    @Test fun entriesAfterTheDeadlineAreLate() {
        var day = LocalDate(2026, 12, 1)
        val dated = MeetEditor(RepositoryStore(file.repository), today = { day })
        assertNull(dated.saveMeet(dated.session.meet.copy(entryDeadline = LocalDate(2026, 12, 5))))
        val onTime = Entry(EntryId("t1"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        assertNull(dated.saveEntry(onTime))
        assertEquals(false, dated.session.entries.single { it.id == onTime.id }.late, "on or before the deadline")
        day = LocalDate(2026, 12, 6)
        if (dated.session.event(back.id) == null) assertNull(dated.saveEvent(back))
        val late = Entry(EntryId("t2"), back.id, Swimmer.Individual(mia.id, aq.id), null)
        assertNull(dated.saveEntry(late))
        assertEquals(true, dated.session.entries.single { it.id == late.id }.late)
        assertNull(dated.saveEntry(onTime.copy(seedTime = SwimTime.of(1, 9))))
        assertEquals(false, dated.session.entries.single { it.id == onTime.id }.late, "editing an on-time entry later doesn't make it late")
        assertNull(dated.saveEntry(dated.session.entries.single { it.id == late.id }.copy(late = false)))
        assertEquals(false, dated.session.entries.single { it.id == late.id }.late, "the referee can waive it")
        assertNull(file.verifyHistory())
    }

    @Test fun positiveCheckIn() {
        val miaFree = Entry(EntryId("m"), free.id, Swimmer.Individual(mia.id, aq.id), SwimTime.of(1, 10))
        editor.saveEntry(miaFree)
        editor.saveEvent(free.copy(checkInRequired = true))
        assertEquals(setOf(avaFree.id, miaFree.id), session.notCheckedIn(free.id).map { it.id }.toSet())
        assertUndoable("Check in Adams, Ava for event 1") { editor.setCheckedIn(listOf(avaFree.id), true) }
        editor.setCheckedIn(listOf(avaFree.id), true)
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        assertEquals(listOf(avaFree.id), session.heats(free.id).flatMap { h -> h.lanes.map { it.entry.id } }, "only the checked-in swimmer is seeded")
        assertTrue(session.notInAHeat(free.id).isEmpty(), "Mia isn't waiting for a lane: she didn't check in")
        assertNull(editor.saveEntry(avaFree.copy(seedTime = SwimTime.of(1, 1))))
        assertTrue(session.entries.single { it.id == avaFree.id }.checkedIn, "editing an entry keeps its check-in")
        assertEquals("Check in 1 swimmer for event 1".replace("1 swimmer", "Baker, Mia"), editor.setCheckedIn(listOf(miaFree.id, avaFree.id), true).let { editor.undoDescription })
        assertNull(file.verifyHistory())
    }

    @Test fun recordsAreUndoableAndUpdatedFromResults() {
        val record = dev.onemeet.core.model.SwimRecord(
            editor.newRecordId(), "Meet", EventGender.FEMALE, AgeGroup(11, 12), 100, Stroke.FREESTYLE, false, Course.SCY,
            SwimTime.of(1, 3), "Old Holder", "XX", LocalDate(2020, 1, 1),
        )
        assertUndoable("Add Meet record (100 Freestyle)") { editor.saveRecord(record) }
        editor.saveRecord(record)
        assertEquals(listOf(record), session.recordsFor(free))
        // Ava breaks it; an exhibition swim or a DQ doesn't.
        editor.saveResult(avaFree.id, SwimTime.of(1, 2, 50), dev.onemeet.core.results.ResultStatus.OK)
        val broken = session.brokenRecords().single()
        assertEquals(record, broken.record)
        assertUndoable("Update 1 broken record") { editor.updateBrokenRecords() }
        editor.updateBrokenRecords()
        val updated = session.records.single()
        assertEquals(SwimTime.of(1, 2, 50), updated.time)
        assertEquals("Ava Adams" to "AQ", updated.holder to updated.team)
        assertEquals(meet.startDate, updated.date)
        assertTrue(session.brokenRecords().isEmpty(), "the new record isn't broken by the swim that set it")
        assertUndoable("Import 2 records from test.csv") {
            editor.importRecords(listOf(record.copy(id = editor.newRecordId(), set = "Pool"), record.copy(id = editor.newRecordId(), set = "Team")), "test.csv")
        }
        assertNull(file.verifyHistory())
    }

    @Test fun swumEventsKeepTheirHeats() {
        editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
        file.repository.saveResult(dev.onemeet.core.results.Result(session.entries.single { it.id == avaFree.id }, SwimTime.of(1, 2)))
        editor.refresh()
        assertEquals("Event 1 already has results, so its heats can't change", editor.clearSeeding(free.id))
        val before = file.repository.batches().size
        assertNull(editor.seedEvents(listOf(free.id), dev.onemeet.core.seeding.SeedingMethod.Circle(3)))
        assertEquals(before, file.repository.batches().size, "nothing to do: it's been swum")
    }

    @Test fun sessionRules() {
        withSessions()
        assertEquals("Session number 1 is already used by Session 1: Morning", editor.saveSession(Session(SessionId("x"), 1, day)))
        assertNull(editor.saveSession(Session(SessionId("x"), 3, day, eventIds = listOf(EventId("gone"), back.id))))
        assertEquals(listOf(back.id), session.session(SessionId("x"))!!.eventIds, "missing events are dropped")
        assertNull(editor.moveEventInSession(SessionId("am"), free.id, -1), "already first: nothing to do")
        assertEquals("Delete session 3", editor.undoDescription.let { editor.deleteSession(SessionId("x")); editor.undoDescription })
        assertEquals("Deleted session 3", editor.lastNotice!!.notice)
        assertEquals(listOf(back), session.schedule.unscheduled, "its event is unscheduled again")
        assertEquals("That session no longer exists", editor.addEventsToSession(SessionId("x"), listOf(back.id)))
        assertViewMatchesFile()
        assertNull(file.verifyHistory())
    }

    @Test fun undoRestoresResultsDeletedWithAnEvent() {
        val result = dev.onemeet.core.results.Result(avaFree, SwimTime.of(1, 3), splits = listOf(SwimTime.of(seconds = 31)))
        file.repository.saveResult(result)
        val reloaded = MeetEditor(RepositoryStore(file.repository))
        assertNull(reloaded.deleteEvent(free.id))
        assertTrue(file.repository.results().isEmpty())
        assertNull(reloaded.undo())
        assertEquals(listOf(result), file.repository.results())
    }

    @Test fun undoAndRedoAreRecordedInTheHistory() {
        editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        editor.undo()
        editor.redo()
        assertEquals(
            listOf("Add team RT (Riptide)", "Undo: Add team RT (Riptide)", "Redo: Add team RT (Riptide)"),
            file.repository.batches().takeLast(3).map { it.description },
        )
    }

    @Test fun aNewEditClearsRedoAndOrderIsLastInFirstOut() {
        editor.saveTeam(Team(TeamId("t1"), "T1", "One"))
        editor.saveTeam(Team(TeamId("t2"), "T2", "Two"))
        assertNull(editor.undo())
        assertEquals("Add team T2 (Two)", editor.redoDescription)
        assertEquals("Add team T1 (One)", editor.undoDescription)
        editor.saveTeam(Team(TeamId("t3"), "T3", "Three"))
        assertNull(editor.redoDescription)
        assertEquals("There's nothing to redo", editor.redo())
        assertNull(editor.undo())
        assertNull(editor.undo())
        assertNull(editor.undoDescription)
        assertEquals("There's nothing to undo", editor.undo())
        assertEquals(setOf("AQ", "BS"), session.teams.map { it.code }.toSet())
    }

    @Test fun refusedAndFailedEditsAreNotUndoable() {
        assertNotNull(editor.saveTeam(Team(TeamId("x"), "AQ", "Duplicate")))
        assertNull(editor.undoDescription)
    }

    @Test fun undoHistoryIsLimited() {
        val small = MeetEditor(RepositoryStore(file.repository), maxUndo = 2)
        repeat(3) { small.saveTeam(Team(TeamId("t$it"), "T$it", "Team $it")) }
        assertNull(small.undo())
        assertNull(small.undo())
        assertEquals("There's nothing to undo", small.undo())
        assertEquals(1, small.session.teams.count { it.code.startsWith("T") })
    }

    @Test fun undoRefusesIfTheRecordsChangedBehindItsBack() {
        editor.saveTeam(aq.copy(name = "Aqua"))
        editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        file.repository.saveTeam(aq.copy(name = "Changed elsewhere")) // not through the editor
        assertNull(editor.undo(), "undoing an unrelated record is still safe")
        val message = editor.undo()
        assertTrue(message!!.startsWith("Can't undo \"Edit team AQ (Aqua)\""), message)
        assertEquals("Changed elsewhere", file.repository.teams().single { it.id == aq.id }.name, "nothing overwritten")
        assertEquals("Changed elsewhere", session.team(aq.id)!!.name, "view refreshed")
        assertNull(editor.undoDescription)
        assertNull(editor.redoDescription)
    }

    private fun reopened(maxUndo: Int = 100) = MeetEditor(RepositoryStore(file.repository), maxUndo)

    @Test fun undoAndRedoSurviveReopeningTheMeet() {
        editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        editor.deleteAthlete(ava.id)
        assertNull(editor.undo())

        val next = reopened()
        assertEquals("Add team RT (Riptide)", next.undoDescription)
        assertEquals("Delete athlete Ava Adams", next.redoDescription)
        assertNull(next.redo())
        assertNull(next.session.athlete(ava.id))

        val third = reopened()
        assertEquals("Delete athlete Ava Adams", third.undoDescription)
        assertNull(third.undo())
        assertNull(third.undo())
        assertEquals("There's nothing to undo", third.undo())
        assertEquals(setOf("AQ", "BS"), third.session.teams.map { it.code }.toSet())
        assertTrue(third.session.entries.any { it.id == avaFree.id }, "athlete's entries came back after reopening")
        assertNull(file.verifyHistory())
    }

    @Test fun savedUndoIsDroppedIfTheMeetWasChangedWithoutIt() {
        editor.saveTeam(aq.copy(name = "Aqua"))
        file.repository.saveTeam(aq.copy(name = "Changed elsewhere")) // e.g. by a tool that doesn't keep undo
        val next = reopened()
        assertNull(next.undoDescription)
        assertEquals(emptyList(), file.repository.undoActions(dev.onemeet.data.UndoStack.UNDO), "the stale list is removed from the file")
    }

    @Test fun savedUndoIsLimitedAndFailedEditsSaveNothing() {
        val small = reopened(maxUndo = 2)
        repeat(3) { small.saveTeam(Team(TeamId("t$it"), "T$it", "Team $it")) }
        assertEquals(listOf("Add team T1 (Team 1)", "Add team T2 (Team 2)"), file.repository.undoActions(dev.onemeet.data.UndoStack.UNDO).map { it.description })
        val failing = MeetEditor(object : dev.onemeet.app.edit.MeetStore by RepositoryStore(file.repository) {
            override fun deleteAthlete(id: AthleteId) = throw IllegalStateException("boom")
        })
        assertEquals("boom", failing.deleteAthlete(ava.id))
        assertEquals(2, file.repository.undoActions(dev.onemeet.data.UndoStack.UNDO).size, "rolled back with the edit")
        assertEquals("Add team T2 (Team 2)", failing.undoDescription)
    }

    @Test fun anEditAfterReopeningClearsTheSavedRedo() {
        editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        editor.undo()
        val next = reopened()
        next.saveTeam(Team(TeamId("zz"), "ZZ", "Zed"))
        assertNull(next.redoDescription)
        assertNull(reopened().redoDescription)
    }

    // --- Several windows on one meet ---------------------------------------------------------

    @Test fun anotherEditorsChangesAndUndoListsArePickedUp() {
        val other = reopened() // e.g. a second window
        assertNull(other.saveTeam(Team(TeamId("rt"), "RT", "Riptide")))
        assertTrue(editor.refresh())
        assertEquals("Riptide", session.team(TeamId("rt"))!!.name)
        assertEquals("Add team RT (Riptide)", editor.undoDescription, "undo is the meet's, not the window's")
        assertNull(editor.undo())
        assertTrue(other.refresh())
        assertNull(other.session.team(TeamId("rt")))
        assertEquals("Add team RT (Riptide)", other.redoDescription)
        assertNull(other.redo())
        editor.refresh()
        assertViewMatchesFile()
        assertTrue(!editor.refresh(), "nothing new")
        assertNull(file.verifyHistory())
    }

    @Test fun editsCheckTheLatestMeetWithoutWaitingForARefresh() {
        val other = reopened()
        other.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        assertEquals("Team code rt is already used by Riptide", editor.saveTeam(Team(TeamId("x"), "rt", "Copycat")))
        assertNull(editor.deleteAthlete(ava.id))
        assertNull(editor.undo(), "undoes only this edit")
        assertEquals("Riptide", file.repository.teams().single { it.id == TeamId("rt") }.name)
        assertNotNull(file.repository.athletes().singleOrNull { it.id == ava.id })
    }

    @Test fun aWriteThatSlipsInJustBeforeAnEditIsNotPartOfItsUndo() {
        var slipIn = true
        val racing = MeetEditor(object : dev.onemeet.app.edit.MeetStore by RepositoryStore(file.repository) {
            override fun <R> transaction(description: String, body: () -> R): R {
                // Someone else commits after the editor refreshed but before its own transaction starts.
                if (slipIn) { slipIn = false; file.repository.saveTeam(Team(TeamId("rt"), "RT", "Riptide")) }
                return file.repository.transaction(description, body)
            }
        })
        assertNull(racing.saveTeam(Team(TeamId("zz"), "ZZ", "Zed")))
        assertEquals("Add team ZZ (Zed)", racing.undoDescription)
        assertNotNull(racing.session.team(TeamId("rt")), "view has both changes")
        assertNull(racing.undo())
        assertNull(file.repository.teams().singleOrNull { it.id == TeamId("zz") })
        assertNotNull(file.repository.teams().singleOrNull { it.id == TeamId("rt") }, "the other change stays")
    }

    @Test fun savingARecordDeletedInAnotherWindowIsRefused() {
        val other = reopened()
        other.deleteAthlete(ava.id)
        other.deleteEntry(aqRelay.id)
        editor.refresh()
        assertEquals("Ava Adams was deleted in another window, so these changes can't be saved.", editor.saveAthlete(ava.copy(firstName = "Ava")))
        assertEquals("This entry was deleted in another window, so these changes can't be saved.", editor.saveEntry(aqRelay))
        assertNull(file.repository.athletes().singleOrNull { it.id == ava.id }, "not brought back")
        assertNull(editor.saveAthlete(Athlete(editor.newAthleteId(), "New", "Swimmer", Gender.FEMALE, LocalDate(2014, 1, 1), aq.id)), "new records are fine")
        other.refresh()
        assertEquals("Add athlete New Swimmer", other.undoDescription, "one undo list for the meet")
        repeat(3) { assertNull(other.undo()) } // the new athlete, the relay entry, then Ava
        assertNull(editor.saveAthlete(ava.copy(firstName = "Avery")), "it exists again")
    }

    @Test fun followChangesKeepsTheViewInSync() = kotlinx.coroutines.runBlocking {
        val following = launch { editor.followChanges() }
        kotlinx.coroutines.yield()
        reopened().saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        kotlinx.coroutines.withTimeout(5_000) { while (session.team(TeamId("rt")) == null) kotlinx.coroutines.yield() }
        following.cancel()
        assertViewMatchesFile()
    }

    @Test fun aChangeNoticeDuringItsOwnWriteDoesntUpsetUndo() {
        // As in the app's UI tests: the commit's notice reaches the editor before the write returns.
        var editorRef: MeetEditor? = null
        val eager = MeetEditor(object : dev.onemeet.app.edit.MeetStore by RepositoryStore(file.repository) {
            override fun <R> transaction(description: String, body: () -> R): R =
                file.repository.transaction(description, body).also { editorRef?.refresh() }
        })
        editorRef = eager
        eager.saveTeam(Team(TeamId("t1"), "T1", "One"))
        eager.saveTeam(Team(TeamId("t2"), "T2", "Two"))
        assertNull(eager.undo())
        assertEquals("Add team T1 (One)", eager.undoDescription)
        assertEquals("Add team T2 (Two)", eager.redoDescription)
        assertNull(eager.undo())
        assertNull(eager.undoDescription)
        assertNull(eager.redo())
        assertEquals("Add team T1 (One)", eager.undoDescription)
        assertEquals(reopened().undoDescription, eager.undoDescription, "memory and file agree")
    }

    @Test fun theUndoPromptOnlyUndoesItsOwnAction() {
        val other = reopened()
        editor.deleteAthlete(mia.id)
        val notice = editor.lastNotice!!
        assertTrue(editor.isNextUndo(notice))
        other.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        assertTrue(!editor.isNextUndo(notice), "another window acted since")
        other.undo()
        assertTrue(editor.isNextUndo(notice), "back on top")
    }

    @Test fun deletionsAnnounceThemselvesForAnUndoPrompt() {
        editor.saveTeam(Team(TeamId("rt"), "RT", "Riptide"))
        assertNull(editor.lastNotice)
        editor.deleteAthlete(ava.id)
        assertEquals("Deleted Ava Adams", editor.lastNotice!!.notice)
    }

    @Test fun storeFailuresAreReportedAndTheViewStaysInSync() {
        // Bypass the editor's own check so the database constraint fires (and the transaction rolls back).
        val store = object : dev.onemeet.app.edit.MeetStore by RepositoryStore(file.repository) {
            override fun saveTeam(team: Team) = throw IllegalStateException("disk full")
        }
        val failing = MeetEditor(store)
        assertEquals("disk full", failing.saveTeam(Team(TeamId("z"), "ZZ", "Zed")))
        assertNull(failing.session.team(TeamId("z")))
        // A multi-record edit rolls back as a whole.
        val half = object : dev.onemeet.app.edit.MeetStore by RepositoryStore(file.repository) {
            override fun deleteAthlete(id: AthleteId) = throw IllegalStateException("boom")
        }
        val rolling = MeetEditor(half)
        assertEquals("boom", rolling.deleteAthlete(ava.id))
        assertTrue(rolling.session.entries.any { it.id == avaFree.id }, "entry deletion was rolled back")
        assertEquals(file.repository.snapshot().entries.toSet(), rolling.session.entries.toSet())
    }
}

class EntryCandidatesTest {
    private val session = MeetSession(SampleMeet.create())

    @Test fun onlyEligibleAndNotYetEnteredByDefault() {
        val event = session.events.first { session.entryCandidates(it).isNotEmpty() }
        val candidates = session.entryCandidates(event)
        val entered = session.entriesFor(event.id).map { (it.swimmer as Swimmer.Individual).athleteId }.toSet()
        assertTrue(candidates.all { session.isEligible(it, event) && it.id !in entered })
        assertEquals(candidates.sortedBy { it.sortName }, candidates)
        assertEquals(session.athletes.size - entered.size, session.entryCandidates(event, includeIneligible = true).size)
    }

    @Test fun theEntryBeingEditedKeepsItsAthlete() {
        val entry = session.entries.first()
        val athleteId = (entry.swimmer as Swimmer.Individual).athleteId
        val event = session.event(entry.eventId)!!
        assertTrue(session.entryCandidates(event).none { it.id == athleteId })
        assertTrue(session.entryCandidates(event, editing = entry.id).any { it.id == athleteId })
    }
}

class NameFormatTest {
    @Test fun theEditorsNameFormatRenamesSwimmersEverywhere() {
        dev.onemeet.data.MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val athlete = editor.session.athletes.first { it.preferredName == null }
            val entry = editor.session.entries.first { (it.swimmer as? dev.onemeet.core.model.Swimmer.Individual)?.athleteId == athlete.id }
            kotlin.test.assertEquals("${athlete.lastName}, ${athlete.firstName}", editor.session.swimmerName(entry.swimmer))
            editor.nameFormat = dev.onemeet.core.model.NameFormat.FIRST_LAST
            kotlin.test.assertEquals("${athlete.firstName} ${athlete.lastName}", editor.session.swimmerName(entry.swimmer))
            // Still so after an edit rebuilds the session.
            kotlin.test.assertNull(editor.saveAthlete(athlete.copy(lastName = "Zed")))
            kotlin.test.assertEquals("${athlete.firstName} Zed", editor.session.swimmerName(entry.swimmer))
        }
    }
}

class EntryGridTest {
    private val file = dev.onemeet.data.MeetFile.inMemory(SampleMeet.create())
    private val editor = MeetEditor(RepositoryStore(file.repository))
    private val session get() = editor.session

    @kotlin.test.AfterTest fun close() = file.close()

    @Test fun oneSwimmersEntriesAreAddedChangedAndRemovedInOneAction() {
        val entry = session.entries.first { it.swimmer is dev.onemeet.core.model.Swimmer.Individual }
        val athlete = session.athlete((entry.swimmer as dev.onemeet.core.model.Swimmer.Individual).athleteId)!!
        val events = session.gridEvents(athlete)
        kotlin.test.assertTrue(entry.eventId in events.map { it.id })
        val other = events.first { e -> session.individualEntriesOf(athlete.id).none { it.eventId == e.id } }
        val kept = session.individualEntriesOf(athlete.id).filter { it.id != entry.id }
        val wanted = kept.associate { it.eventId to it.seedTime } + (other.id to dev.onemeet.core.time.SwimTime.parse("1:11.00"))
        val before = session.entries.size
        kotlin.test.assertNull(editor.saveAthleteEntries(athlete.id, events.map { it.id }, wanted))
        val now = session.individualEntriesOf(athlete.id)
        kotlin.test.assertEquals(wanted.keys, now.map { it.eventId }.toSet())
        kotlin.test.assertEquals(dev.onemeet.core.time.SwimTime.parse("1:11.00"), now.first { it.eventId == other.id }.seedTime)
        kotlin.test.assertEquals(before, session.entries.size, "one added, one removed")
        kotlin.test.assertEquals("Entries of ${athlete.displayName}", editor.undoDescription)
        kotlin.test.assertNull(editor.undo())
        kotlin.test.assertEquals(before, session.entries.size)
        kotlin.test.assertTrue(session.entries.any { it.id == entry.id }, "undo brings the removed entry back")
        kotlin.test.assertNull(file.verifyHistory())
    }

    @Test fun nothingChangedIsNoAction() {
        val athlete = session.athletes.first()
        val events = session.gridEvents(athlete)
        val current = session.individualEntriesOf(athlete.id).associate { it.eventId to it.seedTime }
        val undo = editor.undoDescription
        kotlin.test.assertNull(editor.saveAthleteEntries(athlete.id, events.map { it.id }, current))
        kotlin.test.assertEquals(undo, editor.undoDescription)
    }

    @Test fun aSwimWithAResultStays() {
        val entry = session.entries.first { it.swimmer is dev.onemeet.core.model.Swimmer.Individual }
        val athleteId = (entry.swimmer as dev.onemeet.core.model.Swimmer.Individual).athleteId
        kotlin.test.assertNull(editor.seedEvents(listOf(entry.eventId), dev.onemeet.core.seeding.SeedingMethod.Standard))
        kotlin.test.assertNull(editor.saveResult(entry.id, dev.onemeet.core.time.SwimTime.parse("1:00.00"), dev.onemeet.core.results.ResultStatus.OK))
        val message = editor.saveAthleteEntries(athleteId, listOf(entry.eventId), emptyMap())
        kotlin.test.assertTrue(message!!.contains("has a result"), message)
        kotlin.test.assertTrue(session.entries.any { it.id == entry.id })
    }

    @Test fun gridEventsAreTheFirstRoundIndividualEventsTheSwimmerFits() {
        val athlete = session.athletes.first()
        val fit = session.gridEvents(athlete)
        kotlin.test.assertTrue(fit.all { !it.isRelay && session.isEligible(athlete, it) || session.individualEntriesOf(athlete.id).any { e -> e.eventId == it.id } })
        kotlin.test.assertTrue(session.gridEvents(athlete, all = true).size > fit.size)
    }
}
