package dev.onemeet.app.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertAny
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import dev.onemeet.app.edit.display
import dev.onemeet.app.App
import dev.onemeet.app.RepositoryStore
import dev.onemeet.app.SampleMeet
import dev.onemeet.app.edit.MeetEditor
import dev.onemeet.core.model.Swimmer
import dev.onemeet.core.model.Team
import dev.onemeet.data.MeetFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drives the real screens and dialogs headless, and checks what ends up in the meet file. */
@OptIn(ExperimentalTestApi::class)
class EditingUiTest {

    private fun withApp(csvFiles: CsvFiles? = null, test: ComposeUiTest.(MeetFile, MeetEditor) -> Unit) = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            setContent { App(editor, csvFiles = csvFiles) }
            test(file, editor)
        }
    }

    private fun ComposeUiTest.type(field: String, text: String) {
        onNodeWithTag(field).performTextClearance()
        onNodeWithTag(field).performTextInput(text)
    }

    @Test fun changesFromAnotherWindowShowUpAndDeletedRecordsAreNotBroughtBack() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val first = MeetEditor(RepositoryStore(file.repository))
            val second = MeetEditor(RepositoryStore(file.repository))
            setContent { App(second) } // the window being looked at
            onNodeWithTag("nav Teams").performClick()

            val team = Team(first.newTeamId(), "NM", "Neo Mariners")
            runOnIdle { assertNull(first.saveTeam(team)) } // made in the other window
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Neo Mariners").fetchSemanticsNodes().isNotEmpty() }

            onNodeWithTag("edit NM").performClick()
            type("Team name", "Neo Mariners SC")
            runOnIdle { assertNull(first.deleteTeam(team.id)) } // deleted there while the form is open here
            onNodeWithTag("save").performClick()
            onNodeWithText("Team NM was deleted in another window, so these changes can't be saved.").assertExists()
            assertNull(file.repository.teams().firstOrNull { it.code == "NM" })
        }
    }

    // --- Sessions ----------------------------------------------------------------------------

    private fun MeetFile.session(number: Int) = repository.sessions().single { it.number == number }
    private fun MeetFile.eventNumbers(session: Int) = session(session).eventIds.map { id -> repository.events().single { it.id == id }.number }

    @Test fun addASessionAndArrangeItsEvents() = withApp { file, _ ->
        onNodeWithTag("nav Sessions").performClick()
        onNodeWithTag("Add session").performClick()
        onNodeWithTag("Session number").assertTextContains("3")
        type("Session name", "Finals")
        type("Day", "2026-12-13")
        type("Warm-up starts", "3:30 pm")
        type("Session starts", "16:30")
        onNodeWithTag("save").performClick()
        onNodeWithText("Session 3: Finals").assertExists()
        assertEquals(kotlinx.datetime.LocalTime(15, 30), file.session(3).warmUpStart)

        onNodeWithTag("Add events").performClick()
        onNodeWithText("Every event is already in a session.").assertExists()
        onNodeWithTag("showScheduled").performClick()
        onNodeWithTag("pick 2").performClick()
        onNodeWithTag("pick 1").performClick()
        onNodeWithTag("save").performClick()
        assertEquals(listOf(1, 2), file.eventNumbers(3), "added in event-number order")
        assertEquals((3..12).toList(), file.eventNumbers(1), "moved out of session 1")

        onNodeWithTag("later 1").performClick()
        assertEquals(listOf(2, 1), file.eventNumbers(3))
        onNodeWithTag("earlier 2").assertIsNotEnabled()
        onNodeWithTag("remove 2").performClick()
        assertEquals(listOf(1), file.eventNumbers(3))
        onNodeWithTag("unscheduled").assertTextEquals("1 event not in a session yet")
        assertNull(file.verifyHistory())
    }

    @Test fun sessionFormShowsTimeProblems() = withApp { file, _ ->
        onNodeWithTag("nav Sessions").performClick()
        onNodeWithTag("session 1").performClick()
        onNodeWithTag("Edit session").performClick()
        type("Session starts", "8:00")
        onNodeWithTag("save").performClick()
        onNodeWithText("The session can't start before warm-up ends").assertExists()
        type("Session starts", "nine")
        onNodeWithTag("save").performClick()
        onNodeWithText("Use a time like 08:30, 17:45 or 5:45 PM").assertExists()
        assertEquals(kotlinx.datetime.LocalTime(9, 0), file.session(1).startTime, "nothing saved")
    }

    @Test fun deletingASessionOffersUndoAndKeepsItsEvents() = withApp { file, _ ->
        onNodeWithTag("nav Sessions").performClick()
        onNodeWithTag("session 2").performClick()
        onNodeWithText("Session 2: Sunday Morning").assertExists()
        onNodeWithTag("Delete session").performClick()
        onNodeWithTag("confirm").performClick()
        assertEquals(listOf(1), file.repository.sessions().map { it.number })
        assertEquals(24, file.repository.events().size, "events stay")
        onNodeWithTag("unscheduled").assertTextEquals("12 events not in a session yet")
        onNodeWithText("Undo").performClick()
        waitForIdle()
        assertEquals((13..24).toList(), file.eventNumbers(2))
    }

    @Test fun renumberEventsInSwimmingOrder() = withApp { file, editor ->
        runOnIdle { editor.moveEventInSession(dev.onemeet.core.model.SessionId("S2"), dev.onemeet.core.model.EventId("E24"), -11) }
        onNodeWithTag("nav Sessions").performClick()
        onNodeWithTag("Renumber events").performClick()
        onNodeWithText("12 events will get a new number. You can undo this.", substring = true).assertExists()
        onNodeWithTag("confirm").performClick()
        assertEquals(13, file.repository.events().single { it.id.value == "E24" }.number)
        assertEquals(24, file.repository.events().single { it.id.value == "E23" }.number)
        onNodeWithTag("Renumber events").performClick()
        onNodeWithText("The events are already numbered in swimming order.").assertExists()
        assertNull(file.verifyHistory())
    }

    @Test fun addSeveralEventsAtOnce() = withApp { file, _ ->
        onNodeWithTag("nav Events").performClick()
        onNodeWithTag("Add several events").performClick()
        type("Age groups", "8&U, 9-10")
        type("Swims", "25 fly, 50 fly")
        onNodeWithTag("seriesPreview").assertTextEquals("Creates 8 events, #25 Girls 8 & Under 25 Yard Butterfly to #32 Boys 9-10 50 Yard Butterfly.")
        onNodeWithTag("Add to session=Session 2").performScrollTo().performClick()
        onNodeWithTag("save").performClick()
        assertEquals(32, file.repository.events().size)
        assertEquals((25..32).toList(), file.eventNumbers(2).takeLast(8))
        assertEquals("Add 8 events (25–32) to session 2", file.repository.batches().last().description)
    }

    @Test fun pickADateFromTheCalendar() = withApp { _, editor ->
        val before = dev.onemeet.app.DateSetting.style
        dev.onemeet.app.DateSetting.style = dev.onemeet.core.time.DateStyle.MONTH_FIRST
        try {
            onNodeWithTag("nav Athletes").performClick()
            onNodeWithTag("Add athlete").performClick()
            type("Birth date", "2014-06-15")
            onNodeWithTag("pick Birth date").performClick()
            onNodeWithTag("datePicker").assertExists()
            onNodeWithTag("pickDate").performClick()
            onNodeWithTag("Birth date").assertTextContains("06/15/2014")
            onNodeWithText("on the age-up date (${editor.session.meet.ageUpDate.let(dev.onemeet.core.time.DateStyle.MONTH_FIRST::format)})", substring = true).assertExists()
        } finally {
            dev.onemeet.app.DateSetting.style = before
        }
    }

    @Test fun highPointSwimmersOnTheScoresScreen() = withApp { _, editor ->
        val event = editor.session.events.first { it.number == 1 }
        runOnIdle {
            assertNull(editor.seedEvents(listOf(event.id), dev.onemeet.core.seeding.SeedingMethod.Standard))
            editor.session.entriesFor(event.id).forEachIndexed { i, e ->
                assertNull(editor.saveResult(e.id, dev.onemeet.core.time.SwimTime(6000 + i * 100), dev.onemeet.core.results.ResultStatus.OK))
            }
        }
        onNodeWithTag("nav Scores").performClick()
        onNodeWithTag("noHighPoint").assertDoesNotExist()
        onNodeWithTag("Show=Head to head").performClick()
        val dual = editor.session.headToHead().first()
        val pair = "${editor.session.team(dual.teamA)!!.code}-${editor.session.team(dual.teamB)!!.code}"
        onNodeWithTag("dualScore $pair").assertTextEquals("${formatPoints(dual.pointsA)} – ${formatPoints(dual.pointsB)}")
        onNodeWithTag("record ${editor.session.team(dual.teamA)!!.code}").assertExists()
        onNodeWithTag("Show=High-point swimmers").performClick()
        val (category, standings) = editor.session.highPoint().first()
        onNodeWithTag("highPoint ${category.label}").assertExists()
        val top = editor.session.athlete(standings.first().athleteId)!!
        onNodeWithTag("hp ${editor.session.nameOf(top)}").assertExists()
        assertEquals(1, standings.first().rank)
    }

    @Test fun makeACombinedEvent() = withApp { file, _ ->
        onNodeWithTag("nav Events").performClick()
        onNodeWithTag("Add event").performClick()
        type("Distance", "50")
        onNodeWithTag("Gender=Mixed").performClick()
        type("Minimum age", "9")
        type("Maximum age", "12")
        onNodeWithTag("Mixed results=Girls and boys placed separately").performScrollTo().performClick()
        onNodeWithTag("Results by age group").performScrollTo()
        type("Results by age group", "9-10, 11-12")
        onNodeWithTag("resultGroupsPreview").performScrollTo()
        onNodeWithTag("resultGroupsPreview").assertTextEquals("Combined event, placed in: Girls 9-10, Boys 9-10, Girls 11-12, Boys 11-12")
        onNodeWithTag("save").performClick()
        val saved = file.repository.events().single { it.gender == dev.onemeet.core.model.EventGender.MIXED && it.distance == 50 }
        assertEquals(4, saved.resultGroups.size)
    }

    @Test fun fillInTheTypicalProgram() = withApp { file, editor ->
        runOnIdle { assertNull(editor.saveMeet(editor.session.meet.copy(type = dev.onemeet.core.model.MeetType.HIGH_SCHOOL))) }
        onNodeWithTag("nav Events").performClick()
        onNodeWithTag("Add several events").performClick()
        onNodeWithTag("program Varsity").performClick()
        onNodeWithTag("seriesPreview").assertTextEquals("Creates 22 events, #25 Women 200 Yard Medley Relay to #46 Men 400 Yard Freestyle Relay.")
        onNodeWithTag("save").performClick()
        assertEquals(6, file.repository.events().count { it.isRelay && it.number >= 25 })
    }

    @Test fun chooseRelaySwimmersAndTheirOrder() = withApp { file, editor ->
        // Prelims of event 1: listed second, so it's on screen.
        val relay = dev.onemeet.core.model.Event(dev.onemeet.core.model.EventId("R"), 1, dev.onemeet.core.model.EventGender.FEMALE, dev.onemeet.core.model.AgeGroup.range(11, 12), 200, dev.onemeet.core.model.Stroke.MEDLEY, isRelay = true, round = dev.onemeet.core.model.Round.PRELIM)
        runOnIdle { assertNull(editor.saveEvent(relay)) }
        val girls = editor.session.athletesOf(dev.onemeet.core.model.TeamId("AQ")).filter { editor.session.fitsRelay(it, relay) }.sortedBy { it.sortName }
        onNodeWithTag("nav Events").performClick()
        onNodeWithTag("eventList").performScrollToIndex(0) // added in code (as by another window), so not selected: scroll up to it
        onNodeWithText("Girls 11-12 200 Yard Medley Relay").performClick()
        onNodeWithTag("Add entry").performClick()
        onNodeWithText("AQ — Aqua Comets").performClick()
        girls.take(5).forEach { // four legs, then an alternate
            onNodeWithTag("Add a swimmer").performScrollTo()
            type("Add a swimmer", it.sortName)
            // The row, not the search box; it can be below the dialog's visible part, so click it by its action.
            onAllNodes(hasText(it.sortName) and androidx.compose.ui.test.hasClickAction() and !androidx.compose.ui.test.hasSetTextAction()).onFirst()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }
        onNodeWithText("Backstroke").assertExists() // medley relays name the legs by stroke
        onNodeWithTag("later ${girls[0].sortName}").performClick()
        onNodeWithTag("switch ${girls[4].sortName}").assertIsNotEnabled()
        onNodeWithTag("remove ${girls[3].sortName}").performClick()
        onNodeWithTag("switch ${girls[4].sortName}").performClick()
        onNodeWithTag("save").performClick()
        val saved = file.repository.entries().single { it.eventId == relay.id }.swimmer as Swimmer.Relay
        assertEquals(listOf(girls[1], girls[0], girls[2], girls[4]).map { it.id }, saved.legs)
        assertEquals(emptyList(), saved.alternates)
        onNodeWithTag("swimmers Aqua Comets 'A'", useUnmergedTree = true).assertTextContains("1) ${girls[1].sortName}", substring = true)
    }

    @Test fun seedAnEventThenEverythingElse() = withApp { file, editor ->
        onNodeWithText("Heat sheet").performClick()
        onNodeWithTag("seedingState").assertTextEquals("Preview: not seeded yet. Seeding fixes these heats and lanes.")
        onNodeWithTag("Seed event").performClick()
        onNodeWithTag("seedingState").assertTextEquals("Seeded: these heats stay as they are until you reseed.")
        assertTrue(file.repository.entries().filter { it.eventId.value == "E1" }.all { it.isSeeded })

        onNodeWithTag("Seed events").performClick()
        onNodeWithTag("seedSummary").assertTextEquals("Seeds 23 events. 1 already seeded stay as they are.")
        onNodeWithTag("Events=Session 2").performClick()
        onNodeWithTag("seedSummary").assertTextEquals("Seeds 12 events.")
        onNodeWithTag("save").performClick()
        val seededEvents = file.repository.entries().filter { it.isSeeded }.map { it.eventId.value }.toSet()
        assertEquals(setOf("E1") + (13..24).map { "E$it" }, seededEvents)
        assertEquals("Seed 12 events", file.repository.batches().last().description)
        runOnIdle { assertNull(editor.undo()) }
        assertEquals(setOf("E1"), file.repository.entries().filter { it.isSeeded }.map { it.eventId.value }.toSet(), "one undo")
    }

    @Test fun purgeTheSelectedEventsSeeding() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { assertNull(editor.seedEvents(listOf(e1, dev.onemeet.core.model.EventId("E2")), dev.onemeet.core.seeding.SeedingMethod.Standard)) }
        onNodeWithTag("Purge").performClick()
        onNodeWithTag("purgeSummary").assertTextEquals("There's nothing to remove.")
        onNodeWithTag("Remove=Results and seeding").performClick()
        onNodeWithTag("purgeSummary").assertTextContains("Removes 0 results (scratches included) and the heats of 1 event.", substring = true)
        onNodeWithTag("save").performClick()
        assertTrue(file.repository.entries().filter { it.eventId == e1 }.none { it.isSeeded })
        assertTrue(file.repository.entries().filter { it.eventId.value == "E2" }.all { it.isSeeded }, "only the selected event")
        assertEquals("Purge results and seeding of event 1", file.repository.batches().last().description)
    }

    @Test fun makingResultsOfficialLocksThemAndMovesOn() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        onNodeWithTag("nav Run").performClick()
        onNodeWithTag("makeOfficial").assertIsNotEnabled()
        runOnIdle {
            editor.session.heats(e1).flatMap { it.lanes }.forEachIndexed { i, l ->
                assertNull(editor.saveResult(l.entry.id, dev.onemeet.core.time.SwimTime(80_00 + i), dev.onemeet.core.results.ResultStatus.OK))
            }
        }
        onNodeWithTag("makeOfficial").assertIsEnabled().performClick()
        assertTrue(file.repository.events().single { it.id == e1 }.official)
        onNodeWithText("Seed this event to fix its heats before entering times.").assertExists() // moved on to event 2
        onNodeWithTag("run ${eventTag(editor.session.event(e1)!!)}").performClick()
        onNodeWithTag("officialMark").assertExists()
        val first = editor.session.swimmerName(editor.session.heats(e1)[0].lanes[0].entry.swimmer)
        onNodeWithTag("time $first").assertIsNotEnabled()
        onNodeWithTag("takeBackOfficial").performClick()
        onNodeWithTag("time $first").assertIsEnabled()
        assertNull(file.verifyHistory())
    }

    @Test fun runAnEventFromTheKeyboard() = withApp { file, editor ->
        onNodeWithTag("nav Run").performClick()
        onNodeWithText("Seed this event to fix its heats before entering times.").assertExists()
        onNodeWithTag("Seed event").performClick()
        val heats = editor.session.heats(dev.onemeet.core.model.EventId("E1"))
        val heat1 = heats[0].lanes.map { editor.session.swimmerName(it.entry.swimmer) }
        // Heat 1: a time for everyone but the last, who doesn't show.
        heat1.forEachIndexed { i, name ->
            val field = onNodeWithTag("time $name")
            field.performClick()
            field.performTextInput(if (i == heat1.lastIndex) "ns" else "${1_20_00 + i * 50}")
            field.performImeAction()
        }
        assertEquals(heat1.size, file.repository.results().size)
        // Enter on the last lane moved on to heat 2.
        val heat2 = heats[1].lanes.map { editor.session.swimmerName(it.entry.swimmer) }
        onNodeWithTag("time ${heat2[0]}").assertIsFocused()
        onNodeWithTag("time ${heat2[0]}").performTextInput("dq 1:00.00")
        onNodeWithTag("time ${heat2[0]}").performImeAction()
        onNodeWithTag("reason ${heat2[0]}").assertIsFocused()
        onNodeWithTag("reason ${heat2[0]}").performTextInput("Did not touch")
        onNodeWithTag("reason ${heat2[0]}").performImeAction()
        val dq = file.repository.results().single { editor.session.swimmerName(it.entry.swimmer) == heat2[0] }
        assertEquals(dev.onemeet.core.results.ResultStatus.DISQUALIFIED, dq.status)
        assertEquals("Did not touch", dq.dqReason)
        onNodeWithTag("time ${heat2[1]}").assertIsFocused()
        onNodeWithTag("time ${heat2[1]}").performTextInput("abc")
        onNodeWithTag("time ${heat2[1]}").performImeAction()
        assertEquals(heat1.size + 1, file.repository.results().size, "not a time: nothing saved")
        onNodeWithTag("heat 1").performClick()
        onNodeWithTag("place ${heat1[0]}", useUnmergedTree = true).assertTextEquals("1")
        onNodeWithTag("place ${heat1.last()}", useUnmergedTree = true).assertTextEquals("")
        runOnIdle { assertEquals("Result DQ 1:00.00 for ${heat2[0]} in event 1", editor.undoDescription) }
        runOnIdle { assertNull(editor.undo()) } // the reason
        runOnIdle { assertNull(editor.undo()) } // the DQ
        assertEquals(heat1.size, file.repository.results().size)
        assertNull(file.verifyHistory())
    }

    @Test fun aNewEventIsSelectedAndShownEvenAboveTheTop() = withApp { file, _ ->
        onNodeWithTag("nav Events").performClick()
        onNodeWithTag("eventList").performScrollToIndex(20) // the list scrolled down
        onNodeWithTag("Add event").performClick()
        type("Event number", "1")
        type("Distance", "50")
        onNodeWithTag("Round=Preliminaries").performClick() // prelims of event 1: first in the list
        onNodeWithTag("save").performClick()
        val added = file.repository.events().single { it.round == dev.onemeet.core.model.Round.PRELIM }
        onNodeWithText("Event 1").assertExists()
        onNodeWithText(added.title(dev.onemeet.core.model.Course.SCY)).assertIsDisplayed()
    }

    @Test fun scoresUpdateAsResultsComeIn() = withApp { _, editor ->
        onNodeWithTag("nav Scores").performClick()
        onNodeWithText("16 places (20-17-16…), relays double. Scored so far: 0 of 24 events.").assertExists()
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle {
            editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard)
            val winner = editor.session.entriesFor(e1).first()
            assertNull(editor.saveResult(winner.id, dev.onemeet.core.time.SwimTime.of(1, 5), dev.onemeet.core.results.ResultStatus.OK))
        }
        val code = editor.session.team(editor.session.entriesFor(e1).first().teamId)!!.code
        onNodeWithTag("points $code", useUnmergedTree = true).assertTextEquals("20")
        onNodeWithTag("Events=Boys").performClick()
        onNodeWithTag("points $code", useUnmergedTree = true).assertTextEquals("0")
    }

    @Test fun scratchAndMoveFromTheEventsScreen() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        val names = editor.session.entriesFor(e1).map { editor.session.swimmerName(it.swimmer) }
        onNodeWithTag("scratch ${names[0]}").performClick()
        onNodeWithText("${names[0]}  (scratched)").assertExists()
        onNodeWithText("Heat sheet").performClick()
        onNodeWithTag("Seed event").performClick()
        onNodeWithText(names[0], substring = true).assertDoesNotExist()
        val seeded = editor.session.heats(e1)
        val first = seeded[0].lanes[0]
        val target = seeded[0].lanes[1] // 8 swimmers left: one heat, so swap two lanes in it
        val mover = editor.session.swimmerName(first.entry.swimmer)
        onNodeWithTag("move $mover").performClick()
        onNodeWithTag("Heat=New heat ${seeded.size + 1}").assertExists()
        onNodeWithTag("lane ${target.lane}").performClick()
        onNodeWithTag("save").performClick()
        val moved = file.repository.entries().single { it.id == first.entry.id }
        assertEquals(seeded[0].number to target.lane, moved.heat to moved.lane)
        assertEquals(first.lane, file.repository.entries().single { it.id == target.entry.id }.lane, "swapped")
    }

    @Test fun createAndSeedFinalsFromTheEventsScreen() = withApp { file, editor ->
        val e1 = editor.session.events.first()
        runOnIdle {
            assertNull(editor.saveEvent(e1.copy(round = dev.onemeet.core.model.Round.PRELIM)))
            editor.seedEvents(listOf(e1.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
            editor.session.entriesFor(e1.id).forEachIndexed { i, e -> editor.saveResult(e.id, dev.onemeet.core.time.SwimTime.of(1, 10 + i), dev.onemeet.core.results.ResultStatus.OK) }
        }
        onNodeWithTag("finalsState").assertTextEquals("No finals yet.")
        onNodeWithTag("Create finals").performClick()
        onNodeWithTag("Finals=A final").performClick()
        onNodeWithTag("save").performClick()
        onNodeWithTag("Seed finals").performClick()
        onNodeWithTag("finalsState").assertTextEquals("Finals: A final, 8 swimmers seeded.")
        val finals = file.repository.events().single { it.round == dev.onemeet.core.model.Round.FINAL }
        assertEquals(8, file.repository.entries().count { it.eventId == finals.id && it.isSeeded })
    }

    @Test fun watchTimesGiveTheOfficialTime() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        onNodeWithTag("nav Run").performClick()
        onNodeWithTag("watchMode").performClick()
        val lanes = editor.session.heats(e1)[0].lanes.map { it.entry }
        val first = editor.session.swimmerName(lanes[0].swimmer)
        val second = editor.session.swimmerName(lanes[1].swimmer)
        onNodeWithTag("watch 1 $first").performClick()
        listOf("1:02.51", "1:02.40", "1:02.33").forEachIndexed { i, t ->
            onNodeWithTag("watch ${i + 1} $first").performTextInput(t)
            onNodeWithTag("watch ${i + 1} $first").performImeAction()
        }
        onNodeWithTag("watch 1 $second").assertIsFocused()
        val saved = file.repository.results().single { it.entry.id == lanes[0].id }
        assertEquals(dev.onemeet.core.time.SwimTime.parse("1:02.40"), saved.time, "the middle of three")
        assertEquals(3, saved.watches.size)
        runOnIdle { assertEquals("Result 1:02.40 for $first in event 1", editor.undoDescription) }
        runOnIdle { assertNull(editor.undo()) }
        assertTrue(file.repository.results().isEmpty(), "one lane, one change: " + file.repository.results().map { it.time to it.watches } + file.repository.batches().takeLast(4).map { it.description })
        // Two watches: the average, thousandths dropped.
        onNodeWithTag("watch 1 $second").performTextInput("1:02.34")
        onNodeWithTag("watch 1 $second").performImeAction()
        onNodeWithTag("watch 2 $second").performTextInput("1:02.37")
        onNodeWithTag("watch 2 $second").performImeAction()
        onNodeWithTag("watch 3 $second").performImeAction()
        assertEquals(dev.onemeet.core.time.SwimTime.parse("1:02.35"), file.repository.results().single().time)
    }

    @Test fun commandPaletteFindsAndRunsAnything() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val navigator = Navigator()
            var printed = false
            setContent { App(editor, navigator = navigator, windowCommands = listOf(Command("Print or save…", "File", "Ctrl+P") { printed = true })) }
            // Ctrl+K from anywhere in the window.
            onNodeWithTag("nav Athletes").performClick()
            onNodeWithTag("athleteSearch").performClick()
            onNodeWithTag("athleteSearch").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.K) } }
            onNodeWithTag("paletteQuery").assertIsFocused()
            onNodeWithTag("paletteQuery").performTextInput("event 13")
            onNodeWithTag("paletteQuery").performKeyInput { pressKey(Key.Enter) }
            onNodeWithText("Event 13", substring = false).assertExists()
            assertEquals(dev.onemeet.app.Screen.EVENTS, navigator.screen)

            runOnIdle { navigator.paletteOpen = true }
            onNodeWithTag("paletteQuery").performTextInput("add team")
            onNodeWithTag("paletteQuery").performKeyInput { pressKey(Key.Enter) }
            onNodeWithTag("Code").assertExists() // the Add team window is open
            onNodeWithText("Cancel").performClick()

            runOnIdle { navigator.paletteOpen = true }
            onNodeWithTag("paletteQuery").performTextInput("print or")
            onNodeWithTag("paletteQuery").performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp); pressKey(Key.Enter) }
            assertTrue(printed, "window commands run too")
        }
    }

    @Test fun pickACommonDqReason() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        onNodeWithTag("nav Run").performClick()
        val name = editor.session.swimmerName(editor.session.heats(e1)[0].lanes[0].entry.swimmer)
        onNodeWithTag("time $name").performClick()
        onNodeWithTag("time $name").performTextInput("dq")
        onNodeWithTag("time $name").performImeAction()
        onNodeWithTag("reasons $name").performClick()
        onNodeWithTag("reason option SW 5.2 Did not touch the wall at the turn or finish").performClick()
        onNodeWithTag("reason $name").performImeAction()
        assertEquals("SW 5.2 Did not touch the wall at the turn or finish", file.repository.results().single().dqReason)
    }

    @Test fun typeARuleNumberForTheReason() = withApp { file, editor ->
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        onNodeWithTag("nav Run").performClick()
        val name = editor.session.swimmerName(editor.session.heats(e1)[0].lanes[0].entry.swimmer)
        onNodeWithTag("time $name").performClick()
        onNodeWithTag("time $name").performTextInput("dq")
        onNodeWithTag("time $name").performImeAction()
        onNodeWithTag("reason $name").performTextInput("10.2.5")
        onNodeWithTag("reason $name").performImeAction()
        assertEquals("SW 10.2.5 Pulled on the lane rope", file.repository.results().single().dqReason)
    }

    @Test fun anAthletesDetailsAndSwims() = withApp { _, editor ->
        val athlete = editor.session.athletes.sortedBy { it.sortName }.first()
        onNodeWithTag("nav Athletes").performClick()
        onNodeWithTag("athlete ${athlete.sortName}").performClick()
        onNodeWithTag("athleteDetail").assertExists()
        editor.session.individualEntriesOf(athlete.id).forEach { e ->
            onNodeWithTag("swim ${editor.session.event(e.eventId)!!.number}").assertExists()
        }
        onNodeWithTag("Edit athlete").performClick()
        onNodeWithTag("First name").assertExists()
    }

    @Test fun checkMeetAndMergeADuplicate() = withApp { file, editor ->
        val original = editor.session.athletes.first()
        runOnIdle { assertNull(editor.saveAthlete(original.copy(id = dev.onemeet.core.model.AthleteId("dup"), registrationId = "X1"))) }
        val before = file.repository.athletes().size
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Check meet").performClick()
        val message = "${original.lastName}, ${original.firstName} appears twice (same birth date)"
        onNodeWithTag("merge $message").performClick()
        onNodeWithTag("save").performClick()
        assertEquals(before - 1, file.repository.athletes().size)
        onNodeWithTag("problem $message").assertDoesNotExist()
    }

    @Test fun checkInFromTheEntriesList() = withApp { file, editor ->
        val e1 = editor.session.events.first()
        runOnIdle { assertNull(editor.saveEvent(e1.copy(checkInRequired = true))) }
        val names = editor.session.entriesFor(e1.id).map { editor.session.swimmerName(it.swimmer) }
        onNodeWithTag("checkInCount", useUnmergedTree = true).assertTextEquals("Checked in: 0 of ${names.size}")
        onNodeWithTag("checkin ${names[0]}").performClick()
        onNodeWithTag("checkInCount", useUnmergedTree = true).assertTextEquals("Checked in: 1 of ${names.size}")
        onNodeWithText("Heat sheet").performClick()
        onNodeWithTag("notCheckedIn").assertExists()
        onNodeWithText("Entries (${names.size})").performClick()
        onNodeWithTag("Check in all").performClick()
        assertTrue(file.repository.entries().filter { it.eventId == e1.id }.all { it.checkedIn })
    }

    @Test fun recordsWindowAndNewRecordFlags() = withApp { file, editor ->
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Records").performClick()
        onNodeWithTag("Add record").performClick()
        type("Minimum age", "")
        type("Maximum age", "10")
        type("Distance", "100")
        type("Time", "1:20.00")
        type("Holder", "Old Holder")
        onNodeWithTag("save").performClick()
        val record = file.repository.records().single()
        assertEquals(dev.onemeet.core.model.AgeGroup.andUnder(10), record.ageGroup)
        onNodeWithTag("record ${record.id.value}").assertExists()
        onNodeWithText("Close").performClick()
        // Event 1 is Girls 10 & Under 100 Yard Freestyle: a 1:15.00 breaks the record.
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        val first = editor.session.heats(e1)[0].lanes[0].entry
        runOnIdle { editor.saveResult(first.id, dev.onemeet.core.time.SwimTime.of(1, 15), dev.onemeet.core.results.ResultStatus.OK) }
        onNodeWithTag("nav Run").performClick()
        onNodeWithTag("newRecord ${editor.session.swimmerName(first.swimmer)}", useUnmergedTree = true).assertTextEquals("New Meet record!")
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Records").performClick()
        onNodeWithTag("broken ${record.id.value}").assertExists()
        onNodeWithTag("Update records").performClick()
        assertEquals(dev.onemeet.core.time.SwimTime.of(1, 15), file.repository.records().single().time)
    }

    /** A [CsvFiles] that "picks" [name] with [text] and remembers the extensions offered. */
    private class FakeFiles(val name: String, val text: String) : CsvFiles {
        var offered: List<String> = emptyList()
        override fun pickCsv(extensions: List<String>): Pair<String, String> { offered = extensions; return name to text }
        override fun saveCsv(suggestedName: String, text: String): String? = null
    }

    @Test fun mastersRecordFilesImport() {
        val files = FakeFiles("INAT.scy", "WOMEN,25-29,100  Y.  FREE,SHEILA TAORMINA, 03-18-95, 57.76")
        withApp(files) { file, _ ->
            onNodeWithTag("nav Meet").performClick()
            onNodeWithTag("Records").performClick()
            onNodeWithTag("Import records").performClick()
            assertTrue("scy" in files.offered && "csv" in files.offered)
            val record = file.repository.records().single()
            assertEquals("National", record.set)
            assertEquals(dev.onemeet.core.model.Course.SCY, record.course)
            onNodeWithText("Imported 1 records from INAT.scy.", substring = true).assertExists()
        }
    }

    @Test fun timeStandardsWindowAndRunScreenFlag() = withApp { file, editor ->
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Time standards").performClick()
        onNodeWithTag("Add standard").performClick()
        type("Standard", "BB")
        type("Maximum age", "10")
        type("Distance", "100")
        type("Time", "1:30.00")
        onNodeWithTag("save").performClick()
        val standard = file.repository.standards().single()
        assertEquals("BB", standard.set)
        onNodeWithTag("standard ${standard.id.value}").assertExists()
        onNodeWithText("Close").performClick()
        val e1 = dev.onemeet.core.model.EventId("E1")
        runOnIdle { editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard) }
        val first = editor.session.heats(e1)[0].lanes[0].entry
        runOnIdle { editor.saveResult(first.id, dev.onemeet.core.time.SwimTime.of(1, 29), dev.onemeet.core.results.ResultStatus.OK) }
        onNodeWithTag("nav Run").performClick()
        onNodeWithTag("standard ${editor.session.swimmerName(first.swimmer)}", useUnmergedTree = true).assertTextEquals("BB")
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Time standards").performClick()
        onNodeWithTag("delete set BB").performClick()
        onNodeWithTag("confirm").performClick()
        assertTrue(file.repository.standards().isEmpty())
    }

    @Test fun sessionsShowTheEstimatedTimeline() = withApp { _, editor ->
        onNodeWithTag("nav Sessions").performClick()
        val s = editor.session.sessions.first()
        val timeline = editor.session.timeline(s)
        onNodeWithTag("sessionEstimate", useUnmergedTree = true)
            .assertTextEquals("Estimated length ${dev.onemeet.core.model.durationText(timeline.totalSeconds)} · ends about ${timeline.endTime(s.startTime!!).display()}")
        val first = editor.session.event(timeline.events.first { it.heats > 0 }.eventId)!!
        onNodeWithTag("eventStart ${eventTag(first)}", useUnmergedTree = true).assertTextEquals("~09:00")
    }

    @Test fun anEventShowsItsSession() = withApp { _, _ ->
        onNodeWithTag("nav Events").performClick()
        onNodeWithText("Girls 10 & Under 100 Yard Freestyle · Timed Finals · Session 1: Saturday Morning").assertExists()
    }

    @Test fun addTeam() = withApp { file, _ ->
        onNodeWithTag("nav Teams").performClick()
        onNodeWithTag("Add team").performClick()
        type("Code", "NM")
        type("Team name", "Neo Mariners")
        onNodeWithTag("save").performClick()
        onNodeWithText("Neo Mariners").assertExists()
        assertEquals("Neo Mariners", file.repository.teams().single { it.code == "NM" }.name)
    }

    @Test fun invalidFormStaysOpenAndSavesNothing() = withApp { file, _ ->
        val before = file.repository.athletes().size
        onNodeWithTag("nav Athletes").performClick()
        onNodeWithTag("Add athlete").performClick()
        type("First name", "Ava")
        onNodeWithTag("save").performClick()
        onNodeWithTag("formError").assertExists()
        onNodeWithText("Last name is required").assertExists()
        onNodeWithText("Choose a team").assertExists()
        assertEquals(before, file.repository.athletes().size)
    }

    @Test fun addAthlete() = withApp { file, _ ->
        onNodeWithTag("nav Athletes").performClick()
        onNodeWithTag("Add athlete").performClick()
        type("First name", "Neo")
        type("Last name", "Zwemmer")
        onNodeWithTag("Gender=F").performClick()
        type("Birth date", "2014-03-01")
        onNodeWithText("Age 12 on the age-up date (2026-12-12)").assertExists()
        onNodeWithText("BS — Bay Sharks").performClick()
        onNodeWithTag("save").performClick()
        onNodeWithTag("athleteSearch").performTextInput("zwem")
        onNodeWithText("Zwemmer, Neo").assertExists()
        assertEquals("BS", file.repository.athletes().single { it.lastName == "Zwemmer" }.teamId.value)
    }

    @Test fun clearingTheSearchShowsTheListFromTheTop() = withApp { _, _ ->
        // Found on a real display: the list stayed anchored on the first match after clearing the search.
        onNodeWithTag("nav Athletes").performClick()
        onNodeWithTag("athleteSearch").performTextInput("chen")
        onNodeWithText("Chen, Emma").assertExists()
        onNodeWithTag("athleteSearch").performTextClearance()
        onNodeWithText("Adams, Ava").assertIsDisplayed()
    }

    @Test fun editMeet() = withApp { file, editor ->
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Edit meet").performClick()
        type("Meet name", "Spring Sprint")
        type("Lanes not used", "1, 8")
        onNodeWithTag("save").performClick()
        onNodeWithText("Spring Sprint").assertExists()
        assertEquals("Spring Sprint", file.repository.meet()!!.name)
        assertEquals(6, editor.session.meet.pool.usableLanes.size)
    }

    @Test fun highPointOptionsInMeetSetup() = withApp { file, editor ->
        onNodeWithTag("nav Meet").performClick()
        onNodeWithTag("Edit meet").performClick()
        onNodeWithTag("High-point relays=${dev.onemeet.core.scoring.HighPointRelays.FULL.label}").performScrollTo().performClick()
        onNodeWithTag("High-point age groups").performScrollTo()
        type("High-point age groups", "10&U, 11-12")
        onNodeWithTag("save").performClick()
        waitForIdle()
        val meet = file.repository.meet()!!
        assertEquals(dev.onemeet.core.scoring.HighPointRelays.FULL, meet.highPointRelays)
        assertEquals(listOf("10 & Under", "11-12"), meet.highPointAgeGroups.map { it.label })
        assertEquals(dev.onemeet.core.scoring.HighPointRelays.FULL, editor.session.meet.highPointRelays)
    }

    @Test fun addEventShowsLiveTitleAndSelectsIt() = withApp { file, _ ->
        onNodeWithTag("Add event").performClick()
        onNodeWithTag("Event number").assertExists()
        type("Distance", "200")
        onNodeWithTag("Type=Relay").performClick()
        onNodeWithTag("Stroke=Medley Relay").performClick()
        onNodeWithTag("Gender=Mixed").performClick()
        onNodeWithText("Shown as: Mixed 200 Yard Medley Relay").assertExists()
        onNodeWithTag("save").performClick()
        onNodeWithText("Event 25").assertExists()
        assertTrue(file.repository.events().any { it.number == 25 && it.isRelay })
    }

    @Test fun duplicateEventNumberIsExplainedInTheDialog() = withApp { file, _ ->
        onNodeWithTag("Add event").performClick()
        type("Event number", "1")
        type("Distance", "50")
        onNodeWithTag("save").performClick()
        onNodeWithTag("formError").assertExists()
        assertEquals(24, file.repository.events().size)
    }

    @Test fun addEntryWarnsAboutIneligibleAthleteButAllowsIt() = withApp { file, editor ->
        val event = editor.session.events.first() // Girls 10 & Under
        val boy = editor.session.athletes.first { !editor.session.isEligible(it, event) && it.gender.code == 'M' }
        onNodeWithTag("Add entry").performClick()
        onAllNodesWithText(boy.sortName).fetchSemanticsNodes().let { assertTrue(it.isEmpty(), "ineligible athletes hidden by default") }
        onNodeWithTag("showAllAthletes").performClick()
        onAllNodesWithText(boy.sortName).onFirst().performClick()
        type("Seed time", "10234")
        onNodeWithTag("entryWarning", useUnmergedTree = true).assertExists()
        onNodeWithTag("save").performClick()
        waitForIdle()
        val saved = file.repository.entries().single { (it.swimmer as? Swimmer.Individual)?.athleteId == boy.id && it.eventId == event.id }
        assertEquals("1:02.34", saved.seedTime!!.format())
    }

    @Test fun removeEntryAfterConfirming() = withApp { file, editor ->
        val event = editor.session.events.first()
        val entry = editor.session.entriesFor(event.id).minBy { editor.session.swimmerName(it.swimmer) }
        val name = editor.session.swimmerName(entry.swimmer)
        onNodeWithTag("delete $name").performClick()
        onNodeWithTag("confirm").performClick()
        waitForIdle()
        assertTrue(file.repository.entries().none { it.id == entry.id })
        onNodeWithText("Entries (${editor.session.entriesFor(event.id).size})").assertExists()
    }

    @Test fun enterSavesAndEscapeCancels() = withApp { file, _ ->
        onNodeWithTag("nav Teams").performClick()
        onNodeWithTag("Add team").performClick()
        type("Code", "KB")
        type("Team name", "Keyboard Club")
        onNodeWithTag("Team name").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertTrue(file.repository.teams().any { it.code == "KB" }, "Enter saved the dialog")
        onAllNodesWithText("Add team").fetchSemanticsNodes().let { assertTrue(it.size == 1, "dialog closed") }

        onNodeWithTag("edit KB").performClick()
        type("Team name", "Not saved")
        onNodeWithTag("Team name").performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        onAllNodesWithText("Edit team").fetchSemanticsNodes().let { assertTrue(it.isEmpty(), "Escape closed the dialog") }
        assertEquals("Keyboard Club", file.repository.teams().single { it.code == "KB" }.name)
    }

    @Test fun deletingOffersUndo() = withApp { file, editor ->
        val event = editor.session.events.first()
        val entry = editor.session.entriesFor(event.id).minBy { editor.session.swimmerName(it.swimmer) }
        val name = editor.session.swimmerName(entry.swimmer)
        onNodeWithTag("delete $name").performClick()
        onNodeWithTag("confirm").performClick()
        onNodeWithText("Removed $name from event ${event.number}").assertExists()
        assertTrue(file.repository.entries().none { it.id == entry.id })
        onNodeWithText("Undo").performClick()
        waitForIdle()
        assertTrue(file.repository.entries().any { it.id == entry.id }, "Undo in the prompt restored the entry")
        assertEquals("Remove $name from event ${event.number}", editor.redoDescription)
    }

    @Test fun dialogsAreTrackedSoUndoShortcutsCanBeDisabled() = withApp { _, _ ->
        assertEquals(false, OpenDialogs.any)
        onNodeWithTag("nav Teams").performClick()
        onNodeWithTag("Add team").performClick()
        waitForIdle()
        onNodeWithTag("Code").assertExists()
        assertEquals(true, OpenDialogs.any)
        onNodeWithText("Cancel").performClick()
        waitForIdle()
        assertEquals(false, OpenDialogs.any)
    }

    @Test fun cancelLeavesTheMeetUnchanged() = withApp { file, _ ->
        val before = file.repository.snapshot()
        onNodeWithTag("nav Teams").performClick()
        onNodeWithTag("edit AQ").performClick()
        type("Team name", "Changed")
        onNodeWithText("Cancel").performClick()
        assertEquals(before, file.repository.snapshot())
    }

    @Test fun teamWithAthletesExplainsWhyItCannotBeDeleted() = withApp { file, _ ->
        onNodeWithTag("nav Teams").performClick()
        onNodeWithTag("delete AQ").performClick()
        onNode(hasText("Move them to another team", substring = true)).assertExists()
        onNodeWithText("OK").performClick()
        assertTrue(file.repository.teams().any { it.code == "AQ" })
    }

    @Test fun deleteEventSelectsTheNextOne() = withApp { file, editor ->
        onNodeWithTag("Delete event").performClick()
        onNodeWithTag("confirm").performClick()
        onNodeWithText("Event 2").assertExists()
        assertNull(file.repository.events().firstOrNull { it.number == 1 })
        assertEquals(23, editor.session.events.size)
    }
}

