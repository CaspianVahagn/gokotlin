package gokotlin.cli

import gokotlin.driver.PackageTarget
import gokotlin.driver.ProjectConfig
import gokotlin.driver.SourceFactsCache
import java.nio.file.Files
import java.nio.file.Path

/** A project problem that the user fixes (no go.mod, two `fun main`, ...): printed as `gokt: <message>`, exit 1. */
class ProjectException(message: String) : RuntimeException(message)

/**
 * The convention of spec 07#gokt-build--gokt-run-s8-01-lite: a Go module with the Kotlin sources in `src/main/kotlin` (`source` of `gokt.yaml`); the generated Go goes to `gen/`.
 * P-252c: the native `gokt` finds the project, reads `gokt.yaml` and lists the files (`launcher/src/main/kotlin/Resolve.kt`); a compile request brings them ([CompileRequest]) and
 * this class holds what needs their parse ([of]).
 *
 * Packages (S8-02): every Kotlin package is a Go package, `a.b` in `gen/a/b` (import path `<module>/gen/a/b`, package name `b`). A project has at most one
 * program: the Kotlin package of the one file that declares `fun main` is `package main` in `gen/cmd/<name>` (`<name>` is `program` of `gokt.yaml` when it is set (P-149), else the last
 * segment of the Kotlin package, or of the module path for the default package). Other packages must not use it (Go cannot import `main`), and packages must not depend on each other in a cycle
 * (Go forbids import cycles): both are diagnostics of the driver. Two files with `fun main` are an error, also in different packages. A file without a `package` declaration is only allowed in the program's package.
 *
 * Dependencies (P-145, ADR-0045): the gokotlin libraries of `dependencies:` in `gokt.yaml` ([Library]) are more Kotlin sources of the same program. Their files come last in [sources],
 * [librarySources] tells which they are, their Kotlin packages are generated like the project's own (`genki.dsl` in `gen/genki/dsl`).
 */
