package com.venx.player.android

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * The slice's first real execution: does the app open?
 *
 * Everything in P1-C7 up to this point was compiled, never run - there is no device on
 * the build machine and the contract suite drives the engine, not the app. This starts
 * the real activity on the emulator, which is where the launch order (AppGraph.start),
 * the engine's construction on its own looper, the file store read and the Compose
 * content all happen for the first time together. It asserts the activity came up and
 * is not finishing; a crash in any of that fails it.
 *
 * It does not assert anything about the library: an emulator has no music, and the
 * permission dialog is a system window this test cannot answer.
 */
class MainActivityLaunchTest {

    @Test
    fun theAppOpensAndStaysOpen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        assertNotNull("the launcher activity starts", activity)
        assertFalse("the activity is not finishing on launch", activity.isFinishing)
        instrumentation.waitForIdleSync()
        assertFalse("the activity is still not finishing once idle", activity.isFinishing)
    }
}