@OptIn(ExperimentalTestApi::class)
class NewMeetUiTest {
    @Test fun newMeetOpensSetupOnceAndStartsEmpty() = runComposeUiTest {
        val meet = dev.onemeet.app.MeetController.emptyMeet(java.nio.file.Path.of("Spring Open.onemeet"), kotlinx.datetime.LocalDate(2027, 3, 6))
        MeetFile.inMemory(dev.onemeet.core.model.MeetSnapshot(meet)).use { file ->
            setContent { App(MeetEditor(RepositoryStore(file.repository)), startWithSetup = true) }
            onNodeWithText("Meet setup").assertExists()
            onNodeWithText("Cancel").performClick()
            onNodeWithTag("nav Events").performClick()
            onNodeWithText("No events yet. Click Add event to create one.").assertExists()
            onNodeWithTag("nav Meet").performClick()
            onAllNodesWithText("Meet setup").fetchSemanticsNodes().let { assertTrue(it.isEmpty(), "setup opens only once") }
        }
    }
}

@OptIn(ExperimentalTestApi::class)
class RestoreBackupDialogTest {
    @Test fun restoreIsEnabledOnceABackupIsChosen() = runComposeUiTest {
        var restored: Int? = null
        setContent {
            RestoreBackupDialog(
                listOf(BackupChoice("Today at 09:35:00", "after change 12 · 40 KB"), BackupChoice("Today at 09:30:00", "after change 9 · 39 KB")),
                onRestore = { restored = it }, onOpenFolder = {}, onDismiss = {},
            )
        }
        onNodeWithTag("restore").assertIsNotEnabled()
        onNodeWithTag("backup 1").performClick()
        onNodeWithTag("restore").assertIsEnabled().performClick()
        assertEquals(1, restored)
    }

