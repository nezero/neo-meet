package dev.onemeet.data

import dev.onemeet.data.history.ChangeDescriber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChangeDescriberTest {
    @Test fun describesWithNamesEvenAfterDeletion() = MeetFile.inMemory(TestData.snapshot).use { file ->
        val repo = file.repository
        repo.deleteEntry(TestData.leoBackNt.id)
        repo.deleteAthlete(TestData.leo.id)
        val changes = repo.changes().map { it.change }
        val describe = ChangeDescriber(changes)::describe
        val texts = changes.map(describe)
        assertTrue("Team BS (Bay Sharks)" in texts, "$texts")
        assertTrue("Athlete Adams, Ava" in texts)
        assertTrue("Entry: Adams, Ava in event 1 (seed 1:05.32)" in texts, "$texts")
        assertTrue("Result 1:04.10 for Adams, Ava in event 1" in texts, "$texts")
        assertTrue("Result DQ 1:10.00 for Baker, Mia in event 1 (Freestyle: no touch on turn)" in texts, "$texts")
        assertTrue(texts.any { it.startsWith("Entry: Bay Sharks 'A'".replace("Bay Sharks", "BS")) && "legs Chen, Zoe" in it }, "$texts")
        assertEquals("Entry removed: Evans, Leo in event 2", texts[texts.size - 2], "names survive deletion")
        assertEquals("Athlete Evans, Leo deleted", texts.last())
    }
}
