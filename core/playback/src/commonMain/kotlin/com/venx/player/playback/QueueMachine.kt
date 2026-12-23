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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random


/**
 * The queue state machine (P1-C5).
 *
 * It owns play order and every transition: next, previous, track end, wrapping
 * and restore. The engine is handed a queue that is already in play order and
 * its own shuffle stays off, so there is one owner of the order and not two.
 *
 * The rules and the numbered cases are docs/venx2/P1_QUEUE_STATE_MACHINE.md;
 * the case numbers in the comments below are that document's cases.
 */
class QueueMachine(
    saved: QueueState? = null,
    savedPosition: PositionMs = PositionMs(0),
    private val appUid: Int = 0,
    private val random: Random = Random.Default,
) : Queue {


    private var stateValue: QueueState =
        if (saved == null) emptyState() else saved.copy(playing = false)
    private var positionValue: PositionMs = if (saved == null) PositionMs(0) else savedPosition
    private var durationValue: DurationMs = DurationMs(0)
    private var generationValue: Long = 0
    private var endedGeneration: Long = -1
    private var endedTrack: TrackId? = null
    private var rejectionValue: Int = 0
    private var speedValue: PlaybackRate = PlaybackRate(1f)
    private val currentFlow = MutableStateFlow(stateValue.current)


    /** INV-1: the single queue owner reports its current row. */
    override val current: StateFlow<TrackId?> get() = currentFlow


    /** Everything that is true about the queue now. */
    val state: QueueState get() = stateValue


    /** The playhead. The model has the type; the state value does not hold one. */
    val position: PositionMs get() = positionValue


    val speed: PlaybackRate get() = speedValue


    /** Commands refused for want of permission. R4 counts every rejection. */
    val rejections: Int get() = rejectionValue


    /** The playback instance the engine is playing. R9 keys duplicate ends on it. */
    val generation: Long get() = generationValue


    val repeat: RepeatMode get() = stateValue.repeat


    val shuffle: Boolean get() = stateValue.shuffle


    /**
     * The engine has loaded a row: the machine learns its length (R2 needs the
     * end of the track) and starts a new playback instance (R9).
     */
    fun onTrackLoaded(duration: DurationMs) {
        durationValue = duration
        generationValue += 1
        endedTrack = null
    }


    /** The engine reporting progress. */
    fun onPositionChanged(position: PositionMs) {
        positionValue = clampToTrack(position)
    }


    /**
     * R1 and 1.2: playback starts here and nowhere else. A restored machine is
     * paused, so nothing plays until this is called.
     *
     * R4: any connected controller may play.
     */
    fun play(uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        if (isAtEnd()) positionValue = PositionMs(0)
        stateValue = stateValue.copy(playing = true)
        currentFlow.value = stateValue.current
    }


    /** R4: any connected controller may pause. */
    fun pause(uid: Int = -1, isMediaNotification: Boolean = false) {
        stateValue = stateValue.copy(playing = false)
        currentFlow.value = stateValue.current
    }


    /** R4: any connected controller may seek. */
    fun seek(to: PositionMs, uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        positionValue = clampToTrack(to)
    }


    /**
     * R2 with repeat off: on the last row the machine pauses at the end of that
     * track and keeps the end position, so the button shows Play and pressing it
     * restarts the same track.
     *
     * R5: with any other repeat mode the machine decides the wrapping.
     */
    fun next(uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        if (atEndOfOrder()) {
            if (stateValue.repeat == RepeatMode.OFF) {
                positionValue = durationValue
                stateValue = stateValue.copy(playing = false)
                currentFlow.value = stateValue.current
                return
            }
            moveTo(0)
            return
        }
        moveTo(stateValue.orderPosition.value + 1)
    }


    /**
     * R3: more than three seconds played restarts the current row; at exactly
     * three seconds or less it plays the previous row. On the first row it always
     * restarts that row and never wraps, whatever the repeat mode. With shuffle
     * on it walks the shuffle order backwards.
     */
    fun previous(uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        val atFirstRow = stateValue.orderPosition.value == 0
        if (atFirstRow || positionValue.value > PREVIOUS_RESTART_THRESHOLD.value) {
            positionValue = PositionMs(0)
            return
        }
        moveTo(stateValue.orderPosition.value - 1)
    }


    /**
     * R9: a real end advances, whatever the track length. Only a duplicate end
     * reported by the same playback of the same track is dropped.
     */
    override fun onTrackEnded(generation: Long, trackId: TrackId) {
        if (generation == endedGeneration && trackId == endedTrack) return
        endedGeneration = generation
        endedTrack = trackId
        if (stateValue.queue.isEmpty()) return
        if (stateValue.repeat == RepeatMode.ONE) {
            positionValue = PositionMs(0)
            stateValue = stateValue.copy(playing = true)
            currentFlow.value = stateValue.current
            return
        }
        if (atEndOfOrder()) {
            if (stateValue.repeat == RepeatMode.ALL) {
                moveTo(0)
            } else {
                positionValue = durationValue
                stateValue = stateValue.copy(playing = false)
                currentFlow.value = stateValue.current
            }
            return
        }
        moveTo(stateValue.orderPosition.value + 1)
    }


    /**
     * R10: shuffle permutes once. Turning it on builds one order, and the order
     * handed to the engine is that same order, so nothing permutes it twice.
     *
     * R4 with 4.9: shuffle is app-only.
     */
    fun setShuffle(uid: Int, isMediaNotification: Boolean, on: Boolean): Boolean {
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) return false
        if (on == stateValue.shuffle) return true
        val order = if (on) {
            PlaybackOrder(identityRows().shuffled(random))
        } else {
            PlaybackOrder(identityRows())
        }
        val slot = order.positionOf(stateValue.index) ?: OrderPosition(0)
        stateValue = stateValue.copy(order = order, orderPosition = slot, shuffle = on)
        currentFlow.value = stateValue.current
        return true
    }


    /** R7 with 4.9: repeat has three states everywhere and is app-only. */
    fun setRepeat(uid: Int, isMediaNotification: Boolean, mode: RepeatMode): Boolean {
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) return false
        stateValue = stateValue.copy(repeat = mode)
        return true
    }


    /** R4 with 4.9: speed is app-only. */
    fun setSpeed(uid: Int, isMediaNotification: Boolean, rate: PlaybackRate): Boolean {
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) return false
        speedValue = rate
        return true
    }


    /**
     * R4: the decision uses the caller UID and the platform's media-notification
     * flag, never a package name, and it is made when the command is invoked.
     */
    private fun maySetAppOnlyCommand(uid: Int, isMediaNotification: Boolean): Boolean {
        if (uid == appUid || isMediaNotification) return true
        rejectionValue += 1
        return false
    }


    /** R6: while shuffle is on a new row goes immediately after the current one. */
    fun addTrack(track: TrackId) {
        val row = QueueIndex(stateValue.queue.size)
        val order = if (stateValue.shuffle) {
            val rows = stateValue.order.rows.toMutableList()
            rows.add(stateValue.orderPosition.value + 1, row)
            PlaybackOrder(rows)
        } else {
            PlaybackOrder(stateValue.order.rows + row)
        }
        stateValue = stateValue.copy(queue = stateValue.queue + track, order = order)
        currentFlow.value = stateValue.current
    }


    /** R8: how many rows are ahead of the current one in play order. */
    fun rowsAhead(): Int = stateValue.order.rows.size - stateValue.orderPosition.value - 1


    /** R8: the trigger reads the one named threshold and nothing else. */
    fun needsTopUp(): Boolean = rowsAhead() <= TOP_UP_THRESHOLD


    /** R11: the queue sheet shows play order, not the backing array's order. */
    fun rowsInPlayOrder(): List<QueueIndex> = stateValue.order.rows


    /** R11: the row the sheet marks as current. */
    fun currentRow(): QueueIndex? = stateValue.order.rowAt(stateValue.orderPosition)


    /** R11: the sheet's rows, as tracks, in play order. */
    fun tracksInPlayOrder(): List<TrackId> = stateValue.order.rows.map { stateValue.queue[it.value] }


    /** R5: what the engine is given, already in play order, with its shuffle off. */
    fun engineQueue(): List<TrackId> = tracksInPlayOrder()


    private fun moveTo(slot: Int) {
        val row = stateValue.order.rowAt(OrderPosition(slot)) ?: return
        positionValue = PositionMs(0)
        stateValue = stateValue.copy(index = row, orderPosition = OrderPosition(slot))
        currentFlow.value = stateValue.current
    }


    private fun atEndOfOrder(): Boolean =
        stateValue.orderPosition.value >= stateValue.order.rows.lastIndex


    private fun isAtEnd(): Boolean =
        durationValue.value > 0L && positionValue.value >= durationValue.value


    private fun identityRows(): List<QueueIndex> = stateValue.queue.indices.map { QueueIndex(it) }


    private fun clampToTrack(position: PositionMs): PositionMs {
        val limit = durationValue.value
        if (limit <= 0L) return if (position.value < 0L) PositionMs(0) else position
        return when {
            position.value < 0L -> PositionMs(0)
            position.value > limit -> PositionMs(limit)
            else -> position
        }
    }


    companion object {


        /** R8: the top-up threshold, defined here and nowhere else. */
        const val TOP_UP_THRESHOLD: Int = 5


        /** R3: more than this much of the track played and Previous restarts it. */
        val PREVIOUS_RESTART_THRESHOLD: PositionMs = PositionMs(3000)


        /** R1: with no saved session the library opens with nothing loaded. */
        private fun emptyState(): QueueState = QueueState(
            queue = emptyList(),
            index = QueueIndex(0),
            order = PlaybackOrder(emptyList()),
            orderPosition = OrderPosition(0),
            shuffle = false,
            repeat = RepeatMode.OFF,
            playing = false,
            loading = false,
        )
    }
}
