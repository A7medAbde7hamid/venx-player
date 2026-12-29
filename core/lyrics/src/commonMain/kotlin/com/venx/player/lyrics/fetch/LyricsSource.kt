package com.venx.player.lyrics.fetch

/**
 * Where lyrics come from when they are not already on the device.
 *
 * The interface exists so the fetching can be built, tested and reasoned about before anything
 * is allowed to make a request. The only implementation that ships will be the one the policy
 * describes; a fake in the tests is the only other one there is.
 */
interface LyricsSource {

    /** The source's own name, kept in the cache so a stored answer can say where it came from. */
    val id: String

    /**
     * Ask for one song's lyrics.
     *
     * A source may throw - a socket does - and the fetcher treats that as a failure rather than
     * letting it reach a screen. It should not throw for "not found": that is [SourceAnswer.NotFound]
     * and it means something different.
     */
    suspend fun fetch(query: LyricsQuery): SourceAnswer
}

/** What a source said. Three answers, because a fourth would only invite guessing. */
sealed interface SourceAnswer {

    /** Lyrics, as the source's own text: `.lrc` when it carries timing, plain lines when it does not. */
    data class Found(val text: String) : SourceAnswer

    /** The source answered, and it has nothing for this song. */
    data object NotFound : SourceAnswer

    /** The source could not answer. [retryable] is the source's own judgement, not a promise. */
    data class Failed(val retryable: Boolean) : SourceAnswer
}
