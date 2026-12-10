package dev.onemeet.app.live

import dev.onemeet.app.MeetSession
import dev.onemeet.app.SampleMeet
import dev.onemeet.core.model.Entry
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.core.model.Round
import dev.onemeet.core.results.Result
import dev.onemeet.core.results.ResultStatus
import dev.onemeet.core.seeding.SeedingMethod
import dev.onemeet.core.time.SwimTime
import dev.onemeet.live.LiveJson
import dev.onemeet.live.LiveNow
import dev.onemeet.live.LivePaths
import dev.onemeet.live.LiveStatus
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveFeedTest {
    private val at = LocalDateTime(2026, 12, 12, 9, 31, 5)
    private val sample = SampleMeet.create()

    /** The sample meet with events 1 and 2 seeded. */
    private fun seeded(snapshot: MeetSnapshot = sample): MeetSnapshot {
        val session = MeetSession(snapshot)
        val ids = listOf(EventId("E1"), EventId("E2"))
        val entries = ids.flatMap { id -> session.seed(id, SeedingMethod.Standard).flatMap { h -> h.lanes.map { it.entry.seededAt(h.number, it.lane) } } }
        return snapshot.copy(entries = snapshot.entries.filter { it.eventId !in ids } + entries)
    }

    private fun MeetSnapshot.heat(event: String, heat: Int) = entries.filter { it.eventId == EventId(event) && it.heat == heat }.sortedBy { it.lane }

    private fun swam(entries: List<Entry>, from: Int = 7000) = entries.mapIndexed { i, e -> Result(e, SwimTime(from + 50 * i)) }

    private fun docs(snapshot: MeetSnapshot, options: LiveOptions = LiveOptions()) = LiveFeed.build(MeetSession(snapshot), at, options)

    @Test fun aDocumentPerEventPlusMeetScoresAndTeams() {
        val docs = docs(sample)
        assertEquals(sample.events.size + 3, docs.size)
        assertEquals(LivePaths.MEET, docs.keys.first())
        assertTrue(LivePaths.event("1") in docs && LivePaths.SCORES in docs && LivePaths.TEAMS in docs)
    }

    @Test fun theMeetFingerprintsEveryOtherDocument() {
        val docs = docs(seeded())
        val meet = LiveJson.meet(docs.getValue(LivePaths.MEET))
        assertEquals(docs.keys - LivePaths.MEET, meet.docs.keys)
        docs.filterKeys { it != LivePaths.MEET }.forEach { (path, text) -> assertEquals(LiveJson.fingerprint(text), meet.docs[path], path) }
        // A result changes its event's fingerprint and nothing else's (scores and teams aside).
        val heat = seeded().heat("E1", 1)
        val after = docs(seeded().let { it.copy(results = it.results + swam(heat).take(1)) })
        val changed = LiveJson.meet(after.getValue(LivePaths.MEET)).docs.filter { (path, print) -> meet.docs[path] != print }.keys
        assertTrue(LivePaths.event("1") in changed)
        assertTrue(LivePaths.event("2") !in changed)
    }

    @Test fun theMeetListsSessionsAndEventsInSwimmingOrder() {
        val meet = LiveJson.meet(docs(sample).getValue(LivePaths.MEET))
        assertEquals("One Meet Winter Invitational", meet.name)
        assertEquals("2026-12-12", meet.startDate)
        assertEquals("SCY", meet.course)
        assertEquals(8, meet.lanes)
        assertEquals("2026-12-12T09:31:05", meet.published)
        assertEquals(listOf("Session 1: Saturday Morning", "Session 2: Sunday Morning"), meet.sessions.map { it.title })
        assertEquals("09:00", meet.sessions.first().start)
        val session = MeetSession(sample)
        assertEquals(session.eventsInOrder.map { LiveFeed.keyOf(it) }, meet.events.map { it.key })
        assertEquals(meet.sessions.flatMap { it.events }, meet.events.map { it.key }.filter { k -> meet.sessions.any { k in it.events } })
        val first = meet.events.first()
        assertEquals("Girls 10 & Under 100 Yard Freestyle", first.title)
        assertEquals("09:00", first.estimatedStart)
        assertEquals(1, first.session)
        assertTrue(meet.events.all { it.status == LiveStatus.NOT_SEEDED && it.heats == 0 }, "nothing seeded: no preview heats")
        assertNull(meet.now)
    }

    @Test fun statusFollowsTheMeet() {
        val snapshot = seeded()
        fun status(s: MeetSnapshot, key: String = "1") = LiveJson.meet(docs(s).getValue(LivePaths.MEET)).events.first { it.key == key }
        assertEquals(LiveStatus.SEEDED, status(snapshot).status)

        val heat1 = snapshot.heat("E1", 1)
        val part = snapshot.copy(results = swam(heat1))
        val e1 = status(part)
        assertEquals(LiveStatus.SWIMMING, e1.status)
        assertEquals(1, e1.heatsSwum)

        val all = snapshot.entries.filter { it.eventId == EventId("E1") }
        val done = snapshot.copy(results = swam(all))
        assertEquals(LiveStatus.DONE, status(done).status)
        val official = done.copy(events = done.events.map { if (it.id == EventId("E1")) it.copy(official = true) else it })
        assertEquals(LiveStatus.OFFICIAL, status(official).status)
    }

    @Test fun nowSwimmingIsTheHeatAfterTheLastResult() {
        val snapshot = seeded()
        val e1 = MeetSession(snapshot).heats(EventId("E1"))
        fun now(s: MeetSnapshot) = LiveJson.meet(docs(s).getValue(LivePaths.MEET)).now
        assertNull(now(snapshot), "before the first result")
        if (e1.size > 1) {
            assertEquals(LiveNow("1", 2, "Heat 2 of ${e1.size}"), now(snapshot.copy(results = swam(snapshot.heat("E1", 1)))))
        }
        val allOfE1 = snapshot.entries.filter { it.eventId == EventId("E1") }
        val e2 = MeetSession(snapshot).heats(EventId("E2"))
        assertEquals(LiveNow("2", 1, "Heat 1 of ${e2.size}"), now(snapshot.copy(results = swam(allOfE1))), "then the next event's first heat")
        // A scratch isn't a swim.
        val scratched = snapshot.heat("E1", 1).map { Result(it, null, ResultStatus.SCRATCHED) }
        assertNull(now(snapshot.copy(results = scratched)))
    }

    @Test fun anEventHasItsHeatsAndResults() {
        val snapshot = seeded()
        val heat1 = snapshot.heat("E1", 1)
        val results = swam(heat1.dropLast(1)) + Result(heat1.last(), SwimTime(6000), ResultStatus.DISQUALIFIED, dqReason = "SW 5.2 Did not touch the wall at the turn or finish")
        val event = LiveJson.event(docs(snapshot.copy(results = results)).getValue(LivePaths.event("1")))
        assertEquals(LiveStatus.SWIMMING, event.status)
        val heat = event.heats.first()
        assertEquals("Heat 1 of ${event.heats.size}", heat.label)
        assertTrue(heat.swum)
        assertEquals(heat1.map { it.lane }, heat.lanes.map { it.lane })
        val session = MeetSession(snapshot)
        assertEquals(session.swimmerName(heat1.first().swimmer), heat.lanes.first().swimmer.name)
        assertEquals("1:10.00", heat.lanes.first().result?.time)
        assertEquals("DQ", heat.lanes.last().result?.time)
        assertTrue(event.heats.drop(1).none { it.swum || it.lanes.any { l -> l.result != null } })

        val placed = event.results.single()
        assertNull(placed.label)
        assertEquals((1 until heat1.size).toList() + listOf<Int?>(null), placed.results.map { it.place })
        val dq = placed.results.last()
        assertEquals("DQ", dq.result.status)
        assertNull(dq.dqReason, "DQ reasons are off by default")
        val withReasons = LiveJson.event(docs(snapshot.copy(results = results), LiveOptions(dqReasons = true)).getValue(LivePaths.event("1")))
        assertEquals("SW 5.2 Did not touch the wall at the turn or finish", withReasons.results.single().results.last().dqReason)
    }

    @Test fun nothingPrivateIsPublished() {
        val private = seeded(
            sample.copy(
                athletes = sample.athletes.map { it.copy(registrationId = "REG-${it.id.value}-X") },
                teams = sample.teams.map { it.copy(email = "coach@${it.code.lowercase()}.example", phone = "555-0100", coach = "Coach ${it.code}") },
            ),
        )
        val text = docs(private.copy(results = swam(private.heat("E1", 1)))).values.joinToString("\n")
        sample.athletes.forEach { a ->
            assertTrue(a.birthDate.toString() !in text, "birth date of ${a.id.value}")
        }
        assertTrue("REG-" !in text)
        assertTrue("@" !in text && "555-0100" !in text && "Coach AQ" !in text)
    }

    @Test fun theSameMeetGivesTheSameDocuments() {
        val snapshot = seeded()
        assertEquals(docs(snapshot), docs(snapshot))
        val changed = docs(snapshot.copy(results = swam(snapshot.heat("E1", 1))))
        val differ = docs(snapshot).filter { (path, text) -> changed[path] != text }.keys
        // One heat's results change the meet (status, now swimming), that event and the scores; nothing else.
        assertEquals(setOf(LivePaths.MEET, LivePaths.event("1"), LivePaths.SCORES), differ)
    }

    @Test fun teamsListWhatEachSwimmerSwims() {
        val teams = LiveJson.teams(docs(sample).getValue(LivePaths.TEAMS))
        assertEquals(listOf("AQ", "BS", "RT", "WV"), teams.teams.map { it.code })
        val session = MeetSession(sample)
        val athlete = sample.athletes.first()
        val listed = teams.teams.flatMap { it.swimmers }.first { it.name == session.nameOf(athlete) && it.age == session.ageOf(athlete) }
        val expected = session.eventsInOrder.filter { e -> session.individualEntriesOf(athlete.id).any { it.eventId == e.id } }.map { LiveFeed.keyOf(it) }
        assertEquals(expected, listed.events)
    }

    @Test fun roundsHaveTheirOwnKeys() {
        val e = sample.events.first()
        assertEquals(listOf("1", "1P", "1S", "1F", "1SO"), Round.entries.map { LiveFeed.keyOf(e.copy(round = it)) })
    }

    @Test fun scoresFollowTheMeetsScoring() {
        val scored = seeded().let { s -> s.copy(results = swam(s.entries.filter { it.eventId == EventId("E1") })) }
        val scores = LiveJson.scores(docs(scored).getValue(LivePaths.SCORES))
        assertEquals("All events", scores.tables.first().label)
        assertEquals(1, scores.tables.first().eventsScored)
        assertTrue(scores.tables.first().standings.first().points > 0)
        val unscored = LiveJson.scores(docs(scored.copy(meet = scored.meet.copy(scoring = dev.onemeet.core.scoring.ScoringPreset.entries.first { it.rules == null }))).getValue(LivePaths.SCORES))
        assertTrue(unscored.tables.isEmpty())
    }
}
