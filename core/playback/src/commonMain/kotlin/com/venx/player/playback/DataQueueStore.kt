package com.venx.player.playback

import com.venx.player.data.QueueSessionStore
import com.venx.player.model.PlaybackSession

/**
 * The `QueueStore` the app runs against, over the SQL session store in core:data.
 *
 * It exists as a separate three-line class because core:data cannot implement this
 * interface itself: checkModules allows core:data exactly one edge, to core:model, and
 * core:data -> core:playback is refused (FINAL_ARCHITECTURE 3). So the contract and the
 * adapter live in core:playback and the SQL lives in core:data.
 */
class DataQueueStore(private val sessions: QueueSessionStore) : QueueStore {
    override suspend fun save(session: PlaybackSession) = sessions.save(session)
    override suspend fun load(): PlaybackSession? = sessions.load()
    override suspend fun clear() = sessions.clear()
}
