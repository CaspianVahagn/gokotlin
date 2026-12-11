package gokotlin.driver

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

/**
 * The pipe protocol between the Gradle plugin and the warm compiler process it keeps (P-49, ADR-0032): the plugin writes requests to the process' stdin and reads frames from its
 * stdout. No socket, no port, no file: the process belongs to one Gradle daemon and ends when the pipe closes.
 *
 * ```
 * worker -> client   HELLO   int VERSION, long pid, string gokt version                      once, after start
 * client -> worker   REQUEST int count, count x string args, string cwd, int n, n x (string key, string value)
 * worker -> client   frames  byte 1 + bytes (stdout of the build), byte 2 + bytes (stderr), byte 3 + int exit + long used heap + boolean retire (ends the request)
 * ```
 * A string is an int length and UTF-8 bytes. End of input on stdin ends the worker.
 *
 * Command line: `WorkerMain <idleMinutes> [<slot directory> <maxProcesses>]`. With a slot directory the worker first takes one of the machine-wide slots `slot-0.lock` ..
 * `slot-<maxProcesses-1>.lock` there (an OS file lock that it holds while it lives, P-188); when all are taken it exits with [NO_SLOT] before the hello.
 *
 * This file is compiled into `compiler/driver`, and as a plain source copy into `gradle-plugin` (which cannot depend on the driver): keep it free of other dependencies and of
 * JDK APIs newer than 17.
 */
object WorkerProtocol {
    const val VERSION = 1
    const val OUT = 1
    const val ERR = 2
    const val RESULT = 3

    /** The exit code of a worker that found every machine-wide slot taken (P-188): it said no hello, the client builds in a JVM of its own. */
    const val NO_SLOT = 75

    class Request(val args: List<String>, val cwd: String, val env: Map<String, String>)

    /** The end of a request: the exit code of `gokt`, the heap in use after it, and whether the worker asks to be replaced (memory ceiling). */
    class Result(val exitCode: Int, val usedHeap: Long, val retire: Boolean)

    class Hello(val pid: Long, val version: String)

    private fun writeString(out: DataOutputStream, s: String) { val b = s.toByteArray(Charsets.UTF_8); out.writeInt(b.size); out.write(b) }
    private fun readString(inp: DataInputStream): String { val b = ByteArray(inp.readInt()); inp.readFully(b); return String(b, Charsets.UTF_8) }

    fun writeHello(out: DataOutputStream, pid: Long, goktVersion: String) {
        out.writeInt(VERSION); out.writeLong(pid); writeString(out, goktVersion); out.flush()
    }

    fun readHello(inp: DataInputStream): Hello {
        val v = inp.readInt()
        if (v != VERSION) throw java.io.IOException("the compiler worker speaks protocol $v, this plugin $VERSION")
        return Hello(inp.readLong(), readString(inp))
    }

    fun writeRequest(out: DataOutputStream, r: Request) {
        out.writeInt(r.args.size); r.args.forEach { writeString(out, it) }
        writeString(out, r.cwd)
        out.writeInt(r.env.size); r.env.entries.sortedBy { it.key }.forEach { writeString(out, it.key); writeString(out, it.value) }
        out.flush()
    }

    /** The next request, null when the client closed the pipe. */
    fun readRequest(inp: DataInputStream): Request? {
        val n = try { inp.readInt() } catch (e: EOFException) { return null }
        val args = List(n) { readString(inp) }
        val cwd = readString(inp)
        val env = LinkedHashMap<String, String>()
        repeat(inp.readInt()) { val k = readString(inp); env[k] = readString(inp) }
        return Request(args, cwd, env)
    }

    fun writeFrame(out: DataOutputStream, type: Int, bytes: ByteArray, off: Int, len: Int) {
        synchronized(out) { out.writeByte(type); out.writeInt(len); out.write(bytes, off, len); out.flush() }
    }

    fun writeResult(out: DataOutputStream, r: Result) {
        synchronized(out) { out.writeByte(RESULT); out.writeInt(r.exitCode); out.writeLong(r.usedHeap); out.writeBoolean(r.retire); out.flush() }
    }

    /** Reads frames until the end of the request: output chunks go to [onOut] / [onErr], the result is returned. An [java.io.IOException] means the worker is gone. */
    fun readResponse(inp: DataInputStream, onOut: (ByteArray) -> Unit, onErr: (ByteArray) -> Unit): Result {
        while (true) {
            when (val type = inp.readUnsignedByte()) {
                OUT, ERR -> { val b = ByteArray(inp.readInt()); inp.readFully(b); if (type == OUT) onOut(b) else onErr(b) }
                RESULT -> return Result(inp.readInt(), inp.readLong(), inp.readBoolean())
                else -> throw java.io.IOException("the compiler worker sent frame type $type")
            }
        }
    }
}
