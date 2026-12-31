package com.venx.player.import

import com.venx.player.model.DurationMs
import com.venx.player.model.TrackId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The row-to-track rules, exercised without a phone.
 *
 * Every case here is a file that exists on real devices: a track with no title tag, an album
 * of files tagged `"<unknown>"` by whatever ripped them, a two-disc album whose second disc
 * starts at 1001, an Arabic title with harakat. The point of testing them here rather than in
 * an instrumented test is that the mapping is the part that can be wrong silently - the query
 * either returns rows or it does not, and that shows on a screen in a second.
 */
class AudioRowTest {

    private fun row(
        mediaId: Long = 1L,
        title: String? = "Ya Msafer",
        artist: String? = "Fairuz",
        album: String? = "Maarifti Feek",
        durationMs: Long = 214_000L,
        folder: String? = "Music/Fairuz/",
        trackNumber: Int = 3,
        addedAtSeconds: Long = 1_703_000_000L,
        composer: String? = null,
        genre: String? = null,
    ) = AudioRow(
        mediaId = mediaId,
        contentUri = "content://media/external/audio/media/$mediaId",
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        folder = folder,
        trackNumber = trackNumber,
        addedAtSeconds = addedAtSeconds,
        composer = composer,
        genre = genre,
    )

    @Test
    fun `an ordinary row keeps every field it was given`() {
        val track = row().toTrack()
        assertEquals(TrackId("media:1"), track.id)
        assertEquals("Ya Msafer", track.title)
        assertEquals("Fairuz", track.artist)
        assertEquals("Maarifti Feek", track.album)
        assertEquals(DurationMs(214_000L), track.duration)
        assertEquals("Music/Fairuz/", track.folder)
        assertEquals(3, track.trackNo)
        assertNull(track.discNo)
        assertEquals(0, track.playCount)
        assertNull(track.playedAtMs)
        assertEquals(false, track.favourite)
    }

    @Test
    fun `the content uri is the track's address, so nothing is copied`() {
        assertEquals("content://media/external/audio/media/7", row(mediaId = 7L).toTrack().relPath)
    }

    @Test
    fun `a null title becomes Untitled`() {
        assertEquals(UNTITLED, row(title = null).toTrack().title)
    }

    @Test
    fun `a blank title becomes Untitled`() {
        assertEquals(UNTITLED, row(title = "   ").toTrack().title)
    }

    @Test
    fun `MediaStore's unknown-artist sentinel is no artist, not an artist called unknown`() {
        assertNull(row(artist = "<unknown>").toTrack().artist)
    }

    @Test
    fun `a blank artist is no artist`() {
        assertNull(row(artist = "").toTrack().artist)
    }

    @Test
    fun `a blank album is no album`() {
        assertNull(row(album = "  ").toTrack().album)
    }

    @Test
    fun `a blank folder is no folder`() {
        assertNull(row(folder = "").toTrack().folder)
    }

    @Test
    fun `a negative duration is zero, not a negative length`() {
        assertEquals(DurationMs(0L), row(durationMs = -1L).toTrack().duration)
    }

    @Test
    fun `a track number below a thousand is a plain track number`() {
        val track = row(trackNumber = 7).toTrack()
        assertEquals(7, track.trackNo)
        assertNull(track.discNo)
    }

    @Test
    fun `a multi-disc track number is decoded into disc and track`() {
        val track = row(trackNumber = 1003).toTrack()
        assertEquals(1, track.discNo)
        assertEquals(3, track.trackNo)
    }

    @Test
    fun `the second disc of a two-disc album decodes to disc two`() {
        val track = row(trackNumber = 2004).toTrack()
        assertEquals(2, track.discNo)
        assertEquals(4, track.trackNo)
    }

    @Test
    fun `an encoded track number never reads as a bare track number`() {
        // The defect this replaces read 1003 as track 1: the encoded value divided by a
        // thousand, disc kept and position lost. Over the whole encoded range the track must
        // be the remainder, and it must never be the raw value.
        for (raw in 1000..9999) {
            val track = row(trackNumber = raw).toTrack()
            // raw % 1000 == 0 is "disc 1, no track number": the disc is known and the
            // position is not, which is a null track rather than track zero.
            val expectedTrack = (raw % 1000).takeIf { it != 0 }
            assertEquals("track for raw $raw", expectedTrack, track.trackNo)
            assertEquals("disc for raw $raw", raw / 1000, track.discNo)
        }
    }

    @Test
    fun `zero means no track number rather than track zero`() {
        val track = row(trackNumber = 0).toTrack()
        assertNull(track.trackNo)
        assertNull(track.discNo)
    }

    @Test
    fun `date added is converted from seconds to milliseconds`() {
        assertEquals(1_703_000_000_000L, row(addedAtSeconds = 1_703_000_000L).toTrack().addedAtMs)
    }

    @Test
    fun `an unknown date added is zero rather than a date in 1970`() {
        assertEquals(0L, row(addedAtSeconds = 0L).toTrack().addedAtMs)
    }

    @Test
    fun `an Arabic title is kept exactly, diacritics and all`() {
        // Display is verbatim: the normaliser folds harakat for search, and folding them here
        // would change the name of the song in the list.
        val title = "يا مسافر وحدك"
        val diacritics = "يَا مُسَافِر وَحْدَك"
        assertEquals(title, row(title = title).toTrack().title)
        assertEquals(diacritics, row(title = diacritics).toTrack().title)
    }

    @Test
    fun `two files with the same title keep distinct ids`() {
        val a = row(mediaId = 10L).toTrack()
        val b = row(mediaId = 11L).toTrack()
        assertEquals(a.title, b.title)
        assertEquals(false, a.id == b.id)
    }

    @Test
    fun `the composer sentinel is not a composer`() {
        // Android writes "<unknown>" into the composer column when a file carries no composer
        // tag. Passed through, it becomes a composer with half the library under it.
        assertEquals(null, row(composer = "<unknown>").toTrack().composer)
        assertEquals(null, row(composer = "   ").toTrack().composer)
        assertEquals(null, row(composer = null).toTrack().composer)
        assertEquals("Skread", row(composer = "Skread").toTrack().composer)
    }

    @Test
    fun `the genre sentinel is not a genre`() {
        assertEquals(null, row(genre = "<unknown>").toTrack().genre)
        assertEquals(null, row(genre = " ").toTrack().genre)
        assertEquals("Chanson", row(genre = "Chanson").toTrack().genre)
    }
}
