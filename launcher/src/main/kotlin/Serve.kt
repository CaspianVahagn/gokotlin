import go.bufio.Reader
import go.bufio.newReader
import go.crypto.sha256.new
import go.io.fs.FileMode
import go.io.readFull
import go.net.Conn
import go.net.dial
import go.os.O_APPEND
import go.os.O_CREATE
import go.os.O_WRONLY
import go.os.chmod
import go.os.environ
import go.os.exec.command
import go.os.getenv
import go.os.openFile
import go.os.statResult
import go.os.stderr
import go.os.stdout
import go.path.filepath.join
import go.time.Millisecond
import go.time.Second
import go.time.now
import go.time.sleep

/**
 * P-254 (ADR-0032 amendment "P-254"): `gokt serve`, one warm compiler JVM per user and toolchain, started and owned by this `gokt`. Every compile of `gokt build` / `run` /
 * `test` / `debug` / `export` / `api-*` goes to it, whoever started `gokt`: the shell, the Gradle tasks (which run `gokt`), the IDE sync (a Gradle task). The JVM side is
 * `gokotlin.cli.ServeMain` (cli/.../ServeMain.kt, the protocol is described there).
 *
 * - **Where:** `$GOKT_SERVE_DIR`, else `$GOKT_HOME/serve` (`~/.gokt/serve`), mode 0700. Per toolchain [serveIdentity] `<key>`: the unix socket `<key>.sock` (0600), the
 *   token `<key>.token` (0600; the first line of every connection names it, so on Windows, where the mode bits do not guard, the profile's ACL on the token does), the lock
 *   `<key>.lock` (held by the daemon for its life) and its log `<key>.log`.
 * - **Start:** when no daemon answers, this `gokt` starts `java <daemon options> -cp <toolchain> gokotlin.cli.ServeMain <dir> <key> <idle> <restartAfter>` with its output
 *   in the log, and waits until the socket answers. Two `gokt` that start one at the same moment both connect to the one that got the lock.
 * - **Never a failed build:** a daemon that cannot start, does not answer, refuses the request, is busy longer than `GOKT_SERVE_WAIT` seconds (default 120) or ends during
 *   the compile is replaced by the one-shot JVM of P-252a ([compileViaJvm]) for this compile; one that retires (memory, builds, idle, `--stop`, changed jars) is replaced
 *   by a new daemon.
 * - **Off:** `GOKT_SERVE=off` (also `0`, `false`): every compile in a JVM of its own, as before P-254. The settings of a new daemon: `GOKT_SERVE_HEAP` (default `2g`),
 *   `GOKT_SERVE_IDLE_MINUTES` (10), `GOKT_SERVE_RESTART_AFTER` (200), `GOKT_JVM_OPTS` after them; they apply when this `gokt` starts the daemon, a running one keeps its own.
 */

const val SERVE_PROTOCOL = 1
const val SERVE_MAIN = "gokotlin.cli.ServeMain"

/** `ServeMain.ALREADY_SERVING`: the started daemon found another one holding the lock of its key. */
const val SERVE_ALREADY = 75

const val DEFAULT_SERVE_HEAP = "2g"
const val DEFAULT_SERVE_IDLE_MINUTES = 10
const val DEFAULT_SERVE_RESTART_AFTER = 200
const val DEFAULT_SERVE_WAIT_SECONDS = 120

/** The longest socket path that every OS takes (`sun_path` is 104 bytes on macOS, 108 on Linux, with the closing NUL). */
const val MAX_SOCKET_PATH = 103

/** The JVM options of the daemon before the start-up cache: G1 (it gives memory back while the process idles), the heap limit, the metaspace bound (P-250, ADR-0032). */
fun serveOptions(heap: String): List<String> = listOf("-Xmx$heap", "-XX:MaxMetaspaceSize=512m")

/** Why compiles do not go to a daemon, or null: `GOKT_SERVE=off` (also `0`, `false`). */
fun serveDisabled(env: (String) -> String): String? {
    val v = env("GOKT_SERVE").trim().lowercase()
    return if (v == "off" || v == "0" || v == "false") "GOKT_SERVE=$v" else null
}

