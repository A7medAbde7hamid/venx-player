package com.venx.player.android

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.venx.player.android.session.VenxSessionService
import com.venx.player.model.DurationMs
import com.venx.player.model.QueueIndex
import com.venx.player.playback.QueueOrigin
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The controls on a pair of headphones, on a device: a pause key pauses, a play key plays.
 *
 * The parity row for this has said "never verified" for as long as it has existed, and the
 * rebuild had it marked as not done. Both halves of the old app's behaviour are the platform's
 * own - Media3 owns the session, so the media button reaches it - but "the platform handles it"
 * is a belief, not a reading, and this project does not ship beliefs. The test presses the key
 * the way a headset does, through the audio manager, and reads the state back from the session.
 *
 * The unplug half is `setHandleAudioBecomingNoisy(true)` in the engine, which is the same belief
 * in a different place: it is set, and the platform pauses on the broadcast. That one is left to
 * the device pass, because a test cannot unplug a cable.
 */
class HeadsetControlsTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private var controller: MediaController? = null

    @After
    fun tearDown() {
        val app = context.applicationContext as VenxApplication
        runBlocking { app.graph.controller.pause() }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller?.release()
            controller = null
        }
    }

    @Test
    fun aPauseKeyPausesAndAPlayKeyPlays() {
        val app = context.applicationContext as VenxApplication
        val graph = app.graph
        val track = toneTrack()
        runBlocking { graph.remember(listOf(track)) }
        connect()
        runBlocking {
            graph.controller.set(listOf(track), QueueIndex(0), QueueOrigin.App)
            graph.controller.play()
        }
        assertTrue("the track never started, so the key would prove nothing", awaitPlaying(true))

        pressKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
        assertTrue("a pause key did not pause the session", awaitPlaying(false))

        pressKey(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertTrue("a play key did not start the session again", awaitPlaying(true))
    }

    /** The key a headset sends: the audio manager routes it to whichever session is active. */
    private fun pressKey(keyCode: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    /** Waits for the session to report the state, and says what it saw when it does not. */
    private fun awaitPlaying(expected: Boolean): Boolean {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        var seen = false
        while (System.currentTimeMillis() < deadline) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                seen = controller?.isPlaying == true
            }
            if (seen == expected) return true
            Thread.sleep(POLL_MS)
        }
        return false
    }

    private fun connect() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var future: ListenableFuture<MediaController>? = null
        instrumentation.runOnMainSync {
            val token = SessionToken(context, ComponentName(context, VenxSessionService::class.java))
            future = MediaController.Builder(context, token).buildAsync()
        }
        val connected = future!!.get(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        controller = connected
        var isConnected = false
        instrumentation.runOnMainSync { isConnected = connected.isConnected }
        assertTrue("the session controller did not connect", isConnected)
    }

    /** A file of tones the engine can actually play, copied from the test's own asset. */
    private fun toneTrack(): Track {
        val file = File(context.cacheDir, "headset-tone.wav")
        if (!file.isFile || file.length() == 0L) {
            val testContext = InstrumentationRegistry.getInstrumentation().context
            testContext.assets.open("contract-tone.wav").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return Track(
            id = TrackId("headset-tone"),
            title = "Headset tone",
            artist = "Test",
            album = null,
            albumArtist = null,
            folder = null,
            relPath = file.absolutePath,
            duration = DurationMs(5_000),
            trackNo = null,
            discNo = null,
            addedAtMs = 0L,
            playCount = 0,
            playedAtMs = null,
            favourite = false,
            fileName = file.name,
        )
    }

    private companion object {
        const val TIMEOUT_MS = 8_000L
        const val POLL_MS = 100L
        const val CONNECT_TIMEOUT_SECONDS = 10L
    }
}
