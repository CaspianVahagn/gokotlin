import gokotlin.tui.Tui
import go.bytes.Buffer
import go.os.interrupt
import go.os.Signal
import go.os.environ
import go.os.exec.command
import go.os.exec.lookPathResult
import go.os.getenv
import go.os.signal.notify
import go.os.stderr
import go.os.stdin
import go.os.stdout
import go.os.removeAll
import go.path.filepath.base
import go.path.filepath.dir
import go.path.filepath.join
import go.syscall.SIGTERM

/** Runs [name] with [args] to completion with this process' stdio, [extraEnv] added to the environment; the exit code, 127 when it cannot be started. */
fun runInherited(name: String, args: List<String>, extraEnv: List<String>, workDir: String?): Int {
    val cmd = command(name, *args.toTypedArray())
    if (workDir != null) cmd.dir = workDir
    cmd.env = (environ() + extraEnv).toMutableList()
    cmd.stdin = stdin
    cmd.stdout = stdout
    cmd.stderr = stderr
    try {
        cmd.start()
    } catch (e: GoError) {
        note("cannot start $name: ${e.message}")
        return 127
    }
    // an interrupt or a termination request that reaches this process goes on to the child; the child decides how to end (the JVM runs its shutdown hooks)
    val signals = Chan<Signal?>(4)
    notify(signals, interrupt!!, SIGTERM)
    go {
        for (sig in signals) cmd.process!!.signalResult(sig!!)
    }
    cmd.waitResult()
    val code = cmd.processState!!.exitCode()
    return if (code < 0) 130 else code // -1: the child was killed by a signal
}

/** `gokt-bind` for [version]: `go install github.com/CaspianVahagn/gokotlin/bind@<version>` into `~/.gokt/bind/<version>/bin`, once, and `gokt-api` (`gokt api-dump`, P-43) next to it. Returns the path of the `gokt-bind` binary. */
fun ensureBind(s: Settings, version: String): String {
    val bin = join(s.home, "bind", version, "bin")
    val exe = join(bin, if (go.runtime.GOOS == "windows") "bind.exe" else "bind")
    val api = join(bin, if (go.runtime.GOOS == "windows") "gokt-api.exe" else "gokt-api")
    if (isFile(exe) && isFile(api)) return exe
    if (lookPathResult("go").isFailure) throw GoktException("go is not on PATH: gokt needs Go 1.26 or newer to bind Go packages (https://go.dev/dl/)")
    note("installing gokt-bind $version (go install github.com/CaspianVahagn/gokotlin/bind@${goVersionOf(version)})")
    // P-646: into a directory of its own, then each binary renamed into `bin`: two processes never write the same file, and a killed one leaves no half written binary
    val work = stagingDir(bin, "install")
    try {
        val built = listOf(join(work, base(exe)), join(work, base(api)))
        // P-132 (Q355): first from the Go module cache only (GOPROXY=off: offline it needs no network and does not wait for one), then with the proxy
        var attempt = goInstallBind(work, version, "GOPROXY=off")
        if (attempt.first != 0 || built.any { !isFile(it) }) attempt = goInstallBind(work, version, null)
        val code = attempt.first
        val text = attempt.second
        // the `go: downloading ...` lines of go install are shown only when it fails or GOKT_VERBOSE=1 (P-89)
        if (verboseOutput() || code != 0) {
            if (text.isNotEmpty()) eprintln(text)
        }
        if (code != 0 || built.any { !isFile(it) }) throw GoktException("go install of gokt-bind $version failed (exit $code)" + indexHint(text) + offlineHint(text))
        for (file in built) installFile(file, join(bin, base(file)))
    } finally {
        removeAll(work)
    }
    return exe
}

