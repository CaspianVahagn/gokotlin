package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * S8-09, scripted and headless like `cli/.../DebugTest.kt`: the plugin's own Delve client and control loop against a real `gokt debug` of `tests/e2e/io_writer`.
 * Skipped without `dlv` / `go` or without an installed gokt (`./gradlew :cli:installDist`).
 */
class DelveSessionTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val project = repo.resolve("tests/e2e/io_writer")
    private val mainKt = project.resolve("src/main/kotlin/Main.kt").toAbsolutePath().toString()

    private sealed class Event {
        class Stopped(val stop: DelveStop) : Event()
        class Exited(val stop: DelveStop) : Event()
        class Failed(val e: Exception) : Event()
    }

    private fun onPath(tool: String) = System.getenv("PATH").orEmpty().split(':').any { Files.isExecutable(Path.of(it).resolve(tool)) }

    @Test
    fun `line breakpoint stops at Main_kt 20, next goes to 21, locals have the Kotlin names, a later breakpoint stops at 22`() {
        val gokt = repo.resolve("cli/build/install/gokt/bin/gokt-jvm")
        val dlv = onPath("dlv") || Files.isExecutable(Path.of(System.getProperty("user.home"), "go/bin/dlv"))
        assumeTrue("gokt is not installed (./gradlew :cli:installDist), dlv or go is missing: SKIP", Files.isExecutable(gokt) && onPath("go") && dlv)

        val cmd = GoktLaunch.commandLine(gokt.toString(), project.toString(), debug = true, programArguments = "")
        cmd.withEnvironment("JAVA_HOME", System.getProperty("java.home"))
        if (!onPath("dlv")) cmd.withEnvironment("PATH", System.getenv("PATH") + ":" + System.getProperty("user.home") + "/go/bin")
        val process = cmd.createProcess()
        try {
            val output = StringBuilder()
            val reader = process.inputStream.bufferedReader()
            var address: String? = null
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(300)
            while (address == null && System.nanoTime() < deadline) {
                val line = reader.readLine() ?: break
                output.appendLine(line)
                address = GoktLaunch.LISTENING.find(line)?.groupValues?.get(1)
            }
            assertNotNull("Delve did not listen:\n$output", address)
            Thread { reader.lineSequence().forEach { } }.also { it.isDaemon = true }.start()

            val events = LinkedBlockingQueue<Event>()
            val session = DelveSession(DelveClient.connect(address!!), object : DelveSession.Listener {
                override fun stopped(stop: DelveStop) { events += Event.Stopped(stop) }
                override fun exited(stop: DelveStop) { events += Event.Exited(stop) }
                override fun failed(e: Exception) { events += Event.Failed(e) }
            })
            fun next(): DelveStop = when (val e = events.poll(60, TimeUnit.SECONDS)) {
                is Event.Stopped -> e.stop
                is Event.Exited -> throw AssertionError("the program exited: $output")
                is Event.Failed -> throw AssertionError(e.e)
                null -> throw AssertionError("no stop within 60 s")
            }

            val id = session.createBreakpoint(mainKt, 20).get(30, TimeUnit.SECONDS)
            session.resume("continue")
            val atBreakpoint = next()
            assertEquals(mainKt, atBreakpoint.file)
            assertEquals(20, atBreakpoint.line)
            assertEquals(id, atBreakpoint.breakpointId)

            // frames name the .kt line, locals the Kotlin names (`val out`, `val w`)
            val frames = session.stack(atBreakpoint.goroutineId)
            assertEquals(mainKt, frames.first().file)
            assertEquals(20, frames.first().line)
            val names = session.variables(atBreakpoint.goroutineId, 0).map { it.name }
            assertTrue(names.toString(), "out" in names && "w" in names)

            session.resume("next")
            assertEquals(21, next().line)

            // a breakpoint set by file and line while stopped, as the gutter does
            session.createBreakpoint(mainKt, 22).get(30, TimeUnit.SECONDS)
            session.resume("continue")
            assertEquals(22, next().line)

            session.clearBreakpoint(id).get(30, TimeUnit.SECONDS)
            session.stop()
        } finally {
            process.destroyForcibly()
        }
    }

    /** A breakpoint added while the program runs: halt, set, continue (the gutter click during a debug session). A plain Go loop, so no gokt is needed. */
    @Test
    fun `a breakpoint set while the program runs is hit`() {
        val dlv = listOf(System.getenv("PATH").orEmpty().split(':').map { Path.of(it).resolve("dlv") }, listOf(Path.of(System.getProperty("user.home"), "go/bin/dlv"))).flatten().firstOrNull { Files.isExecutable(it) }
        assumeTrue("dlv or go is missing: SKIP", dlv != null && onPath("go"))
        val dir = Files.createTempDirectory("gokt-delve-loop")
        try {
            Files.writeString(dir.resolve("go.mod"), "module loop\n\ngo 1.21\n")
            val src = dir.resolve("main.go")
            Files.writeString(src, "package main\n\nimport \"time\"\n\nfunc main() {\n\tn := 0\n\tfor {\n\t\tn++\n\t\ttime.Sleep(20 * time.Millisecond)\n\t}\n}\n")
            val bin = dir.resolve("loop")
            val build = ProcessBuilder("go", "build", "-gcflags=all=-N -l", "-o", bin.toString(), ".").directory(dir.toFile()).redirectErrorStream(true).start()
            val buildOut = build.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals(buildOut, 0, build.waitFor())
            val process = ProcessBuilder(dlv.toString(), "exec", bin.toString(), "--headless", "--api-version=2", "--accept-multiclient", "--listen", "127.0.0.1:0")
                .directory(dir.toFile()).redirectErrorStream(true).start()
            try {
                val reader = process.inputStream.bufferedReader()
                var address: String? = null
                while (address == null) address = GoktLaunch.LISTENING.find(reader.readLine() ?: break)?.groupValues?.get(1)
                assertNotNull(address)
                Thread { reader.lineSequence().forEach { } }.also { it.isDaemon = true }.start()
                val events = LinkedBlockingQueue<Event>()
                val session = DelveSession(DelveClient.connect(address!!), object : DelveSession.Listener {
                    override fun stopped(stop: DelveStop) { events += Event.Stopped(stop) }
                    override fun exited(stop: DelveStop) { events += Event.Exited(stop) }
                    override fun failed(e: Exception) { events += Event.Failed(e) }
                })
                session.resume("continue")
                Thread.sleep(300) // the program runs
                val id = session.createBreakpoint(src.toAbsolutePath().toString(), 8).get(30, TimeUnit.SECONDS)
                val stop = (events.poll(30, TimeUnit.SECONDS) as? Event.Stopped)?.stop ?: throw AssertionError("no stop")
                assertEquals(8, stop.line)
                assertEquals(id, stop.breakpointId)
                // removed, the program runs on without stopping; removed while running (halt, clear, continue) it does not stop either
                session.clearBreakpoint(id).get(30, TimeUnit.SECONDS)
                session.resume("continue")
                assertEquals(null, events.poll(500, TimeUnit.MILLISECONDS))
                val id2 = session.createBreakpoint(src.toAbsolutePath().toString(), 8).get(30, TimeUnit.SECONDS)
                assertEquals(8, (events.poll(30, TimeUnit.SECONDS) as Event.Stopped).stop.line)
                session.clearBreakpoint(id2).get(30, TimeUnit.SECONDS)
                session.resume("continue")
                Thread.sleep(200)
                session.clearBreakpoint(id2 + 100).handle { _, _ -> }.get(30, TimeUnit.SECONDS) // an edit while running that fails does not stop the program
                assertEquals(null, events.poll(500, TimeUnit.MILLISECONDS))
                session.stop()
            } finally { process.destroyForcibly() }
        } finally { dir.toFile().deleteRecursively() }
    }

    @Test
    fun `a stop reply is parsed`() {
        val stop = DelveStop.of(
            com.google.gson.JsonParser.parseString(
                """{"State":{"exited":false,"currentThread":{"file":"/a/Main.kt","line":20,"goroutineID":1,"function":{"name":"main.main"},"breakPoint":{"id":1}},"currentGoroutine":{"id":1}}}"""
            ).asJsonObject
        )
        assertEquals("/a/Main.kt", stop.file)
        assertEquals(20, stop.line)
        assertEquals(1, stop.breakpointId)
        assertEquals("main.main", stop.function)
    }
}
