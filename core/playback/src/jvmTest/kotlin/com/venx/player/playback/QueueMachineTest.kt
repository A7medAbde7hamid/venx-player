package com.venx.player.playback


import com.venx.player.model.DurationMs
import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random


/**
 * One test per case in docs/venx2/P1_QUEUE_STATE_MACHINE.md. The case number is
 * in the test name, so a failing test names the rule it broke.
 */
class QueueMachineTest {


    private val a = TrackId("a")
    private val b = TrackId("b")
    private val c = TrackId("c")
    private val d = TrackId("d")
    private val e = TrackId("e")


    private val appUid = 0
    private val foreignUid = 999


    /** Queue a,b,c,d has rows 0,1,2,3. Play order C,A,D,B is rows 2,0,3,1. */
    private val cAdB = listOf(2, 0, 3, 1)


    private fun stateOf(
        tracks: List<TrackId>,
        index: Int = 0,
        order: List<Int> = tracks.indices.toList(),
        orderSlot: Int = 0,
        repeat: RepeatMode = RepeatMode.OFF,
        shuffle: Boolean = false,
        playing: Boolean = false,
    ): QueueState = QueueState(
        queue = tracks,
        index = QueueIndex(index),
        order = PlaybackOrder(order.map { QueueIndex(it) }),
        orderPosition = OrderPosition(orderSlot),
        shuffle = shuffle,
        repeat = repeat,
        playing = playing,
        loading = false,
    )


    private fun machineOf(
        tracks: List<TrackId>,
        index: Int = 0,
        order: List<Int> = tracks.indices.toList(),
        orderSlot: Int = 0,
        repeat: RepeatMode = RepeatMode.OFF,
        shuffle: Boolean = false,
        length: DurationMs = DurationMs(200_000),
    ): QueueMachine {
        val machine = QueueMachine(
            stateOf(tracks, index, order, orderSlot, repeat, shuffle),
            PositionMs(0),
            appUid,
            Random(7),
        )
        machine.onTrackLoaded(length)
        return machine
    }


    // ---- R1: queue state and restore ----

    @Test
    fun case1_1_aSavedSessionRestoresInFull() {
        val saved = stateOf(listOf(a, b, c, d), 2, cAdB, 0, RepeatMode.ALL, true, true)
        val machine = QueueMachine(saved, PositionMs(72_000), appUid, Random(7))
        assertEquals(listOf(a, b, c, d), machine.state.queue)
        assertEquals(QueueIndex(2), machine.state.index)
        assertEquals(72_000L, machine.position.value)
        assertEquals(cAdB, machine.rowsInPlayOrder().map { it.value })
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(machine.shuffle)
        assertFalse(machine.state.playing)
    }


    @Test
    fun case1_2_nothingPlaysUntilPlayIsPressed() {
        val saved = stateOf(listOf(a, b, c, d), 2, cAdB, 0, RepeatMode.ALL, true)
        val machine = QueueMachine(saved, PositionMs(72_000), appUid, Random(7))
        machine.onTrackLoaded(DurationMs(200_000))
        assertFalse(machine.state.playing)
        assertEquals(72_000L, machine.position.value)
        machine.play()
        assertTrue(machine.state.playing)
        assertEquals(72_000L, machine.position.value)
    }


    @Test
    fun case1_3_noSavedSessionOpensWithNothingLoaded() {
        val machine = QueueMachine()
        assertTrue(machine.state.queue.isEmpty())
        assertEquals(null, machine.state.current)
        assertEquals(0L, machine.position.value)
        assertFalse(machine.state.playing)
        machine.play()
        assertFalse(machine.state.playing)
    }


    // ---- R2: next on the last row with repeat off ----

    @Test
    fun case2_1_nextOnTheLastRowPausesAtTheEnd() {
        val machine = machineOf(listOf(a, b, c), index = 2, orderSlot = 2)
        machine.play()
        machine.onPositionChanged(PositionMs(150_000))
        machine.next()
        assertEquals(QueueIndex(2), machine.state.index)
        assertEquals(200_000L, machine.position.value)
        assertFalse(machine.state.playing)
    }


