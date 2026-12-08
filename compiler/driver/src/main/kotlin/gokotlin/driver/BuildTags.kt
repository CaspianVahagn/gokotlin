package gokotlin.driver

import gokotlin.goast.BuildConstraint
import java.nio.file.Files
import java.nio.file.Path

/**
 * `@file:GoBuild("expr")` of the sources (P-126, ADR-0042): which files carry which constraint, and which sets of files can be in one Go build.
 * The Kotlin frontend must not see two files that declare the same name; [selections] gives every set of files that some combination of tags selects, and the driver compiles each set once.
 */
internal object BuildTags {
    const val MAX_VARIANTS = 256

    class Read(val constraints: Map<Path, BuildConstraint>, val problems: List<String>)

    private val ANNOTATION = Regex("""^\s*@file:GoBuild\(\s*"([^"]*)"\s*\)""")

    private val OS = listOf("aix", "android", "darwin", "dragonfly", "freebsd", "hurd", "illumos", "ios", "js", "linux", "nacl", "netbsd", "openbsd", "plan9", "solaris", "wasip1", "windows", "zos")
    private val ARCH = listOf("386", "amd64", "amd64p32", "arm", "arm64", "arm64be", "armbe", "loong64", "mips", "mips64", "mips64le", "mips64p32", "mips64p32le", "mipsle", "ppc", "ppc64", "ppc64le", "riscv", "riscv64", "s390", "s390x", "sparc", "sparc64", "wasm")
    private val UNIX = setOf("aix", "android", "darwin", "dragonfly", "freebsd", "hurd", "illumos", "ios", "linux", "netbsd", "openbsd", "solaris")

    /** The constraint of every source that has an `@file:GoBuild`, in source order; a malformed expression is a problem `file.kt:line:col: error: ...` (shown relative to [root]). */
    fun read(sources: List<Path>, root: Path?): Read {
        val constraints = LinkedHashMap<Path, BuildConstraint>()
        val problems = ArrayList<String>()
        for (src in sources) {
            val lines = try { Files.readAllLines(src) } catch (e: java.io.IOException) { continue }
            val shown = root?.takeIf { src.startsWith(it) }?.relativize(src)?.toString()?.replace('\\', '/') ?: src.toString()
            var seen = 0
            for ((i, line) in lines.withIndex()) {
                val m = ANNOTATION.find(line) ?: continue
                val expr = m.groupValues[1]
                val col = line.length - line.trimStart().length + 1
                seen++
                val bad = BuildConstraint.problem(expr)
                when {
                    bad != null -> problems += "$shown:${i + 1}:${col}: error: @GoBuild(\"$expr\"): $bad"
                    seen > 1 -> problems += "$shown:${i + 1}:${col}: error: @GoBuild twice on one file (combine the expressions with &&)"
                    else -> constraints[src] = BuildConstraint.parse(expr)
                }
            }
        }
        return Read(constraints, problems)
    }

    /**
     * The distinct lists of [sources] that a build can select, in a deterministic order. A build has at most one GOOS and one GOARCH, so `linux` and `windows` never hold together; `unix` follows GOOS;
     * every other tag (`cgo`, a custom one) is free. Null when there are more than [MAX_VARIANTS] combinations.
     */
    fun selections(sources: List<Path>, constraints: Map<Path, BuildConstraint>): List<List<Path>>? {
        val tags = java.util.TreeSet<String>().also { t -> constraints.values.forEach { t += it.tags() } }
        val os = tags.filter { it in OS }
        val arch = tags.filter { it in ARCH }
        val free = tags.filter { it !in OS && it !in ARCH && it != "unix" }
        val osChoices: List<String?> = os + listOf<String?>(null)
        val archChoices: List<String?> = arch + listOf<String?>(null)
        val count = osChoices.size.toLong() * archChoices.size * (1L shl free.size.coerceAtMost(40))
        if (count > MAX_VARIANTS) return null
        val result = LinkedHashSet<List<Path>>()
        for (o in osChoices) for (a in archChoices) for (bits in 0 until (1 shl free.size)) {
            val on = { t: String -> when (t) { o, a -> true; "unix" -> o in UNIX; in OS, in ARCH -> false; else -> free.indexOf(t).let { it >= 0 && (bits shr it) and 1 == 1 } } }
            result += sources.filter { s -> constraints[s]?.eval(on) ?: true }
        }
        return result.toList()
    }

    /** The constrained files of [sel] for a message: `a.kt, b.kt`. */
    fun describe(sel: List<Path>, constraints: Map<Path, BuildConstraint>): String =
        (sel.filter { it in constraints }.joinToString(", ") { it.fileName.toString() }.ifEmpty { "none" })
}
