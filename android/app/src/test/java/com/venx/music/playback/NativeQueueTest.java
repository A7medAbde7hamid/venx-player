package com.venx.music.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/**
 * The phone's own queue decisions, run on a desk. These cover the state the reviewer
 * rejected 0.2.240 for: a queue of one row, a window boundary at twenty, and rows that
 * go missing between the page and the player.
 */
public class NativeQueueTest {

    private static List<String> window(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add("content://media/audio/" + i);
        return out;
    }

    @Test public void aTwentyItemWindowIsHeldWhole() {
        NativeQueue.Planned p = NativeQueue.plan(window(20), 0);
        assertEquals(20, p.size());
        assertEquals(0, p.dropped());
        assertTrue(p.hasNextAt(18));
        assertFalse(p.hasNextAt(19));
    }

    @Test public void oneItemHasNoNextSoThePhoneMustBeGivenAWindow() {
        NativeQueue.Planned p = NativeQueue.plan(window(1), 0);
        assertEquals(1, p.size());
        assertFalse("a single row cannot advance on its own", p.hasNextAt(0));
        assertEquals(NativeQueue.STOP, NativeQueue.endAction(0, p.size(), "off"));
        assertEquals(NativeQueue.WRAP, NativeQueue.endAction(0, p.size(), "all"));
    }

    @Test public void repeatOffStopsAtTheLastRow() {
        assertEquals(NativeQueue.STOP, NativeQueue.endAction(19, 20, "off"));
        assertEquals(NativeQueue.STOP, NativeQueue.endAction(0, 1, "off"));
    }

    @Test public void repeatAllWrapsAtTheLastRow() {
        assertEquals(NativeQueue.WRAP, NativeQueue.endAction(19, 20, "all"));
        assertEquals(0, NativeQueue.wrapTarget(20));
    }

    @Test public void midWindowAlwaysAdvances() {
        for (int i = 0; i < 19; i++) {
            assertEquals(NativeQueue.ADVANCE, NativeQueue.endAction(i, 20, "off"));
        }
    }

    @Test public void rowsWithNoAddressAreDroppedAndCounted() {
        NativeQueue.Planned p = NativeQueue.plan(Arrays.asList("a", "", null, "b"), 0);
        assertEquals(2, p.size());
        assertEquals(4, p.sent);
        assertEquals(2, p.dropped());
    }

    @Test public void aStartPastTheEndIsClampedNotCrashed() {
        NativeQueue.Planned p = NativeQueue.plan(window(5), 99);
        assertEquals(4, p.start);
        NativeQueue.Planned q = NativeQueue.plan(window(5), -3);
        assertEquals(0, q.start);
    }

    @Test public void anEmptyQueuePlansToNothing() {
        NativeQueue.Planned p = NativeQueue.plan(new ArrayList<>(), 0);
        assertEquals(0, p.size());
        assertEquals(0, p.start);
        assertEquals(NativeQueue.STOP, NativeQueue.endAction(0, 0, "all"));
    }

    @Test public void aTruncatedExtensionLeavesNoNextItemAndIsVisible() {
        // The page asked for twenty, the phone could only resolve three: the end of the
        // third row has nothing behind it, and dropped() is what the page sees.
        NativeQueue.Planned p = NativeQueue.plan(Arrays.asList("a", "b", "c"), 0);
        assertEquals(3, p.size());
        assertFalse(p.hasNextAt(2));
        assertEquals(NativeQueue.STOP, NativeQueue.endAction(2, p.size(), "off"));
    }

    @Test public void repeatModeMatchesTheAppName() {
        assertEquals(0, NativeQueue.repeatMode("off"));
        assertEquals(1, NativeQueue.repeatMode("one"));
        assertEquals(2, NativeQueue.repeatMode("all"));
        assertEquals(0, NativeQueue.repeatMode("nonsense"));
    }

    @Test public void theTailIsAppendedOnlyWhenTheTimelineRunsShort() {
        assertEquals(0, NativeQueue.tailChunk(20, 400, 20));   // plenty ahead
        assertEquals(0, NativeQueue.tailChunk(6, 400, 20));    // still more than five ahead
        assertEquals(20, NativeQueue.tailChunk(5, 400, 20));   // five ahead: top up a chunk
        assertEquals(20, NativeQueue.tailChunk(0, 400, 20));
        assertEquals(3, NativeQueue.tailChunk(0, 3, 20));      // the tail itself runs out
        assertEquals(0, NativeQueue.tailChunk(0, 0, 20));
    }

    // The regression: tapping row N played row N+1, because a row with no address was
    // dropped and the original index was then used against the shortened list.

    @Test public void theRowHeTappedIsTheRowThatStarts() {
        java.util.List<String> rows = java.util.Arrays.asList("a", "b", "c", "d");
        for (int n = 0; n < rows.size(); n++) {
            assertEquals("tap " + n, n, NativeQueue.plan(rows, n).start);
        }
    }

    @Test public void aDroppedRowBeforeTheTapDoesNotShiftTheStart() {
        java.util.List<String> rows = java.util.Arrays.asList("", "b", "c", "d");
        NativeQueue.Planned p = NativeQueue.plan(rows, 2);
        assertEquals("b", p.uris.get(0));
        assertEquals(1, p.start);
        assertEquals("c", p.uris.get(p.start));
    }

    @Test public void aDroppedTappedRowStartsAtTheNextOne() {
        java.util.List<String> rows = java.util.Arrays.asList("a", "", "c");
        NativeQueue.Planned p = NativeQueue.plan(rows, 1);
        assertEquals(1, p.start);
        assertEquals("c", p.uris.get(p.start));
    }
}
