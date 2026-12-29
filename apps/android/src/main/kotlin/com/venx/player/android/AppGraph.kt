package com.venx.player.android

import android.content.Context
import com.venx.player.model.QueueState
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.PlaybackController
import com.venx.player.playback.QueueMachine
import com.venx.player.playback.QueueStore
import com.venx.player.playback.SessionPersister
import com.venx.player.lyrics.LyricsRequest
import com.venx.player.lyrics.LyricsResult
import com.venx.player.lyrics.UnavailableReason
import com.venx.player.lyrics.SidecarLyricsReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's one of each: the queue machine, the engine behind it, the controller that
 * joins them, and the store that survives the process (P1-C13, P1-C7).
 *
 * [start] is the launch order and it matters: the controller subscribes to the engine
 * before anything is prepared, the saved session is applied through the machine's own
 * gate, and only then does the persister begin writing. Restoring after a command would
 * overwrite what the user asked for; persisting before the restore would overwrite the
 * session with the empty queue a launch starts from.
 */
class AppGraph(private val context: Context, private val scope: CoroutineScope) {

    private val machine = QueueMachine()
    private val engine = Media3AudioEngine(context, scope)
    private val tracks = ConcurrentHashMap<TrackId, Track>()

    // The interface core:data's SQLDelight store also satisfies; see FileQueueStore for
    // why this slice persists to a file instead.
    val store: QueueStore = FileQueueStore(context)
    val controller = PlaybackController(machine, engine, { id -> tracks[id] }, scope)
    val persister = SessionPersister(machine, store, scope)

    /** What the screen renders. */
    val state: StateFlow<QueueState> get() = machine.state

    /**
     * Rows resolved by [remember] so the controller can prepare what the list shows.
     *
     * The scan landing is the moment a queue restored before it can finally be prepared: a
     * saved session names rows by id, and until the library has those rows the controller has
     * nothing to hand the engine. That is why this asks the controller to look again rather
     * than only filling the map - a cold start would otherwise come back at the saved row and
     * do nothing with it until the person pressed something.
     */
    suspend fun remember(list: List<Track>) {
        list.forEach { tracks[it.id] = it }
        controller.rowsResolved()
    }

    /**
     * The row behind a queue entry. The machine knows a track by id; only the library knows
     * what to call it, so anything that renders a current track asks here rather than printing
     * the id. A missing row is null, not an exception: the queue can outlive a rescan that
     * dropped the file.
     */
    fun track(id: TrackId): Track? = tracks[id]

    private val lyricsReader = SidecarLyricsReader()

    /** The folder the person granted for lyrics, and whether it can still be read. */
    val lyricsGrant: LyricsFolder.Grant get() = LyricsFolder.state(context)

    /** Remembers a folder the person picked, so the next lookup can reach their lyrics. */
    fun saveLyricsFolder(uri: android.net.Uri, resultFlags: Int): Boolean =
        LyricsFolder.save(context, uri, resultFlags)

    /**
     * The sidecar lyrics beside a track's audio file, or the ordinary "none" the reader returns.
     *
     * The reader is handed a folder and nothing else, and the folder is resolved by
     * [SidecarLookup] on this device. Nothing here reaches a network: local files only, which is
     * the whole of the lyrics scope for this build.
     */
    fun lyrics(track: Track): LyricsResult {
        val name = track.fileName ?: return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)
        val directory = SidecarLookup.directory(context, track)
            ?: return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)
        val request = LyricsRequest(
            fileName = name,
            title = track.title,
            artist = track.artist,
            durationMs = track.duration.value,
        )
        return lyricsReader.read(request, directory)
    }

    suspend fun start() {
        controller.start()
        controller.restore(store.load() ?: QueueMachine.emptySession())
        persister.start()
    }

    fun stop() {
        persister.stop()
        controller.stop()
        engine.release()
    }
}
