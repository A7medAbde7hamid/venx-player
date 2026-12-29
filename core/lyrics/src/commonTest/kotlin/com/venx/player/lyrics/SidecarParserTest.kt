package com.venx.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The LRC details that decide whether the words line up with the music. */
class SidecarParserTest {

    @Test
    fun severalTimestampsOnOneLineBecomeOneLineEach() {
        val parsed = SidecarParser.parse("[00:05.00][00:45.50]اللازمة", SidecarFormat.LRC)

        assertEquals(listOf(5_000L, 45_500L), parsed.lines.map { it.startMs })
        assertEquals(listOf("اللازمة", "اللازمة"), parsed.lines.map { it.text })
    }

    @Test
    fun offsetIsAppliedAndNeverGoesNegative() {
        val parsed = SidecarParser.parse("[offset:-3000]\n[00:01.00]الأول\n[00:09.00]التاني", SidecarFormat.LRC)

        assertEquals(0L, parsed.lines[0].startMs)
        assertEquals(6_000L, parsed.lines[1].startMs)
        assertEquals(-3_000L, parsed.declared.offsetMs)
    }

    @Test
    fun positiveOffsetIsApplied() {
        val parsed = SidecarParser.parse("[offset:+250]\n[00:10.00]سطر", SidecarFormat.LRC)

        assertEquals(10_250L, parsed.lines.single().startMs)
    }

    @Test
    fun idTagsAreReadAndNotShownAsLyrics() {
        val parsed = SidecarParser.parse(
            "[ti:يا مسافر]\n[ar:عمرو دياب]\n[al:تملي معاك]\n[length:04:02]\n[00:10.00]سطر",
            SidecarFormat.LRC,
        )

        assertEquals("يا مسافر", parsed.declared.title)
        assertEquals("عمرو دياب", parsed.declared.artist)
        assertEquals("تملي معاك", parsed.declared.album)
        assertEquals(242_000L, parsed.declared.lengthMs)
        assertEquals(1, parsed.lines.size)
        assertEquals("سطر", parsed.lines.single().text)
    }

    @Test
    fun aSectionMarkerStaysInTheText() {
        val parsed = SidecarParser.parse("[00:10.00][Chorus]\nسطر", SidecarFormat.LRC)

        assertEquals("[Chorus]", parsed.lines[0].text)
        assertEquals(10_000L, parsed.lines[0].startMs)
    }

    @Test
    fun colonFractionAndShortFractionsParse() {
        assertEquals(12_500L, SidecarParser.parseTimestamp("00:12.5"))
        assertEquals(12_050L, SidecarParser.parseTimestamp("00:12.05"))
        assertEquals(12_345L, SidecarParser.parseTimestamp("00:12.345"))
        assertEquals(12_000L, SidecarParser.parseTimestamp("00:12"))
        assertEquals(12_500L, SidecarParser.parseTimestamp("00:12:50"))
        assertNull(SidecarParser.parseTimestamp("00:75.00"))
        assertNull(SidecarParser.parseTimestamp("Chorus"))
    }

    @Test
    fun plainFormatReadsEveryNonBlankLineAndNoTimestamps() {
        val parsed = SidecarParser.parse("[00:10.00]ليس وقت\nسطر تاني", SidecarFormat.PLAIN)

        assertEquals(listOf("[00:10.00]ليس وقت", "سطر تاني"), parsed.lines.map { it.text })
        assertEquals(Timing.UNSYNCED, parsed.timing)
    }

    @Test
    fun byteOrderMarkIsStripped() {
        val parsed = SidecarParser.parse("\uFEFF[00:01.00]سطر", SidecarFormat.LRC)

        assertEquals("سطر", parsed.lines.single().text)
    }

    @Test
    fun carriageReturnsAreHandled() {
        val parsed = SidecarParser.parse("[00:01.00]الأول\r\n[00:02.00]التاني\r\n", SidecarFormat.LRC)

        assertEquals(2, parsed.lines.size)
        assertEquals("التاني", parsed.lines[1].text)
    }
}
