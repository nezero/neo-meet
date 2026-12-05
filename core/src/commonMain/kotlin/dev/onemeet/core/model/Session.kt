package dev.onemeet.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * A block of the meet with its own warm-up and start time, e.g. "Saturday Morning". It holds its
 * events in swimming order. An event is swum in at most one session; events in none are unscheduled.
 */
data class Session(
    val id: SessionId,
    /** Sessions are numbered in the order they're swum: 1, 2, 3… */
    val number: Int,
    val day: LocalDate,
    /** Optional, e.g. "Saturday Morning". */
    val name: String = "",
    val warmUpStart: LocalTime? = null,
    val warmUpEnd: LocalTime? = null,
    val startTime: LocalTime? = null,
    /** The session's events in the order they're swum. */
    val eventIds: List<EventId> = emptyList(),
    /** Maximum individual events per athlete in this session, if limited. */
    val maxIndividualEntries: Int? = null,
) {
    init {
        require(number > 0) { "Session number must be positive" }
        require(maxIndividualEntries == null || maxIndividualEntries > 0)
        require(eventIds.toSet().size == eventIds.size) { "An event can only be in a session once" }
        timeOrderProblem(warmUpStart, warmUpEnd, startTime)?.let { throw IllegalArgumentException(it) }
    }

    /** "Session 2" or "Session 2: Saturday Afternoon". */
    val title: String get() = if (name.isBlank()) "Session $number" else "Session $number: ${name.trim()}"

    /** This session with [eventId] moved [by] places (negative = earlier), kept within the list. */
    fun withEventMoved(eventId: EventId, by: Int): Session {
        val from = eventIds.indexOf(eventId)
        require(from >= 0) { "Event ${eventId.value} is not in session $number" }
        val to = (from + by).coerceIn(0, eventIds.size - 1)
        val list = eventIds.toMutableList().apply { add(to, removeAt(from)) }
        return copy(eventIds = list)
    }

    /** This session with [added] appended at the end (those already in it stay where they are). */
    fun withEvents(added: List<EventId>): Session = copy(eventIds = eventIds + added.filterNot { it in eventIds }.distinct())

    fun withoutEvents(removed: Collection<EventId>): Session = copy(eventIds = eventIds.filterNot { it in removed })

    companion object {
        /**
         * Why warm-up and start times are in an impossible order, or `null` if they're fine: warm-up must
         * start before it ends, and both must be no later than the session start.
         */
        fun timeOrderProblem(warmUpStart: LocalTime?, warmUpEnd: LocalTime?, startTime: LocalTime?): String? = when {
            warmUpStart != null && warmUpEnd != null && warmUpEnd <= warmUpStart -> "Warm-up must end after it starts"
            warmUpStart != null && startTime != null && startTime <= warmUpStart -> "The session must start after warm-up starts"
            warmUpEnd != null && startTime != null && startTime < warmUpEnd -> "The session can't start before warm-up ends"
            else -> null
        }
    }
}

/** Sessions and the events in them, for one meet. Pure lookups; [sessions] can be in any order. */
class Schedule(sessions: List<Session>, private val events: List<Event>) {
    /** Sessions in the order they're swum (by number). */
    val sessions: List<Session> = sessions.sortedBy { it.number }

    private val sessionByEvent: Map<EventId, Session> =
        sessions.flatMap { s -> s.eventIds.map { it to s } }.toMap()

    fun sessionOf(eventId: EventId): Session? = sessionByEvent[eventId]

    /** Events not in any session, by event number. */
    val unscheduled: List<Event> get() = events.filter { it.id !in sessionByEvent }.sortedWith(compareBy({ it.number }, { it.round }))

    /** The events of [session] in swimming order (ids of events that don't exist are skipped). */
    fun eventsOf(session: Session): List<Event> {
        val byId = events.associateBy { it.id }
        return session.eventIds.mapNotNull { byId[it] }
    }

    /**
     * New event numbers that follow the swimming order: 1, 2, 3… through session 1, then session 2 and
     * so on, then the events in no session (in their current order). Events that share a number now
     * (prelims and finals of one event) keep sharing one: the group is numbered where it's first swum.
     */
    fun numbersInSwimmingOrder(): Map<EventId, Int> {
        val order = sessions.flatMap(::eventsOf) + unscheduled
        val groups = mutableMapOf<Int, Int>()
        var next = 0
        return order.associate { e -> e.id to groups.getOrPut(e.number) { ++next } }
    }

    /** The next free session number. */
    val nextNumber: Int get() = (sessions.maxOfOrNull { it.number } ?: 0) + 1

    /** Things worth pointing out about [session] that don't stop it being saved; [date] writes a date. */
    fun warnings(session: Session, meet: Meet, date: (kotlinx.datetime.LocalDate) -> String = { it.toString() }): List<String> = buildList {
        if (session.day < meet.startDate || session.day > meet.endDate) {
            add("${session.title} is on ${date(session.day)}, outside the meet dates (${date(meet.startDate)} to ${date(meet.endDate)})")
        }
    }
}
