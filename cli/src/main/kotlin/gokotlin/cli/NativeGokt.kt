package gokotlin.cli

import gokotlin.driver.CompileServer
import gokotlin.driver.verboseEnabled
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.concurrent.thread

/**
 * `gokt-jvm` runs the native `gokt` (P-252d: `init`, `add`, `clean`; P-252c: every command, ADR-0033 amendment "P-252", decided 1 and 2): the project is resolved, bound, built
 * and run once, in `launcher/`, and the JVM only compiles. The native binary gets the arguments after `--verbose` was taken off (it is `GOKT_VERBOSE=1` in the environment,
 * [Cli.withVerbose]), the working directory, the environment, stdin, and its stdout and stderr go to the caller's streams; its exit code is the command's. `--help` stays here
 * (the same text: `LauncherTableTest`).
 *
 * The commands that compile get a [CompileServer]: the native `gokt` sends its compile requests back to this JVM, which compiles them in process ([CompileMain.run]); the
 * toolchain it names is this one ([toolchainClasspath], [BuildInfo.version]), not the version a project pins.
 *
 * Which `gokt`, the first that exists:
 * 1. `GOKT_NATIVE`: the path of the binary (the cli tests, the e2e runner, `launcherCheck`, a user with an unusual install);
 * 2. the distribution is `<checkout>/cli/build/install/gokt`: the checkout's `gokt/`, built with `go build` into `<checkout>/build/gokt-native` (Go builds it again only when
 *    a file changed), the route of decision 1 of the amendment;
 * 3. `$GOKT_HOME/bind/<this version>/bin/gokt` (default `~/.gokt`), the directory where the toolchain's Go tools of this version are installed ([BindSetup]);
 * 4. `gokt` on `PATH` whose `gokt --version` is this version (P-252c, Q619: a `gokt` of another release would write that release's files);
 * 5. `go install github.com/CaspianVahagn/gokotlin/gokt@<this version>` into the directory of 3, first from the Go module cache alone (`GOPROXY=off`), then through the proxy.
 * None: one line that says how to install it, exit 1.
 */
object NativeGokt {
    /** The commands that need no compiler (P-252d); every other command of the table runs with a [CompileServer]. */
    val commands: Set<String> = setOf("init", "add", "clean")

    /** Set for the native `gokt` that this class starts: a `gokt` that comes back here (a link or wrapper to `gokt-jvm`) is refused instead of starting itself forever. */
    const val GUARD = "GOKT_JVM_FORWARDED"

    /** The Go module of the native `gokt` (tag `gokt/vX.Y.Z`, pushed before `vX.Y.Z`, docs/release.md). */
    const val MODULE = "github.com/CaspianVahagn/gokotlin/gokt"

    private val windows = System.getProperty("os.name").lowercase().startsWith("windows")

    /**
     * True in the `gokt-jvm` process ([main]): `System.out` / `System.err` are the file descriptors of the process, which the native `gokt` may inherit. False in an embedder
     * (the warm worker replaces them by frames of its protocol on the same pipe, the tests and the e2e runner capture them): the native output is copied to the streams.
     */
    @Volatile var processStreams: Boolean = false
    private val exe = if (windows) "gokt.exe" else "gokt"

    /**
     * Runs `gokt <args>` (the command first) in [cwd]; returns its exit code. The native stdout goes to [programOut] when given (the program of `gokt run`), else to [out].
     * [compile] compiles a request of the native `gokt` in this JVM (null for the commands of [commands]); its output reaches the caller through the native process, in order.
     */
    fun forward(
        args: List<String>, cwd: Path, out: PrintStream, err: PrintStream, env: Map<String, String>, distLib: Path? = BindSetup.codeLib(),
        programOut: OutputStream? = null, compile: ((Path, PrintStream) -> Int)? = null,
    ): Int {
        val command = args.firstOrNull() ?: return 2
        env[GUARD]?.takeIf { it.isNotEmpty() }?.let {
            err.println("gokt: $it is not the native gokt: it started gokt-jvm again for gokt $command; install the native one (go install $MODULE@${BuildInfo.goVersion}) or set GOKT_NATIVE to it")
            return 1
        }
        val bin = try { locate(env, distLib, err) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 } ?: run {
            err.println("gokt: gokt-jvm $command runs the native gokt, which is not installed: go install $MODULE@${BuildInfo.goVersion} (or set GOKT_NATIVE to its path)")
            return 1
        }
        if (verboseEnabled(env)) err.println("gokt: gokt-jvm $command runs the native gokt $bin")
        val server = compile?.let { c ->
            CompileServer(BuildInfo.version, toolchainClasspath(distLib)) { request, o, e ->
                val stream = PrintStream(e, true, Charsets.UTF_8)
                try { c(request, stream) } finally { stream.flush(); o.flush() }
            }
        }
        try {
            // the front end's compile has no terminal interface: plain lines, as from a pipe (and no readiness notes before a build)
            val argv = listOf(bin.toString()) + (if (server != null) listOf("--plain") else emptyList()) + args
            val pb = ProcessBuilder(argv).directory(cwd.toFile())
            pb.environment().clear()
            pb.environment().putAll(env)
            server?.let { pb.environment().putAll(it.environment) }
            pb.environment()[GUARD] = bin.toString()
            if (processStreams) pb.redirectInput(ProcessBuilder.Redirect.INHERIT)
            // the process' own streams are handed on (a terminal stays a terminal); a caller's other stream (a test, the e2e runner) gets a copy
            val stdout: OutputStream = programOut ?: out
            val ownOut = processStreams && stdout === System.out
            val ownErr = processStreams && err === System.err
            if (ownOut) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
            if (ownErr) pb.redirectError(ProcessBuilder.Redirect.INHERIT)
            val p = try { pb.start() } catch (e: IOException) {
                err.println("gokt: cannot start the native gokt $bin: ${e.message}")
                return 1
            }
            if (!processStreams) p.outputStream.close() // an embedder's stdin is not the user's (the worker's is its protocol): the native gokt reads none
            val errCopy = if (ownErr) null else thread(name = "gokt-native-stderr") { p.errorStream.copyTo(err) }
            if (!ownOut) p.inputStream.copyTo(stdout)
            val code = p.waitFor()
            errCopy?.join()
            stdout.flush()
            err.flush()
            return code
        } finally {
            server?.close()
        }
    }

