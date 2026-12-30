package com.venx.player.android

import androidx.test.core.app.ApplicationProvider
import com.venx.player.model.DurationMs
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.ui.state.LibraryUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one place "show me my favourites" can be wrong in a way a frame cannot see.
 *
 * The screen renders whatever list it is handed, so a frame proves the chip and the heart and
 * nothing about the narrowing. This drives the session itself: a library goes in, one track is
 * flagged, the filter is switched on, and the list that comes out is asserted - then asserted
 * again after the flag changes, because the count and the chip both read from this.
 *
 * The flag is stored in the app's own files directory, which outlives a test, so the ids here are
 * unique to the run and the assertions are about these tracks rather than about a total.
 */
class FavouritesFilterTest {

    private val app: VenxApplication = ApplicationProvider.getApplicationContext()

    private fun track(id: String, title: String) = Track(
        id = TrackId(id),
        title = title,
        artist = "Indila",
        album = null,
        albumArtist = null,
        folder = null,
        relPath = "Music/$title.mp3",
        duration = DurationMs(180_000L),
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    private fun titles(session: PlayerSession): List<String> {
        val state = session.library.value
        return if (state is LibraryUiState.Populated) state.tracks.map { it.title } else emptyList()
    }

    private suspend fun awaitUntil(what: String, condition: () -> Boolean) {
        withTimeout(10_000) {
            while (!condition()) delay(20)
        }
        assertTrue(what, condition())
    }

    @Test
    fun theFilterNarrowsToTheFlaggedTracksAndFollowsTheFlag() = runBlocking {
        val stamp = System.nanoTime()
        val flaggedTitle = "Flagged $stamp"
        val otherTitle = "Other $stamp"
        val session = PlayerSession(app.graph, app.scope)

        session.onLibraryScanned(
            listOf(
                track("filter-a-$stamp", flaggedTitle),
                track("filter-b-$stamp", otherTitle),
            ),
        )
        awaitUntil("the scan lands") { titles(session).size == 2 }

        // With nothing flagged the filter shows nothing rather than everything: an empty result is
        // the honest answer to "show me my favourites" when there are none.
        session.onToggleFavouritesFilter()
        awaitUntil("the filter empties the list") { titles(session).isEmpty() }
        session.onToggleFavouritesFilter()
        awaitUntil("and the list comes back") { titles(session).size == 2 }

        val flagged = session.tracks.first { it.title == flaggedTitle }
        session.onToggleFavourite(flagged)
        awaitUntil("the flag is in the session") { flagged.id.value in session.favourites.value.map { it.value } }

        session.onToggleFavouritesFilter()
        awaitUntil("the filtered list is one row") { titles(session).size == 1 }
        assertEquals(listOf(flaggedTitle), titles(session))
        assertFalse("the unflagged track is not in the favourites", otherTitle in titles(session))

        // Unflagging while the filter is on takes the row out of the list it is filtering.
        session.onToggleFavourite(flagged)
        awaitUntil("unflagging empties the filtered list") { titles(session).isEmpty() }

        // And with the filter off, both are back and neither is flagged.
        session.onToggleFavouritesFilter()
        awaitUntil("both rows return") { titles(session).size == 2 }
        assertEquals(setOf(flaggedTitle, otherTitle), titles(session).toSet())
    }
}
