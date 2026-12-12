/**
 * A small JSON reader (P-252a): the response of the JVM compiler to a compile request (cli/.../CompileMain.kt) and the output of `go mod download -json`. Objects keep the
 * order of their members, numbers stay text. What it cannot read is a [JsonException].
 */
class JsonException(message: String) : Exception(message)

abstract class JsonValue

class JsonText(val text: String) : JsonValue()

class JsonNumber(val text: String) : JsonValue()

class JsonBool(val value: Boolean) : JsonValue()

class JsonNull : JsonValue()

class JsonArray(val items: List<JsonValue>) : JsonValue()

class JsonObject(val members: List<Pair<String, JsonValue>>) : JsonValue() {
    /** The value of the member [key] (the last one when it is there twice), or null. */
    fun get(key: String): JsonValue? = members.lastOrNull { it.first == key }?.second

    /** The string member [key]; null when it is absent or `null`, a [JsonException] when it is something else. */
    fun string(key: String): String? {
        val v = get(key) ?: return null
        if (v is JsonNull) return null
        if (v is JsonText) return v.text
        throw JsonException("'$key' is not a string")
    }

    /** The integer member [key], or null when it is absent or no integer. */
    fun int(key: String): Int? {
        val v = get(key)
        return if (v is JsonNumber) v.text.toIntOrNull() else null
    }
}

/** The value of the JSON text [text]. */
fun parseJson(text: String): JsonValue {
    val p = JsonParser(text)
    p.skip()
    val v = p.value()
    p.skip()
    if (p.i != text.length) p.fail("unexpected text after the value")
    return v
}

class JsonParser(private val s: String) {
    var i = 0

    fun fail(what: String): Nothing = throw JsonException("$what at offset $i")

    fun skip() {
        while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
    }

    private fun peek(): Char {
        if (i >= s.length) fail("unexpected end")
        return s[i]
    }

    fun value(): JsonValue {
        val c = peek()
        if (c == '{') return obj()
        if (c == '[') return arr()
        if (c == '"') return JsonText(str())
        if (c == 't') return literal("true", JsonBool(true))
        if (c == 'f') return literal("false", JsonBool(false))
        if (c == 'n') return literal("null", JsonNull())
        if (c == '-' || (c >= '0' && c <= '9')) return num()
        fail("unexpected '$c'")
    }

    private fun literal(word: String, v: JsonValue): JsonValue {
        if (!startsAt(s, i, word)) fail("bad literal")
        i += word.length
        return v
    }

    private fun num(): JsonValue {
        val start = i
        if (s[i] == '-') i++
        while (i < s.length && ((s[i] >= '0' && s[i] <= '9') || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
        return JsonNumber(s.substring(start, i))
    }

    private fun obj(): JsonValue {
        val members = ArrayList<Pair<String, JsonValue>>()
        i++
        skip()
        if (peek() == '}') {
            i++
            return JsonObject(members)
        }
        while (true) {
            skip()
            if (peek() != '"') fail("a member name expected")
            val key = str()
            skip()
            if (peek() != ':') fail("':' expected")
            i++
            skip()
            members.add(Pair(key, value()))
            skip()
            val c = peek()
            i++
            if (c == '}') return JsonObject(members)
            if (c != ',') fail("',' or '}' expected")
        }
    }

    private fun arr(): JsonValue {
        val items = ArrayList<JsonValue>()
        i++
        skip()
        if (peek() == ']') {
            i++
            return JsonArray(items)
        }
        while (true) {
            skip()
            items.add(value())
            skip()
            val c = peek()
            i++
            if (c == ']') return JsonArray(items)
            if (c != ',') fail("',' or ']' expected")
        }
    }

    private fun hex4(): Int {
        if (i + 4 > s.length) fail("a short \\u escape")
        val v = s.substring(i, i + 4).toIntOrNull(16) ?: fail("a bad \\u escape")
        i += 4
        return v
    }

    /**
     * The string at the opening quote; `\uXXXX` escapes, a surrogate pair as one code point. Strings are UTF-8 and indexed by byte: the text between escapes is copied as it is
     * (a byte of a multi-byte character never reads as `"` or `\`).
     */
    fun str(): String {
        val sb = StringBuilder()
        i++
        while (true) {
            var j = i
            while (j < s.length && s[j] != '"' && s[j] != '\\') j++
            if (j >= s.length) fail("an unterminated string")
            sb.append(s.substring(i, j))
            i = j + 1
            if (s[j] == '"') return sb.toString()
            if (i >= s.length) fail("an unterminated string")
            val e = s[i++]
            if (e == 'n') sb.append('\n')
            else if (e == 't') sb.append('\t')
            else if (e == 'r') sb.append('\r')
            else if (e == 'b') sb.append('\b')
            else if (e == 'f') sb.append('\u000C')
            else if (e == 'u') {
                var code = hex4()
                if (code >= 0xD800 && code < 0xDC00 && startsAt(s, i, "\\u")) {
                    i += 2
                    val low = hex4()
                    if (low >= 0xDC00 && low < 0xE000) code = 0x10000 + (code - 0xD800) * 0x400 + (low - 0xDC00) else fail("a lone surrogate")
                }
                sb.append(code.toChar())
            } else sb.append(e)
        }
    }
}

/** True when [text] holds [word] at the byte index [at]. */
fun startsAt(text: String, at: Int, word: String): Boolean = at + word.length <= text.length && text.substring(at, at + word.length) == word
