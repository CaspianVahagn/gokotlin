package gokotlin.tests

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ProcResult(val exit: Int, val stdout: String, val stderr: String, val timedOut: Boolean = false)

/** Thin wrapper over the `go` / `gofmt` binaries on PATH, always in module mode without go.work. */
object GoTool {
    private val ENV = mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOTOOLCHAIN" to "local")

    fun exec(dir: Path, vararg cmd: String, timeoutSeconds: Long = 180): ProcResult = exec(dir, emptyMap(), emptySet(), *cmd, timeoutSeconds = timeoutSeconds)

    /** [exec] with [env] added to the environment of the command and the variables [unset] removed from it (the JDK-less step of P-44). */
    fun exec(dir: Path, env: Map<String, String>, unset: Set<String>, vararg cmd: String, timeoutSeconds: Long = 180): ProcResult {
        val pb = ProcessBuilder(*cmd).directory(dir.toFile())
        pb.environment().putAll(ENV)
        pb.environment().putAll(env)
        pb.environment().keys.removeAll(unset)
        val p = try {
            pb.start()
        } catch (e: java.io.IOException) {
            return ProcResult(127, "", "cannot run '${cmd[0]}': ${e.message}. Is Go installed and on PATH?")
        }
        p.outputStream.close()
        var err = ""
        val errReader = thread(isDaemon = true) { err = p.errorStream.readBytes().toString(Charsets.UTF_8) }
        var out = ""
        val outReader = thread(isDaemon = true) { out = p.inputStream.readBytes().toString(Charsets.UTF_8) }
        val finished = p.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) p.destroyForcibly().waitFor()
        outReader.join(); errReader.join()
        return ProcResult(if (finished) p.exitValue() else -1, out, err, !finished)
    }

    /** Files that `gofmt -l` would rewrite; empty list = formatted. */
    fun gofmtList(dir: Path, files: List<Path>): ProcResult = exec(dir, "gofmt", "-l", *files.map { f -> if (f.isAbsolute) dir.toAbsolutePath().relativize(f.toAbsolutePath()).toString() else dir.relativize(f).toString() }.toTypedArray())

    fun vet(dir: Path, all: Boolean = false): ProcResult = exec(dir, "go", "vet", if (all) "./..." else ".")

    /**
     * The program of the package in [dir], with what `go run .` shows: a failed build is the result of `go build`; a program that ends with another code than 0 gives exit 1 and
     * `exit status N` as the last line of stderr. With [race] both get `-race` (a case with a `<name>.race` marker file, S5-06: a DATA RACE report fails the run).
     * Not `go run` itself (P-834): since Go 1.24 it keeps every linked program in the build cache. The binary is built into `[dir]/_run` (a `_` directory: `./...` leaves it out)
     * with the flags of `go run` (no symbols, no DWARF, no VCS stamp) and deleted afterwards. [timeoutSeconds] holds for the build and for the program, each.
     */
    fun run(dir: Path, race: Boolean = false, timeoutSeconds: Long = 180): ProcResult {
        val out = dir.toAbsolutePath().resolve("_run")
        out.toFile().deleteRecursively()
        Files.createDirectories(out)
        try {
            val flags = listOfNotNull("-race".takeIf { race }, "-buildvcs=false", "-gcflags=-dwarf=false", "-ldflags=-s -w")
            // `-o <directory>/`: a package that is not `main` is an error, as for `go run`
            val build = exec(dir, "go", "build", *flags.toTypedArray(), "-o", "$out/", ".", timeoutSeconds = timeoutSeconds)
            if (build.exit != 0) return build
            val program = Files.list(out).use { it.findFirst().get() }
            val r = exec(dir, program.toString(), timeoutSeconds = timeoutSeconds)
            if (r.timedOut || r.exit == 0) return r
            return ProcResult(1, r.stdout, r.stderr + "exit status ${r.exit}\n")
        } finally {
            out.toFile().deleteRecursively()
        }
    }

    /** `go test -count=1 -v .`; with [race] `-race` (P-45: a case with a `<name>.test` marker runs its `_test.go` files instead of the program). */
    fun test(dir: Path, race: Boolean = false): ProcResult =
        if (race) exec(dir, "go", "test", "-count=1", "-v", "-race", ".") else exec(dir, "go", "test", "-count=1", "-v", ".")

    /** `go build -gcflags=-m` of the package in [dir] (P-331): the compiler's inlining and escape-analysis decisions, on stderr; the binary goes to the temp dir. */
    fun escapes(dir: Path): ProcResult {
        val bin = java.io.File.createTempFile("gokt-escape", ".bin")
        try {
            return exec(dir, "go", "build", "-gcflags=-m", "-o", bin.path, ".")
        } finally {
            bin.delete()
        }
    }

    fun buildDebug(dir: Path, output: String): ProcResult = exec(dir, "go", "build", "-gcflags=all=-N -l", "-o", output, ".")

    /** `dlv` from PATH, else `$(go env GOPATH)/bin/dlv`; null when neither exists (the debug stage is then SKIPped, never passed). */
    fun findDlv(): String? {
        System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).filter { it.isNotEmpty() }
            .map { java.io.File(it, "dlv") }.firstOrNull { it.isFile && it.canExecute() }?.let { return it.path }
        val gopath = exec(Path.of("."), "go", "env", "GOPATH").takeIf { it.exit == 0 }?.stdout?.trim().orEmpty()
        return gopath.split(java.io.File.pathSeparator).filter { it.isNotEmpty() }
            .map { java.io.File(it, "bin/dlv") }.firstOrNull { it.isFile && it.canExecute() }?.path
    }

    private val ANSI = Regex("\u001B\\[[0-9;]*m")

    /** Runs `dlv exec <binary> --init <script>` in [dir]; the transcript (stdout then stderr) has ANSI colours removed. */
    fun dlv(dlv: String, dir: Path, binary: String, script: Path): ProcResult {
        val r = exec(dir, dlv, "exec", binary, "--init", script.toAbsolutePath().toString(), "--allow-non-terminal-interactive=true", timeoutSeconds = 90)
        return ProcResult(r.exit, r.stdout.replace(ANSI, ""), r.stderr.replace(ANSI, ""), r.timedOut)
    }
}
