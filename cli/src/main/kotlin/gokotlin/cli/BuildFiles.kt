package gokotlin.cli

/** What a text edit of a build file gives: the new [text] (the old one when nothing changed or the edit is refused), whether it [changed], and a [problem] when it cannot be done safely. */
class TextEdit(val text: String, val changed: Boolean, val problem: String? = null)

/**
 * The text edits of `gokt add` (P-169, P-170) on files the user owns: `settings.gradle.kts`, `go.work` and `gokt.yaml`. Pure functions of the text, so the native launcher
 * (`launcher/src/main/kotlin/BuildFiles.kt`, a port that must give the same bytes, `launcherCheck`) and the tests check them line by line.
 *
 * - The `.kts` and `go.work` lines go between the markers [BEGIN] and [END]; a file without them gets them appended once. Markers that are not one pair in this order are a
 *   [TextEdit.problem] that names the line to add by hand, and the text stays as it is.
 * - A line that is there already (inside the markers or elsewhere) is not added again: a second run changes nothing.
 * - Every other line, comments and order included, is kept byte for byte; inserted lines take the line ending of the file (`\r\n` when it has one).
 */
object BuildFiles {
    const val BEGIN = "// gokt:projects begin"
    const val END = "// gokt:projects end"
    const val PLUGIN_ID = "io.github.caspianvahagn.gokotlin"

    /** The comment above markers that `gokt add` appends to a `settings.gradle.kts` without them. */
    const val SETTINGS_INTRO = "// gokotlin projects of this build: gokt add writes the include lines between the markers; keep them."

    /** The comment above markers that `gokt add` appends to a `go.work` without them. */
    const val GO_WORK_INTRO = "// gokotlin projects of this build: gokt add writes the use lines between the markers; keep them."

    private fun newline(text: String): String = if (text.contains("\r\n")) "\r\n" else "\n"

    /** [text] that ends with a line break and, unless it is blank, an empty line: where an appended block starts. */
    private fun withBlankLine(text: String, nl: String): String {
        var s = text
        if (s.isNotEmpty() && !s.endsWith("\n")) s += nl
        if (s.isNotBlank() && !s.endsWith(nl + nl)) s += nl
        return s
    }

    /**
     * [lines] added before the end marker of [text] ([file] names the file in a problem). No markers: [intro], the markers and the lines are appended. [lines] empty: unchanged.
     */
    fun addToBlock(text: String, lines: List<String>, file: String, intro: String): TextEdit {
        if (lines.isEmpty()) return TextEdit(text, false)
        val nl = newline(text)
        val all = text.split("\n")
        val begins = all.indices.filter { all[it].trim() == BEGIN }
        val ends = all.indices.filter { all[it].trim() == END }
        if (begins.isEmpty() && ends.isEmpty()) {
            val sb = StringBuilder(withBlankLine(text, nl))
            sb.append(intro).append(nl).append(BEGIN).append(nl)
            for (l in lines) sb.append(l).append(nl)
            sb.append(END).append(nl)
            return TextEdit(sb.toString(), true)
        }
        if (begins.size != 1 || ends.size != 1 || begins[0] > ends[0]) {
            return TextEdit(text, false, "$file: the markers `$BEGIN` and `$END` are not one pair in this order, so gokt does not edit it; add by hand:\n" + lines.joinToString("\n") { "  $it" })
        }
        val end = ends[0]
        val indent = all[end].takeWhile { it == ' ' || it == '\t' }
        val cr = if (all[end].endsWith("\r")) "\r" else ""
        val out = ArrayList<String>(all.subList(0, end))
        for (l in lines) out.add(indent + l + cr)
        out.addAll(all.subList(end, all.size))
        return TextEdit(out.joinToString("\n"), true)
    }

