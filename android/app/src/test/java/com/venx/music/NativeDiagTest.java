package com.venx.music;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The one door every native diagnostic line goes through. The samples are invented -
 * a contact-like name, a phone number and a recording folder - and none of them may
 * survive, because these lines are read off a screenshot or pasted into a report.
 */
public class NativeDiagTest {

    @Test public void aContentUriBecomesAPlaceholder() {
        assertEquals("[path]", NativeDiag.scrub("content://media/external/audio/media/1234"));
    }

    @Test public void aRecordingFileInAFolderKeepsNoName() {
        String out = NativeDiag.scrub("open failed: /storage/emulated/0/Recordings/Sample Contact/x.m4a");
        assertFalse(out, out.contains("Sample Contact"));
        assertFalse(out, out.contains("01000000000"));
        assertTrue(out, out.contains("[path]"));
    }

    @Test public void aBareFileNameIsReplacedToo() {
        String out = NativeDiag.scrub("Unsupported format: Sample Contact 01000000000.m4a");
        assertFalse(out, out.contains("Sample Contact"));
        assertFalse(out, out.contains("01000000000"));
        assertTrue(out, out.contains("[file]"));
    }

    @Test public void countsAndStatusSurviveUntouched() {
        String line = "next items=20 index=3 has=true";
        assertEquals(line, NativeDiag.scrub(line));
    }

    @Test public void nullIsEmptyNotACrash() {
        assertEquals("", NativeDiag.scrub(null));
    }
}
