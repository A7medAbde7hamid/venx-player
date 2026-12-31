package com.venx.player.data

import com.venx.player.model.AppSettings
import com.venx.player.model.Backup
import com.venx.player.model.BackupPlaylist
import com.venx.player.model.BackupTrack
import com.venx.player.model.Track
import com.venx.player.model.TrackId

/**
 * What a restore would do, worked out before it does anything.
 *
 * Restoring is the one thing in this app that writes into data the person did not create on this
 * phone, so it is planned first and shown before it is applied. The plan is a value: it can be
 * counted, printed on the screen, and tested without a phone, a file or a database.
 *
 * The rule the plan follows is that a restore only ever adds. Nothing is removed, nothing is
 * overwritten: a playlist whose name is already here is left alone rather than merged into, a
 * favourite already ticked stays one favourite, and a play count only moves if the backup's is
 * higher. A restore that could lose something would need an undo, and a person restoring a backup
 * is usually already having a bad day.
 */
data class RestorePlan(
    /** Rows found in this phone's library, so they can be ticked or filed. */
    val favourites: List<TrackId>,
    /** Playlists whose name is not already here, with their entries resolved to rows. */
    val playlists: List<PlannedPlaylist>,
    /** Playlist names left alone because this phone already has one by that name. */
    val playlistsAlreadyHere: List<String>,
    /** Entries a playlist will carry although the row was not found: they stay, labelled. */
    val entriesUnplaced: Int,
    /** Play counts that would go up. */
    val plays: List<PlannedPlay>,
    /** Album accents this phone does not have yet. */
    val accents: Map<String, Int>,
    /** The settings in the backup, applied when the person asks for them. */
    val settings: AppSettings?,
) {

    val isEmpty: Boolean
        get() = favourites.isEmpty() && playlists.isEmpty() && plays.isEmpty() &&
            accents.isEmpty() && settings == null

    /** One line for the screen, in the app's own words rather than counts of things it will not do. */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (favourites.isNotEmpty()) parts += plural(favourites.size, "favourite")
        if (playlists.isNotEmpty()) parts += plural(playlists.size, "playlist")
        if (plays.isNotEmpty()) parts += plural(plays.size, "play count")
        if (accents.isNotEmpty()) parts += plural(accents.size, "album colour")
        if (settings != null) parts += "the settings"
        if (parts.isEmpty()) return "Nothing to restore: this phone already has all of it."
        val text = parts.joinToString(", ")
        return "This will add $text. Nothing is removed."
    }

    private fun plural(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"
}

/** A playlist as the plan will write it. */
data class PlannedPlaylist(
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    /** Rows that were found, in the playlist's own order. */
    val entries: List<TrackId>,
    /** The labels of entries that were not found, kept so the playlist still reads as it did. */
    val unplaced: List<String>,
)

/** A play count the restore would raise. */
data class PlannedPlay(val id: TrackId, val count: Int, val lastPlayedMs: Long)

/**
 * Turns a [Backup] and this phone's current state into a [RestorePlan].
 *
 * Rows are found by path first and by name second. The path is what the file was called on the
 * phone the backup came from, so it is exact when the music came across the same way and useless
 * when it did not; the name - title, artist and length - is the fallback that survives a person
 * reorganising their folders. A row found by neither is not dropped: a playlist keeps its label so
 * the person can see what is missing, and a favourite that cannot be placed is simply not ticked,
 * which is the honest answer since there is nothing on this phone to tick.
 */
object Restore {

    fun plan(
        backup: Backup,
        library: List<Track>,
        currentFavourites: Set<TrackId>,
        currentPlaylistNames: List<String>,
        currentPlays: Map<TrackId, Int>,
        currentAccents: Map<String, Int>,
        currentSettings: AppSettings? = null,
    ): RestorePlan {
        val byPath = HashMap<String, Track>()
        val byName = HashMap<String, Track>()
        // A second index without the length, for the rows whose length nobody wrote down - every
        // row in the browser build's backup. Two files can share a title and an artist, so this
        // index keeps the first of them rather than pretending the match is exact.
        val byNameOnly = HashMap<String, Track>()
        for (track in library) {
            byPath[track.relPath] = track
            byName[nameKey(track.title, track.artist, track.duration.value)] = track
            byNameOnly.getOrPut(nameKey(track.title, track.artist, 0L)) { track }
        }
        fun resolve(row: BackupTrack): Track? =
            byPath[row.path]
                ?: byName[nameKey(row.title, row.artist, row.durationMs)]
                ?: byNameOnly[nameKey(row.title, row.artist, 0L)]

        val favourites = backup.favourites.mapNotNull { resolve(it)?.id }
            .filter { it !in currentFavourites }
            .distinct()

        val taken = currentPlaylistNames.map { it.lowercase() }.toSet()
        val playlists = mutableListOf<PlannedPlaylist>()
        val alreadyHere = mutableListOf<String>()
        for (playlist in backup.playlists) {
            if (playlist.name.lowercase() in taken) {
                alreadyHere += playlist.name
                continue
            }
            playlists += planned(playlist, ::resolve)
        }

        val plays = backup.plays.mapNotNull { play ->
            val track = resolve(play.track) ?: return@mapNotNull null
            val have = currentPlays[track.id] ?: 0
            if (play.count <= have) null else PlannedPlay(track.id, play.count, play.lastPlayedMs)
        }

        return RestorePlan(
            favourites = favourites,
            playlists = playlists,
            playlistsAlreadyHere = alreadyHere,
            entriesUnplaced = playlists.sumOf { it.unplaced.size },
            plays = plays,
            accents = backup.accents.filterKeys { it !in currentAccents },
            // Settings that are already the ones here are not a change, so they are not in the
            // plan: a restore of your own backup should say it has nothing to do, not offer to
            // set the theme to the theme it is already on.
            settings = backup.settings?.takeIf { it != currentSettings },
        )
    }

    private fun planned(playlist: BackupPlaylist, resolve: (BackupTrack) -> Track?): PlannedPlaylist {
        val entries = mutableListOf<TrackId>()
        val unplaced = mutableListOf<String>()
        for (entry in playlist.entries) {
            val track = resolve(entry)
            if (track == null) unplaced += entry.title else entries += track.id
        }
        return PlannedPlaylist(
            name = playlist.name,
            createdAtMs = playlist.createdAtMs,
            updatedAtMs = playlist.updatedAtMs,
            entries = entries,
            unplaced = unplaced,
        )
    }

    /**
     * What makes two rows "the same song": the title and artist without case, and the length to the
     * second. The length is in the key on purpose - a person with two mixes of one title wants the
     * one that is four minutes long, not whichever the scan saw first.
     *
     * A length of zero is not a length: it is a file that never carried one, which is every row in
     * the browser build's backup. Those rows are matched on title and artist alone, because the
     * alternative is refusing to restore a playlist from a file that was written correctly.
     */
    private fun nameKey(title: String, artist: String?, durationMs: Long): String {
        val base = title.trim().lowercase() + "\u0000" + (artist ?: "").trim().lowercase()
        return if (durationMs <= 0L) base else base + "\u0000" + (durationMs / 1000)
    }
}
