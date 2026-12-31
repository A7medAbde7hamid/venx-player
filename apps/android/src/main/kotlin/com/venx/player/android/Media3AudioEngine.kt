package com.venx.player.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.venx.player.model.DurationMs
import com.venx.player.model.ErrorCode
import com.venx.player.model.PlaybackRate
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.concurrent.FutureTask
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The real engine, behind the same interface the fake implements
 * (FINAL_ARCHITECTURE.md 5.2, P1-C13).
 *
 * It owns exactly one ExoPlayer and nothing else. It does not know what a queue is,
 * what plays next, or why a row became current: the machine decides order (R5) and
 * this class reports what the engine did. The generation it is handed at prepare is
 * stored and echoed on the ended event, which is the whole reason prepare takes it.
 *
 * The player belongs to a thread this class starts and owns. ExoPlayer throws
 * "Player is accessed on the wrong thread" the moment a caller touches it from anywhere
 * but its own looper, and in production this engine is driven by a media session, a
 * service and the UI at once - so the adapter, not the caller, is where the thread has
 * to be settled. Every access is marshalled onto [handler]; listeners and the position
 * poll come back on that same looper and leave through [events], which is safe to emit
 * from any thread. Callers may call from any thread, including the instrumentation
 * thread the contract suite runs on.
 *
 * Everything platform-specific lives here and nowhere else: a MediaItem, the player's
 * own error codes mapped to [ErrorCode], the openability check the interface needs at
 * prepare time, and a position poll because Media3 reports position on request rather
 * than pushing it.
 */
