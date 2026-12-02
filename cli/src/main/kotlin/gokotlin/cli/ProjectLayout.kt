package gokotlin.cli

import gokotlin.driver.PackageTarget
import java.nio.file.Files
import java.nio.file.Path

/** A project problem that the user fixes (no go.mod, two `fun main`, ...): printed as `gokt: <message>`, exit 1. */
class ProjectException(message: String) : RuntimeException(message)

/**
 * The convention of spec 07#gokt-build--gokt-run-s8-01-lite: a Go module (`go.mod`, found from the working directory upwards) with the Kotlin
 * sources in `src/main/kotlin`; the generated Go goes to `gen/`.
 *
 * Packages (S8-02): every Kotlin package is a Go package, `a.b` in `gen/a/b` (import path `<module>/gen/a/b`, package name `b`). A project has at most one
 * program: the Kotlin package of the one file that declares `fun main` is `package main` in `gen/cmd/<name>` (`<name>` is the last segment of the Kotlin package, or of
 * the module path for the default package). Other packages must not use it (Go cannot import `main`), and packages must not depend on each other in a cycle
 * (Go forbids import cycles): both are diagnostics of the driver. Two files with `fun main` are an error, also in different packages. A file without a `package` declaration is only allowed in the program's package.
 */
class ProjectLayout private constructor(
    val root: Path,
    val modulePath: String,
    val sources: List<Path>,
    /** Go package name of the generated files. */
    val goPackage: String,
    /** Directory of the generated files, relative to [root] (`gen/cmd/app`). */
    val genDir: String,
    /** Declared `fun main` in a program, else null. */
    val mainFile: Path?,
    /** The Kotlin package of every source, sorted and distinct. */
    val kotlinPackages: List<String> = emptyList(),
) {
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

    companion object {
        private val PACKAGE = Regex("""^package\s+([\w.`]+)""", RegexOption.MULTILINE)
        private val MAIN = Regex("""^fun\s+main\s*\(""", RegexOption.MULTILINE)

        /** The directory with a `go.mod`, [start] or its nearest parent. */
        fun findRoot(start: Path): Path {
            var dir: Path? = start.toAbsolutePath().normalize()
            while (dir != null) {
                if (Files.isRegularFile(dir.resolve("go.mod"))) return dir
                dir = dir.parent
            }
            throw ProjectException("no go.mod found in $start or any parent directory: run gokt inside a Go module (go mod init <module>)")
        }

        fun load(start: Path): ProjectLayout {
            val root = findRoot(start)
            val module = Files.readAllLines(root.resolve("go.mod")).map { it.trim() }.firstOrNull { it.startsWith("module ") }
                ?.removePrefix("module ")?.trim()?.trim('"') ?: throw ProjectException("${root.resolve("go.mod")} has no module line")
            val srcDir = root.resolve("src/main/kotlin")
            if (!Files.isDirectory(srcDir)) throw ProjectException("no Kotlin sources: $srcDir does not exist")
            val sources = Files.walk(srcDir).use { s -> s.filter { it.toString().endsWith(".kt") && Files.isRegularFile(it) }.sorted().toList() }
            if (sources.isEmpty()) throw ProjectException("no .kt files below $srcDir")

            val texts = sources.associateWith { Files.readString(it) }
            val mains = sources.filter { MAIN.containsMatchIn(texts.getValue(it)) }
            fun pkgOf(f: Path): String = PACKAGE.find(texts.getValue(f))?.groupValues?.get(1)?.replace("`", "").orEmpty()
            fun rel(f: Path) = root.relativize(f).toString()
            if (mains.size > 1) {
                throw ProjectException("several files declare fun main (a project is one program, whatever their Kotlin packages):\n" + mains.joinToString("\n") { "  ${rel(it)}" })
            }
            val packages = sources.map { pkgOf(it) }.distinct().sorted()
            val main = mains.singleOrNull()
            val mainPkg = main?.let { pkgOf(it) }
            packages.firstOrNull { it.isEmpty() && it != mainPkg }?.let {
                throw ProjectException("no package declaration: only the program's package may be the default package, give these files a package (package app):\n" +
                    sources.filter { f -> pkgOf(f).isEmpty() }.joinToString("\n") { "  ${rel(it)}" })
            }
            val layout = if (main != null) {
                val name = mainPkg!!.substringAfterLast('.').ifEmpty { module.substringAfterLast('/') }.let(::goIdent)
                ProjectLayout(root, module, sources, "main", "gen/cmd/$name", main, packages)
            } else {
                val pkg = packages.first()
                ProjectLayout(root, module, sources, goIdent(pkg.substringAfterLast('.')), "gen/" + pkg.replace('.', '/'), null, packages)
            }
            for (f in sources) layout.packageOf[f] = pkgOf(f)
            val dirs = packages.groupBy { layout.target(it).dir }
            dirs.entries.firstOrNull { it.value.size > 1 }?.let { throw ProjectException("the Kotlin packages ${it.value.joinToString { p -> p.ifEmpty { "<default>" } }} are generated into the same directory ${root.relativize(it.key)}") }
            return layout
        }

        private fun goIdent(s: String): String = s.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }.ifEmpty { "app" }
    }
}
