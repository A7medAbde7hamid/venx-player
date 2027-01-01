package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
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
        // The activity's own session, not a second one. A fresh PlayerSession has an empty
        // library list until something scans into it, so a bulk action through it would find no
        // rows and do nothing at all - which is exactly how this test failed the first time it
        // ran: a ten-second wait on a queue that could never grow, and a green-looking screen.
        val session = compose.activity.session

        compose.waitUntil(timeoutMillis = 30_000, conditionDescription = "the library list is on screen") {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()

        // The rows come from the session's own library, not from the graph's remembered tracks:
        // a bulk action filters the ids it was given against the session's list, so a track the
        // graph knows about but this scan did not list would be picked and then silently dropped,
        // and the action would apply to fewer rows than the bar promised.
        // And not already flagged, because this class shares a process with the rest of the suite
        // in the adapter-mutation job: a row an earlier class favourited would make the "not
        // picked" half of this test prove nothing.
        val rows = (session.library.value as? LibraryUiState.Populated)?.tracks
            .orEmpty()
            .filterNot { app.graph.favourites.isFavourite(com.venx.player.model.TrackId(it.id.value)) }
            .take(3)
        assertEquals("three rows in the library that are not already favourite", 3, rows.size)
        val before = (session.queue.value as? com.venx.player.ui.state.QueueUiState.Rows)?.rows?.size ?: 0

        session.startSelection(rows[0])
        session.toggleSelection(rows[1])
        session.toggleSelection(rows[2])
        assertEquals("three rows picked", 3, session.selected.value.size)

        session.onBulkAddToQueue()
        compose.waitUntil(
            timeoutMillis = 10_000,
            conditionDescription = "the queue holds three rows more than it did",
        ) {
            val now = (session.queue.value as? com.venx.player.ui.state.QueueUiState.Rows)?.rows?.size ?: 0
            now == before + 3
        }
        // The selection is cleared by the same coroutine that queues the rows, so it is waited for
        // rather than asserted straight after the queue changes: those are two moments, not one.
        compose.waitUntil(
            timeoutMillis = 10_000,
            conditionDescription = "the selection is empty once the action has landed",
        ) { session.selected.value.isEmpty() }

        // And the flag, in one write, for the whole selection.
        session.startSelection(rows[0])
        session.toggleSelection(rows[1])
        session.onBulkFavourite()
        compose.waitUntil(
            timeoutMillis = 10_000,
            conditionDescription = "both picked rows carry the flag",
        ) {
            rows.take(2).all {
                app.graph.favourites.isFavourite(com.venx.player.model.TrackId(it.id.value))
            }
        }
        assertTrue(
            "the row that was not picked is untouched",
            !app.graph.favourites.isFavourite(com.venx.player.model.TrackId(rows[2].id.value)),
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
        // Waited for rather than slept through: the bar appears with the first tick, and a fixed
        // sleep is a test that passes on an idle machine and fails on a loaded one.
        compose.waitUntil(timeoutMillis = 10_000, conditionDescription = "the bar counts two") {
            compose.onAllNodesWithText("2 selected").fetchSemanticsNodes().isNotEmpty()
        }
        // The count is the promise the bulk action keeps: two ticked rows, and a bar that says so.
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        // Two of the four rows are picked, so the ticks are counted rather than found: a single
        // node lookup would fail on two, and passing with one would be the bug this test is for.
        compose.onAllNodesWithContentDescription("Selected").assertCountEquals(2)
        // The list shows three rows or four depending on what else the app has on screen - a
        // player bar from an earlier test takes the space the fourth row needs - so the two rows
        // that must NOT be ticked are counted after scrolling to where they can both be seen.
        // Counting them at the top was an assertion about this emulator's height.
        // The list is found by its scroll action alone. It used to be found by "has a row called
        // Alpha in it", which stopped being true the moment the rows grew to 76: scrolling to
        // Delta takes Alpha out of the composed window, so the matcher that identifies the list
        // no longer matched the list, and the scroll failed with "the node is no longer in the
        // tree" - a failure about the matcher, not about the screen. There is one scrollable in
        // this screen, and it is the list.
        val list = compose.onAllNodes(hasScrollAction())[0]
        list.performScrollToNode(hasText("Delta"))
        compose.onAllNodesWithContentDescription("Not selected").assertCountEquals(2)
        list.performScrollToNode(hasText("Alpha"))
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithText("Play next").assertIsDisplayed()
        compose.onNodeWithText("Add to queue").assertIsDisplayed()
        compose.onNodeWithText("Favourite").assertIsDisplayed()
        compose.onNodeWithText("Add to playlist").assertIsDisplayed()
        Frames.capture("51-library-selection.png")
    }

}
