package com.venx.player.playback

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sleep timer, without a device and without waiting: every assertion here moves time by hand.
 */
class SleepTimerTest {

    private val t0 = 1_000_000L
    private val minute = 60_000L

    @Test
    fun offIsAChoiceAndItClearsTheTimer() {
        val timer = SleepTimer()
        timer.start(SleepChoice.Thirty, t0)
        assertTrue(timer.active)
        timer.start(SleepChoice.Off, t0)
        assertFalse(timer.active)
        assertNull(timer.remainingMs(t0 + minute))
    }

    @Test
    fun theCountdownRunsFromTheMomentItWasSet() {
        val timer = SleepTimer()
        timer.start(SleepChoice.Fifteen, t0)
        assertEquals(15 * minute, timer.remainingMs(t0))
        assertEquals(14 * minute, timer.remainingMs(t0 + minute))
        assertFalse(timer.expired(t0 + 14 * minute))
    }

    @Test
    fun itFiresOnceAtTheBoundaryAndNotAgain() {
        val timer = SleepTimer()
        timer.start(SleepChoice.Fifteen, t0)
        // One millisecond early is still running: a countdown that ends a tick early pauses
        // playback under a person's finger at 14:59.
        assertFalse(timer.expired(t0 + 15 * minute - 1))
        assertTrue(timer.expired(t0 + 15 * minute))
        assertFalse(timer.expired(t0 + 15 * minute))
        assertFalse(timer.active)
    }

    @Test
    fun cancellingStopsItFiringAtAll() {
        val timer = SleepTimer()
        timer.start(SleepChoice.Sixty, t0)
        timer.cancel()
        assertFalse(timer.expired(t0 + 61 * minute))
    }

    @Test
    fun aLateTickStillFires() {
        // A phone that was asleep for ten minutes comes back with one tick that is long past the
        // end. It has to pause, not skip the pause because the exact moment was missed.
        val timer = SleepTimer()
        timer.start(SleepChoice.Fifteen, t0)
        assertTrue(timer.expired(t0 + 40 * minute))
    }

    @Test
    fun theWatcherPausesExactlyOnce() = runBlocking {
        val timer = SleepTimer()
        var pauses = 0
        val watcher = SleepWatcher(timer) { pauses++ }
        timer.start(SleepChoice.Fifteen, t0)
        assertFalse(watcher.tick(t0 + minute))
        assertEquals(0, pauses)
        assertTrue(watcher.tick(t0 + 15 * minute))
        assertEquals(1, pauses)
        assertFalse(watcher.tick(t0 + 15 * minute + 1))
        assertEquals(1, pauses)
    }

    @Test
    fun theLabelNeverShowsACountdownThatHasNotStarted() {
        assertEquals("30:00", sleepRemainingLabel(30 * minute))
        assertEquals("29:59", sleepRemainingLabel(30 * minute - 1_000))
        assertEquals("59:59", sleepRemainingLabel(59 * minute + 59_000))
        assertEquals("1:00:00", sleepRemainingLabel(60 * minute))
        assertEquals("1:00:01", sleepRemainingLabel(60 * minute + 1_000))
        assertEquals("00:00", sleepRemainingLabel(0))
        assertEquals("00:00", sleepRemainingLabel(-5_000))
    }
}
