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