class ProjectLayout private constructor(
    val root: Path,
    val modulePath: String,
    /** The Kotlin files that are compiled: `src/main/kotlin`, and with `tests` also the tests, which follow them; the files of the dependencies ([libraries]) come last. */
    val sources: List<Path>,
    /** The part of [sources] that comes from the test directory (`test` of `gokt.yaml`, P-45): empty unless loaded with tests. Sorted. */
    val testSources: List<Path> = emptyList(),
    /** Go package name of the generated files. */
    val goPackage: String,
    /** Directory of the generated files, relative to [root] (`gen/cmd/app`). */
    val genDir: String,
    /** Declared `fun main` in a program, else null. */
    val mainFile: Path?,
    /** The Kotlin package of every source, sorted and distinct. */
    val kotlinPackages: List<String> = emptyList(),
    /** The settings of `gokt.yaml` that the compile reads, as the request gives them ([CompileRequest.config]). */
    val config: ProjectConfig = ProjectConfig(),
    /** The gokotlin libraries of the project (P-145): `path:` ones in the order of `gokt.yaml`, then the module ones by path. Their files are in [sources]. */
    val libraries: List<Library> = emptyList(),
    /** P-252a: the Kotlin files of the test directory that this compile leaves out, as the compile request lists them (the native `gokt` walked the test directory). */
    private val uncompiledTests: List<Path> = emptyList(),
) {
    /** The files of [sources] that belong to a library, not to the project. */
    val librarySources: Set<Path> = libraries.flatMap { it.sources }.toSet()

    /** Every file of a library with the name of the library (`path: ../lib`, `github.com/x/y@v1.2.3`): what the compiler checks `internal` against. */
    val libraryOf: Map<Path, String> = libraries.flatMap { l -> l.sources.map { it to l.name } }.toMap()

    /** The resources directory of each library by name (P-175): where the `@GoEmbed` patterns of its sources are resolved. */
    val libraryResources: Map<String, Path> = libraries.associate { it.name to it.resourcesDir }

    /** `bind.nonNull` of the project and of its libraries (P-160, ADR-0048), merged by the native `gokt` into the request. Sorted, distinct. */
    val bindNonNull: List<String> get() = config.bindNonNull.distinct().sorted()

    /** The files of the project itself: [sources] without the libraries'. */
    val appSources: List<Path> get() = if (librarySources.isEmpty()) sources else sources.filter { it !in librarySources }

    /**
     * P-173: the Kotlin files of the test directory (`test` of `gokt.yaml`) that are not in [sources]: their `import go.*` lines are bound for the IDE, which analyses the tests
     * with the sources (P-45). Empty when the compile includes the tests or there is no test directory. Sorted; listed by the compile request.
     */
    val uncompiledTestFiles: List<Path> get() = uncompiledTests

    val isProgram: Boolean get() = mainFile != null
    val outDir: Path get() = root.resolve(genDir)

    /** The package that `go run` / `go build` takes: `./gen/cmd/app`. */
    val goTarget: String get() = "./$genDir"

    /** The Kotlin package of the program (`fun main`), null for a library. */
    private val mainPackage: String? get() = mainFile?.let { packageOf[it] }
    private val packageOf = HashMap<Path, String>() // lookups only

    /** Where the Kotlin package [kotlin] is generated: the program's package is `main` in [genDir], any other `gen/<path>` (S8-02). */
    fun target(kotlin: String): PackageTarget =
        if (isProgram && kotlin == mainPackage) PackageTarget("$modulePath/$genDir", "main", outDir)
        else PackageTarget("$modulePath/gen/" + kotlin.replace('.', '/'), goIdent(kotlin.substringAfterLast('.')), root.resolve("gen/" + kotlin.replace('.', '/')))

    /**
     * Where the Kotlin package [kotlin] is written by `gokt export` (P-44, ADR-0030 #10): the import path is `<module>/<kotlin package path>` (no `gen/`), the directory is below [root] as
     * given ([dir], the staging directory of the export). The program's package, which an export leaves out, goes to a hidden directory that the export deletes.
     */
    fun exportTarget(kotlin: String, dir: Path): PackageTarget {
        val t = target(kotlin)
        if (isProgram && kotlin == mainPackage) return PackageTarget("$modulePath/cmd/program", "main", dir.resolve(EXPORT_PROGRAM_DIR))
        val rel = kotlin.replace('.', '/')
        return PackageTarget(if (rel.isEmpty()) modulePath else "$modulePath/$rel", t.name, if (rel.isEmpty()) dir else dir.resolve(rel))
    }

    companion object {
        /** The directory below the export staging directory that holds the program package of a project with `fun main`; not exported. */
        const val EXPORT_PROGRAM_DIR = ".program"


        /**
         * The layout of resolved inputs (P-252a): the project at [root] with the Go module [module], its settings [config], its own [mainSources] and [testSources] (sorted) and
         * its [libraries]. What needs the parse of the files is decided here, from [SourceFactsCache]: the program, the Go package of every Kotlin package and the layout checks
         * (several `fun main`, the dependency boundary, a file in the default package, two packages in one directory). The inputs come resolved by the native `gokt` in a
         * compile request ([CompileRequest]), with [uncompiledTests] (the files of the test directory that this compile leaves out).
         */
        fun of(
            root: Path, module: String, config: ProjectConfig, mainSources: List<Path>, testSources: List<Path>, libraries: List<Library>, uncompiledTests: List<Path>,
        ): ProjectLayout {
            val librarySources = libraries.flatMap { it.sources }
            val sources = mainSources + testSources + librarySources

            // P-205: the package, `fun main` and the `go.*` names of each file come from its parse (gokotlin.driver.SourceFacts), not from regexes over its text;
            // P-206 (Q552): kept in build/gokt by content, so only a file that is new or changed is parsed again (an unchanged project creates no IntelliJ application)
            val facts = SourceFactsCache.facts(root.resolve("build/gokt").resolve(SourceFactsCache.FILE), toolchainKey, sources)
            val mains = mainSources.filter { facts.getValue(it).declaresMain }
            fun pkgOf(f: Path): String = facts.getValue(f).packageName
            fun rel(f: Path) = root.relativize(f).toString()
            if (mains.size > 1) {
                throw ProjectException("several files declare fun main (a project is one program, whatever their Kotlin packages):\n" + mains.joinToString("\n") { "  ${rel(it)}" })
            }
            if (libraries.isNotEmpty()) {
                val problems = Dependencies.boundaryProblems(libraries, mainSources + testSources, ::pkgOf, { facts.getValue(it) }, { f -> if (f.startsWith(root)) rel(f) else f.toString() })
                if (problems.isNotEmpty()) throw ProjectException(problems.joinToString("\n"))
            }
            val packages = sources.map { pkgOf(it) }.distinct().sorted()
            val main = mains.singleOrNull()
            val mainPkg = main?.let { pkgOf(it) }
            packages.firstOrNull { it.isEmpty() && it != mainPkg }?.let {
                throw ProjectException("no package declaration: only the program's package may be the default package, give these files a package (package app):\n" +
                    sources.filter { f -> pkgOf(f).isEmpty() }.joinToString("\n") { "  ${rel(it)}" })
            }
            val layout = if (main != null) {
                val name = config.program ?: mainPkg!!.substringAfterLast('.').ifEmpty { module.substringAfterLast('/') }.let(::goIdent)
                ProjectLayout(root, module, sources, testSources, "main", "gen/cmd/$name", main, packages, config, libraries, uncompiledTests)
            } else {
                val pkg = mainSources.map { pkgOf(it) }.distinct().sorted().first() // a package that only has tests does not name the library
                ProjectLayout(root, module, sources, testSources, goIdent(pkg.substringAfterLast('.')), "gen/" + pkg.replace('.', '/'), null, packages, config, libraries, uncompiledTests)
            }
            for (f in sources) layout.packageOf[f] = pkgOf(f)
            val dirs = packages.groupBy { layout.target(it).dir }
            dirs.entries.firstOrNull { it.value.size > 1 }?.let { throw ProjectException("the Kotlin packages ${it.value.joinToString { p -> p.ifEmpty { "<default>" } }} are generated into the same directory ${root.relativize(it.key)}") }
            return layout
        }

        /** What the cached source facts of a project are valid for ([SourceFactsCache]): this toolchain; the class path does not change while the JVM runs. */
        private val toolchainKey: String by lazy { toolchainFingerprint(System.getProperty("java.class.path").orEmpty()) }

        /**
         * The version of gokt and Kotlin and name, size and modification time of every jar (every file below a class directory) of [classPath]: a rebuilt compiler or stdlib
         * changes what the parse gives while the version number stays. Names, not paths: the same toolchain in another place has the same fingerprint.
         */
        internal fun toolchainFingerprint(classPath: String): String {
            val entries = classPath.split(java.io.File.pathSeparator).filter { it.isNotBlank() }.map { Path.of(it) }.flatMap { p ->
                when {
                    Files.isRegularFile(p) -> listOf("${p.fileName} ${Files.size(p)} ${Files.getLastModifiedTime(p).toMillis()}")
                    Files.isDirectory(p) -> Files.walk(p).use { s -> s.filter { Files.isRegularFile(it) }.map { "${p.fileName}/${p.relativize(it)} ${Files.size(it)} ${Files.getLastModifiedTime(it).toMillis()}" }.toList() }
                    else -> emptyList()
                }
            }.sorted()
            return "${BuildInfo.version} ${BuildInfo.kotlin}\n" + entries.joinToString("\n")
        }

        private fun goIdent(s: String): String = s.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }.ifEmpty { "app" }
    }
}
