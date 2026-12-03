package gokotlin.cli

import gokotlin.driver.Driver
import gokotlin.driver.GoBindings
import gokotlin.driver.LinePaths
import java.io.PrintStream
import java.nio.file.Path
import kotlin.system.exitProcess

/** Result of [Gokt.build]: exit code 0 ok, 1 project or compile errors (already printed to the err stream). */
class BuildOutcome(val exitCode: Int, val layout: ProjectLayout?, /** True when no input changed since the last build and `gen/` is intact: nothing was compiled (P-04). */ val skipped: Boolean = false)

/** The build API of `gokt`; the CLI and the e2e runner (S5-10) call it in process. */
object Gokt {
    /**
     * Compiles the Kotlin project that contains [cwd] into its `gen/` directory: binds the Go packages that the sources import (cached below
     * `build/gokt`), generates the stubs, compiles, writes the Go files. Diagnostics and the `bind cache hit|miss` lines go to [err]. With [debug] (S8-08) the `//line`
     * directives hold absolute paths (Delve and an IDE open the `.kt` from there); such files are machine specific and never committed.
     *
     * P-04: a successful build records a [BuildDigest] of its inputs; when the next build finds the same digest and an untouched `gen/` it does nothing (exit 0, [BuildOutcome.skipped],
     * no go build or vet either). [noCache] builds regardless. [bindTransitive] is `bind.transitive` (P-19); the default reads `GOKT_BIND_TRANSITIVE`.
     */
    fun build(
        cwd: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir(), debug: Boolean = false,
        noCache: Boolean = false, bindTransitive: Boolean = defaultBindTransitive(),
    ): BuildOutcome {
        val layout = try { ProjectLayout.load(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return BuildOutcome(1, null) }
        val work = layout.root.resolve("build/gokt")
        val gen = layout.root.resolve("gen")
        val before = try { BuildDigest.compute(layout, debug, bindTransitive) } catch (e: java.io.IOException) { null }
        if (!noCache && before != null && BuildDigest.upToDate(work, before, gen)) {
            err.println("gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)")
            return BuildOutcome(0, layout, skipped = true)
        }
        BuildDigest.forget(work)
        val bindings = GoBindings(bindDir, work, layout.root, bindTransitive) { err.println("gokt: $it") }
        val stubs = try {
            val blank = bindings.blankImportProblems(layout.sources, layout.root)
            if (blank.isNotEmpty()) { blank.forEach(err::println); return BuildOutcome(1, layout) }
            bindings.stubsFor("", layout.sources)
        } catch (e: Exception) {
            err.println("gokt: cannot bind the Go packages: ${e.message}"); return BuildOutcome(1, layout)
        }
        layout.root.resolve("gen").toFile().deleteRecursively()
        val result = Driver.compile(layout.sources, layout.outDir, layout.root, stubs = stubs, packageName = layout.goPackage, packages = layout::target, linePaths = if (debug) LinePaths.ABSOLUTE else LinePaths.RELATIVE)
        result.diagnostics.forEach(err::println)
        result.internalError?.let(err::println)
        if (!result.ok) {
            layout.root.resolve("gen").toFile().deleteRecursively()
            return BuildOutcome(if (result.exitCode == 1) 1 else 2, layout)
        }
        // go list may have completed go.mod and go.sum (-mod=mod): record the inputs as they are now, unless the sources moved during the build
        runCatching {
            val after = BuildDigest.compute(layout, debug, bindTransitive)
            if (before != null && after.parts["sources"] == before.parts["sources"]) BuildDigest.store(work, after, gen)
        }
        return BuildOutcome(0, layout)
    }

    /**
     * `gokt stubs` (S8-03): writes the Go binding stubs of the project that contains [cwd] (the same files `build` hands to the frontend) without compiling,
     * so that an IDE sees the `go.*` packages. Returns the directory that holds `go/` (a source root), `build/gokt/bindings` of the project, or null on failure.
     */
    fun stubs(cwd: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir(), bindTransitive: Boolean = defaultBindTransitive()): Path? {
        val layout = try { ProjectLayout.load(cwd) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return null }
        return stubsOf(layout.sources, layout.root.resolve("build/gokt"), layout.root, err, bindDir, bindTransitive)
    }

    /** The stubs of loose sources (the repository's golden cases, which have no go.mod): the offline standard-library module below [work]. */
    fun stubs(sourceDirs: List<Path>, work: Path, err: PrintStream = System.err, bindDir: Path = defaultBindDir(), bindTransitive: Boolean = defaultBindTransitive()): Path? {
        val sources = sourceDirs.flatMap { d -> java.nio.file.Files.walk(d).use { s -> s.filter { it.toString().endsWith(".kt") && java.nio.file.Files.isRegularFile(it) }.sorted().toList() } }
        return stubsOf(sources, work, null, err, bindDir, bindTransitive)
    }

    private fun stubsOf(sources: List<Path>, work: Path, moduleDir: Path?, err: PrintStream, bindDir: Path, bindTransitive: Boolean): Path? = try {
        GoBindings(bindDir, work, moduleDir, bindTransitive) { err.println("gokt: $it") }.stubsFor("", sources)
        work.resolve("bindings").also { java.nio.file.Files.createDirectories(it) }
    } catch (e: Exception) {
        err.println("gokt: cannot bind the Go packages: ${e.message}"); null
    }

    /** `go run ./gen/cmd/<main> args`, stdio inherited (the program's stdout goes to [stdout] when given); returns the exit code of the program. */
    fun run(layout: ProjectLayout, args: List<String>, err: PrintStream = System.err, stdout: java.io.OutputStream? = null): Int {
        if (!layout.isProgram) { err.println("gokt: nothing to run: no file declares fun main"); return 1 }
        val pb = ProcessBuilder(listOf("go", "run", layout.goTarget) + args).directory(layout.root.toFile()).redirectInput(ProcessBuilder.Redirect.INHERIT).redirectError(ProcessBuilder.Redirect.INHERIT)
        if (stdout == null) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        pb.environment().putIfAbsent("GOWORK", "off")
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        return try {
            val p = pb.start()
            if (stdout != null) p.inputStream.copyTo(stdout)
            p.waitFor()
        } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); 127 }
    }

    /** `bind.transitive` unless the command line says otherwise: on, except `GOKT_BIND_TRANSITIVE=0` (P-19, Q220). */
    fun defaultBindTransitive(): Boolean = System.getenv("GOKT_BIND_TRANSITIVE") != "0"

    fun defaultBindDir(): Path {
        val p = System.getenv("GOKT_BIND_DIR") ?: System.getProperty("gokt.bindDir")
        // a prebuilt gokt-bind (GOKT_BIND, set by the Gradle plugin) needs no bind sources; the path is then never read
        ?: System.getenv("GOKT_BIND")?.takeIf { it.isNotBlank() && java.io.File(it).isFile }?.let { return Path.of("") }
        ?: throw ProjectException("the bind module is unknown: set GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout")
        return Path.of(p)
    }
}

fun main(args: Array<String>) {
    exitProcess(Cli.execute(args.toList()))
}
