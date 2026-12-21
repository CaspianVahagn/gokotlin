package gokotlin.driver

import java.nio.file.Files
import java.nio.file.Path

/** A `gokt.yaml` that cannot be used: the message starts with `gokt.yaml:<line>:` (or names the file when there is no single line). */
class ConfigException(message: String) : RuntimeException(message)

/**
 * `gokt.yaml`, the one place of the project settings (P-03, owner decision 1, ADR-0026 amendment): the `gokt` CLI and the Gradle plugin read this same file, so
 * `gokt build`, `./gradlew goktBuild` and a native launcher produce the same `gen/`.
 *
 * ```yaml
 * source: src/main/kotlin     # the Kotlin sources, relative to the directory of go.mod
 * test: src/test/kotlin       # the Kotlin tests (kotlin.test, P-45): compiled by `gokt test` into `_test.go` files of the packages they belong to; may be absent
 *                             # (src/testFixtures/kotlin, P-296: helpers for the tests of every package, ordinary Go files that only `gokt test` writes; a convention, no key)
 * bind:
 *   transitive: true          # bind the packages that the API of the imported ones names (P-19); false: only the imported ones
 *   extra: [crypto/x509]      # more Go packages to bind completely (one per item); also as a block list
 *   ide: true                 # P-435: stubs of the root and first-level packages of the direct requirements of go.mod for the IDE, before any import (default true; false: none)
 *   nonNull: [charm.land/lipgloss/v2.Color]   # Go functions, methods (`Type.Method`) and package variables whose results are non-null in the stubs (P-160, ADR-0048)
 * build:
 *   tags: [fast, sqlite_fts5] # Go build tags (P-128): the binder sees the files of the Go packages per tag, `go run` / `go test` get `-tags`
 * prod:
 *   pgo: profiles/cpu.pgo     # P-379 phase 2, ADR-0057: the Go PGO profile that `gokt build --prod` copies to gen/cmd/<app>/default.pgo; relative to the project
 *   devirtualize: true        # P-401, ADR-0057: `--prod` compiles the program as a closed world (direct calls for one-implementation types); false turns it off
 * program: genki             # the directory `gen/cmd/<program>` of the program (P-149, GK-007): a Go identifier; default: the last segment of the package of `fun main`
 * dependencies:                # gokotlin libraries whose Kotlin sources are compiled with the project (P-145, ADR-0045); one `path:` or `module:` per item
 *   - path: ../genki-dsl       # a gokotlin project on disk, relative to the directory of go.mod, may lie outside it
 *   - module: github.com/example/genki-sentinel@v0.2.0   # a gokotlin project published as a Go module, fetched with `go mod download`
 * ```
 *
 * The file is a restricted YAML subset, parsed here without a library: `key: value`, nested keys by indentation (spaces), lists as `[a, b]` or as `- item` lines,
 * scalars bare or in single or double quotes, `#` comments. Anything else (tabs, anchors, multi-line scalars, ...) and any key that is not in the schema above
 * is an error with the line (`gokt.yaml:3: unknown key 'sorce'`). An absent file means the defaults.
 *
 * This file is compiled into `compiler/driver` and, as a plain source copy, into `gradle-plugin` (which cannot depend on the driver): keep it free of other dependencies and
 * of JDK APIs newer than 17.
 */
