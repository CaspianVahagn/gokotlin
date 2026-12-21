import go.regexp.mustCompile

/** A `gokt.yaml` that cannot be used: the message starts with `gokt.yaml:<line>:`, as the JVM's `ConfigException`. */
class GoktYamlException(message: String) : Exception(message)

/** One item of `dependencies:`: a [path] (relative to the project, `/`-separated) or a [module] with its [version]; [line] is its line in `gokt.yaml`. */
class GoktDependency(val path: String?, val module: String?, val version: String?, val line: Int) {
    /** `path: ../lib` or `module: github.com/x/y@v1.2.3`: how a message and the build digest name it. */
    override fun toString(): String = if (path != null) "path: $path" else "module: $module@$version"
}

/**
 * `gokt.yaml` of a project (P-251): a port of `compiler/driver/src/shared/kotlin/gokotlin/driver/ProjectConfig.kt`, the same restricted YAML subset and the same values,
 * so that the native `gokt` decides a build with nothing to do from the same settings the JVM compiler reads. Until P-252 moves the reading here for good, both exist and
 * the cross-check test (cli/.../NativeDigestTest.kt) holds them together. Every problem is a [GoktYamlException]; the native `gokt` then hands the command to the JVM, which
 * says what is wrong.
 */
class GoktYaml(
    val source: String = DEFAULT_SOURCE,
    val testSource: String = DEFAULT_TEST_SOURCE,
    val bindTransitive: Boolean? = null,
    val bindExtra: List<String> = emptyList(),
    val bindNonNull: List<String> = emptyList(),
    val buildTags: List<String> = emptyList(),
    val program: String? = null,
    val dependencies: List<GoktDependency> = emptyList(),
    /** `prod.pgo` (P-379 phase 2, ADR-0057): the PGO profile of `gokt build --prod`, relative to the project, `/`-separated; null when absent. */
    val prodPgo: String? = null,
    /** The line of `prod.pgo` in `gokt.yaml` (messages about a missing profile name it); 0 when absent. */
    val prodPgoLine: Int = 0,
    /** `prod.devirtualize` (P-401, ADR-0057): whether `gokt build --prod` compiles the program as a closed world (direct calls for one-implementation types); default true. */
    val prodDevirtualize: Boolean = true,
    /** `bind.ide` (P-435): whether the stubs for the IDE include the root and first-level packages of the direct requirements of `go.mod`; default true. */
    val bindIde: Boolean = true,
) {
    companion object {
        const val FILE = "gokt.yaml"
        const val DEFAULT_SOURCE = "src/main/kotlin"
        const val DEFAULT_TEST_SOURCE = "src/test/kotlin"
        const val RESOURCES = "src/main/resources"
        /** The test fixtures (P-296, ADR-0052): a convention like [RESOURCES], not a setting. */
        const val TEST_FIXTURES = "src/testFixtures/kotlin"
        val KEYS = listOf("source", "test", "bind.transitive", "bind.extra", "bind.nonNull", "bind.ide", "build.tags", "prod.pgo", "prod.devirtualize", "program", "dependencies")

        /** The settings in the directory [dir] (`gokt.yaml`), the defaults when there is no such regular file. */
        fun load(dir: String): GoktYaml {
            val file = go.path.filepath.join(dir, FILE)
            return if (isRegularFile(file)) parse(readText(file)) else GoktYaml()
        }

        fun parse(text: String): GoktYaml {
            val lines = yamlLex(text)
            val tree = if (lines.isEmpty()) YamlMap(emptyList()) else {
                val b = YamlBlock(lines, 0)
                val m = b.map(lines[0].indent)
                if (b.next < lines.size) yamlFail(lines[b.next].no, "unexpected indentation")
                m
            }
            var source = DEFAULT_SOURCE
            var test = DEFAULT_TEST_SOURCE
            var transitive: Boolean? = null
            var extra = emptyList<String>()
            var nonNull = emptyList<String>()
            var tags = emptyList<String>()
            var program: String? = null
            var dependencies = emptyList<GoktDependency>()
            var prodPgo: String? = null
            var prodPgoLine = 0
            var prodDevirtualize = true
            var ide = true
            for (entry in tree.entries) {
                val key = entry.key
                val line = entry.line
                val value = entry.node
                when (key) {
                    "source" -> source = checkSource(line, key, scalar(line, key, value))
                    "test" -> test = checkSource(line, key, scalar(line, key, value))
                    "program" -> program = checkProgram(line, scalar(line, key, value))
                    "dependencies" -> dependencies = checkDependencies(line, value)
                    "bind" -> {
                        if (value !is YamlMap) yamlFail(line, "'bind' needs nested keys (transitive, extra, ide, nonNull)")
                        for (e in value.entries) {
                            when (e.key) {
                                "transitive" -> transitive = bool(e.line, "bind.transitive", scalar(e.line, "bind.transitive", e.node))
                                "extra" -> extra = list(e.line, "bind.extra", e.node).map { checkImport(e.line, it) }.distinct().sorted()
                                "nonNull" -> nonNull = list(e.line, "bind.nonNull", e.node).map { checkSymbol(e.line, it) }.distinct().sorted()
                                "ide" -> ide = bool(e.line, "bind.ide", scalar(e.line, "bind.ide", e.node))
                                else -> yamlFail(e.line, "unknown key 'bind.${e.key}' (known: ${KEYS.joinToString()})")
                            }
                        }
                    }
                    "build" -> {
                        if (value !is YamlMap) yamlFail(line, "'build' needs nested keys (tags)")
                        for (e in value.entries) {
                            if (e.key == "tags") tags = list(e.line, "build.tags", e.node).map { checkTag(e.line, it) }.distinct().sorted()
                            else yamlFail(e.line, "unknown key 'build.${e.key}' (known: ${KEYS.joinToString()})")
                        }
                    }
                    "prod" -> {
                        if (value !is YamlMap) yamlFail(line, "'prod' needs nested keys (pgo, devirtualize)")
                        for (e in value.entries) {
                            if (e.key == "pgo") {
                                prodPgo = checkPgo(e.line, scalar(e.line, "prod.pgo", e.node))
                                prodPgoLine = e.line
                            } else if (e.key == "devirtualize") {
                                prodDevirtualize = bool(e.line, "prod.devirtualize", scalar(e.line, "prod.devirtualize", e.node))
                            } else yamlFail(e.line, "unknown key 'prod.${e.key}' (known: ${KEYS.joinToString()})")
                        }
                    }
                    else -> yamlFail(line, "unknown key '$key' (known: ${KEYS.joinToString()})")
                }
            }
            if (test == source) yamlFail(tree.entries.first { it.key == "test" }.line, "'test' and 'source' are the same directory '$source'")
            return GoktYaml(source, test, transitive, extra, nonNull, tags, program, dependencies, prodPgo, prodPgoLine, prodDevirtualize, ide)
        }

        /** `prod.pgo`: a file relative to the project (`..` allowed, as for `dependencies` paths), written with `/`. */
        private fun checkPgo(line: Int, v: String): String {
            val p = v.replace("\\", "/")
            if (p.isEmpty() || p.endsWith("/")) yamlFail(line, "'prod.pgo' needs a profile file, got '$v'")
            if (p.startsWith("/") || (p.length > 1 && p[1] == ':')) yamlFail(line, "'prod.pgo' is relative to the project, got '$v'")
            return p
        }

        private fun checkSource(line: Int, key: String, v: String): String {
            val s = v.replace("\\", "/").trimStart('/').trimEnd('/')
            if (s.isEmpty()) yamlFail(line, "'$key' is empty")
            if (v.startsWith("/") || (v.length > 1 && v[1] == ':') || s.split("/").any { it == ".." }) yamlFail(line, "'$key' must be a directory below the project, got '$v'")
            val out = s.split("/").filter { it != "." }.joinToString("/")
            if (out.isEmpty()) yamlFail(line, "'$key' is empty")
            return out
        }

        private val identifier = mustCompile("^[A-Za-z_][A-Za-z0-9_]*$")
        private val semver = mustCompile("""^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?$""")

        fun checkProgram(line: Int, v: String): String {
            if (!identifier.matchString(v)) yamlFail(line, "'program' needs a Go identifier (letters, digits and _, not starting with a digit), got '$v'")
            return v
        }

        private fun hasSpaceQuoteOrBackslash(v: String): Boolean {
            for (c in v) if (c.isWhitespace() || c == '"' || c == '\\') return true
            return false
        }

        private fun checkDependencies(line: Int, v: YamlNode): List<GoktDependency> {
            val items: List<YamlItem> = if (v is YamlItems) v.items
                else if (v is YamlSeq && v.items.isEmpty()) emptyList()
                else if (v is YamlScalar && v.text.isEmpty()) emptyList()
                else yamlFail(line, "'dependencies' needs items like '- path: ../lib' or '- module: github.com/x/y@v1.2.3'")
            val out = ArrayList<GoktDependency>()
            for (item in items) {
                val no = item.line
                for (f in item.fields) if (f.first != "path" && f.first != "module") yamlFail(no, "unknown key '${f.first}' in 'dependencies' (use path: or module:)")
                val path = item.fields.firstOrNull { it.first == "path" }?.second
                val module = item.fields.firstOrNull { it.first == "module" }?.second
                if ((path == null) == (module == null)) yamlFail(no, "a dependency has exactly one of 'path:' and 'module:'")
                val dep = if (path != null) {
                    val p = path.replace("\\", "/")
                    val s = if (p.length > 1) p.trimEnd('/') else p
                    if (s.isEmpty()) yamlFail(no, "'dependencies' path is empty")
                    if (s.startsWith("/") || (s.length > 1 && s[1] == ':')) yamlFail(no, "a dependency 'path:' is relative to the project, got '$path'")
                    GoktDependency(s, null, null, no)
                } else {
                    val mv = module!!
                    val at = mv.lastIndexOf('@')
                    val m = if (at > 0) mv.substring(0, at) else ""
                    val ver = if (at > 0) mv.substring(at + 1) else ""
                    if (m.isEmpty() || hasSpaceQuoteOrBackslash(m) || m.startsWith("/") || m.endsWith("/") || m.contains("//") || m.contains("..")) {
                        yamlFail(no, "'module:' needs a Go module path and a version, github.com/x/y@v1.2.3, got '$mv'")
                    }
                    if (!semver.matchString(ver)) yamlFail(no, "'module:' needs a version such as v1.2.3 after '@' (not a branch or latest), got '$mv'")
                    GoktDependency(null, m, ver, no)
                }
                val twice = out.firstOrNull { if (dep.path != null) it.path == dep.path else it.module == dep.module }
                if (twice != null) {
                    yamlFail(no, "'$dep' is listed twice (line ${twice.line}${if (dep.module != null) "; the version of a module comes from the highest one required in the whole graph, list it once" else ""})")
                }
                out.add(dep)
            }
            return out
        }

        private fun checkImport(line: Int, v: String): String {
            if (v.isBlank() || hasSpaceQuoteOrBackslash(v) || v.startsWith("/") || v.endsWith("/") || v.contains("//") || v.contains("..")) {
                yamlFail(line, "'bind.extra' needs Go import paths such as net/http or github.com/google/uuid, got '$v'")
            }
            return v
        }

        private fun checkSymbol(line: Int, v: String): String {
            val slash = v.lastIndexOf('/')
            val tail = v.substring(slash + 1)
            val names = tail.split(".").drop(1)
            val path = v.substring(0, slash + 1) + tail.substringBefore(".")
            if (hasSpaceQuoteOrBackslash(v) || v.startsWith("/") || v.contains("//") || v.contains("..") || path.endsWith("/") || names.isEmpty() || names.any { !identifier.matchString(it) }) {
                yamlFail(line, "'bind.nonNull' needs Go symbols such as context.Background, charm.land/lipgloss/v2.Color or net/http.Request.Context (<import path>.<Name>), got '$v'")
            }
            return v
        }

        fun checkTag(line: Int, v: String): String {
            if (v.isEmpty() || !isTag(v)) yamlFail(line, "'build.tags' needs Go build tags (letters, digits, _ and .), got '$v'")
            return v
        }

        private fun bool(line: Int, key: String, v: String): Boolean {
            // not a `when` expression body: its Nothing branch compiles to a Go switch without a terminating statement ("missing return", finding of P-251)
            if (v == "true" || v == "1") return true
            if (v == "false" || v == "0") return false
            yamlFail(line, "'$key' needs true or false, got '$v'")
        }

        private fun scalar(line: Int, key: String, v: YamlNode): String {
            if (v is YamlScalar) return v.text
            yamlFail(line, "'$key' needs a single value")
        }

        private fun list(line: Int, key: String, v: YamlNode): List<String> {
            if (v is YamlSeq) return v.items
            if (v is YamlScalar && v.text.isEmpty()) return emptyList()
            yamlFail(line, "'$key' needs a list: [a, b] or '- item' lines")
        }
    }
}

