package dev.neomeet.core.model

import dev.neomeet.core.Fixtures
import dev.neomeet.core.results.ResultStatus
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeetDiffTest {
    private val meet = Meet("M", LocalDate(2026, 12, 12), course = Course.SCY, pool = PoolConfig(8))
    private val t1 = Team(TeamId("T1"), "T1", "One")
    private val a1 = Fixtures.athlete("a1")
    private val a2 = Fixtures.athlete("a2")
    private val ev = Fixtures.event()
    private val x1 = Fixtures.entry("a1", "1:00.00")
    private val x2 = Fixtures.entry("a2", "1:01.00")
    private val r1 = Fixtures.result("a1", "59.00")
    private val before = MeetSnapshot(meet, listOf(t1), listOf(a1, a2), listOf(ev), listOf(x1, x2), listOf(r1))

    /** Snapshots are compared ignoring list order. */
    private fun assertSame(expected: MeetSnapshot, actual: MeetSnapshot) {
        assertEquals(expected.meet, actual.meet)
        assertEquals(expected.teams.toSet(), actual.teams.toSet())
        assertEquals(expected.athletes.toSet(), actual.athletes.toSet())
        assertEquals(expected.events.toSet(), actual.events.toSet())
        assertEquals(expected.entries.toSet(), actual.entries.toSet())
        assertEquals(expected.results.toSet(), actual.results.toSet())
        assertEquals(expected.sessions.toSet(), actual.sessions.toSet())
    }

    @Test fun identicalSnapshotsHaveNoDiff() {
        val diff = MeetDiff.between(before, before.copy(teams = before.teams.reversed()))
        assertTrue(diff.isEmpty)
        assertEquals(0, diff.size)
    }

    @Test fun capturesAddsEditsAndRemovesOfEveryKind() {
        val t2 = Team(TeamId("T2"), "T2", "Two")
        val after = before.copy(
            meet = meet.copy(name = "Renamed"),
            teams = listOf(t1, t2),
            athletes = listOf(a1.copy(firstName = "Ava")),
            entries = listOf(x1.copy(seedTime = null)),
            results = emptyList(),
        )
        val diff = MeetDiff.between(before, after)
        assertEquals(RecordChange(meet, meet.copy(name = "Renamed")), diff.meet)
        assertEquals(listOf(RecordChange(null, t2)), diff.teams)
        assertEquals(listOf(RecordChange(a1, a1.copy(firstName = "Ava")), RecordChange(a2, null)), diff.athletes)
        assertTrue(diff.events.isEmpty())
        assertEquals(2, diff.entries.size)
        assertEquals(listOf(RecordChange(r1, null)), diff.results)
        assertEquals(7, diff.size)
    }

    @Test fun applyingTheDiffGivesTheAfterStateAndTheReverseGivesTheBeforeState() {
        val after = before.copy(
            teams = listOf(t1, Team(TeamId("T2"), "T2", "Two")),
            athletes = listOf(a1),
            entries = listOf(x1.copy(exhibition = true)),
            results = listOf(r1.copy(status = ResultStatus.DISQUALIFIED, dqReason = "Turn")),
        )
        val diff = MeetDiff.between(before, after)
        assertSame(after, diff.applyTo(before))
        assertSame(before, diff.reversed().applyTo(after))
        assertEquals(diff, diff.reversed().reversed())
    }

    @Test fun knowsWhetherItIsTheLatestChange() {
        val after = before.copy(athletes = listOf(a1))
        val diff = MeetDiff.between(before, after)
        assertTrue(diff.isAppliedTo(after))
        assertFalse(diff.isAppliedTo(before))
        assertTrue(diff.reversed().isAppliedTo(before))
        // Something else changed the same record since: no longer safe to undo.
        assertFalse(diff.isAppliedTo(after.copy(athletes = listOf(a1, a2.copy(lastName = "Other")))))
        // Unrelated changes don't matter.
        assertTrue(diff.isAppliedTo(after.copy(teams = listOf(t1.copy(name = "Unrelated")))))
    }

    @Test fun recordChangeNeedsOneSide() {
        assertFailsWith<IllegalArgumentException> { RecordChange<Team>(null, null) }
        assertTrue(RecordChange(null, t1).isAdded)
        assertTrue(RecordChange(t1, null).isRemoved)
        assertNull(RecordChange(t1, null).reversed().before)
    }
}
