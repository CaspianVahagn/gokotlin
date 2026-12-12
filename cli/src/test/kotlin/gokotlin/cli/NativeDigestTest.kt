package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.CompletableFuture

/**
 * P-251: the native `gokt` decides a `gokt build` with nothing to do itself (launcher/src/main/kotlin/NoopBuild.kt), with its own copy of the build digest ([BuildDigest]).
 * This test holds the two together until P-252 leaves one: the parts that the launcher computes (its hidden `gokt build-digest`) equal the JVM's for the e2e apps, a
 * workspace with a `path:` dependency and a library at the root of a workspace; every input that changes the JVM digest changes the native one and makes `gokt build`
 * start the JVM; a build with nothing to do starts no `java` (a fake one that fails is first on PATH, JAVA_HOME and GOKT_JAVA_HOME) and prints the JVM's lines.
 */
class NativeDigestTest {
    companion object {
        private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
        private lateinit var gokt: Path

        /** The native `gokt` of this checkout (gokt/, `./gradlew launcherSync` keeps it current), built once. */
        @BeforeAll
        @JvmStatic
        fun buildLauncher(@TempDir bin: Path) {
            gokt = bin.resolve("gokt")
            val p = ProcessBuilder("go", "build", "-o", gokt.toString(), "./gokt").directory(repo.toFile()).redirectErrorStream(true).start()
            val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            check(p.waitFor() == 0) { "go build ./gokt failed:\n$out" }
        }
    }

    private val installed: Path = repo.resolve("cli/build/install/gokt")

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private fun jars(home: Path): String = Files.list(home.resolve("lib")).use { s -> s.filter { it.toString().endsWith(".jar") }.sorted().toList() }.joinToString(java.io.File.pathSeparator)

    /** The environment of both sides: the machine's, without the variables that a developer's shell may set and that this test sets itself. */
    private fun baseEnv(jvmHome: Path, tmp: Path): Map<String, String> =
        System.getenv().filterKeys { it !in setOf("GOKT_TAGS", "GOKT_BIND_TRANSITIVE", "GOKT_VERBOSE", "GOWORK", "GOKT_JAVA_HOME", "GOKT_MAVEN_URL", "GOKT_BIND_DIR") } +
            mapOf("GOKT_JVM_HOME" to jvmHome.toString(), "GOKT_HOME" to tmp.resolve("gokt-home").toString(), "GOKT_BIND" to "/nonexistent/bind")

    private class Run(val code: Int, val out: String, val err: String)

