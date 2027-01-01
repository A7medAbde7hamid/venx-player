package com.venx.player.data

import com.venx.player.model.ImportMatch
import com.venx.player.model.Track
import com.venx.player.model.TrackId

/**
 * The backup file the old app wrote, read into what this app can act on.
 *
 * The old app's own validator is the specification: `{ app: "venx", version: 1, tracks: [...],
 * playlists: [{ name, trackKeys: [...] }] }`, where a track's `key` is its relative path, or its
 * file name when the path was not known. This reader keeps the same two rules - the app name and
 * the version - because a file that is not one of these is not a backup, and guessing at one
 * would import something a person did not choose.
 *
 * What is taken: which tracks were favourites, and the playlists with their order. What is left:
 * settings, play counts, months and covers. The parity row for this says playlists and favourites
 * only, and a narrower import is one a person can check against what they remember.
 */
data class OldBackup(
    val favouriteKeys: List<String>,
    val playlists: List<OldPlaylist>,
    /** How many track rows the file named, so the report can say what it looked at. */
    val trackRows: Int,
)

data class OldPlaylist(val name: String, val trackKeys: List<String>)

/** What an import would do, before it does any of it. */
data class OldBackupPlan(
    val favourites: List<TrackId>,
    val playlists: List<OldPlaylistPlan>,
    /** Playlist entries whose file is not on this phone, kept as labels rather than dropped. */
    val missingEntries: Int,
    val trackRows: Int,
) {
    val isEmpty: Boolean get() = favourites.isEmpty() && playlists.isEmpty()
}

data class OldPlaylistPlan(val name: String, val entries: List<com.venx.player.model.PlaylistTrack>)

object OldBackupImport {

    /** Reads the file, or null when it is not a version-1 VENX backup. */
    fun read(text: String): OldBackup? {
        val root = Json.parse(text) ?: return null
        if (root.string("app") != "venx") return null
        if (root.number("version") != 1.0) return null
        val rows = root.array("tracks") ?: return null

        val favourites = mutableListOf<String>()
        for (row in rows) {
            val key = row.string("key")?.trim().orEmpty()
            if (key.isEmpty()) continue
            if (row.bool("fav") == true) favourites += key
        }

        val playlists = mutableListOf<OldPlaylist>()
        for (row in root.array("playlists").orEmpty()) {
            val name = row.string("name")?.trim().orEmpty()
            if (name.isEmpty()) continue
            val keys = row.array("trackKeys").orEmpty().mapNotNull { (it as? Json.Str)?.value?.trim() }
                .filter { it.isNotEmpty() }
            playlists += OldPlaylist(name, keys)
        }
        return OldBackup(favourites, playlists, rows.size)
    }

    /**
     * What importing would produce, without touching anything.
     *
     * Keys are matched the way a playlist file's lines are matched - by path, then by file name -
     * because the old app wrote relative paths and this app's library may sit under a different
     * folder. A key that matches nothing keeps its label, so a playlist cannot arrive shorter
     * than the one the person made.
     */
    fun plan(backup: OldBackup, library: List<Track>): OldBackupPlan {
        val favourites = matchKeys(backup.favouriteKeys, library).mapNotNull { it.track }
        val playlists = backup.playlists.map { playlist ->
            val matches = matchKeys(playlist.trackKeys, library)
            OldPlaylistPlan(playlist.name, M3uImport.toPlaylistTracks(matches))
        }
        val missing = backup.playlists.sumOf { playlist ->
            val matches = matchKeys(playlist.trackKeys, library)
            matches.count { it.track == null }
        }
        return OldBackupPlan(
            favourites = favourites,
            playlists = playlists.filter { it.entries.isNotEmpty() },
            missingEntries = missing,
            trackRows = backup.trackRows,
        )
    }

    private fun matchKeys(keys: List<String>, library: List<Track>): List<ImportMatch> =
        M3uImport.match(keys.map { M3uEntry(path = it, title = null) }, library)
}
