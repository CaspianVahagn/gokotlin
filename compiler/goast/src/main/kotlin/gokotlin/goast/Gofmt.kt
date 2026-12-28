package gokotlin.goast

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** gofmt failed (syntax error in the input, non-zero exit) or could not be started. */
class GofmtException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Runs the `gofmt` binary found on PATH: source on stdin, formatted source from stdout. */
/** [env] is the environment of the process (null: inherited), see [ToolEnv]. */
class Gofmt(private val executable: String = "gofmt", private val timeoutSeconds: Long = 60, private val env: Map<String, String>? = null) {
    fun format(source: String): String {
        val process = try {
            ToolEnv.apply(ProcessBuilder(executable), env).start()
        } catch (e: IOException) {
            throw GofmtException("cannot run '$executable': binary not found on PATH or not executable (${e.message}). Install Go and make sure `gofmt` is on PATH.", e)
        }
        // Feed stdin and drain stderr on helper threads so a full pipe can never deadlock us.
        val writer = thread(isDaemon = true) {
            val _ = runCatching { process.outputStream.use { it.write(source.toByteArray(Charsets.UTF_8)) } } // gofmt may end before it has read all: its exit code tells
        }
        var err = ""
        val errReader = thread(isDaemon = true) { err = process.errorStream.readBytes().toString(Charsets.UTF_8) }
        val out = process.inputStream.readBytes().toString(Charsets.UTF_8)
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw GofmtException("gofmt timed out after ${timeoutSeconds}s")
        }
        writer.join(); errReader.join()
        if (process.exitValue() != 0) throw GofmtException("gofmt failed (exit ${process.exitValue()}):\n$err")
        return out
    }

    companion object {
        fun format(source: String): String = Gofmt().format(source)
    }
}
