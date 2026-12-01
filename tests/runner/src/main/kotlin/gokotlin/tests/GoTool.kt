package gokotlin.tests

import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ProcResult(val exit: Int, val stdout: String, val stderr: String, val timedOut: Boolean = false)

/** Thin wrapper over the `go` / `gofmt` binaries on PATH, always in module mode without go.work. */
object GoTool {
    private val ENV = mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOTOOLCHAIN" to "local")

    fun exec(dir: Path, vararg cmd: String, timeoutSeconds: Long = 180): ProcResult {
        val pb = ProcessBuilder(*cmd).directory(dir.toFile())
        pb.environment().putAll(ENV)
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
    fun gofmtList(dir: Path, files: List<Path>): ProcResult = exec(dir, "gofmt", "-l", *files.map { it.fileName.toString() }.toTypedArray())

    fun vet(dir: Path): ProcResult = exec(dir, "go", "vet", ".")

    fun run(dir: Path): ProcResult = exec(dir, "go", "run", ".")
}
