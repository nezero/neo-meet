package dev.onemeet.app.live

import dev.onemeet.app.MeetSession
import dev.onemeet.app.SampleMeet
import dev.onemeet.core.model.EventId
import dev.onemeet.core.model.MeetSnapshot
import dev.onemeet.live.LivePaths
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Remembers what it was sent; [failing] makes every call throw, as an unreachable destination would. */
class RecordingSink : LiveSink {
    val docs = linkedMapOf<String, String>()
    val writes = mutableListOf<String>()
    val deletes = mutableListOf<String>()
    var failing = false

    override fun write(path: String, text: String) {
        if (failing) throw java.io.IOException("Network is unreachable")
        writes += path
        docs[path] = text
    }

    override fun delete(path: String) {
        if (failing) throw java.io.IOException("Network is unreachable")
        deletes += path
        docs.remove(path)
    }
}

class LiveUploaderTest {
    @Test fun sendsOnlyWhatChangedAndTheMeetLast() {
        val sink = RecordingSink()
        val uploader = LiveUploader(sink)
        val docs = mapOf(LivePaths.MEET to "m1", "events/1.json" to "e1", "events/2.json" to "e2")
        assertEquals(3, uploader.sync(docs))
        assertEquals(listOf("events/1.json", "events/2.json", LivePaths.MEET), sink.writes, "meet.json last, so the events it names are there")
        sink.writes.clear()
        assertEquals(0, uploader.sync(docs))
        assertEquals(2, uploader.sync(docs + ("events/2.json" to "e2b") + (LivePaths.MEET to "m2")))
        assertEquals(listOf("events/2.json", LivePaths.MEET), sink.writes)
    }

    @Test fun deletesWhatsGoneAfterTheMeet() {
        val sink = RecordingSink()
        val uploader = LiveUploader(sink)
        uploader.sync(mapOf(LivePaths.MEET to "m1", "events/1.json" to "e1", "events/2.json" to "e2"))
        sink.writes.clear()
        assertEquals(2, uploader.sync(mapOf(LivePaths.MEET to "m2", "events/1.json" to "e1")))
        assertEquals(listOf(LivePaths.MEET), sink.writes)
        assertEquals(listOf("events/2.json"), sink.deletes)
        assertEquals(setOf(LivePaths.MEET, "events/1.json"), sink.docs.keys)
    }

    @Test fun aFailurePartWayCarriesOnNextTime() {
        val sink = object : LiveSink {
            val written = mutableListOf<String>()
            var allow = 1
            override fun write(path: String, text: String) {
                if (allow-- <= 0) throw java.io.IOException("Timed out")
                written += path
            }
            override fun delete(path: String) = Unit
        }
        val uploader = LiveUploader(sink)
        val docs = mapOf(LivePaths.MEET to "m", "events/1.json" to "e1", "events/2.json" to "e2")
        assertTrue(runCatching { uploader.sync(docs) }.isFailure)
        assertEquals(2, uploader.pending(docs))
        sink.allow = 10
        assertEquals(2, uploader.sync(docs))
        assertEquals(listOf("events/1.json", "events/2.json", LivePaths.MEET), sink.written)
    }

