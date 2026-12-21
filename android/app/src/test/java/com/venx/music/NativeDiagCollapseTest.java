package com.venx.music;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The failure record keeps the fact and drops the repetition: the same failure arriving
 *  forty times is one line with a count, not forty lines that evict the one that explains
 *  it. */
public class NativeDiagCollapseTest {

    @Test public void aFirstLineIsJustTheLine() {
        assertEquals("cover: decode failed", NativeDiag.collapse("", "cover: decode failed", 40));
    }

    @Test public void aDifferentLineIsAppended() {
        assertEquals("a: one\nb: two",
                NativeDiag.collapse("a: one", "b: two", 40));
    }

    @Test public void theSameLineCollapsesWithACount() {
        String s = NativeDiag.collapse("cover: decode failed", "cover: decode failed", 40);
        assertEquals("cover: decode failed (x2)", s);
        s = NativeDiag.collapse(s, "cover: decode failed", 40);
        assertEquals("cover: decode failed (x3)", s);
    }

    @Test public void aRepeatAfterADifferentLineIsANewLine() {
        String s = "cover: decode failed (x3)\nqueue: refused";
        assertEquals("cover: decode failed (x3)\nqueue: refused\ncover: decode failed",
                NativeDiag.collapse(s, "cover: decode failed", 40));
    }

    @Test public void theRecordNeverGrowsPastItsLimit() {
        String s = "";
        for (int i = 0; i < 100; i++) s = NativeDiag.collapse(s, "f" + i + ": failed", 40);
        assertEquals(40, s.split("\n").length);
        assertTrue("the newest line is kept", s.endsWith("f99: failed"));
    }

    @Test public void aBurstCannotEvictWhatCameBeforeIt() {
        String s = "the one that explains it: out of memory";
        for (int i = 0; i < 100; i++) s = NativeDiag.collapse(s, "cover: decode failed", 40);
        assertTrue("the earlier line is still there, and the burst is one line",
                s.startsWith("the one that explains it: out of memory"));
        assertEquals(2, s.split("\n").length);
        assertTrue(s.endsWith("(x100)"));
    }
}
