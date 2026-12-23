package com.venx.player.playback

/**
 * The contract's own types (FINAL_ARCHITECTURE.md 5.2).
 *
 * They live in core:playback rather than core:model because they describe what
 * happened, not what is true. FINAL_ARCHITECTURE names all four and does not
 * specify their cases or fields, so these are declared as sealed types with no
 * members yet: the shapes are the build side's to fill as the machine is
 * implemented, and an empty sealed type says "not specified yet" instead of
 * inventing cases that someone would then implement against.
 */
sealed interface QueueOrigin

sealed interface QueueTransition

sealed interface EngineEvent

sealed interface Prepared
