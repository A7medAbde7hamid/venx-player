package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import com.venx.player.ui.screens.LyricsScreen
import com.venx.player.lyrics.LyricsLookup
import com.venx.player.lyrics.LyricsStanding
import com.venx.player.ui.state.LyricsUiState
import com.venx.player.ui.theme.VenxTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * S5 as a frame: the lyrics screen itself, rendered from the state a read produces.
 *
 * These two states cannot be reached in CI through the real app. A `.lrc` beside its song in
 * `Music/` is exactly what Android 11 and later will not let an app read without a folder the
 * person granted, and a folder cannot be granted without a person picking one in a system dialog
 * - which an instrumented test cannot do. So the screen is rendered here, with the state the
 * reader returns, and the two things that need a device are proven on one: the file being read
 * (`:core:lyrics` tests, and the device pass) and the dialog (`LyricsFolder`, device pass).
 *
 * What a frame here does prove is the part that would otherwise be assumed: the words are on
 * screen, the line being sung is the one in the accent colour, and a grant that went away says so
 * instead of looking like a song with no lyrics.
 */
class LyricsScreenFrameTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val lines = listOf(
        "First line of the test lyric",
        "Second line, two seconds in",
        "Third line, four seconds in",
        "Fourth line, near the end",
    )
    private val starts = listOf(0L, 2_000L, 4_000L, 6_000L)

    /**
     * The timed file, two and a half seconds in: the second line is being sung, so it is the one
     * in the accent colour and the one the list keeps in view.
     */
    @Test
    fun theLyricsWithATimedLineBeingSung() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.Lines(
                        title = "Dernière danse (Radio Edit)",
                        lines = lines,
                        starts = starts,
                        synced = true,
                    ),
                    positionMs = 2_500L,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)
        compose.onNodeWithText(lines[1]).assertIsDisplayed()
        Frames.capture("17-lyrics.png")
    }

    /**
     * The timing nudge, in use: the words are running ahead of the singing, so the person has
     * pushed them back eight tenths of a second. The value is on screen, the reset is there
     * because it is not zero, and the line being sung has moved back with it.
     */
    @Test
    fun theTimingNudgeShowsItsValueAndItsReset() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.Lines(
                        title = "Dernière danse (Radio Edit)",
                        lines = lines,
                        starts = starts,
                        synced = true,
                    ),
                    positionMs = 2_500L,
                    offsetMs = 800L,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)

        compose.onNodeWithText("+0.8s").assertIsDisplayed()
        compose.onNodeWithText("Reset").assertIsDisplayed()
        // Two and a half seconds in, less the eight tenths the person pushed it back: the first
        // line is the one being sung now, not the second.
        compose.onNodeWithContentDescription("Show the lyrics earlier").assertIsDisplayed()
        compose.onNodeWithContentDescription("Show the lyrics later").assertIsDisplayed()
        Frames.capture("22-lyrics-timing.png")
    }

    /**
     * The reset arriving must not move the controls: a person tapping the plus twice in a row taps
     * the same pixel twice, and the second tap has to land on the plus.
     *
     * Without a reserved slot the reset's own width would push both step controls a reset to the
     * left on the first nudge of a session, so the second tap would land on the reset and wipe the
     * adjustment the person had just made. This fails with that layout and passes with the slot
     * kept.
     */
    @Test
    fun theFirstNudgeDoesNotMoveTheStepControls() {
        val offset = mutableStateOf(0L)
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.Lines(
                        title = "Dernière danse (Radio Edit)",
                        lines = lines,
                        starts = starts,
                        synced = true,
                    ),
                    positionMs = 2_500L,
                    offsetMs = offset.value,
                )
            }
        }
        compose.waitForIdle()
        val before = compose.onNodeWithContentDescription("Show the lyrics later").getBoundsInRoot()

        compose.runOnUiThread { offset.value = 800L }
        compose.waitForIdle()
        val after = compose.onNodeWithContentDescription("Show the lyrics later").getBoundsInRoot()

        assertEquals(before.left.value, after.left.value, 0.5f)
        assertEquals(before.top.value, after.top.value, 0.5f)
        compose.onNodeWithText("Reset").assertIsDisplayed()
    }

    /**
     * The public promise, made into something that fails: a lookup that found nothing, or could not
     * reach the service, shows no error and does not retry in a loop.
     *
     * The loop half is the fetcher's own tests. This is the other half, and it is structural: the
     * lyrics state has no error case to reach a screen with. Adding one - an "error" or "failed"
     * state for the screen to render - fails here, with the reason, before it can reach a person.
     */
    @Test
    fun aFailedLookupHasNowhereToShowAnError() {
        val cases = com.venx.player.ui.state.LyricsUiState::class.java.declaredClasses
            .map { it.simpleName }
            .sorted()

        org.junit.Assert.assertEquals(
            "the policy says a failed or offline lookup shows no error, so there is no error state: " +
                "a fourth case here would be a message on a screen for a request nobody asked for",
            listOf("Lines", "NoTrack", "None"),
            cases,
        )
    }

    /**
     * The empty state that used to say the app had looked and found nothing - for every song,
     * including the ones nobody had asked about. This is what a person sees before anything has
     * been looked up: the automatic fetch is the promise, and the button is the one action that
     * makes "not looked up yet" something they can end.
     */
    @Test
    fun theLyricsBeforeAnyLookupSayTheyHaveNotBeenLookedUpYet() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.None(LyricsStanding(LyricsLookup.NOT_ASKED)),
                    onLookUp = {},
                )
            }
        }
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000, conditionDescription = "the empty state is on screen") {
            compose.onAllNodesWithText("Look up now").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("No lyrics for this track").assertIsDisplayed()
        compose.onNodeWithText("Look up now").assertIsDisplayed()
        Frames.capture("52-lyrics-not-looked-up.png")
    }

    /**
     * After a lookup that came back empty: the same screen, but it says the service was asked and
     * when, so "nothing there" is no longer the same words as "nobody looked".
     */
    @Test
    fun theLyricsAfterALookupThatFoundNothingSayWhenItLooked() {
        val lookedAt = java.util.Calendar.getInstance().apply {
            set(2027, java.util.Calendar.JANUARY, 1, 11, 30)
        }.timeInMillis
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.None(LyricsStanding(LyricsLookup.NOTHING, lookedAt)),
                    onLookUp = {},
                )
            }
        }
        compose.waitForIdle()
        compose.waitUntil(timeoutMillis = 10_000, conditionDescription = "the looked-up state is on screen") {
            compose.onAllNodesWithText("Look again").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Look again").assertIsDisplayed()
        Frames.capture("53-lyrics-looked-up-nothing.png")
    }

    /**
     * The grant went away - revoked in Settings, the card removed, the folder deleted. This is not
     * "this song has no lyrics", and the screen has to say which one it is.
     */
    @Test
    fun theLyricsWhenTheGrantedFolderIsGone() {
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                LyricsScreen(
                    state = LyricsUiState.None(LyricsStanding(LyricsLookup.NOT_ASKED)),
                    folderLost = true,
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(800)
        compose.onNodeWithText("Your lyrics folder is no longer reachable").assertIsDisplayed()
        Frames.capture("17b-lyrics-folder-lost.png")
    }
}