/** The directory of the daemons of this user: `GOKT_SERVE_DIR`, else `<GOKT_HOME>/serve`. */
fun serveDir(s: Settings): String = getenv("GOKT_SERVE_DIR").ifEmpty { join(s.home, "serve") }

/**
 * `ServeMain.identity`: the first 16 hex digits of the SHA-256 of `gokt-serve\n` and one line `<file name> <size>\n` per class path entry, sorted (a directory: size -1,
 * a missing entry: no line). The jars of one release are the same wherever they lie (the Gradle cache, `~/.gokt/jars`, an installed distribution): one daemon for all.
 */
fun serveIdentity(classpath: String): String {
    val lines = ArrayList<String>()
    for (p in classpath.split(pathListSeparator())) {
        if (p.isEmpty()) continue
        val info = statResult(p).getOrNull() ?: continue
        lines.add(if (info.isDir()) "${info.name()} -1" else "${info.name()} ${info.size()}")
    }
    val text = StringBuilder("gokt-serve\n")
    for (l in lines.sorted()) text.append(l).append("\n")
    val h = new()!!
    h.write(text.toString().encodeToByteArray())
    return hex(h.sum(null)).substring(0, 16)
}

/** A whole number from the variable [name], else [default]. */
private fun intSetting(name: String, default: Int): Int {
    val v = getenv(name).trim().toIntOrNull()
    return if (v != null && v >= 0) v else default
}

/** A connection to the daemon of [key] in [dir] with its token, or null when none answers there. */
class DaemonConnection(val conn: Conn, val token: String, val reader: Reader)

fun connectDaemon(dir: String, key: String): DaemonConnection? {
    val tokenFile = join(dir, "$key.token")
    val socket = join(dir, "$key.sock")
    if (!isFile(tokenFile) || !exists(socket)) return null
    val token = try {
        readText(tokenFile).trim()
    } catch (e: GoError) {
        return null
    }
    val conn = try {
        dial("unix", socket)
    } catch (e: GoError) {
        return null
    }
    return DaemonConnection(conn, token, newReader(conn))
}

/**
 * One line of the daemon (without the newline), read within [seconds] (0: no limit); null when the connection ends or the time runs out. A line without its
 * newline is the end of the connection too: `readString` returns what came before `io.EOF` (P-341), a frame that a dying daemon cut off.
 */
private fun daemonLine(d: DaemonConnection, seconds: Int): String? {
    try {
        // no limit: a week (a compile does not take that long, and a daemon that hangs is ended by Ctrl-C of the build)
        d.conn.setReadDeadline(now().add(Second * (if (seconds > 0) seconds else 604800)))
        val line = d.reader.readString('\n'.code.toUByte())
        if (!line.endsWith('\n')) return null
        return line.trimEnd('\n', '\r')
    } catch (e: GoError) {
        return null
    }
}

private fun send(d: DaemonConnection, text: String): Boolean {
    try {
        d.conn.write(text.encodeToByteArray())
        return true
    } catch (e: GoError) {
        return false
    }
}

/** What a compile on a daemon ended in: [kind] `done` (with [code]), `retry` (start a new daemon), `fallback` (compile in a JVM of its own, [detail] says why), `lost` (the daemon ended during the compile). */
class DaemonOutcome(val kind: String, val code: Int, val detail: String)

/**
 * Sends the compile request [request] to the daemon on [d] and copies its output frames to this process' stdout and stderr. [identity] and the request format are checked by
 * the daemon (`refuse` when they are not its own). The environment of this process plus [extraEnv] goes with the request: the compile uses it, not the daemon's.
 */
