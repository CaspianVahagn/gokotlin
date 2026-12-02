package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/** `gokt debug` (S8-08): a scripted Delve client attaches to the headless server and sees the stops at `.kt` lines. */
class DebugTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")
    private val project = repo.resolve("tests/e2e/io_writer")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    @Test
    fun `gokt debug stops at the requested Kotlin line and reports the absolute path of the file (S8-08)`() {
        assumeTrue(Debugger.findDlv() != null, "dlv is not installed: SKIP")
        val log = Captured()
        val built = Gokt.build(project, log.stream, bindDir, debug = true)
        assertEquals(0, built.exitCode, log.toString())
        val layout = built.layout!!
        // the //line directives of a debug build hold absolute paths
        val generated = Files.readString(layout.outDir.resolve("Main.go"))
        assertTrue(generated.contains("//line ${project.toAbsolutePath()}/src/main/kotlin/Main.kt:"), generated.take(600))

        val bin = Debugger.compile(layout, log.stream)
        assertNotNull(bin, log.toString())
        val session = Debugger.start(layout, bin!!, DebugOptions("127.0.0.1:0", listOf("Main.kt:20")), log.stream, log.stream)
        assertNotNull(session, log.toString())
        session!!.use {
            assertEquals(listOf("Main.kt:20"), it.breakpoints)
            assertTrue(Debugger.attachInstructions(it).contains("dlv connect ${it.address}"))
            DelveClient.connect(it.address).use { c ->
                // `val w = Upper(out)` (line 19) has run, `fprintf(w, ...)` (line 20) has not: the stop is the breakpoint
                val stop = c.call("RPCServer.Command", """{"name":"continue"}""")
                assertTrue(stop.ok, stop.raw)
                val (file, line) = stop.stopLocation() ?: error(stop.raw)
                assertEquals(project.toAbsolutePath().resolve("src/main/kotlin/Main.kt").toString(), file)
                assertEquals(20, line)
                // stepping stays on the .kt lines
                val next = c.call("RPCServer.Command", """{"name":"next"}""")
                assertEquals(21, next.stopLocation()?.second, next.raw)
                // a breakpoint set by a client by file and line, as an IDE does
                val set = c.call("RPCServer.CreateBreakpoint", """{"Breakpoint":{"file":${Debugger.jsonString(file)},"line":22}}""")
                assertTrue(set.ok, set.raw)
                val second = c.call("RPCServer.Command", """{"name":"continue"}""")
                assertEquals(22, second.stopLocation()?.second, second.raw)
            }
        }
    }

    @Test
    fun `a breakpoint names exactly one source file with a line`() {
        val layout = ProjectLayout.load(project)
        val (file, line) = Debugger.resolveBreak(layout, "Main.kt:12")
        assertEquals(project.resolve("src/main/kotlin/Main.kt"), file)
        assertEquals(12, line)
        assertThrows(ProjectException::class.java) { Debugger.resolveBreak(layout, "Nope.kt:3") }
        assertThrows(ProjectException::class.java) { Debugger.resolveBreak(layout, "Main.kt") }
        assertThrows(ProjectException::class.java) { Debugger.resolveBreak(layout, "Main.kt:0") }
    }
}
