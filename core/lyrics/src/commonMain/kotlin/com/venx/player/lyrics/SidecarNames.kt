package com.venx.player.lyrics

/**
 * Finds the sidecar that belongs to a track: same folder, same base name, lyrics extension.
 *
 * The base-name comparison is exact after folding (Unicode forms, case, Arabic diacritics, tatweel,
 * alef/ya/ta-marbuta variants), so a sidecar whose name is a *near* miss is not picked up. A
 * transliterated file name ("Ya Msafer.lrc" beside "يا مسافر.mp3") is therefore not matched: that
 * pairing cannot be told apart from a different track's file, and showing the wrong words is worse
 * than showing none.
 */
internal object SidecarNames {

    /** The sidecar's entry name, or null when this track has none. */
    fun resolve(request: LyricsRequest, entries: List<String>, policy: SidecarPolicy): String? {
        val wanted = baseName(request.fileName) ?: return null
        val wantedKey = TextKeys.nameKey(wanted)
        if (wantedKey.isEmpty()) return null

        var best: String? = null
        var bestPriority = Int.MAX_VALUE
        for (entry in entries) {
            val dot = entry.lastIndexOf('.')
            if (dot <= 0 || dot == entry.length - 1) continue
            val base = entry.substring(0, dot)
            val extension = entry.substring(dot + 1)
            val priority = policy.extensions.indexOfFirst { it.equals(extension, ignoreCase = true) }
            if (priority < 0) continue
            if (TextKeys.nameKey(base) != wantedKey) continue
            if (priority < bestPriority || (priority == bestPriority && best != null && entry < best)) {
                best = entry
                bestPriority = priority
            }
        }
        return best
    }

    /** The file name without its folder or its extension. */
    fun baseName(fileName: String): String? {
        val cut = maxOf(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'))
        val name = if (cut >= 0) fileName.substring(cut + 1) else fileName
        val dot = name.lastIndexOf('.')
        if (dot <= 0) return null
        return name.substring(0, dot)
    }
}
