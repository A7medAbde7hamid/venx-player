package com.venx.player.lyrics.fetch

import com.venx.player.lyrics.TextKeys

/**
 * A song, described in the only three words a lyrics lookup is allowed to send.
 *
 * This type is the privacy promise in code. The published policy says the app sends a song's
 * title, artist and album and nothing else, so this is the whole of what a [LyricsSource] ever
 * receives: there is no field for a file path, a folder, a device id or a listening history,
 * and adding one would be a policy change rather than a refactor.
 */
data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String?,
) {
    /**
     * The identity the cache is keyed on.
     *
     * Folded, so the same song is one lookup however it was tagged: "Dernière danse" and
     * "Derniere danse" are one entry, and so are "يَا مْسَافِر" and "يا مسافر". The album is part
     * of the key because two albums can hold recordings of the same song with different words.
     */
    internal val key: String
        get() = listOf(TextKeys.compareKey(title), TextKeys.compareKey(artist), TextKeys.compareKey(album ?: ""))
            .joinToString("\u0000")

    companion object {
        /**
         * The query for a song, or null when the song does not say enough to look anything up.
         *
         * A blank title or a blank artist is not a query: it would either find nothing or find
         * the wrong song, and asking for either is a request a person did not ask for. Unknown
         * tags are the library's problem, not the lookup's.
         */
        fun of(title: String?, artist: String?, album: String?): LyricsQuery? {
            val cleanTitle = title?.trim().orEmpty()
            val cleanArtist = artist?.trim().orEmpty()
            if (cleanTitle.isEmpty() || cleanArtist.isEmpty()) return null
            val cleanAlbum = album?.trim()?.takeIf { it.isNotEmpty() }
            return LyricsQuery(cleanTitle, cleanArtist, cleanAlbum)
        }
    }
}
