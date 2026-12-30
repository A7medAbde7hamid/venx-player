package com.venx.player.android

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.venx.player.model.AppSettings
import com.venx.player.model.LanguageChoice
import com.venx.player.model.ThemeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The export on a real device: the file is written, it says what the app is, and it carries
 * nothing of his.
 *
 * What it does not test is the share sheet, because a chooser is a system window and a test that
 * taps one proves the platform works. It tests the half that is this app's: the file the sheet
 * would carry, and the grant that lets exactly that file be read and nothing beside it.
 */
class DiagnosticsExportTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun facts() = DiagnosticsExport.facts(
        context = context,
        settings = AppSettings(
            theme = ThemeChoice.AMOLED,
            language = LanguageChoice.ENGLISH,
            reduceMotion = true,
        ),
        libraryTracks = 611,
        libraryMissing = 0,
        lastErrorCode = "NETWORK",
    )

    @Test
    fun theReportIsWrittenAndSaysWhatThisBuildAndThisPhoneAre() {
        val file = DiagnosticsExport.write(context, facts())
        val text = file.readText()

        assertTrue("the file exists where the share sheet is pointed", file.isFile)
        assertTrue(text.startsWith("Venx Player diagnostics"))
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        assertTrue("the build is named", text.contains(packageInfo.versionName!!))
        assertTrue("the Android version is named", text.contains("SDK ${android.os.Build.VERSION.SDK_INT}"))
        assertTrue("the library shape is named", text.contains("611 tracks"))
        assertTrue("the choices in force are named", text.contains("AMOLED"))
        assertTrue(text.contains("reduced"))
        assertTrue("the last error is named", text.contains("last error: NETWORK"))
    }

    @Test
    fun theReportCarriesNoPathFromThisPhone() {
        val text = DiagnosticsExport.write(context, facts()).readText()
        assertFalse("no absolute path to his storage", text.contains("/storage/"))
        assertFalse("no path into this app's own data", text.contains(context.filesDir.absolutePath))
        assertFalse("no cache path either", text.contains(context.cacheDir.absolutePath))
    }

    @Test
    fun theProviderHandsOutTheReportAndRefusesEverythingElse() {
        val file = DiagnosticsExport.write(context, facts())
        val authority = context.packageName + ".diagnostics"
        val uri = FileProvider.getUriForFile(context, authority, file)

        assertEquals("content", uri.scheme)
        assertEquals(authority, uri.authority)
        val through = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        assertEquals("what the sheet would send is the file that was written", file.readText(), through)

        // A file outside the one configured directory must not be shareable by the same grant:
        // the paths file is the whole security boundary of this feature.
        val outside = File(context.filesDir, "not-for-sharing.txt").apply { writeText("private") }
        var refused = false
        try {
            FileProvider.getUriForFile(context, authority, outside)
        } catch (expected: IllegalArgumentException) {
            refused = true
        } finally {
            outside.delete()
        }
        assertTrue("a file outside the diagnostics cache has no URI", refused)
    }
}