/**
 * A Go build tag as gokt takes it: letters, digits, `_` and `.` (`Gokt.parseTags`, `ProjectConfig.checkTag`). ASCII only here: Java's and Go's idea of a letter differ at the
 * edges, and a tag the JVM may judge otherwise is left to the JVM (the native `gokt` then hands the build over).
 */
fun isTag(v: String): Boolean {
    for (c in v) if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '.')) return false
    return true
}

fun yamlFail(line: Int, message: String): Nothing = throw GoktYamlException("${GoktYaml.FILE}:$line: $message")

// ---- the YAML subset of ProjectConfig

class YamlLine(val no: Int, val indent: Int, val text: String)

abstract class YamlNode

class YamlScalar(val text: String) : YamlNode()

class YamlSeq(val items: List<String>) : YamlNode()

/** One `- key: value` item (only `dependencies` uses them): its line and its fields in order. */
class YamlItem(val line: Int, val fields: List<Pair<String, String>>)

class YamlItems(val items: List<YamlItem>) : YamlNode()

class YamlEntry(val key: String, val line: Int, val node: YamlNode)

/** A mapping, its entries in the order of the file. */
class YamlMap(val entries: List<YamlEntry>) : YamlNode()

/** The start of a `key: value` list item: a bare key, a colon and a space (or the end of the line). */
private val itemKey = mustCompile("""^([A-Za-z_][A-Za-z0-9_-]*):(?:\s+(.*))?$""")

