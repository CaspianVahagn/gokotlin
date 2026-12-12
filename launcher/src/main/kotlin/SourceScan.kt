/**
 * P-253: what the binder needs to know of one Kotlin source, read with a Kotlin lexer (no regex over the text, no parser): the port of the JVM's `SourceNames`
 * (compiler/frontend-bridge/.../SourceNames.kt, the LightTree of the frontend) for the parts the binding reads, so that the native `gokt` decides which Go packages
 * to bind before the compile.
 *
 * - [SourceScan.imports]: the path of each import directive whose first name is a root (`go`, `gokotlin`), names without backticks, without `.*` ([ScanName.allUnder])
 *   and alias ([ScanName.alias]); its position is the `import` keyword's.
 * - [SourceScan.qualified]: each chain `root.a.b` of `.name` selectors on a root that is no selector itself (not after `.`, `?.` or `::`), ending at the first token
 *   that is not `. name` (a call ends it with its callee, type arguments with the name before them); in a declaration `fun go.x.T.name(...)` / `val go.x.T.name` the
 *   last name is the declared one, not part of the receiver type. Its position is the root's. Comments, string literals and `$name` templates hold no names; the code of
 *   `${...}` templates does.
 * - [SourceScan.fileAnnotations]: the `@file:` annotations of the file header (also the entries of `@file:[A B]`), their type as written and their arguments.
 *
 * Positions are 1-based lines and columns counted in UTF-16 code units, as the JVM counts them. cli/.../NativeSourceScanTest.kt holds this scan and `SourceNames` together
 * over the repository's Kotlin sources.
 */
class ScanName(val names: List<String>, val line: Int, val column: Int, val alias: String?, val allUnder: Boolean) {
    override fun toString(): String = names.joinToString(".")
}

/** An argument of a file annotation: its [name] when named, its [string] value when it is one string literal without templates (escapes decoded), else null. */
class ScanArgument(val name: String?, val string: String?)

class ScanAnnotation(val type: List<String>, val arguments: List<ScanArgument>, val line: Int, val column: Int)

class SourceScan(val imports: List<ScanName>, val qualified: List<ScanName>, val fileAnnotations: List<ScanAnnotation>)

/** The roots of the names: Go packages (`go.<path>`) and the gokotlin library (`gokotlin.<name>`). */
val SCAN_ROOTS = listOf("go", "gokotlin")

private const val TK_IDENT = 1
private const val TK_KEYWORD = 2
private const val TK_OP = 3
private const val TK_STRING = 4
private const val TK_STRING_END = 5
private const val TK_LITERAL = 6

/** The hard keywords of Kotlin: never a name. */
private val HARD_KEYWORDS = listOf(
    "as", "break", "class", "continue", "do", "else", "false", "for", "fun", "if", "in", "interface", "is", "null", "object", "package", "return",
    "super", "this", "throw", "true", "try", "typealias", "typeof", "val", "var", "when", "while",
)

/** A token: [text] is the name (backticks removed) of an identifier, the keyword, or the operator; [value] the decoded text of a string without templates. */
class ScanToken(val kind: Int, val text: String, val start: Int, val quoted: Boolean, val newlineBefore: Boolean) {
    var value: String? = null
}

/** One open string or template of the lexer: a string ([dollars]: the `$` that start a template in it, [raw]), or the code of a `${...}` template ([braces] open). */
private class LexFrame(val isString: Boolean, val raw: Boolean, val dollars: Int, val token: ScanToken?) {
    var braces = 0
    var valid = true
    val text = StringBuilder()
}

private fun isNameStart(c: Char): Boolean = c == '_' || c.isLetter()

private fun isNamePart(c: Char): Boolean = c == '_' || c.isLetterOrDigit()

private fun isHexDigit(c: Char): Boolean = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')

