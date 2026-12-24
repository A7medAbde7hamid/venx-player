package com.venx.player.android

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The real engine, behind the same interface the fake implements
 * (FINAL_ARCHITECTURE.md 5.2, P1-C13).
 *
 * It owns exactly one ExoPlayer and nothing else. It does not know what a queue is,
 * what plays next, or why a row became current: the machine decides order (R5) and
 * this class reports what the engine did. The generation it is handed at prepare is
 * stored and echoed on the ended event, which is the whole reason prepare takes it.
 *
 * Everything platform-specific lives here and nowhere else: a MediaItem, the player's
 * own error codes mapped to [ErrorCode], and a position poll because Media3 reports
 * position on request rather than pushing it.
 */
class Media3AudioEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val positionIntervalMillis: Long = POSITION_INTERVAL_MS,
) : AudioEngine {

    private val player: ExoPlayer = ExoPlayer.Builder(context).build()
    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 64)
    override val events: Flow<EngineEvent> = _events

    private var generation: Long = 0
    private var current: TrackId? = null
    private var preparedDuration: Long = 0
    private var released = false
    private var poller: Job? = null

    init {
        player.addListener(object : Player.Listener {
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
    }

    override suspend fun prepare(track: Track, generation: Long): VenxResult<Prepared> {
        if (released) return VenxResult.Failed(ErrorCode.IO, "engine released", retryable = false)
        return try {
            this.generation = generation
            this.current = track.id
            player.setMediaItem(MediaItem.fromUri(uriOf(track)))
            player.prepare()
            val length = if (player.duration > 0L) player.duration else track.duration.value
            preparedDuration = length
            val ready = Prepared.Ready(generation, track.id, DurationMs(length))
            _events.tryEmit(EngineEvent.Prepared(ready))
            VenxResult.Ok(ready)
        } catch (e: Exception) {
            _events.tryEmit(EngineEvent.Failed(track.id, ErrorCode.IO))
            VenxResult.Failed(ErrorCode.IO, e.message, retryable = false)
        }
    }

    override suspend fun play() {
        if (released) return
        player.play()
        startPolling()
    }

    override suspend fun pause() {
        player.pause()
        stopPolling()
    }

    override suspend fun seekTo(position: PositionMs) {
        if (released) return
        val clamped = position.value.coerceIn(0L, if (preparedDuration > 0L) preparedDuration else position.value)
        player.seekTo(clamped)
        _events.tryEmit(EngineEvent.Position(PositionMs(clamped)))
    }

    override fun release() {
        released = true
        stopPolling()
        player.release()
    }

    private fun startPolling() {
        if (poller != null) return
        poller = scope.launch {
            while (isActive && !released) {
                if (player.isPlaying) _events.tryEmit(EngineEvent.Position(PositionMs(player.currentPosition)))
                delay(positionIntervalMillis)
            }
        }
    }

    private fun stopPolling() {
        poller?.cancel()
        poller = null
    }

    private fun uriOf(track: Track): Uri =
        if (track.relPath.startsWith("file:") || track.relPath.startsWith("content:")) {
            Uri.parse(track.relPath)
        } else {
            Uri.fromFile(java.io.File(track.relPath))
        }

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
        const val POSITION_INTERVAL_MS = 200L
    }
}
