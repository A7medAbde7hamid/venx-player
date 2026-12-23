package com.venx.player.playback


import com.venx.player.model.DurationMs
import com.venx.player.model.OrderPosition
import com.venx.player.model.PlaybackOrder
import com.venx.player.model.PlaybackRate
import com.venx.player.model.PositionMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.QueueState
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random


/** Who asked for a queue change. FINAL_ARCHITECTURE.md 5.2 passes this with set and jumpTo. */
enum class QueueOrigin { APP, MEDIA_NOTIFICATION, CONTROLLER, RESTORE }


/** What the engine hands back. FINAL_ARCHITECTURE.md 5.2: prepared, ended, failed, position. */
sealed interface EngineEvent {
    data class Prepared(val prepared: com.venx.player.playback.Prepared) : EngineEvent
    data class Ended(val generation: Long, val trackId: TrackId) : EngineEvent
    data class Failed(val trackId: TrackId, val code: String) : EngineEvent
    data class Position(val position: PositionMs) : EngineEvent
}


/** The engine's answer to prepare(). It carries the length, which R2 needs. */
data class Prepared(val track: TrackId, val duration: DurationMs)


/** Why a transition happened. Named so a test can say which rule moved the queue. */
enum class QueueTransitionReason { SET, PLAY, PAUSE, SEEK, NEXT, PREVIOUS, JUMP, ENDED, SHUFFLE, REPEAT, SPEED, INSERT }


/** One decided change to the queue: the state after it, and the playhead with it. */
data class QueueTransition(
    val reason: QueueTransitionReason,
    val state: QueueState,
    val position: PositionMs,
)


/**
 * The single writer. FINAL_ARCHITECTURE.md 5.2 keeps it internal to
 * core:playback so no other module can obtain a second writer.
 */
internal interface QueueWriter {
    fun apply(transition: QueueTransition): QueueState
}


/**
 * The queue state machine (P1-C5).
 *
 * It owns play order and every transition: next, previous, track end, wrapping
 * and insert. The engine is handed a queue that is already in play order and
 * its own shuffle stays off, so there is one owner of the order and not two.
 *
 * The rules and the numbered cases are docs/venx2/P1_QUEUE_STATE_MACHINE.md;
 * the case numbers in the comments below are that document's cases.
 */
