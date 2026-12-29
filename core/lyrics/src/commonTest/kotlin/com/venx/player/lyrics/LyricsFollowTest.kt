package com.venx.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** The rule the lyrics screen follows playback by, tested without a screen. */
class LyricsFollowTest {

    private val starts = listOf(0L, 2_000L, 4_000L, 6_000L)

    @Test
    fun beforeTheFirstLineThereIsNoCurrentLine() {
        assertEquals("nothing is current before the first timed line", -1, currentLineIndex(listOf(1_000L, 2_000L), 500L))
    }

    @Test
    fun theLineWhoseStartHasBeenReachedIsCurrent() {
        assertEquals(0, currentLineIndex(starts, 0L))
        assertEquals(1, currentLineIndex(starts, 2_000L))
        assertEquals("still the second line just before the third", 1, currentLineIndex(starts, 3_999L))
        assertEquals(2, currentLineIndex(starts, 4_000L))
    }

    @Test
    fun afterTheLastLineTheLastLineStaysCurrent() {
        assertEquals("the last line holds until the track ends", 3, currentLineIndex(starts, 60_000L))
    }

    @Test
    fun aLineWithNoTimeNeverBecomesCurrent() {
        val mixed = listOf(0L, null, 4_000L)
        assertEquals("the untimed line is skipped, not guessed", 0, currentLineIndex(mixed, 3_000L))
        assertEquals(2, currentLineIndex(mixed, 5_000L))
    }

    @Test
    fun anEmptyFileHasNoCurrentLine() {
        assertEquals(-1, currentLineIndex(emptyList(), 10_000L))
    }
}
