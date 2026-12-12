package gokotlin.cli

import gokotlin.driver.verboseEnabled
import java.io.File
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.concurrent.thread

/**
 * `gokt-jvm init`, `add` (also `--move-root`) and `clean` run the native `gokt` (P-252d, ADR-0033 amendment P-252, decided 2 and 4): the project-editing commands exist once, in
 * `launcher/`, and the JVM no longer reads or writes `gokt.yaml`, `settings.gradle.kts` or `go.work` for them. The native binary gets the arguments after `--verbose` was taken off
 * (it is `GOKT_VERBOSE=1` in the environment, [Cli.withVerbose]), the working directory, the environment, stdin, and its stdout and stderr go to the caller's streams; its exit code
 * is the command's. `--help` of these commands stays here (the same text: `LauncherTableTest`).
 *
 * Which `gokt`, the first that exists:
 * 1. `GOKT_NATIVE`: the path of the binary (the cli tests, `launcherCheck`, a user with an unusual install);
 * 2. the distribution is `<checkout>/cli/build/install/gokt`: the checkout's `gokt/`, built with `go build` into `<checkout>/build/gokt-native` (Go builds it again only when
 *    a file changed), the route of decision 1 of the amendment;
 * 3. `$GOKT_HOME/bind/<this version>/bin/gokt` (default `~/.gokt`), the directory where the toolchain's Go tools of this version are installed ([BindSetup]);
 * 4. `gokt` on `PATH` (`go install github.com/CaspianVahagn/gokotlin/gokt@<version>` puts it into `$GOBIN`).
 * None: one line that says how to install it, exit 1.
 */
object NativeGokt {
    /** The commands that run the native `gokt`. */
    val commands: Set<String> = setOf("init", "add", "clean")

    /** Set for the native `gokt` that this class starts: a `gokt` that comes back here (a link or wrapper to `gokt-jvm`) is refused instead of starting itself forever. */
    const val GUARD = "GOKT_JVM_FORWARDED"

    private val windows = System.getProperty("os.name").lowercase().startsWith("windows")
    private val exe = if (windows) "gokt.exe" else "gokt"

    /** Runs `gokt <args>` (the command first) in [cwd]; returns its exit code. */
    fun forward(args: List<String>, cwd: Path, out: PrintStream, err: PrintStream, env: Map<String, String>, distLib: Path? = BindSetup.codeLib()): Int {
        val command = args.firstOrNull() ?: return 2
        env[GUARD]?.takeIf { it.isNotEmpty() }?.let {
            err.println("gokt: $it is not the native gokt: it started gokt-jvm again for gokt $command; install the native one (go install github.com/CaspianVahagn/gokotlin/gokt@${BuildInfo.version}) or set GOKT_NATIVE to it")
            return 1
        }
        val bin = try { locate(env, distLib, err) } catch (e: ProjectException) { err.println("gokt: ${e.message}"); return 1 } ?: run {
            err.println("gokt: gokt-jvm $command runs the native gokt, which is not installed: go install github.com/CaspianVahagn/gokotlin/gokt@${BuildInfo.version} (or set GOKT_NATIVE to its path)")
            return 1
        }
        if (verboseEnabled(env)) err.println("gokt: gokt-jvm $command runs the native gokt $bin")
        val pb = ProcessBuilder(listOf(bin.toString()) + args).directory(cwd.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        pb.environment()[GUARD] = bin.toString()
        pb.redirectInput(ProcessBuilder.Redirect.INHERIT)
        // the process' own streams are handed on (a terminal stays a terminal); a caller's other stream (a test, the e2e runner) gets a copy
        val ownOut = out === System.out
        val ownErr = err === System.err
        if (ownOut) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
        if (ownErr) pb.redirectError(ProcessBuilder.Redirect.INHERIT)
        val p = try { pb.start() } catch (e: IOException) {
            err.println("gokt: cannot start the native gokt $bin: ${e.message}")
            return 1
        }
        val errCopy = if (ownErr) null else thread(name = "gokt-native-stderr") { p.errorStream.copyTo(err) }
        if (!ownOut) p.inputStream.copyTo(out)
        val code = p.waitFor()
        errCopy?.join()
        out.flush()
        err.flush()
        return code
    }

    /**
     * The native `gokt` to run (the order in the class comment), or null. A failing `go build` of the checkout is reported on [err] and the search goes on; a `GOKT_NATIVE` that is
     * no executable file is a [ProjectException] (the caller named it, another binary would be a surprise).
     */
    fun locate(env: Map<String, String>, distLib: Path?, err: PrintStream): Path? {
        env["GOKT_NATIVE"]?.takeIf { it.isNotBlank() }?.let { named ->
            val p = Path.of(named)
            if (Files.isRegularFile(p) && Files.isExecutable(p)) return p
            throw ProjectException("GOKT_NATIVE=$named is not an executable file")
        }
        BindSetup.checkoutRoot(distLib)?.takeIf { Files.isRegularFile(it.resolve("gokt/go.mod")) }?.let { repo -> buildCheckout(repo, env, err)?.let { return it } }
        val home = env["GOKT_HOME"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: Path.of(System.getProperty("user.home"), ".gokt")
        home.resolve("bind").resolve(BuildInfo.version).resolve("bin").resolve(exe).takeIf { Files.isRegularFile(it) && Files.isExecutable(it) }?.let { return it }
        return onPath(env["PATH"] ?: env["Path"])
    }

    /** `gokt` in a directory of [path] (the `PATH` of the command), or null. */
    fun onPath(path: String?): Path? {
        for (dir in path.orEmpty().split(File.pathSeparatorChar)) {
            if (dir.isBlank()) continue
            val p = runCatching { Path.of(dir, exe) }.getOrNull() ?: continue
            if (Files.isRegularFile(p) && Files.isExecutable(p)) return p
        }
        return null
    }

    /** `go build -o <repo>/build/gokt-native/gokt ./gokt` in the checkout (with its `go.work`); the binary, or null with the reason on [err]. */
    private fun buildCheckout(repo: Path, env: Map<String, String>, err: PrintStream): Path? {
        val bin = repo.resolve("build/gokt-native").resolve(exe)
        val pb = ProcessBuilder("go", "build", "-o", bin.toString(), "./gokt").directory(repo.toFile()).redirectErrorStream(true)
        pb.environment().clear()
        pb.environment().putAll(env)
        // the checkout's go.work resolves rt: a caller's GOWORK=off or GOFLAGS=-mod=mod (which workspace mode refuses) is not for this build
        pb.environment().remove("GOWORK")
        pb.environment().remove("GOFLAGS")
        return try {
            val p = pb.start()
            val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trimEnd()
            val code = p.waitFor()
            if (code == 0 && Files.isRegularFile(bin)) bin else {
                if (text.isNotEmpty()) err.println(text)
                err.println("gokt: go build of the checkout's native gokt ($repo/gokt) failed (exit $code)")
                null
            }
        } catch (e: IOException) {
            err.println("gokt: cannot run go to build the checkout's native gokt: ${e.message}")
            null
        }
    }
}
