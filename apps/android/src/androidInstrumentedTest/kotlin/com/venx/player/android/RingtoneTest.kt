package com.venx.player.android

import android.content.ContentUris
import android.provider.MediaStore
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.theme.VenxTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * Set as ringtone: the copy half, and the row that offers it.
 *
 * The half a test cannot prove here is the default ringtone itself, because that needs
 * `WRITE_SETTINGS`, which only a person can grant. So the test asserts the copy - the song is in
 * the phone's Ringtones collection, marked as a ringtone and not as music - and that a phone
 * without the permission gets the answer that sends the person to the one screen that grants it,
 * rather than a silent failure.
 */
class RingtoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun theSongIsCopiedIntoRingtonesAndMarkedAsOne() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val setter = RingtoneSetter(context)
        val bytes = ByteArray(2048) { 0x20 }
        val outcome = setter.set(ByteArrayInputStream(bytes), "venx-test-ringtone.mp3", "audio/mpeg")

        val uri = when (outcome) {
            is RingtoneSetter.Outcome.Done -> outcome.uri
            is RingtoneSetter.Outcome.NeedsPermission -> outcome.uri
            else -> error("the copy did not happen: $outcome")
        }
        try {
            val resolver = context.contentResolver
            val id = ContentUris.parseId(uri)
            resolver.query(
                ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                arrayOf(
                    MediaStore.Audio.Media.IS_RINGTONE,
                    MediaStore.Audio.Media.IS_MUSIC,
                    MediaStore.Audio.Media.RELATIVE_PATH,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                assertTrue("the row is there", cursor.moveToFirst())
                assertEquals("it is marked as a ringtone", 1, cursor.getInt(0))
                assertEquals("and not as music, so no player lists it twice", 0, cursor.getInt(1))
                assertNotNull("it lives in a folder", cursor.getString(2))
                assertTrue(
                    "under Ringtones, got ${cursor.getString(2)}",
                    cursor.getString(2).contains("Ringtones", ignoreCase = true),
                )
            }
            // Without WRITE_SETTINGS the answer is the permission, not a failure: the copy is
            // done and the next press after the person grants it finishes the job.
            if (!setter.canSetDefault()) {
                assertTrue(
                    "a phone without WRITE_SETTINGS answers NeedsPermission, got $outcome",
                    outcome is RingtoneSetter.Outcome.NeedsPermission,
                )
            }
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }

    @Test
    fun theRowMenuOffersIt() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = listOf(
                            Track(
                                id = TrackId("r1"),
                                title = "Dernière danse",
                                relativePath = "content://media/audio/r1",
                                duration = DurationMs(215_000L),
                                addedAt = 0L,
                                artist = "Indila",
                                album = "Mini World",
                            ),
                        ),
                        currentTrackId = null,
                        playing = false,
                        librarySize = 1,
                    ),
                    onSetRingtone = {},
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithText("Dernière danse").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("Set as ringtone").assertIsDisplayed()
        Frames.capture("48-set-ringtone.png")
    }
}
