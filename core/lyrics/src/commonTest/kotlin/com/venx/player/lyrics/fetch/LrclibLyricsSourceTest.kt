package com.venx.player.lyrics.fetch

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The LRCLIB client, with a transport that records instead of connecting.
 *
 * The point of these tests is the request as much as the answer: what leaves the device is a
 * promise on a public page, so the URL is asserted rather than described.
 */
class LrclibLyricsSourceTest {

    private class Recorder(private val response: TransportResponse) : LyricsTransport {
        val urls = mutableListOf<String>()
        val agents = mutableListOf<String>()

        override suspend fun get(url: String, userAgent: String): TransportResponse {
            urls += url
            agents += userAgent
            return response
        }
    }

    private val userAgent = "Venx Player/0.1 (https://a7medabde7hamid.github.io/venx-legal/privacy/)"
    private val query = LyricsQuery("Dernière danse", "Indila", "Mini World")

    private fun source(response: TransportResponse) = Recorder(response).let { recorder ->
        recorder to LrclibLyricsSource(recorder, userAgent)
    }

    private fun record(
        title: String = "Dernière danse",
        artist: String = "Indila",
        album: String = "Mini World",
        duration: Double = 200.0,
        instrumental: Boolean = false,
        synced: String? = "[00:01.00]line",
        plain: String? = "line",
    ): String {
        fun q(value: String?): String = if (value == null) "null" else "\"${value.replace("\"", "\\\"")}\""
        return """{"id":1,"trackName":"$title","artistName":"$artist","albumName":"$album",""" +
            """"duration":$duration,"instrumental":$instrumental,"hasWordSync":false,""" +
            """"plainLyrics":${q(plain)},"syncedLyrics":${q(synced)}}"""
    }

    @Test
    fun theRequestCarriesTheTitleAndArtistAndNothingElse() = runTest {
        val (recorder, subject) = source(TransportResponse(200, "[${record()}]"))

        subject.fetch(query, localDurationMs = 200_000)

        val url = recorder.urls.single()
        assertEquals(
            "https://lrclib.net/api/search?q=Derni%C3%A8re%20danse+Indila",
            url,
        )
        assertTrue("the album is not needed to search", !url.contains("Mini"))
        assertTrue("the length never leaves the phone", !url.contains("duration"))
        assertTrue("and neither does anything else", !url.contains("&"))
        assertEquals(userAgent, recorder.agents.single())
        assertTrue("the user agent names the app", userAgent.startsWith("Venx Player/"))
    }

    @Test
    fun aRecordThatIsThisSongIsAccepted() = runTest {
        val (_, subject) = source(TransportResponse(200, "[${record()}]"))

        val answer = subject.fetch(query, localDurationMs = 200_000)

        assertEquals(SourceAnswer.Found("[00:01.00]line"), answer)
    }

    @Test
    fun anInstrumentalIsNotLyrics() = runTest {
        val (_, subject) = source(TransportResponse(200, "[${record(instrumental = true)}]"))

        assertEquals(SourceAnswer.NotFound, subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun aDifferentSongIsRejectedEvenWhenItIsTheOnlyResult() = runTest {
        val (_, subject) = source(
            TransportResponse(200, "[${record(title = "Ya Msafer Wahdak", artist = "Fairuz")}]"),
        )

        assertEquals(SourceAnswer.NotFound, subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun aLengthMoreThanTwoSecondsOffIsRejected() = runTest {
        val (_, subject) = source(TransportResponse(200, "[${record(duration = 260.0)}]"))

        assertEquals(SourceAnswer.NotFound, subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun aTimedFileWinsOverAnUntimedOneForTheSameSong() = runTest {
        val body = "[" + record(synced = null, plain = "plain words") + "," +
            record(synced = "[00:01.00]timed words", plain = "plain words") + "]"
        val (_, subject) = source(TransportResponse(200, body))

        assertEquals(SourceAnswer.Found("[00:01.00]timed words"), subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun anUntimedFileIsStillAccepted() = runTest {
        val (_, subject) = source(TransportResponse(200, "[${record(synced = null, plain = "plain words")}]"))

        assertEquals(SourceAnswer.Found("plain words"), subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun anEmptySearchIsNotFound() = runTest {
        val (_, subject) = source(TransportResponse(200, "[]"))

        assertEquals(SourceAnswer.NotFound, subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun aMissingTrackIsNotFound() = runTest {
        val (_, subject) = source(TransportResponse(404, """{"message":"Failed to find specified track"}"""))

        assertEquals(SourceAnswer.NotFound, subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun beingThrottledIsRetryable() = runTest {
        val (_, subject) = source(TransportResponse(429, """{"name":"RateLimitExceeded"}""", retryAfterSeconds = 30))

        assertEquals(SourceAnswer.Failed(retryable = true), subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun anOfflineTransportIsRetryable() = runTest {
        val (_, subject) = source(TransportResponse(0, ""))

        assertEquals(SourceAnswer.Failed(retryable = true), subject.fetch(query, localDurationMs = 200_000))
    }

    @Test
    fun anUnreadableAnswerIsAFailureRatherThanNoLyrics() = runTest {
        val (_, subject) = source(TransportResponse(200, "<html>not json</html>"))

        assertEquals(SourceAnswer.Failed(retryable = true), subject.fetch(query, localDurationMs = 200_000))
    }
}

/** The small parser the client reads answers with. */
class JsonTest {

    @Test
    fun readsTheShapesTheServiceSends() {
        val value = parseJson("""[{"a":"x","b":12.5,"c":true,"d":null,"e":["y"]}]""")
        val row = (value as JsonValue.Arr).items.single() as JsonValue.Obj

        assertEquals("x", row.stringAt("a"))
        assertEquals(12.5, row.numberAt("b")!!, 0.001)
        assertEquals(true, row.booleanAt("c"))
        assertNull(row.stringAt("d"))
        assertNull(row.stringAt("missing"))
    }

    @Test
    fun readsEscapesAndUnicode() {
        val row = (parseJson("""{"t":"a\"b\\c\nd\u00e9"}""") as JsonValue.Obj)

        assertEquals("a\"b\\c\ndé", row.stringAt("t"))
    }

    @Test
    fun refusesWhatItDoesNotUnderstand() {
        assertNull(parseJson("""[{"a":"x"}"""))
        assertNull(parseJson("not json at all"))
        assertNull(parseJson(""))
        assertNull(parseJson("""[{"a":}]"""))
    }
}