/** The Kotlin tokens of [text] that the scan reads: names, keywords, operators, string literals (start and end), other literals; whitespace and comments dropped. */
fun scanTokens(text: String): List<ScanToken> {
    val out = ArrayList<ScanToken>()
    val n = text.length
    var i = 0
    if (text.startsWith("﻿")) i = 3
    if (i + 1 < n && text[i] == '#' && text[i + 1] == '!') while (i < n && text[i] != '\n') i++
    val frames = ArrayList<LexFrame>()
    var newline = false
    while (i < n) {
        val frame = if (frames.isEmpty()) null else frames[frames.size - 1]
        if (frame != null && frame.isString) {
            i = lexStringPart(text, i, frame, frames, out)
            continue
        }
        val c = text[i]
        if (c == '\n') {
            newline = true
            i++
            continue
        }
        if (c == ' ' || c == '\t' || c == '\r' || c.code == 12 || c.code == 0xFEFF) {
            i += if (c.code == 0xFEFF) 3 else 1
            continue
        }
        if (c == '/' && i + 1 < n && text[i + 1] == '/') {
            while (i < n && text[i] != '\n') i++
            continue
        }
        if (c == '/' && i + 1 < n && text[i + 1] == '*') {
            var depth = 0
            while (i < n) {
                if (text[i] == '/' && i + 1 < n && text[i + 1] == '*') {
                    depth++
                    i += 2
                } else if (text[i] == '*' && i + 1 < n && text[i + 1] == '/') {
                    depth--
                    i += 2
                    if (depth == 0) break
                } else {
                    if (text[i] == '\n') newline = true
                    i++
                }
            }
            continue
        }
        val start = i
        val nl = newline
        newline = false
        if (c == '`') {
            i++
            while (i < n && text[i] != '`' && text[i] != '\n') i++
            val name = text.substring(start + 1, i)
            if (i < n && text[i] == '`') i++
            out.add(ScanToken(TK_IDENT, name, start, true, nl))
            continue
        }
        if (isNameStart(c)) {
            i = nameEnd(text, i)
            val name = text.substring(start, i)
            out.add(ScanToken(if (name in HARD_KEYWORDS) TK_KEYWORD else TK_IDENT, name, start, false, nl))
            continue
        }
        if (c >= '0' && c <= '9') {
            i = numberEnd(text, i)
            out.add(ScanToken(TK_LITERAL, text.substring(start, i), start, false, nl))
            continue
        }
        if (c == '\'') {
            i++
            while (i < n && text[i] != '\'' && text[i] != '\n') i += if (text[i] == '\\') 2 else 1
            if (i < n && text[i] == '\'') i++
            out.add(ScanToken(TK_LITERAL, "'", start, false, nl))
            continue
        }
        // a string, also one with an interpolation prefix (`$$"..."`): the dollars before the quote start a template in it
        var dollars = 0
        while (i + dollars < n && text[i + dollars] == '$') dollars++
        if (i + dollars < n && text[i + dollars] == '"') {
            val q = i + dollars
            val raw = q + 2 < n && text[q + 1] == '"' && text[q + 2] == '"'
            val token = ScanToken(TK_STRING, "\"", start, false, nl)
            out.add(token)
            frames.add(LexFrame(true, raw, if (dollars == 0) 1 else dollars, token))
            i = q + (if (raw) 3 else 1)
            continue
        }
        if (c == '{') {
            if (frame != null) frame.braces++
            out.add(ScanToken(TK_OP, "{", start, false, nl))
            i++
            continue
        }
        if (c == '}') {
            if (frame != null && frame.braces == 0) {
                // the end of a `${...}` template: back in its string
                frames.removeAt(frames.size - 1)
                out.add(ScanToken(TK_OP, "}", start, false, nl))
                i++
                continue
            }
            if (frame != null) frame.braces--
            out.add(ScanToken(TK_OP, "}", start, false, nl))
            i++
            continue
        }
        val op = operatorAt(text, i)
        out.add(ScanToken(TK_OP, op, start, false, nl))
        i += op.length
    }
    return out
}

private fun nameEnd(text: String, from: Int): Int {
    var i = from
    while (i < text.length && isNamePart(text[i])) i += utf8Length(text[i])
    return i
}

/** The UTF-8 length of the code point [c] (strings are indexed by byte). */
private fun utf8Length(c: Char): Int = if (c.code < 0x80) 1 else if (c.code < 0x800) 2 else if (c.code < 0x10000) 3 else 4

private fun numberEnd(text: String, from: Int): Int {
    val n = text.length
    var i = from
    while (i < n) {
        val c = text[i]
        if (c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
            i++
        } else if (c == '.' && i + 1 < n && text[i + 1] >= '0' && text[i + 1] <= '9') {
            i++
        } else if ((c == '+' || c == '-') && (text[i - 1] == 'e' || text[i - 1] == 'E') && !text.substring(from, i).startsWith("0x") && !text.substring(from, i).startsWith("0X") &&
            i + 1 < n && text[i + 1] >= '0' && text[i + 1] <= '9'
        ) {
            i++
        } else {
            break
        }
    }
    return i
}