    @Test
    fun case2_2_playAfterThatRestartsTheSameTrack() {
        val machine = machineOf(listOf(a, b, c), index = 2, orderSlot = 2)
        machine.play()
        machine.onPositionChanged(PositionMs(150_000))
        machine.next()
        machine.play()
        assertEquals(QueueIndex(2), machine.state.index)
        assertEquals(0L, machine.position.value)
        assertTrue(machine.state.playing)
    }


    @Test
    fun case2_3_theEndPositionSurvivesARelaunch() {
        val machine = machineOf(listOf(a, b, c), index = 2, orderSlot = 2)
        machine.play()
        machine.next()
        val restored = QueueMachine(machine.state, machine.position, appUid, Random(7))
        restored.onTrackLoaded(DurationMs(200_000))
        assertEquals(QueueIndex(2), restored.state.index)
        assertEquals(200_000L, restored.position.value)
        assertFalse(restored.state.playing)
        restored.play()
        assertEquals(0L, restored.position.value)
    }


    @Test
    fun case2_4_theButtonShowsPlayAndNotPause() {
        val machine = machineOf(listOf(a, b, c), index = 2, orderSlot = 2)
        machine.play()
        machine.next()
        assertFalse("the transport must show Play, not Pause", machine.state.playing)
        assertTrue("the position must not read 0:00", machine.position.value != 0L)
    }


    // ---- R3: previous ----

