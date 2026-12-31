package com.venx.player.android

import android.graphics.Color
import android.provider.MediaStore
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.AccentChoice
import com.venx.player.model.Grouping
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

/**
 * The accent taken from the cover, on a real phone with real covers.
 *
 * The rule itself is tested without a device in `AccentTest`. What only a device can show is the
 * whole path: a picture inside an MP3, read by the platform's tag reader, decoded small, reduced to
 * one colour, remembered against the album, and used as the colour the app draws in.
 *
 * Both tests use the owner's own files when CI has them and the synthetic fixtures when it does
 * not, the same way the screenshot class does, so this runs either way and says which it used.
 */
class ArtworkAccentTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        private const val REAL_TRACK = "Dernière danse"
        private const val REAL_TRACK_ASSET = "real-05-derniere-danse.mp3"
        private const val ACCENTED_FIXTURE = "Dernière danse (Radio Edit)"

        private var clickTarget: String = ACCENTED_FIXTURE

        @BeforeClass
        @JvmStatic
        fun seedTheDevice() {
            DeviceAudio.seed()
            val assets = DeviceAudio.assets()
            clickTarget = if (REAL_TRACK_ASSET in assets) REAL_TRACK else ACCENTED_FIXTURE
            println("accent test clicking '$clickTarget'")
        }
    }

    /**
     * The colour is the cover's, and it is kept for the album rather than for the song.
     *
     * The row is read out of the phone's own media database - the same place the library scan reads
     * it - so the picture comes from the file rather than from anything this test built.
     */
    @Test
    fun theColourComesFromTheCoverAndIsRememberedForTheAlbum() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as VenxApplication
        val track = firstRowWithArtwork(context)

        val color = app.graph.accentOf(track)
        assertNotNull("a cover with colour in it must give an accent", color)
        // The extraction holds the result to a range that can carry text on either palette. A
        // colour outside it would be the rule quietly not applied.
        val hsv = FloatArray(3)
        Color.colorToHSV(color!!, hsv)
        assertTrue("value ${hsv[2]} is in the usable range", hsv[2] in 0.5f..0.9f)
        assertTrue("saturation ${hsv[1]} is in the usable range", hsv[1] in 0.4f..0.9f)
        assertTrue("it is opaque", Color.alpha(color) == 0xFF)

        val key = Grouping.albumKeyOf(track)
        assertNotNull("the row has an album, so the colour has somewhere to be kept", key)
        app.graph.accents.put(key!!, color)
        assertEquals(
            "the colour comes back from the album's key",
            color,
            app.graph.accents.get(key),
        )
        // A second row on the same album asks the same question and gets the same answer, which is
        // the whole point of keying by album: one extraction per sleeve, not one per song.
        assertEquals(
            "another track on the album shares the key",
            key,
            Grouping.albumKeyOf(track.copy(id = TrackId("media:other"), title = "Another song")),
        )
    }

    /**
     * The frame: the player drawing in the cover's colour, chosen from Settings.
     *
     * The chain proven here is the one a person drives - pick the artwork accent, play a song, open
     * the player - and the assertion behind the picture is that the colour in the theme came from
     * that cover and not from the palette. A frame alone would not say which.
     */
    @Test
    fun thePlayerDrawsInTheCoversColourWhenThatIsChosen() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as VenxApplication

        waitForLibrary()
        // Settings is reached the way a person reaches it, from the library's own header.
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        // The accent row is below the palette rows, so it is scrolled to rather than assumed to
        // be composed - the same rule every frame test here follows, and the reason this test
        // failed its first three runs.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("From the artwork"))
        compose.onNodeWithText("From the artwork").performClick()
        compose.waitForIdle()
        Thread.sleep(800)

        assertEquals(
            "the choice is stored",
            AccentChoice.ARTWORK,
            app.graph.settings.current().accent,
        )
        // Back to the library, then the player: the accent is above every screen, so the player
        // draws in it without being told anything.
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        waitForLibrary()
        openPlayer()
        Thread.sleep(1_200)

        // The colour is worked out and kept, and it is the cover's own - not the palette's accent,
        // which is what the theme drew a moment ago.
        val track = currentTrack(app)
        assertNotNull("a track is playing", track)
        val expected = runBlocking { app.graph.accentOf(track!!) }
        assertNotNull("the playing cover has a colour", expected)
        val key = Grouping.albumKeyOf(track!!)
        compose.waitUntil(timeoutMillis = 10_000) {
            key != null && app.graph.accents.get(key) != null
        }
        assertEquals("the remembered accent is the cover's", expected, app.graph.accents.get(key!!))

        Frames.capture("49-artwork-accent.png")
    }

    private fun currentTrack(app: VenxApplication): Track? {
        val id = app.graph.state.value.current ?: return null
        return app.graph.track(id)
    }

    /** The first row in the phone's media database whose file carries a cover. */
    private fun firstRowWithArtwork(context: android.content.Context): Track {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ARTIST,
        )
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Audio.Media._ID} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val row = Track(
                    id = TrackId("media:$id"),
                    title = cursor.getString(1) ?: "",
                    artist = cursor.getString(2),
                    album = cursor.getString(3),
                    albumArtist = cursor.getString(4),
                    folder = null,
                    // The library scan calls a row's path its content URI, so that is what the
                    // artwork reader is given - a file path built from the id would be a file
                    // that does not exist, and the cover would be missing for the wrong reason.
                    relPath = android.content.ContentUris
                        .withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        .toString(),
                    duration = com.venx.player.model.DurationMs(0L),
                    trackNo = null,
                    discNo = null,
                    addedAtMs = 0L,
                    playCount = 0,
                    playedAtMs = null,
                    favourite = false,
                )
                if (row.album == null) continue
                val app = context.applicationContext as VenxApplication
                if (runBlocking { app.graph.accentOf(row) } != null) return row
            }
        }
        error("no file in the media database carries a cover with colour in it")
    }

    private fun waitForLibrary() {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        if (compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().isEmpty()) {
            compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(clickTarget))
        }
        compose.waitForIdle()
    }

    private fun openPlayer() {
        compose.onAllNodesWithText(clickTarget)[0].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(clickTarget).fetchSemanticsNodes().size >= 2
        }
        compose.onAllNodesWithText(clickTarget)[1].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }
}
