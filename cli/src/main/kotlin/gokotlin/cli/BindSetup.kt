package gokotlin.cli

import gokotlin.driver.verboseEnabled
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Where the standalone JVM CLI (`gokt-jvm` of the release zip or of `:cli:installDist`) finds `gokt-bind` when the caller did not say (P-85). The native `gokt` and the
 * Gradle plugin always set `GOKT_BIND` or `GOKT_BIND_DIR`; the unit tests set `gokt.bindDir`. Otherwise, in this order:
 * 1. the distribution is `<checkout>/cli/build/install/gokt`: the checkout's `bind/` (`GOKT_BIND_DIR`), as the native launcher does for `GOKT_JVM_HOME`;
 * 2. `go install github.com/CaspianVahagn/gokotlin/bind@<this version>` (and `gokt-api`) into `$GOKT_HOME/bind/<version>/bin` (default `~/.gokt`), the directory the native
 *    launcher uses, so both share one install (`GOKT_BIND`).
 * Before P-85 the start script carried `-Dgokt.bindDir=<absolute path of the build machine's checkout>`, so the zip of a GitHub release only worked on that machine.
 */
object BindSetup {
    /** The commands that bind Go packages; the others never start `go install`. */
    private val binding = setOf("build", "run", "test", "debug", "bind", "stubs", "export", "api-dump", "api-check")

    fun environment(args: List<String>, env: Map<String, String>, err: PrintStream, distLib: Path? = codeLib()): Map<String, String> {
        if (args.firstOrNull() !in binding) return env
        if (!env["GOKT_BIND"].isNullOrBlank() || !env["GOKT_BIND_DIR"].isNullOrBlank() || !System.getProperty("gokt.bindDir").isNullOrBlank()) return env
        checkoutBind(distLib)?.let { return env + ("GOKT_BIND_DIR" to it.toString()) }
        val bin = installed(env, err) ?: return env
        return env + ("GOKT_BIND" to bin.toString())
    }

    /** `<checkout>/bind` when [lib] is `<checkout>/cli/build/install/gokt/lib`. */
    fun checkoutBind(lib: Path?): Path? = checkoutRoot(lib)?.resolve("bind")?.takeIf { Files.isRegularFile(it.resolve("go.mod")) }

    /** `<checkout>` when [lib] is `<checkout>/cli/build/install/gokt/lib` (the distribution of `:cli:installDist`), else null. */
    fun checkoutRoot(lib: Path?): Path? {
        val repo = lib?.toAbsolutePath()?.normalize()?.let { generateSequence(it) { p -> p.parent }.drop(5).firstOrNull() } ?: return null
        return repo.takeIf { lib.toAbsolutePath().normalize() == repo.resolve("cli/build/install/gokt/lib") }
    }

    /** The `lib/` directory of the running distribution (the directory of the jar this class came from), or null when not run from a jar. */
    internal fun codeLib(): Path? = runCatching {
        Path.of(BindSetup::class.java.protectionDomain.codeSource.location.toURI()).takeIf { it.toString().endsWith(".jar") }?.parent
    }.getOrNull()

    private fun installed(env: Map<String, String>, err: PrintStream): Path? {
        val version = BuildInfo.version
        val goVersion = BuildInfo.goVersion
        val home = env["GOKT_HOME"]?.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: Path.of(System.getProperty("user.home"), ".gokt")
        val bin = home.resolve("bind").resolve(version).resolve("bin")
        val windows = System.getProperty("os.name").lowercase().startsWith("windows")
        val exe = bin.resolve(if (windows) "bind.exe" else "bind")
        val api = bin.resolve(if (windows) "gokt-api.exe" else "gokt-api")
        if (Files.isRegularFile(exe) && Files.isRegularFile(api)) return exe
        err.println("gokt: installing gokt-bind $version (go install github.com/CaspianVahagn/gokotlin/bind@$goVersion)")
        // P-646: into a directory of its own, then each binary renamed into `bin` (the native gokt installs into the same directory, maybe at the same time)
        return stagedInstall(bin, listOf(exe.fileName.toString(), api.fileName.toString()), err) { work ->
            val built = work.resolve(exe.fileName)
            // P-132 (Q355): first from the Go module cache only (GOPROXY=off: offline it needs no network and does not wait for one), then with the proxy
            var attempt = goInstall(work, goVersion, "off", env, err) ?: return@stagedInstall false
            if (attempt.first != 0 || !Files.isRegularFile(built) || !Files.isRegularFile(work.resolve(api.fileName))) attempt = goInstall(work, goVersion, null, env, err) ?: return@stagedInstall false
            val code = attempt.first
            // the `go: downloading ...` lines of go install are shown only when it fails or GOKT_VERBOSE=1 (P-89)
            if ((code != 0 || verboseEnabled(env)) && attempt.second.isNotEmpty()) err.println(attempt.second)
            if (code != 0 || !Files.isRegularFile(built)) { err.println("gokt: go install of gokt-bind $goVersion failed (exit $code)" + indexHint(attempt.second) + offlineHint(attempt.second)); return@stagedInstall false }
            true
        }.let { if (it) exe else null }
    }

