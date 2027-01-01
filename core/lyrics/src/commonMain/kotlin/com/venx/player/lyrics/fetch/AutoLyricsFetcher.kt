package com.venx.player.lyrics.fetch

/**
 * The numbers the fetcher obeys. They are here, in one place, because each of them is a promise
 * made to a person who did not ask for the request.
 *
 * Lyrics fetch themselves when a song is added, so the app spends someone else's bandwidth and
 * the lyrics service's capacity without being asked. That is only defensible if the spending is
 * small: a gap between requests, a ceiling per hour, and a long memory for songs that have none.
 */
data class FetchPolicy(
    /** The least time between two requests, so a library that lands at once is not a burst. */
    val minGapMs: Long = 800,
    /** The window the ceiling is counted over. */
    val windowMs: Long = 3_600_000,
    /**
     * The most requests inside one window. Beyond it the work waits for a later start.
     *
     * 200 was chosen for a library of a few hundred songs and it stopped being true the first
     * time the app met a real one: 878 tracks meant the first four launches each looked up 200
     * songs and left the rest unasked, and a song nobody had reached was indistinguishable on
     * screen from a song the service had nothing for. At one request every 800 ms - 75 a minute,
     * inside the ~90 a minute LRCLIB documents for an identified client - a library that size is
     * covered in about twelve minutes, once, in the background.
     */
    val maxPerWindow: Int = 1_200,
    /** How long "the source has nothing for this song" is believed. */
    val absentTtlMs: Long = 30L * 24 * 60 * 60 * 1000,
    /** How long a failed request is left alone before it is worth trying again. */
    val unreachableTtlMs: Long = 60L * 60 * 1000,
)

/** What happened to one song. Nothing here is shown to a person; it is for the log and the tests. */
enum class FetchOutcome {
    /** The source answered and the words are cached. */
    FETCHED,

    /** The lyrics were already cached; no request was made. */
    ALREADY_CACHED,

    /** The source had nothing for this song, and that answer is still fresh. */
    KNOWN_ABSENT,

    /** The source answered, and has nothing for this song. */
    NOT_FOUND,

    /** The request failed. It is remembered, so it is not retried in a loop. */
    UNREACHABLE,

    /** A recent failure is still fresh; no request was made. */
    CACHED_UNREACHABLE,

    /** The hourly ceiling is reached; this song waits for a later run. */
    DEFERRED_RATE_LIMIT,

    /** The song does not say enough about itself to be looked up. */
    SKIPPED_NO_TAGS,

    /** The lyrics are already on the device, so the network is not worth asking. */
    SKIPPED_LOCAL,
}

/**
 * A song as the caller has it, before it becomes a [LyricsQuery].
 *
 * [durationMs] stays on the phone: it is what tells a cover from the original when a search
 * comes back with both, and the published policy does not name it among what may be sent.
 */
data class SongForLyrics(
    val title: String?,
    val artist: String?,
    val album: String? = null,
    val durationMs: Long? = null,
)

/** The count of what a batch did, for a diagnostic line that says nothing about a person's songs. */
data class BatchReport(val outcomes: List<FetchOutcome>) {
    fun count(outcome: FetchOutcome): Int = outcomes.count { it == outcome }
    val requests: Int
        get() = count(FetchOutcome.FETCHED) + count(FetchOutcome.NOT_FOUND) + count(FetchOutcome.UNREACHABLE)
}

/**
 * Fetches lyrics for songs that have none, without being asked, without ever surfacing a failure
 * and without ever looping.
 *
 * The rules it keeps, in the order it checks them:
 *
 * 1. A song that cannot say its title and artist is not looked up at all.
 * 2. A song whose lyrics are already on the device is not looked up.
 * 3. A song already answered is not asked again - not for a month when the answer was "none",
 *    not for an hour when the request itself failed.
 * 4. Requests are spaced by [FetchPolicy.minGapMs] and capped per hour, so a first run over a
 *    large library is a trickle rather than a burst.
 * 5. Nothing thrown by a source, a cache or a clock reaches the caller. A failure is a value.
 *
 * What it does not do: parse the text it gets back into lines. That belongs to the reader the
 * sidecar path already uses, so a fetched file and a file on disk are read by the same code and
 * cannot disagree about what a line is.
 */
