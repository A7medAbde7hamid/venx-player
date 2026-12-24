package com.venx.player.playback

import com.venx.player.model.PositionMs
import com.venx.player.model.Track
import com.venx.player.model.VenxResult
import kotlinx.coroutines.flow.Flow

/**
 * The engine the queue drives (FINAL_ARCHITECTURE.md 5.2). A seek takes a
 * PositionMs, never a bare number: the same rule that keeps a time in a type
 * everywhere else applies to the interface the platform adapter implements.
 */
interface AudioEngine {
    /** prepared, ended, failed, position */
    val events: Flow<EngineEvent>
    /**
     * Prepares [track] for playback under [generation], the token the queue minted
     * for this prepare. The generation is carried in and echoed back on the ended
     * event, which is how the machine tells a late ended for a row it has left from
     * the ended of the row it is on.
     */
    suspend fun prepare(track: Track, generation: Long): VenxResult<Prepared>
    suspend fun play()
    suspend fun pause()
    suspend fun seekTo(position: PositionMs)
    fun release()
}
