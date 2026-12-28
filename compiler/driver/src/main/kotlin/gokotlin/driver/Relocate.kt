package gokotlin.driver

import gokotlin.goast.ToolEnv
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The copy of a cached library's Go failed: the tool could not be built or run, or it refused a file (a placeholder it cannot place). */
class RelocateException(message: String) : RuntimeException(message)

/**
 * P-198e (ADR-0045 B', rule 3 of "Amended for P-198"): copies the Go files of a library compiled alone (library mode, placeholders [Driver.LIBRARY_IMPORT_PREFIX] and
 * [Driver.LIBRARY_LINE_BASE]) into a program's `gen/`, with the import prefix and the `//line` paths of that program. The rewrite is Go's own: `gokt-relocate`
 * (`compiler/driver/src/main/go/relocate`, Go's parser and go/format, the standard library only), whose source is a resource of this module. It is built with the `go`
 * of the build's PATH on first use into `<cache>/tools/relocate-<key>` (key: the source and that `go` binary), written with a rename like every cache entry, and run
 * once per program build for all library files.
 */
object Relocate {
    /** One Go file of a cache entry: [source] in the entry, [target] in the program's `gen/`, [libraryRoot] the root of its library (its `//line` base). */
    class File(val source: Path, val target: Path, val libraryRoot: Path)

    private const val RESOURCE = "/gokotlin/driver/relocate/main.go"

    /** Built tools of this process by key: a warm compiler checks the file once. */
    private val built = java.util.concurrent.ConcurrentHashMap<String, Path>()

    /**
     * Rewrites [files] for the program at [programRoot] whose library packages are imported below [importPrefix] (`<module>/gen`). [cache] is the library cache (the tool
     * lives there), [env] the environment of the build (PATH finds `go`; null: this process'). A target with unchanged bytes is not written.
     */
    fun copy(files: List<File>, importPrefix: String, programRoot: Path, cache: Path, env: Map<String, String>?) {
        if (files.isEmpty()) return
        val tool = tool(cache, env)
        val job = buildString {
            append("from\t").append(Driver.LIBRARY_IMPORT_PREFIX).append('\n')
            append("linebase\t").append(Driver.LIBRARY_LINE_BASE).append('\n')
            append("prefix\t").append(importPrefix).append('\n')
            append("programroot\t").append(programRoot.toAbsolutePath().normalize()).append('\n')
            for (f in files) append("file\t").append(f.source.toAbsolutePath().normalize()).append('\t').append(f.target.toAbsolutePath().normalize()).append('\t').append(f.libraryRoot.toAbsolutePath().normalize()).append('\n')
        }
        val (code, out) = run(listOf(tool.toString()), null, env, job)
        if (code != 0) throw RelocateException("cannot copy the library's Go into the program: ${out.trim()}")
    }

    /** The source of the tool (the resource). */
    internal val source: String by lazy {
        Relocate::class.java.getResourceAsStream(RESOURCE)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: throw RelocateException("the compiler has no $RESOURCE (a broken toolchain)")
    }

    /** The built tool for [cache], built when it is missing. */
    internal fun tool(cache: Path, env: Map<String, String>?): Path {
        val go = executable("go", env) ?: throw RelocateException("cannot find `go` on PATH: the copy of a library's Go is built with it (Go 1.26 or newer, https://go.dev/dl/)")
        val key = sha256(source + "\n" + fingerprint(go))
        built[cache.toAbsolutePath().normalize().toString() + "\n" + key]?.takeIf { Files.isExecutable(it) }?.let { return it }
        val dir = cache.resolve("tools").resolve("relocate-${key.take(32)}")
        val exe = dir.resolve(if (windows) "gokt-relocate.exe" else "gokt-relocate")
        if (!Files.isExecutable(exe)) {
            Files.createDirectories(dir.parent)
            val tmp = Files.createTempDirectory(dir.parent, "tmp-")
            try {
                Files.writeString(tmp.resolve("go.mod"), "module gokotlin.invalid/relocate\n\ngo 1.22\n")
                Files.writeString(tmp.resolve("main.go"), source)
                val (code, out) = run(listOf(go.toString(), "build", "-trimpath", "-o", tmp.resolve(exe.fileName).toString(), "."), tmp, (env ?: System.getenv()) + mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "CGO_ENABLED" to "0"), null)
                if (code != 0) throw RelocateException("cannot build gokt-relocate with ${go}: ${out.trim()}")
                Files.delete(tmp.resolve("main.go")); Files.delete(tmp.resolve("go.mod"))
                // a directory without a runnable tool (a copy of the project that lost the executable bit, an interrupted store) is replaced
                if (Files.exists(dir) && !Files.isExecutable(exe)) dir.toFile().deleteRecursively()
                try {
                    Files.move(tmp, dir, StandardCopyOption.ATOMIC_MOVE)
                } catch (e: IOException) {
                    // another build stored it first (the directory exists), or the file system moves no directory atomically
                    if (!Files.isExecutable(exe)) try { Files.move(tmp, dir) } catch (e2: IOException) { if (!Files.isExecutable(exe)) throw RelocateException("cannot store gokt-relocate in $dir: ${e2.message}") }
                }
            } finally {
                if (Files.exists(tmp)) tmp.toFile().deleteRecursively()
            }
        }
        built[cache.toAbsolutePath().normalize().toString() + "\n" + key] = exe
        return exe
    }

    private val windows: Boolean = System.getProperty("os.name").lowercase().startsWith("windows")

    /** [name] on the PATH of [env] (or of this process), or null. */
    internal fun executable(name: String, env: Map<String, String>?): Path? {
        val path = (env ?: System.getenv())["PATH"] ?: return null
        val names = if (windows) listOf("$name.exe", name) else listOf(name)
        for (d in path.split(java.io.File.pathSeparator)) {
            if (d.isBlank()) continue
            for (n in names) {
                val p = runCatching { Path.of(d, n) }.getOrNull() ?: continue
                if (Files.isRegularFile(p) && Files.isExecutable(p)) return p.toAbsolutePath().normalize()
            }
        }
        return null
    }

    /** The identity of a binary without running it: its real path, size and modification time (a new Go install changes it). */
    internal fun fingerprint(p: Path): String = runCatching {
        val real = p.toRealPath()
        "$real ${Files.size(real)} ${Files.getLastModifiedTime(real).toMillis()}"
    }.getOrDefault(p.toString())

    private fun run(command: List<String>, dir: Path?, env: Map<String, String>?, stdin: String?): Pair<Int, String> {
        val pb = ToolEnv.apply(ProcessBuilder(ArrayList(command)), env).redirectErrorStream(true)
        if (dir != null) pb.directory(dir.toFile())
        val p = try { pb.start() } catch (e: IOException) { throw RelocateException("cannot run ${command.first()}: ${e.message}") }
        val writer = thread(isDaemon = true) { val _ = runCatching { p.outputStream.use { o -> if (stdin != null) o.write(stdin.toByteArray(Charsets.UTF_8)) } } }
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        if (!p.waitFor(300, TimeUnit.SECONDS)) { p.destroyForcibly(); throw RelocateException("${command.first()} did not finish in 300 s") }
        writer.join()
        return p.exitValue() to out
    }

    internal fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
