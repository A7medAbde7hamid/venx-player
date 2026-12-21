package com.venx.music;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.venx.music.playback.EndedRule;
import org.junit.Test;

/**
 * The rule that stops a transient "ended" from walking the queue. Each case here is a state
 * the phone actually reported at 0.2.270 or can report.
 */
public class EndedRuleTest {

    @Test public void anItemThatCouldNotBeOpenedIsNotAnEnd() {
        // No duration, position 0, more items behind it: the player failed to open the file.
        assertFalse(EndedRule.isRealEnd(0, 0, true, false));
    }

    @Test public void aPlaylistBeingReplacedIsNotAnEnd() {
        assertFalse(EndedRule.isRealEnd(0, 0, true, true));
        assertFalse(EndedRule.isRealEnd(1200, 210000, true, false));
    }

    @Test public void reachingTheEndOfATrackIsAnEnd() {
        assertTrue(EndedRule.isRealEnd(210000, 210000, true, false));
        assertTrue(EndedRule.isRealEnd(209700, 210000, true, false));
    }

    @Test public void theLastItemWithNoWrapIsAnEnd() {
        assertTrue(EndedRule.isRealEnd(0, 0, false, false));
    }

    @Test public void theLastItemWithRepeatAllIsNotAnEnd() {
        // repeat-all wraps on its own; the page advancing too would skip a track.
        assertFalse(EndedRule.isRealEnd(0, 0, false, true));
    }
}