class Media3AudioEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val positionIntervalMillis: Long = POSITION_INTERVAL_MS,
) : AudioEngine {

    private val appContext: Context = context.applicationContext
    private val looperThread = HandlerThread(THREAD_NAME).apply { start() }
    private val handler: Handler = Handler(looperThread.looper)
    private val player: ExoPlayer

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64)
    override val events: Flow<EngineEvent> = _events

    @Volatile private var generation: Long = 0
    @Volatile private var current: TrackId? = null
    @Volatile private var preparedDuration: Long = 0
    @Volatile private var released = false
    private var poller: Job? = null

    init {
        // Built on the looper thread, because a Player created anywhere else is owned by
        // that other thread's looper and every later call from here would be wrong.
        player = call { buildPlayer() }
    }

    override suspend fun prepare(track: Track, generation: Long): VenxResult<Prepared> {
        if (released) return VenxResult.Failed(ErrorCode.IO, "engine released", retryable = false)
        // Media3 answers "cannot open this" asynchronously, on its listener, long after
        // prepare() returns. The interface answers it here or not at all, so the adapter
        // checks that the source can be opened before handing it over - and still reports
        // the engine's own failure if one arrives later.
        if (!canOpen(track)) {
            _events.tryEmit(EngineEvent.Failed(track.id, ErrorCode.NOT_FOUND))
            return VenxResult.Failed(ErrorCode.NOT_FOUND, "cannot open " + track.id.raw, retryable = false)
        }
        return try {
            val ready = onLooper {
                this.generation = generation
                this.current = track.id
                player.setMediaItem(MediaItem.fromUri(uriOf(track)))
                player.prepare()
                val length = if (player.duration > 0L) player.duration else track.duration.value
                preparedDuration = length
                Prepared.Ready(generation, track.id, DurationMs(length))
            }
            _events.tryEmit(EngineEvent.Prepared(ready))
            VenxResult.Ok(ready)
        } catch (e: Exception) {
            _events.tryEmit(EngineEvent.Failed(track.id, ErrorCode.IO))
            VenxResult.Failed(ErrorCode.IO, e.message, retryable = false)
        }
    }

    override suspend fun play() {
        if (released) return
        onLooper { player.play() }
        startPolling()
    }

    override suspend fun pause() {
        if (released) return
        onLooper { player.pause() }
        stopPolling()
    }

    override suspend fun seekTo(position: PositionMs) {
        if (released) return
        val clamped = onLooper {
            val limit = if (preparedDuration > 0L) preparedDuration else position.value
            val at = position.value.coerceIn(0L, limit)
            player.seekTo(at)
            at
        }
        _events.tryEmit(EngineEvent.Position(PositionMs(clamped)))
    }

    /**
     * Speed, with the pitch held where it was. Media3 takes both in one object, and the second
     * number is the whole promise of this control: 1.0f is "same voice, faster", and anything
     * else is a transposition nobody asked for.
     */
    override suspend fun setRate(rate: PlaybackRate) {
        if (released) return
        onLooper { player.setPlaybackParameters(PlaybackParameters(rate.value, PITCH_UNCHANGED)) }
    }

    override val rate: PlaybackRate get() = PlaybackRate(playbackParameters.speed)

    /** The player's own parameters, for the suite that proves the pitch never moved. */
    internal val playbackParameters: PlaybackParameters get() = call { player.playbackParameters }

    override fun release() {
        if (released) return
        released = true
        stopPolling()
        // Posted rather than called: the player is the looper thread's, and the thread
        // is quit behind it so nothing is left running after the engine is gone.
        handler.post {
            player.release()
            looperThread.quitSafely()
        }
    }

    private fun buildPlayer(): ExoPlayer {
        val built = ExoPlayer.Builder(appContext)
            .setLooper(looperThread.looper)
            .build()

        // FR-20, and the half of it that is the engine's rather than the session's.
        //
        // The attributes say what this audio *is*, which is what decides ducking against a
        // navigation prompt and pausing for a phone call. `handleAudioFocus = true` is the
        // engine doing the focus dance itself: it pauses on a transient loss and resumes on
        // gain, so a call does not need the session to relay anything.
        //
        // `setHandleAudioBecomingNoisy(true)` is the wired headset: the platform reports the
        // plug being pulled as the route going noisy, and the player pauses. Without these
        // two the app keeps playing out loud when the cable comes out, which is the defect
        // AC-20 names.
        built.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ true,
        )
        built.setHandleAudioBecomingNoisy(true)
        built.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    val id = current ?: return
                    _events.tryEmit(EngineEvent.Ended(generation, id))
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val id = current ?: return
                _events.tryEmit(EngineEvent.Failed(id, codeFor(error)))
            }
        })
        return built
    }

    /**
     * Whether the source behind [track] can be opened at all. A file has to exist; a
     * content URI has to resolve. This is the only synchronous answer the interface can
     * carry, and it is what keeps "cannot open" a refusal rather than a prepare that
     * reports ready and then fails in the caller's hands.
     */
    private fun canOpen(track: Track): Boolean = try {
        val uri = uriOf(track)
        when (uri.scheme) {
            "file" -> uri.path?.let { File(it).let { f -> f.isFile && f.canRead() } } ?: false
            "content" -> appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            else -> true
        }
    } catch (e: Exception) {
        false
    }

    /**
     * Whether the calling thread is this engine's own looper. The contract suite uses it
     * to prove it never drives the engine from the engine's thread (A-30).
     */
    internal fun isOnEngineLooper(): Boolean = Looper.myLooper() === looperThread.looper

    private fun startPolling() {
        if (poller != null) return
        poller = scope.launch {
            while (isActive && !released) {
                val playing = onLooper { player.isPlaying }
                if (playing) {
                    val at = onLooper { player.currentPosition }
                    _events.tryEmit(EngineEvent.Position(PositionMs(at)))
                }
                delay(positionIntervalMillis)
            }
        }
    }

    private fun stopPolling() {
        poller?.cancel()
        poller = null
    }

    /** A blocking call onto the player's thread, for the constructor and for tests of order. */
    private fun <T> call(block: () -> T): T {
        if (Looper.myLooper() === looperThread.looper) return block()
        val task = FutureTask(block)
        handler.post(task)
        return task.get()
    }

    /** The same, for a suspend caller: the thread is never blocked, the caller is. */
    private suspend fun <T> onLooper(block: () -> T): T = suspendCancellableCoroutine { cont ->
        val posted = handler.post {
            try {
                cont.resume(block())
            } catch (t: Throwable) {
                cont.resumeWithException(t)
            }
        }
        if (!posted) cont.cancel()
    }

    private fun uriOf(track: Track): Uri = TrackUris.uriOf(track)

    /** Media3's own taxonomy mapped once, at the boundary, as SR-22 requires. */
    private fun codeFor(error: PlaybackException): ErrorCode = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> ErrorCode.NOT_FOUND
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> ErrorCode.IO
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> ErrorCode.UNSUPPORTED_FORMAT
        else -> ErrorCode.IO
    }

    private companion object {
        /** Media3's pitch multiplier. 1f keeps the voice where it was. */
        const val PITCH_UNCHANGED = 1f
        const val POSITION_INTERVAL_MS = 200L
        const val THREAD_NAME = "venx-media3"
    }
}
