package com.venx.player.lyrics

/** What a sidecar file parsed into, before it is checked against the track. */
internal data class ParsedSidecar(
    val lines: List<LyricsLine>,
    val timing: Timing,
    val declared: DeclaredTags,
)

/**
 * Parses `.lrc` and plain `.txt` sidecars.
 *
 * LRC: leading `[mm:ss.xx]` timestamps (also `[mm:ss:xx]`, `[mm:ss]`, and several on one line), the
 * ID tags `[ti:]`, `[ar:]`, `[al:]`, `[length:]` and `[offset:]`, and the text after them. A
 * bracketed group that is neither a timestamp nor an ID tag (`[Chorus]`, `[Verse 2]`) stays in the
 * line's text, because it is part of what the file says.
 *
 * Blank lines are dropped in both formats. Timing is never invented: a line the file gives no time
 * for keeps a null start.
 */
internal object SidecarParser {

    private val TIMESTAMP = Regex("^(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?$")
    private val TAG = Regex("^([A-Za-z][A-Za-z0-9_#-]{0,15}):(.*)$")

    fun parse(text: String, format: SidecarFormat): ParsedSidecar {
        val stripped = stripBom(text)
        var declared = DeclaredTags()
        val parsed = ArrayList<LyricsLine>()

        for (rawLine in stripped.split("\r\n", "\n", "\r")) {
            var rest = rawLine.trim()
            if (rest.isEmpty()) continue

            if (format == SidecarFormat.PLAIN) {
                parsed.add(LyricsLine(rest, null))
                continue
            }

            val times = ArrayList<Long>()
            while (rest.startsWith("[")) {
                val close = rest.indexOf(']')
                if (close < 0) break
                val inside = rest.substring(1, close)
                val time = parseTimestamp(inside)
                if (time != null) {
                    times.add(time)
                    rest = rest.substring(close + 1)
                    continue
                }
                val tag = TAG.matchEntire(inside)
                if (tag != null) {
                    declared = applyTag(declared, tag.groupValues[1].lowercase(), tag.groupValues[2].trim())
                    rest = rest.substring(close + 1)
                    continue
                }
                break
            }

            val lineText = rest.trim()
            if (lineText.isEmpty()) continue
            if (times.isEmpty()) {
                parsed.add(LyricsLine(lineText, null))
            } else {
                for (time in times) parsed.add(LyricsLine(lineText, time))
            }
        }

        val shifted = if (declared.offsetMs == 0L) {
            parsed
        } else {
            val offset = declared.offsetMs
            parsed.map { line -> line.copy(startMs = line.startMs?.let { (it + offset).coerceAtLeast(0L) }) }
        }

        val timed = shifted.count { it.startMs != null }
        val timing = when {
            timed == 0 -> Timing.UNSYNCED
            timed == shifted.size -> Timing.SYNCED
            else -> Timing.MIXED
        }
        val ordered = if (timing == Timing.SYNCED) shifted.sortedBy { it.startMs } else shifted
        return ParsedSidecar(ordered, timing, declared)
    }

    /** `mm:ss`, `mm:ss.xx` or `mm:ss:xx` as milliseconds, or null when this is not a timestamp. */
    fun parseTimestamp(raw: String): Long? {
        val match = TIMESTAMP.matchEntire(raw.trim()) ?: return null
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        if (seconds >= 60L) return null
        val fractionRaw = match.groupValues[3]
        val fraction = when {
            fractionRaw.isEmpty() -> 0L
            fractionRaw.length == 1 -> fractionRaw.toLong() * 100L
            fractionRaw.length == 2 -> fractionRaw.toLong() * 10L
            else -> fractionRaw.toLong()
        }
        return minutes * 60_000L + seconds * 1_000L + fraction
    }

    private fun applyTag(declared: DeclaredTags, key: String, value: String): DeclaredTags = when (key) {
        "ti" -> declared.copy(title = value.ifEmpty { null })
        "ar" -> declared.copy(artist = value.ifEmpty { null })
        "al" -> declared.copy(album = value.ifEmpty { null })
        "length" -> declared.copy(lengthMs = parseTimestamp(value) ?: declared.lengthMs)
        "offset" -> declared.copy(offsetMs = value.replace("+", "").trim().toLongOrNull() ?: declared.offsetMs)
        else -> declared
    }

    private fun stripBom(text: String): String =
        if (text.startsWith("\uFEFF")) text.substring(1) else text
}
