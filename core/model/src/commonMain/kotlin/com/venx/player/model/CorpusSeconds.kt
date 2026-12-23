package com.venx.player.model

/**
 * The one place seconds become milliseconds.
 *
 * The recorded corpus reports seconds because that is what the old app's DOM
 * element gave it. The model holds milliseconds. The conversion lives here, by
 * name, so it happens once at the boundary instead of becoming a habit.
 */
object CorpusSeconds {
    fun toMs(seconds: Double): PositionMs = PositionMs((seconds * 1000.0).toLong())
    fun toMs(seconds: Long): PositionMs = PositionMs(seconds * 1000L)
}