/** The operators whose spelling decides a chain (`.` against `..`, `?.`, `::`, `->`), and every other character on its own. */
private fun operatorAt(text: String, i: Int): String {
    val ops = listOf("..<", "?.", "?:", "::", "..", "!!", "->", "==", "!=", "<=", ">=", "&&", "||", "+=", "-=", "*=", "/=", "%=", "++", "--")
    for (op in ops) if (startsAt(text, i, op)) return op
    val c = text[i]
    return text.substring(i, i + utf8Length(c))
}

/**
 * The part of a string literal at [from] in [frame]: text up to an escape, a template, the end of the string (a [TK_STRING_END] token) or the start of a `${...}` template
 * (a frame of code). Returns where it stopped.
 */
private fun lexStringPart(text: String, from: Int, frame: LexFrame, frames: MutableList<LexFrame>, out: MutableList<ScanToken>): Int {
    val n = text.length
    var i = from
    while (i < n) {
        val c = text[i]
        if (!frame.raw && c == '\n') {
            // an unterminated string ends at the line, as the lexer ends it
            close(frame, frames, out, i)
            return i
        }
        if (!frame.raw && c == '"') {
            close(frame, frames, out, i)
            return i + 1
        }
        if (frame.raw && c == '"') {
            var j = i
            while (j < n && text[j] == '"') j++
            if (j - i >= 3) {
                for (k in 0 until j - i - 3) frame.text.append('"')
                close(frame, frames, out, j - 3)
                return j
            }
            for (k in i until j) frame.text.append('"')
            i = j
            continue
        }
        if (!frame.raw && c == '\\') {
            i = escape(text, i, frame)
            continue
        }
        if (c == '$') {
            var j = i
            while (j < n && text[j] == '$') j++
            val run = j - i
            if (run >= frame.dollars && j < n && text[j] == '{') {
                frame.valid = false
                out.add(ScanToken(TK_OP, "\${", j, false, false))
                frames.add(LexFrame(false, false, 0, null))
                return j + 1
            }
            if (run >= frame.dollars && j < n && (isNameStart(text[j]) || text[j] == '`')) {
                // `$name`: a template of one name, no qualified name
                frame.valid = false
                if (text[j] == '`') {
                    j++
                    while (j < n && text[j] != '`' && text[j] != '\n') j++
                    if (j < n && text[j] == '`') j++
                    return j
                }
                return nameEnd(text, j)
            }
            for (k in 0 until run) frame.text.append('$')
            i = j
            continue
        }
        val len = utf8Length(c)
        frame.text.append(text.substring(i, i + len))
        i += len
    }
    close(frame, frames, out, n)
    return n
}

private fun close(frame: LexFrame, frames: MutableList<LexFrame>, out: MutableList<ScanToken>, at: Int) {
    frames.removeAt(frames.size - 1)
    frame.token!!.value = if (frame.valid) frame.text.toString() else null
    out.add(ScanToken(TK_STRING_END, "\"", at, false, false))
}

/** The escape at [from] (a backslash) of a plain string, decoded into [frame] (`SourceNames.unescape`); an escape the lexer does not accept makes the value null. */
private fun escape(text: String, from: Int, frame: LexFrame): Int {
    val n = text.length
    if (from + 1 >= n || text[from + 1] == '\n') {
        frame.valid = false
        return from + 1
    }
    val e = text[from + 1]
    if (e == 'u' && from + 5 < n && isHexDigit(text[from + 2]) && isHexDigit(text[from + 3]) && isHexDigit(text[from + 4]) && isHexDigit(text[from + 5])) {
        var code = text.substring(from + 2, from + 6).toInt(16)
        var end = from + 6
        // a surrogate pair written as two escapes is one character of the JVM string
        if (code >= 0xD800 && code < 0xDC00 && end + 5 < n && text[end] == '\\' && text[end + 1] == 'u') {
            val low = text.substring(end + 2, end + 6).toIntOrNull(16)
            if (low != null && low >= 0xDC00 && low < 0xE000) {
                code = 0x10000 + (code - 0xD800) * 0x400 + (low - 0xDC00)
                end += 6
            }
        }
        frame.text.append(code.toChar())
        return end
    }
    val decoded = if (e == 't') "\t" else if (e == 'b') "\b" else if (e == 'n') "\n" else if (e == 'r') "\r" else if (e == '\'') "'" else if (e == '"') "\"" else if (e == '\\') "\\" else if (e == '$') "$" else null
    if (decoded == null) frame.valid = false else frame.text.append(decoded)
    return from + 1 + utf8Length(e)
}