class ProjectConfig(
    /** The Kotlin sources, relative to the project root, `/`-separated, no `..`. */
    val source: String = DEFAULT_SOURCE,
    /** The Kotlin tests, relative to the project root, `/`-separated, no `..` (P-45); the directory need not exist. */
    val testSource: String = DEFAULT_TEST_SOURCE,
    /** `bind.transitive` when the file sets it, else null (the default is on). */
    val bindTransitive: Boolean? = null,
    /** `bind.extra`: Go import paths bound completely in addition to the imported packages and the transitive ones, sorted and distinct. */
    val bindExtra: List<String> = emptyList(),
    /** `bind.nonNull` (P-160, ADR-0048): Go symbols (`<import path>.<Name>`, `<import path>.<Type>.<Method>`) whose results the stubs declare non-null, sorted and distinct. */
    val bindNonNull: List<String> = emptyList(),
    /** `build.tags` (P-128): Go build tags, distinct and sorted; passed to the binder (`go list -tags`) and to `go run` / `go test`. */
    val buildTags: List<String> = emptyList(),
    /** `program` (P-149, GK-007): the name of the directory `gen/cmd/<program>` that holds the `main` package of a program, a Go identifier; null: the default name. */
    val program: String? = null,
    /** `dependencies` (P-145, ADR-0045): the gokotlin libraries of the project, in the order of the file. */
    val dependencies: List<Dependency> = emptyList(),
    /** `prod.pgo` (P-379 phase 2, ADR-0057): the PGO profile of `gokt build --prod`, relative to the project, `/`-separated; null when absent. */
    val prodPgo: String? = null,
    /** The line of `prod.pgo` in `gokt.yaml`; 0 when absent. */
    val prodPgoLine: Int = 0,
    /** `prod.devirtualize` (P-401, ADR-0057): whether `gokt build --prod` compiles the program as a closed world (direct calls for one-implementation types); default true. */
    val prodDevirtualize: Boolean = true,
    /** `bind.ide` (P-435): whether the stubs for the IDE include the root and first-level packages of the direct requirements of `go.mod`; default true. */
    val bindIde: Boolean = true,
) {
    /**
     * One item of `dependencies`: either [path] (a gokotlin project on disk, `/`-separated, relative to the project, `..` allowed) or [module] and [version] (a Go module path and a
     * semantic version, `module: m@v`). [line] is the line of `gokt.yaml` the item is on.
     */
    class Dependency(val path: String?, val module: String?, val version: String?, val line: Int) {
        /** `path ../lib` or `github.com/x/y@v1.2.3`: how a message names the dependency. */
        override fun toString(): String = if (path != null) "path: $path" else "module: $module@$version"
    }

    companion object {
        const val FILE = "gokt.yaml"
        const val DEFAULT_SOURCE = "src/main/kotlin"
        const val DEFAULT_TEST_SOURCE = "src/test/kotlin"
        /** The resources directory that `@GoEmbed` patterns are resolved against (P-117, ADR-0041); a convention, not a setting. */
        const val RESOURCES = "src/main/resources"
        /** The test fixtures (P-296, ADR-0052): Kotlin sources that only a test build compiles, ordinary Go files of their packages; a convention, not a setting. */
        const val TEST_FIXTURES = "src/testFixtures/kotlin"
        val KEYS = listOf("source", "test", "bind.transitive", "bind.extra", "bind.nonNull", "bind.ide", "build.tags", "prod.pgo", "prod.devirtualize", "program", "dependencies")

        /** The settings of [root]`/gokt.yaml`, the defaults when there is no file. */
        fun load(root: Path): ProjectConfig {
            val file = root.resolve(FILE)
            return if (Files.isRegularFile(file)) parse(Files.readString(file)) else ProjectConfig()
        }

        fun parse(text: String): ProjectConfig {
            val lines = lex(text)
            val tree = if (lines.isEmpty()) Node.Map(LinkedHashMap()) else Block(lines).map(lines.first().indent).also { b ->
                lines.getOrNull(b.next)?.let { fail(it.no, "unexpected indentation") }
            }.node
            var source = DEFAULT_SOURCE
            var test = DEFAULT_TEST_SOURCE
            var transitive: Boolean? = null
            var extra = emptyList<String>()
            var nonNull = emptyList<String>()
            var tags = emptyList<String>()
            var program: String? = null
            var dependencies = emptyList<Dependency>()
            var prodPgo: String? = null
            var prodPgoLine = 0
            var prodDevirtualize = true
            var ide = true
            for ((key, entry) in tree.entries) {
                val (line, value) = entry
                when (key) {
                    "source" -> source = checkSource(line, key, scalar(line, key, value))
                    "test" -> test = checkSource(line, key, scalar(line, key, value))
                    "program" -> program = checkProgram(line, scalar(line, key, value))
                    "dependencies" -> dependencies = checkDependencies(line, value)
                    "bind" -> {
                        val bind = value as? Node.Map ?: fail(line, "'bind' needs nested keys (transitive, extra, ide, nonNull)")
                        for ((k, e) in bind.entries) {
                            when (k) {
                                "transitive" -> transitive = bool(e.first, "bind.transitive", scalar(e.first, "bind.transitive", e.second))
                                "extra" -> extra = list(e.first, "bind.extra", e.second).map { checkImport(e.first, it) }.distinct().sorted()
                                "nonNull" -> nonNull = list(e.first, "bind.nonNull", e.second).map { checkSymbol(e.first, it) }.distinct().sorted()
                                "ide" -> ide = bool(e.first, "bind.ide", scalar(e.first, "bind.ide", e.second))
                                else -> fail(e.first, "unknown key 'bind.$k' (known: ${KEYS.joinToString()})")
                            }
                        }
                    }
                    "build" -> {
                        val build = value as? Node.Map ?: fail(line, "'build' needs nested keys (tags)")
                        for ((k, e) in build.entries) {
                            when (k) {
                                "tags" -> tags = list(e.first, "build.tags", e.second).map { checkTag(e.first, it) }.distinct().sorted()
                                else -> fail(e.first, "unknown key 'build.$k' (known: ${KEYS.joinToString()})")
                            }
                        }
                    }
                    "prod" -> {
                        val prod = value as? Node.Map ?: fail(line, "'prod' needs nested keys (pgo, devirtualize)")
                        for ((k, e) in prod.entries) {
                            when (k) {
                                "pgo" -> { prodPgo = checkPgo(e.first, scalar(e.first, "prod.pgo", e.second)); prodPgoLine = e.first }
                                "devirtualize" -> prodDevirtualize = bool(e.first, "prod.devirtualize", scalar(e.first, "prod.devirtualize", e.second))
                                else -> fail(e.first, "unknown key 'prod.$k' (known: ${KEYS.joinToString()})")
                            }
                        }
                    }
                    else -> fail(line, "unknown key '$key' (known: ${KEYS.joinToString()})")
                }
            }
            if (test == source) fail(tree.entries.getValue("test").first, "'test' and 'source' are the same directory '$source'")
            return ProjectConfig(source, test, transitive, extra, nonNull, tags, program, dependencies, prodPgo, prodPgoLine, prodDevirtualize, ide)
        }

        /** `prod.pgo`: a file relative to the project (`..` allowed, as for `dependencies` paths), written with `/`. */
        private fun checkPgo(line: Int, v: String): String {
            val p = v.replace('\\', '/')
            if (p.isEmpty() || p.endsWith("/")) fail(line, "'prod.pgo' needs a profile file, got '$v'")
            if (p.startsWith("/") || (p.length > 1 && p[1] == ':')) fail(line, "'prod.pgo' is relative to the project, got '$v'")
            return p
        }

        private fun checkSource(line: Int, key: String, v: String): String {
            val s = v.replace('\\', '/').trim('/').ifEmpty { fail(line, "'$key' is empty") }
            if (v.startsWith("/") || (v.length > 1 && v[1] == ':') || s.split('/').any { it == ".." }) fail(line, "'$key' must be a directory below the project, got '$v'")
            return s.split('/').filter { it != "." }.joinToString("/").ifEmpty { fail(line, "'$key' is empty") }
        }

        /** `program` (P-149): a Go identifier, as the name of the directory `gen/cmd/<program>` (the default name is made of the same characters, `ProjectLayout`). */
        fun checkProgram(line: Int, v: String): String {
            if (!Regex("""[A-Za-z_][A-Za-z0-9_]*""").matches(v)) fail(line, "'program' needs a Go identifier (letters, digits and _, not starting with a digit), got '$v'")
            return v
        }

        /** `dependencies` (P-145): a list of `path: <dir>` / `module: <go module>@<version>` items; every dependency is named once. */
        private fun checkDependencies(line: Int, v: Node): List<Dependency> {
            val items = when {
                v is Node.Items -> v.items
                v is Node.Seq && v.items.isEmpty() -> emptyList()
                v is Node.Scalar && v.text.isEmpty() -> emptyList()
                else -> fail(line, "'dependencies' needs items like '- path: ../lib' or '- module: github.com/x/y@v1.2.3'")
            }
            val out = ArrayList<Dependency>()
            for ((no, fields) in items) {
                for (k in fields.keys) if (k != "path" && k != "module") fail(no, "unknown key '$k' in 'dependencies' (use path: or module:)")
                val path = fields["path"]
                val module = fields["module"]
                if ((path == null) == (module == null)) fail(no, "a dependency has exactly one of 'path:' and 'module:'")
                val dep = if (path != null) {
                    val s = path.replace('\\', '/').let { p -> if (p.length > 1) p.trimEnd('/') else p }
                    if (s.isEmpty()) fail(no, "'dependencies' path is empty")
                    if (s.startsWith("/") || (s.length > 1 && s[1] == ':')) fail(no, "a dependency 'path:' is relative to the project, got '$path'")
                    Dependency(s, null, null, no)
                } else {
                    val at = module!!.lastIndexOf('@')
                    val m = if (at > 0) module.substring(0, at) else ""
                    val ver = if (at > 0) module.substring(at + 1) else ""
                    if (m.isEmpty() || m.any { it.isWhitespace() || it == '"' || it == '\\' } || m.startsWith("/") || m.endsWith("/") || m.contains("//") || m.contains("..")) {
                        fail(no, "'module:' needs a Go module path and a version, github.com/x/y@v1.2.3, got '$module'")
                    }
                    if (!Regex("""v\d+\.\d+\.\d+(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?""").matches(ver)) fail(no, "'module:' needs a version such as v1.2.3 after '@' (not a branch or latest), got '$module'")
                    Dependency(null, m, ver, no)
                }
                out.firstOrNull { if (dep.path != null) it.path == dep.path else it.module == dep.module }?.let {
                    fail(no, "'$dep' is listed twice (line ${it.line}${if (dep.module != null) "; the version of a module comes from the highest one required in the whole graph, list it once" else ""})")
                }
                out += dep
            }
            return out
        }

        private fun checkImport(line: Int, v: String): String {
            if (v.isBlank() || v.any { it.isWhitespace() || it == '"' || it == '\\' } || v.startsWith("/") || v.endsWith("/") || v.contains("//") || v.contains("..")) {
                fail(line, "'bind.extra' needs Go import paths such as net/http or github.com/google/uuid, got '$v'")
            }
            return v
        }

        /**
         * A `bind.nonNull` symbol (P-160): an import path, a dot and a Go identifier (`context.Background`, `charm.land/lipgloss/v2.Color`), optionally a second one for a method
         * or a struct field (`net/http.Request.Context`, `net/http.Request.URL`, P-236). Whether it names a declaration is decided when the packages are bound (a warning there).
         */
        private fun checkSymbol(line: Int, v: String): String {
            val slash = v.lastIndexOf('/')
            val tail = v.substring(slash + 1)
            val names = tail.split('.').drop(1)
            val ident = Regex("[A-Za-z_][A-Za-z0-9_]*")
            val path = v.substring(0, slash + 1) + tail.substringBefore('.')
            if (v.any { it.isWhitespace() || it == '"' || it == '\\' } || v.startsWith("/") || v.contains("//") || v.contains("..") || path.endsWith("/") || names.isEmpty() || names.any { !ident.matches(it) }) {
                fail(line, "'bind.nonNull' needs Go symbols such as context.Background, charm.land/lipgloss/v2.Color or net/http.Request.Context (<import path>.<Name>), got '$v'")
            }
            return v
        }

        /** A Go build tag: letters, digits, `_` and `.`, as `go build -tags` takes them (a `!` or a comma is not part of a tag). */
        fun checkTag(line: Int, v: String): String {
            if (v.isEmpty() || !v.all { it.isLetterOrDigit() || it == '_' || it == '.' }) fail(line, "'build.tags' needs Go build tags (letters, digits, _ and .), got '$v'")
            return v
        }

        private fun bool(line: Int, key: String, v: String): Boolean = when (v) {
            "true", "1" -> true
            "false", "0" -> false
            else -> fail(line, "'$key' needs true or false, got '$v'")
        }

        private fun scalar(line: Int, key: String, v: Node): String = (v as? Node.Scalar)?.text ?: fail(line, "'$key' needs a single value")

        private fun list(line: Int, key: String, v: Node): List<String> = when (v) {
            is Node.Seq -> v.items
            is Node.Scalar -> if (v.text.isEmpty()) emptyList() else fail(line, "'$key' needs a list: [a, b] or '- item' lines")
            else -> fail(line, "'$key' needs a list: [a, b] or '- item' lines")
        }

        private fun fail(line: Int, message: String): Nothing = throw ConfigException("$FILE:$line: $message")

        // ---- the YAML subset

        /** The start of a `key: value` list item: a bare key (letters, digits, `_`, `-`), a colon and a space (or the end of the line). */
        private val ITEM_KEY = Regex("^([A-Za-z_][A-Za-z0-9_-]*):(?:\\s+(.*))?$")

        private class Line(val no: Int, val indent: Int, val text: String)

        private sealed class Node {
            class Scalar(val text: String) : Node()
            class Seq(val items: List<String>) : Node()
            /** A list of `- key: value` items (only `dependencies` uses it): the line of each item and its fields. */
            class Items(val items: List<Pair<Int, kotlin.collections.Map<String, String>>>) : Node()
            class Map(val entries: LinkedHashMap<String, Pair<Int, Node>>) : Node()
        }

        /** Non-blank lines without comments, with their indentation; tabs are not allowed. */
        private fun lex(text: String): List<Line> {
            val out = ArrayList<Line>()
            text.removePrefix("﻿").split("\n").forEachIndexed { i, raw ->
                val no = i + 1
                val line = stripComment(raw.trimEnd('\r'), no).trimEnd()
                if (line.isBlank()) return@forEachIndexed
                val indent = line.indexOfFirst { it != ' ' }
                if (line[indent] == '\t' || line.substring(0, indent).contains('\t')) fail(no, "tabs are not allowed, indent with spaces")
                if (line.trim() == "---" || line.trim() == "...") fail(no, "YAML documents are not supported, one mapping only")
                out += Line(no, indent, line.substring(indent))
            }
            return out
        }

        private fun stripComment(line: String, no: Int): String {
            var quote = 0.toChar()
            for (i in line.indices) {
                val c = line[i]
                if (quote != 0.toChar()) { if (c == quote) quote = 0.toChar() }
                else if ((c == '"' || c == '\'') && (i == 0 || line[i - 1] in " [,:-")) quote = c
                else if (c == '#' && (i == 0 || line[i - 1] == ' ' || line[i - 1] == '\t')) return line.substring(0, i)
            }
            if (quote != 0.toChar()) fail(no, "unterminated quote")
            return line
        }

        private fun unquote(no: Int, raw: String): String {
            val s = raw.trim()
            if (s.length >= 2 && (s[0] == '"' || s[0] == '\'')) {
                if (s.last() != s[0]) fail(no, "unterminated quote in $s")
                return s.substring(1, s.length - 1).let { if (s[0] == '"') it.replace("\\\"", "\"").replace("\\\\", "\\") else it.replace("''", "'") }
            }
            if (s.startsWith("\"") || s.startsWith("'")) fail(no, "unterminated quote in $s")
            if (s.startsWith("&") || s.startsWith("*") || s.startsWith("!") || s.startsWith("|") || s.startsWith(">") || s.startsWith("{")) fail(no, "'${s.take(1)}' (anchors, tags, block scalars, flow maps) is not supported")
            return s
        }

        private fun flowList(no: Int, raw: String): List<String> {
            val s = raw.trim()
            if (!s.endsWith("]")) fail(no, "a flow list must close with ']' on the same line")
            val body = s.substring(1, s.length - 1)
            if (body.isBlank()) return emptyList()
            val items = ArrayList<String>()
            val cur = StringBuilder()
            var quote = 0.toChar()
            for (c in body) {
                if (quote != 0.toChar()) { cur.append(c); if (c == quote) quote = 0.toChar() }
                else if (c == '"' || c == '\'') { quote = c; cur.append(c) }
                else if (c == '[' || c == ']' || c == '{') fail(no, "nested lists and maps are not supported")
                else if (c == ',') { items += unquote(no, cur.toString()); cur.setLength(0) }
                else cur.append(c)
            }
            val last = cur.toString()
            if (last.isBlank() && items.isNotEmpty()) return items.also { if (it.any { s -> s.isEmpty() }) fail(no, "empty list item") }
            items += unquote(no, last)
            if (items.any { it.isEmpty() }) fail(no, "empty list item")
            return items
        }

        private class Block(val lines: List<Line>) {
            var next = 0
            lateinit var node: Node.Map

            fun map(indent: Int): Block {
                val entries = LinkedHashMap<String, Pair<Int, Node>>()
                while (next < lines.size && lines[next].indent == indent) {
                    val l = lines[next]
                    if (l.text.startsWith("- ") || l.text == "-") fail(l.no, "a list item without a key")
                    val colon = keyEnd(l)
                    val key = l.text.substring(0, colon).trim().let { unquote(l.no, it) }
                    if (key.isEmpty() || !key.all { it.isLetterOrDigit() || it == '_' || it == '-' }) fail(l.no, "'$key' is not a key")
                    if (key in entries) fail(l.no, "duplicate key '$key'")
                    val rest = l.text.substring(colon + 1).trim()
                    next++
                    val value: Node = when {
                        rest.isEmpty() -> {
                            val n = lines.getOrNull(next)
                            when {
                                n == null || n.indent <= indent -> Node.Scalar("")
                                n.text.startsWith("- ") || n.text == "-" -> seq(n.indent)
                                else -> Block(lines).also { it.next = next }.map(n.indent).also { next = it.next }.node
                            }
                        }
                        rest.startsWith("[") -> Node.Seq(flowList(l.no, rest))
                        else -> Node.Scalar(unquote(l.no, rest))
                    }
                    entries[key] = l.no to value
                }
                lines.getOrNull(next)?.let { if (it.indent > indent) fail(it.no, "unexpected indentation") }
                node = Node.Map(entries)
                return this
            }

            private fun keyEnd(l: Line): Int {
                var quote = 0.toChar()
                for (i in l.text.indices) {
                    val c = l.text[i]
                    if (quote != 0.toChar()) { if (c == quote) quote = 0.toChar() }
                    else if (c == '"' || c == '\'') quote = c
                    else if (c == ':' && (i + 1 == l.text.length || l.text[i + 1] == ' ')) return i
                }
                fail(l.no, "expected 'key: value', got '${l.text}'")
            }

            private fun seq(indent: Int): Node {
                val items = ArrayList<String>()
                val maps = ArrayList<Pair<Int, kotlin.collections.Map<String, String>>>()
                while (next < lines.size && lines[next].indent == indent) {
                    val l = lines[next]
                    if (!(l.text.startsWith("- ") || l.text == "-")) fail(l.no, "a list item must start with '- '")
                    val item = l.text.removePrefix("-").trim()
                    if (item.isEmpty()) fail(l.no, "empty list item")
                    if (item.startsWith("[") || item.startsWith("- ")) fail(l.no, "nested lists are not supported")
                    next++
                    if (ITEM_KEY.containsMatchIn(item)) {
                        // `- path: ../lib`, further keys of the same item on the following lines, indented deeper than the dash (P-145)
                        if (items.isNotEmpty()) fail(l.no, "a list of values and a list of 'key: value' items cannot be mixed")
                        val fields = LinkedHashMap<String, String>()
                        fun field(no: Int, text: String) {
                            val m = ITEM_KEY.find(text) ?: fail(no, "expected 'key: value', got '$text'")
                            val k = m.groupValues[1]
                            if (k in fields) fail(no, "duplicate key '$k'")
                            val raw = m.groupValues[2].trim()
                            if (raw.isEmpty()) fail(no, "'$k' needs a value")
                            fields[k] = unquote(no, raw)
                        }
                        field(l.no, item)
                        while (next < lines.size && lines[next].indent > indent) { field(lines[next].no, lines[next].text); next++ }
                        maps += l.no to fields
                    } else {
                        if (maps.isNotEmpty()) fail(l.no, "a list of values and a list of 'key: value' items cannot be mixed")
                        items += unquote(l.no, item).also { if (it.contains(": ")) fail(l.no, "maps inside lists are not supported") }
                    }
                }
                return if (maps.isNotEmpty()) Node.Items(maps) else Node.Seq(items)
            }
        }
    }
}
