package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.venx.player.ui.screens.ListeningScreen
import com.venx.player.ui.state.ListeningArtistRow
import com.venx.player.ui.state.ListeningTrackRow
import com.venx.player.ui.state.ListeningUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * The listening screen: totals, the songs played most, the artists played most, and the empty
 * state that says what a play is rather than showing zeroes in a table.
 *
 * The numbers behind it are rules proven without a device in `ListeningTest`. This frame is about
 * what a person reads.
 */
class ListeningScreenFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun theScreenShowsTheTotalsAndBothLists() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                ListeningScreen(
                    state = ListeningUiState(
                        totalPlays = 21,
                        playedTracks = 4,
                        tracks = listOf(
                            ListeningTrackRow("Dernière danse", "Indila", 8),
                            ListeningTrackRow("Tourner dans le vide", "Indila", 6),
                            ListeningTrackRow("يا مسافر وحدك", "Fairuz", 5),
                            ListeningTrackRow("S.O.S", "Indila", 2),
                        ),
                        artists = listOf(
                            ListeningArtistRow("Indila", 16, 3),
                            ListeningArtistRow("Fairuz", 5, 1),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithText("Plays").assertIsDisplayed()
        compose.onNodeWithText("21").assertIsDisplayed()
        compose.onNodeWithText("Most played songs").assertIsDisplayed()
        compose.onNodeWithText("Dernière danse").assertIsDisplayed()
        compose.onNodeWithText("Most played artists").assertIsDisplayed()
        compose.onNodeWithText("3 songs").assertIsDisplayed()
        Frames.capture("47-listening.png")
    }

    @Test
    fun theEmptyScreenSaysWhatAPlayIsInsteadOfShowingZeroes() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                ListeningScreen(state = ListeningUiState(0, 0, emptyList(), emptyList()))
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Nothing played yet").assertIsDisplayed()
        compose.onNodeWithText("Most played songs").assertDoesNotExist()
    }
}