    @Test fun saysSoWhenThereAreNoBackups() = runComposeUiTest {
        setContent { RestoreBackupDialog(emptyList(), {}, {}, {}) }
        onNodeWithText("There are no backups of this meet yet.").assertExists()
    }
}

@OptIn(ExperimentalTestApi::class)
class BackupSettingsDialogTest {
    @Test fun editsAndValidatesTheSettings() = runComposeUiTest {
        var saved: dev.onemeet.app.BackupSettings? = null
        var closed = false
        setContent {
            BackupSettingsDialog(
                settings = dev.onemeet.app.BackupSettings(),
                localFolder = "/home/c/.local/share/OneMeet/backups",
                onChooseFolder = { "/media/usb" },
                onSave = { saved = it },
                onClose = { closed = true },
            )
        }
        onNodeWithTag("secondBackupFolder").assertTextEquals("None")
        onNodeWithTag("Minutes between backups").performTextClearance()
        onNodeWithTag("Minutes between backups").performTextInput("0")
        onNodeWithTag("save").performClick()
        onNodeWithText("Enter a number of minutes from 1 to 60").assertExists()
        assertNull(saved)

        onNodeWithTag("Minutes between backups").performTextClearance()
        onNodeWithTag("Minutes between backups").performTextInput("2")
        onNodeWithTag("chooseSecondFolder").performClick()
        onNodeWithTag("secondBackupFolder").assertTextEquals("/media/usb")
        onNodeWithTag("save").performClick()
        assertEquals(dev.onemeet.app.BackupSettings(2, 20, "/media/usb"), saved)
        assertTrue(closed)
    }

