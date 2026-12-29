package com.venx.player.lyrics

/**
 * The limits the reader applies. The defaults are the ones the tests pin; change them on purpose,
 * not by accident.
 */
data class SidecarPolicy(
    /** Lyrics extensions, in the order they win when one track has more than one sidecar. */
    val extensions: List<String> = listOf("lrc", "txt"),

    /**
     * Similarity below which a declared title or artist counts as a different track. The comparison
     * folds Arabic diacritics, alef/ya/ta-marbuta forms, Arabic-Indic digits, case and punctuation,
     * and falls back to a transliteration key when the two sides are in different scripts.
     */
    val minMetadataSimilarity: Double = 0.60,

    /** Duration slack allowed between a declared `[length:]` and the track's own duration. */
    val durationToleranceMs: Long = 5_000L,

    /** Duration slack as a fraction of the declared length, so long tracks get more room. */
    val durationToleranceFraction: Double = 0.03,
)
