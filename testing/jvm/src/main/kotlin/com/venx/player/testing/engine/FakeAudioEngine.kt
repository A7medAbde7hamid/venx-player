package com.venx.player.testing.engine

import com.venx.player.model.DurationMs
import com.venx.player.model.ErrorCode
import com.venx.player.model.PositionMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import com.venx.player.playback.AudioEngine
import com.venx.player.playback.EngineEvent
import com.venx.player.playback.Prepared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/**
 * A deterministic engine for the contract suite: no platform, no decoder, no audio.
 *
 * It exists so the suite that the Media3 adapter must pass can be written and run
 * somewhere. Everything it does is what the interface promises: it accepts a prepare
 * with a generation and gives the generation back, it reports positions while playing,
 * it reports an ended event when the row runs out, and it refuses a track it cannot
 * open. Anything the fake does that the adapter cannot is a bug in the fake.
 */
class FakeAudioEngine(
    private val scope: CoroutineScope,
    private val tickMillis: Long = 20L,
    /** Time spent inside prepare. A stress test uses it to widen the contended region. */
    private val prepareDelayMillis: Long = 0L,
    /** Tracks the fake can open. Anything else is refused the way a missing file is. */
    private val openable: (Track) -> Boolean = { true },
    /**
     * Tracks whose bytes it can decode. A track that opens and cannot be decoded fails
     * through events, asynchronously, the way a real decoder reports one (A-31).
     */
    private val decodable: (Track) -> Boolean = { true },
) : AudioEngine {

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64)
    override val events: Flow<EngineEvent> = _events

    private var generation: Long = 0
    private var track: Track? = null
    private var position: Long = 0
    private var length: Long = 0
    private var playing = false
    @Volatile private var rateValue = com.venx.player.model.PlaybackRate(1f)
    private var released = false
    private var ticker: Job? = null

    /**
     * How many collectors are subscribed to [events] right now. The flow has no replay,
     * so a controller that has not subscribed yet will drop what the engine emits; a
     * test can assert the subscription is live instead of sleeping and hoping.
     */
    val subscriberCount: Int get() = _events.subscriptionCount.value

    /** Every prepare this engine was asked for, in order, for tests about the controller. */
    val prepares: MutableList<Pair<TrackId, Long>> = mutableListOf()

    override suspend fun prepare(track: Track, generation: Long): VenxResult<Prepared> {
        if (released) return VenxResult.Failed(ErrorCode.IO, "engine released", retryable = false)
        if (!openable(track)) {
            _events.emit(EngineEvent.Failed(track.id, ErrorCode.NOT_FOUND))
            return VenxResult.Failed(ErrorCode.NOT_FOUND, "cannot open " + track.id.raw, retryable = false)
        }
        if (prepareDelayMillis > 0L) delay(prepareDelayMillis)
        this.track = track
        this.generation = generation
        prepares += (track.id to generation)
        this.position = 0
        this.length = track.duration.value
        val ready = Prepared.Ready(generation, track.id, DurationMs(length))
        if (!decodable(track)) {
            // Opens, then fails the way a decoder does: after prepare has answered, on
            // the event stream. Never as a refusal - that is A-31's second half.
            _events.emit(EngineEvent.Failed(track.id, ErrorCode.UNSUPPORTED_FORMAT))
            return VenxResult.Ok(ready)
        }
        _events.emit(EngineEvent.Prepared(ready))
        return VenxResult.Ok(ready)
    }

    override suspend fun play() {
        if (released || track == null) return
        playing = true
        startTicker()
    }

    override suspend fun pause() {
        playing = false
        ticker?.cancel()
        ticker = null
    }

    override suspend fun seekTo(position: PositionMs) {
        if (released || track == null) return
        seeks += position
        this.position = position.value.coerceIn(0, length)
        _events.emit(EngineEvent.Position(PositionMs(this.position)))
    }

    /** Whether the fake believes it is playing, for tests about the transport. */
    val isPlaying: Boolean get() = playing

    /** Where the fake's playhead is, for tests about a restored position. */
    val playhead: PositionMs get() = PositionMs(position)

    /** Every seek this engine was asked for, in order. */
    val seeks: MutableList<PositionMs> = mutableListOf()

    /** Test hook: report a failure the way a decoder does, through the event stream. */
    fun emitFailure(code: ErrorCode) {
        val id = track?.id ?: return
        _events.tryEmit(EngineEvent.Failed(id, code))
    }

    /** Test hook: report the end of the row the engine holds, the way a real end arrives. */
    fun emitEnded() {
        val id = track?.id ?: return
        _events.tryEmit(EngineEvent.Ended(generation, id))
    }

    override suspend fun setRate(rate: com.venx.player.model.PlaybackRate) {
        rateValue = rate
    }

    override val rate: com.venx.player.model.PlaybackRate get() = rateValue

    override fun release() {
        released = true
        playing = false
        ticker?.cancel()
        ticker = null
        track = null
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (playing && !released) {
                delay(tickMillis)
                position = (position + tickMillis).coerceAtMost(length)
                _events.emit(EngineEvent.Position(PositionMs(position)))
                if (position >= length) {
                    playing = false
                    val id = track?.id ?: return@launch
                    _events.emit(EngineEvent.Ended(generation, id))
                    return@launch
                }
            }
        }
    }
}