    @Test fun theSecondFolderCanBeRemoved() = runComposeUiTest {
        var saved: dev.onemeet.app.BackupSettings? = null
        setContent {
            BackupSettingsDialog(dev.onemeet.app.BackupSettings(secondFolder = "E:\\"), "C:\\backups", { null }, { saved = it }, {})
        }
        onNodeWithTag("chooseSecondFolder").performClick() // cancelled: unchanged
        onNodeWithTag("secondBackupFolder").assertTextEquals("E:\\")
        onNodeWithTag("removeSecondFolder").performClick()
        onNodeWithTag("save").performClick()
        assertNull(saved!!.secondFolder)
    }
}

@OptIn(ExperimentalTestApi::class)
class PrintDialogTest {
    @Test fun choosesTheReportAndWhatToPrint() = runComposeUiTest {
        val session = dev.onemeet.app.MeetSession(SampleMeet.create())
        var printed: dev.onemeet.app.reports.ReportRequest? = null
        var saved: Pair<dev.onemeet.app.reports.ReportRequest, dev.onemeet.app.reports.ReportFormat>? = null
        setContent { PrintDialog(session, onPrint = { printed = it }, onSave = { r, f -> saved = r to f }, onDismiss = {}) }
        onNodeWithTag("Seeding=Circle seed fastest 3 heats").performClick()
        onNodeWithTag("Events=Session 2").performClick()
        onNodeWithTag("print").performClick()
        assertEquals(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.HEAT_SHEET, dev.onemeet.core.model.SessionId("S2"), circleSeed = true), printed)
        onNodeWithTag("Report=Psych Sheet").performClick()
        onNodeWithTag("Seeding=Standard").assertDoesNotExist()
        onNodeWithTag("saveReport").assertTextEquals("Save as PDF…").performClick()
        val psych = dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.PSYCH_SHEET, dev.onemeet.core.model.SessionId("S2"))
        assertEquals(psych to dev.onemeet.app.reports.ReportFormat.PDF, saved, "seeding only applies to heat sheets")
        onNodeWithTag("Save as=Web page").performClick()
        onNodeWithTag("saveReport").assertTextEquals("Save as web page…").performClick()
        assertEquals(psych to dev.onemeet.app.reports.ReportFormat.HTML, saved)
        onNodeWithTag("Save as=Spreadsheet (CSV)").performClick()
        onNodeWithTag("saveReport").assertTextEquals("Save as spreadsheet…")
    }
}

