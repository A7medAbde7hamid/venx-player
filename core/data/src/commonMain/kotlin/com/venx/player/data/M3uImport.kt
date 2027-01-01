package com.venx.player.data

import com.venx.player.model.ImportMatch
import com.venx.player.model.MatchKind
import com.venx.player.model.PlaylistTrack
import com.venx.player.model.Track

/**
 * A `.m3u` or `.m3u8` file read into the rows a playlist can hold.
 *
 * The format is lines: `#EXTM3U` and `#EXTINF:<seconds>,<title>` are directives, every other
 * non-blank line is a location. A directive is not an entry; it describes the entry under it.
 * That is the whole of the format this reads, and it is deliberately the whole of it - an
 * importer that guesses at anything else invents songs a person did not have.
 *
 * Two facts decide a match, in this order: the path, then the file name. A path match is the
 * file the line names, found in the library by the tail of its path, so a playlist written on
 * another phone still matches when the folder above the music is different. A file-name match
 * is the weaker one and is still worth having: the old app wrote absolute paths, and the same
 * song imported through a different folder is the same song.
 *
 * A line that matches nothing is kept as an entry with no track, carrying whatever label the
 * file gave it. Dropping it would quietly shorten a playlist, which is the one thing an import
 * must never do.
 */
object M3uImport {

    /** The entries a file names, in order, with the title a directive gave each one. */
    fun parse(text: String): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        var pendingTitle: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF").trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                if (line.startsWith("#EXTINF", ignoreCase = true)) {
                    // #EXTINF:213,Dernière danse  - the title is everything after the first comma.
                    val comma = line.indexOf(',')
                    val title = if (comma >= 0) line.substring(comma + 1).trim() else ""
                    pendingTitle = title.ifBlank { null }
                }
                continue
            }
            entries += M3uEntry(path = line, title = pendingTitle)
            pendingTitle = null
        }
        return entries
    }

    /**
     * What each entry is in this library: the track it names, or nothing.
     *
     * The order of the file is kept, and so is every entry: a match is a convenience for the
     * person reading the playlist later, not a filter over what they asked to import.
     */
    fun match(entries: List<M3uEntry>, tracks: List<Track>): List<ImportMatch> {
        val byPath = tracks.associateBy { normalise(it.relPath) }
        val byName = tracks.groupBy { it.fileName?.lowercase() }
        return entries.map { entry ->
            val wanted = normalise(entry.path)
            val exact = byPath[wanted]
            if (exact != null) {
                return@map ImportMatch(
                    label = entry.title ?: exact.title,
                    track = exact.id,
                    kind = MatchKind.PATH,
                )
            }
            // The same file under a different prefix. A playlist written on another phone
            // carries folders this device does not have, and a line that names a folder keeps
            // its folders: one side ends with the other, and both directions count because
            // either file may be the shorter one.
            if (wanted.contains('/')) {
                val tail = byPath.entries.firstOrNull { (path, _) ->
                    wanted.endsWith("/" + path) || path.endsWith("/" + wanted)
                }?.value
                if (tail != null) {
                    return@map ImportMatch(label = entry.title ?: tail.title, track = tail.id, kind = MatchKind.PATH)
                }
            }
            val name = wanted.substringAfterLast('/')
            val named = byName[name]?.firstOrNull()
            if (named != null) {
                return@map ImportMatch(label = entry.title ?: named.title, track = named.id, kind = MatchKind.EXACT)
            }
            ImportMatch(
                label = entry.title ?: name.ifBlank { entry.path },
                track = null,
                kind = MatchKind.MISSING,
            )
        }
    }

    /** The rows to store: one per entry that names a track, in the file's order. */
    fun toPlaylistTracks(matches: List<ImportMatch>): List<PlaylistTrack> =
        matches.mapNotNull { match -> match.track?.let { PlaylistTrack(it, match.label) } }

    /** One rule for both sides: forward slashes, no leading slash, lower case. */
    private fun normalise(path: String): String =
        path.replace('\\', '/').trim().trimStart('/').lowercase()
}

/** One line of a playlist file: where it points, and what the file called it. */
data class M3uEntry(val path: String, val title: String?)
