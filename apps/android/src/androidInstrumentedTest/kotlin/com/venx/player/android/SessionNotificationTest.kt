package com.venx.player.android

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.os.Environment
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.venx.player.android.session.VenxSessionService
import com.venx.player.model.DurationMs
import com.venx.player.model.QueueIndex
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.QueueOrigin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * AC-19, on a device: the notification shows the track and offers the transport.
 *
 * What is asserted is what the criterion says - a notification for this app exists, it carries
 * the current track's title, and it has the transport actions - plus the frames a person can
 * look at, because "the card is right" is a judgement and a screenshot is the only way to make
 * it on a platform whose chrome cannot be rendered by Compose.
 *
 * The frames are whole-screen, taken through `uiAutomation`, and not captures of the Compose
 * root. That distinction is the defect this project already had once: a Compose-root capture
 * showed a clean screen while the phone had a title bar on it. Anything drawn by the system -
 * the shade, the lock screen, the status bar - only exists in a whole-screen capture.
 *
 * The controller is built here rather than through the Activity, because a MediaSessionService
 * runs when something connects to it: this test is the "something", which also makes it the
 * app's own controller for SR-22's purposes.
 */
class SessionNotificationTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext: Context get() = InstrumentationRegistry.getInstrumentation().context

    private var controller: MediaController? = null

    /** Every title the card showed while the test waited, so a failure says what it saw. */
    private val seenTitles = mutableListOf<String>()

    @After
    fun tearDown() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = context.applicationContext as VenxApplication
        runBlocking { app.graph.controller.pause() }
        instrumentation.runOnMainSync {
            controller?.release()
            controller = null
        }
    }

    @Test
    fun theCardCarriesTheTrackAndTheTransport() {
        grantNotificationPermission()

        val app = context.applicationContext as VenxApplication
        val graph = app.graph
        val track = toneTrack()
        graph.remember(listOf(track))

        connect()

        runBlocking {
            graph.controller.set(listOf(track), QueueIndex(0), QueueOrigin.App)
            graph.controller.play()
        }

        // Poll for the card that names *this* track, not for any card at all. Another test in
        // the same process may have left a track playing, and the notification id is the same
        // one - so "a notification exists" is satisfied by a card from a minute ago. The
        // adapter-mutation job proved it: the card still said "Wide Cover Art" when this test
        // looked, and the run reported a failure that had nothing to do with the mutation.
        val posted = awaitNotificationFor(track.title)
        assertNotNull(
            "the card never showed ${track.title}; the titles seen were " +
                seenTitles.joinToString(),
            posted,
        )

        val title = posted!!.notification.extras.getCharSequence(Notification.EXTRA_TITLE)
        assertEquals("the card shows the track that is playing", track.title, title?.toString())

        val actions = posted.notification.actions ?: emptyArray()
        assertTrue(
            "the card offers the transport, and it has ${actions.size} actions",
            actions.size >= MINIMUM_ACTIONS,
        )

        // The frames. A failure to capture is not a failure of the card, so it is reported and
        // swallowed: the assertions above are the test, and the images are the evidence.
        runCatching { captureShade() }
        runCatching { captureLockScreen() }
    }

    /**
     * The controller is built and read on the main thread, because MediaController enforces it:
     * every method, `isConnected` included, throws from any other thread. The test body runs on
     * the instrumentation thread, so the connection has to be brought back to where the object
     * lives rather than the object dragged out to the test.
     */
    /**
     * Built on the main thread, awaited off it, read back on it.
     *
     * MediaController enforces its own thread for every method, `isConnected` included - but
     * waiting for the future on that thread deadlocks, because completing it is main-thread
     * work. Run 55 proved that with a TimeoutException after ten seconds. So the builder runs
     * inside runOnMainSync, the wait happens on the instrumentation thread, and the reading
     * goes back to the main thread.
     */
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

    private fun awaitNotificationFor(expectedTitle: String): StatusBarNotification? {
        val manager = context.getSystemService(NotificationManager::class.java)
        repeat(NOTIFICATION_POLLS) {
            val card = manager.activeNotifications.firstOrNull { it.packageName == context.packageName }
            val title = card?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            if (title != null && title !in seenTitles) seenTitles += title
            if (title == expectedTitle) return card
            Thread.sleep(NOTIFICATION_POLL_MS)
        }
        return null
    }

    /** Android 13 and up will drop the card silently without this. */
    private fun grantNotificationPermission() {
        runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun captureShade() {
        // A swipe, not `cmd statusbar expand-notifications`. The command returned without opening
        // anything: the frame came back as the launcher, and the second attempt as the launcher
        // behind a "Quickstep isn't responding" dialog. A drag from the top edge is what a finger
        // does, and it is the thing the shade is built to answer.
        shell("input swipe 540 2 540 1800 300")
        Thread.sleep(SHADE_SETTLE_MS)
        capture("notification-shade.png")
        shell("input swipe 540 1800 540 2 300")
    }

    /**
     * The lock screen: sleep, wake, and the keyguard is what the system draws over the app.
     * The media card is on it because the session is alive, which is the half of AC-19 the
     * notification alone does not prove.
     */
    private fun captureLockScreen() {
        shell("input keyevent 26")
        Thread.sleep(FRAME_SETTLE_MS)
        // KEYCODE_WAKEUP rather than a second power press: the keyguard is what a wake shows,
        // and a second power press is a toggle that can land before the screen has settled.
        shell("input keyevent 224")
        Thread.sleep(FRAME_SETTLE_MS * 2)
        capture("lock-screen.png")
        shell("wm dismiss-keyguard")
    }

    private fun capture(name: String) {
        val bitmap: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        // The same directory ScreenshotTest writes to, because that is the one the workflow
        // pulls off the emulator and publishes. A second directory would be a frame nobody
        // ever sees.
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
            "screenshots",
        ).apply { mkdirs() }
        FileOutputStream(File(dir, name)).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    /**
     * Runs a shell command and waits for it to finish.
     *
     * The first version closed the returned descriptor immediately, which can cancel the
     * command before the shell has run it: the frames came back showing the home screen, with
     * no shade and no keyguard, because neither command had happened. Reading the output to the
     * end is what makes this a wait.
     */
    private fun shell(command: String) {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
    }

    /**
     * The tone the engine contract uses, copied out of the test APK's assets: the app under
     * test has never carried audio, and reading `targetContext.assets` for it is the mistake
     * that test already documents.
     */
    private fun toneTrack(): Track {
        val out = File(context.cacheDir, "session-tone.wav")
        if (!out.exists() || out.length() == 0L) {
            testContext.assets.open("contract-tone.wav").use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return Track(
            id = TrackId("session-tone"),
            title = "Session tone",
            artist = "The build",
            album = null,
            albumArtist = null,
            folder = out.parent,
            relPath = out.absolutePath,
            duration = DurationMs(3_000L),
            trackNo = null,
            discNo = null,
            addedAtMs = 0L,
            playCount = 0,
            playedAtMs = null,
            favourite = false,
        )
    }

    private companion object {
        const val CONNECT_TIMEOUT_SECONDS = 10L
        const val NOTIFICATION_POLLS = 60
        const val NOTIFICATION_POLL_MS = 100L
        const val FRAME_SETTLE_MS = 1_500L
        const val SHADE_SETTLE_MS = 2_000L
        const val MINIMUM_ACTIONS = 3
    }
}
