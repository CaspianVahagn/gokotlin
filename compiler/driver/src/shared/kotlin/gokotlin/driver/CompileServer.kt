package gokotlin.driver

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.security.SecureRandom

/**
 * P-252c (ADR-0033 amendment "P-252", implemented P-252c): how a JVM front end (`gokt-jvm`, the e2e runner, the cli tests; the Gradle plugin until P-254, which
 * runs the native `gokt` with the compiler daemon of `gokt serve`) runs a command through the native `gokt` and still compiles in its own JVM. The native `gokt` is the one resolver: it reads `gokt.yaml`, walks the project, resolves the
 * dependencies, binds, decides the no-op, and runs the tail (`go build`, the program, `go test`, Delve, the export packaging); for the compile it connects to this server instead of
 * starting `java ... gokotlin.cli.CompileMain`.
 *
 * The front end starts the server, runs `gokt` with [environment] added, and closes the server when `gokt` ends. One connection per compile request (the native side is
 * `launcher/src/main/kotlin/CompileServer.kt`):
 * ```
 * gokt -> server   gokt-compile <PROTOCOL> <token> <absolute request file>\n
 * server -> gokt   out <n>\n<n bytes> | err <n>\n<n bytes>   (the compiler's stdout / stderr, as written)
 * server -> gokt   exit <code>\n                             (ends the request; the compiler wrote the response file for 0 and 1)
 * ```
 * The server listens on the loopback interface only and serves a connection that names its [token] (random, per server); a wrong first line is closed without an answer.
 *
 * Compiled into `compiler/driver` and, as a plain source copy, into `gradle-plugin` (like [CompilerJvm]): no other dependencies, no JDK API newer than 17.
 */
class CompileServer(
    /** The version of the compiling toolchain (`vX.Y.Z`): the native `gokt` writes the request for it and refuses another request format. */
    private val toolchainVersion: String,
    /** The toolchain's jars (a path list): the native `gokt` reads the request format, the digest's fingerprint and the extension sources from them. */
    private val toolchainClasspath: String,
    /** Compiles the request file and returns the exit code (0, 1 or 2); the compiler's stdout and stderr go to the given streams. */
    private val compile: (request: Path, out: OutputStream, err: OutputStream) -> Int,
) : Closeable {
    private val socket = ServerSocket(0, 8, InetAddress.getLoopbackAddress())
    private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    @Volatile private var closed = false

    /** The requests served so far. */
    @Volatile var served = 0
        private set

    // a thread with the stack of a main thread: the Kotlin frontend recurses deeply (WorkerEntry does the same)
    private val thread = Thread(null, { serve() }, "gokt-compile-server", 64L shl 20).apply { isDaemon = true; start() }

    /** The variables that point the native `gokt` at this server. */
    val environment: Map<String, String> get() = mapOf(
        SERVER to "${socket.inetAddress.hostAddress}:${socket.localPort}",
        TOKEN to token,
        TOOLCHAIN to toolchainVersion,
        CLASSPATH to toolchainClasspath,
    )

    private fun serve() {
        while (!closed) {
            val conn = try { socket.accept() } catch (e: IOException) { return }
            try { conn.use { handle(it) } } catch (e: IOException) { /* gokt went away; it reports the broken request itself */ }
        }
    }

    private fun handle(conn: Socket) {
        val line = readLine(conn.getInputStream()) ?: return
        val parts = line.split(' ', limit = 4)
        if (parts.size != 4 || parts[0] != HELLO || parts[2] != token) return
        val out = BufferedOutputStream(conn.getOutputStream(), 1 shl 16)
        if (parts[1] != PROTOCOL.toString()) {
            Frames(out, "err").use { it.write("gokt: this front end compiles requests of exchange $PROTOCOL, the native gokt sent ${parts[1]}: use the native gokt of the same version\n".toByteArray()) }
            out.write("exit 2\n".toByteArray()); out.flush(); return
        }
        val request = Path.of(parts[3])
        val stdout = Frames(out, "out")
        val stderr = Frames(out, "err")
        val code = try {
            compile(request, stdout, stderr)
        } catch (t: Throwable) {
            stderr.write("gokt: internal error in the compiler of the front end: $t\n".toByteArray())
            2
        }
        stdout.flush(); stderr.flush()
        synchronized(out) { out.write("exit $code\n".toByteArray()); out.flush() }
        served++
    }

    /** The first line of the connection (at most 64 KiB, without the newline), or null when it ends before one. */
    private fun readLine(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) return buf.toString(Charsets.UTF_8.name())
            if (buf.size() >= 1 shl 16) return null
            buf.write(b)
        }
    }

    /** One stream of the compiler as frames `<kind> <n>\n<bytes>` on [out]; writes of both streams are serialized on [out]. */
    private class Frames(private val out: OutputStream, private val kind: String) : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0) return
            synchronized(out) {
                out.write("$kind $len\n".toByteArray())
                out.write(b, off, len)
                out.flush()
            }
        }
    }

    /** Stops serving; a request in progress ends with its connection. */
    override fun close() {
        closed = true
        try { socket.close() } catch (e: IOException) { }
        thread.join(1000)
    }

    companion object {
        /** The version of the exchange; `launcher/src/main/kotlin/CompileServer.kt` sends the same. */
        const val PROTOCOL = 1
        const val HELLO = "gokt-compile"
        const val SERVER = "GOKT_COMPILE_SERVER"
        const val TOKEN = "GOKT_COMPILE_TOKEN"
        const val TOOLCHAIN = "GOKT_COMPILE_TOOLCHAIN"
        const val CLASSPATH = "GOKT_COMPILE_CLASSPATH"
    }
}
