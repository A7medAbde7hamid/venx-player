package com.venx.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reader, from a track to a displayable result.
 *
 * The tests that matter most are the ones where a file exists and must not be shown: a sidecar for
 * another recording, another artist's song of the same name, and a length that belongs to a live
 * take.
 */
class SidecarLyricsReaderTest {

    private val reader = SidecarLyricsReader()

    private val arabicRequest = LyricsRequest(
        fileName = "03 - يا مسافر.m4a",
        title = "يا مسافر",
        artist = "عمرو دياب",
        durationMs = 242_000L,
    )

    private fun available(result: LyricsResult): Lyrics =
        (result as? LyricsResult.Available)?.lyrics ?: throw AssertionError("expected lyrics, got $result")

    private fun unavailable(result: LyricsResult): LyricsResult.Unavailable =
        result as? LyricsResult.Unavailable ?: throw AssertionError("expected no lyrics, got $result")

    @Test
    fun readsTimedLrcAndKeepsTheTiming() {
        val sidecar = """
            [ti:يا مسافر]
            [ar:عمرو دياب]
            [length:04:02]
            [00:12.30]أول سطر
            [00:18.05]تاني سطر
            [01:02.5]تالت سطر
        """.trimIndent()

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(Timing.SYNCED, lyrics.timing)
        assertEquals(SidecarFormat.LRC, lyrics.format)
        assertEquals(3, lyrics.lines.size)
        assertEquals(12_300L, lyrics.lines[0].startMs)
        assertEquals("أول سطر", lyrics.lines[0].text)
        assertEquals(18_050L, lyrics.lines[1].startMs)
        assertEquals(62_500L, lyrics.lines[2].startMs)
        assertEquals(242_000L, lyrics.declared.lengthMs)
        assertEquals("03 - يا مسافر.lrc", lyrics.sidecarName)
    }

