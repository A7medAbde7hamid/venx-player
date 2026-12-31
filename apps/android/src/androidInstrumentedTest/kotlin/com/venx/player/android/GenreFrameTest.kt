package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.GroupRow
import com.venx.player.ui.state.LibraryTab
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * Genres, with the same rule the composer tab keeps: offered only when a row carries the tag.
 *
 * The grouping itself - which rows land in which genre, the order inside one - is proven in
 * `GroupingTest` without a device. This is the tab and the group as a person meets them.
 */
class GenreFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun track(id: String, title: String) = Track(
        id = TrackId(id),
        title = title,
        relativePath = "Music/Indila/$title.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = "Indila",
        album = "Mini World",
    )

    @Test
    fun theGenresTabShowsTheGroupsItHas() {
        val tracks = listOf(track("g1", "Dernière danse"), track("g2", "Tourner dans le vide"))
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = tracks,
                        currentTrackId = null,
                        playing = false,
                        librarySize = tracks.size,
                    ),
                    groupings = mapOf(
                        LibraryTab.GENRES to listOf(
                            GroupRow(
                                key = "chanson",
                                title = "Chanson",
                                subtitle = "1 artist · 2 tracks",
                                trackIds = listOf("g1", "g2"),
                            ),
                        ),
                    ),
                    tab = LibraryTab.GENRES,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithText("Genres").assertIsDisplayed()
        compose.onNodeWithText("Chanson").assertIsDisplayed()
        compose.onNodeWithText("Chanson").performClick()
        compose.waitForIdle()
        Thread.sleep(400)
        compose.onNodeWithText("Dernière danse").assertIsDisplayed()
        Frames.capture("49-library-genres.png")
    }

    @Test
    fun thereIsNoGenresTabWhenNothingCarriesTheTag() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = listOf(track("g1", "Dernière danse")),
                        currentTrackId = null,
                        playing = false,
                        librarySize = 1,
                    ),
                    groupings = mapOf(LibraryTab.ALBUMS to emptyList()),
                    tab = LibraryTab.ALBUMS,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Genres").assertDoesNotExist()
    }
}
