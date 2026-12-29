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
     * Documents rather than Music, and the reason is the platform's: a non-media file - which is
     * exactly what a lyric sidecar is - may only be inserted into Download or Documents. Run 79
     * proved it the hard way: "Primary directory Music not allowed for content://media/external/
     * file; allowed directories are [Download, Documents]". The audio would go anywhere; the
     * lyrics beside it would not.
     */
    const val FOLDER = "Documents/VenxScreenshots"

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

    /**
     * A lyric sidecar beside the fixture whose audio file is [assetBase] + ".mp3".
     *
     * Written through MediaStore.Files, not as a plain file, because that is the route the app
     * itself has to take on a modern phone: a `.lrc` beside a song is not a media item, so a
     * direct listing of shared storage does not see it and the media database does.
     */
    fun seedLyrics(assetBase: String, text: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val values = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, "$assetBase.lrc")
            put(MediaStore.Files.FileColumns.MIME_TYPE, "text/plain")
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, FOLDER)
            put(MediaStore.Files.FileColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(collection, values)
            ?: error("MediaStore refused the lyric sidecar for $assetBase")
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("no output stream for the lyric sidecar")
        context.contentResolver.update(
            uri,
            ContentValues().apply { put(MediaStore.Files.FileColumns.IS_PENDING, 0) },
            null,
            null,
        )
        println("seeded lyric sidecar $assetBase.lrc")
    }
}