    @Test
    fun plainSidecarComesBackInOrderWithNoTiming() {
        val sidecar = "أول سطر\nتاني سطر\n\nتالت سطر\n"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.txt" to sidecar))))

        assertEquals(Timing.UNSYNCED, lyrics.timing)
        assertEquals(SidecarFormat.PLAIN, lyrics.format)
        assertEquals(listOf("أول سطر", "تاني سطر", "تالت سطر"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines.all { it.startMs == null })
    }

    @Test
    fun lrcWithoutTimestampsIsStillOrderedAndUnsynced() {
        val sidecar = "[ti:يا مسافر]\nأول سطر\nتاني سطر"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(Timing.UNSYNCED, lyrics.timing)
        assertEquals(listOf("أول سطر", "تاني سطر"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines.all { it.startMs == null })
    }

    @Test
    fun missingSidecarIsAnOrdinaryEmptyResult() {
        val directory = FakeDirectory(mapOf("04 - أغنية تانية.lrc" to "[00:01.00]كلمات"))

        val result = unavailable(reader.read(arabicRequest, directory))

        assertEquals(UnavailableReason.NO_SIDECAR, result.reason)
        assertNull(result.conflict)
        assertTrue("nothing should be read when no sidecar matches", directory.reads.isEmpty())
    }

    @Test
    fun noFolderIsAnEmptyResult() {
        assertEquals(UnavailableReason.NO_SIDECAR, unavailable(reader.read(arabicRequest, null)).reason)
    }

    @Test
    fun unlistableFolderIsAnEmptyResultNotAnError() {
        assertEquals(UnavailableReason.NO_SIDECAR, unavailable(reader.read(arabicRequest, BrokenDirectory())).reason)
    }

    @Test
    fun sidecarForAnotherSongIsNotShown() {
        val sidecar = """
            [ti:Enta Eih]
            [ar:Nancy Ajram]
            [length:05:10]
            [00:10.00]كلمات أغنية تانية خالص
        """.trimIndent()

        val result = unavailable(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(UnavailableReason.NOT_THIS_TRACK, result.reason)
        assertEquals(SidecarField.TITLE, result.conflict?.field)
        assertEquals("Enta Eih", result.conflict?.declared)
        assertEquals("يا مسافر", result.conflict?.track)
    }

    @Test
    fun sidecarForAnotherArtistSameTitleIsNotShown() {
        val sidecar = "[ti:يا مسافر]\n[ar:Tamer Hosny]\n[00:10.00]كلمات"

        val result = unavailable(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(UnavailableReason.NOT_THIS_TRACK, result.reason)
        assertEquals(SidecarField.ARTIST, result.conflict?.field)
    }

    @Test
    fun sidecarForALiveTakeIsNotShown() {
        val sidecar = "[ti:يا مسافر]\n[ar:عمرو دياب]\n[length:03:10]\n[00:10.00]كلمات"

        val result = unavailable(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(UnavailableReason.NOT_THIS_TRACK, result.reason)
        assertEquals(SidecarField.DURATION, result.conflict?.field)
    }

    @Test
    fun lengthWithinToleranceIsAccepted() {
        val sidecar = "[ti:يا مسافر]\n[ar:عمرو دياب]\n[length:04:01]\n[00:10.00]كلمات"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(1, lyrics.lines.size)
    }

    @Test
    fun transliteratedSidecarMetadataIsAccepted() {
        val sidecar = "[ti:Ya Msafer]\n[ar:Amr Diab]\n[length:04:02]\n[00:10.00]first line"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals("first line", lyrics.lines.single().text)
    }

    @Test
    fun diacriticsAndArabicIndicDigitsMatchTheTrack() {
        val request = arabicRequest.copy(fileName = "03 - يا مسافر 2.m4a", title = "يا مسافر 2")
        val sidecar = "[ti:يَا مْسَافِر ٢]\n[ar:عَمْرُو دِيَاب]\n[00:10.00]كلمات"

        val lyrics = available(reader.read(request, FakeDirectory(mapOf("03 - يا مسافر 2.lrc" to sidecar))))

        assertEquals(1, lyrics.lines.size)
    }

    @Test
    fun timestampsOutOfOrderAreSortedWhenEveryLineIsTimed() {
        val sidecar = "[00:30.00]بعدين\n[00:10.00]الأول"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(listOf("الأول", "بعدين"), lyrics.lines.map { it.text })
        assertEquals(10_000L, lyrics.lines[0].startMs)
    }

    @Test
    fun aMixOfTimedAndUntimedLinesKeepsFileOrder() {
        val sidecar = "[00:10.00]الأول\nمن غير وقت\n[00:30.00]التالت"

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to sidecar))))

        assertEquals(Timing.MIXED, lyrics.timing)
        assertEquals(listOf("الأول", "من غير وقت", "التالت"), lyrics.lines.map { it.text })
        assertNull(lyrics.lines[1].startMs)
    }

    @Test
    fun blankSidecarIsAnEmptyResult() {
        assertEquals(
            UnavailableReason.SIDECAR_EMPTY,
            unavailable(reader.read(arabicRequest, FakeDirectory(mapOf("03 - يا مسافر.lrc" to "  \n\n ")))).reason,
        )
    }

    @Test
    fun unreadableSidecarIsAnEmptyResult() {
        val directory = object : SidecarDirectory {
            override fun entries(): List<String> = listOf("03 - يا مسافر.lrc")
            override fun readText(entryName: String): String? = null
        }

        assertEquals(UnavailableReason.SIDECAR_UNREADABLE, unavailable(reader.read(arabicRequest, directory)).reason)
    }

    @Test
    fun lrcWinsOverTxtForTheSameBaseName() {
        val files = mapOf(
            "03 - يا مسافر.txt" to "نص عادي",
            "03 - يا مسافر.lrc" to "[00:05.00]كلمات",
        )

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(files)))

        assertEquals("03 - يا مسافر.lrc", lyrics.sidecarName)
        assertEquals(Timing.SYNCED, lyrics.timing)
    }

    @Test
    fun extensionCaseAndUnicodeFormDoNotMatter() {
        val files = mapOf("03 - يَا مْسَافِر.LRC" to "[00:05.00]كلمات")

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(files)))

        assertEquals("03 - يَا مْسَافِر.LRC", lyrics.sidecarName)
    }

    @Test
    fun aSidecarWithADifferentBaseNameIsNotUsed() {
        val files = mapOf("03 - يا مسافر (Live).lrc" to "[00:05.00]كلمات")

        assertEquals(UnavailableReason.NO_SIDECAR, unavailable(reader.read(arabicRequest, FakeDirectory(files))).reason)
    }

    @Test
    fun aSidecarWhoseMetadataIsMissingIsAcceptedOnItsName() {
        val files = mapOf("03 - يا مسافر.lrc" to "[00:05.00]كلمات\n[00:09.00]كلام تاني")

        val lyrics = available(reader.read(arabicRequest, FakeDirectory(files)))

        assertEquals(2, lyrics.lines.size)
        assertFalse(lyrics.lines.isEmpty())
    }
}
