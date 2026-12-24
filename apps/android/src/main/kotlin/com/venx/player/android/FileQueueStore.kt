package com.venx.player.android

import android.content.Context
import com.venx.player.data.FileSessionStore
import com.venx.player.model.PlaybackSession
import com.venx.player.playback.QueueStore
import java.io.File

/**
 * The app's QueueStore over the file session store in core:data.
 *
 * The SQL store is the intended one; this exists because the Android SQLite driver pushed
 * dexing past what the build machine can package. Both sides of the swap are held to the
 * same contract by core:data's SessionStoreContractTest, so this is a tested store and not
 * an untested stand-in - and swapping it for DataQueueStore is one line in AppGraph.
 */
class FileQueueStore(context: Context) : QueueStore {

    private val store = FileSessionStore(File(context.filesDir, "session.txt"))

    override suspend fun save(session: PlaybackSession) = store.save(session)
    override suspend fun load(): PlaybackSession? = store.load()
    override suspend fun clear() = store.clear()
}
