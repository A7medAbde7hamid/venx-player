package com.venx.player.android

import android.Manifest
import android.content.ContentValues
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * What the app looks like on a running device, captured so a person can look at it instead of
 * installing it first.
 *
 * The emulator has no music, so the rows come from three tagged files this test puts into the
 * media database through the `ContentResolver` - the same path a real download takes. They are
 * generated fixtures, not anyone's music: each carries an embedded cover and a name chosen for
 * the way it can break a list (Arabic, an accent, a long title with a comma). Real album art is
 * not in these screenshots because the artwork component draws a gradient rather than loading a
 * cover, which is a fact about the design and not about the test.
 *
 * The images land in the app's external files directory, which the workflow pulls off the
 * emulator and uploads as an artifact. Nothing here asserts that a screen looks right - that is
 * a person's judgement. It asserts only that the app got to the screen without failing.
 */
class ScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        private const val ARABIC = "يا مسافر وحدك"
        private const val ACCENTED = "Dernière danse (Radio Edit)"
        private const val FOLDER = "Music/VenxScreenshots"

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
            listOf(
                "venx-arabic-title.mp3",
                "venx-accented-title.mp3",
                "venx-long-name_with-comma.mp3",
            ).forEach { asset ->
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
        compose.onAllNodesWithText(ACCENTED)[0].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        capture("02-library-playing.png")
    }

    @Test
    fun thePlayerScreen() {
        waitForLibrary()
        compose.onAllNodesWithText(ACCENTED)[0].performClick()
        compose.waitForIdle()
        // The bar is the second place that title appears once something is current.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(ACCENTED).fetchSemanticsNodes().size >= 2
        }
        compose.onAllNodesWithText(ACCENTED)[1].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        capture("03-now-playing.png")
    }

    private fun waitForLibrary() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText(ARABIC).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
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
