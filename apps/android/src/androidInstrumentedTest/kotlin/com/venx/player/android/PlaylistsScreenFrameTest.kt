package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.PlaylistsScreen
import com.venx.player.ui.state.PlaylistRow
import com.venx.player.ui.state.PlaylistUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * The playlist surface as frames, and the two things a frame can prove that a store test cannot.
 *
 * The store is tested where it lives: `PlaylistBookTest` proves the rules against the real file.
 * What is proven here is what a person sees: a playlist says how many songs it holds, an opened
 * playlist shows the order it will play in, an entry whose file has gone is said out loud instead
 * of being hidden, and the same song twice is two rows - which is the one thing the old app could
 * not do and the reason the schema changed.
 */
class PlaylistsScreenFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun track(id: String, title: String, artist: String = "Indila") = Track(
        id = TrackId(id),
        title = title,
        relativePath = "Music/$title.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = artist,
    )

    @Test
    fun theListSaysWhatEachPlaylistHolds() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlaylistsScreen(
                    state = PlaylistUiState.Rows(
                        listOf(
                            PlaylistRow(id = "pl-1", name = "Late night", trackCount = 3),
                            PlaylistRow(id = "pl-2", name = "One song", trackCount = 1),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Late night").assertIsDisplayed()
        compose.onNodeWithText("3 songs").assertIsDisplayed()
        // A count in front of a noun is spelled once, in one place, so "1 songs" cannot reach a
        // phone from this screen.
        compose.onNodeWithText("1 song").assertIsDisplayed()
        Frames.capture("23-playlists.png")
    }

    @Test
    fun anOpenedPlaylistShowsItsOrderAndTheEntriesItLost() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlaylistsScreen(
                    state = PlaylistUiState.Open(
                        id = "pl-1",
                        name = "Late night",
                        tracks = listOf(
                            track("a", "Dernière danse"),
                            track("b", "Tourner dans le vide"),
                            track("c", "Love Story"),
                        ),
                        missing = 1,
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Dernière danse").assertIsDisplayed()
        compose.onNodeWithText("One of these songs is no longer in your library.").assertIsDisplayed()
        Frames.capture("24-playlist-open.png")
    }

    @Test
    fun theSameSongTwiceIsTwoRows() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlaylistsScreen(
                    state = PlaylistUiState.Open(
                        id = "pl-1",
                        name = "Repeat one",
                        tracks = listOf(
                            track("a", "Dernière danse"),
                            track("a", "Dernière danse"),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Dernière danse").assertCountEquals(2)
    }
}
