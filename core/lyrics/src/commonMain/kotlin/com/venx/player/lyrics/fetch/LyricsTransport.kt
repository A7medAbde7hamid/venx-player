package com.venx.player.lyrics.fetch

/**
 * One HTTP GET, as small as a seam can be.
 *
 * Everything that knows how to talk to a socket lives behind this, so the client's own logic -
 * what it sends, what it accepts, what it does with a 429 - is tested without one. The tests
 * implement this with a recorder and assert on the exact URL that would have gone out, which is
 * how "only the three fields leave the device" is a test rather than a comment.
 */
fun interface LyricsTransport {

    /** Perform one GET. Must not throw: a transport failure is a [TransportResponse] with a status of 0. */
    suspend fun get(url: String, userAgent: String): TransportResponse
}

/** What came back. [status] 0 means the request never completed - offline, DNS, a dead socket. */
data class TransportResponse(
    val status: Int,
    val body: String,
    /** The `Retry-After` the server asked for, when it sent one. */
    val retryAfterSeconds: Long? = null,
)
