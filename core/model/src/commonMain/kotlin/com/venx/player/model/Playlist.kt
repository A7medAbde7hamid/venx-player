package com.venx.player.model

/**
 * One playlist: a name and an ordered list of tracks.
 *
 * The list is the order the tracks are heard in, and it is the only place that order lives:
 * [trackIds] position n is the playlist's position n. The SQL schema keeps a `position`
 * column for the same reason; a store that has to be told the positions can disagree with
 * itself, and one that is given a list cannot.
 *
 * A track may appear twice. That is not a defect to guard against: two copies of the same
 * song in a playlist is a thing people do on purpose, and the old app's composite key made it
 * impossible (FEATURE_TRACEABILITY_MATRIX row 8). Every mutation is therefore by position,
 * never by track id.
 *
 * It lives in core:model rather than beside the store because SQLDelight generates its own
 * row type named `Playlist` into `com.venx.player.data`, and a domain type that has to be
 * imported with an alias wherever both are in scope is a type waiting to be confused with a
 * table row.
 */
data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<TrackId>,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)
