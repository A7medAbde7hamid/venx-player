package com.venx.player.lyrics

/**
 * Which line is being sung at [positionMs]: the last line whose start is at or before it.
 *
 * -1 before the first timed line, which is the intro of the song. A line the file gave no time for
 * never becomes current, because the file did not say when it happens and picking one would put
 * the wrong line in the accent colour - worse than leaving every line the same weight.
 *
 * This lives here rather than in the screen because it is a rule about the lyrics data, and here
 * it can be tested without a device.
 */
fun currentLineIndex(starts: List<Long?>, positionMs: Long): Int {
    var found = -1
    starts.forEachIndexed { index, start ->
        if (start != null && start <= positionMs) found = index
    }
    return found
}
