package com.venx.player.model

/**
 * One row of a playlist. A wrapper rather than a bare TrackId because a
 * playlist may legitimately hold the same track twice: the old app's
 * addToPlaylist refuses a second copy while an imported list may contain one.
 */
data class PlaylistEntry(val track: TrackId)

enum class MatchKind { PATH, EXACT, FUZZY, MISSING }

/** What an import decided about one line of a file it was given. */
data class ImportMatch(
    val label: String,
    val track: TrackId?,
    val kind: MatchKind,
    val score: Int? = null,
)

/**
 * One entry in a playlist: which song, and what it was called when it was put there.
 *
 * The label is kept because a playlist outlives the library it was built from. When the file
 * goes, the entry is still an entry, and "Dernière danse" is what lets a person recognise the
 * dead row well enough to decide to remove it. Null when nothing was known at the time.
 */
data class PlaylistTrack(val id: TrackId, val label: String? = null)

/**
 * One playlist: a name and an ordered list of tracks.
 *
 * The list is the order the tracks are heard in, and it is the only place that order lives:
 * [tracks] position n is the playlist's position n. The SQL schema keeps a `position` column
 * for the same reason; a store that has to be told the positions can disagree with itself, and
 * one that is given a list cannot.
 *
 * A track may appear twice - see [PlaylistEntry] for why that is deliberate - so every mutation
 * is by position, never by track id.
 *
 * It lives in core:model rather than beside the store because SQLDelight generates its own row
 * type named `Playlist` into `com.venx.player.data`, and a domain type that has to be imported
 * with an alias wherever both are in scope is a type waiting to be confused with a table row.
 */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<PlaylistTrack>,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
