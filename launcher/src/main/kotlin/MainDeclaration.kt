/**
 * P-206 (Q553): whether a Kotlin source declares the program's top-level `fun main(...)`, for `gokt add` ([mainFileOf]) without a Kotlin parser. A copy of
 * `compiler/driver/src/shared/kotlin/gokotlin/driver/MainDeclaration.kt` (the Gradle plugin's rule; keep the two bodies the same, the rule is described there): the tokens
 * `fun`, `main` and `(` at the top level of the file, outside comments, strings and character literals, not right after `=`. The JVM `gokt add` reads the parse; the corpus
 * `tests/main-detection` (MainDeclarationTest here, MainDetectionCorpusTest in cli) checks that they agree.
 */

private const val MAIN_STRING = 1
private const val MAIN_RAW = 2
private const val MAIN_TEMPLATE = 3
private const val MAIN_BOM = "\uFEFF"

/** True when [text], the content of one `.kt` file, declares a top-level `fun main(...)`. */
fun mainDeclaredIn(text: String): Boolean {
    val n = text.length
    var i = 0
    if (text.startsWith(MAIN_BOM)) i = MAIN_BOM.length
    if (i + 1 < n && text[i] == '#' && text[i + 1] == '!') while (i < n && text[i] != '\n') i++
    // the open strings and string templates, innermost last: their kind, and for a string the dollars that start a template in it, for a template its open braces
    val kinds = mutableListOf<Int>()
    val counts = mutableListOf<Int>()
    var braces = 0
    var parens = 0
    var state = 0 // 1: after `fun`, 2: after `fun main`
    var afterEquals = false
    while (i < n) {
        val c = text[i]
        val kind = if (kinds.isEmpty()) 0 else kinds[kinds.size - 1]
        if (kind == MAIN_STRING || kind == MAIN_RAW) {
            if (kind == MAIN_STRING && c == '\\') {
                i += 2
            } else if (kind == MAIN_STRING && (c == '"' || c == '\n')) {
                kinds.removeAt(kinds.size - 1); counts.removeAt(counts.size - 1); i++
            } else if (kind == MAIN_RAW && c == '"') {
                var j = i
                while (j < n && text[j] == '"') j++
                if (j - i >= 3) { kinds.removeAt(kinds.size - 1); counts.removeAt(counts.size - 1) }
                i = j
            } else if (c == '$') {
                var j = i
                while (j < n && text[j] == '$') j++
                if (j - i >= counts[counts.size - 1] && j < n && text[j] == '{') { kinds.add(MAIN_TEMPLATE); counts.add(0); i = j + 1 } else i = j
            } else {
                i++
            }
            continue
        }
        // code: the file's (no open string) or a template's
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c.code == 12) { i++; continue }
        if (c == '/' && i + 1 < n && text[i + 1] == '/') {
            while (i < n && text[i] != '\n') i++
            continue
        }
        if (c == '/' && i + 1 < n && text[i + 1] == '*') {
            var depth = 0
            while (i < n) {
                if (text[i] == '/' && i + 1 < n && text[i + 1] == '*') { depth++; i += 2 } else if (text[i] == '*' && i + 1 < n && text[i + 1] == '/') {
                    depth--; i += 2
                    if (depth == 0) break
                } else i++
            }
            continue
        }
        val top = kinds.isEmpty() && braces == 0 && parens == 0
        val wasAfterEquals = afterEquals
        afterEquals = false
        if (c == '`' || isMainNameStart(c)) {
            val start = i
            var name: String
            if (c == '`') {
                i++
                while (i < n && text[i] != '`' && text[i] != '\n') i++
                name = text.substring(start + 1, i)
                if (i < n && text[i] == '`') i++
            } else {
                while (i < n && isMainNamePart(text[i])) i++
                name = text.substring(start, i)
            }
            state = if (!top) 0 else if (c != '`' && name == "fun" && !wasAfterEquals) 1 else if (state == 1 && name == "main") 2 else 0
            continue
        }
        if (state == 2 && c == '(') return true
        state = 0
        if (c == '"') {
            var dollars = 0
            while (i - dollars > 0 && text[i - dollars - 1] == '$') dollars++
            if (dollars == 0) dollars = 1
            if (i + 2 < n && text[i + 1] == '"' && text[i + 2] == '"') { kinds.add(MAIN_RAW); i += 3 } else { kinds.add(MAIN_STRING); i++ }
            counts.add(dollars)
        } else if (c == '\'') {
            i++
            while (i < n && text[i] != '\'' && text[i] != '\n') i += if (text[i] == '\\') 2 else 1
            if (i < n && text[i] == '\'') i++
        } else if (c == '{') {
            if (kinds.isEmpty()) braces++ else counts[counts.size - 1] = counts[counts.size - 1] + 1
            i++
        } else if (c == '}') {
            if (kinds.isEmpty()) {
                if (braces > 0) braces--
            } else if (counts[counts.size - 1] == 0) {
                kinds.removeAt(kinds.size - 1); counts.removeAt(counts.size - 1)
            } else {
                counts[counts.size - 1] = counts[counts.size - 1] - 1
            }
            i++
        } else if (c == '(' || c == '[') {
            if (kinds.isEmpty()) parens++
            i++
        } else if (c == ')' || c == ']') {
            if (kinds.isEmpty() && parens > 0) parens--
            i++
        } else {
            afterEquals = c == '='
            i++
        }
    }
    return false
}

private fun isMainNameStart(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c.code >= 128

private fun isMainNamePart(c: Char): Boolean = isMainNameStart(c) || (c >= '0' && c <= '9')
