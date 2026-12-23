package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The restore contract: the queue and the playhead arrive as one value. */
class PlaybackSessionTest {

    private val order = PlaybackOrder(listOf(QueueIndex(0), QueueIndex(1), QueueIndex(2), QueueIndex(3)))

    private fun state(index: Int, shuffle: Boolean = false, repeat: RepeatMode = RepeatMode.OFF) = QueueState(
        queue = listOf(TrackId("t0"), TrackId("t1"), TrackId("t2"), TrackId("t3")),
        index = QueueIndex(index),
        order = order,
        orderPosition = OrderPosition(index),
        shuffle = shuffle,
        repeat = repeat,
        playing = false,
        loading = false,
    )

    @Test
    fun thePositionIsNotDerivedFromTheQueue() {
        // row 3 restored at 90 seconds, not at zero and not at that row's start
        val restored = PlaybackSession(state = state(3), position = PositionMs(90_000))
        assertEquals(QueueIndex(3), restored.state.index)
        assertEquals(TrackId("t3"), restored.state.current)
        assertEquals(90_000L, restored.position.value)
    }

    @Test
    fun theSameQueueAtADifferentPositionIsADifferentSession() {
        val early = PlaybackSession(state = state(3), position = PositionMs(1_000))
        val late = PlaybackSession(state = state(3), position = PositionMs(90_000))
        assertEquals(early.state, late.state)
        assertNotEquals(early, late)
    }

    @Test
    fun aSessionRoundTripsThroughItsOwnFields() {
        // what a store does: write the fields out, read them back, compare
        val saved = PlaybackSession(
            state = state(2, shuffle = true, repeat = RepeatMode.ALL),
            position = PositionMs(72_000),
        )
        val loaded = PlaybackSession(
            state = QueueState(
                queue = saved.state.queue,
                index = saved.state.index,
                order = PlaybackOrder(saved.state.order.rows),
                orderPosition = saved.state.orderPosition,
                shuffle = saved.state.shuffle,
                repeat = saved.state.repeat,
                playing = saved.state.playing,
                loading = saved.state.loading,
            ),
            position = PositionMs(saved.position.value),
        )
        assertEquals(saved, loaded)
        assertEquals(RepeatMode.ALL, loaded.state.repeat)
        assertEquals(saved.state.order, loaded.state.order)
        assertEquals(true, loaded.state.shuffle)
        // restore is paused: the state the session carries never says playing
        assertEquals(false, loaded.state.playing)
    }

    @Test
    fun aSessionCanHoldAnEmptyQueueAtZero() {
        val nothing = PlaybackSession(
            state = QueueState(
                queue = emptyList(),
                index = QueueIndex(0),
                order = PlaybackOrder(listOf(QueueIndex(0))),
                orderPosition = OrderPosition(0),
                shuffle = false,
                repeat = RepeatMode.OFF,
                playing = false,
                loading = false,
            ),
            position = PositionMs(0),
        )
        assertEquals(null, nothing.state.current)
        assertEquals(0L, nothing.position.value)
    }
}
