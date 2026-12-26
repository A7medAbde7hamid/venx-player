package com.venx.player.android

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File

/**
 * What the app looks like on a running device, captured so a person can look at it instead of
 * installing it first.
 *
 * The emulator has no music, so the rows come from files this test puts into the media database
 * through the `ContentResolver` - the same path a real download takes. Two kinds of file:
 *
 * - eight of Ahmed's own tracks, carried as test assets, so the library in these screenshots
 *   holds the music the app is actually for: real ID3 titles, artists, albums and lengths,
 *   including "Dernière danse" (a real accented title, not a fixture with an accent in it).
 * - three generated fixtures that exist to break a list on purpose: Arabic text, an accented
 *   title with a parenthesised suffix, and a long name with a comma.
 *
 * Real album art is not in these screenshots: the artwork component draws a gradient from the
 * title rather than loading a cover. That is a fact about the design, not about this test.
 *
 * The images land in the app's external files directory, which the workflow pulls off the
 * emulator and uploads. Nothing here asserts that a screen looks right - that is a person's
 * judgement. It asserts only that the app reached the screen without failing.
 *
 * Ordered by name so the launch frame really is a launch: the graph is process-wide, so a test
 * that leaves something playing would otherwise colour the next test's first frame.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        private const val ACCENTED_FIXTURE = "Dernière danse (Radio Edit)"

        /**
         * The Arabic fixture: the only title in the library that proves bidi rendering, and the
         * one row that sorts last and is therefore below the fold in every other frame.
         */
        private const val ARABIC_TITLE = "يا مسافر وحدك"

        /** The accented real track: present only when CI fetched the fixtures branch. */
        private const val REAL_TRACK = "Dernière danse"
        private const val REAL_TRACK_ASSET = "real-05-derniere-danse.mp3"

        private const val FOLDER = "Music/VenxScreenshots"

        /**
         * What the tests click and wait for. The real accented track when it is on the device,
         * the accented fixture when it is not - so this class runs with or without the real
         * audio, and says which it used in the log.
         */
        private var clickTarget: String = ACCENTED_FIXTURE

        @BeforeClass
        @JvmStatic
        fun seedTheDevice() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
            val context = instrumentation.targetContext
            val resolver = context.contentResolver
            resolver.delete(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
                arrayOf("$FOLDER%"),
            )
            // Whatever audio this test APK carries. The three fixtures are committed; the eight
            // real tracks are fetched from the ci-fixtures branch by the CI job, because they are
            // commercial audio and must not sit in main's history.
            val assets = (instrumentation.context.assets.list("") ?: emptyArray())
                .filter { it.endsWith(".mp3") }
                .sorted()
            check(assets.isNotEmpty()) { "the test APK carries no audio assets" }
            clickTarget = if (REAL_TRACK_ASSET in assets) REAL_TRACK else ACCENTED_FIXTURE
            assets.forEach { asset ->
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, asset)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, FOLDER)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore refused the insert for $asset")
                resolver.openOutputStream(uri)?.use { out ->
                    instrumentation.context.assets.open(asset).use { it.copyTo(out) }
                } ?: error("no output stream for $asset")
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
            }
            println("seeded ${assets.size} audio asset(s); clicking '$clickTarget'")
        }
    }

    @Test
    fun theLibraryAsItOpens() {
        waitForLibrary()
        capture("01-library.png")
    }

    @Test
    fun theLibraryOnceATrackIsPlaying() {
        waitForLibrary()
        startPlaying()
        capture("02-library-playing.png")
    }

    @Test
    fun thePlayerScreen() {
        waitForLibrary()
        openPlayer()
        capture("03-now-playing.png")
    }

    @Test
    fun thePlayerScreenPaused() {
        waitForLibrary()
        openPlayer()
        // Whichever transport state the app is in, press the other one: the frame shows the
        // result either way, and a missing control would be a real failure worth seeing.
        val pause = compose.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes()
        if (pause.isNotEmpty()) {
            compose.onAllNodesWithContentDescription("Pause")[0].performClick()
        } else {
            compose.onAllNodesWithContentDescription("Play")[0].performClick()
        }
        compose.waitForIdle()
        Thread.sleep(1_200)
        capture("04-now-playing-paused.png")
    }

    @Test
    fun thePlayerScreenSeeked() {
        waitForLibrary()
        openPlayer()
        // Tap three quarters along the seek line: the surface seeks on tap, not only on drag.
        compose.onNodeWithTag("seek-line").performTouchInput {
            click(Offset(width * 0.75f, height / 2f))
        }
        compose.waitForIdle()
        Thread.sleep(1_500)
        capture("05-now-playing-seeked.png")
    }

    /**
     * The Arabic row, captured idle, playing and paused.
     *
     * One test rather than three: its fixture is eight seconds long, so the three frames have to
     * be taken inside one playback, and the scroll into view is the slow part. The row is last in
     * the list, which is why it has never appeared in a frame.
     */
    @Test
    fun theLibraryScrolledToTheArabicRow() {
        waitForLibrary()
        scrollTheArabicRowIntoFrame()
        capture("06-library-arabic-row.png")

        compose.onAllNodes(hasText(ARABIC_TITLE, substring = true))[0].performClick()
        compose.waitForIdle()
        Thread.sleep(400)
        // The mini bar takes its height from the list when a track starts, so the row can slip
        // below the fold again. Put it back, and check the bar really is playing before the
        // frame is taken - a paused bar would make the file name a lie.
        scrollTheArabicRowIntoFrame()
        check(compose.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes().isNotEmpty()) {
            "the bar has no pause control, so '$ARABIC_TITLE' is not playing"
        }
        capture("07-library-arabic-playing.png")

        compose.onAllNodesWithContentDescription("Pause")[0].performClick()
        compose.waitForIdle()
        Thread.sleep(900)
        capture("08-library-arabic-paused.png")
    }

    /**
     * Scroll until the Arabic row is really on screen, not merely composed. A lazy list keeps a
     * row in the semantics tree while it sits just outside the viewport, which is exactly how an
     * earlier run produced a frame with no Arabic row in it.
     */
    private fun scrollTheArabicRowIntoFrame() {
        val arabic = hasText(ARABIC_TITLE, substring = true)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        try {
            compose.onAllNodes(hasScrollAction())[0].performScrollToNode(arabic)
            compose.waitForIdle()
        } catch (t: Throwable) {
            println("scroll-to-node did not reach the Arabic row (${t.message}); swiping instead")
        }
        for (attempt in 0 until 4) {
            val viewport = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().first()
            val row = compose.onAllNodes(arabic).fetchSemanticsNodes().firstOrNull()
            var onScreen = false
            if (row != null) {
                val viewTop = viewport.positionInRoot.y
                val viewBottom = viewTop + viewport.size.height
                val rowTop = row.positionInRoot.y
                val rowBottom = rowTop + row.size.height
                onScreen = rowTop >= viewTop && rowBottom <= viewBottom
            }
            if (onScreen) break
            compose.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        check(compose.onAllNodes(arabic).fetchSemanticsNodes().isNotEmpty()) {
            "the Arabic row never appeared in the list"
        }
        compose.waitForIdle()
        Thread.sleep(800)
    }

    private fun waitForLibrary() {
        // Wait for the list itself, not for a particular row: with eleven tracks the row this
        // test clicks is not guaranteed to be composed yet, and the Arabic row sorts last and is
        // certainly not. Run 23 timed out here waiting for both at once.
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(clickTarget))
        }
        compose.waitForIdle()
    }

    private fun startPlaying() {
        compose.onAllNodesWithText(clickTarget)[0].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }

    /** Library row, then the bar, which is the second place the title appears once playing. */
    private fun openPlayer() {
        startPlaying()
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().size >= 2
        }
        compose.onAllNodesWithText(clickTarget)[1].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }

    private fun capture(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "screenshots")
        dir.mkdirs()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot written: ${File(dir, name).absolutePath} (${bitmap.width}x${bitmap.height})")
    }
}
