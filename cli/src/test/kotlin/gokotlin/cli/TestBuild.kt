package gokotlin.cli

import gokotlin.driver.ProjectConfig
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path

/**
 * The builds of the cli tests (P-252c): `gokt-jvm <command>` in process ([Cli.execute]), which runs the native `gokt` of this checkout (`GOKT_NATIVE`, the Gradle task
 * `nativeGokt`) and compiles its requests in the test's JVM. What `Gokt.build` / `Gokt.run` / `Gokt.stubs` returned before, from the command's output.
 */
internal object TestBuild {
    /** A build: its exit code, whether the native `gokt` found nothing to compile (P-04), and its stderr. */
    class Outcome(val exitCode: Int, val skipped: Boolean, val err: String)

    /** The line of a build with no changed input (the native `gokt`'s `UP_TO_DATE`). */
    const val UP_TO_DATE = "gokt: gen/ is up to date"

    /** [env] with the bind module of the repository, unless it names a binder already. */
    fun withBind(env: Map<String, String>, bindDir: Path?): Map<String, String> =
        if (bindDir == null || !env["GOKT_BIND"].isNullOrBlank() || !env["GOKT_BIND_DIR"].isNullOrBlank()) env else env + ("GOKT_BIND_DIR" to bindDir.toString())

    /** `gokt build` with the flags of the old `Gokt.build` parameters; the messages go to [err] too. */
    fun build(
        cwd: Path, err: PrintStream = System.err, bindDir: Path? = null, debug: Boolean = false, noCache: Boolean = false, bindTransitive: Boolean? = null,
        env: Map<String, String> = System.getenv(), tests: Boolean = false, exportCheck: Boolean = false, tags: List<String>? = null,
    ): Outcome {
        val args = listOf("build") + flag(debug, "--debug") + flag(noCache, "--no-cache") + flag(tests, "--tests") + flag(exportCheck, "--export-check") +
            (bindTransitive?.let { listOf("--bind-transitive=${if (it) 1 else 0}") } ?: emptyList()) + (tags?.let { listOf("--tags", it.joinToString(",")) } ?: emptyList())
        val log = ByteArrayOutputStream()
        val tee = PrintStream(Tee(log, err), true)
        val code = Cli.execute(args, cwd, tee, tee, env = withBind(env, bindDir))
        val text = log.toString(Charsets.UTF_8)
        return Outcome(code, code == 0 && text.lines().any { it.startsWith(UP_TO_DATE) }, text)
    }

    /** `gokt run -- args` in [cwd]: the program's stdout to [stdout], gokt's messages to [err]; the exit code. */
    fun run(cwd: Path, args: List<String> = emptyList(), err: PrintStream = System.err, stdout: OutputStream = System.out, bindDir: Path? = null, env: Map<String, String> = System.getenv()): Int =
        Cli.execute(listOf("run") + (if (args.isEmpty()) emptyList() else listOf("--") + args), cwd, PrintStream(stdout, true), err, programOut = stdout, env = withBind(env, bindDir))

    /** `gokt <args>` in [cwd]: the exit code, stdout and stderr. */
    fun gokt(cwd: Path, vararg args: String, bindDir: Path? = null, env: Map<String, String> = System.getenv()): Triple<Int, String, String> {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val code = Cli.execute(args.toList(), cwd, PrintStream(out, true), PrintStream(err, true), env = withBind(env, bindDir))
        return Triple(code, out.toString(Charsets.UTF_8), err.toString(Charsets.UTF_8))
    }

    /** `gokt bind` (`gokt stubs`) in [cwd]: the stubs directory it printed, or null (the messages are on [err]). */
    fun stubs(cwd: Path, err: PrintStream = System.err, bindDir: Path? = null, env: Map<String, String> = System.getenv()): Path? {
        val (code, out, text) = gokt(cwd, "bind", bindDir = bindDir, env = env)
        err.print(text)
        return if (code == 0) Path.of(out.trim()) else null
    }

    /**
     * The layout of the project around [cwd] as a build compiles it: the request of the native `gokt` (its hidden `build-request`, which resolves as a build does) read by
     * [CompileRequest] and given to [ProjectLayout.of]. A [ProjectException] with the native `gokt`'s message when the project cannot be resolved.
     */
    fun layout(cwd: Path, tests: Boolean = false, env: Map<String, String> = System.getenv()): ProjectLayout {
        val bin = System.getenv("GOKT_NATIVE") ?: error("GOKT_NATIVE is not set: the cli tests run the native gokt of this checkout")
        val pb = ProcessBuilder(listOf(bin, "build-request") + flag(tests, "--tests")).directory(cwd.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        val err = java.util.concurrent.CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val text = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        if (p.waitFor() != 0) throw ProjectException(err.get().trim().removePrefix("gokt: "))
        val r = CompileRequest.parse(text, cwd.resolve("request.json"))
        return ProjectLayout.of(r.root, r.module, r.config, r.sources, r.tests, r.libraries, r.uncompiledTests)
    }

    /** `gokt.yaml`'s settings as the request carries them, for a test that reads them. */
    fun config(cwd: Path): ProjectConfig = layout(cwd).config

    /** [args] in [dir] with [env] (and `GOWORK=off`, `GOFLAGS=-mod=mod` unless set, as the build runs `go`): the exit code and stdout + stderr. */
    fun exec(dir: Path, env: Map<String, String>, vararg args: String): Pair<Int, String> {
        val pb = ProcessBuilder(*args).directory(dir.toFile()).redirectErrorStream(true)
        pb.environment().putAll(env)
        pb.environment().putIfAbsent("GOWORK", "off")
        pb.environment().putIfAbsent("GOFLAGS", "-mod=mod")
        val p = pb.start()
        val text = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        return p.waitFor() to text
    }

    private fun flag(on: Boolean, name: String): List<String> = if (on) listOf(name) else emptyList()

    /** Writes to both streams. */
    private class Tee(private val a: OutputStream, private val b: OutputStream) : OutputStream() {
        override fun write(byte: Int) { a.write(byte); b.write(byte) }
        override fun write(bytes: ByteArray, off: Int, len: Int) { a.write(bytes, off, len); b.write(bytes, off, len) }
        override fun flush() { a.flush(); b.flush() }
    }
}
