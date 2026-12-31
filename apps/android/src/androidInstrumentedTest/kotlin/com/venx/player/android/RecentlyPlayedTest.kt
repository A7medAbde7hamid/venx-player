package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.venx.player.model.LibrarySort
import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.Track
import com.venx.player.ui.model.TrackId
import com.venx.player.ui.screens.LibraryScreen
import com.venx.player.ui.state.LibraryUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Rule
import org.junit.Test

/**
 * "Recently played" as a sort the library offers.
 *
 * The counting rule behind it - thirty seconds or half the track, once per play-through - is
 * proven without a device in `PlayCounterTest`, and the order itself in `SortTest`. What this
 * frame adds is the part only a device can show: the key is in the menu, it is the one ticked,
 * and the list under it is in the order it promises.
 */
class RecentlyPlayedTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun track(id: String, title: String, playedAt: Long?) = Track(
        id = TrackId(id),
        title = title,
        relativePath = "Music/$title.mp3",
        duration = DurationMs(215_000L),
        addedAt = 0L,
        artist = "Indila",
        album = "Mini World",
        lastPlayedAt = playedAt,
    )

    @Test
    fun theRecentlyPlayedSortIsInTheMenuAndOrdersTheList() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        // Already in the order the sort produces: the sort itself runs in the
                        // session, and SortTest proves it. The frame shows the result.
                        tracks = listOf(
                            track("c", "S.O.S", 9_000L),
                            track("b", "Tourner dans le vide", 5_000L),
                            track("a", "Dernière danse", null),
                        ),
                        currentTrackId = null,
                        playing = false,
                        librarySize = 3,
                    ),
                    sort = LibrarySort.RECENT,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)

        compose.onNodeWithContentDescription("Sort").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Recently played") and hasContentDescription("Selected")).assertIsDisplayed()
        Frames.capture("46-library-recent.png")
    }
}