class QueueMachine(
    private val appUid: Int = 0,
    private val random: Random = Random.Default,
) : Queue {


    private var stateValue: QueueState = emptyState()
    private var positionValue: PositionMs = PositionMs(0)
    private var durationValue: DurationMs = DurationMs(0)
    private var generationValue: Long = 0
    private var endedGeneration: Long = -1
    private var endedTrack: TrackId? = null
    private var rejectionValue: Int = 0
    private var speedValue: PlaybackRate = PlaybackRate(1f)
    private var reasonValue: QueueTransitionReason? = null
    private val currentFlow = MutableStateFlow<TrackId?>(null)


    /**
     * R1 restore is deliberately not implemented yet.
     *
     * Restoring needs the shared type PlaybackSession(state: QueueState,
     * position: PositionMs), which is landing in core:model and is not in
     * aa216d4. Until it is, there is no restore entry point here: a local
     * (QueueState, PositionMs) pair would be a copy of a shared type, which is
     * exactly what the model exists to prevent. Cases 1.1, 1.2, 1.3 and 2.3 are
     * therefore not covered by QueueMachineTest yet.
     */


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


    /** The last transition the machine decided, for tests and diagnostics. */
    val lastReason: QueueTransitionReason? get() = reasonValue


    /** R1's snapshot, once restore can be built: what the persister writes. */
    suspend fun snapshot(): QueueState = stateValue


    /** FINAL_ARCHITECTURE.md 5.2: load a queue and start at a row. */
    fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin): Track? {
        if (tracks.isEmpty() || startAt.value !in tracks.indices) return null
        val rows = tracks.indices.map { QueueIndex(it) }
        val state = QueueState(
            queue = tracks.map { it.id },
            index = startAt,
            order = PlaybackOrder(rows),
            orderPosition = OrderPosition(startAt.value),
            shuffle = false,
            repeat = stateValue.repeat,
            playing = false,
            loading = false,
        )
        durationValue = tracks[startAt.value].duration
        writer.apply(QueueTransition(QueueTransitionReason.SET, state, PositionMs(0)))
        return state.current
    }


    /** FINAL_ARCHITECTURE.md 5.2: move to a row of the queue. */
    fun jumpTo(row: QueueIndex, origin: QueueOrigin): Track? {
        val slot = stateValue.order.positionOf(row) ?: return null
        moveTo(slot.value, QueueTransitionReason.JUMP)
        return stateValue.current
    }


    /** What the engine reports: prepared, ended, failed, position. */
    fun onEngineEvent(event: EngineEvent) {
        when (event) {
            is EngineEvent.Prepared -> {
                durationValue = event.prepared.duration
                generationValue += 1
                endedTrack = null
            }
            is EngineEvent.Ended -> onTrackEnded(event.generation, event.trackId)
            is EngineEvent.Failed -> Unit
            is EngineEvent.Position -> positionValue = clampToTrack(event.position)
        }
    }


    /**
     * R1 and 1.2: playback starts here and nowhere else.
     *
     * R4: any connected controller may play.
     */
    fun play(uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        if (isAtEnd()) positionValue = PositionMs(0)
        writer.apply(QueueTransition(QueueTransitionReason.PLAY, stateValue.copy(playing = true), positionValue))
    }


    /** R4: any connected controller may pause. */
    fun pause(uid: Int = -1, isMediaNotification: Boolean = false) {
        writer.apply(QueueTransition(QueueTransitionReason.PAUSE, stateValue.copy(playing = false), positionValue))
    }


    /** R4: any connected controller may seek. Typed, never a bare number. */
    fun seekTo(at: PositionMs, uid: Int = -1, isMediaNotification: Boolean = false) {
        if (stateValue.queue.isEmpty()) return
        writer.apply(QueueTransition(QueueTransitionReason.SEEK, stateValue, clampToTrack(at)))
    }


    /**
     * R2 with repeat off: on the last row the machine pauses at the end of that
     * track and keeps the end position, so the button shows Play and pressing it
     * restarts the same track.
     *
     * R5: with any other repeat mode the machine decides the wrapping.
     */
    fun next(origin: QueueOrigin = QueueOrigin.APP): Track? {
        if (stateValue.queue.isEmpty()) return null
        if (atEndOfOrder()) {
            if (stateValue.repeat == RepeatMode.OFF) {
                writer.apply(
                    QueueTransition(
                        QueueTransitionReason.NEXT,
                        stateValue.copy(playing = false),
                        durationValue,
                    ),
                )
                return stateValue.current
            }
            moveTo(0, QueueTransitionReason.NEXT)
            return stateValue.current
        }
        moveTo(stateValue.orderPosition.value + 1, QueueTransitionReason.NEXT)
        return stateValue.current
    }


    /**
     * R3: more than three seconds played restarts the current row; at exactly
     * three seconds or less it plays the previous row. On the first row it always
     * restarts that row and never wraps, whatever the repeat mode. With shuffle
     * on it walks the shuffle order backwards.
     */
    fun previous(origin: QueueOrigin = QueueOrigin.APP): Track? {
        if (stateValue.queue.isEmpty()) return null
        val atFirstRow = stateValue.orderPosition.value == 0
        if (atFirstRow || positionValue.value > PREVIOUS_RESTART_THRESHOLD.value) {
            writer.apply(QueueTransition(QueueTransitionReason.PREVIOUS, stateValue, PositionMs(0)))
            return stateValue.current
        }
        moveTo(stateValue.orderPosition.value - 1, QueueTransitionReason.PREVIOUS)
        return stateValue.current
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
            writer.apply(
                QueueTransition(
                    QueueTransitionReason.ENDED,
                    stateValue.copy(playing = true),
                    PositionMs(0),
                ),
            )
            return
        }
        if (atEndOfOrder()) {
            if (stateValue.repeat == RepeatMode.ALL) {
                moveTo(0, QueueTransitionReason.ENDED)
            } else {
                writer.apply(
                    QueueTransition(
                        QueueTransitionReason.ENDED,
                        stateValue.copy(playing = false),
                        durationValue,
                    ),
                )
            }
            return
        }
        moveTo(stateValue.orderPosition.value + 1, QueueTransitionReason.ENDED)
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
        writer.apply(
            QueueTransition(
                QueueTransitionReason.SHUFFLE,
                stateValue.copy(order = order, orderPosition = slot, shuffle = on),
                positionValue,
            ),
        )
        return true
    }


    /** R7 with 4.9: repeat has three states everywhere and is app-only. */
    fun setRepeat(uid: Int, isMediaNotification: Boolean, mode: RepeatMode): Boolean {
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) return false
        writer.apply(QueueTransition(QueueTransitionReason.REPEAT, stateValue.copy(repeat = mode), positionValue))
        return true
    }


    /** R4 with 4.9: speed is app-only. */
    fun setSpeed(uid: Int, isMediaNotification: Boolean, rate: PlaybackRate): Boolean {
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) return false
        speedValue = rate
        writer.apply(QueueTransition(QueueTransitionReason.SPEED, stateValue, positionValue))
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
        writer.apply(
            QueueTransition(
                QueueTransitionReason.INSERT,
                stateValue.copy(queue = stateValue.queue + track, order = order),
                positionValue,
            ),
        )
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


    /** The single point where queue state changes, so there is one writer. */
    private val writer: QueueWriter = object : QueueWriter {
        override fun apply(transition: QueueTransition): QueueState = commit(transition)
    }


    private fun commit(transition: QueueTransition): QueueState {
        stateValue = transition.state
        positionValue = transition.position
        reasonValue = transition.reason
        currentFlow.value = stateValue.current
        return stateValue
    }


    private fun moveTo(slot: Int, reason: QueueTransitionReason) {
        val row = stateValue.order.rowAt(OrderPosition(slot)) ?: return
        writer.apply(
            QueueTransition(
                reason,
                stateValue.copy(index = row, orderPosition = OrderPosition(slot)),
                PositionMs(0),
            ),
        )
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
