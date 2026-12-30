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
 * One playlist: a name and an ordered list of tracks.
 *
 * The list is the order the tracks are heard in, and it is the only place that order lives:
 * [trackIds] position n is the playlist's position n. The SQL schema keeps a `position` column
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
    val trackIds: List<TrackId>,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
