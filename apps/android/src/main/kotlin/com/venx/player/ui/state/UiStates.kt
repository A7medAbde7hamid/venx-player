package com.venx.player.ui.state

import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.EngineEvent
import com.venx.player.ui.model.ErrorCode
import com.venx.player.ui.model.PositionMs
import com.venx.player.ui.model.QueueState
import com.venx.player.lyrics.LyricsStanding
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.progressFraction

/** What the first-run permission screen is showing. */
enum class PermissionUiState { Request, Denied }

sealed interface LibraryUiState {
    data class Scanning(val found: Int) : LibraryUiState
    data object Empty : LibraryUiState
    data class Populated(
        val tracks: List<Track>,
        val currentTrackId: TrackId?,
        val playing: Boolean,
        val query: String = "",
        /** How many rows the library holds, which a search narrows but does not change. */
        val librarySize: Int = tracks.size,
        /**
         * Rows the last scan returned and this one did not.
         *
         * Not deleted from the screen: a song that vanishes without a word leaves a person
         * wondering whether they imagined it. They are shown at the end, unplayable, named as
         * missing, with a rescan beside them.
         */
        val missing: List<MissingRow> = emptyList(),
    ) : LibraryUiState

    /**
     * A query that matched nothing. Not the same as an empty library, and never rendered as one:
     * "no music yet" and "nothing matches" are different facts, and the state library calls
     * showing the wrong one a defect rather than a nicety.
     */
    data class NoResults(val query: String) : LibraryUiState

    /**
     * The favourites filter is on and nothing is flagged.
     *
     * Not the same as an empty library, for the same reason [NoResults] is not: "no music yet"
     * would be a lie about a device full of songs, and it would offer to scan again when what the
     * person needs is to turn the filter off.
     */
    data object NoFavourites : LibraryUiState
}

/**
 * What the playlists surface renders.
 *
 * [Open] carries resolved tracks rather than ids, because the screen cannot resolve an id and
 * must not invent a row for one the library no longer has: a playlist outlives a rescan, and an
 * entry whose file is gone is not a row to offer. The playlist itself keeps that id - removing
 * the row from the screen is not removing it from the file.
 */
sealed interface PlaylistUiState {
    data object Empty : PlaylistUiState
    data class Rows(val playlists: List<PlaylistRow>) : PlaylistUiState

    /**
     * One playlist, every entry it holds - including the ones whose file has gone.
     *
     * An entry that cannot be resolved still gets a row, because a playlist a person can see the
     * dead entries in is a playlist they can clean up. A count with no row under it leaves the
     * warning on screen forever and gives them nothing to remove.
     */
    data class Open(
        val id: String,
        val name: String,
        val entries: List<PlaylistEntryUi>,
    ) : PlaylistUiState {
        val missing: Int get() = entries.count { it.track == null }
        val size: Int get() = entries.size
        val playable: List<Track> get() = entries.mapNotNull { it.track }
    }
}

/**
 * One row of an opened playlist.
 *
 * [label] is what the entry was called when it was put there, so a row whose file has gone can
 * still be recognised and removed. [track] is null exactly when the library can no longer resolve
 * the entry, and that is the whole of the row's difference.
 */
data class PlaylistEntryUi(
    val index: Int,
    val label: String,
    val track: Track?,
)

/** One playlist in the list: its name and how many entries it holds. */
data class PlaylistRow(
    val id: String,
    val name: String,
    val trackCount: Int,
)

/**
 * What the queue screen renders: the rows that will play, in the order they will play in, with
 * the current row marked. A row's index is the queue's own index, because that is what removal
 * and jumping take - the screen must not invent a second numbering.
 */
