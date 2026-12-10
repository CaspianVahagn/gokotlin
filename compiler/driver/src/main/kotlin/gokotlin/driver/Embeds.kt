package gokotlin.driver

import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeSet

/**
 * `@GoEmbed` (P-117, ADR-0041): resolves the `//go:embed` patterns of the program against the resources directory (`src/main/resources/` of the project) with the rules of Go's `embed`
 * package, and copies the matched files below the directory of the generated Go package, where `go build` finds them. Deterministic: files are handled in sorted order.
 *
 * Rules of Go that are kept: a pattern is a slash separated path whose elements may use `*`, `?`, `[a-z]` (`path.Match`) and never are empty, `.` or `..`; a name that is not a pattern
 * matches a file or a directory; a directory is embedded with its whole tree except the names that start with `.` or `_`, unless the pattern has the prefix `all:`; a pattern that
 * matches nothing is an error. Added: a matched file that ends in `.go` is an error, Go would compile it as part of the package.
 */
object Embeds {
    /** The resources directory of a project, relative to the directory of `go.mod`. */
    const val DIR = ProjectConfig.RESOURCES

    /** Files (relative to the resources directory, `/`-separated, sorted) or the first problem of a pattern list. */
    class Resolved(val files: List<String>, val problem: String?)

    /** [library] names the dependency whose resources [resources] are (P-175), null for the project's own. */
    fun resolve(resources: Path?, patterns: List<String>, library: String? = null): Resolved {
        val where = if (library == null) DIR else "$DIR of the dependency $library"
        val found = TreeSet<String>()
        for (raw in patterns) {
            val all = raw.startsWith("all:")
            val pattern = raw.removePrefix("all:")
            checkSyntax(pattern)?.let { return Resolved(emptyList(), "invalid @GoEmbed pattern '$raw': $it") }
            val base = resources?.takeIf { Files.isDirectory(it) }
            val matches = if (base == null) emptyList() else match(base, pattern.split('/'), 0, base)
            val before = found.size
            for (m in matches) {
                if (Files.isDirectory(m)) collect(base!!, m, all, found) else found += rel(base!!, m)
            }
            if (found.size == before && matches.none { Files.isRegularFile(it) }) {
                val why = if (base == null) (if (library == null) "the project has no $DIR directory" else "the dependency $library has no $DIR directory") else if (matches.isEmpty()) "nothing below $where matches" else "the directory has no embeddable file (names that start with '.' or '_' need the prefix all:)"
                return Resolved(emptyList(), "@GoEmbed pattern '$raw' matches no files: $why")
            }
        }
        found.firstOrNull { it.endsWith(".go") }?.let { return Resolved(emptyList(), "@GoEmbed would embed '$it': a .go file next to the generated code is compiled as Go source, rename the resource") }
        return Resolved(found.toList(), null)
    }

    private fun checkSyntax(p: String): String? {
        if (p.isEmpty()) return "the pattern is empty"
        if (p.startsWith("/") || (p.length > 1 && p[1] == ':')) return "it must be relative to $DIR, not absolute"
        if ('\\' in p) return "write '/' as the separator and no escapes"
        for (seg in p.split('/')) {
            if (seg == "..") return "it must not leave $DIR ('..')"
            if (seg.isEmpty() || seg == ".") return "it has an empty or '.' path element"
            if (seg.contains('[') && regex(seg) == null) return "'$seg' is not a valid glob"
        }
        return null
    }

    private fun isGlob(seg: String) = seg.any { it == '*' || it == '?' || it == '[' }

    /** The files and directories below [dir] that the elements [segs] from [i] on name. */
    private fun match(base: Path, segs: List<String>, i: Int, dir: Path): List<Path> {
        val seg = segs[i]
        val hits = if (!isGlob(seg)) listOf(dir.resolve(seg)).filter { Files.exists(it) }
        else {
            val re = regex(seg) ?: return emptyList()
            Files.list(dir).use { s -> s.filter { re.matches(it.fileName.toString()) }.sorted().toList() }
        }
        if (i == segs.lastIndex) return hits
        return hits.filter { Files.isDirectory(it) }.flatMap { match(base, segs, i + 1, it) }
    }

    private fun collect(base: Path, dir: Path, all: Boolean, into: MutableSet<String>) {
        val entries = Files.list(dir).use { s -> s.sorted().toList() }
        for (e in entries) {
            val name = e.fileName.toString()
            if (!all && (name.startsWith(".") || name.startsWith("_"))) continue
            if (Files.isDirectory(e)) collect(base, e, all, into) else if (Files.isRegularFile(e)) into += rel(base, e)
        }
    }

    private fun rel(base: Path, p: Path) = base.relativize(p).toString().replace('\\', '/')

    /** `path.Match` of one path element as a regular expression, null for a malformed one. */
    private fun regex(seg: String): Regex? {
        val sb = StringBuilder()
        var i = 0
        while (i < seg.length) {
            when (val c = seg[i]) {
                '*' -> sb.append("[^/]*")
                '?' -> sb.append("[^/]")
                '[' -> {
                    val end = seg.indexOf(']', i + 2)
                    if (end < 0) return null
                    var body = seg.substring(i + 1, end)
                    sb.append('[')
                    if (body.startsWith("^")) { sb.append('^'); body = body.substring(1) }
                    body.forEach { ch -> if (ch == '\\' || ch == '[' || ch == '&') sb.append('\\'); sb.append(ch) }
                    sb.append(']')
                    i = end
                }
                else -> sb.append(Regex.escape(c.toString()))
            }
            i++
        }
        return runCatching { Regex(sb.toString()) }.getOrNull()
    }

    /** Copies [files] (relative to [resources]) below [target]. */
    fun copy(resources: Path, files: Collection<String>, target: Path) {
        for (f in files.toSortedSet()) {
            val to = target.resolve(f)
            Files.createDirectories(to.parent)
            Files.copy(resources.resolve(f), to, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