    /**
     * The jars of this toolchain, as a path list, for the native `gokt` (its request format, the digest's fingerprint, the extension sources): `gokt.toolchain` (a path list,
     * the tests of this repository, whose own classes are directories), else the jars of the distribution's `lib/`, else the jars on this JVM's class path (an embedder).
     */
    fun toolchainClasspath(distLib: Path?): String {
        System.getProperty("gokt.toolchain")?.takeIf { it.isNotBlank() }?.let { return it }
        distLib?.takeIf { Files.isDirectory(it) }?.let { lib ->
            val jars = Files.list(lib).use { s -> s.filter { it.toString().endsWith(".jar") }.sorted().toList() }
            if (jars.isNotEmpty()) return jars.joinToString(File.pathSeparator)
        }
        return System.getProperty("java.class.path").orEmpty().split(File.pathSeparatorChar).filter { it.endsWith(".jar") }.joinToString(File.pathSeparator)
    }

    /**
     * The native `gokt` to run (the order in the class comment), or null. A failing `go build` of the checkout or `go install` is reported on [err] and the search goes on; a
     * `GOKT_NATIVE` that is no executable file is a [ProjectException] (the caller named it, another binary would be a surprise).
     */
    fun locate(env: Map<String, String>, distLib: Path?, err: PrintStream): Path? {
        env["GOKT_NATIVE"]?.takeIf { it.isNotBlank() }?.let { named ->
            val p = Path.of(named)
            if (Files.isRegularFile(p) && Files.isExecutable(p)) return p
            throw ProjectException("GOKT_NATIVE=$named is not an executable file")
        }
        BindSetup.checkoutRoot(distLib)?.takeIf { Files.isRegularFile(it.resolve("gokt/go.mod")) }?.let { repo -> buildCheckout(repo, env, err)?.let { return it } }
        val bin = installDir(env)
        bin.resolve(exe).takeIf { Files.isRegularFile(it) && Files.isExecutable(it) }?.let { return it }
        onPath(env["PATH"] ?: env["Path"])?.takeIf { versionOf(it, env) == BuildInfo.goVersion }?.let { return it }
        return install(bin, env, err)
    }

