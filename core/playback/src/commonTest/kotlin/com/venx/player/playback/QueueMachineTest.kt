package com.venx.player.playback


import com.venx.player.model.DurationMs
import com.venx.player.model.ErrorCode
import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PlaybackSession
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random


/**
 * One test per case in docs/venx2/P1_QUEUE_STATE_MACHINE.md. The case number is
 * in the test name, so a failing test names the rule it broke.
 */
class QueueMachineTest {


    private val appUid = 0
    private val foreignUid = 999


    private fun ok(result: VenxResult<*>): Boolean = result is VenxResult.Ok<*>


    private fun code(result: VenxResult<*>): ErrorCode? = (result as? VenxResult.Failed)?.code


    private fun track(id: String, length: DurationMs = DurationMs(200_000)): Track = Track(
        id = TrackId(id),
        title = id,
        artist = null,
        album = null,
        albumArtist = null,
        folder = null,
        relPath = id + ".mp3",
        duration = length,
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )


    private fun stateOf(
        tracks: List<TrackId>,
        index: Int,
        order: List<Int>,
        orderSlot: Int,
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
        ids: List<String>,
        firstRow: Int = 0,
        length: DurationMs = DurationMs(200_000),
    ): QueueMachine {
        val machine = QueueMachine(appUid, Random(7))
        machine.set(ids.map { track(it, length) }, QueueIndex(firstRow), QueueOrigin.App)
        return machine
    }


    /** Rows of different lengths, so a length read from the wrong row shows up. */
    private fun machineOfLengths(lengths: List<DurationMs>, firstRow: Int = 0): QueueMachine {
        val machine = QueueMachine(appUid, Random(7))
        val tracks = lengths.mapIndexed { row, length -> track(('a' + row).toString(), length) }
        machine.set(tracks, QueueIndex(firstRow), QueueOrigin.App)
        return machine
    }


    private fun shuffledMachine(ids: List<String> = listOf("a", "b", "c", "d")): QueueMachine {
        val machine = machineOf(ids)
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        return machine
    }


    // ---- R1: queue state and restore ----

    @Test
    fun case1_1_aSavedSessionRestoresInFull() {
        val saved = PlaybackSession(
            stateOf(listOf("a", "b", "c", "d").map(::TrackId), 2, listOf(2, 0, 3, 1), 0, RepeatMode.ALL, true, true),
            PositionMs(72_000),
        )
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(saved)
        assertEquals(listOf(TrackId("a"), TrackId("b"), TrackId("c"), TrackId("d")), machine.state.value.queue)
        assertEquals(QueueIndex(2), machine.state.value.index)
        assertEquals(72_000L, machine.position.value)
        assertEquals(listOf(2, 0, 3, 1), machine.rowsInPlayOrder().map { it.value })
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(machine.shuffle)
        assertFalse("a restore comes back paused", machine.state.value.playing)
    }


