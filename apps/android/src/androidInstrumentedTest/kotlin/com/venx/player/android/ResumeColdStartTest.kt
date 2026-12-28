package com.venx.player.android

import android.Manifest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.PositionMs
import com.venx.player.model.Track
import com.venx.player.ui.model.PositionMs as UiPositionMs
import com.venx.player.ui.model.TrackId as UiTrackId
import com.venx.player.ui.state.playerBarState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * AC-21's launch path, run against the app's own wiring: a saved session on disk, a graph built
 * the way the process builds one, and the state the screens read afterwards.
 *
 * This cannot be a process death - instrumentation runs inside the app's process, so the process
 * that would have to die is the one running the test. What it can do, and what a test that only
 * pokes the machine cannot, is start a *second* graph over the real store and restore through
 * [AppGraph.start] exactly as a cold start does: file, store, machine, controller, screen state.
 *
 * It also leaves the session file behind for the CI job, which force-stops the app and starts it
 * again on the device - a real cold start, photographed. The test is what makes that frame
 * trustworthy: the file it leaves is the one this test just restored from and asserted.
 */
@RunWith(AndroidJUnit4::class)
class ResumeColdStartTest {

    private var graph: AppGraph? = null
    private var scope: CoroutineScope? = null

    @After
    fun tearDown() {
        runBlocking { runCatching { graph?.stop() } }
        scope?.cancel()
        graph = null
        scope = null
    }

    @Test
    fun aSavedSessionComesBackAtItsRowAndItsPositionPaused() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        }
        val context = instrumentation.targetContext
        // Its own fixtures, not somebody else's side effect. The instrumented job runs an explicit
        // class list with this class last, so the device always has audio there; the
        // adapter-mutation job runs the whole suite with no list, and in run 76 this test ran
        // first, found an empty device and failed for a reason that had nothing to do with resume.
        var library = runBlocking { MediaStoreLibrary.scan(context) }
        if (library.isEmpty()) {
            DeviceAudio.seed()
            library = runBlocking { MediaStoreLibrary.scan(context) }
        }
        check(library.isNotEmpty()) {
            "the device has no audio to restore, and seeding the test APK's own fixtures gave it none"
        }

        val track = library.first()
        val position = savedPositionFor(track)
        writeSession(context, track.id.raw, position)

        val graphScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val restored = AppGraph(context, graphScope)
        graph = restored
        scope = graphScope
        runBlocking { restored.start() }

        val state = restored.state.value
        assertEquals("the row the session named is the current row", track.id, state.current)
        assertFalse("a restore comes back paused", state.playing)
        assertEquals("the saved playhead", PositionMs(position), restored.controller.position.value)

        // What the screens will draw, through the same function the screens use. The row has to
        // be nameable for the bar to exist at all - which is the cold-start window this batch is
        // about: before the scan lands, the queue holds the id and nothing can name it.
        val bar = playerBarState(
            state = state.toUiQueueState(),
            position = UiPositionMs(restored.controller.position.value.value),
            tracks = mapOf(UiTrackId(track.id.raw) to track.toUiTrack()),
        )
        assertNotNull("the player bar is on screen for a restored row the library can name", bar)
        assertEquals("and it names the row that was playing", track.title, bar!!.track.title)
        assertFalse("paused, so the bar shows play", bar.playing)
        assertTrue(
            "the bar's progress is the saved position's share of the track",
            bar.progress > 0f,
        )

        // Leave the file exactly as this test restored it, for the job that restarts the app on
        // the device and photographs what comes back.
        writeSession(context, track.id.raw, position)
        println("resume frame seeded: '${track.title}' at ${position}ms (${track.id.raw})")
    }

    /**
     * A position inside the track, not past its end: the row has to be part-way through for the
     * frame to say anything. A track shorter than the target gets its midpoint instead.
     */
    private fun savedPositionFor(track: Track): Long {
        val length = track.duration.value
        if (length <= 0L) return 42_000L
        val target = 42_000L
        return if (length > target * 2) target else length / 2
    }

    private fun writeSession(context: android.content.Context, id: String, position: Long) {
        // The format FileSessionStore reads, written by hand because this is the only place that
        // has to produce a session without the app having saved one.
        File(context.filesDir, "session.txt").writeText(
            buildString {
                appendLine("index\t0")
                appendLine("position\t$position")
                appendLine("repeat\toff")
                appendLine("shuffle\t0")
                appendLine("row\t0\t$id")
            },
        )
    }

    // Nothing is seeded here on purpose. The fixtures are ScreenshotTest's to create, and a second
    // copy of that seeding would make two tests that disagree about what is on the device. This
    // class reads the library the app reads, and says so plainly when it is empty.
}
