package gokotlin.cli

import gokotlin.driver.WorkerProtocol
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * The warm compiler process of P-49 over its pipe protocol (the Gradle plugin is the real client): several projects, one after the other, in one JVM; the process takes
 * the environment and the directory of every request and none from its own (Q27).
 */
class WorkerMainTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))

    private class Reply(val result: WorkerProtocol.Result, val out: String, val err: String)

    private class Worker(env: Map<String, String>) : AutoCloseable {
        val process: Process = ProcessBuilder(
            Path.of(System.getProperty("java.home")).resolve("bin/java").toString(), "-Xmx1g", "-cp", System.getProperty("java.class.path"), "gokotlin.cli.WorkerMain", "5",
        ).also { it.environment().putAll(env); it.redirectError(ProcessBuilder.Redirect.INHERIT) }.start()
        private val input = DataInputStream(BufferedInputStream(process.inputStream))
        private val output = DataOutputStream(BufferedOutputStream(process.outputStream))
        val hello = WorkerProtocol.readHello(input)

        fun request(args: List<String>, cwd: Path, env: Map<String, String>): Reply {
            WorkerProtocol.writeRequest(output, WorkerProtocol.Request(args, cwd.toString(), env))
            val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
            val r = WorkerProtocol.readResponse(input, { out.write(it) }, { err.write(it) })
            return Reply(r, out.toString(Charsets.UTF_8), err.toString(Charsets.UTF_8))
        }

        override fun close() { output.close(); process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) }
    }

    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { s ->
            s.filter { Files.isRegularFile(it) && it.none { n -> n.toString() == "gen" || n.toString() == "build" } }.forEach { f ->
                val target = to.resolve(from.relativize(f).toString()); Files.createDirectories(target.parent); Files.copy(f, target)
            }
        }
    }

    private fun project(dir: Path, name: String, main: String, yaml: String? = null): Path {
        if (!Files.isDirectory(dir.resolve("rt"))) copyTree(repo.resolve("rt"), dir.resolve("rt"))
        val p = dir.resolve(name)
        copyTree(repo.resolve("tests/cli/hello"), p)
        Files.writeString(p.resolve("go.mod"), Files.readString(p.resolve("go.mod")).replace("../../../rt", "../rt").replace("module example.com/hello", "module example.com/$name"))
        Files.writeString(p.resolve("src/main/kotlin/hello/Main.kt"), main)
        if (yaml != null) Files.writeString(p.resolve("gokt.yaml"), yaml)
        return p
    }

    private val depthTwo = """
        package hello

        import go.net.http.*

        fun main() {
            val pool = Transport().tlsClientConfig!!.rootCAs!!
            println(pool.equal(pool))
        }
    """.trimIndent() + "\n"

    @Test
    fun `projects with their own settings and environment are built one after the other in one process, the process environment is never read (P-49, Q27)`(@TempDir dir: Path) {
        val a = project(dir, "a", depthTwo, "bind:\n  extra: [crypto/x509]\n")
        val b = project(dir, "b", Files.readString(repo.resolve("tests/cli/hello/src/main/kotlin/hello/Main.kt")))
        val base = mapOf("PATH" to System.getenv("PATH").orEmpty(), "HOME" to System.getenv("HOME").orEmpty(), "GOKT_BIND_DIR" to repo.resolve("bind").toString(), "GOWORK" to "off", "GOFLAGS" to "-mod=mod")
        // the worker process itself is started with GOKT_BIND_TRANSITIVE=0: a request that does not carry it must not see it
        Worker(base + ("GOKT_BIND_TRANSITIVE" to "0")).use { w ->
            val first = w.request(listOf("build"), a, base)
            assertEquals(0, first.result.exitCode, first.err)
            assertTrue(Files.readString(a.resolve("gen/cmd/hello/Main.go")).contains(".Equal("), "bind.extra of a's gokt.yaml, transitive on (the variable of the process is not read)")

            val second = w.request(listOf("build"), b, base)
            assertEquals(0, second.result.exitCode, second.err)
            assertTrue(Files.isRegularFile(b.resolve("gen/cmd/hello/Main.go")))
            assertTrue(!Files.exists(b.resolve("build/gokt/bindings/go/crypto")), "nothing of a's settings in b: " + Files.walk(b.resolve("build/gokt/bindings")).use { w -> w.toList().joinToString(" ") } + "\n" + second.err)

            // the environment of the request decides: GOKT_BIND_TRANSITIVE=0 in this one only
            Files.delete(a.resolve("build/gokt/last-build"))
            val off = w.request(listOf("build"), a, base + ("GOKT_BIND_TRANSITIVE" to "0"))
            assertEquals(1, off.result.exitCode, off.err)
            assertTrue(off.err.contains("rootCAs"), off.err)
            val on = w.request(listOf("build"), a, base)
            assertEquals(0, on.result.exitCode, on.err)

            // a project problem is an exit code 1 with the message, a usage error 2, and the process serves on
            val none = w.request(listOf("build"), dir, base)
            assertEquals(1, none.result.exitCode); assertTrue(none.err.contains("no go.mod found"), none.err)
            assertEquals(2, w.request(listOf("nonsense"), a, base).result.exitCode)
            assertEquals(0, w.request(listOf("build"), b, base).result.exitCode)
            assertTrue(w.request(listOf("build"), b, base).err.contains("up to date"), "the no-op skip works in the worker too")
            assertNotEquals(ProcessHandle.current().pid(), w.hello.pid)
            assertTrue(w.process.isAlive)
        }
    }
}
