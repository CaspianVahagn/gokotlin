package gokotlin.gradle

import gokotlin.driver.CompilerJvm
import gokotlin.driver.WorkerProtocol
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** What one request to a warm compiler process returned: [pid] of the process and [request], how many it has served (so a reused process shows). */
internal class WarmRun(val exitCode: Int, val pid: Long, val request: Int)

/**
 * The warm compiler processes of this Gradle daemon (P-49, ADR-0032): a JVM per toolchain class path that runs `gokt build` / `gokt bind` request after request, so that the
 * second and later builds skip the JVM start and the JIT warm-up of the compiler (the Kotlin frontend, 80 % of a build, runs 10 times faster warm).
 *
 * Why not the Gradle Worker API: its processes are session scoped (`KeepAliveMode.SESSION`, stopped when the build ends; the persistent mode is Gradle-internal), so an
 * edit-build loop would pay the cold JVM every time. This object lives as long as the plugin's class loader, which Gradle keeps for the life of the daemon; the processes are
 * its children and end when the pipe closes (the daemon is gone), at the end of this JVM, after an idle time, or when replaced. There is no socket or file to find: only the
 * daemon that started a process talks to it.
 *
 * - One process per [key]: the toolchain jars (path, size, time), the Java executable, the heap and the slots. Another toolchain, another version, another heap is another process:
 *   the version handshake is the key. At most [MAX_PROCESSES] are kept per daemon, the least recently used one is stopped.
 * - P-188: at most `maxProcesses` (`gokotlin.worker.maxProcesses`, default [DEFAULT_MAX_PROCESSES]) live in all Gradle daemons of the user together. Each process takes one of the
 *   machine-wide slots of [slotDir] (`~/.gokt/workers`) when it starts and holds it, an OS file lock, while it lives ([WorkerProtocol.NO_SLOT]); the OS frees it when the process
 *   ends in any way (idle time, crash, `kill -9`, the daemon gone). When every slot is taken, this daemon first stops its own least recently used process for the slot; else the
 *   request is not served warm and the task runs `gokt` in a JVM of its own (with the same heap), which ends with the task. No wait: a slot is held for the life of a process,
 *   up to its idle time, not for one build, so a wait would mostly run out.
 * - Requests to one process are serialized ([WarmProcess.request]); the process keeps no state between them (it takes the working directory and the environment of each request).
 * - A process that dies, breaks the protocol or asks to be replaced (memory ceiling, or [restartAfter] builds) is stopped and replaced; a request that cannot be served returns
 *   null and the caller runs the command in a JVM of its own, so the warm process is an optimisation that cannot fail a build.
 */
internal object WarmCompilers {
    private const val MAX_PROCESSES = 2
    const val DEFAULT_MAX_PROCESSES = 2

    /** The directory of the machine-wide slots of the user: `~/.gokt/workers` (`~/.gokt` is the per-user directory of gokotlin, docs/ide.md); `gokotlin.worker.slotDir` overrides it. */
    fun defaultSlotDir(): File = File(System.getProperty("user.home"), ".gokt/workers")
    private val processes = LinkedHashMap<String, WarmProcess>() // access order, guarded by `this`
    private var hookInstalled = false

    /**
     * Runs [request] in the process for [toolchain] (started when there is none), forwarding its output to [onOut] / [onErr]. Null when no warm process could be used,
     * with the reason given to [unusable]; the request may then have been partly executed, a command is idempotent so the caller just runs it again.
     */
    fun run(
        toolchain: List<File>, heap: String, restartAfter: Int, idleMinutes: Int, request: WorkerProtocol.Request,
        onOut: (ByteArray) -> Unit, onErr: (ByteArray) -> Unit, unusable: (String) -> Unit,
        maxProcesses: Int = DEFAULT_MAX_PROCESSES, slotDir: File = defaultSlotDir(), noSlot: (String) -> Unit = unusable,
    ): WarmRun? {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val key = (listOf(java, heap, slotDir.path, maxProcesses.toString()) + toolchain.map { "${it.path}:${it.length()}:${it.lastModified()}" }).joinToString("|")
        var lastFailure = ""
        repeat(2) {
            val p = try {
                acquire(key) { WarmProcess.start(key, java, heap, idleMinutes, toolchain, slotDir, maxProcesses) }
            } catch (e: NoSlotException) {
                noSlot("all $maxProcesses warm compiler slots of this machine are in use (gokotlin.worker.maxProcesses, $slotDir)"); return null
            } catch (e: IOException) { unusable("cannot start it: ${e.message}"); return null }
            try {
                val r = p.request(request, onOut, onErr)
                val served = p.served
                if (r.retire || served >= restartAfter) release(p)
                return WarmRun(r.exitCode, p.pid, served)
            } catch (e: IOException) {
                release(p)
                lastFailure = e.message ?: e.javaClass.simpleName
            }
        }
        unusable("it died while building: $lastFailure")
        return null
    }

