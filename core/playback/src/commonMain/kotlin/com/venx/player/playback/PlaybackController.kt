package com.venx.player.playback

import com.venx.player.model.PlaybackSession
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The glue between the machine and whatever engine is behind [AudioEngine] (P1-C13).
 *
 * It owns no order and decides nothing about what plays next - the machine does that
 * (R5) and the engine only reports what it did. What it owns is the one decision the
 * machine cannot make for itself: **when to prepare**. That decision lives here, in
 * [sync], and nowhere else. It is driven by the current row changing, never by a timer
 * or a poll, and it is refused outright while a restore is pending, so nothing is
 * prepared before the gate opens.
 *
 * [trackFor] resolves a row to the row's [Track]. The machine holds its rows privately
 * and this class deliberately does not reach into it; the caller - the app, which has
 * the repository - supplies the lookup.
 */
class PlaybackController(
    private val machine: QueueMachine,
    private val engine: AudioEngine,
    private val trackFor: (TrackId) -> Track?,
    private val scope: CoroutineScope,
) {

    /** The row and generation last handed to the engine, so a repeat is not a prepare. */
    private var prepared: Pair<TrackId, Long>? = null
    private var eventsJob: Job? = null
    private var stateJob: Job? = null

    /**
     * Starts listening. Idempotent: a second call does not double-subscribe.
     *
     * The event collector is launched UNDISPATCHED, so it is subscribed to the engine
     * before this returns. That matters because [AudioEngine.events] has no replay: a
     * launched-but-not-yet-running collector drops whatever the engine emits in the
     * meantime, and the engine's first ended event is exactly the one a caller produces
     * right after starting. "Call start() before the first command" is only a promise if
     * start() has actually subscribed when it returns.
     *
     * The state collector stays dispatched: its flow replays the current state, so a
     * late subscription loses nothing, and running it here would put a prepare on the
     * caller's thread.
     */
    fun start() {
        if (eventsJob != null) return
        eventsJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            engine.events.collect { machine.onEngineEvent(it) }
        }
        stateJob = scope.launch { machine.state.collect { sync() } }
    }

    fun stop() {
        eventsJob?.cancel(); eventsJob = null
        stateJob?.cancel(); stateJob = null
    }

    /**
     * Applies a saved session through the machine's own restore, then prepares what it
     * restored to. The gate is the machine's: this does not open it early, it is the
     * call that opens it.
     */
    suspend fun restore(session: PlaybackSession) {
        machine.restore(session)
        sync()
    }

    /** Sets a queue and prepares the row it starts on. */
    suspend fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin): VenxResult<Track?> {
        val result = machine.set(tracks, startAt, origin)
        sync()
        return result
    }

    suspend fun next(origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> {
        val result = machine.next(origin)
        sync()
        return result
    }

    suspend fun previous(origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> {
        val result = machine.previous(origin)
        sync()
        return result
    }

    suspend fun jumpTo(index: QueueIndex, origin: QueueOrigin = QueueOrigin.App): VenxResult<Track?> {
        val result = machine.jumpTo(index, origin)
        sync()
        return result
    }

    /**
     * The one place a prepare is decided.
     *
     * Nothing while a restore is pending; nothing when there is no current row; nothing
     * when the engine already holds this row at this generation. Everything else asks
     * the engine to prepare the current row under the machine's current generation.
     */
    private suspend fun sync() {
        if (machine.restoring) return
        val current = machine.state.value.current ?: return
        val generation = machine.generation
        if (prepared == (current to generation)) return
        val track = trackFor(current) ?: return
        prepared = current to generation
        engine.prepare(track, generation)
    }
}
