package com.venx.player.lyrics.fetch

import com.venx.player.lyrics.TextKeys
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
) : LyricsSource {

    override val id: String = "lrclib"

    override suspend fun fetch(query: LyricsQuery, localDurationMs: Long?): SourceAnswer {
        val response = try {
            transport.get(searchUrl(query), userAgent)
        } catch (e: Exception) {
            return SourceAnswer.Failed(retryable = true)
        }
        return when (response.status) {
            200 -> choose(response.body, query, localDurationMs)
            404 -> SourceAnswer.NotFound
            // Throttled or temporarily unavailable: worth trying again later, and the fetcher's
            // cache is what makes "later" an hour rather than a loop.
            429, 503 -> SourceAnswer.Failed(retryable = true)
            in 400..499 -> SourceAnswer.Failed(retryable = false)
            else -> SourceAnswer.Failed(retryable = true)
        }
    }

    /**
     * The search request, built from the query alone.
     *
     * `q` carries the title and the artist, which are two of the three fields the policy names.
     * The album is not needed to search and the duration is not allowed to leave, so neither is
     * in the URL - and a test asserts that by reading the URL the transport was handed.
     */
    internal fun searchUrl(query: LyricsQuery): String {
        val terms = encode(query.title) + "+" + encode(query.artist)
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