/** Non-blank lines without comments, with their indentation; tabs are not allowed. */
fun yamlLex(text: String): List<YamlLine> {
    val out = ArrayList<YamlLine>()
    val raws = text.removePrefix("﻿").split("\n")
    for (i in raws.indices) {
        val no = i + 1
        val line = yamlStripComment(raws[i].trimEnd('\r'), no).trimEnd()
        if (line.isBlank()) continue
        var indent = 0
        while (indent < line.length && line[indent] == ' ') indent++
        if (line[indent] == '\t' || line.substring(0, indent).contains("\t")) yamlFail(no, "tabs are not allowed, indent with spaces")
        if (line.trim() == "---" || line.trim() == "...") yamlFail(no, "YAML documents are not supported, one mapping only")
        out.add(YamlLine(no, indent, line.substring(indent)))
    }
    return out
}

private fun yamlStripComment(line: String, no: Int): String {
    var quote = ' '
    var quoted = false
    for (i in 0 until line.length) {
        val c = line[i]
        if (quoted) {
            if (c == quote) quoted = false
        } else if ((c == '"' || c == '\'') && (i == 0 || " [,:-".contains(line[i - 1]))) {
            quote = c
            quoted = true
        } else if (c == '#' && (i == 0 || line[i - 1] == ' ' || line[i - 1] == '\t')) {
            return line.substring(0, i)
        }
    }
    if (quoted) yamlFail(no, "unterminated quote")
    return line
}

