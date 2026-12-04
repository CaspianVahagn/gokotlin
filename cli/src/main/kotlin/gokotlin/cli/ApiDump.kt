package gokotlin.cli

import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * `gokt api-dump` and `gokt api-check` (P-43, ADR-0030 section 5, decision #13): the exported Go surface of a library, written to `api.txt` and checked against it.
 * The work is done by `gokt-api` (the `bind` module, `go/packages` + `go/types`) over Go files, so it needs no Kotlin and also runs on the distributed tree of `gokt export`;
 * this object finds the tool, builds the project in export mode when it has to, and hands over.
 */
object ApiDump {
    /** What `api-dump` / `api-check` read and write by default, in the project root. */
    const val DEFAULT_FILE = "api.txt"

    /**
     * Runs the command [name] (`api-dump` or `api-check`). Without [dir] the project that contains [cwd] is built first with `--export-check` (a no-op when `gen/` is up to date) and
     * its `gen/` is described; with [dir] that directory is described as it is (a distributed module: no Kotlin sources, no build). [file] is `--out` / `--api`.
     * Returns 0 ok, 1 a difference (check), a project that does not build or packages that do not load, 2 never (usage errors are the caller's).
     */
    fun run(name: String, cwd: Path, dir: String?, file: String?, strict: Boolean, out: PrintStream, err: PrintStream, env: Map<String, String>): Int {
        val root = runCatching { ProjectLayout.findRoot(cwd) }.getOrNull()
        val target: Path
        if (dir == null) {
            val outcome = Gokt.build(cwd, err, env = env, exportCheck = true)
            if (outcome.exitCode != 0) return outcome.exitCode
            target = outcome.layout!!.root.resolve("gen")
        } else {
            target = cwd.resolve(dir).toAbsolutePath().normalize()
            if (!Files.isDirectory(target)) { err.println("gokt: $dir is not a directory"); return 1 }
        }
        val apiFile = cwd.resolve(file ?: (if (dir == null && root != null) root else cwd).resolve(DEFAULT_FILE).toString()).toAbsolutePath().normalize()
        val scratch = if (dir == null && root != null) null else Files.createTempDirectory("gokt-api")
        try {
            val tool = try { find(env, scratch ?: root!!.resolve("build/gokt"), err) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 } ?: return 1
            val args = if (name == "api-dump") listOf("dump", "-dir", target.toString(), "-out", apiFile.toString()) else listOf("check", "-dir", target.toString(), "-api", apiFile.toString()) + (if (strict) listOf("-strict") else emptyList())
            val (code, text) = runTool(tool, args, target, err) ?: return 1
            (if (code == 0) out else err).print(text)
            if (code == 0 && name == "api-dump") out.println("gokt: wrote ${cwd.toAbsolutePath().normalize().relativize(apiFile).toString().ifEmpty { apiFile.toString() }}")
            return if (code == 0) 0 else 1
        } finally {
            scratch?.toFile()?.deleteRecursively()
        }
    }

    /** Runs [tool] with [args] in [dir]: its exit code and stdout (stderr goes to [err]); null when it cannot be started. */
    private fun runTool(tool: Path, args: List<String>, dir: Path, err: PrintStream): Pair<Int, String>? {
        val pb = ProcessBuilder(listOf(tool.toString()) + args).directory(dir.toFile())
        pb.environment()["GOWORK"] = "off"
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        val p = try { pb.start() } catch (e: java.io.IOException) { err.println("gokt: cannot run gokt-api: ${e.message}"); return null }
        val stderr = Thread { p.errorStream.copyTo(err) }.also { it.start() }
        val text = p.inputStream.readAllBytes().decodeToString()
        val code = p.waitFor()
        stderr.join()
        return code to text
    }

    /** `gokt-api dump` of the packages below [target] into [file] (used by `gokt export`, P-44); [work] is where `gokt-api` is built when it has to be. True on success. */
    fun dumpTo(target: Path, file: Path, work: Path, env: Map<String, String>, err: PrintStream): Boolean {
        val tool = try { find(env, work, err) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); null } ?: return false
        val (code, text) = runTool(tool, listOf("dump", "-dir", target.toString(), "-out", file.toString()), target, err) ?: return false
        if (code != 0) err.print(text)
        return code == 0
    }

    /**
     * The `gokt-api` binary: `GOKT_API`, else `gokt-api` next to the `gokt-bind` that `GOKT_BIND` names (the launcher installs both), else built with `go build ./cmd/gokt-api` from the
     * `bind` module (`GOKT_BIND_DIR`, the checkout) into [work]. Null (with a message on [err]) when `go build` fails.
     */
    fun find(env: Map<String, String>, work: Path, err: PrintStream): Path? {
        env["GOKT_API"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) }?.takeIf { Files.isRegularFile(it) }?.let { return it }
        env["GOKT_BIND"]?.takeIf { it.isNotBlank() }?.let { Path.of(it).resolveSibling("gokt-api") }?.takeIf { Files.isRegularFile(it) }?.let { return it }
        val bindDir = (env["GOKT_BIND_DIR"] ?: System.getProperty("gokt.bindDir"))?.takeIf { it.isNotBlank() }?.let { Path.of(it) }
            ?: throw ProjectException("gokt-api is unknown: set GOKT_API to the binary, or GOKT_BIND_DIR to the bind/ directory of the gokotlin checkout (gokt setup installs it with gokt-bind)")
        Files.createDirectories(work)
        val out = work.resolve("gokt-api").toAbsolutePath()
        val pb = ProcessBuilder("go", "build", "-o", out.toString(), "./cmd/gokt-api").directory(bindDir.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"
        val p = try { pb.start() } catch (e: java.io.IOException) { err.println("gokt: cannot run go: ${e.message}. Is Go installed and on PATH?"); return null }
        val text = p.inputStream.readAllBytes().decodeToString()
        if (p.waitFor() != 0) { err.println("gokt: cannot build gokt-api in $bindDir:\n$text"); return null }
        return out
    }
}
