package com.venx.player.model

/**
 * What a restore brings back: the queue, and where playback had got to.
 *
 * The two travel together because they are saved and restored together, and a
 * pair passed as two arguments is how a queue eventually comes back at the
 * previous session's position. Position is not a property of the queue: the
 * queue is what will play, the position is where the playhead was, and
 * [QueueState] deliberately holds only the first.
 */
data class PlaybackSession(
    val state: QueueState,
    val position: PositionMs,
)
