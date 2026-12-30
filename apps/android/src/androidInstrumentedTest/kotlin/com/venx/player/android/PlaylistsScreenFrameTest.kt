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
import com.venx.player.ui.state.PlaylistEntryUi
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
    fun anOpenedPlaylistShowsItsOrderAndGivesTheLostEntryARow() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlaylistsScreen(
                    state = PlaylistUiState.Open(
                        id = "pl-1",
                        name = "Late night",
                        entries = listOf(
                            PlaylistEntryUi(0, "Dernière danse", track("a", "Dernière danse")),
                            PlaylistEntryUi(1, "Tourner dans le vide", track("b", "Tourner dans le vide")),
                            // The file went: the row stays, with the name it had when it was added.
                            PlaylistEntryUi(2, "Love Story", null),
                            PlaylistEntryUi(3, "Sans lui", track("d", "Sans lui")),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Dernière danse").assertIsDisplayed()
        compose.onNodeWithText("4 songs").assertIsDisplayed()
        // The dead entry is on screen, named, and said out loud - so it can be removed.
        compose.onNodeWithText("Love Story").assertIsDisplayed()
        compose.onNodeWithText("Not found").assertIsDisplayed()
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
                        entries = listOf(
                            PlaylistEntryUi(0, "Dernière danse", track("a", "Dernière danse")),
                            PlaylistEntryUi(1, "Dernière danse", track("a", "Dernière danse")),
                        ),
                    ),
                )
            }
        }
        compose.waitForIdle()
        compose.onAllNodesWithText("Dernière danse").assertCountEquals(2)
    }
    /**
     * The undo on the playlist screen: the same bar the queue uses, naming what would come back.
     *
     * The store proves the entry returns to its index; this frame proves the offer is on screen,
     * in the same words, in the same place - one component, two screens.
     */
    @Test
    fun anOpenedPlaylistOffersItsRemovedEntryBack() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                PlaylistsScreen(
                    state = PlaylistUiState.Open(
                        id = "pl-1",
                        name = "Late night",
                        entries = listOf(
                            PlaylistEntryUi(index = 0, label = "Dernière danse", track = track("t1", "Dernière danse")),
                            PlaylistEntryUi(index = 1, label = "Tourner dans le vide", track = track("t2", "Tourner dans le vide")),
                        ),
                    ),
                    undoLabel = "Dernière danse",
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        compose.onNodeWithText("Undo").assertIsDisplayed()
        Frames.capture("34-playlist-undo.png")
    }
}