    @Synchronized
    private fun acquire(key: String, start: () -> WarmProcess): WarmProcess {
        processes.remove(key)?.let { p -> if (p.alive()) { processes[key] = p; return p } else p.stop() }
        // a process that ended by itself (idle time, crash) is dropped; its slot is free already
        processes.filterValues { !it.alive() }.keys.forEach { processes.remove(it)!!.stop() }
        while (processes.size >= MAX_PROCESSES) { val eldest = processes.keys.first(); processes.remove(eldest)!!.stop() }
        val p = try {
            start()
        } catch (e: NoSlotException) {
            // every machine-wide slot is taken: one of them may be this daemon's own, for another toolchain; that one makes room (least recently used first, as above)
            if (processes.isEmpty()) throw e
            processes.remove(processes.keys.first())!!.stop()
            start()
        }
        processes[key] = p
        if (!hookInstalled) { hookInstalled = true; Runtime.getRuntime().addShutdownHook(Thread { stopAll() }) }
        return p
    }

    @Synchronized
    private fun release(p: WarmProcess) {
        if (processes[p.key] === p) processes.remove(p.key)
        p.stop()
    }

    @Synchronized
    fun stopAll() {
        processes.values.forEach { it.stop() }
        processes.clear()
    }
}

internal class WarmProcess private constructor(val key: String, private val process: Process, private val input: DataInputStream, private val output: DataOutputStream, val pid: Long) {
    var served = 0
        private set

    fun alive() = process.isAlive

    /** One request at a time. */
    @Synchronized
    fun request(request: WorkerProtocol.Request, onOut: (ByteArray) -> Unit, onErr: (ByteArray) -> Unit): WorkerProtocol.Result {
        WorkerProtocol.writeRequest(output, request)
        val result = WorkerProtocol.readResponse(input, onOut, onErr)
        served++
        return result
    }

    /** Ends the process and waits for it, so that its slot is free when this returns. */
    fun stop() {
        runCatching { output.close() } // the end of input ends the process
        if (!runCatching { process.waitFor(3, TimeUnit.SECONDS) }.getOrDefault(false)) {
            process.destroyForcibly()
            runCatching { process.waitFor(10, TimeUnit.SECONDS) }
        }
    }

    companion object {
        fun start(key: String, java: String, heap: String, idleMinutes: Int, toolchain: List<File>, slotDir: File, maxProcesses: Int): WarmProcess {
            val classpath = toolchain.joinToString(File.pathSeparator) { it.path }
            // P-250: the worker's JVM options and the toolchain's start-up cache (CompilerJvm); the worker creates a missing cache after its first build
            val options = CompilerJvm.forWorker(heap, java, classpath, System.getenv(), System.getProperty("user.home"))
            val command = listOf(java) + options + listOf("-cp", classpath, "gokotlin.cli.WorkerMain", idleMinutes.toString(), slotDir.path, maxProcesses.toString())
            val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val input = DataInputStream(BufferedInputStream(process.inputStream, 1 shl 16))
            val output = DataOutputStream(BufferedOutputStream(process.outputStream, 1 shl 16))
            return try {
                WarmProcess(key, process, input, output, WorkerProtocol.readHello(input).pid)
            } catch (e: IOException) {
                // a worker that found no free slot ends before its hello with NO_SLOT (the end of its output); one that said something else is stopped at once
                val ended = e is java.io.EOFException && runCatching { process.waitFor(10, TimeUnit.SECONDS) }.getOrDefault(false)
                if (ended && process.exitValue() == WorkerProtocol.NO_SLOT) throw NoSlotException()
                process.destroyForcibly()
                throw IOException("the compiler process did not say hello (${e.message ?: "it ended"})", e)
            }
        }
    }
}

/** Every machine-wide slot of the warm compiler processes is taken ([WorkerProtocol.NO_SLOT]). */
internal class NoSlotException : IOException("every warm compiler slot is taken")
