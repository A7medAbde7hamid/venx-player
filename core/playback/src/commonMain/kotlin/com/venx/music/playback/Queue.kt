package com.venx.music.playback

import com.venx.music.model.TrackId
import kotlinx.coroutines.flow.StateFlow

/**
 * INV-1: the single queue owner. Contract only at P0; the implementation and
 * the generation counter are P2 (FINAL_ARCHITECTURE.md 5.2, 10).
 */
interface Queue {
    val current: StateFlow<TrackId?>
    fun onTrackEnded(generation: Long, trackId: TrackId)
}
