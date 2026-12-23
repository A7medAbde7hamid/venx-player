package com.venx.player.model

data class LyricWord(val at: PositionMs, val text: String)

data class LyricLine(
    val at: PositionMs,
    val text: String,
    val words: List<LyricWord> = emptyList(),
)

data class LyricsRecord(
    val lines: List<LyricLine>,
    val offset: OffsetMs = OffsetMs(0),
    val wordLevel: Boolean = false,
)
