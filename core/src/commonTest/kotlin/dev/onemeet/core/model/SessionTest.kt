package dev.onemeet.core.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val day = LocalDate(2026, 12, 12)
    private val meet = Meet("M", day, endDate = LocalDate(2026, 12, 13), course = Course.SCY, pool = PoolConfig(8))
    private fun event(n: Int) = Event(EventId("e$n"), n, EventGender.FEMALE, AgeGroup.range(11, 12), 50, Stroke.FREESTYLE)
    private val events = (1..5).map(::event)
    private fun ids(vararg n: Int) = n.map { EventId("e$it") }
    private val morning = Session(SessionId("s1"), 1, day, "Morning", eventIds = ids(1, 2, 3))

    @Test fun titleUsesTheNameWhenThereIsOne() {
        assertEquals("Session 1: Morning", morning.title)
        assertEquals("Session 2", Session(SessionId("s2"), 2, day).title)
        assertEquals("Session 2", Session(SessionId("s2"), 2, day, name = "  ").title)
    }

    @Test fun rulesForNumbersEventsAndTimes() {
        assertFailsWith<IllegalArgumentException> { Session(SessionId("x"), 0, day) }
        assertFailsWith<IllegalArgumentException> { Session(SessionId("x"), 1, day, eventIds = ids(1, 1)) }
        val t = { h: Int, m: Int -> LocalTime(h, m) }
        assertEquals("Warm-up must end after it starts", Session.timeOrderProblem(t(8, 0), t(8, 0), null))
        assertEquals("The session must start after warm-up starts", Session.timeOrderProblem(t(8, 0), null, t(7, 0)))
        assertEquals("The session can't start before warm-up ends", Session.timeOrderProblem(null, t(9, 0), t(8, 45)))
        assertNull(Session.timeOrderProblem(t(7, 30), t(8, 45), t(8, 45)), "starting right as warm-up ends is fine")
        assertNull(Session.timeOrderProblem(null, null, t(9, 0)))
        assertFailsWith<IllegalArgumentException> { Session(SessionId("x"), 1, day, warmUpStart = t(9, 0), warmUpEnd = t(8, 0)) }
    }

    @Test fun eventsMoveWithinTheSession() {
        assertEquals(ids(2, 1, 3), morning.withEventMoved(EventId("e2"), -1).eventIds)
        assertEquals(ids(2, 3, 1), morning.withEventMoved(EventId("e1"), 5).eventIds, "kept within the list")
        assertEquals(ids(1, 2, 3), morning.withEventMoved(EventId("e1"), -1).eventIds)
        assertFailsWith<IllegalArgumentException> { morning.withEventMoved(EventId("e5"), 1) }
    }

    @Test fun addingAndRemovingEvents() {
        assertEquals(ids(1, 2, 3, 5, 4), morning.withEvents(ids(2, 5, 4, 5)).eventIds)
        assertEquals(ids(1, 3), morning.withoutEvents(ids(2, 4)).eventIds)
    }

    @Test fun scheduleLooksUpSessionsAndUnscheduledEvents() {
        val afternoon = Session(SessionId("s2"), 2, day, eventIds = ids(5))
        val schedule = Schedule(listOf(afternoon, morning), events + Event(EventId("p"), 4, EventGender.MALE, AgeGroup.OPEN, 50, Stroke.BACKSTROKE, round = Round.PRELIM))
        assertEquals(listOf(morning, afternoon), schedule.sessions, "in session-number order")
        assertEquals(afternoon, schedule.sessionOf(EventId("e5")))
        assertNull(schedule.sessionOf(EventId("e4")))
        assertEquals(listOf("e4", "p"), schedule.unscheduled.map { it.id.value })
        assertEquals(listOf(1, 2, 3), schedule.eventsOf(morning).map { it.number })
        assertEquals(listOf(1), schedule.eventsOf(morning.copy(eventIds = ids(1, 9))).map { it.number }, "missing events are skipped")
        assertEquals(3, schedule.nextNumber)
        assertEquals(1, Schedule(emptyList(), events).nextNumber)
    }

    @Test fun numbersFollowTheSwimmingOrder() {
        // Session 1 swims 3, 1; session 2 swims 5 and the final of 1; 2 and 4 are in no session.
        val final1 = event(1).copy(id = EventId("f1"), round = Round.FINAL)
        val prelim1 = event(1).copy(round = Round.PRELIM)
        val all = listOf(prelim1, event(2), event(3), event(4), event(5), final1)
        val s1 = Session(SessionId("s1"), 1, day, eventIds = ids(3, 1))
        val s2 = Session(SessionId("s2"), 2, day, eventIds = listOf(EventId("e5"), final1.id))
        val numbers = Schedule(listOf(s2, s1), all).numbersInSwimmingOrder()
        assertEquals(mapOf("e3" to 1, "e1" to 2, "e5" to 3, "f1" to 2, "e2" to 4, "e4" to 5), numbers.mapKeys { it.key.value })
        assertEquals((1..5).associate { EventId("e$it") to it }, Schedule(emptyList(), events).numbersInSwimmingOrder(), "no sessions: unchanged")
    }

    @Test fun warnsAboutDaysOutsideTheMeet() {
        val schedule = Schedule(listOf(morning), events)
        assertEquals(emptyList(), schedule.warnings(morning.copy(day = LocalDate(2026, 12, 13)), meet))
        assertTrue(schedule.warnings(morning.copy(day = LocalDate(2026, 12, 14)), meet).single().contains("outside the meet dates"))
        assertTrue(schedule.warnings(morning.copy(day = LocalDate(2026, 12, 14)), meet, dev.onemeet.core.time.DateStyle.MONTH_FIRST::format).single().contains("is on 12/14/2026"))
    }

    @Test fun diffsCoverSessions() {
        val before = MeetSnapshot(meet, events = events, sessions = listOf(morning))
        val after = before.copy(sessions = listOf(morning.withEventMoved(EventId("e3"), -2), Session(SessionId("s2"), 2, day)))
        val diff = MeetDiff.between(before, after)
        assertEquals(2, diff.sessions.size)
        assertTrue(diff.isAppliedTo(after))
        assertEquals(after.sessions.toSet(), diff.applyTo(before).sessions.toSet())
        assertEquals(before.sessions.toSet(), diff.reversed().applyTo(after).sessions.toSet())
    }
}

class MixedRelayTest {
    private val mixed = Event(EventId("m"), 1, EventGender.MIXED, AgeGroup.OPEN, 200, Stroke.FREESTYLE, isRelay = true)

    @Test fun twoWomenAndTwoMen() {
        val f = Gender.FEMALE
        val m = Gender.MALE
        assertNull(mixed.mixedRelayProblem(listOf(f, m, m, f)))
        assertEquals("A mixed relay has two women and two men; this one has 3 and 1", mixed.mixedRelayProblem(listOf(f, f, m, f)))
        assertNull(mixed.mixedRelayProblem(listOf(f, f, f)), "not all legs named yet")
        assertNull(mixed.copy(gender = EventGender.FEMALE).mixedRelayProblem(listOf(f, f, f, f)))
    }
}
