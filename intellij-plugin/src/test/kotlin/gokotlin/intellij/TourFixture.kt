package gokotlin.intellij

import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A running `gokt debug` of `tests/debug/debugger_tour/debugger_tour.kt` (S8-11), copied into a temporary project (`go.mod` + `src/main/kotlin`), with the plugin's own
 * [DelveSession] attached. The scripted, GUI-free half of the debugger tests: every breakpoint kind and the step filter run against a real Delve.
 * Skipped without `dlv` / `go` or without an installed gokt (`./gradlew :cli:installDist`).
 */
class TourFixture private constructor(val dir: Path, val process: Process, val session: DelveSession, val events: LinkedBlockingQueue<Event>, val output: StringBuilder) : AutoCloseable {
    sealed class Event {
        class Stopped(val stop: DelveStop) : Event()
        class Exited(val stop: DelveStop) : Event()
        class Failed(val e: Exception) : Event()
    }

    val source: String = dir.resolve("src/main/kotlin/debugger_tour.kt").toAbsolutePath().toString()

    /** The next delivered stop; fails on an exit or an error. */
    fun nextStop(seconds: Long = 60): DelveStop = when (val e = events.poll(seconds, TimeUnit.SECONDS)) {
        is Event.Stopped -> e.stop
        is Event.Exited -> throw AssertionError("the program exited (status ${e.stop.exitStatus}): $output")
        is Event.Failed -> throw AssertionError(e.e)
        null -> throw AssertionError("no stop within $seconds s")
    }

    /** The next event, an exit included. */
    fun nextEvent(seconds: Long = 60): Event = events.poll(seconds, TimeUnit.SECONDS) ?: throw AssertionError("no event within $seconds s")

    fun frames(stop: DelveStop) = session.stack(stop.goroutineId)
    fun userFrames(stop: DelveStop) = GoktFrames.userFrames(frames(stop))

    override fun close() {
        try { session.stop() } catch (_: Exception) {}
        process.destroyForcibly()
        dir.toFile().deleteRecursively()
    }

    companion object {
        val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
        private fun onPath(tool: String) = System.getenv("PATH").orEmpty().split(':').any { Files.isExecutable(Path.of(it).resolve(tool)) }

        /** Null (the test is skipped through [assumeTrue]) when the tools are missing. [attach] runs before the first `continue`: register the breakpoints there. */
        fun start(): TourFixture {
            val gokt = repo.resolve("cli/build/install/gokt/bin/gokt-jvm")
            val dlv = onPath("dlv") || Files.isExecutable(Path.of(System.getProperty("user.home"), "go/bin/dlv"))
            assumeTrue("gokt is not installed (./gradlew :cli:installDist), dlv or go is missing: SKIP", Files.isExecutable(gokt) && onPath("go") && dlv)

            val dir = Files.createTempDirectory("gokt-tour")
            Files.createDirectories(dir.resolve("src/main/kotlin"))
            Files.copy(repo.resolve("tests/debug/debugger_tour/debugger_tour.kt"), dir.resolve("src/main/kotlin/debugger_tour.kt"))
            Files.writeString(
                dir.resolve("go.mod"),
                "module example.com/tour\n\ngo 1.27\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n",
            )
            val cmd = GoktLaunch.commandLine(gokt.toString(), dir.toString(), debug = true, programArguments = "")
            cmd.withEnvironment("JAVA_HOME", System.getProperty("java.home"))
            if (!onPath("dlv")) cmd.withEnvironment("PATH", System.getenv("PATH") + ":" + System.getProperty("user.home") + "/go/bin")
            val process = cmd.createProcess()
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
            Thread { reader.lineSequence().forEach { synchronized(output) { output.appendLine(it) } } }.also { it.isDaemon = true }.start()
            val events = LinkedBlockingQueue<Event>()
            val session = DelveSession(DelveClient.connect(address!!), object : DelveSession.Listener {
                override fun stopped(stop: DelveStop) { events += Event.Stopped(stop) }
                override fun exited(stop: DelveStop) { events += Event.Exited(stop) }
                override fun failed(e: Exception) { events += Event.Failed(e) }
            })
            return TourFixture(dir, process, session, events, output)
        }
    }
}
