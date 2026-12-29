package com.venx.player.ui.state

/**
 * A count in front of a word, spelled the way English spells it: "1 track", "4 tracks".
 *
 * Every screen that puts a number in front of a noun needs this, and each one getting it right by
 * hand is how "1 tracks" reaches a phone. The library's album rows had it in the frames from
 * 29 December, next to a real album with one song in it, and a person reads that as the app not
 * being finished - which is a fair reading of a sentence nobody would write.
 */
fun countOf(count: Int, singular: String, plural: String = singular + "s"): String =
    if (count == 1) "1 $singular" else "$count $plural"