/** Runs `go install` of `gokt-bind` and `gokt-api` of [version] into [bin] ([proxy]: an extra `GOPROXY=...` entry); the exit code (127: go could not be started) and the output. */
fun goInstallBind(bin: String, version: String, proxy: String?): Pair<Int, String> {
    val cmd = command("go", "install", "github.com/CaspianVahagn/gokotlin/bind@${goVersionOf(version)}", "github.com/CaspianVahagn/gokotlin/bind/cmd/gokt-api@${goVersionOf(version)}")
    cmd.env = (environ() + (listOf("GOBIN=$bin", "GOWORK=off") + (if (proxy != null) listOf(proxy) else emptyList()))).toMutableList()
    val out = Buffer()
    cmd.stdout = out
    cmd.stderr = out
    val code = try {
        cmd.run()
        0
    } catch (e: GoError) {
        cmd.processState?.exitCode() ?: 127
    }
    return Pair(code, out.string().trimEnd())
}

/** P-306 (GK-114): true when the output of a failed `go install` is the checksum database (or the proxy) not knowing a fresh gokotlin release yet: a 404 / `unknown revision` while verifying a gokotlin module. */
fun releaseNotIndexed(output: String): Boolean {
    val gokotlin = output.contains("CaspianVahagn/gokotlin") || output.contains("!caspian!vahagn/gokotlin")
    val checksumDb = output.contains("sum.golang.org") || output.contains("verifying module")
    val missing = output.contains("404") || output.contains("unknown revision")
    return gokotlin && checksumDb && missing
}

/** The hint for [releaseNotIndexed]: the release is not in the Go indexes yet, retry later or bypass them for gokotlin modules. */
fun indexHint(output: String): String =
    if (!releaseNotIndexed(output)) ""
    else "\nthe release is not indexed by the Go checksum database / proxy yet (a fresh release; it resolves itself within the hour). Retry later, or bypass them for gokotlin: GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct gokt setup"

/** What to say when the output of a failed `go install` looks like a missing network: the ways to run `gokt` without it (Q355). */
fun offlineHint(output: String): String {
    val network = listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "Temporary failure in name resolution", "proxy.golang.org", "network is unreachable")
    if (network.none { output.contains(it) }) return ""
    return "\nit looks like the Go proxy cannot be reached. Run `gokt setup` once while online (it installs gokt-bind into ~/.gokt and fills the Go module cache), or point GOKT_BIND to a gokt-bind binary / GOKT_BIND_DIR to the bind/ sources of a checkout"
}

/** The environment that tells the JVM compiler where `gokt-bind` is, unless the caller already set it (GOKT_BIND, GOKT_BIND_DIR). */
fun bindEnvironment(s: Settings, version: String): List<String> {
    if (getenv("GOKT_BIND").isNotEmpty() || getenv("GOKT_BIND_DIR").isNotEmpty()) return emptyList()
    val jvmHome = s.jvmHome
    if (jvmHome != null) {
        // an installed JVM distribution of a checkout (<repo>/cli/build/install/gokt): the bind module of the checkout is next to it
        val repo = dir(dir(dir(dir(absolute(jvmHome)))))
        if (isFile(join(repo, "bind", "go.mod"))) return listOf("GOKT_BIND_DIR=${join(repo, "bind")}")
    }
    return listOf("GOKT_BIND=${ensureBind(s, version)}")
}

/**
 * Hands [argv] to the JVM compiler (ADR-0033 #4): `java -cp <jars> gokotlin.cli.MainKt <argv>`, the arguments, the stdio and the exit code unchanged, signals forwarded.
 * [version] selects the jars; the JDK is a found JDK 25 or the downloaded Temurin. [workDir] is the working directory of the JVM (null: the one of this process).
 */
fun delegate(s: Settings, version: String, argv: List<String>, tui: Tui? = null, workDir: String? = null): Int {
    val jdk = ensureJdk(s, tui)
    val classpath = ensureCompiler(s, version)
    val env = bindEnvironment(s, version)
    val java = join(jdk.home, "bin", javaExecutable())
    // P-250: the JVM options of a compile and the start-up cache of this JDK and toolchain (Aot.kt); the compiler creates a missing cache in the background after the command
    return runInherited(java, compilerOptions(s, java, classpath) + listOf("-cp", classpath, "gokotlin.cli.MainKt") + argv, listOf("JAVA_HOME=${jdk.home}") + env, workDir)
}
