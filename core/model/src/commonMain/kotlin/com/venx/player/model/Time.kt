package com.venx.player.model

/**
 * INV-2: milliseconds everywhere, with the unit in the type name. A bare Long
 * is what let the old app pass seconds into a millisecond field.
 */
@JvmInline
value class Ms(val value: Long)

@JvmInline
value class Sec(val value: Long) {
    fun toMs(): Ms = Ms(value * 1000)
}