fun compileOnDaemon(d: DaemonConnection, identity: String, request: String, extraEnv: List<String>): DaemonOutcome {
    val envBytes = StringBuilder()
    for (e in environ() + extraEnv) envBytes.append(e).append("\u0000")
    val payload = envBytes.toString().encodeToByteArray()
    if (!send(d, "gokt-serve $SERVE_PROTOCOL ${d.token} compile $identity $REQUEST_FORMAT $request\nenv ${payload.size}\n")) return DaemonOutcome("retry", 0, "the daemon closed the connection")
    try {
        d.conn.write(payload)
    } catch (e: GoError) {
        return DaemonOutcome("retry", 0, "the daemon closed the connection")
    }
    val wait = intSetting("GOKT_SERVE_WAIT", DEFAULT_SERVE_WAIT_SECONDS)
    // the first answer comes at once from a daemon that works; a queued request waits for the compile before it
    var line = daemonLine(d, 10) ?: return DaemonOutcome("retry", 0, "the daemon did not answer")
    if (line.startsWith("queued ")) {
        verboseNote("the compiler daemon is busy (${line.removePrefix("queued ")} ahead); waiting up to $wait s")
        line = daemonLine(d, wait) ?: return DaemonOutcome("fallback", 0, "the compiler daemon was busy for more than $wait s (GOKT_SERVE_WAIT)")
    }
    if (line.startsWith("retry ")) return DaemonOutcome("retry", 0, line.removePrefix("retry "))
    if (line.startsWith("refuse ")) return DaemonOutcome("fallback", 0, "the compiler daemon refused the request (${line.removePrefix("refuse ")})")
    if (!line.startsWith("start ")) return DaemonOutcome("fallback", 0, "the compiler daemon answered '$line'")
    verboseNote("compiling in the compiler daemon (pid ${line.removePrefix("start ").substringBefore(" ")}, build ${line.substringAfterLast(" ")})")
    // from here on the daemon compiles for this gokt: a gokt that had given up would have closed the connection instead
    if (!send(d, "go\n")) return DaemonOutcome("lost", 0, "the connection broke")
    while (true) {
        val frame = daemonLine(d, 0) ?: return DaemonOutcome("lost", 0, "the connection ended before the exit code")
        val kind = frame.substringBefore(" ")
        val value = frame.substringAfter(" ", "")
        if (kind == "exit") return DaemonOutcome("done", value.toIntOrNull() ?: 2, "")
        val n = value.toIntOrNull()
        if ((kind != "out" && kind != "err") || n == null || n < 0) return DaemonOutcome("lost", 0, "the compiler daemon sent '$frame'")
        val bytes = ByteArray(n)
        try {
            readFull(d.reader, bytes)
        } catch (e: GoError) {
            return DaemonOutcome("lost", 0, "the connection ended in the middle of the output")
        }
        if (kind == "out") stdout.write(bytes) else stderr.write(bytes)
    }
}

private fun verboseNote(message: String) {
    if (verboseOutput()) note(message)
}

/**
 * Starts the daemon of [classpath] ([key]) in [dir] and waits until it answers: true when it does (another `gokt` may have started it at the same moment). The JDK is the
 * one of a build ([ensureJdk]); the options are [serveOptions], the start-up cache of P-250 and `GOKT_JVM_OPTS`.
 */
