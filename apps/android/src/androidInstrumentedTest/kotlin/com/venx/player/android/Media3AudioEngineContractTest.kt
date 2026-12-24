package com.venx.player.android

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.AudioEngine
import com.venx.player.testing.engine.AudioEngineContract
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertFalse
import java.io.File

/**
 * The same contract suite as the fake, against the real engine (P1-C13).
 *
 * Nothing here is adapter-specific except how a playable track is produced: a three
 * second tone shipped as a test asset, copied into the app's cache because ExoPlayer
 * needs a real file it can open. Every assertion lives in [AudioEngineContract] and is
 * identical to the ones the fake passes.
 */
class Media3AudioEngineContractTest : AudioEngineContract() {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * The test APK's own context, not the app's. The tone ships with the instrumentation
     * (src/androidTest/assets), so it is in the test APK's assets; the app under test has
     * never carried it, and reading targetContext.assets here is what threw
     * FileNotFoundException even once the tone was packaged.
     */
    private val testContext: Context get() = InstrumentationRegistry.getInstrumentation().context

    private fun assetTrack(): Track {
        val out = File(context.cacheDir, "contract-tone.wav")
        if (!out.exists() || out.length() == 0L) {
            testContext.assets.open("contract-tone.wav").use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return track("tone", out.absolutePath, 3_000L)
    }

    private var lastEngine: Media3AudioEngine? = null

    override fun newEngine(scope: CoroutineScope): AudioEngine =
        Media3AudioEngine(context, scope).also { lastEngine = it }

    /**
     * A-30, proved rather than assumed. The suite issues every command from its own
     * thread; this fails the run if that thread is ever the engine's looper, which is
     * what a refactor would do quietly if nothing asserted it.
     */
    override fun assertCallerIsNotOnTheEnginesThread() {
        val engine = lastEngine ?: return
        assertFalse(
            "the contract must not drive the engine from the engine's own looper",
            engine.isOnEngineLooper(),
        )
    }

    override fun playableTrack(): Track = assetTrack()

    override fun unplayableTrack(): Track =
        track("gone", File(context.cacheDir, "not-here.mp3").absolutePath, 3_000L)

    /**
     * A file that exists and is readable, with a .wav name and bytes that are not audio
     * (A-31, second half). The engine opens it, prepare answers Ok, and the failure
     * arrives on the event stream - never as a refusal from prepare.
     */
    override fun undecodableTrack(): Track {
        val out = File(context.cacheDir, "not-audio.wav")
        if (!out.exists() || out.length() == 0L) {
            out.writeBytes(ByteArray(2_048) { i -> ((i * 37) and 0xFF).toByte() })
        }
        return track("garbage", out.absolutePath, 3_000L)
    }

    private fun track(id: String, path: String, lengthMs: Long) = Track(
        id = TrackId(id),
        title = "Contract tone",
        artist = null,
        album = null,
        albumArtist = null,
        folder = context.cacheDir.absolutePath,
        relPath = path,
        duration = DurationMs(lengthMs),
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )
}
