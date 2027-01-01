package com.venx.player.data

/**
 * A JSON reader small enough to read, because this project has no JSON library.
 *
 * The only JSON the app reads is the backup file the old app wrote, and pulling a dependency into
 * a module that has none - with the dependency-verification metadata that goes with it - to read
 * one file shape would cost more than the two hundred lines here. It is strict on purpose: a
 * backup is something a person keeps for years, and a reader that quietly accepts a malformed
 * file is a reader that quietly imports half of one.
 */
sealed interface Json {
    data class Obj(val fields: Map<String, Json>) : Json
    data class Arr(val items: List<Json>) : Json
    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json
    data class Bool(val value: Boolean) : Json
    data object Null : Json

    /** The field when this is an object and the field holds a string, else null. */
    fun string(name: String): String? = (this as? Obj)?.fields?.get(name)?.let { (it as? Str)?.value }

    /** The field when this is an object and the field holds a boolean, else null. */
    fun bool(name: String): Boolean? = (this as? Obj)?.fields?.get(name)?.let { (it as? Bool)?.value }

    /** The field when this is an object and the field holds a number, else null. */
    fun number(name: String): Double? = (this as? Obj)?.fields?.get(name)?.let { (it as? Num)?.value }

    /** The field when this is an object and the field holds an array, else null. */
    fun array(name: String): List<Json>? = (this as? Obj)?.fields?.get(name)?.let { (it as? Arr)?.items }

    companion object {
        /** Parses [text], or returns null when it is not one complete JSON value. */
        fun parse(text: String): Json? = try {
            val reader = Reader(text)
            val value = reader.value()
            reader.skipSpace()
            if (reader.atEnd()) value else null
        } catch (e: Malformed) {
            null
        }
    }
}

private class Malformed : Exception()

private class Reader(private val text: String) {
    private var i = 0

    fun atEnd(): Boolean = i >= text.length

    fun skipSpace() {
        while (i < text.length && text[i].isWhitespace()) i++
    }

    fun value(): Json {
        skipSpace()
        if (atEnd()) throw Malformed()
        return when (val c = text[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> Json.Str(string())
            't' -> literal("true", Json.Bool(true))
            'f' -> literal("false", Json.Bool(false))
            'n' -> literal("null", Json.Null)
            else -> if (c == '-' || c.isDigit()) number() else throw Malformed()
        }
    }

    private fun literal(word: String, value: Json): Json {
        if (i + word.length > text.length || text.substring(i, i + word.length) != word) throw Malformed()
        i += word.length
        return value
    }

    private fun obj(): Json {
        expect('{')
        val fields = LinkedHashMap<String, Json>()
        skipSpace()
        if (peek() == '}') { i++; return Json.Obj(fields) }
        while (true) {
            skipSpace()
            val key = string()
            skipSpace()
            expect(':')
            fields[key] = value()
            skipSpace()
            when (peek()) {
                ',' -> i++
                '}' -> { i++; return Json.Obj(fields) }
                else -> throw Malformed()
            }
        }
    }

    private fun arr(): Json {
        expect('[')
        val items = mutableListOf<Json>()
        skipSpace()
        if (peek() == ']') { i++; return Json.Arr(items) }
        while (true) {
            items += value()
            skipSpace()
            when (peek()) {
                ',' -> i++
                ']' -> { i++; return Json.Arr(items) }
                else -> throw Malformed()
            }
        }
    }

    private fun string(): String {
        expect('"')
        val out = StringBuilder()
        while (true) {
            if (atEnd()) throw Malformed()
            when (val c = text[i]) {
                '"' -> { i++; return out.toString() }
                '\\' -> {
                    i++
                    if (atEnd()) throw Malformed()
                    when (val e = text[i]) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 4 >= text.length) throw Malformed()
                            val hex = text.substring(i + 1, i + 5)
                            out.append(hex.toIntOrNull(16)?.toChar() ?: throw Malformed())
                            i += 4
                        }
                        else -> throw Malformed()
                    }
                    i++
                }
                else -> { out.append(c); i++ }
            }
        }
    }

    private fun number(): Json {
        val start = i
        if (peek() == '-') i++
        while (!atEnd() && (text[i].isDigit() || text[i] in ".eE+-")) i++
        val raw = text.substring(start, i)
        return Json.Num(raw.toDoubleOrNull() ?: throw Malformed())
    }

    private fun peek(): Char = if (atEnd()) throw Malformed() else text[i]

    private fun expect(c: Char) {
        if (atEnd() || text[i] != c) throw Malformed()
        i++
    }
}
