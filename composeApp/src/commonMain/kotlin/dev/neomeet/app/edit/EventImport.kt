package dev.neomeet.app.edit

import dev.neomeet.app.MeetSession
import dev.neomeet.core.io.ScheduleFile
import dev.neomeet.core.model.Event
import dev.neomeet.core.model.EventId
import dev.neomeet.core.model.Round

/**
 * What importing an event schedule would add to the meet, worked out before anything is saved. Applying
 * it ([MeetEditor.importEvents]) is one undoable action.
 */
data class EventImportPlan(
    /** e.g. "generic.sch". */
    val source: String,
    /** The events to add, in the file's order. */
    val newEvents: List<Event>,
    /** Events not imported, and why. */
    val skipped: List<String>,
    /** Things worth knowing about what is imported (course, relay sizes). */
    val notes: List<String>,
) {
    val isEmpty: Boolean get() = newEvents.isEmpty()
}

/** Turns a Hy-Tek event schedule ([ScheduleFile]) into events of the meet. */
object EventImport {
    fun plan(session: MeetSession, file: ScheduleFile, source: String, newId: () -> String): EventImportPlan {
        val skipped = file.problems.toMutableList()
        val notes = mutableListOf<String>()
        val course = session.meet.course
        val taken = session.events.map { it.number to it.round }.toMutableSet()
        val events = mutableListOf<Event>()
        for (s in file.events) {
            val label = "Event ${s.number}" + (if (s.round == Round.TIMED_FINAL) "" else " (${s.round.label})") + " ${s.name}"
            if ((s.number to s.round) in taken) {
                val inMeet = session.events.any { it.number == s.number && it.round == s.round }
                skipped += "$label: " + if (inMeet) "the meet already has this event number" else "the file has this event twice"
                continue
            }
            Event.distanceProblem(s.distance, s.stroke, s.isRelay, course)?.let {
                skipped += "$label: $it"
                continue
            }
            val event = Event(EventId(newId()), s.number, s.gender, s.ageGroup, s.distance, s.stroke, s.isRelay, s.round)
            taken += s.number to s.round
            events += event
            val swimmers = s.relaySwimmers
            if (swimmers != null && swimmers != 4) {
                notes += "Event ${s.number} is a relay of $swimmers swimmers in the file. One Meet relays have 4, so it's added as ${event.title(course)}."
            }
        }
        val otherCourses = file.events.mapNotNull { it.namedCourse }.distinct().filter { it != course }
        if (otherCourses.isNotEmpty()) {
            notes += "The event names in the file are for ${otherCourses.joinToString(" and ") { it.name }}, but this meet is ${course.name}. " +
                "Distances are added as they are; change the meet's course in Edit meet if it's wrong."
        }
        return EventImportPlan(source, events, skipped, notes)
    }
}