/** The scan of [text], one `.kt` file; see [SourceScan]. */
fun scanSource(text: String): SourceScan = SourceScanner(text, scanTokens(text)).run()

private class SourceScanner(val text: String, val tokens: List<ScanToken>) {
    val imports = ArrayList<ScanName>()
    val qualified = ArrayList<ScanName>()
    val annotations = ArrayList<ScanAnnotation>()

    /** The tokens of the package and import directives: not part of the code. */
    val directive = BooleanArray(tokens.size)

    /** Byte offsets at which the lines start. */
    val lineStarts: List<Int> = run {
        val starts = mutableListOf(0)
        for (k in 0 until text.length) if (text[k] == '\n') starts.add(k + 1)
        starts
    }

    fun tok(k: Int): ScanToken? = if (k >= 0 && k < tokens.size) tokens[k] else null

    fun isOp(k: Int, op: String): Boolean {
        val t = tok(k) ?: return false
        return t.kind == TK_OP && t.text == op
    }

    fun isIdent(k: Int): Boolean = tok(k)?.kind == TK_IDENT

    fun run(): SourceScan {
        header()
        // the declarations: chains of names
        var declaration = -1
        var k = 0
        while (k < tokens.size) {
            val t = tokens[k]
            if (directive[k]) {
                k++
                continue
            }
            if (t.kind == TK_KEYWORD && (t.text == "fun" || t.text == "val" || t.text == "var")) {
                var j = k + 1
                if (isOp(j, "<")) j = skipAngles(j)
                declaration = j
            }
            if (t.kind == TK_IDENT && t.text in SCAN_ROOTS && !afterSelector(k)) chain(k, k == declaration)
            k++
        }
        return SourceScan(imports, qualified, annotations)
    }

    /** True when the token before [k] makes it a selector of another expression (`a.go`, `a?.go`, `a::go`). */
    fun afterSelector(k: Int): Boolean {
        val p = k - 1
        if (p < 0 || directive[p]) return false
        val t = tokens[p]
        return t.kind == TK_OP && (t.text == "." || t.text == "?." || t.text == "::")
    }

    fun chain(root: Int, declaration: Boolean) {
        val names = mutableListOf(tokens[root].text)
        var k = root
        while (isOp(k + 1, ".") && isIdent(k + 2) && !directive[k + 1]) {
            names.add(tokens[k + 2].text)
            k += 2
        }
        // `fun go.x.T.name(...)`, `val go.x.T.name: ...`: the receiver type is `go.x.T`, the last name is declared
        if (declaration && names.size >= 2 && !(isOp(k + 1, "<") || isOp(k + 1, "?") || isOp(k + 1, "?.") || isOp(k + 1, "."))) names.removeAt(names.size - 1)
        if (names.size >= 2) qualified.add(ScanName(names, line(tokens[root].start), column(tokens[root].start), null, false))
    }

    /** The index after the `>` that closes the `<` at [open] (nested angles counted; `->` is a token of its own). */
    fun skipAngles(open: Int): Int {
        var depth = 0
        var k = open
        while (k < tokens.size) {
            if (isOp(k, "<")) depth++
            if (isOp(k, ">")) {
                depth--
                if (depth == 0) return k + 1
            }
            if (isOp(k, "{") || isOp(k, "}") || isOp(k, "(") || isOp(k, ")") || isOp(k, ";")) return k
            k++
        }
        return k
    }

