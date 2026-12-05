package dev.onemeet.core.model

import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalTime

/**
 * A rough running order in time: how long each event of a session takes and when it starts.
 *
 * A heat lasts as long as its slowest swimmer's seed time; a swimmer without one counts as
 * [noTimePer100Seconds] per 100. Heats follow each other [secondsBetweenHeats] apart, and events
 * [secondsBetweenEvents] apart (for the change-over and announcements).
 */
data class TimelineSettings(
    val secondsBetweenHeats: Int = 30,
    val secondsBetweenEvents: Int = 60,
    val noTimePer100Seconds: Int = 90,
)

/** One event's place in the timeline: it starts [startSeconds] after the session starts and takes [seconds]. */
data class EventSlot(val eventId: EventId, val heats: Int, val startSeconds: Int, val seconds: Int)

data class SessionTimeline(val events: List<EventSlot>, val totalSeconds: Int) {
    /** When an event is expected to start, given the session's start time. */
    fun startOf(eventId: EventId, sessionStart: LocalTime): LocalTime? =
        events.firstOrNull { it.eventId == eventId }?.let { sessionStart.plusSeconds(it.startSeconds) }

    fun endTime(sessionStart: LocalTime): LocalTime = sessionStart.plusSeconds(totalSeconds)
}

object Timeline {
    /** How long a heat takes, in whole seconds: its slowest swimmer, or the no-time pace for [distance]. */
    fun heatSeconds(seedTimes: List<SwimTime?>, distance: Int, settings: TimelineSettings = TimelineSettings()): Int {
        val noTime = (distance * settings.noTimePer100Seconds + 99) / 100
        return seedTimes.maxOfOrNull { t -> t?.let { (it.hundredths + 99) / 100 } ?: noTime } ?: 0
    }

    /**
     * The timeline of a session's events in swimming order: each event with its distance and its heats
     * (each heat as its swimmers' seed times, in the meet's course). Events without heats take no time.
     */
    fun estimate(events: List<Triple<EventId, Int, List<List<SwimTime?>>>>, settings: TimelineSettings = TimelineSettings()): SessionTimeline {
        var clock = 0
        var first = true
        val slots = events.map { (id, distance, heats) ->
            if (heats.isEmpty()) return@map EventSlot(id, 0, clock, 0)
            if (!first) clock += settings.secondsBetweenEvents
            first = false
            val seconds = heats.sumOf { heatSeconds(it, distance, settings) } + (heats.size - 1) * settings.secondsBetweenHeats
            EventSlot(id, heats.size, clock, seconds).also { clock += seconds }
        }
        return SessionTimeline(slots, clock)
    }
}

/** [seconds] later, wrapping past midnight. */
fun LocalTime.plusSeconds(seconds: Int): LocalTime = LocalTime.fromSecondOfDay(((toSecondOfDay() + seconds) % 86_400 + 86_400) % 86_400)

/** "2 h 05 min" or "45 min" (rounded up to the minute). */
fun durationText(seconds: Int): String {
    val minutes = (seconds + 59) / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')} min"
}