    private fun native(dir: Path, env: Map<String, String>, vararg args: String): Run {
        val pb = ProcessBuilder(listOf(gokt.toString(), "--plain") + args).directory(dir.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        return Run(p.waitFor(), out, err.get())
    }

    /** The parts of the native digest (and `inputs`, the value), or a failure with the launcher's reason when it would hand the build to the JVM. */
    private fun nativeParts(dir: Path, env: Map<String, String>, flags: List<String>): Map<String, String> {
        val r = native(dir, env, "build-digest", *flags.toTypedArray())
        assertEquals(0, r.code, "gokt build-digest in $dir: ${r.err}")
        return r.out.lines().filter { it.isNotEmpty() && !it.startsWith("gen=") }.associate { it.substringBefore('=') to it.substringAfter('=') }
    }

    /** The JVM digest of a build in [dir] with the command-line [flags] (`--tests`, `--debug`, `--export-check`, `--tags=a,b`, `--bind-transitive=0|1`), as `Gokt.build` computes it. */
    private fun jvmDigest(dir: Path, env: Map<String, String>, classPath: String, flags: List<String>): BuildDigest {
        val tests = "--tests" in flags
        val tagFlag = flags.firstOrNull { it.startsWith("--tags=") }?.let { Gokt.parseTags(it.removePrefix("--tags="), "--tags") }
        val transitiveFlag = flags.firstOrNull { it.startsWith("--bind-transitive=") }?.let { it.endsWith("=1") }
        val layout = ProjectLayout.load(dir, tests, env)
        return BuildDigest.compute(
            layout, "--debug" in flags, Gokt.resolveBindTransitive(transitiveFlag, layout.config) { env[it] }, toolchain = BuildDigest.toolchainFingerprint(classPath), env = env,
            tests = tests, exportCheck = "--export-check" in flags, tags = Gokt.resolveTags(tagFlag, layout.config) { env[it] },
        )
    }

    private fun jvmParts(dir: Path, env: Map<String, String>, classPath: String, flags: List<String>): Map<String, String> =
        jvmDigest(dir, env, classPath, flags).let { d -> LinkedHashMap(d.parts).also { it["inputs"] = d.value } }

    private fun assertSameParts(dir: Path, env: Map<String, String>, classPath: String, flags: List<String>, what: String) {
        val jvm = jvmParts(dir, env, classPath, flags)
        val native = nativeParts(dir, env, flags)
        assertEquals(jvm.keys.toList(), native.keys.toList(), "$what: the parts, in order")
        for ((k, v) in jvm) assertEquals(v, native[k], "$what: part $k")
    }

    // ---- the parts on real projects

    @Test
    fun `the e2e apps have the same digest on both sides, with and without the tests`(@TempDir tmp: Path) {
        val env = baseEnv(installed, tmp)
        val cp = jars(installed)
        val apps = Files.list(repo.resolve("tests/e2e")).use { s -> s.filter { Files.isRegularFile(it.resolve("go.mod")) }.sorted().toList() }
        assertTrue(apps.size >= 20, "the e2e apps: $apps")
        for (app in apps) {
            val dir = app.toRealPath()
            assertSameParts(dir, env, cp, emptyList(), app.fileName.toString())
            assertSameParts(dir, env, cp, listOf("--tests"), "${app.fileName} --tests")
        }
    }

    /**
     * A Gradle workspace (settings.gradle.kts, go.work) with a library `lib` (resources), an app `app` that uses it (`path: ../lib`), its own resources, tests, a `replace` of
     * a local Go module and a go.sum, and a library at the root of a second workspace that its app reaches as `path: ..` (genki's layout).
     */
    private fun workspace(tmp: Path): Path {
        val ws = tmp.resolve("ws")
        write(ws.resolve("settings.gradle.kts"), "rootProject.name = \"ws\"\ninclude(\"lib\")\ninclude(\"app\")\n")
        write(ws.resolve("go.work"), "go 1.26\n\nuse ./lib\n") // does not use app: the JVM warns, and so must the launcher
        write(ws.resolve("lib/go.mod"), "module example.com/lib\n\ngo 1.26\n")
        write(ws.resolve("lib/src/main/kotlin/greet/Greet.kt"), "package greet\n\nfun hello(name: String): String = \"hello \" + name\n")
        write(ws.resolve("lib/src/main/resources/banner.txt"), "lib banner\n")
        write(ws.resolve("godep/go.mod"), "module example.com/godep\n\ngo 1.26\n")
        write(ws.resolve("godep/g/g.go"), "package g\n\nfunc Shout(s string) string { return s + \"!\" }\n")
        write(ws.resolve("godep/.git/HEAD"), "ref: refs/heads/main\n") // skipped by the replace digest
        write(ws.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire example.com/godep v0.0.0\n\nreplace (\n\texample.com/godep => ../godep // local\n)\n")
        write(ws.resolve("app/go.sum"), "")
        write(ws.resolve("app/gokt.yaml"), "# the app\nsource: src/main/kotlin\ndependencies:\n  - path: ../lib\nbind:\n  transitive: true\n")
        write(ws.resolve("app/src/main/kotlin/app/Main.kt"), "package app\n\nimport greet.hello\n\nfun main() {\n    println(hello(\"ws\"))\n}\n")
        write(ws.resolve("app/src/main/kotlin/app/util/Util.kt"), "package app.util\n\nfun twice(n: Int): Int = n * 2\n")
        write(ws.resolve("app/src/test/kotlin/app/MainTest.kt"), "package app\n\nimport kotlin.test.Test\n\nclass MainTest {\n    @Test\n    fun works() {}\n}\n")
        write(ws.resolve("app/src/main/resources/r/data.txt"), "data\n")
        return ws
    }

    @Test
    fun `a workspace, its path dependency and a library at the root of a workspace have the same digest on both sides`(@TempDir tmp: Path) {
        val env = baseEnv(installed, tmp)
        val cp = jars(installed)
        val ws = workspace(tmp).toRealPath()
        for (flags in listOf(emptyList(), listOf("--tests"), listOf("--debug", "--export-check", "--tags=b,a", "--bind-transitive=0"))) {
            assertSameParts(ws.resolve("app"), env, cp, flags, "app $flags")
            assertSameParts(ws.resolve("lib"), env, cp, flags, "lib $flags")
            assertSameParts(ws.resolve("app/src/main/kotlin"), env, cp, flags, "a directory below the app $flags")
        }
        // genki's layout: the library is the root of the build, its app a directory below it that depends on `path: ..`
        val root = tmp.resolve("rootlib").also { Files.createDirectories(it) }.toRealPath()
        write(root.resolve("go.mod"), "module example.com/rootlib\n\ngo 1.26\n")
        write(root.resolve("src/main/kotlin/core/Core.kt"), "package core\n\nfun answer(): Int = 42\n")
        write(root.resolve("app/go.mod"), "module example.com/rootlib/app\n\ngo 1.26\n\nreplace example.com/rootlib => ..\n")
        write(root.resolve("app/gokt.yaml"), "dependencies:\n  - path: ..\nprogram: tool\n")
        write(root.resolve("app/src/main/kotlin/tool/Main.kt"), "package tool\n\nfun main() {\n    println(core.answer())\n}\n")
        write(root.resolve("gen/core/core.go"), "package core\n") // gen/ and build/ of the replaced root are not part of the replace digest
        assertSameParts(root.resolve("app"), env, cp, emptyList(), "path: ..")
        assertSameParts(root, env, cp, emptyList(), "the root library")
    }

    // ---- every input forces a build; nothing to do starts no JVM

    /** A JDK 25 whose `java` fails and leaves a marker: started, it is the proof that the launcher handed the build to the JVM. */
    private fun fakeJdk(tmp: Path): Path {
        val jdk = tmp.resolve("fakejdk")
        write(jdk.resolve("release"), "JAVA_VERSION=\"25.0.0\"\n")
        val java = write(jdk.resolve("bin/java"), "#!/bin/sh\necho \"fake java $*\" >&2\ntouch \"${tmp.resolve("java-started")}\"\nexit 99\n")
        java.toFile().setExecutable(true)
        return jdk
    }

    /** A JVM distribution of two jars: the toolchain the native fingerprint reads (no JVM starts from it, the fake java fails first). */
    private fun fakeJvmHome(tmp: Path): Path {
        val home = tmp.resolve("jvmhome")
        write(home.resolve("lib/a.jar"), "a")
        write(home.resolve("lib/b.jar"), "bb")
        return home
    }

    private class Change(val name: String, val flags: List<String> = emptyList(), val env: Map<String, String> = emptyMap(), val apply: (Path) -> Unit = {})

    private fun append(file: Path, text: String) { Files.writeString(file, Files.readString(file) + text) }

    @Test
    fun `every input that changes the JVM digest changes the native one and starts the JVM, nothing to do starts none`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        val jdk = fakeJdk(tmp)
        val jvmHome = fakeJvmHome(tmp)
        val cp = jars(jvmHome)
        val fakeGo = write(tmp.resolve("fakego/go"), "#!/bin/sh\necho go1.99.0\n").also { it.toFile().setExecutable(true) }.parent
        val marker = tmp.resolve("java-started")
        val env = baseEnv(jvmHome, tmp) + mapOf("JAVA_HOME" to jdk.toString(), "GOKT_JAVA_HOME" to jdk.toString(), "PATH" to "${jdk.resolve("bin")}:${System.getenv("PATH")}")
        val changes = listOf(
            Change("a source") { append(it.resolve("app/src/main/kotlin/app/Main.kt"), "// edited\n") },
            Change("a new source") { write(it.resolve("app/src/main/kotlin/app/More.kt"), "package app\n\nval more = 1\n") },
            Change("a removed source") { Files.delete(it.resolve("app/src/main/kotlin/app/util/Util.kt")) },
            Change("a resource") { append(it.resolve("app/src/main/resources/r/data.txt"), "more\n") },
            Change("a new resource") { write(it.resolve("app/src/main/resources/other.txt"), "x\n") },
            Change("gokt.yaml bind.transitive") { Files.writeString(it.resolve("app/gokt.yaml"), Files.readString(it.resolve("app/gokt.yaml")).replace("transitive: true", "transitive: false")) },
            Change("gokt.yaml build.tags") { append(it.resolve("app/gokt.yaml"), "build:\n  tags: [fast]\n") },
            Change("gokt.yaml program") { append(it.resolve("app/gokt.yaml"), "program: renamed\n") },
            Change("gokt.yaml comment") { append(it.resolve("app/gokt.yaml"), "# a comment\n") },
            Change("a dependency source") { append(it.resolve("lib/src/main/kotlin/greet/Greet.kt"), "// edited\n") },
            Change("a new dependency source") { write(it.resolve("lib/src/main/kotlin/greet/More.kt"), "package greet\n\nval more = 2\n") },
            Change("a dependency resource") { append(it.resolve("lib/src/main/resources/banner.txt"), "v2\n") },
            Change("the dependency's gokt.yaml") { write(it.resolve("lib/gokt.yaml"), "bind:\n  nonNull: [os.Getenv]\n") },
            Change("the dependency's go.mod") { append(it.resolve("lib/go.mod"), "\n// note\n") },
            Change("go.mod") { append(it.resolve("app/go.mod"), "\n// note\n") },
            Change("go.sum") { write(it.resolve("app/go.sum"), "example.com/godep v0.0.0 h1:x=\n") },
            Change("a file of a replaced module") { append(it.resolve("godep/g/g.go"), "// edited\n") },
            Change("the toolchain: a jar rebuilt") { Files.setLastModifiedTime(jvmHome.resolve("lib/b.jar"), FileTime.fromMillis(Files.getLastModifiedTime(jvmHome.resolve("lib/b.jar")).toMillis() + 5000)) },
            Change("the toolchain: another jar") { write(jvmHome.resolve("lib/c.jar"), "c") },
            Change("the Go version", env = mapOf("PATH" to "$fakeGo:${env["PATH"]}")),
            Change("--tags", flags = listOf("--tags=fast,extra")),
            Change("--debug", flags = listOf("--debug")),
            Change("--tests", flags = listOf("--tests")),
            Change("--export-check", flags = listOf("--export-check")),
            Change("--bind-transitive", flags = listOf("--bind-transitive=1")),
            Change("GOKT_TAGS", env = mapOf("GOKT_TAGS" to "slow")),
            Change("GOKT_BIND_TRANSITIVE", env = mapOf("GOKT_BIND_TRANSITIVE" to "1")),
            Change("GOFLAGS", env = mapOf("GOFLAGS" to "-mod=mod")),
            Change("gen/ touched") { write(it.resolve("app/gen/extra.go"), "package extra\n") },
        )
        for (c in changes) {
            val cpNow = jars(jvmHome)
            // the last build: what Gokt.build records after a successful build of the current inputs
            val recorded = jvmDigest(app, env, cpNow, emptyList())
            BuildDigest.store(app.resolve("build/gokt"), recorded, app.resolve("gen"))
            Files.deleteIfExists(marker)
            val noop = native(app, env, "build")
            assertEquals(0, noop.code, "before '${c.name}': nothing to do: ${noop.err}")
            assertFalse(Files.exists(marker), "before '${c.name}': nothing to do starts no java: ${noop.err}")
            // the JVM's lines for the same skipped build (no compile happens: the record matches)
            val jvmErr = ByteArrayOutputStream()
            val outcome = Gokt.build(app, PrintStream(jvmErr, true), env = env, toolchain = BuildDigest.toolchainFingerprint(cpNow))
            assertTrue(outcome.skipped, "before '${c.name}': the JVM skips too")
            assertEquals(jvmErr.toString(), noop.err, "before '${c.name}': the launcher prints what the JVM prints")

            c.apply(ws)
            val changedEnv = env + c.env
            val after = jvmParts(app, changedEnv, jars(jvmHome), c.flags)
            if (c.name != "gen/ touched") { // a touched gen/ leaves the inputs as they are: the record of gen/ differs
                assertNotEquals(recorded.value, after["inputs"], "'${c.name}' changes the JVM digest")
                assertEquals(after, nativeParts(app, changedEnv, c.flags), "'${c.name}': the native parts")
            }
            val forced = native(app, changedEnv, "build", *c.flags.toTypedArray())
            assertEquals(99, forced.code, "'${c.name}' must hand the build to the JVM: ${forced.err}")
            assertTrue(Files.exists(marker), "'${c.name}': java was started")
        }
    }

    @Test
    fun `the launcher hands the build to the JVM when it cannot decide`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        val jdk = fakeJdk(tmp)
        val jvmHome = fakeJvmHome(tmp)
        val marker = tmp.resolve("java-started")
        val env = baseEnv(jvmHome, tmp) + mapOf("JAVA_HOME" to jdk.toString(), "GOKT_JAVA_HOME" to jdk.toString(), "PATH" to "${jdk.resolve("bin")}:${System.getenv("PATH")}")
        fun jvmStarted(what: String, dir: Path, vararg args: String) {
            Files.deleteIfExists(marker)
            val r = native(dir, env, *args)
            assertEquals(99, r.code, "$what: ${r.err}")
            assertTrue(Files.exists(marker), "$what: java was started")
        }
        jvmStarted("no last build", app, "build")
        BuildDigest.store(app.resolve("build/gokt"), jvmDigest(app, env, jars(jvmHome), emptyList()), app.resolve("gen"))
        assertEquals(0, native(app, env, "build").code, "recorded: nothing to do")
        // the lines of a skipped build in a directory below the project and with --verbose: `gokt: project <root>` first, as the JVM prints it
        for ((dir, verbose) in listOf(app.resolve("src/main/kotlin") to false, app to true)) {
            val jvmErr = ByteArrayOutputStream()
            assertTrue(Gokt.build(dir, PrintStream(jvmErr, true), env = if (verbose) env + ("GOKT_VERBOSE" to "1") else env, toolchain = BuildDigest.toolchainFingerprint(jars(jvmHome))).skipped)
            val r = if (verbose) native(dir, env, "--verbose", "build") else native(dir, env, "build")
            assertEquals(0, r.code, r.err)
            assertTrue(jvmErr.toString().startsWith("gokt: project $app\n"), jvmErr.toString())
            assertEquals(jvmErr.toString(), r.err, "in $dir, verbose $verbose")
        }
        jvmStarted("--no-cache", app, "build", "--no-cache")
        jvmStarted("--debug (a debug binary is compiled after the build)", app, "build", "--debug")
        jvmStarted("an unknown option", app, "build", "--frob")
        jvmStarted("an argument", app, "build", "x")
        jvmStarted("a bad --bind-transitive", app, "build", "--bind-transitive=2")
        jvmStarted("a bad --tags", app, "build", "--tags=a-b")
        jvmStarted("run is not decided here", app, "run")
        jvmStarted("test is not decided here", app, "test")
        Files.writeString(app.resolve("build/gokt/last-build"), "inputs x\ngen y\n")
        jvmStarted("another record", app, "build")
        // a `module:` dependency: its version is resolved with go mod download, by the JVM
        Files.writeString(app.resolve("gokt.yaml"), Files.readString(app.resolve("gokt.yaml")).replace("  - path: ../lib\n", "  - path: ../lib\n  - module: example.com/remote@v1.0.0\n"))
        val r = native(app, env, "build-digest")
        assertEquals(3, r.code)
        assertTrue(r.err.contains("delegate: a module: dependency"), r.err)
        jvmStarted("a module: dependency", app, "build")
    }
}