@OptIn(ExperimentalTestApi::class)
class PrintOneEventTest {
    @Test fun printsOneEventByNumber() = runComposeUiTest {
        val session = dev.onemeet.app.MeetSession(SampleMeet.create())
        var printed: dev.onemeet.app.reports.ReportRequest? = null
        setContent { PrintDialog(session, onPrint = { printed = it }, onSave = { _, _ -> }, onDismiss = {}) }
        onNodeWithTag("Report=Results").performClick()
        onNodeWithTag("Events=One event").performClick()
        onNodeWithTag("print").assertIsNotEnabled()
        onNodeWithTag("Event number").performTextInput("99")
        onNodeWithText("There's no event 99").assertExists()
        onNodeWithTag("print").assertIsNotEnabled()
        onNodeWithTag("Event number").performTextClearance()
        onNodeWithTag("Event number").performTextInput("3")
        onNodeWithTag("printEventTitle").assertTextEquals("Girls 11-12 100 Yard Freestyle")
        onNodeWithTag("print").assertIsEnabled().performClick()
        assertEquals(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS, eventNumber = 3), printed)
        // Reports of the whole meet don't offer a choice of events.
        onNodeWithTag("Report=Team Scores").performClick()
        onNodeWithTag("Events=One event").assertDoesNotExist()
        onNodeWithTag("print").assertIsEnabled()
    }

    @Test fun startsWithWhatTheScreenAskedFor() = runComposeUiTest {
        val session = dev.onemeet.app.MeetSession(SampleMeet.create())
        var printed: dev.onemeet.app.reports.ReportRequest? = null
        val asked = dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS, eventNumber = 5)
        setContent { PrintDialog(session, onPrint = { printed = it }, onSave = { _, _ -> }, onDismiss = {}, initial = asked) }
        onNodeWithTag("Event number").assertTextContains("5")
        onNodeWithTag("print").performClick()
        assertEquals(asked, printed)
    }

    @Test fun theRunScreenPrintsTheEventsResults() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val e1 = dev.onemeet.core.model.EventId("E1")
            editor.seedEvents(listOf(e1), dev.onemeet.core.seeding.SeedingMethod.Standard)
            var asked: dev.onemeet.app.reports.ReportRequest? = null
            setContent { dev.onemeet.app.App(editor, print = { asked = it }) }
            onNodeWithTag("nav Run").performClick()
            onNodeWithTag("printEventResults").assertIsNotEnabled()
            runOnIdle {
                val lane = editor.session.heats(e1).first().lanes.first()
                assertNull(editor.saveResult(lane.entry.id, dev.onemeet.core.time.SwimTime(80_00), dev.onemeet.core.results.ResultStatus.OK))
            }
            onNodeWithTag("printEventResults").assertIsEnabled().performClick()
            assertEquals(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS, eventNumber = 1), asked)
            onNodeWithTag("nav Events").performClick()
            onNodeWithTag("printEvent").performClick()
            assertEquals(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.RESULTS, eventNumber = 1), asked, "event 1 is selected and has results")
        }
    }
}

