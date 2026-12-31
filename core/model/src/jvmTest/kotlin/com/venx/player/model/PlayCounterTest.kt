package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The play-count rule from parity decision 7, proven by moving numbers rather than by waiting.
 *
 * The cases that decide whether the count is worth anything are the awkward ones: a seek, a
 * rewind, a pause, a short track, and a second play of the same song.
 */
class PlayCounterTest {

    private val id = TrackId("media:1")
    private val long = 200_000L

    /** A player running from [from] to [to] in half-second steps, as the app polls it. */
    private fun play(counter: PlayCounter, from: Long, to: Long, duration: Long = long): List<Int> {
        val counted = mutableListOf<Int>()
        var position = from
        var step = 0
        while (position <= to) {
            if (counter.observe(id, position, duration, playing = true)) counted += step
            position += 500
            step++
        }
        return counted
    }

    @Test
    fun `thirty seconds of playing counts once`() {
        val counter = PlayCounter()
        val counted = play(counter, 0, 29_500)
        assertTrue("nothing before thirty seconds", counted.isEmpty())
        assertTrue(counter.observe(id, 30_000, long, playing = true))
    }

    @Test
    fun `and never a second time in the same play-through`() {
        val counter = PlayCounter()
        play(counter, 0, 30_000)
        assertFalse(counter.observe(id, 30_500, long, playing = true))
        assertFalse(counter.observe(id, 60_000, long, playing = true))
    }

    @Test
    fun `a drag to the middle of the track is not a play`() {
        // The whole reason the counter accumulates instead of comparing a position: a person who
        // drops the playhead at three minutes has heard nothing, and counting that would make
        // every scrub a play.
        val counter = PlayCounter()
        counter.observe(id, 0, long, playing = true)
        assertFalse(counter.observe(id, 180_000, long, playing = true))
        assertFalse(counter.observe(id, 180_500, long, playing = true))
    }

    @Test
    fun `a pause earns nothing while it lasts`() {
        val counter = PlayCounter()
        play(counter, 0, 10_000)
        // Ten seconds of wall time pass with the player paused; the position does not move.
        repeat(20) { assertFalse(counter.observe(id, 10_000, long, playing = false)) }
        // And what was earned before the pause is still there: twenty more seconds of listening
        // finish the thirty, and the count lands on the observation that crosses it.
        var counted = false
        var position = 10_500L
        repeat(40) {
            if (counter.observe(id, position, long, playing = true)) counted = true
            position += 500
        }
        assertTrue("the seconds before the pause still count", counted)
    }

    @Test
    fun `a rewind does not reset the seconds already heard`() {
        val counter = PlayCounter()
        play(counter, 0, 20_000)
        counter.observe(id, 2_000, long, playing = true)
        assertFalse(counter.observe(id, 2_500, long, playing = true))
        // Ten more seconds of listening on top of the twenty already earned reaches the thirty.
        var position = 3_000L
        var counted = false
        repeat(20) {
            if (counter.observe(id, position, long, playing = true)) counted = true
            position += 500
        }
        assertTrue(counted)
    }

    @Test
    fun `a short track counts at half its length`() {
        val counter = PlayCounter()
        val short = 20_000L
        assertEquals(10_000L, PlayCounter.thresholdFor(short))
        play(counter, 0, 9_500, duration = short)
        assertTrue(counter.observe(id, 10_000, short, playing = true))
    }

    @Test
    fun `a second play-through counts again`() {
        val counter = PlayCounter()
        play(counter, 0, 30_000)
        counter.reset()
        var position = 0L
        var counted = false
        repeat(70) {
            if (counter.observe(id, position, long, playing = true)) counted = true
            position += 500
        }
        assertTrue("the same song played again is a second play", counted)
    }

    @Test
    fun `a skipped track counts nothing`() {
        val counter = PlayCounter()
        play(counter, 0, 5_000)
        val other = TrackId("media:2")
        assertFalse(counter.observe(other, 0, long, playing = true))
        assertFalse(counter.observe(other, 500, long, playing = true))
    }
}
