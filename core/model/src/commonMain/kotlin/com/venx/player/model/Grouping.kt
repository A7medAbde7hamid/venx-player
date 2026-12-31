package com.venx.player.model

/**
 * The library, grouped the ways a person browses it: by album, by artist, by folder, by composer,
 * by genre.
 *
 * These are rules, not queries, so they live here and are tested without a database or a phone.
 * Every one of them is the same shape - fold the rows into groups, order the groups, order the
 * rows inside each group - and each rule that could go either way is stated once, here, rather
 * than being decided differently by whichever screen asks next.
 *
 * Nothing is invented: a track with no album is not filed under an album called "Unknown", it is
 * simply not in the album list. A row the tags do not describe cannot be browsed by that tag, and
 * a fake group name would be the app making something up.
 */
object Grouping {

    /**
     * Albums, ordered by name and then by artist.
     *
     * Two rows are the same album when their album title and their album artist match, compared
     * without case: a folder of files where half say "Abbey Road" and half say "abbey road" is one
     * album, not two. The album artist is the artist tag unless the row carries a separate album
     * artist, which is what keeps a compilation from splitting into one album per track.
     */
    fun albums(tracks: List<Track>): List<AlbumGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) {
            val key = albumKeyOf(track) ?: continue
            groups.getOrPut(key) { mutableListOf() }.add(track)
        }
        return groups.map { (key, rows) ->
            val first = rows.first()
            AlbumGroup(
                key = key,
                album = first.album ?: "",
                artist = first.albumArtist ?: first.artist,
                tracks = rows.inDiscOrder().map { it.id },
                duration = DurationMs(rows.sumOf { it.duration.value }),
            )
        }.sortedWith(compareBy({ it.album.lowercase() }, { (it.artist ?: "").lowercase() }))
    }

    /**
     * The album a row belongs to, as one string: the pairing [albums] groups by.
     *
     * It is public because more than one thing has to agree on what "the same album" means. The
     * cover's colour is cached against this key, so a colour worked out from one track's picture is
     * found again from any other track on the album - and it would be found wrongly if the cache
     * keyed by anything looser than the album itself.
     *
     * Null when the row has no album title, which is the same rule the album list follows: a file
     * the tags do not describe is not in an album, so it has no album key to cache a colour under.
     */
    fun albumKeyOf(track: Track): String? {
        val album = track.album?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val artist = (track.albumArtist ?: track.artist)?.trim()?.takeIf { it.isNotEmpty() } ?: ""
        return album.lowercase() + "\u0000" + artist.lowercase()
    }

    /**
     * Artists, ordered by name.
     *
     * A row with no artist is not in this list: "unknown artist" is a tag the file did not carry,
     * and a group with that name would collect unrelated files under a name nobody chose.
     */
    fun artists(tracks: List<Track>): List<ArtistGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) {
            val artist = track.artist?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            groups.getOrPut(artist.lowercase()) { mutableListOf() }.add(track)
        }
        return groups.map { (_, rows) ->
            val name = rows.first().artist ?: ""
            ArtistGroup(
                artist = name,
                tracks = rows.sortedWith(compareBy({ (it.album ?: "").lowercase() }, { it.trackNo ?: Int.MAX_VALUE }, { it.title.lowercase() })).map { it.id },
                albumCount = rows.mapNotNull { it.album?.lowercase() }.distinct().size,
            )
        }.sortedBy { it.artist.lowercase() }
    }

    /**
     * Folders, ordered by their full path.
     *
     * The folder is the one grouping that does not come from tags, so it holds every track,
     * including the ones whose tags say nothing. [FolderGroup.name] is the last segment of the
     * path, which is what a person recognises; [FolderGroup.parent] is everything above it.
     */
    fun folders(tracks: List<Track>): List<FolderGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) {
            val folder = track.folder?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            groups.getOrPut(folder) { mutableListOf() }.add(track)
        }
        return groups.map { (folder, rows) ->
            val trimmed = folder.trimEnd('/')
            val name = trimmed.substringAfterLast('/')
            val parent = trimmed.substringBeforeLast('/', "").ifEmpty { null }
            FolderGroup(
                name = name.ifEmpty { folder },
                parent = parent,
                folder = folder,
                tracks = rows.sortedWith(compareBy({ it.trackNo ?: Int.MAX_VALUE }, { it.title.lowercase() })).map { it.id },
            )
        }.sortedBy { it.folder.lowercase() }
    }

    /**
     * Composers, ordered by name.
     *
     * Only rows that carry a composer are in this list. The tab itself is only offered when this
     * returns something, so a library with no composer tags does not grow a tab that opens on an
     * empty screen - the parity list's own condition for this feature.
     *
     * A composer's rows are ordered by album and then by track, because that is how a body of
     * work reads: the albums in order, each one heard in order.
     */
    fun composers(tracks: List<Track>): List<ComposerGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) {
            val composer = track.composer?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            groups.getOrPut(composer.lowercase()) { mutableListOf() }.add(track)
        }
        return groups.map { (_, rows) ->
            ComposerGroup(
                composer = rows.first().composer ?: "",
                tracks = rows.sortedWith(
                    compareBy(
                        { (it.album ?: "").lowercase() },
                        { it.discNo ?: 1 },
                        { it.trackNo ?: Int.MAX_VALUE },
                        { it.title.lowercase() },
                    ),
                ).map { it.id },
                albumCount = rows.mapNotNull { it.album?.lowercase() }.distinct().size,
            )
        }.sortedBy { it.composer.lowercase() }
    }

    /**
     * Genres, ordered by name.
     *
     * Only rows that carry a genre are in this list, and the tab that shows it is offered only
     * when there is at least one - the same rule the composer grouping keeps, for the same reason:
     * most files are tagged with an artist and an album and nothing else.
     *
     * Inside a genre the rows are ordered by artist and then by album, which is how a person
     * browses a genre: the names first, then what each of them did in it.
     */
    fun genres(tracks: List<Track>): List<GenreGroup> {
        val groups = LinkedHashMap<String, MutableList<Track>>()
        for (track in tracks) {
            val genre = track.genre?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            groups.getOrPut(genre.lowercase()) { mutableListOf() }.add(track)
        }
        return groups.map { (_, rows) ->
            GenreGroup(
                genre = rows.first().genre ?: "",
                tracks = rows.sortedWith(
                    compareBy(
                        { (it.artist ?: "").lowercase() },
                        { (it.album ?: "").lowercase() },
                        { it.discNo ?: 1 },
                        { it.trackNo ?: Int.MAX_VALUE },
                        { it.title.lowercase() },
                    ),
                ).map { it.id },
                artistCount = rows.mapNotNull { it.artist?.trim()?.lowercase()?.takeIf { name -> name.isNotEmpty() } }
                    .distinct().size,
            )
        }.sortedBy { it.genre.lowercase() }
    }

    /**
     * Disc then track, which is the order an album is heard in.
     *
     * A row with no disc tag is disc one, not disc last: single-disc rips carry no disc tag at
     * all, and treating them as the final disc would put every ordinary album after its own
     * bonus disc. A row with no track number goes last within its disc, because there is nothing
     * to place it by.
     */
    private fun List<Track>.inDiscOrder(): List<Track> = sortedWith(
        compareBy({ it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.title.lowercase() }),
    )
}
