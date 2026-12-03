package dev.neomeet.core.model

import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SwimRecordTest {
    private val event = Event(EventId("e"), 3, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE)
    private fun record(set: String, time: String, course: Course = Course.SCY, age: AgeGroup = AgeGroup.range(11, 12)) =
        SwimRecord(RecordId(set + time), set, EventGender.FEMALE, age, 50, Stroke.FREESTYLE, false, course, SwimTime.parse(time), "Ava Adams", "AQ", LocalDate(2024, 12, 14))
    private val meet = record("Meet", "26.80")
    private val pool = record("Pool", "25.90")
    private val records = listOf(meet, pool, record("Meet", "29.00", Course.LCM), record("Meet", "30.00", age = AgeGroup.andUnder(10)))

    @Test fun recordsForAnEventInTheMeetsCourse() {
        assertEquals(listOf(pool, meet), Records.forEvent(records, event, Course.SCY))
        assertEquals(1, Records.forEvent(records, event, Course.LCM).size)
        assertTrue(Records.forEvent(records, event.copy(isRelay = true, distance = 200), Course.SCY).isEmpty())
    }

    @Test fun onlyFasterTimesBreakARecord() {
        val both = Records.forEvent(records, event, Course.SCY)
        assertEquals(listOf(meet), Records.brokenBy(SwimTime.parse("26.50"), both))
        assertEquals(emptyList(), Records.brokenBy(SwimTime.parse("26.80"), both), "equalling isn't breaking")
        assertEquals(2, Records.brokenBy(SwimTime.parse("25.00"), both).size)
    }

    @Test fun describe() {
        assertEquals("Meet record 26.80, Ava Adams (AQ), 2024-12-14", meet.describe())
        assertEquals("Pool record 25.90", pool.copy(holder = "", team = "", date = null).describe())
    }

    @Test fun diffsCoverRecords() {
        val before = MeetSnapshot(Meet("M", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(8)), records = listOf(meet))
        val after = before.copy(records = listOf(meet.copy(time = SwimTime.parse("26.10")), pool))
        val diff = MeetDiff.between(before, after)
        assertEquals(2, diff.records.size)
        assertEquals(after.records.toSet(), diff.applyTo(before).records.toSet())
        assertEquals(before.records.toSet(), diff.reversed().applyTo(after).records.toSet())
    }
}
