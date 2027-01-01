package com.venx.player.lyrics.fetch

import com.venx.player.lyrics.TextKeys
import kotlinx.coroutines.delay
import java.net.URLEncoder

/**
 * Lyrics from LRCLIB, the open lyrics service the old app used and the one this app asks.
 *
 * Its documentation is the contract this follows: https://lrclib.net/docs . The parts that
 * shaped the code:
 *
 * - **Client identification is required.** Every request carries a `User-Agent` naming the app,
 *   its version and a link, which is the shape the documentation asks for. A request without one
 *   is a generic client and gets a smaller allowance; a request that lies about itself is not
 *   something this app does.
 * - **Allowances are approximate and per IP**: about 90 requests a minute for an identified
 *   client. The fetcher in front of this runs at one request every 1.5 seconds and at most 200 an
 *   hour, which is well inside that, and a 429 is handed back as a retryable failure so the
 *   cache's hour-long memory backs the client off rather than pressing.
 * - **Their matching uses the duration**, and it is the field that tells a cover from the
 *   original. This client does that matching itself, on the phone: the policy on the published
 *   page names the title, artist and album as what may be sent, and a fourth field is not
 *   something to slip in quietly. So the search goes out with the title and artist, and the
 *   duration is compared here.
 * - **A wrong lyric is worse than none.** A record is only accepted when its title and artist
 *   resemble the song's closely enough and its length is within two seconds of the file's; a
 *   near miss is dropped rather than shown against the wrong song.
 */
