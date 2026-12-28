package com.venx.player.android

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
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
 *   title with a parenthesised suffix, and a long name with a comma. Two more carry pictures that
 *   exist for the artwork path: one is 600x300 so the crop can be seen rather than assumed, and
 *   one has no picture at all, so the placeholder has a file to prove itself against.
 *
 * The covers are the files' own: the artwork component reads the picture out of the tags rather
 * than drawing one, so what these frames show is art the files already carried. The only
 * placeholder on screen belongs to the fixture that deliberately has no picture.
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

        /** A fixture with no picture frame: the placeholder is the right answer for this one. */
        private const val NO_COVER_TITLE = "No Cover Art"

        /** A fixture whose picture is 600x300, so the crop can be seen rather than assumed. */
        private const val WIDE_COVER_TITLE = "Wide Cover Art"

        /**
         * A word that is in the fixtures' own titles ("Derniere danse") and a word that is in
         * none of them. The search frame is only worth looking at if the first finds something
         * and the second finds nothing.
         */
        private const val SEARCH_HIT = "danse"
        private const val SEARCH_MISS = "zzzznothing"

        /** What a loaded cover announces itself as, so art can be told from the placeholder. */
        private const val COVER_ART = "Cover art"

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
            // The notification permission too: the app asks for both from one action, so a
            // device with audio granted and notifications not granted is a state the app cannot
            // produce, and a test that left it there would be testing a system dialog.
            runCatching {
                instrumentation.uiAutomation.grantRuntimePermission(
                    instrumentation.targetContext.packageName,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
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
        // The platform title bar is what printed the app's name above every screen. It is gone by
        // theme, and this is the check that keeps it gone: no native view in the window may be
        // showing the app's name. Compose text is not a TextView, so anything this finds is chrome
        // the platform drew around the app.
        val platformTexts = nativeTexts(compose.activity.window.decorView)
        check(platformTexts.none { it.contains("Venx Player") }) {
            "the platform chrome is printing the app's name again: $platformTexts"
        }
        // The covers are read out of the files, so a run where none loaded would otherwise
        // capture a screen full of placeholders and call it evidence.
        waitForCoverArt()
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
        scrollRowIntoFrame(ARABIC_TITLE)
        capture("06-library-arabic-row.png")

        compose.onAllNodes(hasText(ARABIC_TITLE, substring = true))[0].performClick()
        compose.waitForIdle()
        Thread.sleep(400)
        // The mini bar takes its height from the list when a track starts, so the row can slip
        // below the fold again. Put it back, and check the bar really is playing before the
        // frame is taken - a paused bar would make the file name a lie.
        scrollRowIntoFrame(ARABIC_TITLE)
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
     * Scroll until [title]'s row is really on screen, not merely composed. A lazy list keeps a row
     * in the semantics tree while it sits just outside the viewport, which is exactly how an
     * earlier run produced a frame with no Arabic row in it.
     */
    private fun scrollRowIntoFrame(title: String) {
        val matcher = hasText(title, substring = true)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        try {
            compose.onAllNodes(hasScrollAction())[0].performScrollToNode(matcher)
            compose.waitForIdle()
        } catch (t: Throwable) {
            println("scroll-to-node did not reach '$title' (${t.message}); swiping instead")
        }
        for (attempt in 0 until 4) {
            val viewport = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().first()
            val row = compose.onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()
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
        check(compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) {
            "'$title' never appeared in the list"
        }
        compose.waitForIdle()
        Thread.sleep(800)
    }

    /**
     * The placeholder as the exception: a file with no picture keeps the gradient and the note,
     * beside rows that now carry their own covers.
     */
    @Test
    fun theLibraryWithoutACover() {
        waitForLibrary()
        scrollRowIntoFrame(NO_COVER_TITLE)
        capture("09-library-no-art.png")
        openPlayer(NO_COVER_TITLE)
        capture("10-now-playing-no-art.png")
    }

    /** A 600x300 picture cropped to the square: the circle in it has to stay a circle. */
    @Test
    fun thePlayerScreenWithAWideCover() {
        waitForLibrary()
        scrollRowIntoFrame(WIDE_COVER_TITLE)
        openPlayer(WIDE_COVER_TITLE)
        capture("11-now-playing-wide-cover.png")
    }

    /**
     * The library with a query in it: the rows narrow, and the header reads "2 of 9" rather than
     * "2 tracks", because a bare count under an active query reads as the size of the library.
     * With no query it is still the plain count.
     */
    @Test
    fun theLibraryWithASearch() {
        waitForLibrary()
        compose.onNode(hasSetTextAction()).performTextInput(SEARCH_HIT)
        compose.waitForIdle()
        Thread.sleep(800)
        capture("12-library-search.png")
    }

    /**
     * A query that matches nothing. Its own frame because it is its own state: a person who sees
     * "No music yet" after typing will think their library is gone.
     */
    @Test
    fun theLibraryWithASearchThatMatchesNothing() {
        waitForLibrary()
        compose.onNode(hasSetTextAction()).performTextInput(SEARCH_MISS)
        compose.waitForIdle()
        Thread.sleep(800)
        capture("13-library-search-nothing.png")
    }

    /**
     * S4, the queue: the rows that will play, in the order they will play, opened from the player
     * and scrolled to the row that is playing.
     */
    @Test
    fun theQueueScreen() {
        openPlayer()
        compose.onNodeWithContentDescription("Queue").performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        capture("14-queue.png")
    }

    /**
     * AC-16 on screen: the row that was playing is taken out, the row that follows becomes current,
     * and the player is still playing. The frame after the tap is the evidence a person can read
     * without the log.
     */
    @Test
    fun theQueueAfterRemovingThePlayingRow() {
        openPlayer()
        compose.onNodeWithContentDescription("Queue").performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        compose.onNodeWithContentDescription("Remove " + clickTarget + " from the queue").performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        capture("15-queue-after-remove.png")
    }

    /** A cover is read off the device's own files, so a run that loaded none is a failure. */
    private fun waitForCoverArt() {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithContentDescription(COVER_ART).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Every string a native view in this window is showing. Used to catch platform chrome. */
    private fun nativeTexts(view: android.view.View): List<String> {
        val found = mutableListOf<String>()
        if (view is android.widget.TextView && view.visibility == android.view.View.VISIBLE) {
            view.text?.toString()?.takeIf { it.isNotBlank() }?.let { found += it }
        }
        if (view is android.view.ViewGroup) {
            for (index in 0 until view.childCount) found += nativeTexts(view.getChildAt(index))
        }
        return found
    }

    private fun waitForLibrary() {
        // Wait for the list itself, not for a particular row: there are more rows than fit on the
        // screen, so the row a test clicks is not guaranteed to be composed yet, and the Arabic row
        // sorts last and is certainly not. Run 23 timed out here waiting for both at once.
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(clickTarget))
        }
        compose.waitForIdle()
    }

    private fun startPlaying(target: String = clickTarget) {
        compose.onAllNodesWithText(target)[0].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }

    /** Library row, then the bar, which is the second place the title appears once playing. */
    private fun openPlayer(target: String = clickTarget) {
        startPlaying(target)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(target).fetchSemanticsNodes().size >= 2
        }
        compose.onAllNodesWithText(target)[1].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir, "screenshots")
        dir.mkdirs()
        // The whole screen, not the Compose root. The root is the app's content alone, so a frame
        // taken from it cannot show anything the platform draws around it - which is how a title
        // bar carrying the app's name survived every screenshot here and was found on the owner's
        // phone instead.
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
            ?: error("the device refused a screenshot for $name")
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot written: ${File(dir, name).absolutePath} (${bitmap.width}x${bitmap.height})")
    }
}