    @Test
    fun case1_2_nothingPlaysUntilPlayIsPressed() {
        val saved = PlaybackSession(
            stateOf(listOf("a", "b", "c", "d").map(::TrackId), 2, listOf(2, 0, 3, 1), 0, RepeatMode.ALL, true),
            PositionMs(72_000),
        )
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(saved)
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(machine.generation, TrackId("c"), DurationMs(200_000))))
        assertFalse(machine.state.value.playing)
        assertEquals(72_000L, machine.position.value)
        machine.play()
        assertTrue(machine.state.value.playing)
        assertEquals("play continues from the restored position", 72_000L, machine.position.value)
    }


    @Test
    fun case1_3_noSavedSessionOpensWithNothingLoaded() {
        // A fresh launch restores an empty session: that is what settles the gate
        // and opens the library with nothing loaded. No sentinel, no hook.
        val machine = QueueMachine(appUid, Random(7))
        assertTrue("the machine starts gated", machine.restoring)
        machine.restore(emptySession())
        assertFalse(machine.restoring)
        assertTrue(machine.state.value.queue.isEmpty())
        assertNull(machine.state.value.current)
        assertEquals(0L, machine.position.value)
        assertFalse(machine.state.value.playing)
        machine.play()
        assertFalse(machine.state.value.playing)
        assertEquals(VenxResult.Ok<Track?>(null), machine.next())
    }


    // ---- R2: next on the last row with repeat off ----

    @Test
    fun case2_1_nextOnTheLastRowPausesAtTheEnd() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 2)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(150_000)))
        machine.next()
        assertEquals(QueueIndex(2), machine.state.value.index)
        assertEquals(200_000L, machine.position.value)
        assertFalse(machine.state.value.playing)
    }


    @Test
    fun case2_2_playAfterThatRestartsTheSameTrack() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 2)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(150_000)))
        machine.next()
        machine.play()
        assertEquals(QueueIndex(2), machine.state.value.index)
        assertEquals(0L, machine.position.value)
        assertTrue(machine.state.value.playing)
    }


    @Test
    fun case2_3_theEndPositionSurvivesARelaunch() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 2)
        machine.play()
        machine.next()
        val session = runBlocking { machine.snapshot() }
        val restored = QueueMachine(appUid, Random(7))
        restored.restore(session)
        restored.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(machine.generation, TrackId("c"), DurationMs(200_000))))
        assertEquals(QueueIndex(2), restored.state.value.index)
        assertEquals(200_000L, restored.position.value)
        assertFalse(restored.state.value.playing)
        restored.play()
        assertEquals(0L, restored.position.value)
    }


    @Test
    fun case2_4_theButtonShowsPlayAndNotPause() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 2)
        machine.play()
        machine.next()
        assertFalse("the transport must show Play, not Pause", machine.state.value.playing)
        assertTrue("the position must not read 0:00", machine.position.value != 0L)
    }


    @Test
    fun regression_theEndPositionIsTheCurrentRowsLengthNotTheCachedOne() {
        // Two rows of different lengths: set seeds the length cache from the row it
        // starts on, so an end that reads the cache instead of the current row
        // reports 200,000 here and this test fails.
        val machine = machineOfLengths(listOf(DurationMs(200_000), DurationMs(50_000)), firstRow = 0)
        machine.play()
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(machine.generation, TrackId("a"), DurationMs(200_000))))
        machine.jumpTo(QueueIndex(1))
        machine.play()
        machine.next()
        assertEquals(QueueIndex(1), machine.state.value.index)
        assertEquals("the end of the queue is the current row's length", 50_000L, machine.position.value)
        assertFalse(machine.state.value.playing)
    }


    @Test
    fun regression_theEndedAtEndPositionIsTheCurrentRowsLengthNotTheCachedOne() {
        // The same two lengths down the track-end path, which is a second call site.
        val machine = machineOfLengths(listOf(DurationMs(200_000), DurationMs(50_000)), firstRow = 0)
        machine.play()
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(machine.generation, TrackId("a"), DurationMs(200_000))))
        machine.jumpTo(QueueIndex(1))
        machine.play()
        machine.onTrackEnded(machine.generation, TrackId("b"))
        assertEquals(QueueIndex(1), machine.state.value.index)
        assertEquals("the ended event ends the row that is current, at its own length", 50_000L, machine.position.value)
        assertFalse(machine.state.value.playing)
    }


    // ---- R3: previous ----

    @Test
    fun case3_1_moreThanThreeSecondsRestartsTheCurrentRow() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(3_001)))
        machine.previous()
        assertEquals(QueueIndex(1), machine.state.value.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_2_exactlyThreeSecondsPlaysThePreviousRow() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(3_000)))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.value.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_3_lessThanThreeSecondsPlaysThePreviousRow() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(2_999)))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.value.index)
    }


    @Test
    fun case3_4_theThresholdIsThreeSecondsNotThreePointFive() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(3_200)))
        machine.previous()
        assertEquals("a 3.5 second threshold would have played the previous row", QueueIndex(1), machine.state.value.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_5_theFirstRowRestartsInEveryRepeatMode() {
        RepeatMode.values().forEach { mode ->
            val machine = machineOf(listOf("a", "b", "c"))
            assertTrue(ok(machine.setRepeat(appUid, false, mode)))
            machine.onEngineEvent(EngineEvent.Position(PositionMs(10_000)))
            machine.previous()
            assertEquals("repeat " + mode + " must not wrap", QueueIndex(0), machine.state.value.index)
            assertEquals(0L, machine.position.value)
        }
    }


    @Test
    fun case3_6_theFirstRowBelowTheThresholdRestarts() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.onEngineEvent(EngineEvent.Position(PositionMs(1_000)))
        machine.previous()
        assertEquals(QueueIndex(0), machine.state.value.index)
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_7_shuffleOnMoreThanThreeSecondsRestarts() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(5_000)))
        machine.previous()
        assertEquals(order[1], machine.currentRow())
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case3_8_shuffleOnWalksTheOrderBackwards() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.onEngineEvent(EngineEvent.Position(PositionMs(2_000)))
        machine.previous()
        assertEquals("Previous must walk the shuffle order, not the backing array", order[0], machine.currentRow())
        assertEquals(0L, machine.position.value)
    }


    // ---- R4: controller policy ----

    @Test
    fun case4_1_anyControllerMayPlayPauseNextPreviousAndSeek() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.play(QueueOrigin.Controller)
        assertTrue(machine.state.value.playing)
        machine.seekTo(PositionMs(5_000), uid = foreignUid)
        assertEquals(5_000L, machine.position.value)
        machine.next()
        assertEquals(QueueIndex(1), machine.state.value.index)
        machine.previous(QueueOrigin.Controller)
        assertEquals(QueueIndex(0), machine.state.value.index)
        machine.pause(QueueOrigin.Controller)
        assertFalse(machine.state.value.playing)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_2_aForeignCallerIsRefusedShuffleAndCounted() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.PERMISSION, code(machine.setShuffle(foreignUid, false, true)))
        assertFalse(machine.shuffle)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_3_aForeignCallerIsRefusedSpeedAndCounted() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.PERMISSION, code(machine.setSpeed(foreignUid, false, PlaybackRate(1.5f))))
        assertEquals(1f, machine.speed.value, 0f)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_4_theAppProcessMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        assertTrue(ok(machine.setSpeed(appUid, false, PlaybackRate(1.5f))))
        assertTrue(machine.shuffle)
        assertEquals(1.5f, machine.speed.value, 0f)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_5_theMediaNotificationMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertTrue(ok(machine.setShuffle(foreignUid, true, true)))
        assertTrue(ok(machine.setSpeed(foreignUid, true, PlaybackRate(0.5f))))
        assertTrue(machine.shuffle)
        assertEquals(0.5f, machine.speed.value, 0f)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_6_theDecisionUsesTheUidNotThePackageName() {
        // The machine takes no package name at all: identity is the uid plus the
        // platform's media-notification flag, so a caller that merely claims the
        // app's package is an ordinary foreign uid and is refused.
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.PERMISSION, code(machine.setShuffle(foreignUid, false, true)))
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_7_permissionIsCheckedAtInvocationNotAtConnection() {
        val machine = machineOf(listOf("a", "b", "c"))
        // Connecting gives the controller the full transport set...
        machine.play(QueueOrigin.Controller)
        assertTrue(machine.state.value.playing)
        machine.pause(QueueOrigin.Controller)
        assertFalse(machine.state.value.playing)
        // ...and the app-only commands are decided when each one is invoked.
        assertEquals(ErrorCode.PERMISSION, code(machine.setShuffle(foreignUid, false, true)))
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_8_aPermittedCallerIsNotRefusedBecauseOfHowItConnected() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.play(QueueOrigin.Controller)
        assertTrue(ok(machine.setShuffle(foreignUid, true, true)))
        assertTrue(machine.shuffle)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_9_repeatIsAppOnly() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.PERMISSION, code(machine.setRepeat(foreignUid, false, RepeatMode.ALL)))
        assertEquals(RepeatMode.OFF, machine.repeat)
        assertEquals(1, machine.rejections)
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ALL)))
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(ok(machine.setRepeat(foreignUid, true, RepeatMode.ONE)))
        assertEquals(RepeatMode.ONE, machine.repeat)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_13_theGateOutranksThePolicy() {
        // A foreign caller while the queue is still gated is IO, not PERMISSION, and
        // is not counted. Checking permission first fails this test twice over.
        val machine = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.IO, code(machine.setShuffle(foreignUid, false, true)))
        assertTrue("the gate is still closed", machine.restoring)
        assertFalse(machine.shuffle)
        assertEquals("a gated refusal is not a permission denial", 0, machine.rejections)
        assertTrue(ok(machine.set(listOf(track("a"), track("b")), QueueIndex(0), QueueOrigin.App)))
        assertEquals(ErrorCode.PERMISSION, code(machine.setShuffle(foreignUid, false, true)))
        assertEquals("now it is a permission denial, and it is counted", 1, machine.rejections)
        assertFalse(machine.shuffle)
    }


    // ---- R5: order ownership ----

    @Test
    fun case5_1_theEngineReceivesTheOrderedQueue() {
        val machine = shuffledMachine()
        assertEquals(machine.rowsInPlayOrder(), machine.state.value.order.rows)
        assertEquals(4, machine.engineQueue().size)
        assertEquals(machine.engineQueue(), machine.tracksInPlayOrder())
        assertTrue("the order is the machine's, so the engine's shuffle stays off", machine.shuffle)
    }


    @Test
    fun case5_2_theSecondRowPlayedIsTheSecondOfTheOrder() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[0], QueueOrigin.App)
        machine.onTrackEnded(machine.generation, machine.state.value.current!!)
        assertEquals("the next row is the second row of the order", order[1], machine.currentRow())
    }


    @Test
    fun case5_3_theMachineDecidesWrapping() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ALL)))
        machine.jumpTo(order[3], QueueOrigin.App)
        machine.onTrackEnded(machine.generation, machine.state.value.current!!)
        assertEquals("the last row of the order wraps to its first row", order[0], machine.currentRow())
        assertEquals(0L, machine.position.value)
    }


    @Test
    fun case5_4_noTestDependsOnTheGalaxyCapture() {
        val machine = machineOf(listOf("a", "b", "c", "d"))
        machine.setShuffle(appUid, false, true)
        assertEquals(machine.rowsInPlayOrder().map { machine.state.value.queue[it.value] }, machine.tracksInPlayOrder())
    }


    // ---- R6: adding a track while shuffle is on ----

    @Test
    fun case6_1_addingInsertsImmediatelyAfterTheCurrentRow() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.addTrack(track("e"))
        val expected = listOf(order[0], order[1], QueueIndex(4)) + order.drop(2)
        assertEquals(expected, machine.rowsInPlayOrder())
    }


    @Test
    fun case6_2_theInsertedRowPlaysNext() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.addTrack(track("e"))
        machine.onTrackEnded(machine.generation, machine.state.value.current!!)
        assertEquals(QueueIndex(4), machine.currentRow())
        assertEquals(TrackId("e"), machine.state.value.current)
    }


    @Test
    fun case6_3_insertingAfterTheLastRowOfTheOrder() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[3], QueueOrigin.App)
        machine.addTrack(track("e"))
        assertEquals(order + QueueIndex(4), machine.rowsInPlayOrder())
    }


    // ---- R7: repeat has three states everywhere ----

    @Test
    fun case7_1_repeatHasThreeDistinctStates() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(3, RepeatMode.values().size)
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.OFF)))
        assertEquals(RepeatMode.OFF, machine.repeat)
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ALL)))
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ONE)))
        assertEquals(RepeatMode.ONE, machine.repeat)
    }


    @Test
    fun case7_2_theWidgetAndNotificationReadTheSameState() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.setRepeat(appUid, false, RepeatMode.ONE)
        assertEquals(machine.repeat, machine.state.value.repeat)
        machine.setRepeat(appUid, false, RepeatMode.ALL)
        assertEquals(machine.repeat, machine.state.value.repeat)
        assertEquals(RepeatMode.ALL, machine.repeat)
    }


    @Test
    fun case7_3_theRepeatModeIsRestored() {
        val saved = PlaybackSession(
            stateOf(listOf("a", "b", "c").map(::TrackId), 1, listOf(0, 1, 2), 1, RepeatMode.ONE),
            PositionMs(0),
        )
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(saved)
        assertEquals(RepeatMode.ONE, machine.repeat)
        assertEquals(machine.repeat, machine.state.value.repeat)
    }


    // ---- R8: the top-up threshold ----

    @Test
    fun case8_1_fiveRowsAheadTriggersATopUp() {
        val machine = machineOf(listOf("a", "b", "c", "d", "a", "b", "c"), firstRow = 1)
        assertEquals(5, machine.rowsAhead())
        assertTrue(machine.needsTopUp())
    }


    @Test
    fun case8_2_sixRowsAheadDoesNot() {
        val machine = machineOf(listOf("a", "b", "c", "d", "a", "b", "c", "d"), firstRow = 1)
        assertEquals(6, machine.rowsAhead())
        assertFalse(machine.needsTopUp())
    }


    @Test
    fun case8_3_fourRowsAheadTriggersATopUp() {
        val machine = machineOf(listOf("a", "b", "c", "d", "a", "b"), firstRow = 1)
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
        val machine = machineOf(listOf("a", "b", "c"), length = DurationMs(3_000))
        machine.play()
        machine.onTrackEnded(machine.generation, TrackId("a"))
        assertEquals(QueueIndex(1), machine.state.value.index)
    }


    @Test
    fun case9_2_aLongTrackAdvancesAtItsRealEnd() {
        val machine = machineOf(listOf("a", "b", "c"), length = DurationMs(540_000))
        machine.play()
        machine.onTrackEnded(machine.generation, TrackId("a"))
        assertEquals(QueueIndex(1), machine.state.value.index)
    }


    @Test
    fun case9_3_aDuplicateEndFromTheSameTrackIsSuppressed() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.play()
        val instance = machine.generation
        machine.onTrackEnded(instance, TrackId("a"))
        assertEquals(QueueIndex(1), machine.state.value.index)
        machine.onTrackEnded(instance, TrackId("a"))
        assertEquals(QueueIndex(1), machine.state.value.index)
    }


    @Test
    fun case9_4_aRealEndAfterASuppressedDuplicateAdvances() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.play()
        val instance = machine.generation
        machine.onTrackEnded(instance, TrackId("a"))
        machine.onTrackEnded(instance, TrackId("a"))
        assertEquals(QueueIndex(1), machine.state.value.index)
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(machine.generation, TrackId("b"), DurationMs(200_000))))
        machine.onTrackEnded(machine.generation, TrackId("b"))
        assertEquals(QueueIndex(2), machine.state.value.index)
    }


    @Test
    fun regression_aDuplicateEndCannotRestartAPausedRow() {
        // Repeat One keeps the row and its token across the end, so the duplicate
        // guard is the only thing standing between a late event and playback
        // starting again after the user paused.
        val machine = machineOf(listOf("a", "b", "c"))
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ONE)))
        machine.play()
        machine.onTrackEnded(machine.generation, TrackId("a"))
        assertTrue(machine.state.value.playing)
        machine.pause()
        assertFalse(machine.state.value.playing)
        machine.onTrackEnded(machine.generation, TrackId("a"))
        assertFalse("a duplicate end must not start the row again", machine.state.value.playing)
        assertEquals(0L, machine.position.value)
    }


    // ---- R10: shuffle permutes once ----

    @Test
    fun case10_1_shufflePermutesOnce() {
        val machine = shuffledMachine()
        assertEquals(4, machine.rowsInPlayOrder().size)
        assertEquals(4, machine.rowsInPlayOrder().toSet().size)
        assertEquals(machine.rowsInPlayOrder(), machine.state.value.order.rows)
    }


    @Test
    fun case10_2_theOrderDoesNotChangeAtHandOff() {
        val machine = shuffledMachine()
        assertEquals(machine.tracksInPlayOrder(), machine.engineQueue())
        assertEquals(machine.rowsInPlayOrder(), machine.state.value.order.rows)
    }


    @Test
    fun case10_3_theOrderIsStableAcrossTransitions() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.next()
        machine.next()
        assertEquals(order, machine.rowsInPlayOrder())
    }


    @Test
    fun regression_shuffleChangesTheOrderSoAFlagOnlyShuffleCannotPass() {
        // Twenty rows, so a permutation that happens to equal the identity is not a
        // plausible accident: setting the flag without permuting fails here.
        val ids = (0 until 20).map { "t" + it }
        val machine = machineOf(ids)
        machine.jumpTo(QueueIndex(5))
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        val order = machine.rowsInPlayOrder()
        assertEquals(20, order.size)
        assertEquals("every row appears exactly once", 20, order.toSet().size)
        assertTrue(
            "shuffle must change the play order, not only the flag",
            order != (0 until 20).map { QueueIndex(it) },
        )
        assertEquals("the row that was current stays current", QueueIndex(5), machine.currentRow())
    }


    // ---- R11: the queue sheet shows play order ----

    @Test
    fun case11_1_theSheetListsPlayOrder() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        assertEquals(order.map { machine.state.value.queue[it.value] }, machine.tracksInPlayOrder())
        assertEquals(order[1], machine.currentRow())
    }


    @Test
    fun case11_2_theMarkerFollowsPlayback() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.next()
        assertEquals(order.map { machine.state.value.queue[it.value] }, machine.tracksInPlayOrder())
        assertEquals(order[2], machine.currentRow())
    }


    @Test
    fun case11_3_theSheetFollowsAnInsertion() {
        val machine = shuffledMachine()
        val order = machine.rowsInPlayOrder()
        machine.jumpTo(order[1], QueueOrigin.App)
        machine.addTrack(track("e"))
        assertEquals(5, machine.tracksInPlayOrder().size)
        assertEquals(TrackId("e"), machine.tracksInPlayOrder()[2])
        assertEquals(order[1], machine.currentRow())
    }


    // ---- the result split: Ok(null) is only an empty queue, refusals are Failed ----

    @Test
    fun case2_5_nextOnAnEmptyQueueIsOkNull() {
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(emptySession())
        assertEquals(VenxResult.Ok<Track?>(null), machine.next())
        assertEquals(VenxResult.Ok<Track?>(null), machine.previous())
    }


    @Test
    fun case1_4_theGateRefusesEveryCommandButRestoreAndSet() {
        val machine = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.IO, code(machine.next()))
        assertEquals(ErrorCode.IO, code(machine.previous()))
        assertEquals(ErrorCode.IO, code(machine.jumpTo(QueueIndex(0))))
        assertEquals(ErrorCode.IO, code(machine.setShuffle(appUid, false, true)))
        machine.restore(emptySession())
        assertFalse(machine.restoring)
        assertEquals(VenxResult.Ok<Track?>(null), machine.next())
    }


    @Test
    fun case1_8_aSuccessfulSetOpensTheGate() {
        val machine = QueueMachine(appUid, Random(7))
        assertTrue(ok(machine.set(listOf(track("a"), track("b")), QueueIndex(0), QueueOrigin.App)))
        assertFalse(machine.restoring)
        assertTrue(ok(machine.next()))
    }


    @Test
    fun case1_9_anInvalidSetLeavesTheGateClosed() {
        val machine = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.set(emptyList(), QueueIndex(0), QueueOrigin.App)))
        assertTrue("an invalid set must not open the gate", machine.restoring)
        assertEquals(ErrorCode.IO, code(machine.next()))
    }


    @Test
    fun case1_10_aStaleEmptyRestoreAfterASetIsIgnored() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.restore(emptySession())
        assertEquals("the set already landed, so an empty restore must not overwrite it", 3, machine.state.value.queue.size)
        assertEquals(TrackId("a"), machine.state.value.current)
    }


    @Test
    fun case1_11_anEmptyRestoreThenASetLetsTheSetWin() {
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(emptySession())
        assertTrue(machine.state.value.queue.isEmpty())
        assertTrue(ok(machine.set(listOf(track("a"), track("b")), QueueIndex(1), QueueOrigin.App)))
        assertEquals(2, machine.state.value.queue.size)
        assertEquals(QueueIndex(1), machine.state.value.index)
    }


    @Test
    fun case4_10_anEmptySetIsRefusedAndIsNotAClear() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.set(emptyList(), QueueIndex(0), QueueOrigin.App)))
        assertEquals(3, machine.state.value.queue.size)
    }


    @Test
    fun case4_11_aStartRowOutsideTheQueueIsRefused() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.set(listOf(track("a")), QueueIndex(4), QueueOrigin.App)))
        assertEquals(3, machine.state.value.queue.size)
    }


    @Test
    fun case4_12_aJumpOutsideThePlayOrderIsRefusedAndKeepsTheRow() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.jumpTo(QueueIndex(7))))
        assertEquals(QueueIndex(0), machine.currentRow())
        assertEquals(3, machine.state.value.queue.size)
    }


    @Test
    fun case9_5_aLateEndForARowTheQueueHasLeftIsIgnored() {
        // A to B and back to A: a late ended event for the first A carries the
        // token minted then, which is no longer the current one.
        val machine = machineOf(listOf("a", "b"))
        machine.play()
        val firstToken = machine.generation
        machine.next()
        machine.jumpTo(QueueIndex(0))
        assertTrue("the return to A minted a new token", machine.generation != firstToken)
        machine.onTrackEnded(firstToken, TrackId("a"))
        assertEquals(QueueIndex(0), machine.currentRow())
        assertEquals(2, machine.state.value.queue.size)
    }


    // ---- the app's launch: load, then restore what came back ----

    /** The session a launch with nothing saved restores: empty, nothing playing. */
    private fun emptySession(): PlaybackSession = PlaybackSession(
        QueueState(
            queue = emptyList(),
            index = QueueIndex(0),
            order = PlaybackOrder(emptyList()),
            orderPosition = OrderPosition(0),
            shuffle = false,
            repeat = RepeatMode.OFF,
            playing = false,
            loading = false,
        ),
        PositionMs(0),
    )


    private fun storeOf(load: suspend () -> PlaybackSession?): QueueStore = object : QueueStore {
        override suspend fun save(session: PlaybackSession) = Unit
        override suspend fun load(): PlaybackSession? = load()
        override suspend fun clear() = Unit
    }


    @Test
    fun case1_5_aSavedSessionOpensTheGate() {
        // The app's launch: load, and apply what came back.
        val session = PlaybackSession(
            stateOf(listOf("a", "b").map(::TrackId), 1, listOf(0, 1), 1),
            PositionMs(1_000),
        )
        val machine = QueueMachine(appUid, Random(7))
        val saved = runBlocking { storeOf { session }.load() }
        assertTrue("the gate is still closed until the app applies something", machine.restoring)
        machine.restore(saved ?: emptySession())
        assertFalse(machine.restoring)
        assertEquals(2, machine.state.value.queue.size)
        assertEquals(1_000L, machine.position.value)
        assertFalse("a restore never starts playback", machine.state.value.playing)
    }


    @Test
    fun case1_6_nothingSavedIsSettledByTheAppRestoringEmpty() {
        // Nothing saved: the machine does not settle the gate on its own, the app
        // restores the empty session, and that is what opens the queue.
        val machine = QueueMachine(appUid, Random(7))
        val saved = runBlocking { storeOf { null }.load() }
        assertNull("nothing saved loads nothing", saved)
        assertTrue("the gate stays closed until the app settles it", machine.restoring)
        assertEquals(ErrorCode.IO, code(machine.next()))
        machine.restore(saved ?: emptySession())
        assertFalse(machine.restoring)
        assertTrue(machine.state.value.queue.isEmpty())
        assertNull(machine.state.value.current)
        assertEquals(VenxResult.Ok<Track?>(null), machine.next())
    }


    @Test
    fun case1_7_aFailedLoadLeavesTheChoiceToTheApp() {
        // A terminal load failure is the app's call: open empty and say the library
        // could not be read, or stay gated behind a retry. Never a silent empty.
        val machine = QueueMachine(appUid, Random(7))
        val failure = runBlocking { runCatching { storeOf { throw IllegalStateException("disk") }.load() } }
        assertTrue("the load failure reaches the app", failure.isFailure)
        assertTrue("a failed load must not settle the gate", machine.restoring)
        assertTrue(machine.state.value.queue.isEmpty())
        assertEquals(ErrorCode.IO, code(machine.next()))
        // The retry path: the app keeps the gate closed until the user retries.
        assertTrue(machine.restoring)
        // The explain-and-open path: the app restores empty and tells the user.
        machine.restore(emptySession())
        assertFalse(machine.restoring)
        assertEquals(VenxResult.Ok<Track?>(null), machine.next())
    }


    /**
     * Finds QueueMachine.kt without depending on where the runner starts. The
     * class's own code source is the anchor, so the walk works from a build
     * directory, the module directory or the repository root. If none of them
     * reach it the test fails and names every path it tried, because a silent
     * skip would hide a broken check.
     */
    private fun machineSource(): String {
        val relative = "core/playback/src/commonMain/kotlin/com/venx/player/playback/QueueMachine.kt"
        val local = "src/commonMain/kotlin/com/venx/player/playback/QueueMachine.kt"
        val anchors = mutableListOf<java.io.File>()
        System.getProperty("venxRoot")?.let { anchors.add(java.io.File(it)) }
        runCatching {
            java.io.File(QueueMachine::class.java.protectionDomain.codeSource.location.toURI())
        }.getOrNull()?.let { anchors.add(it) }
        anchors.add(java.io.File(System.getProperty("user.dir")))
        val tried = mutableListOf<String>()
        anchors.forEach { anchor ->
            var dir: java.io.File? = anchor.absoluteFile
            while (dir != null) {
                val fromRoot = java.io.File(dir, relative)
                tried.add(fromRoot.path)
                if (fromRoot.isFile) return fromRoot.readText()
                val fromModule = java.io.File(dir, local)
                tried.add(fromModule.path)
                if (fromModule.isFile) return fromModule.readText()
                dir = dir.parentFile
            }
        }
        throw AssertionError(
            "case 8.4 could not find QueueMachine.kt. Started from " +
                anchors.joinToString(", ") { it.path } +
                ", working directory " + System.getProperty("user.dir") +
                ", paths tried: " + tried.joinToString(", "),
        )
    }

    // ---- R12: removing a row, and the two C3 findings it closes ----

    @Test
    fun r12_removingARowBeforeTheCurrentOneKeepsTheSameTrackCurrent() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 2)
        assertTrue(ok(machine.remove(QueueIndex(0), QueueOrigin.App)))
        assertEquals(listOf("b", "c", "d").map(::TrackId), machine.state.value.queue)
        assertEquals("the row that was current is still current", TrackId("c"), machine.state.value.current)
        assertEquals("its row index moved down with it", 1, machine.state.value.index.value)
    }

    /**
     * The case the old R12 test was missing: a row removed above the playhead must not restart
     * the song.
     *
     * A reorder above the playhead already leaves the song alone (that is what `Move` promises),
     * and a delete above it used to do the opposite - mint a generation and reset the position -
     * for the same index shift. Two commands that disagree about whether an index change is a
     * reason to interrupt a song is a difference nobody could explain later.
     */
    @Test
    fun r12_removingARowAboveThePlayheadDoesNotRestartTheSong() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 2)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(45_000)))
        val generationBefore = machine.generation

        assertTrue(ok(machine.remove(QueueIndex(0), QueueOrigin.App)))

        assertEquals("the same row is still playing", TrackId("c"), machine.state.value.current)
        assertEquals("its index moved down with it", 1, machine.state.value.index.value)
        assertEquals("no generation was minted for a row that did not change", generationBefore, machine.generation)
        assertEquals("and the song did not restart", PositionMs(45_000), machine.position)
        assertTrue(machine.state.value.playing)
    }

    @Test
    fun r12_thePlayOrderNeverNamesARowThatIsGone() {
        // C3 finding 1: a recorded order outlived the queue it described. The order here
        // is rebuilt from the one in force, so it always covers exactly the rows that exist.
        val machine = machineOf(listOf("a", "b", "c", "d"))
        machine.setShuffle(appUid, false, true)
        val before = machine.state.value.order.rows.map { it.value }
        assertTrue(ok(machine.remove(QueueIndex(2), QueueOrigin.App)))

        val order = machine.state.value.order.rows.map { it.value }
        assertEquals("the order is a permutation of the rows that remain", machine.state.value.queue.indices.toList(), order.sorted())
        assertEquals("the removed row is not in the order", before.size - 1, order.size)
        assertTrue("no order row points outside the queue", order.all { it in machine.state.value.queue.indices })
    }

    @Test
    fun r12_removingTheCurrentRowMakesTheRowThatTakesItsPlaceCurrent() {
        // C3 finding 2 and D-13: the removed row is never left current, and playback
        // continues into the row that takes its place.
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 2)
        machine.play()
        val generationBefore = machine.generation
        assertTrue(ok(machine.remove(QueueIndex(2), QueueOrigin.App)))

        assertEquals(TrackId("d"), machine.state.value.current)
        assertEquals("the row that took its place is current", 2, machine.state.value.index.value)
        assertTrue("a fresh generation is minted so the new row is prepared", machine.generation > generationBefore)
        assertTrue("playback continues", machine.state.value.playing)
        assertEquals("the playhead starts the new row", PositionMs(0), machine.position)
    }

    @Test
    fun r12_removingTheLastRowOfTheQueueEmptiesItAndStopsPlayback() {
        val machine = machineOf(listOf("a"))
        machine.play()
        val result = machine.remove(QueueIndex(0), QueueOrigin.App)
        assertTrue("removing the only row is carried out", ok(result))
        assertEquals(null, (result as VenxResult.Ok).value)
        assertTrue(machine.state.value.queue.isEmpty())
        assertTrue("nothing is playing", !machine.state.value.playing)
        assertEquals(PositionMs(0), machine.position)
    }

    @Test
    fun r12_removingARowAfterTheCurrentOneChangesNothingAboutTheCurrentRow() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        val generationBefore = machine.generation
        assertTrue(ok(machine.remove(QueueIndex(2), QueueOrigin.App)))
        assertEquals(TrackId("a"), machine.state.value.current)
        assertEquals("no new generation: the current row did not change", generationBefore, machine.generation)
    }

    @Test
    fun r12_removeRefusesARowOutsideTheQueueAndWhileRestoring() {
        val machine = machineOf(listOf("a", "b"))
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.remove(QueueIndex(9), QueueOrigin.App)))
        assertEquals(2, machine.state.value.queue.size)

        val restoring = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.IO, code(restoring.remove(QueueIndex(0), QueueOrigin.App)))
    }

    // ---- R13: clearing the queue ----

    @Test
    fun r13_clearEmptiesTheQueueAndKeepsShuffleAndRepeat() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        machine.play()
        assertTrue(ok(machine.setRepeat(appUid, false, RepeatMode.ALL)))
        assertTrue(ok(machine.setShuffle(appUid, false, true)))

        assertTrue(ok(machine.clear(QueueOrigin.App)))

        assertTrue("the queue is empty", machine.state.value.queue.isEmpty())
        assertTrue("the order is empty too", machine.state.value.order.rows.isEmpty())
        assertTrue("nothing is playing", !machine.state.value.playing)
        assertEquals(PositionMs(0), machine.position)
        assertEquals("repeat is a mode, not queue contents", RepeatMode.ALL, machine.state.value.repeat)
        assertTrue("shuffle is a mode, not queue contents", machine.state.value.shuffle)
    }

    @Test
    fun r13_clearRefusesWhileRestoring() {
        val restoring = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.IO, code(restoring.clear(QueueOrigin.App)))
    }
    // ---- R11: reorder ----

    @Test
    fun r11_movingARowKeepsTheSongPlayingAndDoesNotRestartIt() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 1)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(42_000)))
        val generationBefore = machine.generation

        // Row 1 ("b", the one playing) moves to the end.
        assertTrue(ok(machine.move(QueueIndex(1), QueueIndex(3), appUid, false)))

        val state = machine.state.value
        assertEquals("the playing track is still the playing track", TrackId("b"), state.current)
        assertEquals("its row moved with it", QueueIndex(3), state.index)
        assertTrue("and it is still playing", state.playing)
        assertEquals("a reorder does not restart the song", PositionMs(42_000), machine.position)
        assertEquals(
            "no new generation, so a late ended event still belongs to this row",
            generationBefore,
            machine.generation,
        )
        assertEquals(listOf("a", "c", "d", "b").map(::TrackId), state.queue)
    }

    @Test
    fun r11_withShuffleOffTheOrderIsTheList() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 0)

        assertTrue(ok(machine.move(QueueIndex(0), QueueIndex(2), appUid, false)))

        val state = machine.state.value
        assertEquals(listOf("b", "c", "a", "d").map(::TrackId), state.queue)
        assertEquals(
            "the play order is the queue, not a permutation left over from before the move",
            listOf(0, 1, 2, 3).map(::QueueIndex),
            state.order.rows,
        )
        assertEquals(QueueIndex(2), state.index)
        assertEquals(OrderPosition(2), state.orderPosition)
    }

    @Test
    fun r11_withShuffleOnTheShuffleIsPreservedAndNotReRolled() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 0)
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        val before = machine.state.value
        val playing = before.current!!

        // Move the first row to the end: every row it crossed shifts down by one.
        assertTrue(ok(machine.move(QueueIndex(0), QueueIndex(3), appUid, false)))

        val after = machine.state.value
        assertEquals("the shuffle still holds every row exactly once", 4, after.order.rows.toSet().size)
        assertEquals(4, after.order.rows.size)
        assertEquals("the same song is playing", playing, after.current)
        assertEquals(
            "its slot in the shuffled order is where it was, so the shuffle did not change",
            before.orderPosition,
            after.orderPosition,
        )
        assertEquals(
            "the row it names is the row it now is",
            QueueIndex(3),
            after.order.rowAt(after.orderPosition),
        )
    }

    @Test
    fun r11_movingARowOntoItselfChangesNothing() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 1)
        val before = machine.state.value
        assertTrue(ok(machine.move(QueueIndex(1), QueueIndex(1), appUid, false)))
        assertEquals(before, machine.state.value)
    }

    @Test
    fun r11_aRowOutsideTheQueueIsRefusedAndNothingMoves() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        val before = machine.state.value
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.move(QueueIndex(0), QueueIndex(9), appUid, false)))
        // There is no negative case to test: QueueIndex refuses to be built below zero, so a row
        // that does not exist cannot even be named at this call site.
        assertEquals(before, machine.state.value)
    }

    @Test
    fun r11_reorderIsAppOnly() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        assertEquals(ErrorCode.PERMISSION, code(machine.move(QueueIndex(0), QueueIndex(2), foreignUid, false)))
        assertTrue(ok(machine.move(QueueIndex(0), QueueIndex(2), foreignUid, true)))
    }

    @Test
    fun r11_reorderRefusesWhileRestoring() {
        val restoring = QueueMachine(appUid, Random(7))
        assertEquals(ErrorCode.IO, code(restoring.move(QueueIndex(0), QueueIndex(1), appUid, false)))
    }
    // ---- R6, the other half: add to queue ----

    @Test
    fun r6_appendPutsTheRowAtTheEndAndLeavesThePlayheadAlone() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(30_000)))
        val generationBefore = machine.generation

        machine.append(track("d"), QueueOrigin.App)

        val state = machine.state.value
        assertEquals(listOf("a", "b", "c", "d").map(::TrackId), state.queue)
        assertEquals("the current row did not move", QueueIndex(0), state.index)
        assertEquals("and nothing restarted", PositionMs(30_000), machine.position)
        assertTrue(state.playing)
        assertEquals("no new generation for a row nobody is playing", generationBefore, machine.generation)
        assertEquals(listOf(0, 1, 2, 3).map(::QueueIndex), state.order.rows)
    }

    @Test
    fun r6_appendWithShuffleOnGoesLastInTheOrderToo() {
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        val before = machine.state.value

        machine.append(track("d"), QueueOrigin.App)

        val after = machine.state.value
        assertEquals(4, after.queue.size)
        assertEquals("the new row is last in the play order, not next after the playhead",
            QueueIndex(3), after.order.rows.last())
        assertEquals("the current row is unchanged", before.current, after.current)
        assertEquals("and its slot did not move", before.orderPosition, after.orderPosition)
    }

    @Test
    fun r6_appendOntoAnEmptyQueueLeavesNothingPlaying() {
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(emptySession())
        machine.append(track("a"), QueueOrigin.App)

        val state = machine.state.value
        assertEquals(listOf(TrackId("a")), state.queue)
        assertFalse("adding a row is not pressing play", state.playing)
        assertEquals(QueueIndex(0), state.index)
    }
    // ---- the undo of a remove ----

    @Test
    fun undoPutsTheRowBackExactlyWhereItWas() {
        // The row removed is after the one playing, so the remove itself leaves the playhead and
        // the position alone: this test is about the undo, not about what a remove does to a song.
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 0)
        machine.play()
        machine.onEngineEvent(EngineEvent.Position(PositionMs(20_000)))
        val before = machine.state.value

        assertTrue(ok(machine.remove(QueueIndex(2), QueueOrigin.App)))
        assertTrue("the row that left is remembered", machine.state.value.lastRemoved != null)
        assertTrue(ok(machine.undoRemove()))

        val after = machine.state.value
        assertEquals("the queue is what it was", before.queue, after.queue)
        assertEquals("the play order is what it was", before.order.rows, after.order.rows)
        assertEquals("the same row is current", before.index, after.index)
        assertEquals("and nothing restarted", PositionMs(20_000), machine.position)
        assertNull("the undo is spent once it is used", after.lastRemoved)
    }

    @Test
    fun undoSaysNoWhenThereIsNothingToUndo() {
        val machine = machineOf(listOf("a", "b"), firstRow = 0)
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.undoRemove()))
    }

    @Test
    fun theUndoOutlivesTheScreenThatDidTheRemove() {
        // The state carries the undo, so a queue screen that is closed and reopened still has a
        // row to put back - the snackbar is not the only thing standing between him and the row.
        val machine = machineOf(listOf("a", "b", "c"), firstRow = 0)
        assertTrue(ok(machine.remove(QueueIndex(1), QueueOrigin.App)))
        val remembered = machine.state.value.lastRemoved
        assertTrue("the removal is in the state, not in a screen", remembered != null)
        assertEquals(TrackId("b"), remembered!!.track)
        assertEquals(QueueIndex(1), remembered.index)
    }

    @Test
    fun undoPutsTheRowBackIntoTheShuffledOrderAtItsOwnSlot() {
        val machine = machineOf(listOf("a", "b", "c", "d"), firstRow = 0)
        assertTrue(ok(machine.setShuffle(appUid, false, true)))
        val orderBefore = machine.state.value.order.rows
        val currentBefore = machine.state.value.current

        assertTrue(ok(machine.remove(QueueIndex(2), QueueOrigin.App)))
        assertTrue(ok(machine.undoRemove()))

        val after = machine.state.value
        assertEquals("the permutation is the one it was", orderBefore, after.order.rows)
        assertEquals("and the same song is playing", currentBefore, after.current)
    }

    @Test
    fun clearingTheQueueSpendsTheUndo() {
        val machine = machineOf(listOf("a", "b"), firstRow = 0)
        assertTrue(ok(machine.remove(QueueIndex(0), QueueOrigin.App)))
        assertTrue(ok(machine.clear(QueueOrigin.App)))
        assertNull("an empty queue has nothing to put back", machine.state.value.lastRemoved)
        assertEquals(ErrorCode.INVALID_ARGUMENT, code(machine.undoRemove()))
    }
}