class LrclibLyricsSource(
    private val transport: LyricsTransport,
    private val userAgent: String,
    private val baseUrl: String = "https://lrclib.net",
    private val minimumTitleSimilarity: Double = 0.75,
    private val minimumArtistSimilarity: Double = 0.70,
    private val durationToleranceMs: Long = 2_000,
    private val variantGapMs: Long = 400,
) : LyricsSource {

    /**
     * The most spellings one song is worth.
     *
     * Four is a judgement about somebody else's bandwidth: the first is the tags as they are and
     * almost always the answer when there is one, and a song that has needed four spellings is
     * one the service does not have.
     */
    private companion object {
        const val MAX_VARIANTS = 4
    }

    override val id: String = "lrclib"

    override suspend fun fetch(query: LyricsQuery, localDurationMs: Long?): SourceAnswer {
        var failure: SourceAnswer.Failed? = null
        for ((index, url) in searchUrls(query).withIndex()) {
            // The same gap the fetcher keeps between songs, kept between a song's own tries: a
            // song that needs four spellings is four requests to somebody else's service.
            if (index > 0 && variantGapMs > 0) {
                try {
                    delay(variantGapMs)
                } catch (e: Exception) {
                    return failure ?: SourceAnswer.NotFound
                }
            }
            val response = try {
                transport.get(url, userAgent)
            } catch (e: Exception) {
                return SourceAnswer.Failed(retryable = true)
            }
            when (response.status) {
                200 -> when (val answer = choose(response.body, query, localDurationMs)) {
                    is SourceAnswer.Found -> return answer
                    // An empty answer for one spelling is not the end: a library tags a song the
                    // way its owner typed it, and the service indexes it the way its uploader did.
                    SourceAnswer.NotFound -> Unit
                    is SourceAnswer.Failed -> failure = answer
                }
                404 -> Unit
                // Throttled or temporarily unavailable: worth trying again later, and the
                // fetcher's cache is what makes "later" an hour rather than a loop. Asking the
                // same service again with another spelling right now would only spend the
                // allowance that the next song needs.
                429, 503 -> return SourceAnswer.Failed(retryable = true)
                in 400..499 -> return SourceAnswer.Failed(retryable = false)
                else -> failure = SourceAnswer.Failed(retryable = true)
            }
        }
        return failure ?: SourceAnswer.NotFound
    }

    /**
     * The search request, built from the query alone.
     *
     * `q` carries the title and the artist, which are two of the three fields the policy names.
     * The album is not needed to search and the duration is not allowed to leave, so neither is
     * in the URL - and a test asserts that by reading the URL the transport was handed.
     */
    internal fun searchUrl(query: LyricsQuery): String = searchUrls(query).first()

    /**
     * The spellings of one song, in the order they are worth asking.
     *
     * A library is tagged by the person who collected it and the service is indexed by whoever
     * uploaded each record, so the two rarely agree on an Arabic title: diacritics, the alef
     * variants, the ta marbuta, and the featured artist glued onto the artist field with a dot.
     * The first try is the tags exactly as they are, because that is the common case and it costs
     * one request; the rest only run when that came back empty.
     *
     * Every variant is still the title and the artist, folded or trimmed - nothing about the file,
     * the phone or the listener joins them, which is what the published policy promises.
     */
    internal fun searchUrls(query: LyricsQuery): List<String> {
        val foldedTitle = TextKeys.compareKey(query.title)
        val foldedArtist = TextKeys.compareKey(query.artist)
        val bareTitle = beforeParenthesis(query.title)
        val bareArtist = beforeParenthesis(query.artist)

        val spellings = listOf(
            query.title to query.artist,
            foldedTitle to foldedArtist,
            bareTitle to bareArtist,
            query.title to "",
        )
        return spellings
            .filter { it.first.isNotBlank() }
            .map { (title, artist) -> urlFor(title, artist) }
            .distinct()
            .take(MAX_VARIANTS)
    }

    private fun urlFor(title: String, artist: String): String {
        val terms = if (artist.isBlank()) encode(title) else encode(title) + "+" + encode(artist)
        return "$baseUrl/api/search?q=$terms"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** Pick the record that is this song, or none. */
    private fun choose(body: String, query: LyricsQuery, localDurationMs: Long?): SourceAnswer {
        val root = parseJson(body)
        val records = when (root) {
            is JsonValue.Arr -> root.items.filterIsInstance<JsonValue.Obj>()
            is JsonValue.Obj -> listOf(root)
            else -> return SourceAnswer.Failed(retryable = true)
        }
        if (records.isEmpty()) return SourceAnswer.NotFound

        var best: Candidate? = null
        for (record in records) {
            val candidate = candidateOf(record, query, localDurationMs) ?: continue
            if (best == null || candidate.score > best.score) best = candidate
        }
        return best?.let { SourceAnswer.Found(it.text) } ?: SourceAnswer.NotFound
    }

    private class Candidate(val text: String, val score: Double)

    private fun candidateOf(record: JsonValue.Obj, query: LyricsQuery, localDurationMs: Long?): Candidate? {
        if (record.booleanAt("instrumental") == true) return null

        val title = record.stringAt("trackName") ?: record.stringAt("name") ?: return null
        val artist = record.stringAt("artistName") ?: return null

        val titleScore = titleSimilarity(title, query.title)
        if (titleScore < minimumTitleSimilarity) return null
        if (TextKeys.similarity(artist, query.artist) < minimumArtistSimilarity) return null

        val recordDurationMs = record.numberAt("duration")?.let { (it * 1000).toLong() }
        if (localDurationMs != null && recordDurationMs != null) {
            if (kotlin.math.abs(recordDurationMs - localDurationMs) > durationToleranceMs) return null
        }

        val synced = record.stringAt("syncedLyrics")?.takeIf { it.isNotBlank() }
        val plain = record.stringAt("plainLyrics")?.takeIf { it.isNotBlank() }
        val text = synced ?: plain ?: return null

        // A timed file is worth more than an untimed one: it can follow the singing. The bonus is
        // small enough that a much better match still wins over a timed near-miss.
        val artistScore = TextKeys.similarity(artist, query.artist)
        val score = titleScore + artistScore + (if (synced != null) 0.5 else 0.0)
        return Candidate(text, score)
    }

    /** The title, compared as it is and again without a "(Radio Edit)" style suffix. */
    private fun titleSimilarity(candidate: String, wanted: String): Double {
        val direct = TextKeys.similarity(candidate, wanted)
        val bare = TextKeys.similarity(beforeParenthesis(candidate), beforeParenthesis(wanted))
        return kotlin.math.max(direct, bare)
    }

    private fun beforeParenthesis(value: String): String {
        val cut = value.indexOfFirst { it == '(' || it == '[' }
        return if (cut > 0) value.substring(0, cut).trim() else value
    }
}
