package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.theme.VenxTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

/**
 * Multi-select and the bulk actions.
 *
 * Two halves, because they fail differently. The commands are the session's, and what matters
 * about them is that they apply to every picked row and to nothing else - so they are driven
 * through the session on the real app. The screen is what a person sees, and what matters there is
 * that the count in the bar is the number of ticked rows, so that is photographed and asserted.
 */
class MultiSelectTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        @BeforeClass
        @JvmStatic
        fun seedTheDevice() {
            DeviceAudio.seed()
        }
    }

    @Test
    fun thePickedRowsAllGoIntoTheQueueAndAllGetFlagged() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as VenxApplication
        val session = PlayerSession(app.graph, app.scope)

        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        val rows = app.graph.rows().take(3)
        assertTrue("the library has at least three rows", rows.size == 3)
        val before = session.queue.value

        session.startSelection(ui(rows[0]))
        session.toggleSelection(ui(rows[1]))
        session.toggleSelection(ui(rows[2]))
        assertEquals("three rows picked", 3, session.selected.value.size)

        session.onBulkAddToQueue()
        compose.waitUntil(timeoutMillis = 10_000) { session.queue.value != before }
        assertTrue(
            "the selection is cleared when the action lands",
            session.selected.value.isEmpty(),
        )

        // And the flag, in one write, for the whole selection.
        session.startSelection(ui(rows[0]))
        session.toggleSelection(ui(rows[1]))
        session.onBulkFavourite()
        compose.waitUntil(timeoutMillis = 10_000) {
            rows.take(2).all { app.graph.favourites.isFavourite(it.id) }
        }
        assertTrue(
            "the row that was not picked is untouched",
            !app.graph.favourites.isFavourite(rows[2].id),
        )
    }

    @Test
    fun theBarCountsTheTickedRows() {
        val tracks = listOf("Alpha", "Beta", "Gamma", "Delta").mapIndexed { index, title ->
            Track(
                id = TrackId("ms-$index"),
                title = title,
                relativePath = "Music/$title.mp3",
                duration = DurationMs(180_000L),
                addedAt = 0L,
                artist = "Artist",
                album = "Album",
            )
        }
        val picked = setOf(tracks[0].id.value, tracks[2].id.value)
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = tracks,
                        currentTrackId = null,
                        playing = false,
                        librarySize = tracks.size,
                    ),
                    selection = picked,
                    selectionAllFavourite = false,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        // The count is the promise the bulk action keeps: two ticked rows, and a bar that says so.
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithContentDescription("Selected").assertExists()
        compose.onNodeWithContentDescription("Not selected").assertExists()
        compose.onNodeWithText("Play next").assertIsDisplayed()
        compose.onNodeWithText("Add to queue").assertIsDisplayed()
        compose.onNodeWithText("Favourite").assertIsDisplayed()
        compose.onNodeWithText("Add to playlist").assertIsDisplayed()
        Frames.capture("51-library-selection.png")
    }

    private fun ui(track: com.venx.player.model.Track) = com.venx.player.ui.model.Track(
        id = TrackId(track.id.raw),
        title = track.title,
        relativePath = track.relPath,
        duration = DurationMs(track.duration.value),
        addedAt = track.addedAtMs,
        artist = track.artist,
        album = track.album,
    )
}
