package gokotlin.cli

import gokotlin.driver.SourceFacts
import java.nio.file.Path
import java.util.TreeMap

/**
 * A gokotlin library of the dependency graph (P-145, ADR-0045): a gokotlin project without `fun main` whose Kotlin sources are compiled with the project that depends on it.
 * [name] is how messages name it: `path: ../lib`, or `github.com/x/y@v1.2.3` for a Go module. The native `gokt` resolves the graph (`launcher/src/main/kotlin/Resolve.kt`, P-252a)
 * and lists the libraries in the compile request; this is what the compile reads of them.
 */
class Library(
    val name: String,
    /** The Go module path of the library (the `module` line of its `go.mod`). */
    val module: String,
    /** The resolved version of a module dependency, null for a `path:` one. */
    val version: String?,
    /** The directory of the library project (where its `go.mod` and `gokt.yaml` are); for a module dependency a directory of the Go module cache (read-only). */
    val dir: Path,
    /** `source` of its `gokt.yaml`, resolved against [dir]. */
    val sourceDir: Path,
    /** The `.kt` files below [sourceDir], sorted. Its tests are not part of it. */
    val sources: List<Path>,
    /** Its `src/main/resources` (P-175): the `@GoEmbed` patterns of its sources are resolved here, and the matched files go next to its packages in the project's `gen/`. */
    val resourcesDir: Path,
) {
    val isPath: Boolean get() = version == null
}

/** The rules of the dependency boundary that need the parse of the sources (ADR-0045 #5); the graph itself is the native `gokt`'s. */
object Dependencies {
    /**
     * The problems of the dependency boundary that need only the sources: a library with `fun main`, a Kotlin package declared in two of the project and its libraries, and a
     * `import go.<module>` of a Go module that is also a gokotlin dependency (two copies of its types otherwise). [appSources] are the files of the project (with its tests), [packageOf]
     * the Kotlin package of every file of the project and the libraries, [facts] what its parse holds (P-205: `fun main` and the `go.*` names from the tree, not from the
     * text), [rel] shows a file. Empty when all is fine.
     */
    fun boundaryProblems(
        libraries: List<Library>, appSources: List<Path>, packageOf: (Path) -> String, facts: (Path) -> SourceFacts, rel: (Path) -> String,
    ): List<String> {
        val problems = ArrayList<String>()
        for (lib in libraries) {
            lib.sources.firstOrNull { facts(it).declaresMain }?.let {
                problems += "${lib.name}: ${rel(it)} declares fun main: a dependency is a library, a project with a program cannot be one"
            }
        }
        // a Kotlin package in two of {project, libraries}
        val owners = TreeMap<String, ArrayList<Pair<String, Path>>>()
        for (f in appSources) owners.getOrPut(packageOf(f)) { ArrayList() }.let { l -> if (l.none { it.first == "the project" }) l += "the project" to f }
        for (lib in libraries) for (f in lib.sources) owners.getOrPut(packageOf(f)) { ArrayList() }.let { l -> if (l.none { it.first == lib.name }) l += lib.name to f }
        for ((pkg, where) in owners) if (where.size > 1) {
            problems += "the Kotlin package ${pkg.ifEmpty { "<default>" }} is declared in " + where.joinToString(" and in ") { (who, f) -> "$who (${rel(f)})" } +
                ": each Kotlin package must belong to one of the project and its dependencies (rename a package)"
        }
        // import go.<library module>
        val dotted = libraries.associateWith { dottedOf(it.module) }
        for (f in appSources + libraries.flatMap { it.sources }) {
            for (g in facts(f).goNames) {
                val name = g.path.joinToString(".")
                for ((lib, d) in dotted) if (name == d || name.startsWith("$d.")) {
                    problems += if (g.isImport) {
                        "${rel(f)}:${g.line}:${g.column}: error: 'import go.$name' is a Go import of ${lib.module}, which is a gokotlin dependency (${lib.name}): use its Kotlin API (import its Kotlin packages), a Go import would be a second copy of its types"
                    } else {
                        "${rel(f)}:${g.line}:${g.column}: error: 'go.$name' names a Go package of ${lib.module}, which is a gokotlin dependency (${lib.name}): use its Kotlin API (import its Kotlin packages), a Go name would be a second copy of its types"
                    }
                    break
                }
            }
        }
        return problems
    }

    /** `github.com/x/y-z` as the Kotlin name of its stub package: `github.com.x.y_z` ([sanitize] per dot-separated part, as the native `gokt` names the stub packages). */
    private fun dottedOf(module: String): String = module.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { sanitize(it) } }

    /**
     * A part of a Go import path as a Kotlin name: characters that are not allowed in an identifier become `_`, a leading digit gets a `_` in front (the stub generator's
     * `NameMapper.sanitize`, P-260: kept here, its only JVM user; the native one is `stubSanitize` of `launcher/src/main/kotlin/StubTypes.kt`).
     */
    internal fun sanitize(part: String): String {
        val s = part.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
        return if (s.isEmpty() || s[0].isDigit()) "_$s" else s
    }
}
