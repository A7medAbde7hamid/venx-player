package com.venx.player.model

/** One row of the library. */
data class Track(
    val id: TrackId,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val folder: String?,
    val relPath: String,
    val duration: DurationMs,
    val trackNo: Int?,
    val discNo: Int?,
    /** Epoch milliseconds. The suffix is the unit, per DATABASE_SPEC.md INV-D9. */
    val addedAtMs: Long,
    val playCount: Int,
    /** Epoch milliseconds, null when never played. */
    val playedAtMs: Long?,
    val favourite: Boolean,
)

data class FolderGroup(
    val name: String,
    val parent: String?,
    val folder: String,
    val tracks: List<TrackId>,
)

data class AlbumGroup(
    val key: String,
    val album: String,
    val artist: String?,
    val tracks: List<TrackId>,
    val duration: DurationMs,
)

data class ArtistGroup(
    val artist: String,
    val tracks: List<TrackId>,
    val albumCount: Int,
)

/** Tracks the library considers the same recording. */
data class DuplicateGroup(val tracks: List<TrackId>)
