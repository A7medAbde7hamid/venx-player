package com.venx.player.model

/**
 * The browser build's backup file, read into the same [Backup] a restore already understands.
 *
 * The old app wrote JSON: `{app: "venx", version: 1, tracks: [...], playlists: [...],
 * settings: {...}}`. Its rows are keyed by the file's path on the machine the browser saw, which
 * is not a thing this phone can look up, so an imported row is matched by name - the same fallback
 * a restore uses for a row that moved.
 *
 * Three things the old file does not carry, and what is done about each:
 * - a length, so a row is matched on title and artist alone (see [Restore]);
 * - a time for a play, so a count moves without claiming to know when;
 * - a duration for the album colours, which the old app never kept - it recomputed them.
 *
 * The parser is written here rather than pulled in as a dependency: it reads one document shape,
 * it refuses anything it does not recognise, and a JSON library in the core would be a dependency
 * for every build of every module to read one file once.
 */
object OldBackup {

    /** What the old file says it is. A file that does not say this is not one of ours. */
    const val APP = "venx"
    const val VERSION = 1

    fun parse(text: String): OldBackupRead {
        val root = try {
            JsonReader(text).parseDocument()
        } catch (e: IllegalArgumentException) {
            return OldBackupRead.NotOne(e.message ?: "the file is not JSON")
        }
        if (root !is Map<*, *>) return OldBackupRead.NotOne("the file is not a JSON object")
        if (root["app"] != APP) return OldBackupRead.NotOne("it is not a VENX backup")
        val version = (root["version"] as? Double)?.toInt()
        if (version != VERSION) return OldBackupRead.NotOne("it is version $version, and this build reads $VERSION")

        val rows = mutableListOf<OldRow>()
        val tracks = root["tracks"] as? List<*> ?: emptyList<Any?>()
        for (entry in tracks) {
            val row = entry as? Map<*, *> ?: continue
            val key = row["key"] as? String ?: continue
            if (key.isBlank()) continue
            rows += OldRow(
                key = key,
                title = row["title"] as? String ?: key.substringAfterLast('/'),
                artist = row["artist"] as? String,
                favourite = row["fav"] == true,
                playCount = (row["playCount"] as? Double)?.toInt() ?: 0,
            )
        }
        val byKey = rows.associateBy { it.key }

        val playlists = mutableListOf<BackupPlaylist>()
        val playlistRows = root["playlists"] as? List<*> ?: emptyList<Any?>()
        for (entry in playlistRows) {
            val row = entry as? Map<*, *> ?: continue
            val name = (row["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) continue
            val keys = row["trackKeys"] as? List<*> ?: emptyList<Any?>()
            val entries = keys.mapNotNull { key ->
                val text = key as? String ?: return@mapNotNull null
                val known = byKey[text]
                BackupTrack(
                    // The old key is a path on another machine, so it is carried but will not
                    // resolve here; the title and artist are what find the row.
                    path = text,
                    title = known?.title ?: text.substringAfterLast('/'),
                    artist = known?.artist,
                    durationMs = 0L,
                )
            }
            playlists += BackupPlaylist(
                id = "old-$name",
                name = name,
                createdAtMs = 0L,
                updatedAtMs = 0L,
                entries = entries,
            )
        }

        return OldBackupRead.Read(
            Backup(
                createdAtMs = 0L,
                settings = settingsFrom(root["settings"] as? Map<*, *>),
                favourites = rows.filter { it.favourite }.map { it.asBackupTrack() },
                playlists = playlists,
                plays = rows.filter { it.playCount > 0 }
                    .map { BackupPlay(it.asBackupTrack(), it.playCount, 0L) },
                accents = emptyMap(),
            ),
        )
    }

    /**
     * The old settings, mapped onto the ones this build has.
     *
     * Only the values that exist on both sides are carried: the old app had six palettes and seven
     * seek shapes, this one has three and six, and a choice with no equivalent is left at its
     * default rather than being bent into the nearest one. The one that maps exactly is the accent:
     * the old app's "art" is this app's artwork choice.
     */
    private fun settingsFrom(raw: Map<*, *>?): AppSettings? {
        if (raw == null) return null
        val defaults = AppSettings()
        val theme = when (raw["theme"] as? String) {
            "ink" -> ThemeChoice.INK
            "amoled" -> ThemeChoice.AMOLED
            "porcelain" -> ThemeChoice.PORCELAIN
            "system" -> ThemeChoice.SYSTEM
            else -> defaults.theme
        }
        val language = when (raw["lang"] as? String) {
            "en" -> LanguageChoice.ENGLISH
            "ar" -> LanguageChoice.ARABIC
            "system" -> LanguageChoice.SYSTEM
            else -> defaults.language
        }
        val sort = when (raw["sort"] as? String) {
            "title" -> LibrarySort.TITLE
            "artist" -> LibrarySort.ARTIST
            "album" -> LibrarySort.ALBUM
            "added" -> LibrarySort.DATE_ADDED
            "duration" -> LibrarySort.DURATION
            else -> defaults.librarySort
        }
        val seek = when (raw["seek"] as? String) {
            "bar" -> SeekStyle.Bar
            "ring", "playring" -> SeekStyle.Ring
            "arc" -> SeekStyle.Arc
            "wave" -> SeekStyle.Wave
            "segments" -> SeekStyle.Blocks
            else -> defaults.seekStyle
        }
        return AppSettings(
            theme = theme,
            language = language,
            reduceMotion = defaults.reduceMotion,
            librarySort = sort,
            seekStyle = seek,
        )
    }

    private data class OldRow(
        val key: String,
        val title: String,
        val artist: String?,
        val favourite: Boolean,
        val playCount: Int,
    ) {
        fun asBackupTrack() = BackupTrack(path = key, title = title, artist = artist, durationMs = 0L)
    }
}

/** What came back from reading an old backup: the backup, or why the file is not one. */
sealed interface OldBackupRead {
    data class Read(val backup: Backup) : OldBackupRead
    data class NotOne(val reason: String) : OldBackupRead
}

/**
 * A JSON reader for one document: objects, arrays, strings, numbers, booleans and null.
 *
 * Named for what it is rather than "Json": a class called Json in this package is one name clash
 * away from a dependency's own, and the clash that happened here was an InstantiationError from a
 * class the tests never wrote.
 *
 * Strict on purpose. A backup is a file a person can hand-edit, and a reader that guessed at a
 * malformed document would import half of it and say it worked. Everything it does not understand
 * is an error with the offset, so the person is told the file is broken rather than told their
 * playlists came across when they did not.
 */
internal class JsonReader(private val text: String) {

    private var at = 0

    fun parseDocument(): Any? {
        val value = parseValue()
        skipSpace()
        if (at != text.length) fail("trailing text after the document")
        return value
    }

    private fun parseValue(): Any? {
        skipSpace()
        if (at >= text.length) fail("the document ends early")
        return when (val c = text[at]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            else -> if (c == '-' || c.isDigit()) parseNumber() else fail("unexpected '$c'")
        }
    }

    private fun parseObject(): Map<String, Any?> {
        expect('{')
        val result = LinkedHashMap<String, Any?>()
        skipSpace()
        if (peek() == '}') { at++; return result }
        while (true) {
            skipSpace()
            val key = parseString()
            skipSpace()
            expect(':')
            result[key] = parseValue()
            skipSpace()
            when (peek()) {
                ',' -> at++
                '}' -> { at++; return result }
                else -> fail("expected ',' or '}'")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        expect('[')
        val result = mutableListOf<Any?>()
        skipSpace()
        if (peek() == ']') { at++; return result }
        while (true) {
            result += parseValue()
            skipSpace()
            when (peek()) {
                ',' -> at++
                ']' -> { at++; return result }
                else -> fail("expected ',' or ']'")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val out = StringBuilder()
        while (true) {
            if (at >= text.length) fail("a string does not close")
            when (val c = text[at]) {
                '"' -> { at++; return out.toString() }
                '\\' -> {
                    at++
                    if (at >= text.length) fail("a string ends after a backslash")
                    when (val escape = text[at]) {
                        '"', '\\', '/' -> { out.append(escape); at++ }
                        'b' -> { out.append('\b'); at++ }
                        'f' -> { out.append('\u000C'); at++ }
                        'n' -> { out.append('\n'); at++ }
                        'r' -> { out.append('\r'); at++ }
                        't' -> { out.append('\t'); at++ }
                        'u' -> {
                            if (at + 4 >= text.length) fail("a \\u escape is short")
                            val hex = text.substring(at + 1, at + 5)
                            val code = hex.toIntOrNull(16) ?: fail("a \\u escape is not hex")
                            out.append(code.toChar())
                            at += 5
                        }
                        else -> fail("unknown escape '\\$escape'")
                    }
                }
                else -> { out.append(c); at++ }
            }
        }
    }

    private fun parseNumber(): Double {
        val start = at
        if (peek() == '-') at++
        while (at < text.length && (text[at].isDigit() || text[at] in ".eE+-")) at++
        return text.substring(start, at).toDoubleOrNull() ?: fail("a number is malformed")
    }

    private fun literal(word: String, value: Any?): Any? {
        if (!text.startsWith(word, at)) fail("expected $word")
        at += word.length
        return value
    }

    private fun peek(): Char = if (at < text.length) text[at] else fail("the document ends early")

    private fun expect(c: Char) {
        if (peek() != c) fail("expected '$c'")
        at++
    }

    private fun skipSpace() {
        while (at < text.length && text[at].isWhitespace()) at++
    }

    private fun fail(what: String): Nothing =
        throw IllegalArgumentException("$what at offset $at")
}