sealed interface QueueUiState {
    data object Empty : QueueUiState
    /**
     * The queue, with the two modes that decide what happens at the end of a row.
     *
     * [shuffle] and [repeat] are part of this state rather than of the player because the queue
     * screen is where they are set: a control that changed something the screen could not see
     * would show a person a button that never looks pressed.
     */
    data class Rows(
        val rows: List<QueueRow>,
        val currentIndex: Int,
        val playing: Boolean,
        val shuffle: Boolean = false,
        val repeat: com.venx.player.model.RepeatMode = com.venx.player.model.RepeatMode.OFF,
        /**
         * The title of the row that was last taken out, when it can be put back.
         *
         * It is here because the queue's state owns the undo, not the screen: a person who
         * removes a row and closes the queue finds the undo still there when they come back.
         */
        val undoTitle: String? = null,
    ) : QueueUiState
}

/**
 * What the lyrics screen shows for the track that is playing.
 *
 * Three states, and the third is not an empty box: a person who opens lyrics and finds nothing
 * needs to be told that the app looked beside the file, not left to guess whether it is broken.
 */
sealed interface LyricsUiState {
    /** Nothing is playing, so there is nothing to have lyrics for. */
    data object NoTrack : LyricsUiState

    /**
     * Nothing to show, and [standing] says why: whether the app has asked about this song, what
     * came back, and when. The screen used to have one empty state for all of it, and the copy
     * claimed a search that in most cases had never happened.
     */
    data class None(val standing: LyricsStanding) : LyricsUiState

    /**
     * Lines to show. [starts] is the same length as [lines]; an entry is the line's start in
     * milliseconds, or null when the file gave none for that line. [synced] is true when every
     * line carries a time, which is what allows the screen to follow playback and to seek.
     */
    data class Lines(
        val title: String,
        val lines: List<String>,
        val starts: List<Long?>,
        val synced: Boolean,
    ) : LyricsUiState
}

/**
 * What the hand-asked lookup is doing, for the one line the screen puts under the words.
 *
 * [Answered] carries the track it was asked about, so the line cannot appear under a song the
 * person has since skipped to.
 */
sealed interface LyricsLookupRun {
    data object Idle : LyricsLookupRun

    data object Looking : LyricsLookupRun

    data class Answered(val trackId: String, val found: Boolean, val failed: Boolean) : LyricsLookupRun
}

data class QueueRow(
    val index: Int,
    val track: Track,
    val isCurrent: Boolean,
)

/** A row the library had and the latest scan did not return. */
data class MissingRow(
    val id: String,
    val title: String,
    val artist: String?,
)

data class PlayerBarState(
    val track: Track,
    val playing: Boolean,
    val progress: Float,
)

data class PlaybackError(
    val code: ErrorCode,
    val detail: String,
    val retryable: Boolean,
)

data class PlayerScreenState(
    val track: Track,
    val playing: Boolean,
    val position: PositionMs,
    val duration: DurationMs,
    val queuePosition: Int,
    val queueSize: Int,
    val error: PlaybackError? = null,
    /** The playback rate, 1.0 being normal. The screen shows it, so it comes from the state. */
    val rate: Float = 1f,
) {
    val progress: Float get() = progressFraction(position.value, duration.value)
}

fun errorCodeLabel(code: ErrorCode): String = when (code) {
    ErrorCode.NETWORK -> "NETWORK"
    ErrorCode.BUSY -> "BUSY"
    ErrorCode.PARSE -> "PARSE"
    ErrorCode.PERMISSION -> "PERMISSION"
    ErrorCode.NOT_FOUND -> "NOT_FOUND"
    ErrorCode.IO -> "IO"
    ErrorCode.UNSUPPORTED_FORMAT -> "UNSUPPORTED_FORMAT"
    ErrorCode.CANCELLED -> "CANCELLED"
    ErrorCode.INVALID_ARGUMENTS -> "INVALID_ARGUMENTS"
}

fun EngineEvent.Failed.toPlaybackError(): PlaybackError = PlaybackError(code, detail, retryable)