    @Test fun aDestinationThatLostEverythingIsSentEverythingAgain() {
        val sink = object : LiveSink {
            val written = mutableListOf<String>()
            var lost = false
            override fun write(path: String, text: String) {
                written += path
                if (lost) {
                    lost = false
                    throw DestinationEmptied("The results server lost this meet")
                }
            }
            override fun delete(path: String) = Unit
        }
        val uploader = LiveUploader(sink)
        val docs = mapOf(LivePaths.MEET to "m1", "events/1.json" to "e1", "events/2.json" to "e2")
        uploader.sync(docs)
        sink.written.clear()
        sink.lost = true
        assertEquals(3, uploader.sync(docs + ("events/2.json" to "e2b")))
        assertEquals(listOf("events/2.json", "events/1.json", "events/2.json", LivePaths.MEET), sink.written, "the changed one, then everything")
        assertEquals(0, uploader.pending(docs + ("events/2.json" to "e2b")))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LivePublisherTest {
    private val at = LocalDateTime(2026, 12, 12, 9, 0)
    private val revision = MutableStateFlow(0L)
    private var meet: MeetSnapshot = SampleMeet.create()
    private var builds = 0
    private val sink = RecordingSink()

    private fun TestScope.publisher() = LivePublisher(
        sink, backgroundScope, revision, { builds++; MeetSession(meet) }, LiveOptions(),
        extra = mapOf("index.html" to "<html>"), now = { at }, worker = EmptyCoroutineContext,
    )

    /** Runs the publisher until it has nothing left to do for a while (it lives in the background scope, which advanceUntilIdle leaves alone). */
    private fun TestScope.settle() {
        advanceTimeBy(90.seconds)
        runCurrent()
    }

    private fun change(edit: (MeetSnapshot) -> MeetSnapshot) {
        meet = edit(meet)
        revision.value++
    }

    @Test fun publishesEverythingWhenItStarts() = runTest {
        val publisher = publisher()
        publisher.start()
        assertIs<PublishStatus.Starting>(publisher.status)
        settle()
        assertEquals(meet.events.size + 4, sink.docs.size)
        assertEquals("<html>", sink.docs["index.html"])
        assertEquals(PublishStatus.UpToDate(at), publisher.status)
    }

    @Test fun aBurstOfEditsIsOneUpdateWithOnlyTheChangedDocuments() = runTest {
        val publisher = publisher()
        publisher.start()
        settle()
        sink.writes.clear()
        builds = 0
        repeat(5) { i -> change { m -> m.copy(meet = m.meet.copy(name = "Winter Invite $i")) }; advanceTimeBy(200) }
        settle()
        assertEquals(1, builds, "edits within a second of each other are published together")
        assertEquals(listOf(LivePaths.MEET), sink.writes, "only the meet's name changed")
        assertTrue(sink.docs.getValue(LivePaths.MEET).contains("Winter Invite 4"))
    }

    @Test fun aDeletedEventIsRemoved() = runTest {
        publisher().start()
        settle()
        change { m -> m.copy(events = m.events.filter { it.id != EventId("E2") }, entries = m.entries.filter { it.eventId != EventId("E2") }, sessions = m.sessions.map { it.withoutEvents(listOf(EventId("E2"))) }) }
        settle()
        assertEquals(listOf(LivePaths.event("2")), sink.deletes)
    }

    @Test fun whileTheDestinationFailsItSaysSoAndKeepsTrying() = runTest {
        sink.failing = true
        val publisher = publisher()
        publisher.start()
        advanceTimeBy(1.seconds)
        runCurrent()
        val failing = assertIs<PublishStatus.Failing>(publisher.status)
        assertEquals("Network is unreachable", failing.reason)
        assertEquals(meet.events.size + 4, failing.waiting)
        assertEquals(2.seconds, failing.retryIn)
        // Still failing: the wait grows.
        advanceTimeBy(2.seconds + 1.seconds)
        runCurrent()
        assertEquals(4.seconds, assertIs<PublishStatus.Failing>(publisher.status).retryIn)
        // Back: everything goes.
        sink.failing = false
        settle()
        assertEquals(PublishStatus.UpToDate(at), publisher.status)
        assertEquals(meet.events.size + 4, sink.docs.size)
    }

    @Test fun stoppingStopsPublishing() = runTest {
        val publisher = publisher()
        publisher.start()
        settle()
        publisher.stop()
        sink.writes.clear()
        change { m -> m.copy(meet = m.meet.copy(name = "After")) }
        settle()
        assertTrue(sink.writes.isEmpty())
        assertTrue(!publisher.isRunning)
    }

    @Test fun waitsGrowToAMinute() {
        assertEquals(listOf(2, 4, 8, 16, 32, 60, 60).map { it.seconds }, (1..7).map { LivePublisher.backoff(it) })
    }
}

class CombinedStatusTest {
    private val nine = LocalDateTime(2026, 12, 12, 9, 0, 0)
    private val failing = PublishStatus.Failing("Down", 2, 4.seconds)

    @Test fun upToDateWhenAnyCopyIsFailingWhenAllAre() {
        assertEquals(PublishStatus.Starting, combined(emptyList()))
        assertEquals(PublishStatus.UpToDate(nine), combined(listOf(failing, PublishStatus.UpToDate(nine))))
        assertEquals(PublishStatus.UpToDate(nine.copyMinute(5)), combined(listOf(PublishStatus.UpToDate(nine), PublishStatus.UpToDate(nine.copyMinute(5)))))
        assertEquals(failing, combined(listOf(failing, failing.copy(reason = "Other"))))
        assertEquals(PublishStatus.Starting, combined(listOf(failing, PublishStatus.Starting)))
    }

    private fun LocalDateTime.copyMinute(minute: Int) = LocalDateTime(year, month, day, hour, minute, second)
}
