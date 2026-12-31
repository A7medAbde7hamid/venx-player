package com.venx.player.android

import android.content.Context
import android.media.AudioManager

/**
 * The device's media volume, as the app sees it.
 *
 * A slider over the system stream, not a second gain stage inside the player. Two volumes in one
 * app is how a person ends up pressing the phone's own buttons and watching nothing happen: the
 * stream is the one the buttons move, so the stream is the one the slider has to move too.
 *
 * The system refuses a change while Do Not Disturb says it will, and it says so by throwing. That
 * is the phone having an opinion about its own volume, which is not an error the app can fix, so
 * the level simply stays where it was and the slider follows it back.
 */
class SystemVolume(private val context: Context) {

    private val audio: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    /** Whether there is a media stream to move at all. False on a device that reports none. */
    val available: Boolean get() = (audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0) > 0

    /** 0f silent, 1f the loudest the phone allows. */
    fun level(): Float {
        val manager = audio ?: return 0f
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0f
        return (manager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max).coerceIn(0f, 1f)
    }

    /** Moves the stream. Returns the level it ended up at, which is not always the one asked for. */
    fun setLevel(fraction: Float): Float {
        val manager = audio ?: return 0f
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0f
        val target = (fraction.coerceIn(0f, 1f) * max).toInt()
        return try {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            level()
        } catch (_: SecurityException) {
            // Do Not Disturb, or a policy on this device. The slider reads the real level back.
            level()
        }
    }
}
