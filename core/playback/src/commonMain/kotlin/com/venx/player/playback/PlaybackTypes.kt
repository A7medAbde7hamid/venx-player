package com.venx.player.playback

/**
 * The contract's own types (FINAL_ARCHITECTURE.md 5.2).
 *
 * They live in core:playback rather than core:model because they describe what
 * happened, not what is true. FINAL_ARCHITECTURE names all four and does not
 * specify their cases or fields, so three of them are declared as sealed types
 * with no members yet: those shapes are the build side's to fill as the machine
 * is implemented, and an empty sealed type says "not specified yet" instead of
 * inventing cases that someone would then implement against.
 */
sealed interface QueueOrigin

sealed interface QueueTransition

sealed interface EngineEvent

/**
 * What the engine hands back once a track is prepared for playback.
 *
 * It carries the generation the queue minted when it asked for that prepare, and
 * the ended event echoes it back. The machine must not read its own counter at
 * callback time: a late ended event for a track the queue has already left would
 * then match the current counter, and the anti-double-advance check would pass
 * on exactly the case it exists to catch.
 */
sealed interface Prepared {
    val generation: Long
}
