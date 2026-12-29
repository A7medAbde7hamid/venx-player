package com.venx.player.android

import android.graphics.Bitmap
import android.os.Environment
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
 */
object Frames {

    fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
            "screenshots",
        )
        dir.mkdirs()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
            ?: error("the device refused a screenshot for $name")
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("screenshot written: ${File(dir, name).absolutePath} (${bitmap.width}x${bitmap.height})")
    }
}
