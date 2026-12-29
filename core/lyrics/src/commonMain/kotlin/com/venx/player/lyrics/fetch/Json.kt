package com.venx.player.lyrics.fetch

/**
 * Just enough JSON to read one lyrics service's answers, and no dependency to do it.
 *
 * The alternative was a serialisation library in a module whose whole job is a small, reviewable
 * promise about what leaves the device. The shapes this has to read are fixed and shallow - an
 * array of objects with strings, numbers, booleans and nulls - so a parser of a hundred lines with
 * its own tests is smaller than the dependency would be, and it cannot quietly start deserialising
 * something nobody looked at.
 *
 * It is deliberately strict: anything it does not understand returns null rather than a guess, and
 * a caller that gets null treats the answer as unreadable rather than as an empty result.
 */
internal sealed interface JsonValue {
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
}

internal class JsonParser(private val text: String) {

    private var at = 0

    fun parse(): JsonValue? {
        skipSpace()
        val value = readValue() ?: return null
        skipSpace()
        return if (at == text.length) value else null
    }

    private fun readValue(): JsonValue? {
        if (at >= text.length) return null
        return when (text[at]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()?.let { JsonValue.Str(it) }
            't' -> literal("true", JsonValue.Bool(true))
            'f' -> literal("false", JsonValue.Bool(false))
            'n' -> literal("null", JsonValue.Null)
            else -> readNumber()
        }
    }

    private fun literal(word: String, value: JsonValue): JsonValue? {
        if (!text.startsWith(word, at)) return null
        at += word.length
        return value
    }

    private fun readObject(): JsonValue? {
        at++ // {
        val fields = LinkedHashMap<String, JsonValue>()
        skipSpace()
        if (at < text.length && text[at] == '}') {
            at++
            return JsonValue.Obj(fields)
        }
        while (true) {
            skipSpace()
            val key = readString() ?: return null
            skipSpace()
            if (at >= text.length || text[at] != ':') return null
            at++
            skipSpace()
            val value = readValue() ?: return null
            fields[key] = value
            skipSpace()
            if (at >= text.length) return null
            when (text[at]) {
                ',' -> at++
                '}' -> {
                    at++
                    return JsonValue.Obj(fields)
                }
                else -> return null
            }
        }
    }

    private fun readArray(): JsonValue? {
        at++ // [
        val items = ArrayList<JsonValue>()
        skipSpace()
        if (at < text.length && text[at] == ']') {
            at++
            return JsonValue.Arr(items)
        }
        while (true) {
            skipSpace()
            val value = readValue() ?: return null
            items += value
            skipSpace()
            if (at >= text.length) return null
            when (text[at]) {
                ',' -> at++
                ']' -> {
                    at++
                    return JsonValue.Arr(items)
                }
                else -> return null
            }
        }
    }

    private fun readString(): String? {
        if (at >= text.length || text[at] != '"') return null
        at++
        val out = StringBuilder()
        while (at < text.length) {
            val c = text[at]
            when {
                c == '"' -> {
                    at++
                    return out.toString()
                }
                c == '\\' -> {
                    at++
                    if (at >= text.length) return null
                    when (val escape = text[at]) {
                        '"', '\\', '/' -> out.append(escape)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (at + 4 >= text.length) return null
                            val hex = text.substring(at + 1, at + 5)
                            val code = hex.toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            at += 4
                        }
                        else -> return null
                    }
                    at++
                }
                else -> {
                    out.append(c)
                    at++
                }
            }
        }
        return null
    }

    private fun readNumber(): JsonValue? {
        val start = at
        if (at < text.length && (text[at] == '-' || text[at] == '+')) at++
        var digits = 0
        while (at < text.length && (text[at].isDigit() || text[at] == '.' || text[at] == 'e' || text[at] == 'E' || text[at] == '-' || text[at] == '+')) {
            if (text[at].isDigit()) digits++
            at++
        }
        if (digits == 0) return null
        val number = text.substring(start, at).toDoubleOrNull() ?: return null
        return JsonValue.Num(number)
    }

    private fun skipSpace() {
        while (at < text.length && text[at].isWhitespace()) at++
    }
}

/** Read a document. Null means "not JSON I understand", which a caller must not read as empty. */
internal fun parseJson(text: String): JsonValue? = JsonParser(text).parse()

/** The string at [field], or null when it is absent, null, or not a string. */
internal fun JsonValue.Obj.stringAt(field: String): String? = (fields[field] as? JsonValue.Str)?.value

/** The number at [field], or null. */
internal fun JsonValue.Obj.numberAt(field: String): Double? = (fields[field] as? JsonValue.Num)?.value

/** The boolean at [field], or null when absent. */
internal fun JsonValue.Obj.booleanAt(field: String): Boolean? = (fields[field] as? JsonValue.Bool)?.value
