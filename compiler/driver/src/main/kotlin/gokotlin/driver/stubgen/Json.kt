package gokotlin.driver.stubgen

/**
 * A small JSON reader for the `gokt-bind` files (schema v1) and the compile requests of the native `gokt` (P-252a, `gokotlin.cli.CompileRequest`): objects are [Map]s in file order, arrays [List]s, numbers [Long] (or [Double]
 * with a fraction or exponent), `null` is null. The driver has no JSON dependency and the schema needs nothing more.
 */
object Json {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skip()
        val v = p.value()
        p.skip()
        if (p.i != text.length) p.fail("unexpected trailing text")
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun fail(what: String): Nothing = throw StubGenException("bind JSON: $what at offset $i")

        fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            if (i >= s.length) fail("unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else fail("unexpected '$c'")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("bad literal")
            i += word.length
            return v
        }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++
            skip()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skip()
                if (s[i] != '"') fail("object key expected")
                val k = str()
                skip()
                if (s[i] != ':') fail("':' expected")
                i++
                skip()
                out[k] = value()
                skip()
                when (s[i++]) { ',' -> continue; '}' -> return out; else -> fail("',' or '}' expected") }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++
            skip()
            if (s[i] == ']') { i++; return out }
            while (true) {
                skip()
                out += value()
                skip()
                when (s[i++]) { ',' -> continue; ']' -> return out; else -> fail("',' or ']' expected") }
            }
        }

        private fun str(): String {
            val sb = StringBuilder()
            i++
            while (true) {
                if (i >= s.length) fail("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> fail("bad escape '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("bad number '$t'")
        }
    }
}

/** A stub could not be generated (malformed bind JSON); an API that merely cannot be translated is omitted with a comment instead. */
class StubGenException(message: String) : RuntimeException(message)
