package com.venx.player.model

/**
 * A row the library had last time, kept so the app can say a file has gone rather than quietly
 * forgetting it.
 *
 * A scan reads the device's media database, so a file that was deleted simply stops being
 * returned: the song disappears from the list with nothing said, and the person is left wondering
 * whether they imagined it. The snapshot is the memory that makes "this file is gone" a sentence
 * the app can say.
 */
data class LibrarySnapshotEntry(
    val id: TrackId,
    val title: String,
    val artist: String?,
)

/**
 * The rows in [snapshot] that the latest scan no longer returns, in the order the snapshot kept.
 *
 * A track that came back is not missing, and a track that was never in the snapshot is new - the
 * diff only ever answers one question, so a caller cannot accidentally use it to answer another.
 */
fun missingFrom(
    snapshot: List<LibrarySnapshotEntry>,
    scanned: Collection<TrackId>,
): List<LibrarySnapshotEntry> {
    if (snapshot.isEmpty()) return emptyList()
    val present = scanned.toHashSet()
    return snapshot.filter { it.id !in present }
}

/** The snapshot to keep after a scan: what the library holds now, with the names it had. */
fun snapshotOf(tracks: List<Track>): List<LibrarySnapshotEntry> =
    tracks.map { LibrarySnapshotEntry(it.id, it.title, it.artist) }
