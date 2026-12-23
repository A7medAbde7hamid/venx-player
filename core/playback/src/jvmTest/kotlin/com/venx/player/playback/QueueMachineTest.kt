package com.venx.player.playback


import com.venx.player.model.DurationMs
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


    private fun shuffledMachine(ids: List<String> = listOf("a", "b", "c", "d")): QueueMachine {
        val machine = machineOf(ids)
        assertTrue(machine.setShuffle(appUid, false, true))
        return machine
    }


    // ---- R1: queue state and restore ----

    @Test
    fun case1_1_aSavedSessionRestoresInFull() {
        val saved = PlaybackSession(
            stateOf(listOf("a", "b", "c", "d"), 2, listOf(2, 0, 3, 1), 0, RepeatMode.ALL, true, true),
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
            stateOf(listOf("a", "b", "c", "d"), 2, listOf(2, 0, 3, 1), 0, RepeatMode.ALL, true),
            PositionMs(72_000),
        )
        val machine = QueueMachine(appUid, Random(7))
        machine.restore(saved)
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(TrackId("c"), DurationMs(200_000))))
        assertFalse(machine.state.value.playing)
        assertEquals(72_000L, machine.position.value)
        machine.play()
        assertTrue(machine.state.value.playing)
        assertEquals("play continues from the restored position", 72_000L, machine.position.value)
    }


    @Test
    fun case1_3_noSavedSessionOpensWithNothingLoaded() {
        val machine = QueueMachine(appUid, Random(7))
        assertTrue(machine.state.value.queue.isEmpty())
        assertNull(machine.state.value.current)
        assertEquals(0L, machine.position.value)
        assertFalse(machine.state.value.playing)
        machine.play()
        assertFalse(machine.state.value.playing)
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
        restored.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(TrackId("c"), DurationMs(200_000))))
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
            assertTrue(machine.setRepeat(appUid, false, mode))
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
        assertFalse(machine.setShuffle(foreignUid, false, true))
        assertFalse(machine.shuffle)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_3_aForeignCallerIsRefusedSpeedAndCounted() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertFalse(machine.setSpeed(foreignUid, false, PlaybackRate(1.5f)))
        assertEquals(1f, machine.speed.value, 0f)
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_4_theAppProcessMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf("a", "b", "c"))
        assertTrue(machine.setShuffle(appUid, false, true))
        assertTrue(machine.setSpeed(appUid, false, PlaybackRate(1.5f)))
        assertTrue(machine.shuffle)
        assertEquals(1.5f, machine.speed.value, 0f)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_5_theMediaNotificationMaySetShuffleAndSpeed() {
        val machine = machineOf(listOf("a", "b", "c"))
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
        val machine = machineOf(listOf("a", "b", "c"))
        assertFalse(machine.setShuffle(foreignUid, false, true))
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
        assertFalse(machine.setShuffle(foreignUid, false, true))
        assertEquals(1, machine.rejections)
    }


    @Test
    fun case4_8_aPermittedCallerIsNotRefusedBecauseOfHowItConnected() {
        val machine = machineOf(listOf("a", "b", "c"))
        machine.play(QueueOrigin.Controller)
        assertTrue(machine.setShuffle(foreignUid, true, true))
        assertTrue(machine.shuffle)
        assertEquals(0, machine.rejections)
    }


    @Test
    fun case4_9_repeatIsAppOnly() {
        val machine = machineOf(listOf("a", "b", "c"))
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
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ALL))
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
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.OFF))
        assertEquals(RepeatMode.OFF, machine.repeat)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ALL))
        assertEquals(RepeatMode.ALL, machine.repeat)
        assertTrue(machine.setRepeat(appUid, false, RepeatMode.ONE))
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
            stateOf(listOf("a", "b", "c"), 1, listOf(0, 1, 2), 1, RepeatMode.ONE),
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
        machine.onEngineEvent(EngineEvent.Prepared(Prepared.Ready(TrackId("b"), DurationMs(200_000))))
        machine.onTrackEnded(machine.generation, TrackId("b"))
        assertEquals(QueueIndex(2), machine.state.value.index)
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
}
