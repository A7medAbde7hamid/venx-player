package com.venx.player.ui.playback

import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.EngineEvent
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.QueueIndex
import com.venx.player.ui.model.QueueOrigin
import com.venx.player.ui.model.QueueState
import com.venx.player.ui.model.Session
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.VenxResult
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The single seam between the UI and playback. Every call the screens make goes through this
 * interface, so swapping in the team's real controller touches one file (the Android wiring),
 * not the composables. It mirrors the contract they gave for this slice.
 */
interface PlaybackController {
    fun start()
    fun stop()
    fun restore(session: Session)

    fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin)
    fun next()
    fun previous()
    fun jumpTo(index: QueueIndex)

    fun play()
    fun pause()
    fun seekTo(position: PositionMs)

    val position: StateFlow<PositionMs>
    val failures: SharedFlow<EngineEvent.Failed>
    val machine: QueueMachine
}

/** The queue owner. The UI only reads its state. */
interface QueueMachine {
    val state: StateFlow<QueueState>
}

/** Thin holder so the screens never touch a controller directly. */
class PlayerController(private val controller: PlaybackController) {

    val state: StateFlow<QueueState> get() = controller.machine.state
    val position: StateFlow<PositionMs> get() = controller.position
    val failures: SharedFlow<EngineEvent.Failed> get() = controller.failures

    fun start() = controller.start()
    fun stop() = controller.stop()
    fun restore(session: Session) = controller.restore(session)

    fun play(tracks: List<Track>, index: Int): VenxResult<Unit> {
        if (tracks.isEmpty()) return VenxResult.Empty
        if (index !in tracks.indices) {
            return VenxResult.Failure(
                code = com.venx.player.ui.model.ErrorCode.INVALID_ARGUMENTS,
                detail = "index $index outside 0..${tracks.lastIndex}",
                retryable = false,
            )
        }
        controller.set(tracks, QueueIndex(index), QueueOrigin.APP)
        controller.play()
        return VenxResult.Success(Unit)
    }

    fun togglePlay() {
        if (controller.machine.state.value.playing) controller.pause() else controller.play()
    }

    fun pause() = controller.pause()
    fun next() = controller.next()
    fun previous() = controller.previous()
    fun seekTo(positionMs: Long) = controller.seekTo(PositionMs(positionMs))
    fun durationOf(track: Track): DurationMs = track.duration
}
