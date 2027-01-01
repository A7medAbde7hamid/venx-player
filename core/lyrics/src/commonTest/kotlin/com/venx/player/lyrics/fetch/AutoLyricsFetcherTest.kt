package com.venx.player.lyrics.fetch

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The fetch machinery, with a fake source and a fake clock: no socket, no permission, no request.
 *
 * What these tests are for is the set of promises made to a person who never asked for the
 * request: that it happens once per song, that "no lyrics" is remembered, that a failure does not
 * become a loop, that a large library is a trickle, and that nothing about the song travels except
 * the three words the policy names.
 */
class AutoLyricsFetcherTest {

    private class FakeSource(
        override val id: String = "fake",
        var answer: SourceAnswer = SourceAnswer.NotFound,
    ) : LyricsSource {
        val asked = mutableListOf<LyricsQuery>()
        var throwOnFetch: Exception? = null

        override suspend fun fetch(query: LyricsQuery, localDurationMs: Long?): SourceAnswer {
            asked += query
            throwOnFetch?.let { throw it }
            return answer
        }
    }

    private class Clock(var ms: Long = 1_000_000L) : () -> Long {
        override fun invoke(): Long = ms
    }

    private class Recorder {
        val pauses = mutableListOf<Long>()
        val pause: suspend (Long) -> Unit = { ms -> pauses += ms }
    }

    private val song = SongForLyrics("Dernière danse", "Indila", "Mini World")
    private val hour = 3_600_000L
    private val day = 24 * hour

    private fun fetcher(
        source: LyricsSource,
        cache: LyricsCache = MemoryLyricsCache(),
        clock: Clock = Clock(),
        recorder: Recorder = Recorder(),
        policy: FetchPolicy = FetchPolicy(),
        local: (LyricsQuery) -> Boolean = { false },
    ) = AutoLyricsFetcher(source, cache, clock, recorder.pause, policy, local)

    @Test
    fun aPersonAskingAgainIsNotRefusedByTheAppsOwnParking() = runTest {
        // The quiet rules are rules about asking on the app's own initiative. A hand on the
        // button outranks them: the answer is asked for again and the cache is rewritten.
        val cache = MemoryLyricsCache()
        val clock = Clock()
        val source = FakeSource(answer = SourceAnswer.NotFound)
        assertEquals(FetchOutcome.NOT_FOUND, fetcher(source, cache, clock).fetch(song))
        assertEquals(
            "the automatic pass is refused by the month-long memory",
            FetchOutcome.KNOWN_ABSENT,
            fetcher(source, cache, clock).fetch(song),
        )
        assertEquals(1, source.asked.size)

        val found = FakeSource(answer = SourceAnswer.Found("[00:01.00]line"))
        val asked = fetcher(found, cache, clock).fetch(song, overrideParking = true)
        assertEquals(FetchOutcome.FETCHED, asked)
        assertEquals("the person's own request went out", 1, found.asked.size)
        assertEquals(
            "and it replaced the old answer in the cache",
            CachedLyrics.Text::class.java,
            cache.read(LyricsQuery.of(song.title, song.artist, song.album)!!.key)!!::class.java,
        )
    }

    @Test
    fun aHandAskedRequestStillKeepsTheGapBetweenRequests() = runTest {
        val clock = Clock()
        val recorder = Recorder()
        val source = FakeSource(answer = SourceAnswer.NotFound)
        val subject = fetcher(source, MemoryLyricsCache(), clock, recorder)
        subject.fetch(song)
        subject.fetch(song, overrideParking = true)
        assertEquals("the second request waited out the gap", 1, recorder.pauses.size)
    }

    @Test
    fun aHandAskedRequestIsNotStoppedByTheHourlyCeiling() = runTest {
        val clock = Clock()
        val source = FakeSource(answer = SourceAnswer.NotFound)
        val cache = MemoryLyricsCache()
        // A policy whose window is already full: the automatic pass defers, the person's does not.
        val policy = FetchPolicy(minGapMs = 0, maxPerWindow = 1, windowMs = hour)
        val subject = fetcher(source, cache, clock, policy = policy)
        subject.fetch(SongForLyrics("One", "Artist"))
        assertEquals(
            FetchOutcome.DEFERRED_RATE_LIMIT,
            subject.fetch(SongForLyrics("Two", "Artist")),
        )
        assertEquals(
            FetchOutcome.NOT_FOUND,
            subject.fetch(SongForLyrics("Three", "Artist"), overrideParking = true),
        )
        assertEquals(2, source.asked.size)
    }

