package com.venx.player.android

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The scan, against a real media database.
 *
 * `MainActivityLaunchTest` proves the app opens; this proves what it opens *onto*. The
 * emulator has no music and the permission dialog is a system window a test cannot answer,
 * so both halves are supplied here: the permission is granted through `UiAutomation` (the
 * same call `GrantPermissionRule` makes, without the extra dependency) and the files are
 * inserted into `MediaStore` through the `ContentResolver`, which is the path a real download
 * takes. The bytes are the tone the contract suite already carries.
 *
 * What this proves: rows in the media database become tracks in the list, a non-ASCII title
 * survives the query and the mapping, a file that is deleted stops being listed, and a track's
 * address is the one the engine opens. What it does not prove: a vendor's media database (this
 * is AOSP on API 34), the real permission dialog, or playback.
 *
 * The denied case is not here. Revoking a runtime permission kills the process it is revoked
 * from, and instrumentation runs inside the app's process, so asking for a revoke from inside a
 * test kills the test run - it did, on the first CI run of this class, and the log said only
 * "Process crashed". It lives in [LibraryScanDeniedTest], which the workflow runs in its own
 * invocation after `adb shell pm revoke`, so the permission is gone before the app starts.
 */
class LibraryScanTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val resolver: ContentResolver get() = context.contentResolver
    private val folder = "${Environment.DIRECTORY_MUSIC}/VenxTest"

    @Before
    fun grantAndClean() {
        grant()
        deleteFixtures()
    }

    @After
    fun removeFixtures() {
        deleteFixtures()
    }

    @Test
    fun theScanListsWhatTheMediaDatabaseHolds() = runBlocking {
        val arabic = "يا مسافر وحدك.wav"
        val plain = "venx-scan-fixture-a.wav"
        val second = "venx-scan-fixture-b.wav"
        listOf(arabic, plain, second).forEach { insertFixture(it) }

        val tracks = MediaStoreLibrary.scan(context)

        val titles = tracks.map { it.title }
        assertTrue("the Arabic-named file is listed as itself, not mangled: $titles",
            titles.contains(arabic.removeSuffix(".wav")))
        assertTrue("the first plain fixture is listed", titles.contains(plain.removeSuffix(".wav")))
        assertTrue("the second plain fixture is listed", titles.contains(second.removeSuffix(".wav")))
    }

    @Test
    fun aFileRemovedFromTheDeviceStopsBeingListed() = runBlocking {
        val first = "venx-scan-removal-a.wav"
        val second = "venx-scan-removal-b.wav"
        insertFixture(first)
        val doomed = insertFixture(second)

        assertTrue("both are listed before the delete",
            MediaStoreLibrary.scan(context).map { it.title }
                .containsAll(listOf(first.removeSuffix(".wav"), second.removeSuffix(".wav"))))

        assertEquals("the row is deleted", 1, resolver.delete(doomed, null, null))

        val after = MediaStoreLibrary.scan(context).map { it.title }
        assertTrue("the deleted file is gone", !after.contains(second.removeSuffix(".wav")))
        assertTrue("the other file is still there", after.contains(first.removeSuffix(".wav")))
    }

    @Test
    fun aTrackCarriesTheAddressTheEngineOpens() = runBlocking {
        insertFixture("venx-scan-address.wav")
        val track: Track = MediaStoreLibrary.scan(context)
            .first { it.title == "venx-scan-address" }
        assertTrue("the address is a media content uri, which is what the engine opens: ${track.relPath}",
            track.relPath.startsWith("content://media/"))
        assertTrue("the id is the media id", track.id.raw.startsWith("media:"))
    }

    @Test
    fun aMixedScriptTitleAndAFileWithNoArtistTagSurviveTheRealMediaProvider() = runBlocking {
        // The two strings that come from the device rather than from us: a title that mixes
        // Latin and Arabic, and a file whose tags carry no artist at all. The second is where
        // MediaProvider's "<unknown>" literal appears, and the list must not grow an artist
        // by that name.
        val mixed = "Fairuz - يا مسافر.wav"
        insertFixture(mixed)

        val track = MediaStoreLibrary.scan(context)
            .first { it.title == mixed.removeSuffix(".wav") }

        assertEquals("the mixed title is kept exactly", mixed.removeSuffix(".wav"), track.title)
        assertNull(
            "a file with no artist tag has no artist, not one called <unknown>: '${track.artist}'",
            track.artist,
        )
    }

    private fun grant() = instrumentation.uiAutomation
        .grantRuntimePermission(context.packageName, Manifest.permission.READ_MEDIA_AUDIO)
        .also {
            // Granted with the library permission, because that is how the app asks; see
            // ScreenshotTest for why a half-granted device is not a state worth testing.
            runCatching {
                instrumentation.uiAutomation.grantRuntimePermission(
                    context.packageName,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            }
        }

    /** Inserts a playable file into the media database and returns its row. */
    private fun insertFixture(displayName: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("MediaStore refused the insert for $displayName")
        resolver.openOutputStream(uri)?.use { out ->
            instrumentation.context.assets.open("contract-tone.wav").use { it.copyTo(out) }
        } ?: error("no output stream for $displayName")
        resolver.update(uri, ContentValues().apply {
            put(MediaStore.Audio.Media.IS_PENDING, 0)
        }, null, null)
        return uri
    }

    private fun deleteFixtures() {
        resolver.delete(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?",
            arrayOf("$folder%"),
        )
    }
}
