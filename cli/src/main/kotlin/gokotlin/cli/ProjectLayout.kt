package gokotlin.cli

import java.nio.file.Files
import java.nio.file.Path

/** A project problem that the user fixes (no go.mod, two `fun main`, ...): printed as `gokt: <message>`, exit 1. */
class ProjectException(message: String) : RuntimeException(message)

/**
 * The convention of spec 07#gokt-build--gokt-run-s8-01-lite: a Go module (`go.mod`, found from the working directory upwards) with the Kotlin
 * sources in `src/main/kotlin`; the generated Go goes to `gen/`.
 *
 * Lite limits (Q167): all sources become ONE Go package. A program (one file declares `fun main`) is `package main` in `gen/cmd/<name>`; a
 * library (no `fun main`) is the package of its Kotlin package, in `gen/<kotlin package as path>`.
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
) {
    val isProgram: Boolean get() = mainFile != null
    val outDir: Path get() = root.resolve(genDir)

    /** The package that `go run` / `go build` takes: `./gen/cmd/app`. */
    val goTarget: String get() = "./$genDir"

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
                throw ProjectException("several files declare fun main (all sources are one Go package, so only one program per project):\n" + mains.joinToString("\n") { "  ${rel(it)}" })
            }
            if (mains.size == 1) {
                val name = pkgOf(mains[0]).substringAfterLast('.').ifEmpty { module.substringAfterLast('/') }.let(::goIdent)
                return ProjectLayout(root, module, sources, "main", "gen/cmd/$name", mains[0])
            }
            val packages = sources.map { pkgOf(it) }.distinct()
            if (packages.size > 1) throw ProjectException("a library project has one Kotlin package (all sources are one Go package, Q167), found: ${packages.joinToString { it.ifEmpty { "<default>" } }}")
            val pkg = packages.single()
            if (pkg.isEmpty()) throw ProjectException("no fun main and no package declaration: a library needs a Kotlin package (package app)")
            return ProjectLayout(root, module, sources, goIdent(pkg.substringAfterLast('.')), "gen/" + pkg.replace('.', '/'), null)
        }

        private fun goIdent(s: String): String = s.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("").let { if (it.firstOrNull()?.isDigit() == true) "_$it" else it }.ifEmpty { "app" }
    }
}
