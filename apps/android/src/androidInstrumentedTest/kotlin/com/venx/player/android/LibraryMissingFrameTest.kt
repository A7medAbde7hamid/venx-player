package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.state.MissingRow
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * The library saying that a file has gone, instead of quietly forgetting it.
 *
 * The diff that decides which rows are missing is proven in `LibrarySnapshotTest` and in the
 * snapshot store's own tests. What this frame proves is the sentence: a row that cannot be played,
 * named under a heading that says what happened to it, with the one action that can make it honest
 * again.
 */
class LibraryMissingFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun track(id: String, title: String, artist: String) = Track(
        id = TrackId(id),
        title = title,
        relativePath = "Music/$title.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = artist,
    )

    @Test
    fun theLibraryNamesTheRowsWhoseFilesAreGone() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = listOf(
                            track("t1", "Dernière danse", "Indila"),
                            track("t2", "Tourner dans le vide", "Indila"),
                        ),
                        currentTrackId = null,
                        playing = false,
                        librarySize = 2,
                        missing = listOf(
                            MissingRow(id = "gone-1", title = "يا مسافر وحدك", artist = "Fairuz"),
                            MissingRow(id = "gone-2", title = "No Cover Art", artist = null),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Missing files").assertIsDisplayed()
        compose.onNodeWithText("يا مسافر وحدك").assertIsDisplayed()
        compose.onNodeWithText("Not found").assertIsDisplayed()
        // The action belongs where the question is: a person told that files are missing reads
        // this row looking for what to do about it. Asserted rather than assumed, because the
        // first version of this screen drew the heading and no action at all and the frame was
        // the only thing that caught it.
        compose.onNodeWithText("Rescan the library").assertIsDisplayed()
        Frames.capture("35-library-missing.png")
    }
}
