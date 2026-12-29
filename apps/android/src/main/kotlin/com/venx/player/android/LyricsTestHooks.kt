package com.venx.player.android

import com.venx.player.lyrics.fetch.LyricsSource

/**
 * The one seam an instrumented run uses to exercise the lyrics fetch without the network.
 *
 * LRCLIB is someone else's free service with no account and no contract. A test suite that runs
 * on every push must not spend their bandwidth for our convenience, and a test that depends on a
 * live third party fails for reasons that have nothing to do with this code - which is exactly
 * the kind of red run people learn to ignore.
 *
 * So the app fetches for real on a person's phone and does not fetch at all under instrumentation
 * unless a test installs a source here. A test that wants the path end to end installs a recorded
 * response, which keeps the real client, the real parser and the real matching in the loop with a
 * fixed answer behind them.
 *
 * Nothing in production sets this. It is null on a phone.
 */
object LyricsTestHooks {

    /** A source to use instead of LRCLIB, installed by an instrumented test. */
    @Volatile
    var source: LyricsSource? = null
}
