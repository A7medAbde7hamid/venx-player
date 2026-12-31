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
    /**
     * The audio file's own name, when the platform reported it - `song.mp3`, not the title.
     *
     * A sidecar lyric file is found by the audio file's name, so a lyrics lookup needs the name
     * the file actually has and not what its tags say. Null where the platform does not report
     * one; the lyrics lookup then has nothing to look for and says so.
     */
    val fileName: String? = null,
    /**
     * The composer tag, when the file carries one. Null is the ordinary case: most popular music
     * has no composer, and a composer group called "<unknown>" would collect half a library under
     * a name nobody chose - the same mistake the artist tag already avoids.
     */
    val composer: String? = null,
    /**
     * The genre tag, when the file carries one. Null is the ordinary case for a rip nobody
     * tagged, and a genre group called "<unknown>" would be the app inventing a shelf.
     */
    val genre: String? = null,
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

/** One composer, and the rows whose composer tag carries that name. */
/** One genre, and the rows whose genre tag carries that name. */
data class GenreGroup(
    val genre: String,
    val tracks: List<TrackId>,
    val artistCount: Int,
)

data class ComposerGroup(
    val composer: String,
    val tracks: List<TrackId>,
    val albumCount: Int,
)

data class ArtistGroup(
    val artist: String,
    val tracks: List<TrackId>,
    val albumCount: Int,
)

/** Tracks the library considers the same recording. */
data class DuplicateGroup(val tracks: List<TrackId>)