    /**
     * Runs [install] with a new directory below [bin] and, when it says it succeeded, renames the files [names] of it into [bin] (P-646: processes that install at the
     * same time never write the same file, a killed one leaves no half written binary; a file that cannot be replaced, a running program on Windows, stays).
     */
    internal fun stagedInstall(bin: Path, names: List<String>, err: PrintStream, install: (Path) -> Boolean): Boolean = try {
        Files.createDirectories(bin)
        val work = Files.createTempDirectory(bin, "install.part-")
        try {
            install(work).also { ok -> if (ok) names.forEach { publish(work.resolve(it), bin.resolve(it)) } }
        } finally {
            work.toFile().deleteRecursively()
        }
    } catch (e: java.io.IOException) {
        err.println("gokt: cannot install into $bin: ${e.message}"); false
    }

    private fun publish(built: Path, target: Path) {
        if (!Files.isRegularFile(built)) return
        try {
            Files.move(built, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: java.io.IOException) {
            if (!Files.isRegularFile(target)) throw e
        }
    }

    /** One `go install` of gokt-bind and gokt-api into [bin]; [proxy] overrides `GOPROXY`. The exit code and the output, null (message printed) when go cannot be started. */
    private fun goInstall(bin: Path, version: String, proxy: String?, env: Map<String, String>, err: PrintStream): Pair<Int, String>? = try {
        val pb = ProcessBuilder("go", "install", "github.com/CaspianVahagn/gokotlin/bind@$version", "github.com/CaspianVahagn/gokotlin/bind/cmd/gokt-api@$version").redirectErrorStream(true)
        pb.environment()["GOBIN"] = bin.toString()
        pb.environment()["GOWORK"] = "off"
        if (proxy != null) pb.environment()["GOPROXY"] = proxy
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8).trimEnd()
        Pair(p.waitFor(), text)
    } catch (e: java.io.IOException) {
        err.println("gokt: cannot run go: ${e.message}. gokt needs Go 1.26 or newer on PATH to bind Go packages (https://go.dev/dl/)"); null
    }

    /** P-306 (GK-114): the checksum database or the proxy does not know a fresh gokotlin release yet (404 / `unknown revision` while verifying a gokotlin module). */
    internal fun releaseNotIndexed(output: String): Boolean =
        (output.contains("CaspianVahagn/gokotlin") || output.contains("!caspian!vahagn/gokotlin")) &&
            (output.contains("sum.golang.org") || output.contains("verifying module")) && (output.contains("404") || output.contains("unknown revision"))

    internal fun indexHint(output: String): String =
        if (!releaseNotIndexed(output)) ""
        else "\ngokt: the release is not indexed by the Go checksum database / proxy yet (a fresh release; it resolves itself within the hour). Retry later, or bypass them for gokotlin: GONOSUMDB=github.com/CaspianVahagn/gokotlin GOPROXY=direct gokt setup"

    /** What to say when the output of a failed `go install` looks like a missing network (Q355). */
    internal fun offlineHint(output: String): String =
        if (listOf("dial tcp", "no such host", "i/o timeout", "connection refused", "Temporary failure in name resolution", "proxy.golang.org", "network is unreachable").none { output.contains(it) }) ""
        else "\ngokt: it looks like the Go proxy cannot be reached. Run `gokt setup` once while online (it installs gokt-bind into ~/.gokt and fills the Go module cache), or point GOKT_BIND to a gokt-bind binary / GOKT_BIND_DIR to the bind/ sources of a checkout"
}
