package com.venx.player.android

import android.Manifest
import android.content.ContentValues
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry

/**
 * The audio the frames are taken on, put on the device by whichever test needs it.
 *
 * This lived inside ScreenshotTest, which meant every other test that wanted a library was
 * relying on ScreenshotTest having run first. That worked only because the instrumented job
 * passes an explicit class list with the screenshots early - the adapter-mutation job runs the
 * same suite with no list, the order changed, and the cold-start test found an empty device and
 * failed for a reason that had nothing to do with what it was testing. A test that needs a
 * library now seeds one, and the seeding lives in one place instead of two.
 */
object DeviceAudio {

    /**
     * Where the fixtures are written, so a run can clear out the last one.
     *
     * Music, because that is where audio may go: the audio collection's primary directories are
     * the media ones, and a run that put audio under Documents failed thirteen tests with
     * "Primary directory Documents not allowed for content://media/external/audio/media".
     *
     * The lyric sidecar is the mirror image of the same rule - a text file may only go into
     * Download or Documents - so it lives in [SIDECAR_FOLDER] instead. That split is not a test
     * convenience, it is the platform fact the folder grant exists for: on a phone a `.lrc` gets
     * beside its song by USB or a file manager, and an app can only read it there through a tree
     * the person granted. See the comment on `LyricsFolder`.
     */
    const val FOLDER = "Music/VenxScreenshots"

    /** Where a text sidecar may be written: the one place a non-media file is allowed. */
    const val SIDECAR_FOLDER = "Documents/VenxScreenshots"

    /** The audio this test APK carries: three fixtures committed, more fetched by CI. */
    fun assets(): List<String> =
        (InstrumentationRegistry.getInstrumentation().context.assets.list("") ?: emptyArray())
            .filter { it.endsWith(".mp3") }
            .sorted()

    /**
     * Grants the permissions the app asks for and copies every asset into MediaStore through the
     * ContentResolver - the same path a real download takes, so the scanner sees them the way it
     * sees a person's own music.
     */
    fun seed() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(
                instrumentation.targetContext.packageName,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        }
        // The notification permission too: the app asks for both from one action, so a device
        // with audio granted and notifications not granted is a state the app cannot produce.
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

        val assets = assets()
        check(assets.isNotEmpty()) { "the test APK carries no audio assets" }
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
        println("seeded ${assets.size} audio asset(s)")
    }
}
