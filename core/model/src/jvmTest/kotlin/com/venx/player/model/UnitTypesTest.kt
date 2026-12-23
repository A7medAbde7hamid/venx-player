package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The point of PositionMs and DurationMs being separate types is that passing a
 * length where an offset belongs does not compile. A test cannot call the wrong
 * overload, so it pins the two things that make the compiler's refusal real:
 * the types are distinct values, and both overloads resolve to their own body.
 */
class UnitTypesTest {

    private fun describe(value: PositionMs): String = "position"
    private fun describe(value: DurationMs): String = "duration"

    @Test
    fun aPositionAndADurationAreDifferentTypes() {
        val position: Any = PositionMs(1)
        val duration: Any = DurationMs(1)
        assertNotEquals("PositionMs and DurationMs must not be the same type",
            position::class, duration::class)
    }

    @Test
    fun overloadsResolveToTheirOwnType() {
        // If these were one type these two calls could not both exist: the second
        // declaration would be a platform clash, not a second overload.
        assertEquals("position", describe(PositionMs(1500)))
        assertEquals("duration", describe(DurationMs(1500)))
    }

    @Test
    fun aDurationCannotBeNegative() {
        val failure = runCatching { DurationMs(-1) }.exceptionOrNull()
        assertEquals(IllegalArgumentException::class.java, failure?.javaClass)
    }

    @Test
    fun aVolumeStaysWithinItsRange() {
        assertEquals(0.5f, Volume(0.5f).value, 0f)
        assertNotEquals(null, runCatching { Volume(1.5f) }.exceptionOrNull())
        assertNotEquals(null, runCatching { Volume(-0.1f) }.exceptionOrNull())
    }

    @Test
    fun aPlaybackRateMustBePositive() {
        assertEquals(1.5f, PlaybackRate(1.5f).value, 0f)
        assertNotEquals(null, runCatching { PlaybackRate(0f) }.exceptionOrNull())
    }

    @Test
    fun aQueueIndexCannotBeNegative() {
        assertNotEquals(null, runCatching { QueueIndex(-1) }.exceptionOrNull())
        assertEquals(3, QueueIndex(3).value)
    }

    @Test
    fun aTrackIdMustNotBeBlank() {
        assertNotEquals(null, runCatching { TrackId("  ") }.exceptionOrNull())
        assertEquals("t0", TrackId("t0").raw)
    }
}
