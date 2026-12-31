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
 * Composers, as a tab a person can only see when there is something behind it.
 *
 * The rule the parity list set for this feature is that the grouping is shown only when the tag
 * has something in it, because most files carry no composer at all. So the two tests here are the
 * two halves of that: the tab and the group when there are composers, and no tab at all when
 * there are not.
 */
class ComposersFrameTest {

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

    private val tracks = listOf(
        track("c1", "Dernière danse"),
        track("c2", "Tourner dans le vide"),
    )

    @Test
    fun theComposersTabShowsTheGroupsItHas() {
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
                        LibraryTab.COMPOSERS to listOf(
                            GroupRow(
                                key = "skread",
                                title = "Skread",
                                subtitle = "1 album · 2 tracks",
                                trackIds = listOf("c1", "c2"),
                            ),
                        ),
                    ),
                    tab = LibraryTab.COMPOSERS,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithText("Composers").assertIsDisplayed()
        compose.onNodeWithText("Skread").assertIsDisplayed()
        compose.onNodeWithText("Skread").performClick()
        compose.waitForIdle()
        Thread.sleep(400)
        compose.onNodeWithText("Dernière danse").assertIsDisplayed()
        Frames.capture("45-library-composers.png")
    }

    @Test
    fun thereIsNoComposersTabWhenNothingCarriesTheTag() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = tracks,
                        currentTrackId = null,
                        playing = false,
                        librarySize = tracks.size,
                    ),
                    // No COMPOSERS entry at all, which is what a library whose files carry no
                    // composer tag produces.
                    groupings = mapOf(LibraryTab.ALBUMS to emptyList()),
                    tab = LibraryTab.ALBUMS,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Albums").assertIsDisplayed()
        compose.onNodeWithText("Composers").assertDoesNotExist()
    }
}
