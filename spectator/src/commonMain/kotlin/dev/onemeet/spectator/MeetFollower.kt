package dev.onemeet.spectator

import dev.onemeet.live.LiveEvent
import dev.onemeet.live.LiveMeet
import dev.onemeet.live.LivePaths
import dev.onemeet.live.LiveScores
import dev.onemeet.live.LiveTeams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A document read for the meet, with the fingerprint it had. */
data class Loaded(val fingerprint: String?, val value: Any)

/** What's known of a followed meet. */
data class MeetState(
    val meet: LiveMeet? = null,
    /** Documents read so far (events, scores, teams), by path. */
    val docs: Map<String, Loaded> = emptyMap(),
    /** Why the last check failed, or `null`. What was read before stays. */
    val problem: String? = null,
    /** Whether the first check is still under way. */
    val loading: Boolean = true,
) {
    fun event(key: String): LiveEvent? = docs[LivePaths.event(key)]?.value as? LiveEvent
    val scores: LiveScores? get() = docs[LivePaths.SCORES]?.value as? LiveScores
    val teams: LiveTeams? get() = docs[LivePaths.TEAMS]?.value as? LiveTeams
}

/**
 * Keeps a meet up to date while someone looks at it: re-reads `meet.json` every [interval] and the documents
 * the screen [want]s whenever their fingerprint changes. Runs in [scope] (the screen's); stops with it or
 * [stop]. Failures are kept in [MeetState.problem] and it keeps trying.
 */
class MeetFollower(
    private val client: LiveClient,
    private val scope: CoroutineScope,
    private val interval: Duration = 5.seconds,
) {
    private val _state = MutableStateFlow(MeetState())
    val state: StateFlow<MeetState> = _state.asStateFlow()

    val address: MeetAddress get() = client.address

    private val wanted = MutableStateFlow<Set<String>>(emptySet())
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                refresh()
                withTimeoutOrNull(interval) { wake.receive() }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** The documents the screen shows (e.g. `events/12F.json`); new ones are read straight away. */
    fun want(paths: Set<String>) {
        val before = wanted.value
        wanted.value = paths
        if (!before.containsAll(paths)) wake.trySend(Unit)
    }

    /** Checks now (pull to refresh). */
    fun refreshNow() {
        wake.trySend(Unit)
    }

    /** One check: the meet, then each wanted document whose fingerprint changed (or that the meet doesn't fingerprint). */
    suspend fun refresh() {
        try {
            val meet = client.meet()
            val docs = _state.value.docs.filterKeys { it in meet.docs || meet.docs.isEmpty() }.toMutableMap()
            _state.update { it.copy(meet = meet, docs = docs.toMap(), problem = null, loading = false) }
            for (path in wanted.value) {
                if (meet.docs.isNotEmpty() && path !in meet.docs) continue // not published (an event that's gone)
                val fingerprint = meet.docs[path]
                if (fingerprint != null && docs[path]?.fingerprint == fingerprint) continue
                docs[path] = Loaded(fingerprint, read(path, fingerprint))
                _state.update { it.copy(docs = docs.toMap()) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LiveUnavailable) {
            _state.update { it.copy(problem = e.message, loading = false) }
        }
    }

    private suspend fun read(path: String, fingerprint: String?): Any = when (path) {
        LivePaths.SCORES -> client.scores(path, fingerprint)
        LivePaths.TEAMS -> client.teams(path, fingerprint)
        else -> client.event(path, fingerprint)
    }
}
