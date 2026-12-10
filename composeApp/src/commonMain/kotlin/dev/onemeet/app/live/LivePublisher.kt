package dev.onemeet.app.live

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.app.MeetSession
import dev.onemeet.live.LivePaths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Where live documents go: a folder, the built-in web server, a results server. Calls may block and throw. */
interface LiveSink {
    /** Writes (or replaces) the document at [path] ("meet.json", "events/12.json"). */
    fun write(path: String, text: String)

    /** Removes the document at [path]; nothing happens if it isn't there. */
    fun delete(path: String)
}

/**
 * Thrown by a [LiveSink] that finds the destination lost what was sent before (a results server purged the
 * meet, or is a fresh copy after an outage): the uploader then sends everything again.
 */
class DestinationEmptied(message: String) : Exception(message)

/**
 * Sends documents to a [LiveSink], only those that changed since it last sent them, and deletes those that
 * are gone. A failure part way keeps what was sent, so the next [sync] carries on from there.
 */
class LiveUploader(private val sink: LiveSink) {
    private val sent = mutableMapOf<String, String>()

    /** How many writes and deletes [docs] still needs. */
    fun pending(docs: Map<String, String>): Int = docs.count { (path, text) -> sent[path] != text } + sent.keys.count { it !in docs }

    /**
     * Brings the sink up to [docs]; returns how many documents it wrote or deleted. `meet.json` goes last,
     * so a reader who sees a new event in it finds that event's document; deletes come after it, once it no
     * longer names them.
     */
    fun sync(docs: Map<String, String>): Int = try {
        send(docs)
    } catch (_: DestinationEmptied) {
        sent.clear()
        send(docs)
    }

    private fun send(docs: Map<String, String>): Int {
        val changed = docs.filter { (path, text) -> sent[path] != text }.keys.sortedBy { it == LivePaths.MEET }
        for (path in changed) {
            val text = docs.getValue(path)
            sink.write(path, text)
            sent[path] = text
        }
        val gone = sent.keys.filter { it !in docs }
        for (path in gone) {
            sink.delete(path)
            sent.remove(path)
        }
        return changed.size + gone.size
    }
}

/** How live publishing is going, for the status bar. */
sealed interface PublishStatus {
    data object Starting : PublishStatus
    data class UpToDate(val at: LocalDateTime) : PublishStatus
    data class Failing(val reason: String, val waiting: Int, val retryIn: Duration) : PublishStatus
}

/**
 * Keeps a [LiveSink] up to date with the meet: after each change ([changes] emits) and a moment of quiet,
 * it builds the documents ([LiveFeed]) and sends the changed ones. While the sink fails it retries with
 * growing waits. Runs in [scope] (the UI's, so [session] can read the editor); building and sending run on
 * [worker], so the screen never waits for the network.
 */
class LivePublisher(
    sink: LiveSink,
    private val scope: CoroutineScope,
    private val changes: Flow<*>,
    /** The meet as it is now. */
    private val session: () -> MeetSession,
    private val options: LiveOptions,
    /** Published as they are, with the meet's documents: the web viewer page. */
    private val extra: Map<String, String> = emptyMap(),
    private val now: () -> LocalDateTime,
    private val worker: CoroutineContext = Dispatchers.Default,
    private val quiet: Duration = 1.seconds,
    private val retryDelay: (failures: Int) -> Duration = ::backoff,
) {
    private val uploader = LiveUploader(sink)
    private var job: Job? = null

    var status: PublishStatus by mutableStateOf(PublishStatus.Starting)
        private set

    val isRunning: Boolean get() = job?.isActive == true

    fun start() {
        if (isRunning) return
        job = scope.launch {
            val wake = Channel<Unit>(Channel.CONFLATED)
            wake.trySend(Unit) // publish straight away
            launch { changes.collect { wake.trySend(Unit) } }
            var failures = 0
            while (isActive) {
                wake.receive()
                delay(quiet) // let a burst of edits settle; changes meanwhile are folded into this one
                wake.tryReceive()
                val meet = session()
                val docs = withContext(worker) { LiveFeed.build(meet, now(), options) + extra }
                try {
                    withContext(worker) { uploader.sync(docs) }
                    failures = 0
                    status = PublishStatus.UpToDate(now())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures++
                    val wait = retryDelay(failures)
                    status = PublishStatus.Failing(e.message ?: e::class.simpleName ?: "Unknown error", uploader.pending(docs), wait)
                    delay(wait)
                    wake.trySend(Unit)
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        /** 2 s, 4 s, 8 s … at most a minute. */
        fun backoff(failures: Int): Duration = (1 shl failures.coerceIn(1, 6)).seconds.coerceAtMost(60.seconds)
    }
}