    /** `$GOKT_HOME/bind/<this version>/bin` (default `~/.gokt`): where [BindSetup] installs `gokt-bind` and `gokt-api`, and this class the native `gokt`. */
    private fun installDir(env: Map<String, String>): Path {
        val home = env["GOKT_HOME"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: Path.of(System.getProperty("user.home"), ".gokt")
        return home.resolve("bind").resolve(BuildInfo.version).resolve("bin")
    }

    /** [name] (default `gokt`) in a directory of [path] (the `PATH` of the command), or null. */
    fun onPath(path: String?, name: String = exe): Path? {
        for (dir in path.orEmpty().split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            val p = runCatching { Path.of(dir, name) }.getOrNull() ?: continue
            if (Files.isRegularFile(p) && Files.isExecutable(p)) return p
        }
        return null
    }

    /** The version that `[bin] --version` names (`gokt v0.7.0 (Kotlin 2.4.21)`), or null. */
    private fun versionOf(bin: Path, env: Map<String, String>): String? = try {
        val pb = ProcessBuilder(bin.toString(), "--version").redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        pb.environment()[GUARD] = bin.toString()
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        if (p.waitFor() == 0) text.lineSequence().firstOrNull()?.split(' ')?.getOrNull(1) else null
    } catch (e: IOException) { null }

    /**
     * `go install github.com/CaspianVahagn/gokotlin/gokt@<this version>` into [bin] (decided 1 of the amendment, as [BindSetup] installs `gokt-bind`): first from the Go module
     * cache only ([cacheProxy]: offline it needs no network and does not wait for one), then with the proxy. The binary, or null with the reason on [err]; null at once when
     * there is no `go` on the `PATH` of [env].
     */
    private fun install(bin: Path, env: Map<String, String>, err: PrintStream): Path? {
        val go = onPath(env["PATH"] ?: env["Path"], if (windows) "go.exe" else "go") ?: return null
        val version = BuildInfo.goVersion // the Go version: go install ...@ and the tag gokt/vX.Y.Z
        err.println("gokt: installing the native gokt $version (go install $MODULE@$version)")
        val cache = cacheProxy(go, env)
        val target = bin.resolve(exe)
        // P-646: built in a directory of its own, then renamed into bin
        val installed = BindSetup.stagedInstall(bin, listOf(exe), err) { work ->
            val built = work.resolve(exe)
            var attempt = (if (cache == null) null else goInstall(go, work, version, cache, env, err)) ?: Pair(1, "")
            if (attempt.first != 0 || !Files.isRegularFile(built)) attempt = goInstall(go, work, version, null, env, err) ?: return@stagedInstall false
            val code = attempt.first
            // the `go: downloading ...` lines are shown only when it fails or GOKT_VERBOSE=1 (P-89)
            if ((code != 0 || verboseEnabled(env)) && attempt.second.isNotEmpty()) err.println(attempt.second)
            if (code != 0 || !Files.isRegularFile(built)) {
                err.println("gokt: go install of the native gokt $version failed (exit $code)" + BindSetup.offlineHint(attempt.second))
                return@stagedInstall false
            }
            true
        }
        if (!installed) return null
        return target
    }

    /**
     * The Go module cache as a proxy (`file://<GOMODCACHE>/cache/download`, which has the proxy's layout), so that a cached module installs without the network. Not
     * `GOPROXY=off`: `go install m@v` also looks up whether the module is deprecated, which `off` refuses even when `m@v` is cached. Null when `go env` fails.
     */
    internal fun cacheProxy(go: Path, env: Map<String, String>): String? = try {
        val pb = ProcessBuilder(go.toString(), "env", "GOMODCACHE").redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trim()
        if (p.waitFor() == 0 && text.isNotEmpty()) Path.of(text, "cache", "download").toUri().toString().trimEnd('/') else null
    } catch (e: IOException) { null }

    private fun goInstall(go: Path, bin: Path, version: String, proxy: String?, env: Map<String, String>, err: PrintStream): Pair<Int, String>? = try {
        val pb = ProcessBuilder(go.toString(), "install", "$MODULE@$version").redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        pb.environment()["GOBIN"] = bin.toString()
        pb.environment()["GOWORK"] = "off"
        pb.environment().remove("GOFLAGS")
        if (proxy != null) pb.environment()["GOPROXY"] = proxy
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trimEnd()
        Pair(p.waitFor(), text)
    } catch (e: IOException) {
        err.println("gokt: cannot run go to install the native gokt: ${e.message}"); null
    }

    /** `go build -o <repo>/build/gokt-native/gokt ./gokt` in the checkout (with its `go.work`); the binary, or null with the reason on [err]. */
    private fun buildCheckout(repo: Path, env: Map<String, String>, err: PrintStream): Path? {
        val bin = repo.resolve("build/gokt-native").resolve(exe)
        // P-670: built beside the binary and renamed over it, as an install is (P-646): two commands at once never run a half written one. The copy of the last binary
        // lets go build skip an unchanged build, as it did in place.
        val built = BindSetup.stagedInstall(bin.parent, listOf(exe), err) { work ->
            val out = work.resolve(exe)
            if (Files.isRegularFile(bin)) Files.copy(bin, out, StandardCopyOption.COPY_ATTRIBUTES)
            goBuild(repo, out, env, err)
        }
        return bin.takeIf { built && Files.isRegularFile(it) }
    }

    private fun goBuild(repo: Path, out: Path, env: Map<String, String>, err: PrintStream): Boolean {
        val pb = ProcessBuilder("go", "build", "-o", out.toString(), "./gokt").directory(repo.toFile()).redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        // the checkout's go.work resolves rt: a caller's GOWORK=off or GOFLAGS=-mod=mod (which workspace mode refuses) is not for this build
        pb.environment().remove("GOWORK")
        pb.environment().remove("GOFLAGS")
        return try {
            val p = pb.start()
            val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trimEnd()
            val code = p.waitFor()
            val ok = code == 0 && Files.isRegularFile(out)
            if (!ok) {
                if (text.isNotEmpty()) err.println(text)
                err.println("gokt: go build of the checkout's native gokt ($repo/gokt) failed (exit $code)")
            }
            ok
        } catch (e: IOException) {
            err.println("gokt: cannot run go to build the checkout's native gokt: ${e.message}")
            false
        }
    }
}
