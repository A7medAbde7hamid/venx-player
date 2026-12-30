package com.venx.player.diag

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The report's shape, and the one rule it has to keep: a person can send it without sending his
 * music with it.
 */
class DiagnosticsTest {

    private fun facts(crash: String? = null) = DiagnosticsFacts(
        appVersion = "0.3.0",
        appBuild = "12",
        androidRelease = "13",
        androidSdk = 33,
        device = "samsung SM-A235F",
        libraryTracks = 611,
        libraryMissing = 2,
        theme = "AMOLED",
        language = "ENGLISH",
        motionReduced = true,
        lastErrorCode = "NETWORK",
        lastCrash = crash,
    )

    @Test
    fun aReportNamesTheAppThePhoneAndTheShapeOfTheLibrary() {
        val text = renderDiagnostics(facts())
        assertTrue(text.contains("0.3.0"))
        assertTrue(text.contains("SDK 33"))
        assertTrue(text.contains("samsung SM-A235F"))
        assertTrue(text.contains("611 tracks, 2 missing"))
    }

    @Test
    fun aLibraryWithNothingMissingSaysNothingAboutMissing() {
        val text = renderDiagnostics(facts().copy(libraryMissing = 0))
        assertTrue(text.contains("611 tracks"))
        assertFalse("a zero the app did not check for is not reported", text.contains("missing"))
        assertTrue(text.contains("AMOLED"))
        assertTrue(text.contains("last error: NETWORK"))
        assertTrue(text.contains("last crash: none recorded"))
    }

    @Test
    fun aPathInACrashIsRemovedAndTheCrashSurvives() {
        val crash = """
            java.lang.IllegalStateException: cannot open /storage/emulated/0/Music/Private/Artist - Song.mp3
                at com.venx.player.android.Media3AudioEngine.prepare(Media3AudioEngine.kt:88)
        """.trimIndent()
        val text = renderDiagnostics(facts(crash))
        assertFalse("the folder and the song are not in the report", text.contains("Private"))
        assertFalse("nor the file name", text.contains("Artist - Song"))
        assertTrue("the marker is where they were", text.contains("<path removed>"))
        assertTrue("the crash itself survives", text.contains("IllegalStateException"))
        assertTrue("and so does the frame that threw it", text.contains("Media3AudioEngine.prepare"))
    }

    @Test
    fun aContentUriIsRemovedToo() {
        val crash = "java.io.IOException: open failed: content://media/external/audio/media/4211"
        val text = renderDiagnostics(facts(crash))
        assertFalse(text.contains("content://"))
        assertFalse("the media id is gone with it", text.contains("4211"))
    }

    @Test
    fun theReportSaysNoneRatherThanNothingWhenThereIsNoError() {
        val text = renderDiagnostics(facts().copy(lastErrorCode = null))
        assertTrue(text.contains("last error: none"))
    }
}
