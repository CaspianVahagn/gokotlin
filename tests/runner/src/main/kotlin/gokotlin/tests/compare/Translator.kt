package gokotlin.tests.compare

import gokotlin.driver.Driver
import gokotlin.driver.PackageTarget
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The compiler in a process of its own, which stays for the next compile: one that does not end is killed ([compile] returns null) and does not take the comparison with it.
 */
class Translator(private val work: Path) : AutoCloseable {
    /** The exit code of [Driver.compile], its diagnostics and its internal error. */
    class Result(val exit: Int, val diagnostics: List<String>, val internal: String)

    private var process: Process? = null

    /** Compiles the packages [names] of [src] into [out], where nothing else stays; null when it takes more than [seconds]. */
    fun compile(names: List<String>, src: Path, out: Path, prod: Boolean, seconds: Long): Result? {
        val p = process?.takeIf { it.isAlive } ?: ProcessBuilder(java(), "-Xmx3g", "-Xss16m", "-cp", System.getProperty("java.class.path"), Translator::class.java.name)
            .directory(work.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start().also { process = it }
        val answer = CompletableFuture.supplyAsync {
            DataOutputStream(p.outputStream.buffered()).run { writeBoolean(prod); text(src.toString()); text(out.toString()); texts(names); flush() }
            DataInputStream(p.inputStream).run { Result(readInt(), texts(), text()) }
        }
        return try {
            answer.get(seconds, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            close()
            null
        }
    }

    override fun close() { process?.destroyForcibly()?.waitFor(); process = null }

    companion object {
        const val MODULE = "compared"

        fun java() = Path.of(System.getProperty("java.home"), "bin", "java").toString()

        private fun DataOutputStream.text(s: String) = s.toByteArray().let { writeInt(it.size); write(it) }
        private fun DataOutputStream.texts(all: List<String>) { writeInt(all.size); all.forEach { text(it) } }
        private fun DataInputStream.text() = String(readNBytes(readInt()))
        private fun DataInputStream.texts() = List(readInt()) { text() }

        /** The child: one compile for each request, until the parent closes the input. */
        @JvmStatic
        fun main(args: Array<String>) {
            val requests = DataInputStream(System.`in`)
            val answers = DataOutputStream(java.io.FileOutputStream(java.io.FileDescriptor.out).buffered())
            System.setOut(System.err)
            while (true) {
                val prod = try { requests.readBoolean() } catch (_: EOFException) { return }
                val src = Path.of(requests.text())
                val out = Path.of(requests.text())
                val names = requests.texts()
                out.toFile().listFiles()?.forEach { it.deleteRecursively() }
                val r = try {
                    Driver.compile(names.map { src.resolve("$it.kt") }, out, src, packages = { PackageTarget("$MODULE/$it", it, out.resolve(it)) }, closedWorld = prod)
                        .let { Result(it.exitCode, it.diagnostics, it.internalError.orEmpty()) }
                } catch (e: Throwable) {
                    Result(2, emptyList(), "$e\n" + e.stackTrace.take(6).joinToString("\n"))
                }
                answers.run { writeInt(r.exit); texts(r.diagnostics); text(r.internal); flush() }
            }
        }
    }
}