/** What a failure means to the person reading it, in one sentence. */
fun errorSentence(error: PlaybackError): String = when (error.code) {
    ErrorCode.NOT_FOUND -> "This file has moved or been deleted. It stays in the list until the next scan."
    ErrorCode.PERMISSION -> "Venx Player can't read this folder any more. Check music access in Settings."
    ErrorCode.UNSUPPORTED_FORMAT -> "This file's format isn't supported yet."
    ErrorCode.PARSE -> "This file is damaged and can't be played."
    ErrorCode.IO -> "The storage holding this file isn't readable right now."
    ErrorCode.NETWORK -> "This stream needs a connection that isn't available."
    ErrorCode.BUSY -> "The player is busy with another track. Try again in a moment."
    ErrorCode.CANCELLED -> "Playback was cancelled."
    ErrorCode.INVALID_ARGUMENTS -> "The player was asked for something it can't do."
}

fun playerScreenState(
    state: QueueState,
    position: PositionMs,
    tracks: Map<TrackId, Track>,
    error: PlaybackError? = null,
): PlayerScreenState? {
    val track = state.current?.let { tracks[it] } ?: return null
    val index = if (state.index.isSet) state.index.value else 0
    return PlayerScreenState(
        track = track,
        playing = state.playing,
        position = position,
        duration = track.duration,
        queuePosition = index + 1,
        queueSize = state.queue.size.coerceAtLeast(1),
        error = error,
        rate = state.speed,
    )
}

fun playerBarState(
    state: QueueState,
    position: PositionMs,
    tracks: Map<TrackId, Track>,
): PlayerBarState? {
    val track = state.current?.let { tracks[it] } ?: return null
    return PlayerBarState(
        track = track,
        playing = state.playing,
        progress = progressFraction(position.value, track.duration.value),
    )
}

fun libraryUiState(
    tracks: List<Track>,
    state: QueueState,
    scanning: Boolean = false,
    found: Int = tracks.size,
    query: String = "",
    favouritesOnly: Boolean = false,
    missing: List<MissingRow> = emptyList(),
): LibraryUiState = when {
    scanning -> LibraryUiState.Scanning(found)
    query.isNotBlank() && tracks.isEmpty() -> LibraryUiState.NoResults(query)
    favouritesOnly && tracks.isEmpty() -> LibraryUiState.NoFavourites
    tracks.isEmpty() -> LibraryUiState.Empty
    else -> LibraryUiState.Populated(
        tracks = tracks,
        currentTrackId = state.current,
        playing = state.playing,
        query = query,
        librarySize = found,
        missing = missing,
    )
}

/** The four ways the library can be browsed. Songs is the flat list the app opens on. */
enum class LibraryTab { SONGS, ALBUMS, ARTISTS, FOLDERS, COMPOSERS, GENRES }

/**
 * One group in the library: an album, an artist or a folder.
 *
 * [trackIds] are the raw ids of the rows in it, in the order the group is heard in - disc then
 * track for an album, album then track for an artist, track for a folder. The screen resolves
 * them against the rows it already has, so a group never carries a second copy of a track.
 */
data class GroupRow(
    val key: String,
    val title: String,
    val subtitle: String,
    val trackIds: List<String>,
)

/**
 * What the listening screen shows: the totals, the most played rows and the most played artists.
 *
 * The rules that produce these - which rows count, how a tie breaks, what an artist's total is -
 * live in `Listening` in the core and are tested there. This type is only the shape a screen
 * draws, so a change of layout cannot change what the numbers mean.
 */
data class ListeningUiState(
    val totalPlays: Int,
    val playedTracks: Int,
    val tracks: List<ListeningTrackRow>,
    val artists: List<ListeningArtistRow>,
) {
    val empty: Boolean get() = totalPlays == 0
}

data class ListeningTrackRow(val title: String, val artist: String?, val plays: Int)

data class ListeningArtistRow(val artist: String, val plays: Int, val tracks: Int)
