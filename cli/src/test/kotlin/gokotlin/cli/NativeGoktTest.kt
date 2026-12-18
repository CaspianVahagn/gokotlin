package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * P-252d: `gokt-jvm init`, `add` and `clean` run the native gokt ([NativeGokt]): the arguments, the working directory, the environment, the output and the exit code go through,
 * `--help` stays in the JVM, a missing binary is one line, a `gokt` that leads back to `gokt-jvm` is refused, and the installed `gokt-jvm` of this checkout builds the checkout's
 * native gokt and writes the same files and the same messages as `gokt init` itself.
 */
class NativeGoktTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val windows = System.getProperty("os.name").lowercase().startsWith("windows")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }
    private class Result(val code: Int, val out: String, val err: String)

    private fun gokt(cwd: Path, env: Map<String, String>, vararg args: String): Result {
        val out = Captured(); val err = Captured()
        val code = Cli.execute(args.toList(), cwd, out.stream, err.stream, env = env)
        return Result(code, out.toString(), err.toString())
    }

    /** A stand-in `gokt` of [version] (its `--version`) that prints how it was started and exits 7; it leaves `ran` next to itself. */
    private fun fake(dir: Path, version: String = BuildInfo.goVersion): Path {
        Files.createDirectories(dir)
        val bin = dir.resolve("gokt")
        Files.writeString(bin, "#!/bin/sh\nif [ \"\$1\" = --version ]; then echo \"gokt $version (Kotlin 2.4.21)\"; exit 0; fi\n: > \"\${0%/*}/ran\"\necho \"args:\$*\"\necho \"cwd:\$(pwd)\"\necho \"env:\$GOKT_VERBOSE,\$MINE,\$${NativeGokt.GUARD}\"\necho \"to stderr\" >&2\nexit 7\n")
        bin.toFile().setExecutable(true)
        return bin
    }

    /** The environment of a machine without a native gokt: an empty PATH directory, an empty GOKT_HOME. */
    private fun bare(tmp: Path): Map<String, String> = mapOf("PATH" to Files.createDirectories(tmp.resolve("empty-path")).toString(), "GOKT_HOME" to tmp.resolve("home").toString(), "HOME" to tmp.toString())

    @Test
    fun `the arguments, the directory, the environment, the output and the exit code go through`(@TempDir tmp: Path) {
        assumeFalse(windows)
        val bin = fake(tmp.resolve("bin"))
        val cwd = Files.createDirectories(tmp.resolve("work dir"))
        val env = bare(tmp) + mapOf("GOKT_NATIVE" to bin.toString(), "MINE" to "kept")
        for (command in listOf("init", "add", "clean")) {
            val r = gokt(cwd, env, "--verbose", command, "a b", "--module=x", "--", "z")
            assertEquals(7, r.code, r.err)
            assertEquals("args:$command a b --module=x -- z\ncwd:${cwd.toRealPath()}\nenv:1,kept,$bin\n", r.out)
            assertEquals("gokt: gokt-jvm $command runs the native gokt $bin\nto stderr\n", r.err, "--verbose is GOKT_VERBOSE=1, as for every command")
        }
        // without --verbose nothing of gokt-jvm's own
        assertEquals("to stderr\n", gokt(cwd, env, "add", "lib", "core").err)
    }

    @Test
    fun `--help of these commands is the JVM's table, no native gokt needed`(@TempDir tmp: Path) {
        for (command in listOf("init", "add", "clean")) {
            val r = gokt(tmp, bare(tmp), command, "--help")
            assertEquals(0, r.code, r.err)
            assertEquals(CommandTable.help(CommandTable.find(command)!!), r.out)
        }
    }

    @Test
    fun `without a native gokt one line says how to install it, and nothing is written`(@TempDir tmp: Path) {
        val cwd = Files.createDirectories(tmp.resolve("p"))
        for (args in listOf(listOf("init", "demo"), listOf("add", "lib", "core"), listOf("clean"))) {
            val r = gokt(cwd, bare(tmp), *args.toTypedArray())
            assertEquals(1, r.code)
            assertEquals("", r.out)
            assertEquals("gokt: gokt-jvm ${args[0]} runs the native gokt, which is not installed: go install github.com/CaspianVahagn/gokotlin/gokt@${BuildInfo.goVersion} (or set GOKT_NATIVE to its path)\n", r.err)
        }
        assertEquals(emptyList<Path>(), Files.list(cwd).use { it.toList() })
        val named = gokt(cwd, bare(tmp) + ("GOKT_NATIVE" to tmp.resolve("nope").toString()), "clean")
        assertEquals(1, named.code)
        assertEquals("gokt: GOKT_NATIVE=${tmp.resolve("nope")} is not an executable file\n", named.err)
    }

    @Test
    fun `a gokt that starts gokt-jvm again is refused, not started`(@TempDir tmp: Path) {
        assumeFalse(windows)
        val bin = fake(tmp.resolve("bin"))
        val r = gokt(tmp, bare(tmp) + mapOf("GOKT_NATIVE" to bin.toString(), NativeGokt.GUARD to "/usr/local/bin/gokt"), "init", "demo")
        assertEquals(1, r.code)
        assertTrue(r.err.startsWith("gokt: /usr/local/bin/gokt is not the native gokt: it started gokt-jvm again for gokt init;"), r.err)
        assertEquals(1, r.err.lines().count { it.isNotEmpty() })
        assertFalse(Files.exists(tmp.resolve("bin/ran")))
    }

    @Test
    fun `the binary of this version in GOKT_HOME comes before gokt on PATH`(@TempDir tmp: Path) {
        assumeFalse(windows)
        val onPath = fake(tmp.resolve("path"))
        val quiet = PrintStream(ByteArrayOutputStream())
        val env = mapOf("PATH" to "${tmp.resolve("nothing")}:${onPath.parent}", "GOKT_HOME" to tmp.resolve("home").toString())
        assertEquals(onPath, NativeGokt.locate(env, null, quiet))
        val installed = fake(tmp.resolve("home/bind/${BuildInfo.version}/bin"))
        assertEquals(installed, NativeGokt.locate(env, null, quiet))
        fake(tmp.resolve("home/bind/v0.0.1-other/bin"))
        Files.delete(installed)
        assertEquals(onPath, NativeGokt.locate(env, null, quiet), "another version's binary is not taken")
        assertNull(NativeGokt.locate(env - "PATH", null, quiet))
        // P-252c (Q619): a gokt on PATH of another release is not used (and without go on PATH nothing is installed)
        fake(tmp.resolve("path"), "v0.0.1-other")
        assertNull(NativeGokt.locate(env, null, quiet), "a gokt on PATH of another version")
        assertEquals(null, NativeGokt.onPath(""))
    }

    @Test
    fun `the offline install reads the module cache as a file proxy, not GOPROXY=off (P-252c, Q636)`(@TempDir tmp: Path) {
        assumeFalse(windows)
        val go = NativeGokt.onPath(System.getenv("PATH"), "go")
        assumeTrue(go != null, "go is not on PATH")
        val proxy = NativeGokt.cacheProxy(go!!, System.getenv() + ("GOMODCACHE" to tmp.resolve("mc").toString()))
        assertEquals("file://" + tmp.resolve("mc/cache/download"), proxy)
    }

    /** `gokt-jvm init` of the installed distribution (the checkout route: it builds `gokt/` into build/gokt-native) and the native gokt itself write the same files and messages. */
    @Test
    fun `the installed gokt-jvm init writes what gokt init writes, with the same messages`(@TempDir tmp: Path) {
        assumeFalse(windows)
        val script = repo.resolve("cli/build/install/gokt/bin/gokt-jvm")
        fun run(cmd: List<String>, cwd: Path): Result {
            val pb = ProcessBuilder(cmd).directory(cwd.toFile())
            pb.environment().remove("GOKT_NATIVE")
            pb.environment().remove(NativeGokt.GUARD)
            pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
            val p = pb.start()
            val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
            val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            assertTrue(p.waitFor(5, TimeUnit.MINUTES))
            return Result(p.exitValue(), out, err.get())
        }
        val viaJvm = Files.createDirectories(tmp.resolve("jvm"))
        val viaNative = Files.createDirectories(tmp.resolve("native"))
        val args = listOf("init", "demo", "--module", "example.com/demo", "--local-rt", repo.resolve("rt").toString())
        val jvm = run(listOf(script.toString()) + args, viaJvm)
        assertEquals(0, jvm.code, jvm.err)
        val native = repo.resolve("build/gokt-native/gokt")
        assertTrue(Files.isExecutable(native), "gokt-jvm of the checkout built $native")
        val direct = run(listOf(native.toString()) + args, viaNative)
        assertEquals(0, direct.code, direct.err)
        assertEquals(direct.out.replace(viaNative.toString(), "X"), jvm.out.replace(viaJvm.toString(), "X"))
        assertEquals(direct.err.replace(viaNative.toString(), "X"), jvm.err.replace(viaJvm.toString(), "X"))
        fun tree(d: Path) = Files.walk(d).use { s -> s.filter { Files.isRegularFile(it) }.sorted().toList().map { d.relativize(it).toString() to (Files.readAllBytes(it).toList() to Files.isExecutable(it)) } }
        assertEquals(tree(viaNative.resolve("demo")), tree(viaJvm.resolve("demo")))
        // a refusal is the same too: the directory is not empty now
        val again = run(listOf(script.toString()) + args, viaJvm)
        val againNative = run(listOf(native.toString()) + args, viaNative)
        assertEquals(1, again.code)
        assertEquals(againNative.err.replace(viaNative.toString(), "X"), again.err.replace(viaJvm.toString(), "X"))
    }
}