@OptIn(ExperimentalTestApi::class)
class PrintPreviewTest {
    private class FakePages(override val pageCount: Int) : PagePreview {
        override val aspectRatio = 8.5f / 11f
        override suspend fun render(index: Int) = androidx.compose.ui.graphics.ImageBitmap(85, 110)
    }

    @Test fun previewKeepsTheChoices() = runComposeUiTest {
        val session = dev.onemeet.app.MeetSession(SampleMeet.create())
        var previewed: Pair<dev.onemeet.app.reports.ReportRequest, dev.onemeet.app.reports.ReportFormat>? = null
        setContent { PrintDialog(session, onPrint = {}, onSave = { _, _ -> }, onDismiss = {}, onPreview = { r, f -> previewed = r to f }) }
        onNodeWithTag("Report=Psych Sheet").performClick()
        onNodeWithTag("Save as=Web page").performClick()
        onNodeWithTag("preview").performClick()
        assertEquals(dev.onemeet.app.reports.ReportRequest(dev.onemeet.app.reports.ReportKind.PSYCH_SHEET) to dev.onemeet.app.reports.ReportFormat.HTML, previewed)
    }

    @Test fun noPreviewButtonWithoutAPreview() = runComposeUiTest {
        setContent { PrintDialog(dev.onemeet.app.MeetSession(SampleMeet.create()), onPrint = {}, onSave = { _, _ -> }, onDismiss = {}) }
        onNodeWithTag("preview").assertDoesNotExist()
    }

