package dev.neomeet.core.model

import dev.neomeet.core.io.StandardsCsv
import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TimeStandardTest {
    private val event = Event(EventId("e"), 3, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE)
    private var n = 0
    private fun standard(set: String, time: String, course: Course = Course.SCY) =
        TimeStandard(StandardId("s${++n}"), set, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE, false, course, SwimTime.parse(time))
    private val b = standard("B", "33.09")
    private val a = standard("A", "30.29")
    private val aaaa = standard("AAAA", "27.49")
    private val all = listOf(b, a, aaaa, standard("A", "34.00", Course.LCM))

    @Test fun standardsForAnEventHardestFirst() {
        assertEquals(listOf(aaaa, a, b), Standards.forEvent(all, event, Course.SCY))
    }

    @Test fun equallingAStandardAchievesIt() {
        val forEvent = Standards.forEvent(all, event, Course.SCY)
        assertEquals(listOf(a, b), Standards.achievedBy(SwimTime.parse("30.29"), forEvent))
        assertTrue(Standards.achievedBy(SwimTime.parse("33.10"), forEvent).isEmpty())
    }

    @Test fun csvRoundTripAndDiffs() {
        val text = StandardsCsv.write(all)
        val read = StandardsCsv.read(text) { StandardId("x") }
        assertEquals(emptyList(), read.problems)
        assertEquals(all.map { it.copy(id = StandardId("x")) }, read.standards)
        assertEquals(listOf("Line 2: course must be SCY, SCM or LCM"), StandardsCsv.read("${StandardsCsv.HEADER.joinToString(",")}\nA,F,,,50,free,no,XX,30.00") { StandardId("x") }.problems)
        val before = MeetSnapshot(Meet("M", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(8)), standards = listOf(a))
        val after = before.copy(standards = listOf(b))
        val diff = MeetDiff.between(before, after)
        assertEquals(after.standards, diff.applyTo(before).standards)
        assertEquals(before.standards, diff.reversed().applyTo(after).standards)
    }
}
