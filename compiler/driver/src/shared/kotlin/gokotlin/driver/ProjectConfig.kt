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
 * bind:
 *   transitive: true          # bind the packages that the API of the imported ones names (P-19); false: only the imported ones
 *   extra: [crypto/x509]      # more Go packages to bind completely (one per item); also as a block list
 * build:
 *   tags: [fast, sqlite_fts5] # Go build tags (P-128): the binder sees the files of the Go packages per tag, `go run` / `go test` get `-tags`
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
    /** `build.tags` (P-128): Go build tags, distinct and sorted; passed to the binder (`go list -tags`) and to `go run` / `go test`. */
    val buildTags: List<String> = emptyList(),
) {
    companion object {
        const val FILE = "gokt.yaml"
        const val DEFAULT_SOURCE = "src/main/kotlin"
        const val DEFAULT_TEST_SOURCE = "src/test/kotlin"
        /** The resources directory that `@GoEmbed` patterns are resolved against (P-117, ADR-0041); a convention, not a setting. */
        const val RESOURCES = "src/main/resources"
        val KEYS = listOf("source", "test", "bind.transitive", "bind.extra", "build.tags")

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
            var tags = emptyList<String>()
            for ((key, entry) in tree.entries) {
                val (line, value) = entry
                when (key) {
                    "source" -> source = checkSource(line, key, scalar(line, key, value))
                    "test" -> test = checkSource(line, key, scalar(line, key, value))
                    "bind" -> {
                        val bind = value as? Node.Map ?: fail(line, "'bind' needs nested keys (transitive, extra)")
                        for ((k, e) in bind.entries) {
                            when (k) {
                                "transitive" -> transitive = bool(e.first, "bind.transitive", scalar(e.first, "bind.transitive", e.second))
                                "extra" -> extra = list(e.first, "bind.extra", e.second).map { checkImport(e.first, it) }.distinct().sorted()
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
                    else -> fail(line, "unknown key '$key' (known: ${KEYS.joinToString()})")
                }
            }
            if (test == source) fail(tree.entries.getValue("test").first, "'test' and 'source' are the same directory '$source'")
            return ProjectConfig(source, test, transitive, extra, tags)
        }

        private fun checkSource(line: Int, key: String, v: String): String {
            val s = v.replace('\\', '/').trim('/').ifEmpty { fail(line, "'$key' is empty") }
            if (v.startsWith("/") || (v.length > 1 && v[1] == ':') || s.split('/').any { it == ".." }) fail(line, "'$key' must be a directory below the project, got '$v'")
            return s.split('/').filter { it != "." }.joinToString("/").ifEmpty { fail(line, "'$key' is empty") }
        }

        private fun checkImport(line: Int, v: String): String {
            if (v.isBlank() || v.any { it.isWhitespace() || it == '"' || it == '\\' } || v.startsWith("/") || v.endsWith("/") || v.contains("//") || v.contains("..")) {
                fail(line, "'bind.extra' needs Go import paths such as net/http or github.com/google/uuid, got '$v'")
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

        private class Line(val no: Int, val indent: Int, val text: String)

        private sealed class Node {
            class Scalar(val text: String) : Node()
            class Seq(val items: List<String>) : Node()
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

            private fun seq(indent: Int): Node.Seq {
                val items = ArrayList<String>()
                while (next < lines.size && lines[next].indent == indent) {
                    val l = lines[next]
                    if (!(l.text.startsWith("- ") || l.text == "-")) fail(l.no, "a list item must start with '- '")
                    val item = l.text.removePrefix("-").trim()
                    if (item.isEmpty()) fail(l.no, "empty list item")
                    if (item.startsWith("[") || item.startsWith("- ")) fail(l.no, "nested lists are not supported")
                    items += unquote(l.no, item).also { if (it.contains(": ")) fail(l.no, "maps inside lists are not supported") }
                    next++
                }
                return Node.Seq(items)
            }
        }
    }
}
