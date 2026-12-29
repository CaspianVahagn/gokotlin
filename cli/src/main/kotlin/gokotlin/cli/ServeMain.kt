package gokotlin.cli

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PrintStream
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * P-254 (ADR-0032 amendment "P-254"): the compiler daemon of `gokt serve`, one per user and toolchain, started and owned by the native `gokt`, which is its only client
 * (`launcher/src/main/kotlin/Serve.kt`). The Gradle tasks, the IDE sync and the shell all run the native `gokt`, so they all compile here.
 *
 * `java <options> -cp <toolchain> gokotlin.cli.ServeMain <dir> <key> <idleMinutes> <restartAfter>`: [dir] is the user's serve directory (`~/.gokt/serve`, 0700), [key] the
 * [identity] of the toolchain. The daemon
 * 1. takes the lock `<key>.lock` (an OS file lock held for its life, so at most one daemon per key: a second start exits with [ALREADY_SERVING] after waiting a moment for a
 *    retiring one);
 * 2. writes a random token to `<key>.token` (0600) and listens on the unix socket `<key>.sock` (0600; on Windows the token is the guard, the socket file has the ACL of the
 *    user's profile);
 * 3. serves connections, one line each way ([PROTOCOL]):
 * ```
 * gokt   -> daemon   gokt-serve 1 <token> compile <identity> <request format> <absolute request file>\n env <n>\n<n bytes: KEY=value\0...>
 * daemon -> gokt     queued <ahead>\n                       (optional: another compile runs)
 * daemon -> gokt     start <pid> <build number>\n          the compile can begin; gokt answers go\n, or closes the connection (it gave up waiting)
 * daemon -> gokt     out <n>\n<bytes> | err <n>\n<bytes>    the compiler's stdout / stderr, as written
 * daemon -> gokt     exit <code>\n                          the end of the compile (the response file is written for 0 and 1)
 * daemon -> gokt     retry <reason>\n                       the daemon retires (memory, builds, idle, stop, changed jars) before this compile: start a new one
 * daemon -> gokt     refuse <what> <ours>\n                 another protocol, toolchain identity or request format: compile elsewhere
 * gokt   -> daemon   gokt-serve 1 <token> status\n          daemon -> gokt: status <key=value ...>\n
 * gokt   -> daemon   gokt-serve 1 <token> stop\n            daemon -> gokt: stopping\n; it ends after the compile in progress
 * ```
 * A connection with a wrong token is closed without an answer.
 *
 * Compiles run one at a time (Q27, [WorkerEntry]); each carries the environment of the `gokt` that sent it, the daemon's own is never read for a build. The memory rules of
 * P-249 (ADR-0032): an `OutOfMemoryError` ends the connection without an exit code (the `gokt` compiles again in a JVM of its own, Q531); after a compile, a heap above 60 % after a collection, more than `restartAfter` builds, or (Linux) a resident size above the heap limit plus [RSS_HEADROOM]
 * retire the daemon; the next `gokt` starts a fresh one. It also ends after `idleMinutes` without a compile, when a jar of its class path changed (a toolchain upgraded in
 * place) and when its socket file is gone. Ctrl-C and a closed terminal do not reach it (SIGINT, SIGHUP ignored): it is a child of the `gokt` that happened to start it.
 */
object ServeMain {
    const val PROTOCOL = 1
    const val HELLO = "gokt-serve"

    /** The exit code of a daemon that found another one holding the lock of its key: the `gokt` that started it connects to that one. */
    const val ALREADY_SERVING = 75

    /** What a daemon may use beyond its heap limit before it retires (metaspace, code cache, the compiler's native memory: 0.5 to 0.75 GB measured in P-188). */
    const val RSS_HEADROOM = 1L shl 30

    /**
     * The identity of a toolchain class path, the key of its daemon: the first 16 hex digits of the SHA-256 of `gokt-serve\n` and one line `<file name> <size>\n` per entry,
     * sorted (a directory has size -1, a missing entry no line). The same jars in another place (the Gradle cache, `~/.gokt/jars`, an installed distribution) are the same
     * toolchain, so the shell and Gradle share one daemon; the launcher computes the same (`serveIdentity`).
     */
    fun identity(classpath: List<Path>): String {
        val lines = classpath.mapNotNull { p ->
            when {
                Files.isDirectory(p) -> "${p.fileName} -1"
                Files.isRegularFile(p) -> "${p.fileName} ${Files.size(p)}"
                else -> null
            }
        }.sorted()
        val text = "gokt-serve\n" + lines.joinToString("") { "$it\n" }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(16)
    }

    private fun classpath(): List<Path> = System.getProperty("java.class.path").split(java.io.File.pathSeparator).filter { it.isNotEmpty() }.map { Path.of(it) }

    /** Size and modification time of every class path entry: a change means the toolchain was replaced under the running daemon. */
    private fun stamps(entries: List<Path>): List<String> = entries.map { p ->
        try { "${Files.size(p)} ${Files.getLastModifiedTime(p).toMillis()}" } catch (e: IOException) { "-" }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size != 4) { System.err.println("usage: java -cp <gokotlin toolchain> gokotlin.cli.ServeMain <dir> <key> <idleMinutes> <restartAfter>"); Runtime.getRuntime().halt(2) }
        ignoreTerminalSignals()
        Daemon(Path.of(args[0]), args[1], (args[2].toLongOrNull() ?: 10L) * 60_000L, args[3].toIntOrNull() ?: 200).run()
    }

    /** Ctrl-C and a hang-up of the terminal of the `gokt` that started this process must not end it: it serves other builds. */
    private fun ignoreTerminalSignals() {
        for (name in listOf("INT", "HUP")) {
            try { sun.misc.Signal.handle(sun.misc.Signal(name), sun.misc.SignalHandler.SIG_IGN) } catch (e: IllegalArgumentException) { /* no such signal here (HUP on Windows) */ }
        }
    }

    /** One stream of the compiler as frames `<kind> <n>\n<bytes>` on [out]; a client that went away is noted, the compile goes on without its output. */
    private class Frames(private val out: OutputStream, private val kind: String) : OutputStream() {
        @Volatile var broken = false
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len <= 0 || broken) return
            try {
                synchronized(out) { out.write("$kind $len\n".toByteArray()); out.write(b, off, len); out.flush() }
            } catch (e: IOException) { broken = true }
        }
    }

    /** `System.out` / `System.err` of the daemon: the frames of the compile in progress, else the log file (the streams the process started with). */
    private class Switch(private val fallback: OutputStream) : OutputStream() {
        @Volatile var target: OutputStream? = null
        private fun current() = target ?: fallback
        override fun write(b: Int) = current().write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = current().write(b, off, len)
        override fun flush() = current().flush()
    }

    private class Daemon(private val dir: Path, private val key: String, private val idleMillis: Long, private val restartAfter: Int) {
        private val pid = ProcessHandle.current().pid()
        private val started = System.currentTimeMillis()
        private val entries = classpath()
        private val ownIdentity = identity(entries)
        private val ownStamps = stamps(entries)
        private val socketPath = dir.resolve("$key.sock")
        private val tokenPath = dir.resolve("$key.token")
        private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        private val compileLock = Any()
        private val builds = AtomicInteger()
        /** Compiles queued or running. */
        private val active = AtomicInteger()
        private val lastActivity = AtomicLong(System.nanoTime())
        @Volatile private var closing: String? = null
        private var lock: Pair<FileChannel, FileLock>? = null
        private lateinit var server: ServerSocketChannel
        private var socketKey: Any? = null
        private val readers = Executors.newCachedThreadPool { r -> Thread(r, "gokt-serve-read").apply { isDaemon = true } }
        private val logStream: PrintStream = System.out
        private val out = Switch(System.out)
        private val err = Switch(System.err)

        fun run() {
            log("starting: pid $pid, ${BuildInfo.line}, identity $ownIdentity, heap limit ${Runtime.getRuntime().maxMemory() / (1 shl 20)} MB")
            if (key != ownIdentity) log("the key $key is not the identity of this class path ($ownIdentity): clients that compute $key are refused")
            Files.createDirectories(dir)
            restrict(dir, "rwx------")
            if (!takeLock()) {
                log("another daemon holds ${dir.resolve("$key.lock")}: ending")
                Runtime.getRuntime().halt(ALREADY_SERVING)
            }
            // the lock is held: a socket file of this key is a stale one (its daemon died)
            try { FileChannel.open(dir.resolve("$key.log"), StandardOpenOption.WRITE).use { if (it.size() > 1L shl 20) it.truncate(0) } } catch (e: IOException) { }
            writeToken()
            Files.deleteIfExists(socketPath)
            server = ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(socketPath))
            restrict(socketPath, "rw-------")
            socketKey = fileKey(socketPath)
            System.setOut(PrintStream(out, true, Charsets.UTF_8))
            System.setErr(PrintStream(err, true, Charsets.UTF_8))
            System.setIn(java.io.ByteArrayInputStream(ByteArray(0)))
            Thread({ watch() }, "gokt-serve-watch").apply { isDaemon = true }.start()
            log("listening on $socketPath")
            while (true) {
                val conn = try { server.accept() } catch (e: IOException) { break }
                Thread({ conn.use { c -> try { handle(c) } catch (e: IOException) { } } }, "gokt-serve-conn").apply { isDaemon = true }.start()
            }
            // the listener was closed (retired or stopped): end when the compile in progress and the queued ones (which get `retry`) are done
            while (active.get() > 0) Thread.sleep(50)
            end()
        }

        /** A line in the log file (the stdout the process started with, `<key>.log`), never to a client. */
        private fun log(line: String) = logStream.println("gokt serve: $line")

        private fun end(): Nothing {
            log("ending (${closing ?: "stopped"}) after $builds builds")
            Runtime.getRuntime().halt(0)
            throw IllegalStateException()
        }

        private fun takeLock(): Boolean {
            val channel = FileChannel.open(dir.resolve("$key.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            // a daemon that retires gives its lock up within a moment; a live one keeps it
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (true) {
                val l = channel.tryLock()
                if (l != null) {
                    lock = channel to l
                    val _ = runCatching { channel.truncate(0); channel.write(ByteBuffer.wrap("$pid\n".toByteArray())) }
                    return true
                }
                if (System.nanoTime() > deadline) { channel.close(); return false }
                Thread.sleep(100)
            }
        }

        private fun writeToken() {
            val tmp = dir.resolve("$key.token.$pid")
            Files.deleteIfExists(tmp)
            Files.newByteChannel(tmp, setOf(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), *permissions("rw-------")).use { it.write(ByteBuffer.wrap("$token\n".toByteArray())) }
            Files.move(tmp, tokenPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }

        /** Every few seconds: idle time, changed jars, a socket file that is gone. */
        private fun watch() {
            while (true) {
                Thread.sleep(2_000)
                if (active.get() > 0 || closing != null) continue
                when {
                    (System.nanoTime() - lastActivity.get()) / 1_000_000 > idleMillis -> retire("idle for ${idleMillis / 60_000} minutes")
                    stamps(entries) != ownStamps -> retire("the toolchain jars changed")
                    fileKey(socketPath) != socketKey -> { closing = "the socket file $socketPath is gone"; end() }
                }
                if (closing != null && active.get() == 0) end()
            }
        }

        /** Stops taking compiles: the socket and the token go, the compile in progress ends, the queued ones get `retry`, then the process ends ([run]). */
        private fun retire(reason: String) {
            synchronized(this) {
                if (closing != null) return
                closing = reason
            }
            log("retiring: $reason")
            // still ours: the lock is held, no other daemon of this key can have bound the path
            try { Files.deleteIfExists(socketPath) } catch (e: IOException) { }
            try { Files.deleteIfExists(tokenPath) } catch (e: IOException) { }
            try { server.close() } catch (e: IOException) { }
        }

        private fun handle(conn: SocketChannel) {
            val input = Channels.newInputStream(conn)
            val output = BufferedOutputStream(Channels.newOutputStream(conn), 1 shl 16)
            fun reply(line: String) { synchronized(output) { output.write("$line\n".toByteArray()); output.flush() } }
            val line = readLine(input, conn, 10_000) ?: return
            val parts = line.split(' ', limit = 7)
            if (parts.size < 4 || parts[0] != HELLO || parts[2] != token) return
            if (parts[1] != PROTOCOL.toString()) { reply("refuse protocol $PROTOCOL"); return }
            when (parts[3]) {
                "status" -> reply("status " + status())
                "stop" -> { reply("stopping"); retire("stopped by gokt serve --stop") }
                "compile" -> if (parts.size == 7) compile(parts[4], parts[5], parts[6], input, conn, output, ::reply) else reply("refuse request -")
                else -> reply("refuse request -")
            }
        }

        private fun status(): String {
            val rt = Runtime.getRuntime()
            val idle = (System.nanoTime() - lastActivity.get()) / 1_000_000
            return "pid=$pid version=${BuildInfo.version} kotlin=${BuildInfo.kotlin} identity=$ownIdentity started=$started builds=$builds active=${active.get()} " +
                "idle=$idle idleLimit=$idleMillis heapUsed=${rt.totalMemory() - rt.freeMemory()} heapCommitted=${rt.totalMemory()} heapMax=${rt.maxMemory()} " +
                "rss=${rss() ?: -1} restartAfter=$restartAfter"
        }

        private fun compile(identity: String, format: String, request: String, input: InputStream, conn: SocketChannel, output: OutputStream, reply: (String) -> Unit) {
            val env = readEnvironment(input, conn) ?: return
            if (identity != ownIdentity) { reply("refuse identity $ownIdentity"); return }
            if (format != CompileRequest.FORMAT.toString()) { reply("refuse format ${CompileRequest.FORMAT}"); return }
            val path = Path.of(request)
            if (!path.isAbsolute) { reply("refuse request -"); return }
            active.incrementAndGet()
            try {
                closing?.let { reply("retry $it"); return }
                if (stamps(entries) != ownStamps) { retire("the toolchain jars changed"); reply("retry the toolchain jars changed"); return }
                val ahead = active.get() - 1
                if (ahead > 0) reply("queued $ahead")
                synchronized(compileLock) {
                    closing?.let { reply("retry $it"); return }
                    reply("start $pid ${builds.get() + 1}")
                    // gokt may have given up waiting (it compiles elsewhere then): only a `go` starts the compile, so the two never write the same gen/
                    if (readLine(input, conn, 10_000) != "go") return
                    builds.incrementAndGet()
                    val stdout = Frames(output, "out")
                    val stderr = Frames(output, "err")
                    out.target = stdout
                    err.target = stderr
                    var fatal: Throwable? = null
                    val code = try {
                        WorkerEntry.run(listOf(CompileMain.WORKER_KIND, path.toString()), path.parent.toString(), BindSetup.environment(listOf("build"), env, System.err))
                    } catch (t: Throwable) {
                        if (t is OutOfMemoryError) fatal = t
                        else {
                            System.err.println("gokt: internal error in the compiler daemon: $t")
                            t.stackTrace.take(15).forEach { System.err.println("    at $it") }
                        }
                        2
                    } finally {
                        System.out.flush(); System.err.flush()
                        out.target = null
                        err.target = null
                    }
                    lastActivity.set(System.nanoTime())
                    // Q531: no exit code for a compile that ran out of memory: the connection ends, and gokt compiles it again in a JVM of its own
                    if (fatal != null) { log("build ${builds.get()} ran out of memory: $fatal"); retire("out of memory"); return }
                    try { reply("exit $code") } catch (e: IOException) { }
                    retireReason()?.let { retire(it) }
                }
            } finally {
                active.decrementAndGet()
                lastActivity.set(System.nanoTime())
            }
        }

        /** The memory rules of P-249 and the build limit, checked after every compile ([retireRule]). */
        private fun retireReason(): String? {
            val rt = Runtime.getRuntime()
            fun used() = rt.totalMemory() - rt.freeMemory()
            return retireRule(builds.get(), restartAfter, rt.maxMemory(), used(), { System.gc(); used() }, rss())
        }

        /** `env <n>\n` and n bytes of `KEY=value` entries ended by NUL; a later entry wins, as for a process. Null when the client sent something else or nothing. */
        private fun readEnvironment(input: InputStream, conn: SocketChannel): Map<String, String>? {
            val header = readLine(input, conn, 10_000) ?: return null
            val n = header.removePrefix("env ").toIntOrNull()?.takeIf { header.startsWith("env ") && it >= 0 && it <= 64 shl 20 } ?: return null
            val bytes = readBytes(input, conn, n, 10_000) ?: return null
            val env = LinkedHashMap<String, String>()
            for (entry in String(bytes, Charsets.UTF_8).split('\u0000')) {
                val eq = entry.indexOf('=', 1) // a Windows variable may start with '=' (=C:=C:\x)
                if (eq > 0) env[entry.substring(0, eq)] = entry.substring(eq + 1)
            }
            return env
        }

        /** The next line (without the newline, at most 64 KiB) within [millis]; null on the end of the input, a too long line or the time running out (the connection is closed). */
        private fun readLine(input: InputStream, conn: SocketChannel, millis: Long): String? = timed(conn, millis) { lineOf(input) }

        private fun readBytes(input: InputStream, conn: SocketChannel, n: Int, millis: Long): ByteArray? = timed(conn, millis) {
            val b = input.readNBytes(n)
            if (b.size == n) b else null
        }

        /** A unix socket channel has no read time-out: the read runs on a helper thread, and the channel is closed when it takes too long. */
        private fun <T> timed(conn: SocketChannel, millis: Long, read: () -> T?): T? {
            val f = CompletableFuture.supplyAsync({ try { read() } catch (e: IOException) { null } }, readers)
            return try {
                f.get(millis, TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                try { conn.close() } catch (x: IOException) { }
                null
            } catch (e: Exception) {
                null
            }
        }
    }

    /**
     * Why a daemon retires after a compile, or null: [builds] reached [restartAfter]; the heap in use is at 60 % of [heapMax] or more
     * also after a collection ([usedAfterGc], called only then); the resident size [rss] (null: unknown, not Linux) is above
     * [heapMax] + [RSS_HEADROOM], the documented ceiling (ADR-0032, P-254).
     */
    internal fun retireRule(builds: Int, restartAfter: Int, heapMax: Long, used: Long, usedAfterGc: () -> Long, rss: Long?): String? {
        if (builds >= restartAfter) return "served $restartAfter builds"
        if (used >= heapMax * 6 / 10 && usedAfterGc() >= heapMax * 6 / 10) return "the heap is above 60 % after a collection"
        val ceiling = heapMax + RSS_HEADROOM
        if (rss != null && rss > ceiling) return "the resident size ${rss / (1 shl 20)} MB is above the ceiling ${ceiling / (1 shl 20)} MB"
        return null
    }

    /** The resident size of this process from `/proc/self/status` (Linux), else null. */
    fun rss(): Long? = try {
        Files.readAllLines(Path.of("/proc/self/status")).firstOrNull { it.startsWith("VmRSS:") }?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()?.let { it * 1024 }
    } catch (e: Exception) { null }

    private fun permissions(mode: String): Array<java.nio.file.attribute.FileAttribute<*>> =
        if (posix) arrayOf(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(mode))) else emptyArray()

    private val posix = java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")

    /** Sets the POSIX permissions [mode] of [path] where the file system has them (not on Windows, where the user's profile directory is the guard). */
    private fun restrict(path: Path, mode: String) {
        if (posix) try { Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(mode)) } catch (e: IOException) { }
    }

    /** The identity of the file at [path] (device and inode on Unix), null when it is gone. */
    private fun fileKey(path: Path): Any? = try {
        Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes::class.java, java.nio.file.LinkOption.NOFOLLOW_LINKS).let { it.fileKey() ?: it.creationTime() }
    } catch (e: IOException) { null }

    private fun lineOf(input: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) return buf.toString(Charsets.UTF_8)
            if (buf.size() >= 1 shl 16) return null
            buf.write(b)
        }
    }
}
