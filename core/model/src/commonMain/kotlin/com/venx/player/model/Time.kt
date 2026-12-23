package com.venx.player.model

/**
 * INV-2: a time quantity carries its unit in its type, never in a comment.
 *
 * There is deliberately no `Sec` type here. The old application's worst defect
 * was a seconds/milliseconds mismatch between the page and the native layer, and
 * the way that stays impossible is that the model has exactly one time unit:
 * seconds exist only at the boundary, where the conversion is named.
 */
@JvmInline
value class PositionMs(val value: Long)

@JvmInline
value class DurationMs(val value: Long) {
    init { require(value >= 0) { "DurationMs must not be negative" } }
}

@JvmInline
value class OffsetMs(val value: Long)

/** Playback speed. 1.0 is normal; the corpus records the values the old app accepted. */
@JvmInline
value class PlaybackRate(val value: Float) {
    init { require(value > 0f) { "PlaybackRate must be positive" } }
}

/** Output level, 0..1. */
@JvmInline
value class Volume(val value: Float) {
    init { require(value in 0f..1f) { "Volume must be between 0 and 1" } }
}