    /** Whether [text] of a `settings.gradle.kts` includes the project [name] already: an `include` with `"name"` or `":name"` on a line that is not a comment. */
    fun settingsIncludes(text: String, name: String): Boolean {
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.startsWith("//")) continue
            if (line.contains("include") && (line.contains("\"$name\"") || line.contains("\":$name\""))) return true
        }
        return false
    }

    /** `include("<name>")` in the marker block of a `settings.gradle.kts`, unless it is there. */
    fun settingsInclude(text: String, name: String): TextEdit =
        addToBlock(text, if (settingsIncludes(text, name)) emptyList() else listOf("include(\"$name\")"), "settings.gradle.kts", SETTINGS_INTRO)

    /** A directory as `go.work` / `gokt.yaml` name it, compared: quotes off, `/` separators, `.` segments and a trailing `/` dropped; `.` for the directory itself. */
    fun normalizeDir(path: String): String {
        val p = path.trim().trim('"', '`', '\'').replace('\\', '/')
        val parts = p.split("/").filter { it.isNotEmpty() && it != "." }
        val joined = parts.joinToString("/")
        val absolute = if (p.startsWith("/")) "/" else ""
        return if (joined.isEmpty()) (if (absolute.isEmpty()) "." else "/") else absolute + joined
    }

    /** The directories of the `use` directives of a `go.work` (single lines and `use ( ... )` blocks), normalized ([normalizeDir]). */
    fun goWorkUses(text: String): List<String> {
        val out = ArrayList<String>()
        var block = false
        for (raw in text.split("\n")) {
            val line = raw.substringBefore("//").trim()
            if (line.isEmpty()) continue
            if (block) {
                if (line == ")") block = false else out.add(normalizeDir(line))
                continue
            }
            if (line == "use (" || line == "use(") {
                block = true
                continue
            }
            if (line.startsWith("use ")) out.add(normalizeDir(line.substring(4)))
        }
        return out
    }

    /** `use <dir>` for each of [dirs] (`.`, `./core`) that the `go.work` [text] does not use yet, in the marker block. */
    fun goWorkUse(text: String, dirs: List<String>): TextEdit {
        val have = goWorkUses(text)
        val missing = dirs.filter { normalizeDir(it) !in have }
        return addToBlock(text, missing.map { "use $it" }, "go.work", GO_WORK_INTRO)
    }

    /** The version of the first `go` directive of a `go.mod` / `go.work` [text] (`1.26`, `1.26.0`), or null. */
    fun goDirective(text: String): String? {
        for (raw in text.split("\n")) {
            val line = raw.substringBefore("//").trim()
            if (line.startsWith("go ")) return line.substring(3).trim().ifEmpty { null }
        }
        return null
    }

    /**
     * Go's ordering of two `go` versions (`go/version.Compare` without the `go` prefix, P-186): `1.26 < 1.26rc1 < 1.26.0 < 1.26.1 < 1.27`; before 1.21 a missing patch is `.0`
     * (`1.20 == 1.20.0`), `2` is `2.0.0`. A version that Go does not accept is lower than every valid one, and equal to another invalid one.
     */
    fun compareGoVersions(a: String, b: String): Int {
        val x = parseGoVersion(a)
        val y = parseGoVersion(b)
        for (i in 0 until 5) {
            val c = if (i != 3) compareGoInt(x[i], y[i]) else if (x[i] == y[i]) 0 else if (x[i] < y[i]) -1 else 1 // the kind: "" < alpha < beta < rc
            if (c != 0) return c
        }
        return 0
    }

    /** Decimal numbers as Go compares them in versions: by length, then by digits (no leading zeros). */
    private fun compareGoInt(x: String, y: String): Int =
        if (x == y) 0 else if (x.length != y.length) (if (x.length < y.length) -1 else 1) else if (x < y) -1 else 1

    /** The leading decimal number of [s] and the rest; null when there is none or it has a leading zero (as Go's `cutInt`). */
    private fun cutGoInt(s: String): Pair<String, String>? {
        var i = 0
        while (i < s.length && s[i] >= '0' && s[i] <= '9') i++
        if (i == 0 || (s[0] == '0' && i != 1)) return null
        return Pair(s.substring(0, i), s.substring(i))
    }

    /** [major, minor, patch, kind, pre] of a `go` version as Go's `internal/gover` parses it; five empty strings for an invalid one. */
    private fun parseGoVersion(v: String): List<String> {
        val invalid = listOf("", "", "", "", "")
        val major = cutGoInt(v) ?: return invalid
        if (major.second.isEmpty()) return listOf(major.first, "0", "0", "", "")
        if (major.second[0] != '.') return invalid
        val minor = cutGoInt(major.second.substring(1)) ?: return invalid
        var rest = minor.second
        if (rest.isEmpty()) return listOf(major.first, minor.first, if (compareGoInt(minor.first, "21") < 0) "0" else "", "", "")
        if (rest[0] == '.') {
            val patch = cutGoInt(rest.substring(1)) ?: return invalid
            return if (patch.second.isEmpty()) listOf(major.first, minor.first, patch.first, "", "") else invalid
        }
        var i = 0
        while (i < rest.length && (rest[i] < '0' || rest[i] > '9')) {
            if (rest[i] < 'a' || rest[i] > 'z') return invalid
            i++
        }
        if (i == 0) return invalid
        val kind = rest.substring(0, i)
        rest = rest.substring(i)
        if (rest.isEmpty()) return listOf(major.first, minor.first, "", kind, "")
        val pre = cutGoInt(rest) ?: return invalid
        return if (pre.second.isEmpty()) listOf(major.first, minor.first, "", kind, pre.first) else invalid
    }

    /**
     * The `go` line of a `go.work` [text] raised to [version] when that is newer ([compareGoVersions], P-186): Go refuses a workspace whose `go` line is older than one of its
     * modules (`module . listed in go.work file requires go >= 1.26.0, but go.work lists go 1.26`). Never lowered; a `go.work` without a `go` line (Go reads `go 1.18`) gets one at the top.
     */
    fun goWorkGo(text: String, version: String): TextEdit {
        val lines = text.split("\n").toMutableList()
        val i = lines.indexOfFirst { it.substringBefore("//").trim().startsWith("go ") }
        if (i < 0) {
            val nl = newline(text)
            return TextEdit("go $version$nl" + (if (text.isBlank()) "" else nl) + text, true)
        }
        val have = lines[i].substringBefore("//").trim().substring(3).trim()
        if (compareGoVersions(version, have) <= 0) return TextEdit(text, false)
        val at = lines[i].indexOf(have, lines[i].indexOf("go ") + 3)
        lines[i] = lines[i].substring(0, at) + version + lines[i].substring(at + have.length)
        return TextEdit(lines.joinToString("\n"), true)
    }

    /** The `go.work` of a build that has none yet (`go` line [goVersion], `use` lines for [dirs]), from the template text [template] (`@@GO@@`, `@@USES@@`). */
    fun newGoWork(template: String, goVersion: String, dirs: List<String>): String =
        template.replace("@@GO@@", goVersion).replace("@@USES@@", dirs.joinToString("") { "use $it\n" })

    /**
     * [s] split at its `#` comment (a `#` at the start or after a blank, outside quotes; a quote opens at the start or after one of ` [,:-`, as `gokt.yaml` is read): the value
     * and the comment (with its `#`, empty when there is none).
     */
    fun splitComment(s: String): Pair<String, String> {
        var quote = ' '
        for (i in s.indices) {
            val c = s[i]
            if (quote != ' ') {
                if (c == quote) quote = ' '
            } else if ((c == '"' || c == '\'') && (i == 0 || " [,:-".contains(s[i - 1]))) {
                quote = c
            } else if (c == '#' && (i == 0 || s[i - 1] == ' ' || s[i - 1] == '\t')) {
                return Pair(s.substring(0, i), s.substring(i))
            }
        }
        return Pair(s, "")
    }

    /** The text after `dependencies:` when [line] is that top-level key of a `gokt.yaml` (bare or quoted), else null. */
    private fun dependenciesKey(line: String): String? {
        for (prefix in listOf("dependencies:", "\"dependencies\":", "'dependencies':")) {
            if (!line.startsWith(prefix)) continue
            val rest = line.substring(prefix.length)
            if (rest.isEmpty() || rest[0] == ' ' || rest[0] == '\t') return rest
        }
        return null
    }

    /**
     * `- path: <path>` in the `dependencies:` list of a `gokt.yaml` [text] ([file] names it in a problem): after the last item or indented comment of the list, with the indentation
     * of its items (2 when it has none); `dependencies: []` becomes a block; no `dependencies:` key appends one at the end. A `path:` that is listed already (the same directory, [normalizeDir])
     * changes nothing. A `dependencies:` with another value (a flow list with items, a scalar) is a problem: gokt does not rewrite it.
     */
    fun yamlDependency(text: String, path: String, file: String = "gokt.yaml"): TextEdit {
        val nl = newline(text)
        val lines = text.split("\n")
        val item = "- path: $path"
        var key = -1
        for (i in lines.indices) {
            if (dependenciesKey(lines[i].trimEnd('\r')) != null) {
                key = i
                break
            }
        }
        if (key < 0) return TextEdit(withBlankLine(text, nl) + "dependencies:" + nl + "  " + item + nl, true)
        val keyLine = lines[key]
        val cr = if (keyLine.endsWith("\r")) "\r" else ""
        val (value, comment) = splitComment(dependenciesKey(keyLine.trimEnd('\r'))!!)
        val out = ArrayList<String>(lines)
        if (value.trim() == "[]") {
            out[key] = "dependencies:" + (if (comment.isEmpty()) "" else " " + comment.trim()) + cr
            out.add(key + 1, "  $item$cr")
            return TextEdit(out.joinToString("\n"), true)
        }
        if (value.isNotBlank()) {
            return TextEdit(text, false, "$file:${key + 1}: `dependencies:` holds '${value.trim()}', which gokt does not rewrite; make it a list of items and add by hand:\n  dependencies:\n    $item")
        }
        val want = normalizeDir(path)
        var last = key
        var indent = -1
        var j = key + 1
        while (j < lines.size) {
            val l = lines[j].trimEnd('\r')
            val t = l.trim()
            val ind = l.length - l.trimStart().length
            // a blank line or a comment in column 0 may belong to the next key; an indented comment belongs to the list
            if (t.isEmpty() || (t.startsWith("#") && ind == 0)) {
                j++
                continue
            }
            if (ind == 0) break
            if (t.startsWith("#")) {
                last = j
                j++
                continue
            }
            if (indent < 0 && t.startsWith("-")) indent = ind
            val field = t.removePrefix("-").trim()
            if (field.startsWith("path:") && normalizeDir(splitComment(field.substring(5)).first) == want) return TextEdit(text, false)
            last = j
            j++
        }
        val itemCr = if (lines[last].endsWith("\r")) "\r" else cr
        out.add(last + 1, " ".repeat(if (indent < 0) 2 else indent) + item + itemCr)
        return TextEdit(out.joinToString("\n"), true)
    }

    /** `source` of a `gokt.yaml` [text], read as text (the top-level `source:` line), else `src/main/kotlin`. */
    fun configSource(text: String): String {
        for (raw in text.split("\n")) {
            val line = raw.trimEnd('\r')
            if (!line.startsWith("source:")) continue
            val v = normalizeDir(splitComment(line.substring(7)).first)
            if (v != "." && v.isNotEmpty()) return v
        }
        return "src/main/kotlin"
    }
}