    @Test
    fun case3_1_moreThanThreeSecondsRestartsTheCurrentRow() {
        val machine = machineOf(listOf(a, b, c), index = 1, orderSlot = 1)
        machine.onPositionChanged(PositionMs(3_001))
        machine.previous()
        assertEquals(QueueIndex(1), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_2_exactlyThreeSecondsPlaysThePreviousRow() {
        val machine = machineOf(listOf(a, b, c), index = 1, orderSlot = 1)
        machine.onPositionChanged(PositionMs(3_000))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_3_lessThanThreeSecondsPlaysThePreviousRow() {
        val machine = machineOf(listOf(a, b, c), index = 1, orderSlot = 1)
        machine.onPositionChanged(PositionMs(2_999))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.index)
    }


    @Test
    fun case3_4_theThresholdIsThreeSecondsNotThreePointFive() {
        val machine = machineOf(listOf(a, b, c), index = 1, orderSlot = 1)
        machine.onPositionChanged(PositionMs(3_200))
        machine.previous()
        assertEquals("a 3.5 second threshold would have played the previous row", QueueIndex(1), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_5_theFirstRowRestartsInEveryRepeatMode() {
        RepeatMode.values().forEach { mode ->
            val machine = machineOf(listOf(a, b, c), index = 0, orderSlot = 0, repeat = mode)
            machine.onPositionChanged(PositionMs(10_000))
            machine.previous()
            assertEquals("repeat $mode must not wrap", QueueIndex(0), machine.state.index)
            assertEquals(0L, machine.position.value)
        }
    }


    @Test
    fun case3_6_theFirstRowBelowTheThresholdRestarts() {
        val machine = machineOf(listOf(a, b, c), index = 0, orderSlot = 0)
        machine.onPositionChanged(PositionMs(1_000))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_7_shuffleOnMoreThanThreeSecondsRestarts() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.onPositionChanged(PositionMs(5_000))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_8_shuffleOnWalksTheOrderBackwards() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.onPositionChanged(PositionMs(2_000))
        machine.previous()
        assertEquals("the row before A in the shuffle order is C", QueueIndex(2), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    // ---- R4: controller policy ----

    @Test
    fun case4_1_anyControllerMayPlayPauseNextPreviousAndSeek() {
        val machine = machineOf(listOf(a, b, c))
        machine.play(uid = foreignUid)
        assertTrue(machine.state.playing)
        machine.seek(PositionMs(5_000), uid = foreignUid)
        assertEquals(5_000L, machine.position.value)
        machine.next(uid = foreignUid)
        assertEquals(QueueIndex(1), machine.state.index)
        machine.previous(uid = foreignUid)
        assertEquals(QueueIndex(0), machine.state.index)
        machine.pause(uid = foreignUid)
        assertFalse(machine.state.playing)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_2_aForeignCallerIsRefusedShuffleAndCounted() {
        val machine = machineOf(listOf(a, b, c))
        assertFalse(machine.setShuffle(foreignUid, false, true))
        assertFalse(machine.shuffle)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_3_aForeignCallerIsRefusedSpeedAndCounted() {
        val machine = machineOf(listOf(a, b, c))
        assertFalse(machine.setSpeed(foreignUid, false, PlaybackRate(1.5f)))
        assertEquals(1f, machine.speed.value, 0f)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_4_theAppProcessMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf(a, b, c))
        assertTrue(machine.setShuffle(appUid, false, true))
        assertTrue(machine.setSpeed(appUid, false, PlaybackRate(1.5f)))
        assertTrue(machine.shuffle)
        assertEquals(1.5f, machine.speed.value, 0f)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_5_theMediaNotificationMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf(a, b, c))
        assertTrue(machine.setShuffle(foreignUid, true, true))
        assertTrue(machine.setSpeed(foreignUid, true, PlaybackRate(0.5f)))
        assertTrue(machine.shuffle)
        assertEquals(0.5f, machine.speed.value, 0f)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_6_theDecisionUsesTheUidNotThePackageName() {
        // The machine takes no package name at all: identity is the uid plus the
        // platform's media-notification flag, so a caller that merely claims the
        // app's package is an ordinary foreign uid and is refused.
        val machine = machineOf(listOf(a, b, c))
        assertFalse(machine.setShuffle(foreignUid, false, true))
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_7_permissionIsCheckedAtInvocationNotAtConnection() {
        val machine = machineOf(listOf(a, b, c))
        // Connecting gives the controller the full transport set...
        machine.play(uid = foreignUid)
        assertTrue(machine.state.playing)
        machine.pause(uid = foreignUid)
        assertFalse(machine.state.playing)
        // ...and the app-only commands are decided when each one is invoked.
        assertFalse(machine.setShuffle(foreignUid, false, true))
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_8_aPermittedCallerIsNotRefusedBecauseOfHowItConnected() {
        val machine = machineOf(listOf(a, b, c))
        machine.play(uid = foreignUid)
        assertTrue(machine.setShuffle(foreignUid, true, true))
        assertTrue(machine.shuffle)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_9_repeatIsAppOnly() {
        val machine = machineOf(listOf(a, b, c))
        assertFalse(machine.setRepeat(foreignUid, false, RepeatMode.ALL))
        assertEquals(RepeatMode.OFF, machine.repeat)
        assertEquals(1, machine.rejections)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ALL))
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(machine.setRepeat(foreignUid, true, RepeatMode.ONE))
        assertEquals(RepeatMode.ONE, machine.repeat)
        assertEquals(1, machine.rejections)
    }


    // ---- R5: order ownership ----

    @Test
    fun case5_1_theEngineReceivesTheOrderedQueue() {
        val machine = machineOf(listOf(a, b, c, d), 0, listOf(0, 1, 2, 3))
        assertTrue(machine.setShuffle(appUid, false, true))
        assertEquals(machine.rowsInPlayOrder(), machine.state.order.rows)
        assertEquals(4, machine.engineQueue().size)
        assertEquals(machine.engineQueue(), machine.tracksInPlayOrder())
        assertTrue("shuffle is the machine's, not the engine's", machine.shuffle)
    }


    @Test
    fun case5_2_theSecondRowPlayedIsTheSecondOfTheOrder() {
        val machine = machineOf(listOf(a, b, c, d), 2, cAdB, 0, shuffle = true)
        machine.onTrackEnded(machine.generation, c)
        assertEquals("the row after C in the order is A", QueueIndex(0), machine.state.index)
    }


    @Test
    fun case5_3_theMachineDecidesWrapping() {
        val machine = machineOf(listOf(a, b, c, d), 1, cAdB, 3, repeat = RepeatMode.ALL, shuffle = true)
        machine.onTrackEnded(machine.generation, b)
        assertEquals("the last row of the order wraps to its first row", QueueIndex(2), machine.state.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case5_4_noTestDependsOnTheGalaxyCapture() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        assertEquals(listOf(c, a, d, b), machine.tracksInPlayOrder())
    }


    // ---- R6: adding a track while shuffle is on ----

    @Test
    fun case6_1_addingInsertsImmediatelyAfterTheCurrentRow() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.addTrack(e)
        assertEquals(listOf(2, 0, 4, 3, 1), machine.rowsInPlayOrder().map { it.value })
        assertEquals(listOf(c, a, e, d, b), machine.tracksInPlayOrder())
    }


    @Test
    fun case6_2_theInsertedRowPlaysNext() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.addTrack(e)
        machine.onTrackEnded(machine.generation, a)
        assertEquals(QueueIndex(4), machine.state.index)
        assertEquals(e, machine.state.current)
    }


    @Test
    fun case6_3_insertingAfterTheLastRowOfTheOrder() {
        val machine = machineOf(listOf(a, b, c, d), 1, cAdB, 3, shuffle = true)
        machine.addTrack(e)
        assertEquals(listOf(2, 0, 3, 1, 4), machine.rowsInPlayOrder().map { it.value })
    }


    // ---- R7: repeat has three states everywhere ----

    @Test
    fun case7_1_repeatHasThreeDistinctStates() {
        val machine = machineOf(listOf(a, b, c))
        assertEquals(3, RepeatMode.values().size)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.OFF))
        assertEquals(RepeatMode.OFF, machine.repeat)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ALL))
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ONE))
        assertEquals(RepeatMode.ONE, machine.repeat)
    }


    @Test
    fun case7_2_theWidgetAndNotificationReadTheSameState() {
        val machine = machineOf(listOf(a, b, c))
        machine.setRepeat(appUid, false, RepeatMode.ONE)
        assertEquals(machine.repeat, machine.state.repeat)
        machine.setRepeat(appUid, false, RepeatMode.ALL)
        assertEquals(machine.repeat, machine.state.repeat)
        assertEquals(RepeatMode.ALL, machine.repeat)
    }


    @Test
    fun case7_3_theRepeatModeIsRestored() {
        val saved = stateOf(listOf(a, b, c), 1, listOf(0, 1, 2), 1, RepeatMode.ONE)
        val machine = QueueMachine(saved, PositionMs(0), appUid, Random(7))
        assertEquals(RepeatMode.ONE, machine.repeat)
        assertEquals(machine.repeat, machine.state.repeat)
    }


    // ---- R8: the top-up threshold ----

    @Test
    fun case8_1_fiveRowsAheadTriggersATopUp() {
        val machine = machineOf(listOf(a, b, c, d, a, b, c), orderSlot = 1)
        assertEquals(5, machine.rowsAhead())
        assertTrue(machine.needsTopUp())
    }


    @Test
    fun case8_2_sixRowsAheadDoesNot() {
        val machine = machineOf(listOf(a, b, c, d, a, b, c, d), orderSlot = 1)
        assertEquals(6, machine.rowsAhead())
        assertFalse(machine.needsTopUp())
    }


    @Test
    fun case8_3_fourRowsAheadTriggersATopUp() {
        val machine = machineOf(listOf(a, b, c, d, a, b), orderSlot = 1)
        assertEquals(4, machine.rowsAhead())
        assertTrue(machine.needsTopUp())
    }


    @Test
    fun case8_4_oneNamedConstantReadByTheTrigger() {
        val source = machineSource()
        assertEquals(
            "the threshold must be declared exactly once",
            1,
            Regex("const val TOP_UP_THRESHOLD").findAll(source).count(),
        )
        assertTrue(
            "the trigger must read the constant",
            source.contains("rowsAhead() <= TOP_UP_THRESHOLD"),
        )
        assertFalse(
            "the trigger must not carry its own literal",
            Regex("rowsAhead\\(\\)\\s*<=\\s*[0-9]").containsMatchIn(source),
        )
    }


    // ---- R9: track end is never suppressed by elapsed time ----

    @Test
    fun case9_1_aShortTrackAdvancesAtItsRealEnd() {
        val machine = machineOf(listOf(a, b, c), length = DurationMs(3_000))
        machine.play()
        machine.onTrackEnded(machine.generation, a)
        assertEquals(QueueIndex(1), machine.state.index)
    }


    @Test
    fun case9_2_aLongTrackAdvancesAtItsRealEnd() {
        val machine = machineOf(listOf(a, b, c), length = DurationMs(540_000))
        machine.play()
        machine.onTrackEnded(machine.generation, a)
        assertEquals(QueueIndex(1), machine.state.index)
    }


    @Test
    fun case9_3_aDuplicateEndFromTheSameTrackIsSuppressed() {
        val machine = machineOf(listOf(a, b, c))
        machine.play()
        val instance = machine.generation
        machine.onTrackEnded(instance, a)
        assertEquals(QueueIndex(1), machine.state.index)
        machine.onTrackEnded(instance, a)
        assertEquals(QueueIndex(1), machine.state.index)
    }


    @Test
    fun case9_4_aRealEndAfterASuppressedDuplicateAdvances() {
        val machine = machineOf(listOf(a, b, c))
        machine.play()
        machine.onTrackEnded(machine.generation, a)
        machine.onTrackEnded(1L, a)
        assertEquals(QueueIndex(1), machine.state.index)
        machine.onTrackLoaded(DurationMs(200_000))
        machine.onTrackEnded(machine.generation, b)
        assertEquals(QueueIndex(2), machine.state.index)
    }


    // ---- R10: shuffle permutes once ----

    @Test
    fun case10_1_shufflePermutesOnce() {
        val machine = machineOf(listOf(a, b, c, d))
        assertTrue(machine.setShuffle(appUid, false, true))
        assertEquals(4, machine.rowsInPlayOrder().size)
        assertEquals(4, machine.rowsInPlayOrder().toSet().size)
        assertEquals(machine.rowsInPlayOrder(), machine.state.order.rows)
    }


    @Test
    fun case10_2_theOrderDoesNotChangeAtHandOff() {
        val machine = machineOf(listOf(a, b, c, d))
        machine.setShuffle(appUid, false, true)
        assertEquals(machine.tracksInPlayOrder(), machine.engineQueue())
        assertEquals(machine.rowsInPlayOrder(), machine.state.order.rows)
    }


    @Test
    fun case10_3_theOrderIsStableAcrossTransitions() {
        val machine = machineOf(listOf(a, b, c, d))
        machine.setShuffle(appUid, false, true)
        val order = machine.rowsInPlayOrder()
        machine.next()
        machine.next()
        assertEquals(order, machine.rowsInPlayOrder())
    }


    // ---- R11: the queue sheet shows play order ----

    @Test
    fun case11_1_theSheetListsPlayOrder() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        assertEquals(listOf(c, a, d, b), machine.tracksInPlayOrder())
        assertEquals(QueueIndex(0), machine.currentRow())
    }


    @Test
    fun case11_2_theMarkerFollowsPlayback() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.next()
        assertEquals(listOf(c, a, d, b), machine.tracksInPlayOrder())
        assertEquals(QueueIndex(3), machine.currentRow())
    }


    @Test
    fun case11_3_theSheetFollowsAnInsertion() {
        val machine = machineOf(listOf(a, b, c, d), 0, cAdB, 1, shuffle = true)
        machine.addTrack(e)
        assertEquals(listOf(c, a, e, d, b), machine.tracksInPlayOrder())
        assertEquals(QueueIndex(0), machine.currentRow())
    }


    private fun machineSource(): String {
        val relative = "core/playback/src/commonMain/kotlin/com/venx/player/playback/QueueMachine.kt"
        val local = "src/commonMain/kotlin/com/venx/player/playback/QueueMachine.kt"
        var dir = java.io.File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val fromRoot = java.io.File(dir, relative)
            if (fromRoot.isFile) return fromRoot.readText()
            val fromModule = java.io.File(dir, local)
            if (fromModule.isFile) return fromModule.readText()
            dir = dir.parentFile
        }
        throw AssertionError("QueueMachine.kt not found from " + System.getProperty("user.dir"))
    }
}