class AutoLyricsFetcher(
    private val source: LyricsSource,
    private val cache: LyricsCache,
    private val now: () -> Long,
    private val pause: suspend (Long) -> Unit,
    private val policy: FetchPolicy = FetchPolicy(),
    /** Whether this song's lyrics are already on the device - a sidecar beside it, say. */
    private val hasLocalLyrics: (LyricsQuery) -> Boolean = { false },
) {

    private var lastRequestAt: Long? = null
    private val requestTimes = ArrayDeque<Long>()

    /**
     * Fetch for one song. Returns what happened; never throws for a network or cache reason.
     *
     * [overrideParking] is for the one case where a person asked for this song themselves: the
     * app's own quiet rules - "we asked a month ago and there was nothing", "the request failed
     * an hour ago", "this window's ceiling is spent" - were all written to stop the app asking
     * again on its own, and none of them is a reason to refuse the one request somebody made.
     * The gap between requests is still kept, so a hand on the button cannot become a burst.
     */
    suspend fun fetch(song: SongForLyrics, overrideParking: Boolean = false): FetchOutcome {
        val query = LyricsQuery.of(song.title, song.artist, song.album) ?: return FetchOutcome.SKIPPED_NO_TAGS

        if (!overrideParking) {
            when (val cached = cache.read(query.key)) {
                is CachedLyrics.Text -> return FetchOutcome.ALREADY_CACHED
                is CachedLyrics.Absent -> {
                    if (now() - cached.atEpochMs < policy.absentTtlMs) return FetchOutcome.KNOWN_ABSENT
                }
                is CachedLyrics.Unreachable -> {
                    if (now() - cached.atEpochMs < policy.unreachableTtlMs) return FetchOutcome.CACHED_UNREACHABLE
                }
                null -> Unit
            }

            val local = try {
                hasLocalLyrics(query)
            } catch (e: Exception) {
                false
            }
            if (local) return FetchOutcome.SKIPPED_LOCAL

            // The ceiling is checked before the gap is waited out: a song that cannot be asked for
            // in this window should not cost the caller a delay first.
            val moment = now()
            while (requestTimes.isNotEmpty() && moment - requestTimes.first() >= policy.windowMs) {
                requestTimes.removeFirst()
            }
            if (requestTimes.size >= policy.maxPerWindow) return FetchOutcome.DEFERRED_RATE_LIMIT
        }

        // The gap is kept even for a request somebody asked for by hand: one tap is one request,
        // and a hand that taps five times is still not a burst.
        val moment = now()
        lastRequestAt?.let { last ->
            val elapsed = moment - last
            if (elapsed < policy.minGapMs) {
                try {
                    pause(policy.minGapMs - elapsed)
                } catch (e: Exception) {
                    // A pause that cannot happen is not a reason to fire the request early.
                    return FetchOutcome.DEFERRED_RATE_LIMIT
                }
            }
        }

        val asked = now()
        lastRequestAt = asked
        requestTimes.addLast(asked)

        val answer = try {
            source.fetch(query, song.durationMs)
        } catch (e: Exception) {
            SourceAnswer.Failed(retryable = true)
        }

        return when (answer) {
            is SourceAnswer.Found -> {
                if (answer.text.isBlank()) {
                    cache.write(query.key, CachedLyrics.Absent(asked))
                    FetchOutcome.NOT_FOUND
                } else {
                    cache.write(query.key, CachedLyrics.Text(answer.text, source.id, asked))
                    FetchOutcome.FETCHED
                }
            }
            SourceAnswer.NotFound -> {
                cache.write(query.key, CachedLyrics.Absent(asked))
                FetchOutcome.NOT_FOUND
            }
            is SourceAnswer.Failed -> {
                cache.write(query.key, CachedLyrics.Unreachable(asked))
                FetchOutcome.UNREACHABLE
            }
        }
    }

    /** Fetch for a list of songs, one at a time, in the order given. */
    suspend fun fetchAll(songs: List<SongForLyrics>): BatchReport =
        BatchReport(songs.map { fetch(it) })
}
