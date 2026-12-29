package com.venx.player.lyrics

/**
 * Reads the lyrics file that sits beside a track's audio file.
 *
 * This is the whole of the local lyrics path: no network, no service, no cache to warm. The caller
 * supplies the folder ([SidecarDirectory]); the reader finds the file with the track's base name,
 * decodes it, parses it, checks that it is about this track, and returns either the lyrics or a
 * reason there are none. Every failure is an ordinary empty result, never an exception.
 */
class SidecarLyricsReader(private val policy: SidecarPolicy = SidecarPolicy()) {

    fun read(request: LyricsRequest, directory: SidecarDirectory?): LyricsResult {
        if (directory == null) return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)

        val entries = try {
            directory.entries()
        } catch (e: Exception) {
            emptyList()
        }

        val sidecarName = SidecarNames.resolve(request, entries, policy)
            ?: return LyricsResult.Unavailable(UnavailableReason.NO_SIDECAR)

        val text = try {
            directory.readText(sidecarName)
        } catch (e: Exception) {
            null
        } ?: return LyricsResult.Unavailable(UnavailableReason.SIDECAR_UNREADABLE)

        if (text.isBlank()) return LyricsResult.Unavailable(UnavailableReason.SIDECAR_EMPTY)
        if (!TextQuality.looksLikeText(text)) {
            return LyricsResult.Unavailable(UnavailableReason.SIDECAR_UNREADABLE)
        }

        val format = if (sidecarName.substringAfterLast('.', "").equals("lrc", ignoreCase = true)) {
            SidecarFormat.LRC
        } else {
            SidecarFormat.PLAIN
        }

        val parsed = SidecarParser.parse(text, format)
        if (parsed.lines.isEmpty()) return LyricsResult.Unavailable(UnavailableReason.SIDECAR_EMPTY)

        val conflict = SidecarVerifier.conflict(request, parsed.declared, policy)
        if (conflict != null) {
            return LyricsResult.Unavailable(UnavailableReason.NOT_THIS_TRACK, conflict)
        }

        return LyricsResult.Available(
            Lyrics(
                lines = parsed.lines,
                timing = parsed.timing,
                format = format,
                sidecarName = sidecarName,
                declared = parsed.declared,
            ),
        )
    }
}
