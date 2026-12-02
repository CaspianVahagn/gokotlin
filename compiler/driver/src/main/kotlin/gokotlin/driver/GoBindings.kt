package gokotlin.driver

import gokotlin.driver.stubgen.StubGenerator
import java.nio.file.Files
import java.nio.file.Path

/**
 * The Go bindings of a golden case (S5-07): the Go packages that its sources import (`import go.os.*`), bound with the real `gokt-bind` through the
 * [BindingCache] and turned into Kotlin stubs by [StubGenerator], which `Driver.compile(..., stubs = ...)` hands to the frontend. Only the standard
 * library is bound: the cases are offline and need no `go.mod` of their own beyond an empty module.
 *
 * [workDir] holds the built `gokt-bind`, the cache and the generated stubs (`<workDir>/bindings/<case>`); [bindDir] is the `bind` module of the repository.
 */
class GoBindings(private val bindDir: Path, private val workDir: Path) {
    private class Proc(val exit: Int, val stdout: String, val stderr: String)

    /** Runs a Go tool in [dir], module mode without a workspace. */
    private fun go(dir: Path, vararg cmd: String): Proc {
        val pb = ProcessBuilder(*cmd).directory(dir.toFile())
        pb.environment().putAll(mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOTOOLCHAIN" to "local"))
        val p = try { pb.start() } catch (e: java.io.IOException) { return Proc(127, "", "cannot run '${cmd[0]}': ${e.message}. Is Go installed and on PATH?") }
        p.outputStream.close()
        var err = ""
        val errReader = kotlin.concurrent.thread(isDaemon = true) { err = p.errorStream.readBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val exit = p.waitFor()
        errReader.join()
        return Proc(exit, out, err)
    }

    private val lock = Any()
    private var binary: Path? = null
    private var std: Set<String>? = null

    /** The stub files for the Go packages that [sources] import, empty when they import none. */
    fun stubsFor(case: String, sources: List<Path>): List<Path> {
        val packages = sources.flatMap { importedPackages(Files.readString(it)) }.distinct().sorted()
        if (packages.isEmpty()) return emptyList()
        synchronized(lock) {
            val module = workDir.resolve("module")
            Files.createDirectories(module)
            val goMod = module.resolve("go.mod")
            if (!Files.isRegularFile(goMod)) Files.writeString(goMod, "module goldencase\n\ngo 1.27\n")
            val cache = BindingCache(workDir.resolve("cache"), BindRunner(binary = bindBinary()), BindingCache.Companion::goToolchainVersion, log = {})
            val json = cache.bind(module, packages)
            return StubGenerator.generate(json, workDir.resolve("bindings").resolve(case))
        }
    }

    /** The Go import paths named by the `import go.<path>` lines of [source]; a package that is not part of the standard library is a failure (offline cases). */
    fun importedPackages(source: String): List<String> =
        IMPORT.findAll(source).mapNotNull { m -> resolve(m.groupValues[1].split('.')) }.toList()

    private fun resolve(segments: List<String>): String? {
        val std = standardPackages()
        for (n in segments.size downTo 1) {
            val candidate = segments.take(n).joinToString("/")
            if (candidate in std) return candidate
        }
        return null
    }

    private fun standardPackages(): Set<String> = std ?: synchronized(lock) {
        std ?: run {
            Files.createDirectories(workDir)
            val r = go(workDir, "go", "list", "std")
            check(r.exit == 0) { "go list std failed: ${r.stderr}" }
            r.stdout.lines().filter { it.isNotBlank() && !it.startsWith("vendor/") && "/internal" !in it && !it.startsWith("internal/") }.toSet().also { std = it }
        }
    }

    private fun bindBinary(): Path = binary ?: run {
        Files.createDirectories(workDir)
        val out = workDir.resolve("gokt-bind").toAbsolutePath()
        val r = go(bindDir, "go", "build", "-o", out.toString(), ".")
        check(r.exit == 0) { "cannot build gokt-bind in $bindDir:\n${r.stderr}${r.stdout}" }
        out.also { binary = it }
    }

    private companion object {
        val IMPORT = Regex("""^import\s+go\.([\w.`]+?)(?:\.\*)?\s*$""", RegexOption.MULTILINE)
    }
}
