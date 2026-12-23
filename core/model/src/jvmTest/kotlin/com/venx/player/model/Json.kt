package com.venx.player.model

/**
 * A forty-line JSON reader for the corpus test only.
 *
 * kotlinx.serialization is not in the version catalogue, and adding a production
 * dependency to a module that must depend on nothing would be the wrong trade
 * for one test. This reads the six recorded files and nothing else.
 */
sealed interface Json {
    data class Obj(val fields: Map<String, Json>) : Json
    data class Arr(val items: List<Json>) : Json
    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json
    data class Bool(val value: Boolean) : Json
    data object Null : Json
}

fun Json.obj(): Json.Obj = this as Json.Obj
fun Json.arr(): Json.Arr = this as Json.Arr

fun Json.Obj.str(key: String): String = (fields[key] as? Json.Str)?.value ?: ""
fun Json.Obj.strOrNull(key: String): String? = (fields[key] as? Json.Str)?.value
fun Json.Obj.num(key: String): Double = (fields[key] as? Json.Num)?.value ?: 0.0
fun Json.Obj.numOrNull(key: String): Double? = (fields[key] as? Json.Num)?.value
fun Json.Obj.long(key: String): Long = num(key).toLong()
fun Json.Obj.int(key: String): Int = num(key).toInt()
fun Json.Obj.bool(key: String): Boolean = (fields[key] as? Json.Bool)?.value ?: false
fun Json.Obj.arr(key: String): List<Json> = (fields[key] as? Json.Arr)?.items ?: emptyList()
fun Json.Obj.objOrNull(key: String): Json.Obj? = fields[key] as? Json.Obj

fun parseJson(text: String): Json = JsonParser(text).parseValue().let { it }

private class JsonParser(private val s: String) {
    private var i = 0

    fun parseValue(): Json {
        skipWs()
        return when (val c = s[i]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> Json.Str(parseString())
            't' -> { expect("true"); Json.Bool(true) }
            'f' -> { expect("false"); Json.Bool(false) }
            'n' -> { expect("null"); Json.Null }
            else -> {
                if (c == '-' || c.isDigit()) parseNumber() else error("unexpected '$c' at $i")
            }
        }
    }

    private fun parseObject(): Json.Obj {
        val out = LinkedHashMap<String, Json>()
        i++ // {
        skipWs()
        if (s[i] == '}') { i++; return Json.Obj(out) }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs(); i++ // :
            out[key] = parseValue()
            skipWs()
            when (s[i]) {
                ',' -> i++
                '}' -> { i++; return Json.Obj(out) }
                else -> error("expected , or } at $i")
            }
        }
    }

    private fun parseArray(): Json.Arr {
        val out = ArrayList<Json>()
        i++ // [
        skipWs()
        if (s[i] == ']') { i++; return Json.Arr(out) }
        while (true) {
            out.add(parseValue())
            skipWs()
            when (s[i]) {
                ',' -> i++
                ']' -> { i++; return Json.Arr(out) }
                else -> error("expected , or ] at $i")
            }
        }
    }

    private fun parseString(): String {
        val sb = StringBuilder()
        i++ // opening quote
        while (s[i] != '"') {
            val c = s[i]
            if (c == '\\') {
                i++
                when (val e = s[i]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'u' -> { sb.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                    else -> sb.append(e)
                }
                i++
            } else {
                sb.append(c); i++
            }
        }
        i++ // closing quote
        return sb.toString()
    }

    private fun parseNumber(): Json.Num {
        val start = i
        if (s[i] == '-') i++
        while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
        return Json.Num(s.substring(start, i).toDouble())
    }

    private fun expect(word: String) {
        require(s.startsWith(word, i)) { "expected $word at $i" }
        i += word.length
    }

    private fun skipWs() {
        while (i < s.length && s[i].isWhitespace()) i++
    }
}
