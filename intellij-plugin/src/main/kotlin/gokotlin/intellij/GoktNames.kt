package gokotlin.intellij

/**
 * The Kotlin name -> Go name direction of the debugger (S8-11, ADR-0027): method breakpoints, conditions and the evaluate-expression hint. Pure functions; the rules mirror
 * `compiler/backend/.../codegen/GoNames.kt` (`GoNameRules`, plan section 3.2, D22) and do not call it (the plugin does not depend on the compiler).
 */
object GoktNames {
    private val KEYWORDS = setOf(
        "break", "default", "func", "interface", "select", "case", "defer", "go", "map", "struct", "chan", "else", "goto", "package", "switch",
        "const", "fallthrough", "if", "range", "type", "continue", "for", "import", "return", "var",
    )
    private val PREDECLARED = setOf(
        "bool", "byte", "rune", "string", "error", "any", "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr",
        "float32", "float64", "true", "false", "nil", "iota", "len", "cap", "append", "copy", "make", "new", "panic", "recover",
    )
    /** Keywords of Go's type and literal syntax, which an expression can contain (`map[string]int{}`, `struct{}`, `func() {}`): never a Kotlin local. */
    private val GO_TYPE_KEYWORDS = setOf("map", "struct", "interface", "func", "chan")
    private val TEMPORARY = Regex("_t[0-9]+")

    /** The Go name of a Kotlin local or parameter: a keyword, a predeclared name and a `_t<n>` look-alike get the suffix `_` (plan section 3.2). */
    fun local(kotlinName: String): String =
        if (kotlinName in KEYWORDS || kotlinName in PREDECLARED || kotlinName == "init" || TEMPORARY.matches(kotlinName)) kotlinName + "_" else kotlinName

    /** The receiver name of the methods of class [className] (`GoNaming.receiver`): its first letter, lower case. `self` for an interface is not covered. */
    fun receiverOf(className: String): String = local(className.firstOrNull { it.isLetter() }?.lowercaseChar()?.toString() ?: "r")

    /**
     * A Go-syntax expression over the generated names (`x > 3`, `c.Total == 4`): Kotlin names that Go spells differently are mapped, nothing else is touched.
     * `this` becomes [receiver] (the receiver of the method the line is in, null: unchanged), `null` becomes `nil`, a local that is a Go keyword or a
     * predeclared name gets its `_` suffix (a predeclared name followed by `(` or `.` is the Go builtin and stays). Strings, runes and member selections are left alone.
     */
    fun translateExpression(expression: String, receiver: String? = null): String {
        val out = StringBuilder()
        var i = 0
        val s = expression
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' || c == '\'' || c == '`' -> {
                    val end = quoteEnd(s, i)
                    out.append(s, i, end); i = end
                }
                c.isLetter() || c == '_' -> {
                    var j = i
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) j++
                    val word = s.substring(i, j)
                    val afterDot = out.trimEnd().endsWith('.')
                    val next = s.substring(j).trimStart().firstOrNull()
                    out.append(
                        when {
                            afterDot -> word
                            word == "this" && receiver != null -> receiver
                            word == "null" -> "nil"
                            word in GO_TYPE_KEYWORDS -> word
                            word in PREDECLARED && (next == '(' || next == '.' || word in setOf("true", "false", "nil", "iota")) -> word
                            word in KEYWORDS || word in PREDECLARED || TEMPORARY.matches(word) -> word + "_"
                            else -> word
                        }
                    )
                    i = j
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    private fun quoteEnd(s: String, start: Int): Int {
        val q = s[start]
        var i = start + 1
        while (i < s.length) {
            if (s[i] == '\\' && q != '`') i++ else if (s[i] == q) return i + 1
            i++
        }
        return s.length
    }

    private val KOTLIN_ONLY = listOf(
        Regex("""\?\."""), Regex("""!!"""), Regex("""\?:"""), Regex("""\s!?is\s"""), Regex("""\sas\??\s"""), Regex("""\$\{?[A-Za-z]"""),
        Regex("""\bit\b"""), Regex("""\bnull\b"""), Regex("""\.\.<?"""), Regex("""\.(size|length)\b(?!\()"""), Regex("""\b(val|var|fun)\s"""),
    )

    /** The hint shown when an expression looks like Kotlin: evaluation and conditions are Go syntax over the generated names (S8-11, out: a Kotlin -> Go translator). */
    fun kotlinSyntaxHint(expression: String): String? {
        val kotlin = KOTLIN_ONLY.any { it.containsMatchIn(expression) }
        return if (kotlin) "gokotlin evaluates Go syntax over the generated names (x > 3, c.Total, len(xs)), not Kotlin: ?. !! ?: is / as, string templates, `.size` and `it` are not understood." else null
    }

    private val HIT_COUNT = Regex("""^(==|!=|>=|<=|>|<|%)?\s*(\d+)$""")

    /**
     * The Delve hit condition of the "Hit count" field: `3` is the third hit (`== 3`), `>= 3` the third and every later, `% 2` every second. Blank is no condition (null);
     * a text that is not one of these is [IllegalArgumentException] (the breakpoint is marked invalid with it).
     */
    fun hitCondition(text: String): String? {
        val t = text.trim()
        if (t.isEmpty()) return null
        val m = HIT_COUNT.matchEntire(t) ?: throw IllegalArgumentException("hit count '$t': write 3, >= 3 or % 2")
        return "${m.groupValues[1].ifEmpty { "==" }} ${m.groupValues[2]}"
    }

    /**
     * The regular expression (anchored, for Delve's `ListFunctions`) of the Go functions that implement the Kotlin function [function]: a top-level function
     * (`main.Guarded`) when [classes] is empty, otherwise a method of one of [classes] (a class and its subclasses: `(*Shape)` / `(*ShapeBase)` for an open class,
     * ADR-0002). D22 capitalises public names, overloads get `_<Types>` (and a clash `_2`), a keyword gets `_`; the first letter of the name matches both cases.
     */
    fun functionPattern(function: String, classes: List<String> = emptyList()): String {
        val name = "[${function.first().uppercaseChar()}${function.first().lowercaseChar()}]" + function.drop(1)
        val suffix = """(?:_\w*)?"""
        return if (classes.isEmpty()) "^main\\.$name$suffix$"
        else {
            val receivers = classes.joinToString("|") { c -> "${c.replaceFirstChar { it.uppercaseChar() }}(?:Base)?(?:_\\d+)?" }
            "^main\\.\\(\\*?(?:$receivers)\\)\\.$name$suffix$"
        }
    }

    /** Does the Go function name [goFunction] match [pattern] (the same check Delve's filter does, for the tests and for filtering a `ListFunctions` reply)? */
    fun matches(pattern: String, goFunction: String): Boolean = Regex(pattern).containsMatchIn(goFunction)
}
