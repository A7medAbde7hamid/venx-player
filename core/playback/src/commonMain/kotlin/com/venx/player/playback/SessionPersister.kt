package com.venx.player.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Writes the session whenever it changes, so the next launch has something to restore
 * (P1_QUEUE_STATE_MACHINE R1).
 *
 * Two triggers, and they are different in kind. Every queue change is a save, because a
 * change is the moment the state on disk becomes wrong. The playhead is not in the queue
 * state - `QueueState` deliberately holds no position - so while audio is playing there
 * is nothing to observe when it moves; the position is therefore sampled on a cadence.
 * That cadence is the only timer in this class, and it decides when to *write*, never
 * what to play: the prepare decision stays in [PlaybackController.sync].
 *
 * Nothing is written while the restore gate is closed: at that point the machine holds
 * an empty queue that is not the truth, and saving it would overwrite the very session
 * the launch is about to restore.
 */
class SessionPersister(
    private val machine: QueueMachine,
    private val store: QueueStore,
    private val scope: CoroutineScope,
    /** How often the playhead is sampled while playing. */
    private val whilePlayingEvery: Duration = 5.seconds,
) {

    private val writing = Mutex()
    private var stateJob: Job? = null
    private var positionJob: Job? = null

    /** Starts observing. Idempotent: a second call does not double-subscribe. */
    fun start() {
        if (stateJob != null) return
        stateJob = scope.launch {
            machine.state.collect { save() }
        }
        positionJob = scope.launch {
            while (isActive) {
                delay(whilePlayingEvery)
                if (machine.state.value.playing) save()
            }
        }
    }

    fun stop() {
        stateJob?.cancel(); stateJob = null
        positionJob?.cancel(); positionJob = null
    }

    /**
     * One write of the session the machine holds now. Public so a caller that knows it is
     * about to lose the process - a pause from a media button, an activity stopping - can
     * save without waiting for the cadence.
     */
    suspend fun save() {
        writing.withLock {
            if (machine.restoring) return
            store.save(machine.snapshot())
        }
    }
}
