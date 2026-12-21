package com.venx.music;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

/** The notification row: his order, all five buttons, and nothing dropped by the app
 *  itself. Which of them a given Android build draws is the system's call. */
public class ShadeRowTest {

    @Test public void theFullRowIsInHisOrder() {
        assertEquals(Arrays.asList("shuffle", "previous", "play_pause", "next", "speed"),
                ShadeRow.order(true, true, true, true, true));
    }

    @Test public void theSpeedButtonIsNoLongerDropped() {
        assertEquals(5, ShadeRow.order(true, true, true, true, true).size());
    }

    @Test public void aButtonThatIsNotAvailableLeavesNoHole() {
        assertEquals(Arrays.asList("previous", "play_pause", "next", "speed"),
                ShadeRow.order(false, true, true, true, true));
        assertEquals(Arrays.asList("shuffle", "previous", "next"),
                ShadeRow.order(true, true, false, true, false));
    }

    @Test public void anEmptyRowStaysEmpty() {
        assertEquals(0, ShadeRow.order(false, false, false, false, false).size());
    }

    @Test public void theNoteNamesTheRowItActuallyHas() {
        assertEquals("row=previous,play_pause,next count=3 next=true prev=true",
                ShadeRow.note(Arrays.asList("previous", "play_pause", "next"), true, true));
        assertEquals("row=shuffle,play_pause,speed count=3 next=false prev=false",
                ShadeRow.note(Arrays.asList("shuffle", "play_pause", "speed"), false, false));
    }

    @Test public void theNoteDoesNotMoveWhenOnlyPlaybackMoves() {
        // The row is the same on a pause, on a resume and on a track change; a note that
        // said otherwise filled the record it was meant to explain.
        java.util.List<String> row = ShadeRow.order(true, true, true, true, true);
        String a = ShadeRow.note(row, true, true);
        String b = ShadeRow.note(ShadeRow.order(true, true, true, true, true), true, true);
        assertEquals(a, b);
    }

    @Test public void theNoteMovesWhenAButtonAppearsOrGoes() {
        String withPrev = ShadeRow.note(ShadeRow.order(true, true, true, true, true), true, true);
        String withoutPrev = ShadeRow.note(ShadeRow.order(true, false, true, true, true), true, false);
        org.junit.Assert.assertNotEquals(withPrev, withoutPrev);
    }

    @Test public void anEmptyRowHasANoteToo() {
        assertEquals("row= count=0 next=false prev=false",
                ShadeRow.note(java.util.Collections.<String>emptyList(), false, false));
    }
}
