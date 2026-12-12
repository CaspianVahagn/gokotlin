package gokotlin.cli

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * P-254: the compiler daemon of `gokt serve` (`ServeMain`) with its real client, the native `gokt` of this checkout (`GOKT_NATIVE`), and the installed distribution as the
 * toolchain (`GOKT_JVM_HOME`). Every test has its own serve directory, so the developer's daemons in `~/.gokt/serve` are neither used nor counted; the daemons of a test are
 * stopped after it. The Gradle side (two Gradle daemons, a shell and the IDE sync building at once) is `GokotlinPluginTest`.
 */
class ServeTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val native = System.getenv("GOKT_NATIVE") ?: error("GOKT_NATIVE is not set: the cli tests run the native gokt of this checkout")
    private val dist = repo.resolve("cli/build/install/gokt")
    private val dirs = ArrayList<Path>()

    private class Run(val code: Int, val out: String, val err: String) {
        /** The daemon process that compiled, from the verbose line `compiling in the compiler daemon (pid N, build M)`; null when none did. */
        val daemon: Long? get() = Regex("""compiling in the compiler daemon \(pid (\d+), build \d+\)""").find(err)?.groupValues?.get(1)?.toLong()
        override fun toString() = "exit $code\n--- stdout\n$out--- stderr\n$err"
    }

    private fun project(parent: Path, name: String, message: String = "hello gokt"): Path {
        val p = parent.resolve(name)
        Files.createDirectories(p.resolve("src/main/kotlin/hello"))
        Files.writeString(p.resolve("go.mod"), "module example.com/$name\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        Files.writeString(p.resolve("src/main/kotlin/hello/Main.kt"), "package hello\n\nimport go.strings.*\n\nfun main() {\n    println(toUpper(\"$message\"))\n}\n")
        return p
    }

    /** The environment of a user whose serve directory is [serve] (`GOKT_SERVE_DIR`), or whose `GOKT_HOME` is [home]. */
    private fun env(serve: Path? = null, home: Path? = null, jvmHome: Path = dist, extra: Map<String, String> = emptyMap()): Map<String, String> {
        serve?.let { dirs.add(it) }
        home?.let { dirs.add(it.resolve("serve")) }
        val base = System.getenv().filterKeys { !it.startsWith("GOKT_") || it == "GOKT_AOT" }
        return base + mapOf(
            "GOKT_JVM_HOME" to jvmHome.toString(), "GOKT_JAVA_HOME" to System.getProperty("java.home"), "GOKT_BIND_DIR" to repo.resolve("bind").toString(), "GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOKT_VERBOSE" to "1",
            "GOKT_SERVE_HEAP" to "768m", "GOKT_SERVE_IDLE_MINUTES" to "2",
        ) + (serve?.let { mapOf("GOKT_SERVE_DIR" to it.toString()) } ?: emptyMap()) + (home?.let { mapOf("GOKT_HOME" to it.toString()) } ?: emptyMap()) + extra
    }

    private fun gokt(dir: Path, env: Map<String, String>, vararg args: String, onErrLine: (String) -> Unit = {}): Run {
        val pb = ProcessBuilder(listOf(native) + args).directory(dir.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        p.outputStream.close()
        val out = java.util.concurrent.CompletableFuture.supplyAsync { p.inputStream.readAllBytes().toString(Charsets.UTF_8) }
        val err = StringBuilder()
        p.errorStream.bufferedReader().forEachLine { err.append(it).append('\n'); onErrLine(it) }
        assertTrue(p.waitFor(5, TimeUnit.MINUTES), "gokt ${args.toList()} did not end")
        return Run(p.exitValue(), out.get(), err.toString())
    }

    /** The live daemons of [serve]. */
    private fun daemons(serve: Path): List<ProcessHandle> = ProcessHandle.allProcesses().filter { h ->
        val cmd = h.info().commandLine().orElse("")
        h.isAlive && cmd.contains(ServeMain::class.java.name) && cmd.contains(serve.toString())
    }.toList()

    private fun waitForExit(pid: Long, seconds: Long = 30): Boolean {
        val h = ProcessHandle.of(pid).orElse(null) ?: return true
        return try { h.onExit().get(seconds, TimeUnit.SECONDS); true } catch (e: java.util.concurrent.TimeoutException) { false }
    }

    @AfterEach
    fun stopDaemons() {
        for (d in dirs) for (h in daemons(d)) { h.destroyForcibly(); h.onExit().get(30, TimeUnit.SECONDS) }
    }

    private fun mode(p: Path): String = PosixFilePermissions.toString(Files.getPosixFilePermissions(p))

    @Test
    fun `the identity of a toolchain is what the native gokt computes`(@TempDir tmp: Path) {
        Files.writeString(tmp.resolve("x-1.jar"), "abc")
        Files.writeString(tmp.resolve("y.jar"), "hello")
        // launcher/src/test/kotlin/ServeTest.kt asserts the same value for the same names and sizes
        assertEquals("8e7e256fe302d807", ServeMain.identity(listOf(tmp.resolve("y.jar"), tmp.resolve("x-1.jar"), tmp.resolve("missing.jar"))))
    }

    @Test
    fun `the memory ceiling is the heap limit plus 1 GiB of resident size, and the 60 percent rule collects first`() {
        val mb = 1L shl 20
        val heap = 2048 * mb
        var collected = 0
        fun rule(builds: Int = 5, used: Long = 100 * mb, afterGc: Long = 100 * mb, rss: Long? = 1500 * mb) =
            ServeMain.retireRule(builds, 200, heap, used, { collected++; afterGc }, rss)
        assertEquals(null, rule())
        assertEquals(0, collected, "no collection below 60 %")
        assertEquals("served 200 builds", rule(builds = 200))
        assertEquals(null, rule(used = 1300 * mb, afterGc = 400 * mb))
        assertEquals(1, collected)
        assertEquals("the heap is above 60 % after a collection", rule(used = 1300 * mb, afterGc = 1250 * mb))
        assertEquals(null, rule(rss = heap + ServeMain.RSS_HEADROOM), "at the ceiling (3 GiB with the default 2g heap)")
        assertEquals("the resident size 3073 MB is above the ceiling 3072 MB", rule(rss = heap + ServeMain.RSS_HEADROOM + mb))
        assertEquals(null, rule(rss = null), "unknown resident size (not Linux)")
    }

    @Test
    fun `several gokt at once share one daemon, which compiles one request after the other and sends each its own output`(@TempDir tmp: Path) {
        val serve = tmp.resolve("serve")
        val env = env(serve)
        val projects = (1..3).map { project(tmp, "p$it", "hello $it") }
        val live = ConcurrentLinkedQueue<Pair<Long, Set<Long>>>()
        val sampling = AtomicBoolean(true)
        val sampler = Thread { while (sampling.get()) { live += System.nanoTime() to daemons(serve).map { it.pid() }.toSet(); Thread.sleep(50) } }.also { it.isDaemon = true; it.start() }
        val pool = Executors.newFixedThreadPool(4)
        val runs = try {
            // three builds and a `gokt serve` at the same moment: whichever starts a daemon, all of them use one
            val builds = projects.map { p -> pool.submit<Run> { gokt(p, env, "build") } }
            val serveRun = pool.submit<Run> { gokt(tmp, env, "serve") }
            builds.map { it.get(5, TimeUnit.MINUTES) } + serveRun.get(5, TimeUnit.MINUTES)
        } finally {
            pool.shutdownNow()
        }
        runs.forEach { assertEquals(0, it.code, it.toString()) }
        val pids = runs.take(3).map { it.daemon }
        assertTrue(pids.all { it != null } && pids.toSet().size == 1, "one daemon compiled all three: $runs")
        assertTrue(runs[3].out.startsWith("gokt: compiler daemon ${pids[0]} "), runs[3].toString())
        projects.forEachIndexed { i, p ->
            assertTrue(Files.readString(p.resolve("gen/cmd/hello/Main.go")).contains("\"hello ${i + 1}\""), "each its own gen/")
        }
        // the queue: a build that waited was told so (only with GOKT_VERBOSE), and every build ran on its own (Q27)
        val status = gokt(tmp, env, "serve", "--status")
        assertTrue(status.out.contains(", 3 builds "), status.toString())

        // a short-lived JVM that lost the race for the lock is no compiler: a live daemon is one that lives 2 s or more
        sampling.set(false); sampler.join()
        val lifetime = HashMap<Long, Pair<Long, Long>>()
        for ((t, set) in live) for (pid in set) lifetime.merge(pid, t to t) { a, b -> minOf(a.first, b.first) to maxOf(a.second, b.second) }
        val longLived = lifetime.filterValues { (a, b) -> b - a >= 2_000_000_000L }.keys
        assertEquals(setOf(pids[0]), longLived, "one compiler JVM: ${lifetime.mapValues { (_, v) -> (v.second - v.first) / 1_000_000 }} ms")

        // the files of the user's serve directory: the directory, the socket and the token only for the user
        val key = Files.list(serve).use { s -> s.map { it.fileName.toString() }.filter { it.endsWith(".sock") }.toList() }.single().removeSuffix(".sock")
        assertEquals("rwx------", mode(serve))
        assertEquals("rw-------", mode(serve.resolve("$key.sock")))
        assertEquals("rw-------", mode(serve.resolve("$key.token")))

        // the rule of P-249: after restartAfter builds the daemon retires and the next build starts a fresh one
        gokt(tmp, env, "serve", "--stop")
        assertTrue(waitForExit(pids[0]!!))
        val limited = env + ("GOKT_SERVE_RESTART_AFTER" to "2")
        val a = gokt(projects[0], limited, "build", "--no-cache")
        val b = gokt(projects[0], limited, "build", "--no-cache")
        val c = gokt(projects[0], limited, "build", "--no-cache")
        listOf(a, b, c).forEach { assertEquals(0, it.code, it.toString()) }
        assertEquals(a.daemon, b.daemon, "$a\n$b")
        assertNotEquals(b.daemon, c.daemon, "a fresh daemon after two builds: $c")
        assertTrue(waitForExit(b.daemon!!), "the retired daemon ends")
    }

    @Test
    fun `a daemon killed during a compile costs no build, and its stale socket is replaced by the next daemon`(@TempDir tmp: Path) {
        val serve = tmp.resolve("serve")
        val env = env(serve)
        val p = project(tmp, "k")
        var killed: Long? = null
        val run = gokt(p, env, "build") { line ->
            // the first compile of a fresh daemon loads the compiler: seconds, so the kill lands in the middle of it
            Regex("""compiling in the compiler daemon \(pid (\d+),""").find(line)?.let { m ->
                killed = m.groupValues[1].toLong()
                ProcessHandle.of(killed!!).ifPresent { it.destroyForcibly() }
            }
        }
        assertEquals(0, run.code, run.toString())
        assertTrue(killed != null, run.toString())
        assertTrue(run.err.contains("gokt: the compiler daemon ended during the compile"), run.toString())
        assertTrue(Files.isRegularFile(p.resolve("gen/cmd/hello/Main.go")))
        assertTrue(waitForExit(killed!!))
        val sockets = Files.list(serve).use { s -> s.filter { it.fileName.toString().endsWith(".sock") }.toList() }
        assertEquals(1, sockets.size, "the dead daemon's socket file is still there")

        val next = gokt(p, env, "build", "--no-cache")
        assertEquals(0, next.code, next.toString())
        assertTrue(next.daemon != null && next.daemon != killed, "a new daemon on the stale socket's path: $next")
        assertTrue(next.err.contains("gokt: started the compiler daemon"), next.toString())
    }

    @Test
    fun `a toolchain replaced under its running daemon retires it, and another toolchain gets a daemon of its own`(@TempDir tmp: Path) {
        val serve = tmp.resolve("serve")
        val home = tmp.resolve("toolchain")
        Files.walk(dist.resolve("lib")).use { s -> s.filter { Files.isRegularFile(it) }.forEach { f -> Files.createDirectories(home.resolve("lib")); Files.copy(f, home.resolve("lib").resolve(f.fileName)) } }
        val env = env(serve, jvmHome = home)
        val p = project(tmp, "u")
        val first = gokt(p, env, "build")
        assertEquals(0, first.code, first.toString())
        val old = first.daemon!!

        // the jars are replaced in place (the same names and sizes, a new time: a rebuilt distribution of the same version): the daemon ends, the next build gets a new one
        Files.list(home.resolve("lib")).use { s -> s.forEach { Files.setLastModifiedTime(it, FileTime.fromMillis(System.currentTimeMillis() + 5_000)) } }
        val second = gokt(p, env, "build", "--no-cache")
        assertEquals(0, second.code, second.toString())
        assertTrue(second.daemon != null && second.daemon != old, second.toString())
        assertTrue(waitForExit(old), "the daemon of the replaced jars ends")
        val log = Files.list(serve).use { s -> s.filter { it.fileName.toString().endsWith(".log") }.toList() }.single()
        assertTrue(Files.readString(log).contains("retiring: the toolchain jars changed"), Files.readString(log))

        // another toolchain (a jar more): its own daemon next to the first one's
        java.util.zip.ZipOutputStream(Files.newOutputStream(home.resolve("lib/zz-extra.jar"))).use { z -> z.putNextEntry(java.util.zip.ZipEntry("gokotlin/extra.txt")); z.write("x".toByteArray()); z.closeEntry() }
        val third = gokt(p, env, "build", "--no-cache")
        assertEquals(0, third.code, third.toString())
        assertTrue(third.daemon != null && third.daemon != second.daemon, third.toString())
        val status = gokt(tmp, env, "serve", "--status")
        assertEquals(2, status.out.lines().count { it.startsWith("gokt: compiler daemon ") }, status.toString())
        val stop = gokt(tmp, env, "serve", "--stop")
        assertEquals(2, stop.out.lines().count { it.startsWith("gokt: stopping the compiler daemon ") }, stop.toString())
        assertTrue(waitForExit(second.daemon!!) && waitForExit(third.daemon!!))
        assertEquals("gokt: no compiler daemon runs ($serve)\n", gokt(tmp, env, "serve", "--status").out)
    }

    @Test
    fun `two users have their own daemons, and a connection without the user's token is not served`(@TempDir tmp: Path) {
        val alice = tmp.resolve("alice")
        val bob = tmp.resolve("bob")
        val a = gokt(project(tmp, "a"), env(home = alice), "build")
        val b = gokt(project(tmp, "b"), env(home = bob), "build")
        assertEquals(0, a.code, a.toString())
        assertEquals(0, b.code, b.toString())
        assertTrue(a.daemon != null && b.daemon != null && a.daemon != b.daemon, "$a\n$b")
        assertEquals("rwx------", mode(alice.resolve("serve")))

        val socket = Files.list(alice.resolve("serve")).use { s -> s.filter { it.fileName.toString().endsWith(".sock") }.toList() }.single()
        val token = Files.readString(socket.resolveSibling(socket.fileName.toString().removeSuffix(".sock") + ".token")).trim()
        fun ask(line: String): String = SocketChannel.open(StandardProtocolFamily.UNIX).use { ch ->
            ch.connect(UnixDomainSocketAddress.of(socket))
            ch.write(ByteBuffer.wrap(line.toByteArray()))
            String(java.nio.channels.Channels.newInputStream(ch).readAllBytes(), Charsets.UTF_8)
        }
        assertEquals("", ask("gokt-serve 1 ${"0".repeat(32)} status\n"), "another user's token: closed without an answer")
        assertEquals("", ask("gokt-serve 1 ${"0".repeat(32)} stop\n"))
        assertTrue(ask("gokt-serve 1 $token status\n").startsWith("status pid=${a.daemon} "))
        assertEquals("refuse protocol 1\n", ask("gokt-serve 2 $token status\n"))
        assertTrue(ProcessHandle.of(a.daemon!!).isPresent, "the daemon still runs")
    }

    @Test
    fun `a daemon busy longer than GOKT_SERVE_WAIT lets the waiting build compile in a JVM of its own, and GOKT_SERVE=off starts none`(@TempDir tmp: Path) {
        val serve = tmp.resolve("serve")
        val env = env(serve, extra = mapOf("GOKT_SERVE_WAIT" to "1"))
        val first = project(tmp, "f")
        val second = project(tmp, "s")
        val pool = Executors.newFixedThreadPool(2)
        val (one, two) = try {
            // the first compile of a fresh daemon takes seconds: the build that queues behind it gives up after 1 s
            val a = pool.submit<Run> { gokt(first, env, "build") }
            while (daemons(serve).isEmpty()) Thread.sleep(20)
            Thread.sleep(300)
            val b = pool.submit<Run> { gokt(second, env, "build") }
            a.get(5, TimeUnit.MINUTES) to b.get(5, TimeUnit.MINUTES)
        } finally {
            pool.shutdownNow()
        }
        assertEquals(0, one.code, one.toString())
        assertEquals(0, two.code, two.toString())
        // usually the first build is the daemon's and the second waits; when the second reached the daemon first, the roles are the other way round
        val (served, waited) = if (one.daemon != null) one to two else two to one
        assertTrue(served.daemon != null && waited.daemon == null, "$one\n$two")
        assertTrue(waited.err.contains("the compiler daemon was busy for more than 1 s (GOKT_SERVE_WAIT); compiling in a JVM of its own"), waited.toString())
        assertTrue(Files.isRegularFile(first.resolve("gen/cmd/hello/Main.go")) && Files.isRegularFile(second.resolve("gen/cmd/hello/Main.go")))
        // the daemon did not compile the request it was left with (gen/ would be written twice): one build
        Thread.sleep(500)
        val status = gokt(tmp, env, "serve", "--status")
        assertTrue(status.out.contains(", 1 builds "), status.toString())

        val offServe = tmp.resolve("off")
        val off = gokt(project(tmp, "o"), env(offServe, extra = mapOf("GOKT_SERVE" to "off")), "build")
        assertEquals(0, off.code, off.toString())
        assertEquals(null, off.daemon, off.toString())
        assertFalse(Files.exists(offServe), "no daemon, no serve directory")
    }
}
