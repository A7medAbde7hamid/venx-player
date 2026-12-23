package com.venx.player.playback

import com.venx.player.model.PlaybackSession
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.flow.StateFlow

/**
 * INV-1: the single queue owner. Contract only — the machine is P1-C5's work and
 * the generation counter is part of it (FINAL_ARCHITECTURE.md 5.2, 10).
 *
 * `state` is the whole of what a consumer may see. The mutator is
 * [QueueWriter], which is `internal`, so no module outside this one can reach it.
 */
interface Queue {
    val state: StateFlow<QueueState>
    fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin)
    fun next(): Track?
    fun previous(): Track?
    fun jumpTo(index: QueueIndex): Track?
    fun onTrackEnded(generation: Long, trackId: TrackId)
    fun restore(saved: PlaybackSession)
    suspend fun snapshot(): PlaybackSession
}

/**
 * The one mutator. Implemented once, in core:playback, and deliberately not
 * visible outside it: a second writer is what the generation counter cannot stop
 * and what `checkQueueWriters` exists to catch.
 */
internal interface QueueWriter {
    fun apply(transition: QueueTransition): QueueState
}
