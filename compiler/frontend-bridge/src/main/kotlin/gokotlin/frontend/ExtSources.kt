package gokotlin.frontend

/**
 * The compiler-shipped extension sources (P-98, ADR-0038), copied from `stdlib/ext` into this module's resources by Gradle (`gokotlin-ext/index.txt` lists the relative
 * paths, `<name>/<File>.kt`). An extension `<name>` is the Kotlin package `gokotlin.<name>`; it is added to a compilation only when a source imports or names that package.
 * Unlike `stdlib/src` an extension is analysed next to the Go binding stubs of the project, because it is written against them (`go.net.http`).
 *
 * Every file starts with a header line `// gokt-ext-go: net/http time` that names the Go packages the extension needs bound: the one place of the mapping.
 * Every top-level declaration must be `inline` ([notInline]), so an extension emits no Go of its own. The one other kind is an `external` declaration: a binding stub
 * written by hand (`@GoName(...) external fun background(): Context`, P-99, ADR-0039), the call of a Go function or the type of a Go value, which emits nothing either.
 */
object ExtSources {
    private const val ROOT = "gokotlin-ext/"
    private val STRING = Regex(""""([^"\\]|\\.)*"""")
    private val HEADER = Regex("""^//\s*gokt-ext-go:\s*(.*)$""", RegexOption.MULTILINE)

    /** One extension source file: [name] (`http`), [path] relative to `stdlib/ext`, its Kotlin [text] and the Go import paths [goPackages] from the header. */
    class Source(val name: String, val path: String, val text: String, val goPackages: List<String>)

    /** The extension names, sorted. */
    fun names(): List<String> = sources().map { it.name }.distinct().sorted()

    /** All extension files, sorted by path. */
    fun sources(): List<Source> {
        val index = resource(ROOT + "index.txt") ?: return emptyList()
        return index.lines().map { it.trim() }.filter { it.isNotEmpty() }.sorted().map { p ->
            val text = resource(ROOT + p) ?: error("extension resource missing: $p")
            Source(p.substringBefore('/'), p, text, goPackagesOf(text))
        }
    }

    /** The Go packages named by the `// gokt-ext-go:` lines of [text], in order. */
    fun goPackagesOf(text: String): List<String> = HEADER.findAll(text).flatMap { it.groupValues[1].split(Regex("""[\s,]+""")).filter(String::isNotEmpty) }.toList()

    /**
     * The extension names that a source imports (`import gokotlin.http.*`, `import gokotlin.http.server`) or names qualified (`gokotlin.http.server { }`, a type
     * `gokotlin.http.Handler`), read from its parsed [names] (P-200: not from its text, so a name in a comment or string does not count).
     */
    fun usedBy(names: SourceNames): List<String> {
        val used = (names.imports + names.qualified).filter { it.names[0] == ROOT_PACKAGE }.mapTo(HashSet()) { it.names[1] }
        return names().filter { it in used }
    }

    private const val ROOT_PACKAGE = "gokotlin"

    /**
     * The all-inline rule: the top-level declarations of [text] (column 0) that are functions or properties without `inline`, as `line: declaration`. `typealias`, `import`,
     * `package`, annotations and `external` declarations (stubs of Go functions and types, which emit no Go) are fine; classes and objects are not allowed (they would emit Go).
     */
    fun notInline(text: String): List<String> {
        val problems = ArrayList<String>()
        var depth = 0
        var inBlockComment = false
        text.lines().forEachIndexed { i, raw ->
            val line = raw
            if (inBlockComment) { if ("*/" in line) inBlockComment = false; return@forEachIndexed }
            if (line.startsWith("/*")) { if ("*/" !in line) inBlockComment = true; return@forEachIndexed }
            if (depth == 0 && line.isNotEmpty() && !line[0].isWhitespace() && !line.startsWith("//") && !line.startsWith("*") && !line.startsWith("}") && !line.startsWith(")") &&
                !line.startsWith("@") && !line.startsWith("import ") && !line.startsWith("package ") && !line.startsWith("typealias ") && !line.startsWith("public typealias ")
            ) {
                val head = line.substringBefore('(').substringBefore('{').substringBefore('=')
                if (!Regex("""\b(inline|external)\b""").containsMatchIn(head)) problems += "${i + 1}: ${line.trim()}"
            }
            for (c in line.replace(STRING, "\"\"").substringBefore("//")) { if (c == '{') depth++ else if (c == '}') depth-- }
        }
        return problems
    }

    private fun resource(name: String): String? =
        ExtSources::class.java.classLoader.getResourceAsStream(name)?.use { it.readBytes().toString(Charsets.UTF_8) }
}