fun startDaemon(s: Settings, version: String, classpath: String, dir: String, key: String, tui: gokotlin.tui.Tui?): Boolean {
    ensureDir(dir)
    try {
        chmod(dir, FileMode("700".toInt(8)))
    } catch (e: GoError) {
    }
    val jdk = ensureJdk(s, tui)
    val java = join(jdk.home, "bin", javaExecutable())
    val env = { k: String -> getenv(k) }
    val heap = getenv("GOKT_SERVE_HEAP").trim().ifEmpty { DEFAULT_SERVE_HEAP }
    val idle = intSetting("GOKT_SERVE_IDLE_MINUTES", DEFAULT_SERVE_IDLE_MINUTES)
    val restartAfter = intSetting("GOKT_SERVE_RESTART_AFTER", DEFAULT_SERVE_RESTART_AFTER)
    val args = serveOptions(heap) + aotArgs(aotFile(s, java, classpath), env) + userJvmOptions(env) +
        listOf("-cp", classpath, SERVE_MAIN, dir, key, idle.toString(), restartAfter.toString())
    val log = try {
        openFile(join(dir, "$key.log"), O_WRONLY or O_CREATE or O_APPEND, FileMode("600".toInt(8)))
    } catch (e: GoError) {
        verboseNote("cannot open the log of the compiler daemon in $dir: ${e.message}")
        return false
    }
    val cmd = command(java, *args.toTypedArray())
    cmd.env = (environ() + listOf("JAVA_HOME=${jdk.home}") + bindEnvironment(s, version)).toMutableList()
    cmd.stdout = log
    cmd.stderr = log
    try {
        cmd.start()
    } catch (e: GoError) {
        log.close()
        verboseNote("cannot start the compiler daemon: ${e.message}")
        return false
    }
    log.close()
    verboseNote("started the compiler daemon (pid ${cmd.process!!.pid}, log ${join(dir, "$key.log")})")
    val ended = Chan<Int>(1)
    go {
        cmd.waitResult()
        ended.send(cmd.processState?.exitCode() ?: -1)
    }
    // the JVM listens after about 0.3 s (the compiler is loaded by the first compile); a daemon that waits for a retiring one's lock may take up to 10 s
    var exitCode = -2
    var waited = 0
    while (waited < 20000) {
        val probe = connectDaemon(dir, key)
        if (probe != null) {
            probe.conn.close()
            return true
        }
        select {
            onReceive(ended) { c -> exitCode = c }
            default { }
        }
        // ended: another daemon held the lock (it answers soon), or the start failed (the log says why)
        if (exitCode != -2 && exitCode != SERVE_ALREADY) {
            verboseNote("the compiler daemon ended at its start (exit $exitCode, see ${join(dir, "$key.log")})")
            return false
        }
        if (exitCode == SERVE_ALREADY && waited > 5000) return false
        sleep(Millisecond * 25)
        waited += 25
    }
    return false
}

/**
 * Compiles [project] on the daemon of [classpath]: connects (starting it when none answers) and sends the request. The exit code and the response, as [compileViaJvm]; null
 * when the compile must run in a JVM of its own (the daemon is off, cannot start, refuses, is busy too long, or ended during the compile: then said in one line).
 */
fun compileViaDaemon(s: Settings, version: String, classpath: String, project: ResolvedProject, tui: gokotlin.tui.Tui?): Pair<Int, CompileResponse?>? {
    val off = serveDisabled { getenv(it) }
    if (off != null) return null
    val dir = serveDir(s)
    val key = serveIdentity(classpath)
    val socket = join(dir, "$key.sock")
    if (socket.length > MAX_SOCKET_PATH) {
        verboseNote("no compiler daemon: its socket path $socket is longer than $MAX_SOCKET_PATH bytes (set GOKT_SERVE_DIR to a shorter directory)")
        return null
    }
    val request = requestFile(project)
    val env = bindEnvironment(s, version)
    var attempt = 0
    while (attempt < 3) {
        attempt++
        var d = connectDaemon(dir, key)
        if (d == null) {
            if (!startDaemon(s, version, classpath, dir, key, tui)) return null
            d = connectDaemon(dir, key) ?: return null
        }
        val outcome = try {
            compileOnDaemon(d, key, request, env)
        } finally {
            d.conn.close()
        }
        if (outcome.kind == "done") return readResponse(responseFile(project), outcome.code)
        if (outcome.kind == "retry") {
            verboseNote("the compiler daemon retires (${outcome.detail}); starting a new one")
            continue
        }
        if (outcome.kind == "lost") note("the compiler daemon ended during the compile (${outcome.detail}); compiling in a JVM of its own")
        else verboseNote("${outcome.detail}; compiling in a JVM of its own")
        return null
    }
    return null
}

/** The daemons in [dir]: the keys of the socket files, sorted. */
fun daemonKeys(dir: String): List<String> = listNames(dir).filter { it.endsWith(".sock") }.map { it.removeSuffix(".sock") }.sorted()

