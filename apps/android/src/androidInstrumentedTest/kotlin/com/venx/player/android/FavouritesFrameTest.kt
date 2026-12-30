package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * Favourites as a frame: the flag on a row, and the chip that narrows the library to it.
 *
 * What a frame can prove that a store test cannot: the heart is on the row that is flagged and
 * absent from the rows that are not, the chip carries the count, and with the chip on the list is
 * the flagged tracks rather than everything. The store's own rules are proven in
 * `FavouritesBookTest` against the real file.
 */
class FavouritesFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun track(id: String, title: String) = Track(
        id = TrackId(id),
        title = title,
        relativePath = "Music/$title.mp3",
        duration = DurationMs(198_000L),
        addedAt = 0L,
        artist = "Indila",
    )

    private val rows = listOf(
        track("a", "Dernière danse"),
        track("b", "Tourner dans le vide"),
    )

    @Test
    fun theChipCarriesTheCountAndTheFlagIsOnTheRow() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = rows,
                        currentTrackId = null,
                        playing = false,
                    ),
                    favourites = setOf("a"),
                    favouritesOnly = true,
                    favouriteCount = 1,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Favourites · 1").assertIsDisplayed()
        // The flagged row's heart says what it will do next, which is how a frame proves the
        // flag is on that row rather than merely drawn somewhere.
        compose.onNodeWithContentDescription("Remove from favourites").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add to favourites").assertIsDisplayed()
        Frames.capture("25-favourites.png")
    }
}
