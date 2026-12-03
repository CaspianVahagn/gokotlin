package gokotlin.cli

import gokotlin.driver.WorkerProtocol
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.util.concurrent.atomic.AtomicLong

/**
 * The warm compiler process (P-49, ADR-0032): `java -cp <toolchain> gokotlin.cli.WorkerMain [idleMinutes]`, started and owned by the Gradle plugin, which keeps it for the life
 * of its Gradle daemon and sends it one `gokt build` / `gokt bind` after the other over stdin / stdout ([WorkerProtocol]). It ends on end of input (the client is gone),
 * after [idleMinutes] without a request, or when the client stops it.
 *
 * Requests run one at a time ([WorkerEntry]). System.out and System.err are replaced by frames of the protocol, so that the output of a build reaches the task that asked.
 */
object WorkerMain {
    private class Frames(private val out: DataOutputStream, private val type: Int) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) { if (len > 0) WorkerProtocol.writeFrame(out, type, b, off, len) }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val idleMillis = (args.firstOrNull()?.toLongOrNull() ?: 15L) * 60_000L
        val protocolOut = DataOutputStream(BufferedOutputStream(FileOutputStream(FileDescriptor.out), 1 shl 16))
        val protocolIn = DataInputStream(BufferedInputStream(System.`in`, 1 shl 16))
        System.setOut(PrintStream(Frames(protocolOut, WorkerProtocol.OUT), true, Charsets.UTF_8))
        System.setErr(PrintStream(Frames(protocolOut, WorkerProtocol.ERR), true, Charsets.UTF_8))
        System.setIn(java.io.ByteArrayInputStream(ByteArray(0)))

        val lastActivity = AtomicLong(System.nanoTime())
        val busy = java.util.concurrent.atomic.AtomicBoolean(false)
        Thread({
            while (true) {
                Thread.sleep(10_000)
                if (!busy.get() && (System.nanoTime() - lastActivity.get()) / 1_000_000 > idleMillis) Runtime.getRuntime().halt(0)
            }
        }, "gokt-worker-idle").apply { isDaemon = true }.start()

        WorkerProtocol.writeHello(protocolOut, WorkerEntry.pid(), BuildInfo.line)
        while (true) {
            val request = try { WorkerProtocol.readRequest(protocolIn) } catch (e: java.io.IOException) { null } ?: break
            busy.set(true)
            val code = try {
                WorkerEntry.run(request.args, request.cwd, request.env)
            } catch (t: Throwable) {
                System.err.println("gokt: internal error in the compiler worker: $t")
                t.stackTrace.take(15).forEach { System.err.println("    at $it") }
                if (t is OutOfMemoryError) { WorkerProtocol.writeResult(protocolOut, WorkerProtocol.Result(2, Runtime.getRuntime().maxMemory(), true)); Runtime.getRuntime().halt(3) }
                2
            }
            val retire = shouldRetire()
            val used = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
            busy.set(false)
            lastActivity.set(System.nanoTime())
            WorkerProtocol.writeResult(protocolOut, WorkerProtocol.Result(code, used, retire))
        }
    }

    /** The memory rule (Q27): when more than 60 % of the heap is in use, collect; when it is still above 60 % after that, ask to be replaced. */
    private fun shouldRetire(): Boolean {
        val rt = Runtime.getRuntime()
        fun used() = rt.totalMemory() - rt.freeMemory()
        if (used() < rt.maxMemory() * 6 / 10) return false
        System.gc()
        return used() >= rt.maxMemory() * 6 / 10
    }
}