private fun yamlUnquote(no: Int, raw: String): String {
    val s = raw.trim()
    if (s.length >= 2 && (s[0] == '"' || s[0] == '\'')) {
        if (s[s.length - 1] != s[0]) yamlFail(no, "unterminated quote in $s")
        val inner = s.substring(1, s.length - 1)
        return if (s[0] == '"') inner.replace("\\\"", "\"").replace("\\\\", "\\") else inner.replace("''", "'")
    }
    if (s.startsWith("\"") || s.startsWith("'")) yamlFail(no, "unterminated quote in $s")
    if (s.startsWith("&") || s.startsWith("*") || s.startsWith("!") || s.startsWith("|") || s.startsWith(">") || s.startsWith("{")) {
        yamlFail(no, "'${s.substring(0, 1)}' (anchors, tags, block scalars, flow maps) is not supported")
    }
    return s
}

private fun yamlFlowList(no: Int, raw: String): List<String> {
    val s = raw.trim()
    if (!s.endsWith("]")) yamlFail(no, "a flow list must close with ']' on the same line")
    val body = s.substring(1, s.length - 1)
    if (body.isBlank()) return emptyList()
    val items = ArrayList<String>()
    val cur = StringBuilder()
    var quote = ' '
    var quoted = false
    for (c in body) {
        if (quoted) {
            cur.append(c)
            if (c == quote) quoted = false
        } else if (c == '"' || c == '\'') {
            quote = c
            quoted = true
            cur.append(c)
        } else if (c == '[' || c == ']' || c == '{') {
            yamlFail(no, "nested lists and maps are not supported")
        } else if (c == ',') {
            items.add(yamlUnquote(no, cur.toString()))
            cur.setLength(0)
        } else {
            cur.append(c)
        }
    }
    val last = cur.toString()
    if (last.isBlank() && items.isNotEmpty()) {
        if (items.any { it.isEmpty() }) yamlFail(no, "empty list item")
        return items
    }
    items.add(yamlUnquote(no, last))
    if (items.any { it.isEmpty() }) yamlFail(no, "empty list item")
    return items
}

