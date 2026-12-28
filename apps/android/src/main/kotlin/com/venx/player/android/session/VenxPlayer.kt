package com.venx.player.android.session

import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.venx.player.android.AppGraph
import com.venx.player.android.ArtworkLoader
import com.venx.player.android.TrackUris
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.QueueOrigin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The queue machine, seen as a Media3 [Player].
 *
 * The session library speaks `Player` and nothing else, and this app has exactly one queue
 * owner (INV-1, and §5.2's "the service never owns the queue"). This class is the seam
 * between those two facts: it *reads* the machine and *forwards* commands to the
 * controller, and it never decides order, never holds a queue of its own, and never
 * prepares anything. Everything the session shows - the row list, the current row, the
 * playhead, whether it is playing - comes from the machine on every state read, so the
 * notification cannot show a state the player is not in.
 *
 * Why [SimpleBasePlayer] rather than a forwarding player over the engine's ExoPlayer: the
 * engine's player knows one track at a time, and the session needs the whole queue, the
 * index and the position. Wrapping ExoPlayer would make Media3 the queue owner for the
 * session's purposes, which is a second owner.
 *
 * Threading: [SimpleBasePlayer] is built on the main looper and every override here runs
 * there. The flows it listens to are collected on the same dispatcher, so [invalidateState]
 * is called on the thread the class demands. Commands are handed to the controller in a
 * coroutine, because every controller call is suspending and some of them wait on the
 * engine; the future returned to Media3 says "the call was taken", not "the track is
 * playing", which is exactly what `Player`'s command futures mean.
 */
class VenxPlayer(
    private val graph: AppGraph,
    private val scope: CoroutineScope,
    private val context: Context,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    @Volatile
    private var released = false

    /**
     * The current row's embedded picture, as bytes, for the notification.
     *
     * Loaded here rather than inside [getState] because a state read cannot suspend and the
     * artwork comes off a file. It is state like any other: when it lands, the state is
     * invalidated and the session re-reads it.
     */
    private val artwork = MutableStateFlow<ByteArray?>(null)

    /**
     * What the session may ask this player for.
     *
     * The app controller's set: eleven transport commands and the three reads. Shuffle,
     * repeat and speed are deliberately absent, because the machine has no command for
     * them yet and a command that is advertised and then ignored is worse than one that is
     * never offered. Per SR-22 the *authorisation* of a command is decided when it
     * executes, not here; this list is what the player can do at all.
     */
    private val availableCommands: Player.Commands = Player.Commands.Builder()
        .addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_RELEASE,
        )
        .build()

    init {
        // Two sources, one state: the queue machine and the playhead. A position change is
        // a state change for the notification's progress, so both invalidate.
        scope.launch {
            graph.state.collect { invalidateState() }
        }
        scope.launch {
            graph.controller.position.collect { invalidateState() }
        }
        // The artwork follows the current row, not the queue: a skip must replace it, and a
        // row the library cannot resolve must clear it rather than leave the last cover on
        // the card.
        scope.launch {
            graph.state
                .map { it.current }
                .distinctUntilChanged()
                .collectLatest { id ->
                    val track = id?.let { graph.track(it) }
                    artwork.value = track?.let {
                        ArtworkLoader.picture(context, TrackUris.uriOf(it).toString())
                    }
                    invalidateState()
                }
        }
    }

    /**
     * The whole of what the session may see, rebuilt from the machine on every read.
     *
     * An empty queue is a legal state, not an error: it is what a fresh install restores
     * to, and it is what the session must render as "nothing playing" rather than crash on.
     */
    override fun getState(): State {
        val state = graph.state.value
        val currentArtwork = artwork.value
        val playlist = state.queue.mapIndexed { index, id ->
            mediaItemData(index, id, if (id == state.current) currentArtwork else null)
        }
        val currentIndex = if (state.queue.isEmpty()) C.INDEX_UNSET else state.index.value

        return State.Builder()
            .setAvailableCommands(availableCommands)
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(currentIndex)
            .setContentPositionMs(graph.controller.position.value.value)
            .setPlayWhenReady(state.playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState(state))
            .setIsLoading(state.loading)
            .setRepeatMode(repeatMode(state.repeat))
            .setShuffleModeEnabled(state.shuffle)
            .setPlaybackParameters(PlaybackParameters(1f))
            .setVolume(1f)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .setMaxSeekToPreviousPositionMs(MAX_SEEK_TO_PREVIOUS_MS)
            .build()
    }

    private fun playbackState(state: QueueState): Int = when {
        state.queue.isEmpty() -> Player.STATE_IDLE
        state.loading -> Player.STATE_BUFFERING
        else -> Player.STATE_READY
    }

    private fun repeatMode(mode: RepeatMode): Int = when (mode) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    }

    /**
     * One row as the session sees it. The id is the row's own [TrackId], so a media item
     * that comes back through the session can be mapped to a row without a second table.
     *
     * A row whose track the library no longer knows is a placeholder: it keeps its place
     * and its id, and it carries no title. The queue can outlive a rescan that dropped the
     * file, and the notification must not invent a name for it.
     */
    private fun mediaItemData(index: Int, id: TrackId, artworkData: ByteArray?): MediaItemData {
        val track: Track? = graph.track(id)
        val item = SessionMediaItems.of(id, track, artworkData)

        return MediaItemData.Builder(index.toLong())
            .setMediaItem(item)
            .setDurationUs(track?.duration?.value?.let { it * 1000L } ?: C.TIME_UNSET)
            .setIsSeekable(true)
            .build()
    }

    // ---- commands -------------------------------------------------------------------

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        scope.launch {
            if (playWhenReady) graph.controller.play() else graph.controller.pause()
        }
        return Futures.immediateFuture(null)
    }

    override fun handlePrepare(): ListenableFuture<*> {
        // Nothing to prepare here: the controller prepares the current row whenever the
        // machine's current row changes. A prepare from the session means "be ready",
        // and the app is ready or the row is unplayable, which the state already says.
        return Futures.immediateFuture(null)
    }

    override fun handleStop(): ListenableFuture<*> {
        scope.launch { graph.controller.pause() }
        return Futures.immediateFuture(null)
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        return Futures.immediateFuture(null)
    }

    /**
     * Seek, and the three "seek to a row" commands the transport buttons produce.
     *
     * `COMMAND_SEEK_TO_NEXT` and `COMMAND_SEEK_TO_PREVIOUS` arrive here with a row index the
     * session computed from the playlist it was shown. The machine decides what next and
     * previous mean - including the repeat rules and the first-row restart - so the two
     * transport commands are forwarded as next and previous rather than as a jump to an
     * index the session guessed.
     */
    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        scope.launch {
            when (seekCommand) {
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                -> graph.controller.next()

                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                -> graph.controller.previous()

                else -> {
                    val state = graph.state.value
                    if (state.queue.isEmpty()) return@launch
                    val index = if (mediaItemIndex == C.INDEX_UNSET) state.index.value else mediaItemIndex
                    if (index != state.index.value) {
                        graph.controller.jumpTo(com.venx.player.model.QueueIndex(index))
                    }
                    if (positionMs != C.TIME_UNSET) {
                        graph.controller.seekTo(com.venx.player.model.PositionMs(positionMs))
                    }
                }
            }
        }
        return Futures.immediateFuture(null)
    }

    /**
     * A playlist handed to the session. In this app that is one caller: the system's
     * resumption after a process death, carrying the queue the store returned.
     *
     * Rows are mapped back to tracks the library knows; a row whose track is missing is
     * dropped rather than played as a gap. What results is the machine's queue, not this
     * class's - which is why this is a set on the controller and not a field here.
     */
    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        scope.launch {
            val tracks = mediaItems.mapNotNull { item -> graph.track(TrackId(item.mediaId)) }
            if (tracks.isEmpty()) return@launch
            val index = startIndex.coerceIn(0, tracks.lastIndex)
            graph.controller.set(tracks, QueueIndex(index), QueueOrigin.App)
            if (startPositionMs != C.TIME_UNSET && startPositionMs > 0L) {
                graph.controller.seekTo(PositionMs(startPositionMs))
            }
        }
        return Futures.immediateFuture(null)
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        // The machine owns repeat and has no command for it yet (P1-C5 ships the four
        // transport commands, remove and clear). Refusing to pretend is the honest answer:
        // the command is advertised as unavailable below, so this is only reached if a
        // future change advertises it without wiring it.
        return Futures.immediateFuture(null)
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> =
        Futures.immediateFuture(null)

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> =
        Futures.immediateFuture(null)

    private companion object {
        const val SEEK_INCREMENT_MS = 10_000L
        const val MAX_SEEK_TO_PREVIOUS_MS = 3_000L
    }
}
