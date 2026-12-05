package dev.onemeet.core.model

import dev.onemeet.core.results.Result
import dev.onemeet.core.time.SwimTime
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MeetTemplateTest {
    private val meet = Meet("Winter 2026", LocalDate(2026, 12, 12), LocalDate(2026, 12, 13), Course.SCY, PoolConfig(8), masters = true, ageUpDate = LocalDate(2026, 12, 31))
    private val team = Team(TeamId("t"), "AQ", "Aqua")
    private val ava = Athlete(AthleteId("a"), "Ava", "Adams", Gender.FEMALE, LocalDate(1990, 1, 1), team.id)
    private val event = Event(EventId("e"), 1, EventGender.FEMALE, AgeGroup.OPEN, 50, Stroke.FREESTYLE, official = true)
    private val entry = Entry(EntryId("n"), event.id, Swimmer.Individual(ava.id, team.id), SwimTime.parse("30.00"))
    private val session = Session(SessionId("s"), 1, LocalDate(2026, 12, 13), "Sunday", eventIds = listOf(event.id))
    private val old = MeetSnapshot(
        meet, listOf(team), listOf(ava), listOf(event), listOf(entry), listOf(Result(entry, SwimTime.parse("29.00"))), listOf(session),
        standards = listOf(TimeStandard(StandardId("st"), "A", EventGender.FEMALE, AgeGroup.OPEN, 50, Stroke.FREESTYLE, false, Course.SCY, SwimTime.parse("28.00"))),
    )

    @Test fun keepsTheSetupAndMovesTheDates() {
        val start = MeetTemplate.nextStart(meet)
        assertEquals(LocalDate(2027, 12, 11), start, "the same weekday, 52 weeks on")
        assertEquals("Winter 2027", MeetTemplate.nextName(meet, start))
        val next = MeetTemplate.from(old, MeetTemplate.nextName(meet, start), start)
        assertEquals(LocalDate(2027, 12, 12), next.meet.endDate)
        assertEquals(LocalDate(2027, 12, 31), next.meet.ageUpDate, "Masters ages stay on December 31")
        assertTrue(next.meet.masters)
        assertEquals(LocalDate(2027, 12, 12), next.sessions.single().day)
        assertEquals(listOf(event.id), next.sessions.single().eventIds)
        assertEquals(listOf(event.copy(official = false)), next.events)
        assertEquals(old.standards, next.standards)
        assertTrue(next.teams.isEmpty() && next.athletes.isEmpty() && next.entries.isEmpty() && next.results.isEmpty())
    }

    @Test fun otherAgeUpDates() {
        val sameDay = MeetTemplate.from(old.copy(meet = meet.copy(ageUpDate = meet.startDate)), "X", LocalDate(2027, 6, 1))
        assertEquals(LocalDate(2027, 6, 1), sameDay.meet.ageUpDate)
        val weekBefore = MeetTemplate.from(old.copy(meet = meet.copy(ageUpDate = LocalDate(2026, 12, 5))), "X", LocalDate(2027, 12, 11))
        assertEquals(LocalDate(2027, 12, 4), weekBefore.meet.ageUpDate)
        assertEquals("Summer Splash (next)", MeetTemplate.nextName(meet.copy(name = "Summer Splash"), LocalDate(2027, 1, 1)))
    }
}
