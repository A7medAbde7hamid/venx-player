package com.venx.player.android

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.lyrics.fetch.LrclibLyricsSource
import com.venx.player.lyrics.fetch.TransportResponse
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

/**
 * Lyrics that arrived by themselves, end to end, with a recorded answer instead of the network.
 *
 * The response in `assets/lrclib-search-derniere-danse.json` is a real one from LRCLIB, trimmed to
 * the fixture's own title and eight-second length so the client's matching runs against it. What
 * is under test is everything except the socket: the search URL the client builds, the JSON it
 * parses, the record it chooses, the text it accepts, the reader that parses that text, and the
 * screen that shows it - with no request made and nothing about the result depending on a service
 * that could be down.
 */
class FetchedLyricsTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        private const val LINE = "Oh ma douce souffrance"

        @BeforeClass
        @JvmStatic
        fun useTheRecordedAnswer() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val body = instrumentation.context.assets
                .open("lrclib-search-derniere-danse.json")
                .bufferedReader()
                .use { it.readText() }
            LyricsTestHooks.source = LrclibLyricsSource(
                transport = { _, _ -> TransportResponse(200, body) },
                userAgent = "Venx Player/test (+https://a7medabde7hamid.github.io/venx-legal/privacy/)",
            )
            DeviceAudio.seed()
        }
    }

    @Test
    fun theWordsArriveWithoutAnyoneAsking() {
        // The library scan is what triggers the fetch; the app is opened onto it as usual.
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithText("Dernière danse (Radio Edit)").fetchSemanticsNodes().isNotEmpty()
        }
        // Scroll the row into frame first. This test used to tap the first node with this title
        // and assume it was on screen, which was true until the library learned to sort: the row
        // moved, the tap landed outside the viewport, and the run failed with "Failed to inject
        // touch input" on a test that had nothing to do with sorting.
        val row = hasText("Dernière danse (Radio Edit)", substring = true)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(row)
        compose.waitForIdle()
        compose.onAllNodesWithText("Dernière danse (Radio Edit)")[0].performClick()
        compose.waitForIdle()
        // Tapping a library row plays it and shows the bar; the bar is what opens the player. It
        // used to be tapped by its position in a list of nodes carrying the track's title, which
        // broke the moment the row above it moved and the node it picked was off screen. The bar
        // now carries its own name, so this asks for the bar rather than for a title's second copy.
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithContentDescription("Open the player").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Open the player").performClick()
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithContentDescription("Lyrics").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Lyrics").performClick()
        compose.waitForIdle()

        // The fetch runs in the background after the scan, so the words appear when they appear.
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodesWithText(LINE, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(800)
        Frames.capture("21-lyrics-fetched.png")
    }
}
