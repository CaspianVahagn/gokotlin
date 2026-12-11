/** What a text edit of a build file gives: the new [text] (the old one when nothing changed or the edit is refused), whether it [changed], and a [problem] when it cannot be done safely. */
class TextEdit(val text: String, val changed: Boolean, val problem: String? = null)

/**
 * The text edits of `gokt add` (P-169, P-170) on `settings.gradle.kts`, `go.work` and `gokt.yaml`: a port of cli/.../BuildFiles.kt that gives the same bytes (launcherCheck compares
 * the files that both write). Lines go between the markers [BEGIN] and [END] (appended once to a file without them); a line that is there already is not added again; markers that
 * are not one pair in this order are a problem that names the line to add by hand, and the text stays as it is. Every other line is kept byte for byte.
 */
object BuildFiles {
    const val BEGIN = "// gokt:projects begin"
    const val END = "// gokt:projects end"
    const val PLUGIN_ID = "io.github.caspianvahagn.gokotlin"
    const val SETTINGS_INTRO = "// gokotlin projects of this build: gokt add writes the include lines between the markers; keep them."
    const val GO_WORK_INTRO = "// gokotlin projects of this build: gokt add writes the use lines between the markers; keep them."

    private fun newline(text: String): String = if (text.contains("\r\n")) "\r\n" else "\n"

    private fun withBlankLine(text: String, nl: String): String {
        var s = text
        if (s.isNotEmpty() && !s.endsWith("\n")) s += nl
        if (s.isNotBlank() && !s.endsWith(nl + nl)) s += nl
        return s
    }

    /** The spaces and tabs at the start of [line]. */
    private fun leading(line: String): String {
        var i = 0
        while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
        return line.substring(0, i)
    }

    fun addToBlock(text: String, lines: List<String>, file: String, intro: String): TextEdit {
        if (lines.isEmpty()) return TextEdit(text, false)
        val nl = newline(text)
        val all = text.split("\n")
        val begins = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        for (i in all.indices) {
            val t = all[i].trim()
            if (t == BEGIN) begins.add(i)
            if (t == END) ends.add(i)
        }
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
        val indent = leading(all[end])
        val cr = if (all[end].endsWith("\r")) "\r" else ""
        val out = mutableListOf<String>()
        for (i in all.indices) {
            if (i == end) for (l in lines) out.add(indent + l + cr)
            out.add(all[i])
        }
        return TextEdit(out.joinToString("\n"), true)
    }

    fun settingsIncludes(text: String, name: String): Boolean {
        for (raw in text.split("\n")) {
            val line = raw.trim()
            if (line.startsWith("//")) continue
            if (line.contains("include") && (line.contains("\"$name\"") || line.contains("\":$name\""))) return true
        }
        return false
    }

    fun settingsInclude(text: String, name: String): TextEdit =
        addToBlock(text, if (settingsIncludes(text, name)) emptyList() else listOf("include(\"$name\")"), "settings.gradle.kts", SETTINGS_INTRO)

    fun normalizeDir(path: String): String {
        val p = path.trim().trim('"', '`', '\'').replace("\\", "/")
        val parts = p.split("/").filter { it.isNotEmpty() && it != "." }
        val joined = parts.joinToString("/")
        val absolute = if (p.startsWith("/")) "/" else ""
        if (joined.isEmpty()) return if (absolute.isEmpty()) "." else "/"
        return absolute + joined
    }

    fun goWorkUses(text: String): List<String> {
        val out = mutableListOf<String>()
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

    fun goWorkUse(text: String, dirs: List<String>): TextEdit {
        val have = goWorkUses(text)
        val missing = dirs.filter { normalizeDir(it) !in have }
        return addToBlock(text, missing.map { "use $it" }, "go.work", GO_WORK_INTRO)
    }

    /** The version of the first `go` directive of a `go.mod` / `go.work` [text], or null. */
    fun goDirective(text: String): String? {
        for (raw in text.split("\n")) {
            val line = raw.substringBefore("//").trim()
            if (line.startsWith("go ")) {
                val v = line.substring(3).trim()
                return if (v.isEmpty()) null else v
            }
        }
        return null
    }

    /** Go's ordering of two `go` versions (P-186, `go/version.Compare` without the prefix): see cli/.../BuildFiles.kt. */
    fun compareGoVersions(a: String, b: String): Int {
        val x = parseGoVersion(a)
        val y = parseGoVersion(b)
        for (i in 0 until 5) {
            val c = if (i != 3) compareGoInt(x[i], y[i]) else if (x[i] == y[i]) 0 else if (x[i] < y[i]) -1 else 1 // the kind: "" < alpha < beta < rc
            if (c != 0) return c
        }
        return 0
    }

    private fun compareGoInt(x: String, y: String): Int =
        if (x == y) 0 else if (x.length != y.length) (if (x.length < y.length) -1 else 1) else if (x < y) -1 else 1

    private fun cutGoInt(s: String): Pair<String, String>? {
        var i = 0
        while (i < s.length && s[i] >= '0' && s[i] <= '9') i++
        if (i == 0 || (s[0] == '0' && i != 1)) return null
        return Pair(s.substring(0, i), s.substring(i))
    }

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

    /** The `go` line of a `go.work` [text] raised to [version] when that is newer (P-186); never lowered, added at the top when missing. */
    fun goWorkGo(text: String, version: String): TextEdit {
        val lines = text.split("\n").toMutableList()
        for (i in lines.indices) {
            val line = lines[i]
            val code = line.substringBefore("//").trim()
            if (!code.startsWith("go ")) continue
            val have = code.substring(3).trim()
            if (compareGoVersions(version, have) <= 0) return TextEdit(text, false)
            val at = line.indexOf(have, line.indexOf("go ") + 3)
            lines[i] = line.substring(0, at) + version + line.substring(at + have.length)
            return TextEdit(lines.joinToString("\n"), true)
        }
        val nl = newline(text)
        return TextEdit("go $version$nl" + (if (text.isBlank()) "" else nl) + text, true)
    }

    fun newGoWork(template: String, goVersion: String, dirs: List<String>): String =
        template.replace("@@GO@@", goVersion).replace("@@USES@@", dirs.joinToString("") { "use $it\n" })

    fun splitComment(s: String): Pair<String, String> {
        // byte offsets (a gokotlin String is UTF-8): every character looked at is ASCII
        var quote = ' '
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (quote != ' ') {
                if (c == quote) quote = ' '
            } else if ((c == '"' || c == '\'') && (i == 0 || " [,:-".contains(s[i - 1]))) {
                quote = c
            } else if (c == '#' && (i == 0 || s[i - 1] == ' ' || s[i - 1] == '\t')) {
                return Pair(s.substring(0, i), s.substring(i))
            }
            i++
        }
        return Pair(s, "")
    }

    private fun dependenciesKey(line: String): String? {
        for (prefix in listOf("dependencies:", "\"dependencies\":", "'dependencies':")) {
            if (!line.startsWith(prefix)) continue
            val rest = line.substring(prefix.length)
            if (rest.isEmpty() || rest[0] == ' ' || rest[0] == '\t') return rest
        }
        return null
    }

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
        val split = splitComment(dependenciesKey(keyLine.trimEnd('\r'))!!)
        val value = split.first
        val comment = split.second
        val out = mutableListOf<String>()
        out.addAll(lines)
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
