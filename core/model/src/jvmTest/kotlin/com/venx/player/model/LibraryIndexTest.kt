package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FR-05 and AC-05: what a search finds, and how long it takes to find it.
 *
 * The ranking cases come from the corpus the old application was pinned to (`sq-04`: "hello"
 * ranks "Hello" above "Hello, Goodbye"), and the Arabic cases from the fold in
 * [ArabicNormaliser] - a query typed without hamza or harakat has to find the row that has them.
 *
 * The timing case is the acceptance criterion itself rather than a proxy: 100 searches over
 * 10,000 tracks, p95 at or under 150 ms. It runs in the jvm job, so a change that makes search
 * slow fails the build rather than the phone.
 */
class LibraryIndexTest {

    private fun track(
        id: String,
        title: String,
        artist: String? = null,
        album: String? = null,
    ) = Track(
        id = TrackId(id),
        title = title,
        artist = artist,
        album = album,
        albumArtist = null,
        folder = null,
        relPath = "/music/$id.mp3",
        duration = DurationMs(180_000L),
        trackNo = null,
        discNo = null,
        addedAtMs = 0L,
        playCount = 0,
        playedAtMs = null,
        favourite = false,
    )

    @Test
    fun `a whole-field match outranks a prefix match`() {
        val index = LibraryIndex.of(
            listOf(
                track("a", "Hello, Goodbye"),
                track("b", "Hello"),
            )
        )
        assertEquals(listOf("Hello", "Hello, Goodbye"), index.search("hello").map { it.title })
    }

    @Test
    fun `a prefix outranks a word start, and a word start outranks the middle of a word`() {
        val index = LibraryIndex.of(
            listOf(
                track("c", "Bedanse"),
                track("b", "Derniere danse"),
                track("a", "Danse encore"),
            )
        )
        assertEquals(
            listOf("Danse encore", "Derniere danse", "Bedanse"),
            index.search("danse").map { it.title },
        )
    }

    @Test
    fun `an Arabic query without hamza finds a title that has it`() {
        val index = LibraryIndex.of(listOf(track("a", "أغنية الصباح")))
        assertEquals(1, index.search("اغنية").size)
    }

    @Test
    fun `a query with harakat finds a title without them, and the other way round`() {
        val withHarakat = LibraryIndex.of(listOf(track("a", "كَتَبَ")))
        assertEquals(1, withHarakat.search("كتب").size)

        val withoutHarakat = LibraryIndex.of(listOf(track("a", "كتب")))
        assertEquals(1, withoutHarakat.search("كَتَبَ").size)
    }

    @Test
    fun `teh marbuta and alef maqsura fold together`() {
        val index = LibraryIndex.of(listOf(track("a", "حكاية")))
        assertEquals(1, index.search("حكايه").size)
    }

    @Test
    fun `the artist and the album are searched, not only the title`() {
        val index = LibraryIndex.of(
            listOf(
                track("a", "Intro", artist = "Fairuz", album = "Baalbeck"),
                track("b", "Outro", artist = "Ziad", album = "Other"),
            )
        )
        assertEquals(listOf("Intro"), index.search("fairuz").map { it.title })
        assertEquals(listOf("Intro"), index.search("baalbeck").map { it.title })
    }

    @Test
    fun `every word of a query has to match somewhere`() {
        val index = LibraryIndex.of(
            listOf(
                track("a", "Ya Mraytak", artist = "Fairuz"),
                track("b", "Ya Hala", artist = "Ziad"),
            )
        )
        assertEquals(listOf("Ya Mraytak"), index.search("ya fairuz").map { it.title })
        assertTrue(index.search("ya nobody").isEmpty())
    }

    @Test
    fun `a blank query is not a search`() {
        val index = LibraryIndex.of(listOf(track("a", "Anything")))
        assertTrue(index.search("").isEmpty())
        assertTrue(index.search("   ").isEmpty())
    }

    @Test
    fun `AC-05 - 100 searches over 10,000 tracks keep p95 at or under 150 ms`() {
        val library = (0 until 10_000).map { i ->
            track(
                id = "t$i",
                title = "Track number $i in the collection",
                artist = "Artist ${i % 400}",
                album = "Album ${i % 120}",
            )
        }
        val index = LibraryIndex.of(library)

        val queries = (0 until 100).map { i ->
            when (i % 5) {
                0 -> "track number ${i * 7}"
                1 -> "artist ${i % 400}"
                2 -> "album ${i % 120}"
                3 -> "collection ${i}"
                else -> "nobody sings this"
            }
        }

        val timings = LongArray(queries.size)
        queries.forEachIndexed { i, query ->
            val started = System.nanoTime()
            index.search(query)
            timings[i] = System.nanoTime() - started
        }

        timings.sort()
        val p95 = timings[(timings.size * 95) / 100]
        val p95Ms = p95 / 1_000_000.0
        assertTrue(
            "AC-05: p95 was ${p95Ms}ms over ${queries.size} searches on 10,000 tracks",
            p95Ms <= 150.0,
        )
    }
}
