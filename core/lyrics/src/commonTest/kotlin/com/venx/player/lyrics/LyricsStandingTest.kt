package com.venx.player.lyrics

import com.venx.player.lyrics.fetch.CachedLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The difference between "nothing there" and "nobody looked".
 *
 * The screen used to have one empty state for both, and the copy claimed a search that in most
 * cases had never happened. These cases are the whole of that mapping, so the words a person
 * reads cannot drift away from what the app actually did.
 */
class LyricsStandingTest {

    private val when_ = 1_767_000_000_000L

    @Test
    fun aSongNobodyAskedAboutIsNotAskedYet() {
        val standing = LyricsStanding.of(cached = null, canAsk = true)
        assertEquals(LyricsLookup.NOT_ASKED, standing.lookup)
        assertNull("nothing has answered, so there is no time to show", standing.atEpochMs)
    }

    @Test
    fun anAnswerOfNoneCarriesTheTimeItWasGiven() {
        val standing = LyricsStanding.of(CachedLyrics.Absent(when_), canAsk = true)
        assertEquals(LyricsLookup.NOTHING, standing.lookup)
        assertEquals(when_, standing.atEpochMs)
    }

    @Test
    fun aFailedRequestIsNotAnAnswerOfNone() {
        val standing = LyricsStanding.of(CachedLyrics.Unreachable(when_), canAsk = true)
        assertEquals(LyricsLookup.FAILED, standing.lookup)
        assertEquals(when_, standing.atEpochMs)
    }

    @Test
    fun wordsThatCouldNotBeShownStillCountAsLooked() {
        // The cache has text and the reader produced nothing from it. That is not "never asked":
        // saying so would send a person to press a button that changes nothing.
        val standing = LyricsStanding.of(CachedLyrics.Text("words", "fake", when_), canAsk = true)
        assertEquals(LyricsLookup.NOTHING, standing.lookup)
        assertEquals(when_, standing.atEpochMs)
    }

    @Test
    fun aFileThatCannotSayWhatItIsIsNotSearchedFor() {
        // No artist, or a placeholder: the lookup is not attempted at all, whatever the cache says.
        val standing = LyricsStanding.of(CachedLyrics.Absent(when_), canAsk = false)
        assertEquals(LyricsLookup.CANNOT_ASK, standing.lookup)
    }
}
