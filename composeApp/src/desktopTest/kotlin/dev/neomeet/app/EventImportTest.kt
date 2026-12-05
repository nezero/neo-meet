package dev.neomeet.app

import dev.neomeet.app.edit.EventImport
import dev.neomeet.app.edit.MeetEditor
import dev.neomeet.core.io.HytekSchedule
import dev.neomeet.core.model.AgeGroup
import dev.neomeet.core.model.Course
import dev.neomeet.core.model.Meet
import dev.neomeet.core.model.MeetSnapshot
import dev.neomeet.core.model.PoolConfig
import dev.neomeet.data.MeetFile
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Imports real event schedules (`generic.sch`) exported by Hy-Tek Meet Manager. */
class EventImportTest {
    private fun meet(course: Course) = Meet("Test", LocalDate(2026, 12, 5), course = course, pool = PoolConfig(8))
    private var file = MeetFile.inMemory(MeetSnapshot(meet(Course.SCM)))
    private val editor get() = MeetEditor(RepositoryStore(file.repository))
    private var ids = 0
    private val newId = { "ev${++ids}" }

    @AfterTest fun cleanUp() = file.close()

    private fun schedule(name: String) = HytekSchedule.read(
        String(javaClass.getResourceAsStream("/schedules/$name")!!.readBytes(), Charsets.ISO_8859_1),
    )

    @Test fun importsAMeetManagerSchedule() {
        val ed = editor
        val plan = EventImport.plan(ed.session, schedule("generic.sch"), "generic.sch", newId)
        assertEquals(20, plan.newEvents.size)
        assertEquals(emptyList(), plan.skipped)
        assertEquals(emptyList(), plan.notes)
        assertNull(ed.importEvents(plan))
        val events = ed.session.events.sortedBy { it.number }
        assertEquals(listOf(501, 502), events.take(2).map { it.number })
        assertEquals("Women 200 Meter IM", events.first().title(Course.SCM))
        assertEquals("Men 100 Meter IM", events[1].title(Course.SCM))
        assertEquals("Import 20 events from generic.sch", ed.undoDescription)
        assertNull(file.verifyHistory())

        // Importing it again adds nothing.
        val again = EventImport.plan(ed.session, schedule("generic.sch"), "generic.sch", newId)
        assertTrue(again.isEmpty)
        assertEquals("Event 501 Female 200 SC Meter IM: the meet already has this event number", again.skipped.first())

        assertNull(ed.undo())
        assertTrue(ed.session.events.isEmpty())
    }

    @Test fun ageGroupsAndRelaysComeFromTheNames() {
        val ed = editor
        val plan = EventImport.plan(ed.session, schedule("generic_relays_named.sch"), "generic_relays_named.sch", newId)
        assertEquals(51, plan.newEvents.size)
        val byNumber = plan.newEvents.associateBy { it.number }
        assertEquals("Girls 16 & Over 200 Meter IM", byNumber.getValue(1).title(Course.SCM))
        assertEquals("Boys 9-11 200 Meter Freestyle Relay", byNumber.getValue(4).title(Course.SCM))
        assertEquals("Girls 10-11 50 Meter Backstroke", byNumber.getValue(11).title(Course.SCM))
        assertEquals("Mixed 400 Meter Freestyle Relay", byNumber.getValue(51).title(Course.SCM))
        assertEquals(AgeGroup(12, 13), byNumber.getValue(5).ageGroup)
        assertEquals(
            listOf("Event 51 is a relay of 8 swimmers in the file. Neo Meet relays have 4, so it's added as Mixed 400 Meter Freestyle Relay."),
            plan.notes,
        )
        assertNull(ed.importEvents(plan))
        assertEquals(51, ed.session.events.size)
        assertNull(file.verifyHistory())
    }

    @Test fun aMeetInAnotherCourseIsWarned() {
        file.close()
        file = MeetFile.inMemory(MeetSnapshot(meet(Course.SCY)))
        val plan = EventImport.plan(editor.session, schedule("generic.sch"), "generic.sch", newId)
        assertEquals(20, plan.newEvents.size)
        assertEquals(
            "The event names in the file are for SCM, but this meet is SCY. Distances are added as they are; change the meet's course in Edit meet if it's wrong.",
            plan.notes.single(),
        )
    }

    @Test fun distancesThatDontFitThePoolAreSkipped() {
        file.close()
        file = MeetFile.inMemory(MeetSnapshot(meet(Course.LCM)))
        val sch = HytekSchedule.read("1;Female 25 Free;1;F;0;8;25;A;I;F\n2;Female 50 Free;1;F;0;8;50;A;I;F\n")
        val plan = EventImport.plan(editor.session, sch, "x.sch", newId)
        assertEquals(listOf(2), plan.newEvents.map { it.number })
        assertEquals(listOf("Event 1 Female 25 Free: The distance must be a whole number of 50 m lengths"), plan.skipped)
    }
}
