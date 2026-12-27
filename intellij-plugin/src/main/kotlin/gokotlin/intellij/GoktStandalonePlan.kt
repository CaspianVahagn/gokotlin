package gokotlin.intellij

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** P-683: the decisions and texts for gokotlin directories without Gradle, free of the IDE (GoktStandalonePlanTest). */
object GoktStandalonePlan {
    /** What the analysis reads of a work directory: the lists of `gokt bind --out`. [libraries] are the source directories of the `dependencies:`. */
    class Sources(val own: List<GoktRoot>, val libraries: List<Path>)

    /** The lists in [out]; null when no `gokt bind --out` succeeded there yet. A line that names no existing directory is left out. */
    fun sources(out: Path): Sources? {
        val own = lines(out.resolve("sources.txt")) ?: return null
        return Sources(
            own.mapNotNull { line -> directory(line.substringAfter('\t', ""))?.let { GoktRoot(it, test = line.substringBefore('\t') != "main") } },
            lines(out.resolve("dependencies.txt")).orEmpty().mapNotNull(::directory),
        )
    }

    private fun lines(file: Path): List<String>? = try { if (Files.isRegularFile(file)) Files.readAllLines(file).filter { it.isNotBlank() } else null } catch (_: IOException) { null }

    private fun directory(text: String): Path? = runCatching { Path.of(text) }.getOrNull()?.takeIf { it.isAbsolute && Files.isDirectory(it) }

    /**
     * The module of the gokotlin directory [dir] (its real path [real]) named [name] from the work directory [out], whose lists are [sources]. The files are named as the IDE sees
     * them, below [dir], not below [real] (a project opened through a link). A library whose sources are a module's already ([ownerModule] by name, [ownerSpec] another directory
     * of the plugin) becomes a dependency on that module: a content root of ours in it would take its files away (the deepest content root owns a file).
     */
    fun spec(name: String, dir: Path, real: Path, out: Path, sources: Sources, ownerModule: (Path) -> String?, ownerSpec: (Path) -> String?): GoktModuleSpec {
        fun seen(p: Path): Path = seen(dir, real, p)
        val roots = sources.own.map { it.copy(path = seen(it.path)) }.toMutableList()
        val modules = linkedSetOf<String>()
        val specs = linkedSetOf<String>()
        for (library in sources.libraries) {
            val module = ownerModule(library)
            val other = ownerSpec(library)?.takeIf { it != name }
            if (module != null) modules += module else if (other != null) specs += other else roots += GoktRoot(seen(library))
        }
        listOf("bindings", "stdlib").map { out.resolve(it) }.filter { Files.isDirectory(it) }.mapTo(roots) { GoktRoot(it) }
        return GoktModuleSpec(name, roots.distinctBy { it.path }, modules.toList(), specs.toList())
    }

    /** [path] as the IDE names it: below [dir], not below its real path [real]. */
    fun seen(dir: Path, real: Path, path: Path): Path = if (path.startsWith(real)) dir.resolve(real.relativize(path)) else path

    /** `.genki` -> `gokt-genki`, `tools/x` -> `gokt-tools-x`: the wish for a module name of the directory [dir] of the project [base]. */
    fun moduleName(base: Path, dir: Path): String {
        val words = (if (dir == base) dir.fileName else base.relativize(dir))?.toString().orEmpty().split(Regex("[^\\p{L}\\p{N}_]+")).filter { it.isNotEmpty() }
        return (listOf("gokt") + words).joinToString("-").take(100)
    }

    /**
     * How messages name the directory [dir] of the project [base]. A directory name is text of the repository: control characters go, a long one is cut; whoever puts it into HTML
     * escapes it ([html]).
     */
    fun label(base: Path, dir: Path): String {
        val text = (if (dir == base) dir.fileName ?: dir else base.relativize(dir)).toString().map { if (it.isISOControl()) ' ' else it }.joinToString("")
        return if (text.length <= MAX_LABEL) text else text.take(MAX_LABEL / 2) + "..." + text.takeLast(MAX_LABEL / 2)
    }

    /** [text] as HTML that shows exactly it, line breaks kept. */
    fun html(text: String): String = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;").replace("\n", "<br>")

    /** The text for a `gokt bind --out` that failed with [exit] and [stderr], as plain text; [gokt] is the executable. */
    fun problem(exit: Int, stderr: String, gokt: String): String {
        // exit 2 and "unknown option '--out' for gokt bind": a gokt from before P-682
        if (exit == 2 && "unknown option" in stderr && "--out" in stderr) {
            return "$gokt is too old for this: it does not know `gokt bind --out`. Update it (${GoktTools.fix(GoktTools.GOKT)}), or name another one in Settings | Tools | gokotlin."
        }
        val lines = stderr.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
        val shown = lines.takeLast(MAX_LINES).joinToString("\n") { if (it.length <= MAX_LINE) it else it.take(MAX_LINE) + "..." }
        return (if (lines.size > MAX_LINES) "...\n" else "") + shown.ifEmpty { "gokt bind ended with exit code $exit." }
    }

    private const val MAX_LABEL = 80
    private const val MAX_LINES = 8
    private const val MAX_LINE = 300
}