    /** The file annotations, the package directive and the import directives; returns the index of the first declaration token. */
    fun header(): Int {
        var i = 0
        while (isOp(i, "@") && isIdent(i + 1) && tokens[i + 1].text == "file" && !tokens[i + 1].quoted && isOp(i + 2, ":")) {
            val at = tokens[i]
            i += 3
            if (isOp(i, "[")) {
                i++
                while (i < tokens.size && !isOp(i, "]")) {
                    val before = i
                    i = annotationEntry(i, tokens[i].start)
                    if (i == before) i++
                }
                if (isOp(i, "]")) i++
            } else {
                i = annotationEntry(i, at.start)
            }
        }
        if (tok(i)?.kind == TK_KEYWORD && tokens[i].text == "package") {
            directive[i] = true
            i++
            i = dottedPath(i, null)
            if (isOp(i, ";")) i++
        }
        while (isIdent(i) && tokens[i].text == "import" && !tokens[i].quoted) {
            val start = tokens[i]
            directive[i] = true
            i++
            val names = ArrayList<String>()
            i = dottedPath(i, names)
            var allUnder = false
            var alias: String? = null
            if (isOp(i, ".") && isOp(i + 1, "*")) {
                directive[i] = true
                directive[i + 1] = true
                allUnder = true
                i += 2
            } else if (isOp(i, "*")) {
                directive[i] = true
                allUnder = true
                i++
            }
            if (tok(i)?.kind == TK_KEYWORD && tokens[i].text == "as") {
                directive[i] = true
                i++
                if (isIdent(i)) {
                    alias = tokens[i].text
                    directive[i] = true
                    i++
                }
            }
            if (isOp(i, ";")) i++
            if (names.size >= 2 && names[0] in SCAN_ROOTS) imports.add(ScanName(names, line(start.start), column(start.start), alias, allUnder))
        }
        return i
    }

    /** `a.b.c` from [from], the names added to [names]; the tokens are marked as a directive. Returns the index after it (a trailing `.` before `*` is left). */
    fun dottedPath(from: Int, names: MutableList<String>?): Int {
        var i = from
        if (!isIdent(i)) return i
        names?.add(tokens[i].text)
        directive[i] = true
        i++
        while (isOp(i, ".") && isIdent(i + 1)) {
            names?.add(tokens[i + 1].text)
            directive[i] = true
            directive[i + 1] = true
            i += 2
        }
        return i
    }

    /** One annotation entry at [from] (its type, then the arguments), at the position [at]; returns the index after it. */
    fun annotationEntry(from: Int, at: Int): Int {
        var i = from
        val type = ArrayList<String>()
        while (isIdent(i)) {
            type.add(tokens[i].text)
            i++
            if (isOp(i, "<")) i = skipAngles(i)
            if (isOp(i, ".") && isIdent(i + 1)) i++ else break
        }
        if (type.isEmpty()) return i
        val arguments = ArrayList<ScanArgument>()
        if (isOp(i, "(") && !tokens[i].newlineBefore) {
            i++
            var argStart = i
            var depth = 0
            while (i < tokens.size) {
                val t = tokens[i]
                if (t.kind == TK_OP && (t.text == "(" || t.text == "[" || t.text == "{" || t.text == "\${")) depth++
                if (t.kind == TK_OP && (t.text == ")" || t.text == "]" || t.text == "}")) {
                    if (depth == 0) {
                        if (i > argStart) arguments.add(argument(argStart, i))
                        i++
                        break
                    }
                    depth--
                }
                if (t.kind == TK_OP && t.text == "," && depth == 0) {
                    arguments.add(argument(argStart, i))
                    argStart = i + 1
                }
                i++
            }
        }
        annotations.add(ScanAnnotation(type, arguments, line(at), column(at)))
        return i
    }

    /** The argument of the tokens [from] until [end]: `name =` and a string literal without templates. */
    fun argument(from: Int, end: Int): ScanArgument {
        var i = from
        var name: String? = null
        if (isIdent(i) && isOp(i + 1, "=")) {
            name = tokens[i].text
            i += 2
        }
        if (isOp(i, "*")) return ScanArgument(name, null)
        val single = end - i == 2 && tokens[i].kind == TK_STRING && tokens[i + 1].kind == TK_STRING_END
        return ScanArgument(name, if (single) tokens[i].value else null)
    }

    /** The 1-based line of the byte offset [offset]. */
    fun line(offset: Int): Int {
        var lo = 0
        var hi = lineStarts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (lineStarts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo + 1
    }

    /** The 1-based column of [offset] in UTF-16 code units (a code point above U+FFFF counts two), as the JVM counts. */
    fun column(offset: Int): Int {
        val start = lineStarts[line(offset) - 1]
        var units = 0
        for (c in text.substring(start, offset)) units += if (c.code >= 0x10000) 2 else 1
        return units + 1
    }
}
