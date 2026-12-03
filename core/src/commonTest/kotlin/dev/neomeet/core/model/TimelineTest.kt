package dev.neomeet.core.model

import dev.neomeet.core.time.SwimTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class TimelineTest {
    private fun t(text: String) = SwimTime.parse(text)

    @Test fun aHeatLastsAsLongAsItsSlowestSwimmer() {
        assertEquals(81, Timeline.heatSeconds(listOf(t("1:05.00"), t("1:20.01"), t("59.00")), 100), "rounded up to the second")
        assertEquals(90, Timeline.heatSeconds(listOf(t("1:05.00"), null), 100), "no time: 1:30 per 100")
        assertEquals(45, Timeline.heatSeconds(listOf(null), 50))
        assertEquals(0, Timeline.heatSeconds(emptyList(), 100))
    }

    @Test fun eventsFollowEachOther() {
        val a = EventId("a")
        val b = EventId("b")
        val empty = EventId("e")
        val timeline = Timeline.estimate(
            listOf(
                Triple(a, 100, listOf(listOf(t("1:30.00")), listOf(t("1:00.00")))), // 90 + 30 + 60 = 180 s
                Triple(empty, 50, emptyList()),
                Triple(b, 50, listOf(listOf(t("40.00")))), // starts after a minute's change-over
            ),
        )
        assertEquals(listOf(0 to 180, 180 to 0, 240 to 40), timeline.events.map { it.startSeconds to it.seconds })
        assertEquals(280, timeline.totalSeconds)
        assertEquals(LocalTime(9, 4), timeline.startOf(b, LocalTime(9, 0)))
        assertEquals(LocalTime(9, 4, 40), timeline.endTime(LocalTime(9, 0)))
    }

    @Test fun timesAndDurations() {
        assertEquals(LocalTime(0, 10), LocalTime(23, 50).plusSeconds(1200))
        assertEquals("1 min", durationText(1))
        assertEquals("45 min", durationText(45 * 60))
        assertEquals("2 h 05 min", durationText(2 * 3600 + 4 * 60 + 1))
    }
}
