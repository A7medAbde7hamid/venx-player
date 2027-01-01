package com.venx.player.android

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

/**
 * A frame of the screen as a person sees it, written where the workflow pulls it from.
 *
 * The whole screen, not the Compose root. The root is the app's content alone, so a frame taken
 * from it cannot show anything the platform draws around it - which is how a title bar carrying
 * the app's name survived every screenshot here and was found on the owner's phone instead.
 *
 * Two test classes take frames now: the one that drives the real app, and the one that renders a
 * screen on its own. They write to the same place, so this lives here rather than in either.
 *
 * **Two places, deliberately.** The app's own pictures directory is the obvious one and it has a
 * fault that cost this project a frame on every slice for a day: it goes away with the app, and
 * the instrumented run uninstalls the app at the end. A frame written only there is a frame that
 * exists for as long as the test process does. So the same bytes are also put in the phone's
 * Downloads collection, which belongs to the person and not to the app, and which the workflow
 * pulls from. If one of the two works, the frame comes back.
 */
object Frames {

    /** Where the workflow looks for frames that outlive the app. */
    const val DOWNLOADS_FOLDER = "venx-frames"

    fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
            ?: error("the device refused a screenshot for $name")

        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
            "screenshots",
        )
        dir.mkdirs()
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // The copy that survives the uninstall. MediaStore rather than a path, because writing
        // into Downloads by path needs a permission no app should have to ask for.
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "image/png")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_FOLDER")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching {
            context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        }.getOrNull()
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
        }
        println(
            "screenshot written: ${File(dir, name).absolutePath} (${bitmap.width}x${bitmap.height}), " +
                "downloads copy: ${uri ?: "not written"}",
        )
    }
}
