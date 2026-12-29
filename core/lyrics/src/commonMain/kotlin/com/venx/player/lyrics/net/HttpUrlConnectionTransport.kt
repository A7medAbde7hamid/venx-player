package com.venx.player.lyrics.net

import com.venx.player.lyrics.fetch.LyricsTransport
import com.venx.player.lyrics.fetch.TransportResponse
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one place in the app that opens a socket.
 *
 * It exists for exactly two things, per the published policy: fetching the lyrics for a song when
 * it is added to the library, and downloading a song from a catalogue source. This file is the
 * first; the catalogue will be the second. `tools/ci/product_constraints.py` holds the list of
 * files allowed to contain a network call, and this path is on it - a build that adds a third
 * place fails until someone writes it down.
 *
 * Timeouts are short on purpose. This runs on a phone that may be on a train: a request that
 * cannot finish in ten seconds is a request the person did not ask for and should not wait on.
 * Nothing here throws; a failure is a status of 0, which the client turns into a value.
 */
class HttpUrlConnectionTransport(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 10_000,
) : LyricsTransport {

    override suspend fun get(url: String, userAgent: String): TransportResponse = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "application/json")
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = true
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
            TransportResponse(status, body, retryAfter)
        } catch (e: Exception) {
            // Offline, a DNS failure, a socket that died mid-read. The caller decides what that
            // means; a person is never shown it.
            TransportResponse(status = 0, body = "")
        } finally {
            try {
                connection?.disconnect()
            } catch (e: Exception) {
                // Nothing to do and nothing worth reporting.
            }
        }
    }
}
