package com.venx.player.playback

/**
 * How long a sleep timer runs. Off is one of the choices rather than the absence of one, so the
 * menu carries a row that says how to stop it instead of leaving a person to work it out.
 */
enum class SleepChoice(val minutes: Int?) {
    Off(null),
    Fifteen(15),
    Thirty(30),
    FortyFive(45),
    Sixty(60),
    ;

    val label: String get() = minutes?.let { "$it minutes" } ?: "Off"
}

/**
 * A countdown that ends playback. Time is handed in on every call and never read from a clock in
 * here: a countdown that reads the device clock itself can only be tested by sleeping for the
 * length of the countdown, which is a test nobody keeps.
 */
class SleepTimer {
    var endsAtMs: Long? = null
        private set

    val active: Boolean get() = endsAtMs != null

    /** Off clears the timer; every other choice counts forward from [nowMs]. */
    fun start(choice: SleepChoice, nowMs: Long) {
        endsAtMs = choice.minutes?.let { nowMs + it * MINUTE_MS }
    }

    fun cancel() {
        endsAtMs = null
    }

    /**
     * True on the one tick where the countdown has run out, false on every tick after it: the
     * timer clears itself, so a ticker that keeps running cannot pause playback a second time or
     * leave a finished countdown on screen.
     */
    fun expired(nowMs: Long): Boolean {
        val end = endsAtMs ?: return false
        if (nowMs < end) return false
        endsAtMs = null
        return true
    }

    fun remainingMs(nowMs: Long): Long? = endsAtMs?.let { (it - nowMs).coerceAtLeast(0L) }

    private companion object {
        const val MINUTE_MS = 60_000L
    }
}

/**
 * One tick's decision, kept out of the session so the pause can be proven without a device.
 *
 * A sleep timer whose countdown runs out and does nothing is worse than no timer at all: it
 * promises a pause and the music keeps playing through the wall it was meant to stop at.
 */
class SleepWatcher(private val timer: SleepTimer, private val pause: suspend () -> Unit) {

    /** Runs one tick. True when this was the tick that stopped playback. */
    suspend fun tick(nowMs: Long): Boolean {
        if (!timer.expired(nowMs)) return false
        pause()
        return true
    }
}

/**
 * mm:ss below an hour and h:mm:ss above it, so a countdown crossing 59:59 does not change width
 * under the thumb. Rounded up, so a timer just started at thirty minutes reads 30:00 and not the
 * 29:59 that makes a person think it began before they set it.
 */
fun sleepRemainingLabel(remainingMs: Long): String {
    val total = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    fun two(value: Long) = if (value < 10) "0$value" else "$value"
    return if (hours > 0) "$hours:${two(minutes)}:${two(seconds)}" else "${two(minutes)}:${two(seconds)}"
}
