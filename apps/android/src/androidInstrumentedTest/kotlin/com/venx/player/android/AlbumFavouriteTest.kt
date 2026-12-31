package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Favouriting a whole album, from the album's own header.
 *
 * The rule this proves is the one a half-favourited group gets wrong: the header asks for one
 * answer for every row, not a flip per row, so pressing it on an album where one song was already
 * liked puts all three in rather than taking that one out.
 */
class AlbumFavouriteTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val album = GroupRow(
        key = "Mini World",
        title = "Mini World",
        subtitle = "Indila · 3 songs",
        trackIds = listOf("a1", "a2", "a3"),
    )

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
        track("a1", "Dernière danse"),
        track("a2", "Tourner dans le vide"),
        track("a3", "S.O.S"),
    )

    @Test
    fun theAlbumHeaderFavouritesEverySongAtOnce() {
        var asked: Pair<List<String>, Boolean>? = null
        compose.activity.setContent {
            var favourites by remember { mutableStateOf(emptySet<String>()) }
            VenxTheme(darkTheme = true) {
                LibraryScreen(
                    state = LibraryUiState.Populated(
                        tracks = tracks,
                        currentTrackId = null,
                        playing = false,
                        librarySize = tracks.size,
                    ),
                    groupings = mapOf(LibraryTab.ALBUMS to listOf(album)),
                    tab = LibraryTab.ALBUMS,
                    favourites = favourites,
                    onSetGroupFavourite = { ids, on ->
                        asked = ids to on
                        favourites = if (on) favourites + ids else favourites - ids
                    },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("Mini World").performClick()
        compose.waitForIdle()

        compose.onNodeWithContentDescription("Add every song here to favourites").assertIsDisplayed()
        compose.onNodeWithContentDescription("Add every song here to favourites").performClick()
        compose.waitForIdle()

        assertEquals(album.trackIds, asked?.first)
        assertEquals("the header asks for every song, in", true, asked?.second)
        // The rows follow: the control now offers the way back out, which is the state it caused.
        compose.onNodeWithContentDescription("Remove every song here from favourites").assertIsDisplayed()
        Frames.capture("43-library-album-favourite.png")

        compose.onNodeWithContentDescription("Remove every song here from favourites").performClick()
        compose.waitForIdle()
        assertEquals("and the way back out asks for every song, out", false, asked?.second)
        assertTrue(asked?.first?.size == 3)
    }
}