    @Test
    fun theRequestCarriesTheThreeFieldsThePolicyNamesAndNothingElse() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("[00:01.00]line"))
        fetcher(source).fetch(song)

        assertEquals(1, source.asked.size)
        val query = source.asked.single()
        assertEquals("Dernière danse", query.title)
        assertEquals("Indila", query.artist)
        assertEquals("Mini World", query.album)
        // The type is the guarantee: three fields, so there is nowhere for a path, a folder or a
        // device id to travel even if a caller wanted to send one. Named rather than counted, so
        // a fourth field fails with its own name in the message.
        val fields = LyricsQuery::class.java.declaredFields
            .filter { !it.isSynthetic && !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }
            .sorted()
        assertEquals("a query carries a title, an artist and an album, and nothing else", listOf("album", "artist", "title"), fields)
    }

    @Test
    fun aSongIsAskedForOnceAndThenRemembered() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("[00:01.00]line"))
        val cache = MemoryLyricsCache()
        val clock = Clock()
        val subject = fetcher(source, cache, clock)

        assertEquals(FetchOutcome.FETCHED, subject.fetch(song))
        clock.ms += 5 * day
        assertEquals(FetchOutcome.ALREADY_CACHED, subject.fetch(song))
        assertEquals("one request for one song, ever", 1, source.asked.size)
        assertEquals("[00:01.00]line", (cache.read(LyricsQuery.of(song.title, song.artist, song.album)!!.key) as CachedLyrics.Text).text)
    }

    @Test
    fun aSongWithNoLyricsIsNotAskedAgainForAMonth() = runTest {
        val source = FakeSource(answer = SourceAnswer.NotFound)
        val clock = Clock()
        val subject = fetcher(source, clock = clock)

        assertEquals(FetchOutcome.NOT_FOUND, subject.fetch(song))
        clock.ms += 29 * day
        assertEquals(FetchOutcome.KNOWN_ABSENT, subject.fetch(song))
        assertEquals(1, source.asked.size)

        clock.ms += 2 * day
        assertEquals("after a month it is worth asking again", FetchOutcome.NOT_FOUND, subject.fetch(song))
        assertEquals(2, source.asked.size)
    }

    @Test
    fun aFailedRequestIsLeftAloneForAnHourAndDoesNotLoop() = runTest {
        val source = FakeSource(answer = SourceAnswer.Failed(retryable = true))
        val clock = Clock()
        val subject = fetcher(source, clock = clock)

        assertEquals(FetchOutcome.UNREACHABLE, subject.fetch(song))
        // A phone on a train: ten songs added, every one of them failing, and none of them asking
        // twice in the same minute.
        repeat(3) { assertEquals(FetchOutcome.CACHED_UNREACHABLE, subject.fetch(song)) }
        assertEquals(1, source.asked.size)

        clock.ms += hour + 1
        assertEquals(FetchOutcome.UNREACHABLE, subject.fetch(song))
        assertEquals(2, source.asked.size)
    }

    @Test
    fun aSourceThatThrowsIsAFailureNotAnException() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("never"))
        source.throwOnFetch = IllegalStateException("the socket died")
        val cache = MemoryLyricsCache()

        val outcome = fetcher(source, cache).fetch(song)

        assertEquals(FetchOutcome.UNREACHABLE, outcome)
        assertTrue(cache.read(LyricsQuery.of(song.title, song.artist, song.album)!!.key) is CachedLyrics.Unreachable)
    }

    @Test
    fun requestsAreSpacedAndCappedPerHour() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("[00:01.00]line"))
        val clock = Clock()
        val recorder = Recorder()
        val policy = FetchPolicy(minGapMs = 1_500, maxPerWindow = 3, windowMs = hour)
        val subject = fetcher(source, clock = clock, recorder = recorder, policy = policy)

        val songs = (1..6).map { SongForLyrics("Ya Msafer $it", "Fairuz", "Album") }
        val report = subject.fetchAll(songs)

        assertEquals("the ceiling stops the rest", 3, report.count(FetchOutcome.DEFERRED_RATE_LIMIT))
        assertEquals(3, source.asked.size)
        assertEquals("two gaps between three requests", listOf(1_500L, 1_500L), recorder.pauses)

        clock.ms += hour + 1
        assertEquals("a new window, and the rest goes", FetchOutcome.FETCHED, subject.fetch(songs.last()))
    }

    @Test
    fun aSongWithoutATitleOrArtistIsNeverSent() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("x"))
        val subject = fetcher(source)

        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("", "Indila", null)))
        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("Dernière danse", null, null)))
        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("   ", "  ", null)))
        assertTrue("nothing left the app", source.asked.isEmpty())
    }

    @Test
    fun aPlaceholderOrNumberOnlyTagIsNotWorthASearch() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("x"))
        val subject = fetcher(source)

        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("Unknown", "Unknown Artist", null)))
        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("Track 01", "Fairuz", null)))
        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("01", "02", null)))
        assertEquals(FetchOutcome.SKIPPED_NO_TAGS, subject.fetch(SongForLyrics("<unknown>", "Indila", null)))
        assertTrue("a guess is worse than no lyric", source.asked.isEmpty())
    }

    @Test
    fun theSameSongTaggedTwoWaysIsOneLookup() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("[00:01.00]line"))
        val subject = fetcher(source)

        assertEquals(FetchOutcome.FETCHED, subject.fetch(SongForLyrics("Dernière danse", "Indila", "Mini World")))
        assertEquals(
            FetchOutcome.ALREADY_CACHED,
            subject.fetch(SongForLyrics("derniere danse", "INDILA", "mini world")),
        )
        assertEquals(1, source.asked.size)
    }

    @Test
    fun aSongWhoseLyricsAreAlreadyOnTheDeviceIsNotSent() = runTest {
        val source = FakeSource(answer = SourceAnswer.Found("x"))
        val subject = fetcher(source, local = { true })

        assertEquals(FetchOutcome.SKIPPED_LOCAL, subject.fetch(song))
        assertTrue("a sidecar beside the song costs no request", source.asked.isEmpty())
    }

    @Test
    fun theDiskCacheSurvivesARestart() {
        val dir = Files.createTempDirectory("venx-lyrics").toFile()
        try {
            val key = LyricsQuery.of(song.title, song.artist, song.album)!!.key
            FileLyricsCache(dir).write(key, CachedLyrics.Text("[00:01.00]line\n[00:02.00]two", "fake", 42L))

            // A different instance, as the next launch would have.
            val read = FileLyricsCache(dir).read(key)

            assertEquals(CachedLyrics.Text("[00:01.00]line\n[00:02.00]two", "fake", 42L), read)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aHalfWrittenCacheFileIsNothingRatherThanACrash() {
        val dir = Files.createTempDirectory("venx-lyrics").toFile()
        try {
            val key = LyricsQuery.of(song.title, song.artist, song.album)!!.key
            val cache = FileLyricsCache(dir)
            cache.write(key, CachedLyrics.Absent(7L))
            val file = dir.listFiles()!!.single()
            file.writeText("venx-lyrics 1\tab")

            assertNull("a file that does not parse is a cache miss", cache.read(key))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aBatchReportsWhatItDidWithoutNamingSongs() = runTest {
        val source = FakeSource(answer = SourceAnswer.NotFound)
        val subject = fetcher(source)

        val report = subject.fetchAll(
            listOf(
                SongForLyrics("Ya Msafer", "Fairuz", null),
                SongForLyrics("Kifak Inta", "Fairuz", null),
                SongForLyrics(null, "Fairuz", null),
            ),
        )

        assertEquals(2, report.count(FetchOutcome.NOT_FOUND))
        assertEquals(1, report.count(FetchOutcome.SKIPPED_NO_TAGS))
        assertEquals(2, report.requests)
    }
}
