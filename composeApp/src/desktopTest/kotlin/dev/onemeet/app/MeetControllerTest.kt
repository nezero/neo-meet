package dev.onemeet.app

import dev.onemeet.data.MeetFile
import java.nio.file.Path
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class MeetControllerTest {
    private val dir: Path = createTempDirectory("onemeet-app-test")
    private val store = InMemoryRecentMeets()
    private val controller = MeetController(store)

    @AfterTest fun cleanUp() {
        controller.closeMeet()
        dir.deleteRecursively()
    }

    private fun meetPath(name: String) = dir.resolve("$name.onemeet").toAbsolutePath()

    @Test fun startsWithNoMeet() {
        assertNull(controller.session)
        assertEquals("One Meet", controller.title)
    }

    @Test fun createFromSampleWritesFileAndOpensIt() {
        val path = meetPath("sample")
        controller.createFromSample(path)
        assertTrue(path.exists())
        assertEquals(SampleMeet.create().entries.size, controller.session!!.entries.size)
        assertEquals("sample.onemeet — One Meet", controller.title)
        assertEquals(listOf(path), controller.recent)
    }

    @Test fun reopenLastRestoresTheMeetInANewController() {
        val path = meetPath("persisted")
        controller.createFromSample(path)
        controller.closeMeet()

        val next = MeetController(store)
        next.reopenLast()
        assertNotNull(next.session)
        assertEquals(SampleMeet.create().athletes.toSet(), next.session!!.athletes.toSet())
        next.closeMeet()
    }

    @Test fun aSecondWindowsEditorStaysInSyncWithTheFirst() {
        assertNull(controller.newEditor(), "no meet open")
        controller.createFromSample(meetPath("two windows"))
        val first = controller.editor!!
        val second = controller.newEditor()!!
        val athlete = second.session.athletes.first()
        assertNull(second.deleteAthlete(athlete.id))
        assertTrue(first.refresh())
        assertNull(first.session.athlete(athlete.id))
        assertEquals("Delete athlete ${athlete.displayName}", first.undoDescription)
        assertNull(first.undo())
        second.refresh()
        assertNotNull(second.session.athlete(athlete.id))
        assertNull(controller.file!!.verifyHistory())
    }

    @Test fun reopenLastIgnoresMissingFile() {
        val next = MeetController(InMemoryRecentMeets(listOf(meetPath("gone"))))
        next.reopenLast()
        assertNull(next.session)
        assertNull(next.error)
    }

    @Test fun openingGarbageReportsErrorAndKeepsCurrentMeet() {
        val good = meetPath("good")
        controller.createFromSample(good)
        val bad = meetPath("bad").also { it.writeText("not a meet") }

        controller.open(bad)
        assertTrue(controller.error!!.contains("not a One Meet file"))
        assertEquals(good, controller.file!!.path)
        assertEquals(listOf(good), controller.recent)

        controller.dismissError()
        assertNull(controller.error)
    }

    @Test fun openingMissingFileRemovesItFromRecent() {
        val missing = meetPath("missing")
        val c = MeetController(InMemoryRecentMeets(listOf(missing)))
        c.open(missing)
        assertNotNull(c.error)
        assertEquals(emptyList(), c.recent)
    }

    @Test fun newMeetsUseThePreferredCourseAndLanes() {
        val prefs = InMemoryAppPreferences()
        val c = MeetController(InMemoryRecentMeets(), preferencesStore = prefs)
        try {
            c.updatePreferences(AppPreferences(defaultCourse = dev.onemeet.core.model.Course.LCM, defaultLanes = 10))
            assertEquals(10, prefs.load().defaultLanes, "kept for next time")
            c.createEmpty(meetPath("Long Course"), kotlinx.datetime.LocalDate(2027, 3, 6))
            val meet = c.session!!.meet
            assertEquals(dev.onemeet.core.model.Course.LCM, meet.course)
            assertEquals(10, meet.pool.laneCount)
        } finally {
            c.closeMeet()
        }
    }

    @Test fun osPreferencesStoreKeepsPreferences() {
        val node = Preferences.userRoot().node("dev/onemeet/test-${UUID.randomUUID()}")
        try {
            val store = OsAppPreferences(node, country = "")
            assertEquals(AppPreferences(), store.load())
            assertEquals(dev.onemeet.core.time.DateStyle.MONTH_FIRST, OsAppPreferences(node, country = "US").load().dateStyle, "until chosen, the country's style")
            val prefs = AppPreferences(dev.onemeet.core.model.NameFormat.FIRST_LAST, ThemeChoice.DARK, dev.onemeet.core.model.Course.SCM, 6, dev.onemeet.core.time.DateStyle.DAY_FIRST)
            store.save(prefs)
            assertEquals(prefs, OsAppPreferences(node).load())
            node.put("theme", "PURPLE")
            node.putInt("defaultLanes", 40)
            assertEquals(prefs.copy(theme = ThemeChoice.SYSTEM, defaultLanes = 8), store.load(), "broken values fall back to the defaults")
        } finally {
            node.removeNode()
        }
    }

    @Test fun createEmptyMeetIsNamedAfterTheFileAndFlaggedNew() {
        val path = meetPath("Spring Open")
        controller.createEmpty(path, kotlinx.datetime.LocalDate(2027, 3, 6))
        val session = controller.session!!
        assertEquals("Spring Open", session.meet.name)
        assertEquals(kotlinx.datetime.LocalDate(2027, 3, 6), session.meet.startDate)
        assertTrue(session.events.isEmpty() && session.teams.isEmpty())
        assertTrue(controller.isNewMeet)
        controller.open(path)
        assertEquals(false, controller.isNewMeet, "reopening is not a new meet")
    }

    @Test fun editsThroughTheControllerReachTheFile() {
        val path = meetPath("edited")
        controller.createEmpty(path)
        val editor = controller.editor!!
        assertNull(editor.saveTeam(dev.onemeet.core.model.Team(editor.newTeamId(), "NM", "Neo Mariners")))
        controller.closeMeet()
        MeetFile.open(path).use { assertEquals(listOf("NM"), it.repository.teams().map { t -> t.code }) }
    }

    @Test fun createRefusesToOverwrite() {
        val path = meetPath("exists")
        controller.createFromSample(path)
        controller.closeMeet()
        controller.createFromSample(path)
        assertTrue(controller.error!!.contains("already exists"))
        assertNull(controller.session)
    }

    @Test fun recentIsMostRecentFirstWithoutDuplicatesAndCapped() {
        val paths = (1..10).map { meetPath("m$it") }
        paths.forEach(controller::createFromSample)
        controller.open(paths[3])
        assertEquals(MeetController.MAX_RECENT, controller.recent.size)
        assertEquals(paths[3], controller.recent.first())
        assertEquals(controller.recent.toSet().size, controller.recent.size)
        assertEquals(controller.recent, store.load())
    }

    @Test fun saveCopyAsWritesAnOpenableCopy() {
        controller.createFromSample(meetPath("original"))
        val copy = meetPath("copy")
        controller.saveCopyAs(copy)
        assertNull(controller.error)
        MeetFile.open(copy).use { assertEquals(SampleMeet.create().entries.toSet(), it.repository.entries().toSet()) }
    }

    @Test fun saveCopyAsOverExistingFileReportsError() {
        val path = meetPath("original")
        controller.createFromSample(path)
        controller.saveCopyAs(path)
        assertNotNull(controller.error)
    }

    @Test fun saveAsCarriesOnWorkingInTheNewFile() {
        val original = meetPath("original")
        controller.createFromSample(original)
        val athlete = controller.session!!.athletes.first()
        assertNull(controller.editor!!.deleteAthlete(athlete.id))

        val moved = dir.resolve("elsewhere/moved.onemeet").toAbsolutePath()
        controller.saveAs(moved)
        assertNull(controller.error)
        assertEquals(moved, controller.file!!.path!!.toAbsolutePath())
        assertEquals("moved.onemeet — One Meet", controller.title)
        assertEquals(listOf(moved, original), controller.recent)
        val editor = controller.editor!!
        assertEquals("Delete athlete ${athlete.displayName}", editor.undoDescription, "undo comes along")
        assertTrue(controller.file!!.repository.batches().size > 1, "history comes along")

        // Changes now go to the new file; the old one stays as it was.
        assertNull(editor.undo())
        assertNotNull(controller.session!!.athlete(athlete.id))
        MeetFile.open(original).use { assertNull(it.repository.athletes().firstOrNull { a -> a.id == athlete.id }) }
        assertNull(controller.file!!.verifyHistory())
    }

    @Test fun theNextMeetStartsFromThisOne() {
        val original = meetPath("original")
        controller.createFromSample(original)
        val old = controller.session!!
        val next = meetPath("next")
        val start = dev.onemeet.core.model.MeetTemplate.nextStart(old.meet)
        controller.createFromTemplate(next, "Next Year", start)
        assertNull(controller.error)
        assertEquals(next, controller.file!!.path!!.toAbsolutePath())
        val now = controller.session!!
        assertEquals("Next Year" to start, now.meet.name to now.meet.startDate)
        assertEquals(old.events.size, now.events.size)
        assertEquals(old.sessions.size, now.sessions.size)
        assertTrue(now.teams.isEmpty() && now.athletes.isEmpty() && now.entries.isEmpty())
        MeetFile.open(original).use { assertEquals(old.entries.size, it.repository.entries().size, "the old meet is untouched") }
        assertNull(controller.file!!.verifyHistory())
        // Never over an existing file.
        controller.createFromTemplate(original, "Again", start)
        assertNotNull(controller.error)
        assertEquals(next, controller.file!!.path!!.toAbsolutePath())
    }

    @Test fun saveAsOverAnExistingFileKeepsTheMeetOpen() {
        val original = meetPath("original")
        controller.createFromSample(original)
        val taken = meetPath("taken").also { it.writeText("not mine") }
        controller.saveAs(taken)
        assertNotNull(controller.error)
        assertEquals(original, controller.file!!.path!!.toAbsolutePath())
        assertEquals("not mine", taken.toFile().readText())
        controller.saveAs(original)
        assertEquals(original, controller.file!!.path!!.toAbsolutePath(), "saving onto itself is refused too")
    }

    @Test fun saveAsWithNoMeetOpenDoesNothing() {
        controller.saveAs(meetPath("nothing"))
        assertNull(controller.file)
        assertTrue(!meetPath("nothing").exists())
    }

    @Test fun changesRecordTheirOriginAndHistoryCanBeRestoredToANewFile() {
        val path = meetPath("history")
        controller.createFromSample(path)
        val athlete = controller.session!!.athletes.first()
        controller.editor!!.deleteAthlete(athlete.id)
        val batches = controller.file!!.repository.batches()
        assertEquals(ThisComputer.origin, batches.last().origin)
        assertTrue(ThisComputer.origin.startsWith("One Meet ${BuildInfo.VERSION}"))

        val before = meetPath("before delete")
        controller.restoreFromHistory(batches[batches.size - 2].id, before)
        assertNull(controller.error)
        assertEquals(before, controller.file!!.path!!.toAbsolutePath(), "the restored copy is opened")
        assertNotNull(controller.session!!.athlete(athlete.id), "as it was before the delete")
        MeetFile.open(path).use { assertNull(it.repository.athletes().firstOrNull { a -> a.id == athlete.id }, "the original is untouched") }
    }

    @Test fun closeMeet() {
        controller.createFromSample(meetPath("x"))
        controller.closeMeet()
        assertNull(controller.session)
        assertNull(controller.file)
    }

    @Test fun meetExtensionIsAddedOnlyWhenMissing() {
        assertEquals(Path.of("a/Meet.onemeet"), MeetController.withMeetExtension(Path.of("a/Meet")))
        assertEquals(Path.of("a/Meet.onemeet"), MeetController.withMeetExtension(Path.of("a/Meet.onemeet")))
        assertEquals(Path.of("a/Meet.ONEMEET"), MeetController.withMeetExtension(Path.of("a/Meet.ONEMEET")))
        assertEquals(Path.of("a/Meet.v2.onemeet"), MeetController.withMeetExtension(Path.of("a/Meet.v2")))
    }
}

class PreferencesRecentMeetsTest {
    private val node: Preferences = Preferences.userRoot().node("dev/onemeet/test-${UUID.randomUUID()}")

    @AfterTest fun cleanUp() = node.removeNode()

    @Test fun roundTrips() {
        val store = PreferencesRecentMeets(node)
        assertEquals(emptyList(), store.load())
        val paths = listOf(Path.of("/meets/a.onemeet"), Path.of("/meets/with space/b.onemeet"))
        store.save(paths)
        assertEquals(paths, PreferencesRecentMeets(node).load())
        store.save(emptyList())
        assertEquals(emptyList(), store.load())
    }
}
