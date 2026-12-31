package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three groupings a person browses the library by.
 *
 * The cases here are the ones that decide whether the list is usable rather than the ones that
 * are easy: two spellings of one album, a compilation, a row with no tags at all, and the order
 * inside a group.
 */
class GroupingTest {

    private fun track(
        id: String,
        title: String = id,
        artist: String? = null,
        album: String? = null,
        albumArtist: String? = null,
        folder: String? = "Music/Album/",
        composer: String? = null,
        genre: String? = null,
        trackNo: Int? = null,
        discNo: Int? = null,
        durationMs: Long = 60_000L,
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        folder = folder,
        composer = composer,
        genre = genre,
        relPath = "content://media/audio/$id",
        duration = DurationMs(durationMs),
        trackNo = trackNo,
        discNo = discNo,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    @Test
    fun twoSpellingsOfOneAlbumAreOneAlbum() {
        val groups = Grouping.albums(
            listOf(
                track("a", album = "Abbey Road", artist = "The Beatles"),
                track("b", album = "abbey road", artist = "the beatles"),
            ),
        )
        assertEquals("one album, not two", 1, groups.size)
        assertEquals(2, groups.single().tracks.size)
    }

    @Test
    fun aCompilationDoesNotSplitIntoOneAlbumPerTrack() {
        val groups = Grouping.albums(
            listOf(
                track("a", album = "Now 90", artist = "Artist One", albumArtist = "Various Artists"),
                track("b", album = "Now 90", artist = "Artist Two", albumArtist = "Various Artists"),
            ),
        )
        assertEquals("the album artist holds it together", 1, groups.size)
        assertEquals("Various Artists", groups.single().artist)
    }

    @Test
    fun aRowWithNoAlbumIsNotInTheAlbumList() {
        val groups = Grouping.albums(listOf(track("a", album = null), track("b", album = "  ")))
        assertTrue("no album means no album group, not one called Unknown", groups.isEmpty())
    }

    @Test
    fun albumsComeBackInDiscThenTrackOrder() {
        val groups = Grouping.albums(
            listOf(
                track("c", album = "LP", trackNo = 3),
                track("a", album = "LP", trackNo = 1),
                track("b", album = "LP", trackNo = 2),
                track("d", album = "LP", discNo = 2, trackNo = 1),
            ),
        )
        assertEquals(listOf("a", "b", "c", "d"), groups.single().tracks.map { it.raw })
    }

    @Test
    fun albumsAreOrderedByNameAndCarryTheirLength() {
        val groups = Grouping.albums(
            listOf(
                track("a", album = "Zebra", durationMs = 1_000L),
                track("b", album = "Apple", durationMs = 2_000L),
            ),
        )
        assertEquals(listOf("Apple", "Zebra"), groups.map { it.album })
        assertEquals(DurationMs(2_000L), groups.first().duration)
    }

    @Test
    fun anArtistWithNoNameIsNotAnArtist() {
        val groups = Grouping.artists(listOf(track("a", artist = null), track("b", artist = "  ")))
        assertTrue(groups.isEmpty())
    }

    @Test
    fun artistsCountTheirAlbumsAndHoldTheirTracks() {
        val groups = Grouping.artists(
            listOf(
                track("a", artist = "Indila", album = "Mini World"),
                track("b", artist = "Indila", album = "Mini World"),
                track("c", artist = "Indila", album = "Other"),
                track("d", artist = "Fairuz", album = "X"),
            ),
        )
        assertEquals(listOf("Fairuz", "Indila"), groups.map { it.artist })
        val indila = groups.first { it.artist == "Indila" }
        assertEquals("two albums", 2, indila.albumCount)
        assertEquals(3, indila.tracks.size)
    }

    @Test
    fun foldersAreNamedByTheirLastSegmentAndKeepEveryRow() {
        val groups = Grouping.folders(
            listOf(
                track("a", folder = "Music/Albums/Mini World/", trackNo = 2),
                track("b", folder = "Music/Albums/Mini World/", trackNo = 1),
                track("c", folder = "Music/Singles/"),
            ),
        )
        assertEquals(2, groups.size)
        val album = groups.first { it.name == "Mini World" }
        assertEquals("Music/Albums", album.parent)
        assertEquals("in track order", listOf("b", "a"), album.tracks.map { it.raw })
        val singles = groups.first { it.name == "Singles" }
        assertEquals("Music", singles.parent)
    }

    @Test
    fun aTrackWithNoFolderIsInNoFolderGroup() {
        val groups = Grouping.folders(listOf(track("a", folder = null)))
        assertTrue(groups.isEmpty())
        assertNull(groups.firstOrNull()?.parent)
    }

    @Test
    fun `a composer group holds the rows that carry that composer`() {
        val groups = Grouping.composers(
            listOf(
                track("a", title = "Dernière danse", composer = "Skread"),
                track("b", title = "Tourner dans le vide", composer = "Skread"),
                track("c", title = "S.O.S", composer = "Other"),
            ),
        )
        assertEquals(listOf("Other", "Skread"), groups.map { it.composer })
        assertEquals(listOf("a", "b"), groups.last().tracks.map { it.raw })
    }

    @Test
    fun `a row with no composer is not in a composer group`() {
        // The same rule the artist grouping keeps: a tag the file does not carry cannot be
        // browsed by, and inventing a group called "Unknown" would file half a library there.
        val groups = Grouping.composers(
            listOf(
                track("a", composer = "Skread"),
                track("b", composer = null),
                track("c", composer = "   "),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf("a"), groups.single().tracks.map { it.raw })
    }

    @Test
    fun `two spellings of one composer are one group`() {
        val groups = Grouping.composers(
            listOf(
                track("a", composer = "Skread"),
                track("b", composer = "skread"),
                track("c", composer = "SKREAD"),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals(3, groups.single().tracks.size)
    }

    @Test
    fun `a composer's rows read album by album, and in track order inside each`() {
        val groups = Grouping.composers(
            listOf(
                track("c2", album = "Mini World", trackNo = 2, composer = "Skread"),
                track("a2", album = "Ambient", trackNo = 2, composer = "Skread"),
                track("a1", album = "Ambient", trackNo = 1, composer = "Skread"),
                track("c1", album = "Mini World", trackNo = 1, composer = "Skread"),
            ),
        )
        assertEquals(listOf("a1", "a2", "c1", "c2"), groups.single().tracks.map { it.raw })
        assertEquals(2, groups.single().albumCount)
    }

    @Test
    fun `a genre group holds the rows that carry that genre`() {
        val groups = Grouping.genres(
            listOf(
                track("a", artist = "Indila", genre = "Chanson"),
                track("b", artist = "Fairuz", genre = "Chanson"),
                track("c", artist = "Indila", genre = "Pop"),
            ),
        )
        assertEquals(listOf("Chanson", "Pop"), groups.map { it.genre })
        assertEquals(2, groups.first().tracks.size)
        assertEquals(2, groups.first().artistCount)
        assertEquals(1, groups.last().artistCount)
    }

    @Test
    fun `a row with no genre is in no genre group`() {
        val groups = Grouping.genres(
            listOf(track("a", genre = "Pop"), track("b", genre = null), track("c", genre = "  ")),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf("a"), groups.single().tracks.map { it.raw })
    }

    @Test
    fun `a genre reads artist by artist, then album, then track`() {
        val groups = Grouping.genres(
            listOf(
                track("c", artist = "Indila", album = "Mini World", trackNo = 2, genre = "Chanson"),
                track("b", artist = "Indila", album = "Mini World", trackNo = 1, genre = "Chanson"),
                track("a", artist = "Fairuz", album = "Maarifti", trackNo = 1, genre = "Chanson"),
            ),
        )
        assertEquals(listOf("a", "b", "c"), groups.single().tracks.map { it.raw })
    }
}