/** The `status` line of the daemon of [key] (its `key=value` pairs), null when none answers. */
fun daemonStatus(dir: String, key: String): Map<String, String>? {
    val d = connectDaemon(dir, key) ?: return null
    try {
        if (!send(d, "gokt-serve $SERVE_PROTOCOL ${d.token} status\n")) return null
        val line = daemonLine(d, 5) ?: return null
        if (!line.startsWith("status ")) return null
        val m = LinkedHashMap<String, String>()
        for (pair in line.removePrefix("status ").split(" ")) {
            val eq = pair.indexOf('=')
            if (eq > 0) m[pair.substring(0, eq)] = pair.substring(eq + 1)
        }
        return m
    } finally {
        d.conn.close()
    }
}

/** Asks the daemon of [key] to stop (after the compile in progress); true when it said so. */
fun stopDaemon(dir: String, key: String): Boolean {
    val d = connectDaemon(dir, key) ?: return false
    try {
        if (!send(d, "gokt-serve $SERVE_PROTOCOL ${d.token} stop\n")) return false
        return daemonLine(d, 5) == "stopping"
    } finally {
        d.conn.close()
    }
}

private fun minutes(millis: Long): String = if (millis < 60000) "${millis / 1000} s" else "${millis / 60000} min"

private fun mib(bytes: Long): String = "${bytes / 1048576} MB"

/** One line about a daemon for `gokt serve --status`. */
fun statusLine(key: String, st: Map<String, String>): String {
    fun num(k: String): Long = st[k]?.toLongOrNull() ?: -1L
    val up = now().unixMilli() - num("started")
    val rss = num("rss")
    return "gokt: compiler daemon ${st["pid"]} (gokotlin ${st["version"]}, toolchain $key): up ${minutes(up)}, ${st["builds"]} builds (fresh one after ${st["restartAfter"]}), " +
        "${if (num("active") > 0) "compiling (${num("active")} queued or running)" else "idle ${minutes(num("idle"))} of ${minutes(num("idleLimit"))}"}, " +
        "heap ${mib(num("heapUsed"))} used of ${mib(num("heapCommitted"))} committed (limit ${mib(num("heapMax"))})" + (if (rss >= 0) ", resident ${mib(rss)}" else "")
}

/**
 * `gokt serve`: without options the daemon of the toolchain of the project here (or of this `gokt`'s version) is started when none runs, and its status printed;
 * `--status` prints the status of every daemon of this user and starts none; `--stop` stops them all (each after the compile in progress). Exit 0, 1 when the daemon cannot
 * be started.
 */
fun serveCommand(s: Settings, flags: Map<String, String>, version: String, classpathOf: () -> String, tui: gokotlin.tui.Tui?): Int {
    val dir = serveDir(s)
    if (flags.containsKey("--stop")) {
        var stopped = 0
        for (key in daemonKeys(dir)) {
            if (stopDaemon(dir, key)) {
                println("gokt: stopping the compiler daemon $key")
                stopped++
            }
        }
        if (stopped == 0) println("gokt: no compiler daemon runs ($dir)")
        return 0
    }
    if (flags.containsKey("--status")) {
        var found = 0
        for (key in daemonKeys(dir)) {
            val st = daemonStatus(dir, key) ?: continue
            println(statusLine(key, st))
            found++
        }
        if (found == 0) println("gokt: no compiler daemon runs ($dir)")
        return 0
    }
    val off = serveDisabled { getenv(it) }
    if (off != null) throw GoktException("the compiler daemon is off ($off)")
    val classpath = classpathOf()
    if (toolchainRequestFormat(classpath) != REQUEST_FORMAT) throw GoktException("gokotlin $version has no compiler daemon (it predates compile requests of format $REQUEST_FORMAT)")
    val key = serveIdentity(classpath)
    if (join(dir, "$key.sock").length > MAX_SOCKET_PATH) throw GoktException("the socket path ${join(dir, "$key.sock")} is longer than $MAX_SOCKET_PATH bytes: set GOKT_SERVE_DIR to a shorter directory")
    if (daemonStatus(dir, key) == null && !startDaemon(s, version, classpath, dir, key, tui)) throw GoktException("the compiler daemon did not start (see ${join(dir, "$key.log")})")
    val st = daemonStatus(dir, key) ?: throw GoktException("the compiler daemon does not answer (see ${join(dir, "$key.log")})")
    println(statusLine(key, st))
    return 0
}
