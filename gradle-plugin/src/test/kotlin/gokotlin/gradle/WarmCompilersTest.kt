package gokotlin.gradle

import gokotlin.driver.WorkerProtocol
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * The machine-wide slots of the warm compiler processes (P-188) across real processes, without Gradle: workers of the installed `gokt` (`./gradlew :cli:installDist`), started
 * by this JVM or by another JVM that plays a Gradle daemon ([FakeDaemon]).
 */
class WarmCompilersTest {
    private val repo = File(System.getProperty("gokt.repoRoot"))
    private val lib = repo.resolve("cli/build/install/gokt/lib")
    private val java = File(System.getProperty("java.home"), "bin/java").path
    private val started = ArrayList<WarmProcess>()

    private fun toolchain(): List<File> {
        assumeTrue(lib.isDirectory, "gokt is not installed: run ./gradlew :cli:installDist at the repository root first")
        return lib.listFiles()!!.filter { it.name.endsWith(".jar") }.sortedBy { it.name }
    }

    private fun start(slots: File, max: Int): WarmProcess = WarmProcess.start("test", java, "256m", 1, toolchain(), slots, max).also { started += it }

    @AfterEach
    fun stop() {
        started.forEach { it.stop() }
        WarmCompilers.stopAll()
    }

    /** The live warm compiler processes of [slots] on this machine (another directory, such as the user's own `~/.gokt/workers`, is not counted). */
    private fun liveWorkers(slots: File): List<ProcessHandle> = ProcessHandle.allProcesses().filter { p ->
        val cmd = p.info().commandLine().orElse("")
        p.isAlive && cmd.contains("gokotlin.cli.WorkerMain") && cmd.contains(slots.path)
    }.toList()

    private fun killHard(pid: Long) {
        val h = ProcessHandle.of(pid).orElseThrow()
        h.destroyForcibly() // SIGKILL on Linux and macOS: no shutdown hook, no cleanup
        h.onExit().get(30, TimeUnit.SECONDS)
    }

    @Test
    fun `with maxProcesses 1 a second worker finds no slot, a killed worker frees its slot, and a larger cap gives another slot (P-188)`(@TempDir dir: Path) {
        val slots = dir.resolve("slots").toFile()
        val first = start(slots, 1)
        assertThrows<NoSlotException> { start(slots, 1) }
        assertEquals(listOf(first.pid), liveWorkers(slots).map { it.pid() }, "the refused worker ended")
        // the slot file names its holder
        assertEquals(first.pid.toString(), slots.resolve("slot-0.lock").readText().trim())

        val second = start(slots, 2)
        assertTrue(second.alive() && slots.resolve("slot-1.lock").isFile)
        assertThrows<NoSlotException> { start(slots, 2) }

        killHard(first.pid)
        val third = start(slots, 1)
        assertTrue(third.alive(), "the slot of a worker killed with kill -9 is free")
        assertEquals(setOf(second.pid, third.pid), liveWorkers(slots).map { it.pid() }.toSet())
    }

    @Test
    fun `a Gradle daemon killed with kill -9 leaves no slot taken, its worker ends with the pipe (P-188)`(@TempDir dir: Path) {
        val slots = dir.resolve("slots").toFile()
        toolchain()
        val daemon = ProcessBuilder(java, "-Xmx64m", "-cp", System.getProperty("java.class.path"), FakeDaemon::class.java.name, lib.path, slots.path)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val workerPid = daemon.inputStream.bufferedReader().readLine()?.toLongOrNull()
        assertNotNull(workerPid, "the fake daemon started a worker")
        try {
            assertThrows<NoSlotException> { start(slots, 1) }
            assertEquals(daemon.pid(), ProcessHandle.of(workerPid!!).flatMap { it.parent() }.map { it.pid() }.orElse(-1), "the worker is a child of the daemon")
            killHard(daemon.pid())
            // the worker reads the end of its input and ends; no one stops it
            ProcessHandle.of(workerPid).ifPresent { it.onExit().get(30, TimeUnit.SECONDS) }
            assertTrue(liveWorkers(slots).isEmpty(), "the worker ended with its daemon")
            assertTrue(start(slots, 1).alive(), "and its slot is free")
        } finally {
            daemon.destroyForcibly()
            ProcessHandle.of(workerPid ?: -1).ifPresent { it.destroyForcibly() }
        }
    }

    @Test
    fun `WarmCompilers runs cold without a free slot, and makes room by stopping its own least recently used worker (P-188)`(@TempDir dir: Path) {
        val slots = dir.resolve("slots").toFile()
        val tc = toolchain()
        val request = WorkerProtocol.Request(listOf("--version"), dir.toString(), System.getenv())
        val messages = ArrayList<String>()
        fun run(heap: String) = WarmCompilers.run(tc, heap, 200, 1, request, {}, {}, unusable = { messages += "unusable: $it" }, maxProcesses = 1, slotDir = slots, noSlot = { messages += "no slot: $it" })

        // another daemon holds the only slot: no warm run, the caller runs cold
        val other = start(slots, 1)
        assertNull(run("256m"))
        assertEquals(1, messages.size, messages.toString())
        assertTrue(messages.single().startsWith("no slot: all 1 warm compiler slots of this machine are in use"), messages.single())
        other.stop()

        // free: this daemon's worker takes it; another key (heap) in the same daemon takes the slot over from the older one
        val a = present(run("256m"))
        assertEquals(1, a.request)
        val b = present(run("300m"))
        assertTrue(b.pid != a.pid && b.request == 1, "a fresh process for the other key")
        assertEquals(listOf(b.pid), liveWorkers(slots).map { it.pid() }, "never two with maxProcesses=1")
        assertEquals(1, messages.size, messages.toString())
    }

    private fun <T : Any> present(value: T?): T = value ?: throw AssertionError("expected a warm run")
}

/** A stand-in for a Gradle daemon in another process: starts a warm process with one slot, prints its pid and waits to be killed. */
object FakeDaemon {
    @JvmStatic
    fun main(args: Array<String>) {
        val toolchain = File(args[0]).listFiles()!!.filter { it.name.endsWith(".jar") }.sortedBy { it.name }
        val p = WarmProcess.start("fake", File(System.getProperty("java.home"), "bin/java").path, "256m", 1, toolchain, File(args[1]), 1)
        println(p.pid)
        System.out.flush()
        Thread.sleep(120_000)
    }
}
