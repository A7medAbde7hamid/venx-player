package com.venx.player.android

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a scan does when the app has not been given the audio permission.
 *
 * This is its own class, run in its own invocation, because of what a revoke does: revoking a
 * runtime permission kills the process it is revoked from, and instrumentation runs inside the
 * app's process. Asking for the revoke from inside a test therefore kills the test run - it
 * happened on the first CI run, and all the log said was "Process crashed". So the workflow
 * revokes with `adb shell pm revoke` between two invocations, the permission is already gone
 * when this process starts, and nothing here has to kill anything.
 *
 * The precondition is asserted rather than assumed: if the permission is somehow held, this
 * test fails with the reason instead of passing on a scan that had every right to return rows.
 */
class LibraryScanDeniedTest {

    @Test
    fun withoutThePermissionTheScanIsEmptyAndDoesNotThrow() = runBlocking {
        // This class only means something in the invocation the workflow runs after revoking the
        // permission. In a full-suite run - the adapter-mutation job runs every class in one
        // process - another test has already granted it, and failing here would report a revoke
        // that never happened as a product failure. So the test says where it runs and is skipped
        // everywhere else; the dedicated invocation still asserts the precondition.
        org.junit.Assume.assumeTrue(
            "runs only in the invocation that follows the permission being revoked",
            InstrumentationRegistry.getArguments().getString("deniedRun") == "true",
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val granted = context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        assertFalse(
            "this case only means something while the permission is not held - the workflow " +
                "revokes it before this run, so a grant here means the revoke did not happen",
            granted,
        )

        val tracks = MediaStoreLibrary.scan(context)

        assertTrue(
            "a scan without the permission is an empty list, not an exception: $tracks",
            tracks.isEmpty(),
        )
    }
}
