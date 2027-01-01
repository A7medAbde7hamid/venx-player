package com.venx.player.lyrics

import com.venx.player.lyrics.fetch.CachedLyrics

/**
 * What the online lookup knows about one song, in the terms the screen has to say out loud.
 *
 * The screen used to have one empty state for everything, and the copy claimed the app had looked
 * beside the song and online. On 1 January that turned out to be false in the way that matters:
 * a song the service had lyrics for showed the same words as a song nobody had ever asked about,
 * and there was no way to tell "nothing there" from "never looked".
 */
enum class LyricsLookup {
    /** Nothing has been asked about this song yet. */
    NOT_ASKED,

    /** The service answered and has nothing for this song. */
    NOTHING,

    /** The request itself failed - offline, or the service asked us to slow down. */
    FAILED,

    /** The file does not say enough about itself to search for: no artist, or a placeholder. */
    CANNOT_ASK,
}

/**
 * [atEpochMs] is when the answer arrived, so the screen can say when it last looked rather than
 * implying it just did. It is null for [LyricsLookup.NOT_ASKED] and [LyricsLookup.CANNOT_ASK].
 */
data class LyricsStanding(
    val lookup: LyricsLookup,
    val atEpochMs: Long? = null,
) {
    companion object {
        /**
         * The standing, from the one thing that records it: the cache entry for the song.
         *
         * A cached answer that is words rather than an absence lands here as [LyricsLookup.NOTHING]
         * too, because this is only asked when the reader could show nothing from it - the words
         * were fetched and could not be turned into lines, which is "looked, and nothing to show".
         */
        fun of(cached: CachedLyrics?, canAsk: Boolean): LyricsStanding = when {
            !canAsk -> LyricsStanding(LyricsLookup.CANNOT_ASK)
            cached is CachedLyrics.Absent -> LyricsStanding(LyricsLookup.NOTHING, cached.atEpochMs)
            cached is CachedLyrics.Text -> LyricsStanding(LyricsLookup.NOTHING, cached.atEpochMs)
            cached is CachedLyrics.Unreachable -> LyricsStanding(LyricsLookup.FAILED, cached.atEpochMs)
            else -> LyricsStanding(LyricsLookup.NOT_ASKED)
        }
    }
}
