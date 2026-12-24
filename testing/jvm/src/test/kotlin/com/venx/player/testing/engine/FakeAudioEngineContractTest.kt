package com.venx.player.testing.engine

import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.AudioEngine
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals

/**
 * The contract suite against the fake. This is the half that runs on a JVM with no
 * platform and no device, and it is what makes the adapter's run meaningful: the same
 * assertions, the same file, a different engine.
 */
class FakeAudioEngineContractTest : AudioEngineContract() {

    override fun newEngine(scope: CoroutineScope): AudioEngine =
        FakeAudioEngine(
            scope,
            tickMillis = 10L,
            openable = { it.relPath.startsWith("file://") },
            decodable = { !it.relPath.contains("undecodable") },
        )

    override fun playableTrack(): Track = track("file:///music/a.mp3", 5_000L)

    override fun unplayableTrack(): Track = track("missing:///nowhere.mp3", 5_000L)

    override fun undecodableTrack(): Track = track("file:///music/undecodable.wav", 5_000L)

    /**
     * A-30's first half, on the JVM: the suite really does issue its commands from its
     * own thread. The fake has no looper, so what can be checked here is that the caller
     * is the contract's thread and not the JUnit one; the adapter's override checks the
     * other side of the same rule against its real looper.
     */
    override fun assertCallerIsNotOnTheEnginesThread() {
        assertEquals(
            "the contract must issue engine commands from its own thread",
            callerThreadName(),
            Thread.currentThread().name,
        )
    }

    private fun track(path: String, lengthMs: Long) = Track(
        id = TrackId("t-" + path.hashCode().toString().replace("-", "n")),
        title = "Contract track",
        artist = null,
        album = null,
        albumArtist = null,
        folder = "/music",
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