    @Test fun showsThePagesThenPrintsSavesOrGoesBack() = runComposeUiTest {
        var done = ""
        setContent {
            PrintPreviewDialog(
                "Heat Sheet · Session 1", FakePages(3), "Save as PDF…",
                onPrint = { done = "print" }, onSave = { done = "save" }, onBack = { done = "back" },
            )
        }
        onNodeWithTag("previewPages").assertTextEquals("Page 1 of 3")
        onNodeWithTag("previewPage 1").assertExists()
        onNodeWithText("Preview: Heat Sheet · Session 1").assertExists()
        onNodeWithTag("previewSave").assertTextEquals("Save as PDF…").performClick()
        assertEquals("save", done)
        onNodeWithTag("previewPrint").performClick()
        assertEquals("print", done)
        onNodeWithTag("previewBack").performClick()
        assertEquals("back", done)
        done = ""
        onNodeWithTag("previewPageList").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Escape) }
        assertEquals("back", done, "Escape goes back")
    }

    @Test fun aWebPageSaysWhatItLeavesOut() = runComposeUiTest {
        setContent {
            PrintPreviewDialog("Results", FakePages(1), saveLabel(dev.onemeet.app.reports.ReportFormat.HTML), {}, {}, {}, note = previewNote(dev.onemeet.app.reports.ReportFormat.HTML))
        }
        onNodeWithTag("previewPages").assertTextEquals("1 page")
        onNodeWithTag("previewSave").assertTextEquals("Save as web page…")
        onNodeWithTag("previewNote").assertTextContains("without page breaks", substring = true)
    }
}

