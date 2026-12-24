package com.venx.player.ui

import com.venx.player.ui.model.DurationMs
import com.venx.player.ui.model.PositionMs

/** 3:42, or 1:02:07 above an hour. Tabular numerals keep the width steady while playing. */
fun formatTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

fun formatTime(duration: DurationMs): String = formatTime(duration.value)
fun formatTime(position: PositionMs): String = formatTime(position.value)

/** "8h 42m" for a library total. */
fun formatTotal(ms: Long): String {
    val minutes = ms / 60000
    val hours = minutes / 60
    val rest = minutes % 60
    return if (hours > 0) "${hours}h ${rest}m" else "${rest}m"
}

fun progressFraction(position: Long, duration: Long): Float {
    if (duration <= 0L) return 0f
    return (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
}