private fun isKey(key: String): Boolean {
    if (key.isEmpty()) return false
    for (c in key) if (!(c.isLetterOrDigit() || c == '_' || c == '-')) return false
    return true
}

/** The parser of the nested blocks: [next] is the first line not read yet. */
class YamlBlock(private val lines: List<YamlLine>, var next: Int) {
    fun map(indent: Int): YamlMap {
        val entries = ArrayList<YamlEntry>()
        while (next < lines.size && lines[next].indent == indent) {
            val l = lines[next]
            if (l.text.startsWith("- ") || l.text == "-") yamlFail(l.no, "a list item without a key")
            val colon = keyEnd(l)
            val key = yamlUnquote(l.no, l.text.substring(0, colon).trim())
            if (!isKey(key)) yamlFail(l.no, "'$key' is not a key")
            if (entries.any { it.key == key }) yamlFail(l.no, "duplicate key '$key'")
            val rest = l.text.substring(colon + 1).trim()
            next++
            val value: YamlNode = if (rest.isEmpty()) {
                val n = if (next < lines.size) lines[next] else null
                if (n == null || n.indent <= indent) YamlScalar("")
                else if (n.text.startsWith("- ") || n.text == "-") seq(n.indent)
                else {
                    val inner = YamlBlock(lines, next)
                    val m = inner.map(n.indent)
                    next = inner.next
                    m
                }
            } else if (rest.startsWith("[")) {
                YamlSeq(yamlFlowList(l.no, rest))
            } else {
                YamlScalar(yamlUnquote(l.no, rest))
            }
            entries.add(YamlEntry(key, l.no, value))
        }
        if (next < lines.size && lines[next].indent > indent) yamlFail(lines[next].no, "unexpected indentation")
        return YamlMap(entries)
    }

    private fun keyEnd(l: YamlLine): Int {
        val t = l.text
        var quote = ' '
        var quoted = false
        for (i in 0 until t.length) {
            val c = t[i]
            if (quoted) {
                if (c == quote) quoted = false
            } else if (c == '"' || c == '\'') {
                quote = c
                quoted = true
            } else if (c == ':' && (i + 1 == t.length || t[i + 1] == ' ')) {
                return i
            }
        }
        yamlFail(l.no, "expected 'key: value', got '$t'")
    }

    private fun field(fields: ArrayList<Pair<String, String>>, no: Int, text: String) {
        val m = itemKey.findStringSubmatch(text)
        if (m.size < 3) yamlFail(no, "expected 'key: value', got '$text'")
        val k = m[1]
        if (fields.any { it.first == k }) yamlFail(no, "duplicate key '$k'")
        val raw = m[2].trim()
        if (raw.isEmpty()) yamlFail(no, "'$k' needs a value")
        fields.add(Pair(k, yamlUnquote(no, raw)))
    }

    private fun seq(indent: Int): YamlNode {
        val items = ArrayList<String>()
        val maps = ArrayList<YamlItem>()
        while (next < lines.size && lines[next].indent == indent) {
            val l = lines[next]
            if (!(l.text.startsWith("- ") || l.text == "-")) yamlFail(l.no, "a list item must start with '- '")
            val item = l.text.removePrefix("-").trim()
            if (item.isEmpty()) yamlFail(l.no, "empty list item")
            if (item.startsWith("[") || item.startsWith("- ")) yamlFail(l.no, "nested lists are not supported")
            next++
            if (itemKey.matchString(item)) {
                // `- path: ../lib`, further keys of the same item on the following lines, indented deeper than the dash (P-145)
                if (items.isNotEmpty()) yamlFail(l.no, "a list of values and a list of 'key: value' items cannot be mixed")
                val fields = ArrayList<Pair<String, String>>()
                field(fields, l.no, item)
                while (next < lines.size && lines[next].indent > indent) {
                    field(fields, lines[next].no, lines[next].text)
                    next++
                }
                maps.add(YamlItem(l.no, fields))
            } else {
                if (maps.isNotEmpty()) yamlFail(l.no, "a list of values and a list of 'key: value' items cannot be mixed")
                val v = yamlUnquote(l.no, item)
                if (v.contains(": ")) yamlFail(l.no, "maps inside lists are not supported")
                items.add(v)
            }
        }
        return if (maps.isNotEmpty()) YamlItems(maps) else YamlSeq(items)
    }
}
