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
import com.venx.player.model.RemovedRow
import com.venx.player.model.RepeatMode
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.model.VenxResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random


/**
 * The queue state machine (P1-C5).
 *
 * It owns play order and every transition: next, previous, track end, wrapping,
 * insert and restore. The engine is handed a queue that is already in play order
 * and its own shuffle stays off, so there is one owner of the order and not two.
 *
 * Every change enters as a QueueTransition describing its cause. The reducer
 * below decides the resulting state and returns it, and it is the only place
 * queue state changes, which is the structural half of the single-writer rule.
 *
 * Commands answer with VenxResult: Ok(track) means carried out, Ok(null) only
 * means the queue has no current row after a next or previous on an empty queue,
 * and Failed means the command was not carried out at all.
 *
 * The rules and the numbered cases are docs/venx2/P1_QUEUE_STATE_MACHINE.md; the
 * case numbers in the comments are that document's cases.
 */
class QueueMachine(
    private val appUid: Int = 0,
    private val random: Random = Random.Default,
) : Queue {


    private var stateValue: QueueState = emptyState()
    private var rowTracks: List<Track> = emptyList()

    /**
     * The Track behind the row the state says was removed last.
     *
     * The state carries the row's id and where it was; the track itself is here because the state
     * is the model's value type and holds ids, and an undo needs the thing that was removed.
     */
    private var lastRemovedTrack: Track? = null
    private var positionValue: PositionMs = PositionMs(0)
    private var durationValue: DurationMs = DurationMs(0)
    private var mintedValue: Long = 0
    private var currentGenerationValue: Long = 0
    private var endedGeneration: Long = -1
    private var endedTrack: TrackId? = null
    private var rejectionValue: Int = 0
    private var speedValue: PlaybackRate = PlaybackRate(1f)
    private var gateOpenValue: Boolean = false
    private var settledBySetValue: Boolean = false
    private var lastValue: QueueTransition? = null
    private val stateFlow = MutableStateFlow(stateValue)


    /** INV-1 and 5.2: the whole of what a consumer may see. */
    override val state: StateFlow<QueueState> get() = stateFlow


    /** The playhead. The model has the type; QueueState deliberately does not hold one. */
    val position: PositionMs get() = positionValue


    val speed: PlaybackRate get() = speedValue


    /** Commands refused for want of permission. R4 counts every rejection. */
    val rejections: Int get() = rejectionValue


    /**
     * The generation of the row that is current. Minted when the row became
     * current, handed to the engine with the prepare, and echoed on the ended
     * event; a callback carrying any other token is stale and is ignored.
     */
    val generation: Long get() = currentGenerationValue


    val repeat: RepeatMode get() = stateValue.repeat


    val shuffle: Boolean get() = stateValue.shuffle


    /**
     * True until a restore or a successful set has settled the queue. While it is
     * true every command except restore and set answers Failed(IO, "queue
     * restoring"), because the queue does not yet know what it holds.
     */
    val restoring: Boolean get() = !gateOpenValue


    /** The last cause the machine was given, for tests and diagnostics. */
    val lastTransition: QueueTransition? get() = lastValue


    override fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin): VenxResult<Track?> {
        // Set is the one command that runs while the gate is closed: a user who
        // picks something to play before the restore lands gets what they asked
        // for. An invalid set leaves the gate closed; a successful one opens it.
        if (tracks.isEmpty()) return refused(ErrorCode.INVALID_ARGUMENT, "set: no rows")
        if (startAt.value !in tracks.indices) {
            return refused(ErrorCode.INVALID_ARGUMENT, "set: start row outside the queue")
        }
        gateOpenValue = true
        settledBySetValue = true
        writer.apply(QueueTransition.Set(tracks, startAt, origin))
        return VenxResult.Ok(trackAt(stateValue.index))
    }


    override fun next(): VenxResult<Track?> = next(QueueOrigin.App)


    fun next(origin: QueueOrigin): VenxResult<Track?> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (stateValue.queue.isEmpty()) return VenxResult.Ok(null)
        writer.apply(QueueTransition.Next(origin))
        return VenxResult.Ok(trackAt(stateValue.index))
    }


    override fun previous(): VenxResult<Track?> = previous(QueueOrigin.App)


    fun previous(origin: QueueOrigin): VenxResult<Track?> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (stateValue.queue.isEmpty()) return VenxResult.Ok(null)
        writer.apply(QueueTransition.Previous(origin))
        return VenxResult.Ok(trackAt(stateValue.index))
    }


    override fun jumpTo(index: QueueIndex): VenxResult<Track?> = jumpTo(index, QueueOrigin.App)


    fun jumpTo(index: QueueIndex, origin: QueueOrigin): VenxResult<Track?> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (stateValue.order.positionOf(index) == null) {
            return refused(ErrorCode.INVALID_ARGUMENT, "jumpTo: row outside the play order")
        }
        writer.apply(QueueTransition.Jump(index, origin))
        return VenxResult.Ok(trackAt(stateValue.index))
    }


    /**
     * R9 with the echoed generation: only the row that is current can end, and
     * only once per playback. A late event for a row the queue has left carries
     * that row's old token and is dropped before it reaches the reducer.
     */
    override fun onTrackEnded(generation: Long, trackId: TrackId) {
        if (generation != currentGenerationValue) return
        if (generation == endedGeneration && trackId == endedTrack) return
        writer.apply(QueueTransition.Ended(generation, trackId))
    }


    /**
     * R1: restore the queue, the current row, the playhead, the shuffle order and
     * the repeat mode as saved, paused. Playback starts only when play() is called.
     */
    override fun restore(saved: PlaybackSession) {
        // A set that already landed is the user's choice; a late snapshot must not
        // overwrite it, so the restore is ignored rather than applied.
        if (settledBySetValue) return
        gateOpenValue = true
        mint()
        commit(saved.state.copy(playing = false), saved.position)
    }


    /** What the persister writes: the queue and the playhead, as one value. */
    override suspend fun snapshot(): PlaybackSession = PlaybackSession(stateValue, positionValue)


    /** R4: any connected controller may play. */
    fun play(origin: QueueOrigin = QueueOrigin.App) {
        if (!gateOpenValue) return
        writer.apply(QueueTransition.Play(origin))
    }


    /** R4: any connected controller may pause. */
    fun pause(origin: QueueOrigin = QueueOrigin.App) {
        if (!gateOpenValue) return
        writer.apply(QueueTransition.Pause(origin))
    }


    /** R4: any connected controller may seek. Typed, never a bare number. */
    fun seekTo(at: PositionMs, uid: Int = -1, isMediaNotification: Boolean = false) {
        if (!gateOpenValue) return
        writer.apply(QueueTransition.Seek(at, uid, isMediaNotification))
    }


    /** R10 with R4 and 4.9: shuffle is app-only and permutes once. */
    override fun setShuffle(uid: Int, isMediaNotification: Boolean, on: Boolean): VenxResult<Unit> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) {
            return refused(ErrorCode.PERMISSION, "shuffle is app-only")
        }
        writer.apply(QueueTransition.Shuffle(on, uid, isMediaNotification))
        return VenxResult.Ok(Unit)
    }


    /** R7 with 4.9: repeat has three states everywhere and is app-only. */
    override fun setRepeat(uid: Int, isMediaNotification: Boolean, mode: RepeatMode): VenxResult<Unit> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) {
            return refused(ErrorCode.PERMISSION, "repeat is app-only")
        }
        writer.apply(QueueTransition.Repeat(mode, uid, isMediaNotification))
        return VenxResult.Ok(Unit)
    }


    /** R4 with 4.9: speed is app-only. */
    fun setSpeed(uid: Int, isMediaNotification: Boolean, rate: PlaybackRate): VenxResult<Unit> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) {
            return refused(ErrorCode.PERMISSION, "speed is app-only")
        }
        writer.apply(QueueTransition.Speed(rate, uid, isMediaNotification))
        return VenxResult.Ok(Unit)
    }


    /** R6: while shuffle is on a new row goes immediately after the current one. */
    fun addTrack(track: Track, origin: QueueOrigin = QueueOrigin.App) {
        if (!gateOpenValue) return
        writer.apply(QueueTransition.Insert(track, origin))
    }

    /** R6 on the contract: the row that will play next. */
    override fun insert(track: Track, origin: QueueOrigin) = addTrack(track, origin)

    /**
     * "Add to queue": the end of it, which is the opposite promise to [insert].
     *
     * The two are separate commands rather than one with a flag because they answer different
     * questions - "I want this next" and "I want this later" - and a single call with a position
     * argument is a call whose two uses read the same at every call site.
     */
    override fun append(track: Track, origin: QueueOrigin) {
        if (!gateOpenValue) return
        writer.apply(QueueTransition.Append(track, origin))
    }


    override fun remove(index: QueueIndex): VenxResult<Track?> = remove(index, QueueOrigin.App)

    fun remove(index: QueueIndex, origin: QueueOrigin): VenxResult<Track?> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (index.value !in stateValue.queue.indices) {
            return refused(ErrorCode.INVALID_ARGUMENT, "remove: row outside the queue")
        }
        writer.apply(QueueTransition.Remove(index, origin))
        return VenxResult.Ok(trackAt(stateValue.index))
    }

    /**
     * R11 reorder, app-only: the order of the queue is a queue edit, not a transport command.
     *
     * Both rows have to exist. A move naming a row that is not there is a caller bug and is
     * refused rather than clamped: clamping would move a row the person did not name.
     */
    override fun move(from: QueueIndex, to: QueueIndex, uid: Int, isMediaNotification: Boolean): VenxResult<Unit> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        if (!maySetAppOnlyCommand(uid, isMediaNotification)) {
            return refused(ErrorCode.PERMISSION, "reorder is app-only")
        }
        if (from.value !in stateValue.queue.indices || to.value !in stateValue.queue.indices) {
            return refused(ErrorCode.INVALID_ARGUMENT, "move: row outside the queue")
        }
        writer.apply(QueueTransition.Move(from, to, QueueOrigin.App))
        return VenxResult.Ok(Unit)
    }

    /**
     * Puts the last removed row back where it was.
     *
     * Refused rather than guessed when there is nothing to put back: a command that silently does
     * nothing is a button that looks like it worked.
     */
    fun undoRemove(): VenxResult<Track?> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        val removed = stateValue.lastRemoved ?: return refused(ErrorCode.INVALID_ARGUMENT, "nothing to undo")
        val track = lastRemovedTrack ?: return refused(ErrorCode.INVALID_ARGUMENT, "the removed row is gone")
        writer.apply(QueueTransition.Restore(removed, track, QueueOrigin.App))
        return VenxResult.Ok(trackAt(stateValue.index))
    }

    override fun clear(): VenxResult<Unit> = clear(QueueOrigin.App)

    fun clear(origin: QueueOrigin): VenxResult<Unit> {
        if (!gateOpenValue) return refused(ErrorCode.IO, "queue restoring")
        writer.apply(QueueTransition.Clear(origin))
        return VenxResult.Ok(Unit)
    }

    /** What the engine reports: prepared, ended, failed, position. */
    fun onEngineEvent(event: EngineEvent) {
        when (event) {
            is EngineEvent.Prepared -> {
                val ready = event.prepared
                if (ready is Prepared.Ready && ready.generation == currentGenerationValue) {
                    durationValue = ready.duration
                }
            }
            is EngineEvent.Ended -> onTrackEnded(event.generation, event.trackId)
            is EngineEvent.Failed -> Unit
            is EngineEvent.Position -> positionValue = clampToTrack(event.position)
        }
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


    /** R4: the decision uses the caller UID and the media-notification flag, never a package name. */
    private fun maySetAppOnlyCommand(uid: Int, isMediaNotification: Boolean): Boolean {
        if (uid == appUid || isMediaNotification) return true
        rejectionValue += 1
        return false
    }


    private fun <T> refused(code: ErrorCode, detail: String): VenxResult<T> =
        VenxResult.Failed(code, detail, false)


    private val writer: QueueWriter = object : QueueWriter {
        override fun apply(transition: QueueTransition): QueueState = reduce(transition)
    }


    /** The reducer: one branch per cause, and the result leaves by its return value. */
    private fun reduce(transition: QueueTransition): QueueState {
        lastValue = transition
        when (transition) {
            is QueueTransition.Set -> {
                val tracks = transition.tracks
                if (tracks.isNotEmpty() && transition.startAt.value in tracks.indices) {
                    val rows = tracks.indices.map { QueueIndex(it) }
                    rowTracks = tracks
                    durationValue = tracks[transition.startAt.value].duration
                    mint()
                    commit(
                        QueueState(
                            queue = tracks.map { it.id },
                            index = transition.startAt,
                            order = PlaybackOrder(rows),
                            orderPosition = OrderPosition(transition.startAt.value),
                            shuffle = false,
                            repeat = stateValue.repeat,
                            playing = false,
                            loading = false,
                        ),
                        PositionMs(0),
                    )
                }
            }
            is QueueTransition.Play -> {
                if (stateValue.queue.isNotEmpty()) {
                    val from = if (isAtEnd()) PositionMs(0) else positionValue
                    commit(stateValue.copy(playing = true), from)
                }
            }
            is QueueTransition.Pause -> commit(stateValue.copy(playing = false), positionValue)
            is QueueTransition.Seek -> {
                if (stateValue.queue.isNotEmpty()) commit(stateValue, clampToTrack(transition.at))
            }
            is QueueTransition.Next -> {
                if (stateValue.queue.isNotEmpty()) {
                    if (!atEndOfOrder()) {
                        moveTo(stateValue.orderPosition.value + 1)
                    } else if (stateValue.repeat == RepeatMode.OFF) {
                        commit(stateValue.copy(playing = false), endOfCurrentRow())
                    } else {
                        moveTo(0)
                    }
                }
            }
            is QueueTransition.Previous -> {
                if (stateValue.queue.isNotEmpty()) {
                    val atFirstRow = stateValue.orderPosition.value == 0
                    if (atFirstRow || positionValue.value > PREVIOUS_RESTART_THRESHOLD.value) {
                        commit(stateValue, PositionMs(0))
                    } else {
                        moveTo(stateValue.orderPosition.value - 1)
                    }
                }
            }
            is QueueTransition.Jump -> {
                val slot = stateValue.order.positionOf(transition.index)
                if (slot != null) moveTo(slot.value)
            }
            is QueueTransition.Ended -> {
                endedGeneration = transition.generation
                endedTrack = transition.trackId
                if (stateValue.queue.isNotEmpty()) {
                    if (stateValue.repeat == RepeatMode.ONE) {
                        commit(stateValue.copy(playing = true), PositionMs(0))
                    } else if (!atEndOfOrder()) {
                        moveTo(stateValue.orderPosition.value + 1)
                    } else if (stateValue.repeat == RepeatMode.ALL) {
                        moveTo(0)
                    } else {
                        commit(stateValue.copy(playing = false), endOfCurrentRow())
                    }
                }
            }
            is QueueTransition.Shuffle -> {
                if (transition.on != stateValue.shuffle) {
                    val order = if (transition.on) {
                        PlaybackOrder(identityRows().shuffled(random))
                    } else {
                        PlaybackOrder(identityRows())
                    }
                    val slot = order.positionOf(stateValue.index) ?: OrderPosition(0)
                    commit(stateValue.copy(order = order, orderPosition = slot, shuffle = transition.on), positionValue)
                }
            }
            is QueueTransition.Repeat -> commit(stateValue.copy(repeat = transition.mode), positionValue)
            is QueueTransition.Speed -> speedValue = transition.rate
            is QueueTransition.Remove -> reduceRemove(transition)
            is QueueTransition.Move -> reduceMove(transition)
            is QueueTransition.Restore -> reduceRestore(transition)
            is QueueTransition.Clear -> {
                rowTracks = emptyList()
                durationValue = DurationMs(0)
                // R13: repeat and shuffle are modes and survive; the queue does not.
                commit(
                    stateValue.copy(
                        queue = emptyList(),
                        index = QueueIndex(0),
                        order = PlaybackOrder(emptyList()),
                        orderPosition = OrderPosition(0),
                        playing = false,
                        loading = false,
                        lastRemoved = null,
                    ),
                    PositionMs(0),
                )
            }
            is QueueTransition.Append -> {
                val row = QueueIndex(stateValue.queue.size)
                rowTracks = rowTracks + transition.track
                commit(
                    stateValue.copy(
                        queue = stateValue.queue + transition.track.id,
                        // The end of the play order, which is the end of the queue even when the
                        // order is shuffled: "add to queue" is a promise about the last row, not
                        // about the row after this one.
                        order = PlaybackOrder(stateValue.order.rows + row),
                    ),
                    positionValue,
                )
            }
            is QueueTransition.Insert -> {
                val row = QueueIndex(stateValue.queue.size)
                val order = if (stateValue.shuffle) {
                    val rows = stateValue.order.rows.toMutableList()
                    rows.add(stateValue.orderPosition.value + 1, row)
                    PlaybackOrder(rows)
                } else {
                    PlaybackOrder(stateValue.order.rows + row)
                }
                rowTracks = rowTracks + transition.track
                commit(stateValue.copy(queue = stateValue.queue + transition.track.id, order = order), positionValue)
            }
        }
        return stateValue
    }


    /**
     * R12 and the two C3 findings, in one place.
     *
     * The play order is rebuilt from the order in force - the removed row dropped and the
     * gap it left closed in every row after it - so the order can never name a row that is
     * gone (finding 1). The removed row is never left current: if it was the current row,
     * the row that takes its place becomes current and a fresh generation is minted so the
     * controller prepares it (finding 2, D-13). Removing the only row empties the queue and
     * stops playback; nothing else about the state is touched.
     */
    private fun reduceRemove(transition: QueueTransition.Remove): QueueState {
        val at = transition.index.value
        if (at !in stateValue.queue.indices) return stateValue
        val oldQueue = stateValue.queue
        val oldCurrent = stateValue.index.value
        val removedSlot = stateValue.order.positionOf(QueueIndex(at))?.value ?: at
        lastRemovedTrack = rowTracks.getOrNull(at)
        val newQueue = oldQueue.filterIndexed { i, _ -> i != at }
        rowTracks = rowTracks.filterIndexed { i, _ -> i != at }
        val newOrder = stateValue.order.rows
            .filter { it.value != at }
            .map { if (it.value > at) QueueIndex(it.value - 1) else it }
        val newCurrent = when {
            newQueue.isEmpty() -> 0
            oldCurrent == at -> at.coerceAtMost(newQueue.lastIndex)
            oldCurrent > at -> oldCurrent - 1
            else -> oldCurrent
        }
        // The row that is playing is identified by the row, not by its index. Removing a row
        // above the playhead moves the index and nothing else: the same track is still playing, so
        // there is nothing to prepare, no generation to mint and no reason to restart the song.
        // Only removing the playing row itself changes what is playing - and then the row that
        // takes its place becomes current, which is AC-16.
        val rowChanged = newQueue.isNotEmpty() && oldCurrent == at
        if (rowChanged) mint()
        val order = PlaybackOrder(newOrder)
        commit(
            stateValue.copy(
                queue = newQueue,
                index = QueueIndex(newCurrent),
                order = order,
                orderPosition = order.positionOf(QueueIndex(newCurrent)) ?: OrderPosition(0),
                playing = if (newQueue.isEmpty()) false else stateValue.playing,
                loading = false,
                // The undo is part of the state, so it outlives the screen the removal happened
                // on: a person who removes a row and closes the queue has not lost the row.
                lastRemoved = RemovedRow(QueueIndex(at), oldQueue[at], removedSlot),
            ),
            when {
                newQueue.isEmpty() -> PositionMs(0)
                rowChanged -> PositionMs(0)
                else -> positionValue
            },
        )
        return stateValue
    }

    /**
     * R11: one row moves, the rest shift, and what is playing keeps playing.
     *
     * Three things have to hold at once, and each of them is a way this could be wrong:
     *
     * - the track that is playing stays the track that is playing, wherever its row ends up, and
     *   it is not restarted: no generation is minted and the position carries over, because
     *   reordering a queue is not a reason to interrupt a song;
     * - the play order stays a permutation of the rows. With shuffle off it is rebuilt as the
     *   identity of the new queue, since a moved queue with a stale permutation would play rows
     *   in an order that has nothing to do with the list on screen;
     * - with shuffle on, every row keeps its place in the permutation under the same index
     *   shift, so the shuffle is preserved rather than re-rolled: a reorder must not reshuffle.
     */
    private fun reduceMove(transition: QueueTransition.Move): QueueState {
        val from = transition.from.value
        val to = transition.to.value
        if (from !in stateValue.queue.indices || to !in stateValue.queue.indices || from == to) {
            return stateValue
        }
        val oldCurrent = stateValue.index.value
        val queue = stateValue.queue.toMutableList()
        queue.add(to, queue.removeAt(from))
        if (from in rowTracks.indices) {
            val tracks = rowTracks.toMutableList()
            tracks.add(to, tracks.removeAt(from))
            rowTracks = tracks
        }
        val newCurrent = movedIndex(oldCurrent, from, to)
        val order = if (stateValue.shuffle) {
            PlaybackOrder(stateValue.order.rows.map { QueueIndex(movedIndex(it.value, from, to)) })
        } else {
            PlaybackOrder(stateValue.queue.indices.map { QueueIndex(it) })
        }
        commit(
            stateValue.copy(
                queue = queue,
                index = QueueIndex(newCurrent),
                order = order,
                orderPosition = order.positionOf(QueueIndex(newCurrent)) ?: stateValue.orderPosition,
            ),
            positionValue,
        )
        return stateValue
    }


    /**
     * The undo of a remove: the same row, at the same index, at the same place in the play order.
     *
     * Every index at or after the restored one shifts up by one, in the queue, in the play order
     * and in the current row - the exact inverse of what the remove did. The restored row is not
     * made current: an undo puts the list back, it does not decide what is playing.
     */
    private fun reduceRestore(transition: QueueTransition.Restore): QueueState {
        val at = transition.removed.index.value.coerceIn(0, stateValue.queue.size)
        val queue = stateValue.queue.toMutableList().apply { add(at, transition.track.id) }
        val tracks = rowTracks.toMutableList().apply { add(at, transition.track) }
        rowTracks = tracks
        val shifted = stateValue.order.rows.map { row ->
            if (row.value >= at) QueueIndex(row.value + 1) else row
        }.toMutableList()
        // The row goes back into the order at the slot it left. If the queue was shuffled since,
        // the slot is clamped rather than trusted: an undo must not throw.
        val slot = transition.removed.orderSlot.coerceIn(0, shifted.size)
        shifted.add(slot, QueueIndex(at))
        val order = PlaybackOrder(shifted)
        val current = stateValue.index.value
        val newCurrent = if (current >= at) current + 1 else current
        lastRemovedTrack = null
        commit(
            stateValue.copy(
                queue = queue,
                index = QueueIndex(newCurrent.coerceIn(0, queue.lastIndex)),
                order = order,
                orderPosition = order.positionOf(QueueIndex(newCurrent.coerceIn(0, queue.lastIndex)))
                    ?: stateValue.orderPosition,
                lastRemoved = null,
            ),
            positionValue,
        )
        return stateValue
    }


    /**
     * Where an old row index lands after the row at [from] moves to [to].
     *
     * The whole of reorder is this function: a row is either the one that moved, or it is in the
     * span the move crossed and shifts by one, or it did not move at all.
     */
    private fun movedIndex(old: Int, from: Int, to: Int): Int = when {
        old == from -> to
        from < to && old > from && old <= to -> old - 1
        from > to && old >= to && old < from -> old + 1
        else -> old
    }


    private fun moveTo(slot: Int) {
        val row = stateValue.order.rowAt(OrderPosition(slot)) ?: return
        mint()
        commit(stateValue.copy(index = row, orderPosition = OrderPosition(slot)), PositionMs(0))
    }


    /** Mint the token for the row that is becoming current. */
    private fun mint() {
        mintedValue += 1
        currentGenerationValue = mintedValue
    }


    private fun commit(state: QueueState, position: PositionMs): QueueState {
        stateValue = state
        positionValue = position
        stateFlow.value = state
        return state
    }


    private fun atEndOfOrder(): Boolean =
        stateValue.orderPosition.value >= stateValue.order.rows.lastIndex


    /**
     * The end position of the row that is actually current. The row's own Track is
     * the answer when the machine was handed it; the engine's prepared length is
     * the fallback for a row whose Track never arrived, which is the window right
     * after a restore.
     */
    private fun endOfCurrentRow(): PositionMs {
        val row = stateValue.order.rowAt(stateValue.orderPosition)
        val track = row?.let { rowTracks.getOrNull(it.value) }
        val length = if (track != null) track.duration else durationValue
        return PositionMs(length.value)
    }


    private fun trackAt(row: QueueIndex): Track? = rowTracks.getOrNull(row.value)


    private fun isAtEnd(): Boolean {
        val end = endOfCurrentRow()
        return end.value > 0L && positionValue.value >= end.value
    }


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


        /**
         * R1 case 1.3: the session a launch with nothing saved restores. It is built
         * from the same [emptyState] the machine starts with, so "nothing saved" has one
         * definition rather than one in the machine and one at the call site.
         */
        fun emptySession(): PlaybackSession = PlaybackSession(emptyState(), PositionMs(0))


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
