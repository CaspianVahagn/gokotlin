package gokotlin.cli

import gokotlin.driver.stubgen.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.PrintStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * `gokt-jvm debug` (S8-08): since P-252c the native `gokt` runs the debug build and Delve (P-252b), the JVM compiles its request. A scripted JSON-RPC client attaches to the
 * headless server and sees the stops at `.kt` lines. The parsing of `--break` and Delve's replies are tested in the launcher (NativeCommandsTest).
 */
class DebugTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")
    private val project = repo.resolve("tests/e2e/io_writer")

    /** A byte sink that can be read while it is written. */
    private class Captured : OutputStream() {
        private val bytes = ByteArrayOutputStream()
        val stream = PrintStream(this, true)
        @Synchronized override fun write(b: Int) = bytes.write(b)
        @Synchronized override fun write(b: ByteArray, off: Int, len: Int) = bytes.write(b, off, len)
        @Synchronized override fun toString(): String = bytes.toString(Charsets.UTF_8)
    }

    /** One request at a time, one reply per line (Delve's JSON-RPC v2 over TCP). */
    private class Client(address: String) : AutoCloseable {
        private val socket = Socket().apply { connect(InetSocketAddress(address.substringBeforeLast(':'), address.substringAfterLast(':').toInt()), 10_000) }
        private val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
        private var id = 0

        fun call(method: String, params: String = "{}"): Map<*, *> {
            id++
            socket.getOutputStream().write("""{"method":"$method","params":[$params],"id":$id}""".toByteArray())
            socket.getOutputStream().flush()
            val line = reader.readLine() ?: error("Delve closed the connection")
            return Json.parse(line) as Map<*, *>
        }

        override fun close() = socket.close()
    }

    /** The file and line of the current thread in the reply of `RPCServer.Command`. */
    private fun stop(reply: Map<*, *>): Pair<String, Int> {
        assertEquals(null, reply["error"], reply.toString())
        val thread = ((reply["result"] as Map<*, *>)["State"] as Map<*, *>)["currentThread"] as Map<*, *>
        return thread["file"] as String to (thread["line"] as Long).toInt()
    }

    private fun hasDlv(): Boolean = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).any { it.isNotEmpty() && Files.isExecutable(Path.of(it, "dlv")) } ||
        Files.isExecutable(Path.of(System.getProperty("user.home"), "go", "bin", "dlv"))

    @Test
    fun `gokt debug stops at the requested Kotlin line and reports the absolute path of the file (S8-08)`() {
        assumeTrue(hasDlv(), "dlv is not installed: SKIP")
        val err = Captured()
        val out = Captured()
        val env = TestBuild.withBind(System.getenv(), bindDir)
        val session = CompletableFuture.supplyAsync {
            Cli.execute(listOf("debug", "--listen", "127.0.0.1:0", "--break", "Main.kt:20"), project, out.stream, err.stream, programOut = out, env = env)
        }
        val listens = Regex("""Delve listens on (\S+) \(program stopped at its entry; breakpoints: Main\.kt:20\)""")
        var address: String? = null
        val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3)
        while (address == null && !session.isDone && System.nanoTime() < deadline) {
            address = listens.find(err.toString())?.groupValues?.get(1)
            if (address == null) Thread.sleep(100)
        }
        assertNotNull(address, "no Delve address: $err\n$out")
        // the //line directives of a debug build hold absolute paths
        val generated = Files.readString(TestBuild.layout(project).outDir.resolve("Main.go"))
        assertTrue(generated.contains("//line ${project.toAbsolutePath()}/src/main/kotlin/Main.kt:"), generated.take(600))
        assertTrue(err.toString().contains("dlv connect $address"), err.toString())
        Client(address!!).use { c ->
            try {
                // `val w = Upper(out)` (line 19) has run, `fprintf(w, ...)` (line 20) has not: the stop is the breakpoint
                val (file, line) = stop(c.call("RPCServer.Command", """{"name":"continue"}"""))
                assertEquals(project.toAbsolutePath().resolve("src/main/kotlin/Main.kt").toString(), file)
                assertEquals(20, line)
                // stepping stays on the .kt lines
                assertEquals(21, stop(c.call("RPCServer.Command", """{"name":"next"}""")).second)
                // a breakpoint set by a client by file and line, as an IDE does
                val set = c.call("RPCServer.CreateBreakpoint", """{"Breakpoint":{"file":"$file","line":22}}""")
                assertEquals(null, set["error"], set.toString())
                assertEquals(22, stop(c.call("RPCServer.Command", """{"name":"continue"}""")).second)
            } finally {
                runCatching { c.call("RPCServer.Detach", """{"Kill":true}""") }
            }
        }
        session.get(1, TimeUnit.MINUTES)
    }
}
