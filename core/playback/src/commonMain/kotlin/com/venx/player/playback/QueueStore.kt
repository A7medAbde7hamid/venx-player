package com.venx.player.playback

import com.venx.player.model.PlaybackSession

/**
 * Where a session is kept between launches (FINAL_ARCHITECTURE.md 5.2).
 * Implemented in core:data; the contract lives here so the queue and the store
 * are described in the same module.
 */
interface QueueStore {
    suspend fun save(session: PlaybackSession)
    suspend fun load(): PlaybackSession?
    suspend fun clear()
}