@OptIn(ExperimentalTestApi::class)
class ImportDialogTest {
    @Test fun showsWhatWillChange() = runComposeUiTest {
        val plan = dev.onemeet.app.edit.ImportPlan(
            "NM.hy3", listOf(dev.onemeet.core.model.Team(dev.onemeet.core.model.TeamId("t"), "NM", "Neo Mariners")), emptyList(), 3,
            emptyList(), emptyList(), 2, listOf("Novak, Nina: no #40 Girls 11-12 400 IM in this meet"),
        )
        var imported = false
        setContent { ImportDialog(plan, onImport = { imported = true }, onDismiss = {}) }
        onNodeWithTag("importSummary").assertTextEquals(
            "New teams: NM (Neo Mariners)\nNew swimmers: 0 (3 already in the meet)\nNew entries: 0\nEntries already in the meet as in the file: 2",
        )
        onNodeWithTag("importSkipped").assertTextEquals("Novak, Nina: no #40 Girls 11-12 400 IM in this meet")
        onNodeWithTag("import").performClick()
        assertTrue(imported)
    }
}

@OptIn(ExperimentalTestApi::class)
class EventImportDialogTest {
    @Test fun showsTheEventsToAdd() = runComposeUiTest {
        val meet = dev.onemeet.core.model.Meet("T", kotlinx.datetime.LocalDate(2026, 12, 5), course = dev.onemeet.core.model.Course.SCY, pool = dev.onemeet.core.model.PoolConfig(8))
        val sch = dev.onemeet.core.io.HytekSchedule.read(
            "1;Female 9-10 50 SC Meter Freestyle;1;F;0;109;50;A;I;F\n2;Open / Male 9-10 50 SC Meter Freestyle;1;M;0;109;50;A;I;F\n2;Again;1;M;0;109;50;A;I;F\n",
        )
        var n = 0
        val plan = dev.onemeet.app.edit.EventImport.plan(dev.onemeet.app.MeetSession(dev.onemeet.core.model.MeetSnapshot(meet)), sch, "generic.sch") { "e${++n}" }
        var imported = false
        setContent { dev.onemeet.app.ui.EventImportDialog(plan, meet.course, onImport = { imported = true }, onDismiss = {}) }
        onNodeWithTag("importSummary").assertTextEquals("New events: 2")
        onNodeWithTag("importEvents").assertTextEquals("#1  Girls 9-10 50 Yard Freestyle\n#2  Boys 9-10 50 Yard Freestyle")
        onNodeWithTag("importSkipped").assertTextEquals("Event 2 Again: the file has this event twice")
        onNodeWithTag("importNote").assertTextEquals(
            "The event names in the file are for SCM, but this meet is SCY. Distances are added as they are; change the meet's course in Edit meet if it's wrong.",
        )
        onNodeWithTag("import").performClick()
        assertTrue(imported)
    }
}

@OptIn(ExperimentalTestApi::class)
class PreferencesDialogTest {
    @Test fun choosesAndSavesPreferences() = runComposeUiTest {
        var saved: dev.onemeet.app.AppPreferences? = null
        var closed = false
        setContent { PreferencesDialog(dev.onemeet.app.AppPreferences(), { saved = it }) { closed = true } }
        onNodeWithTag("Names=First Last").performClick()
        onNodeWithTag("Colours=Dark").performClick()
        onNodeWithTag("Course=LCM").performClick()
        onNodeWithTag("Lanes=10").performClick()
        onNodeWithTag("Dates=12/31/2026").performClick()
        onNodeWithTag("save").performClick()
        assertEquals(
            dev.onemeet.app.AppPreferences(dev.onemeet.core.model.NameFormat.FIRST_LAST, dev.onemeet.app.ThemeChoice.DARK, dev.onemeet.core.model.Course.LCM, 10, dev.onemeet.core.time.DateStyle.MONTH_FIRST),
            saved,
        )
        assertTrue(closed)
    }
}

@OptIn(ExperimentalTestApi::class)
class RecordHistoryButtonsTest {
    @Test fun athleteAndEntryHistoryButtonsAskForTheirRecord() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val asked = mutableListOf<HistoryRequest>()
            setContent { App(editor, recordHistory = { asked += it }) }
            val athlete = editor.session.athletes.sortedBy { it.sortName }.first()
            onNodeWithTag("nav Athletes").performClick()
            onNodeWithTag("athlete ${athlete.sortName}").performClick()
            onNodeWithTag("Athlete history").performClick()
            assertEquals(HistoryRequest.OfAthlete(athlete.id, athlete.sortName), asked.last())

            onNodeWithTag("nav Events").performClick()
            val e1 = editor.session.events.first { it.number == 1 }
            val entry = editor.session.entriesFor(e1.id).first()
            val name = editor.session.swimmerName(entry.swimmer)
            onNodeWithTag("history $name").performClick()
            assertEquals(HistoryRequest.OfEntry(entry.id, "$name in event 1"), asked.last())
        }
    }
}

@OptIn(ExperimentalTestApi::class)
class EntryGridUiTest {
    @Test fun typingSeedTimesEntersTheSwimmer() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            setContent { App(editor) }
            onNodeWithTag("nav Athletes").performClick()
            onNodeWithTag("Entry grid").performClick()
            val athlete = editor.session.searchAthletes("").first()
            val open = editor.session.gridEvents(athlete).first { e -> editor.session.individualEntriesOf(athlete.id).none { it.eventId == e.id } }
            onNodeWithTag("grid seed ${open.number}").performTextInput("fast")
            onNodeWithTag("save").performClick()
            onNodeWithTag("formError").assertExists()
            onNodeWithTag("grid seed ${open.number}").performTextClearance()
            onNodeWithTag("grid seed ${open.number}").performTextInput("1:09.50")
            onNodeWithTag("saveNext").performClick()
            val entry = editor.session.individualEntriesOf(athlete.id).single { it.eventId == open.id }
            assertEquals(dev.onemeet.core.time.SwimTime.parse("1:09.50"), entry.seedTime)
            // The next swimmer is shown.
            val next = editor.session.searchAthletes("")[1]
            onNodeWithTag("gridAthleteName").assertTextEquals(editor.session.nameOf(next))
        }
    }
}

@OptIn(ExperimentalTestApi::class)
class AthleteEventsUiTest {
    @Test fun addAndRemoveASwimFromTheAthletePanel() = runComposeUiTest {
        MeetFile.inMemory(SampleMeet.create()).use { file ->
            val editor = MeetEditor(RepositoryStore(file.repository))
            val athlete = editor.session.searchAthletes("").first()
            val open = editor.session.gridEvents(athlete).first { e -> editor.session.individualEntriesOf(athlete.id).none { it.eventId == e.id } }
            editor.seedEvents(listOf(open.id), dev.onemeet.core.seeding.SeedingMethod.Standard)
            setContent { App(editor) }
            onNodeWithTag("nav Athletes").performClick()
            onNodeWithTag("athleteSearch").performTextInput(athlete.lastName)
            onNodeWithTag("athlete ${athlete.sortName}").performClick()
            onNodeWithTag("Add to event").performClick()
            onNodeWithTag("pick event ${open.number}").performScrollTo().performClick()
            onNodeWithTag("Seed time").performTextInput("1:09.50")
            onAllNodesWithTag("addWarning").assertAny(androidx.compose.ui.test.hasText("is seeded", substring = true))
            onNodeWithTag("save").performClick()
            val entry = editor.session.individualEntriesOf(athlete.id).single { it.eventId == open.id }
            assertEquals(dev.onemeet.core.time.SwimTime.parse("1:09.50"), entry.seedTime)
            assertTrue(!editor.session.isSeeded(open.id), "adding cleared the seeding")

            onNodeWithTag("remove swim ${open.number}").performScrollTo().performClick()
            assertTrue(editor.session.individualEntriesOf(athlete.id).none { it.eventId == open.id })
        }
    }
}
