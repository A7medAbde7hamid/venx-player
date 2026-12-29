package com.venx.player.lyrics

/**
 * Whether decoded bytes look like text at all.
 *
 * A sidecar's encoding cannot always be told apart from noise: Windows-1256 maps almost every byte
 * to some character, so a JPEG renamed to `.lrc` decodes to something. Control characters are the
 * signal that survives: lyric files carry tabs, newlines and carriage returns and nothing else below
 * U+0020, so a file that is mostly control characters is not lyrics.
 */
internal object TextQuality {

    fun looksLikeText(text: String): Boolean {
        if (text.isEmpty()) return true
        var control = 0
        for (ch in text) {
            val allowed = ch == '\n' || ch == '\r' || ch == '\t'
            if (!allowed && ch.isISOControl()) control++
        }
        return control.toDouble() / text.length.toDouble() <= MAX_CONTROL_SHARE
    }

    private const val MAX_CONTROL_SHARE = 0.01
}
