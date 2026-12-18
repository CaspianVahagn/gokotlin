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
 * P-251, P-252a: the native `gokt` owns the build digest (launcher/src/main/kotlin/NoopBuild.kt, the one implementation for a toolchain that reads compile requests): it records
 * a successful build with the program the JVM named, decides the next `gokt build` / `gokt run` with nothing to do without a JVM (a fake `java` that fails is first on PATH,
 * JAVA_HOME and GOKT_JAVA_HOME), and every input of the digest makes it compile again. A toolchain from before P-252a (no request format in its cli jar) gets its command line as
 * before, and a toolchain of another request format is refused in one line.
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

    // ---- every input forces a build; nothing to do starts no JVM

    /** A JDK 25 whose `java` fails and leaves its arguments in a marker: started, it is the proof that the launcher handed the build to the JVM. */
    private fun fakeJdk(tmp: Path): Path {
        val jdk = tmp.resolve("fakejdk")
        write(jdk.resolve("release"), "JAVA_VERSION=\"25.0.0\"\n")
        val java = write(jdk.resolve("bin/java"), "#!/bin/sh\necho \"fake java $*\" >&2\necho \"$*\" > \"${tmp.resolve("java-started")}\"\nexit 99\n")
        java.toFile().setExecutable(true)
        return jdk
    }

    /**
     * A JVM distribution of a few jars: the toolchain the native fingerprint reads (no JVM starts from it, the fake java fails first). With [format] its cli jar names the
     * compile request format it reads (`gokotlin/cli/compile-request-format`); without, it is a toolchain from before P-252a.
     */
    private fun fakeJvmHome(tmp: Path, format: String? = "1"): Path {
        val home = tmp.resolve("jvmhome")
        write(home.resolve("lib/a.jar"), "a")
        write(home.resolve("lib/b.jar"), "bb")
        if (format != null) {
            java.util.zip.ZipOutputStream(Files.newOutputStream(home.resolve("lib/cli-v0.0.0-test.jar"))).use { z ->
                z.putNextEntry(java.util.zip.ZipEntry("gokotlin/cli/Other.class"))
                z.write(byteArrayOf(1))
                z.putNextEntry(java.util.zip.ZipEntry(CompileRequest.FORMAT_RESOURCE))
                z.write("$format\n".toByteArray())
            }
        }
        return home
    }

    /** Records the current inputs of [dir] as a successful build of a program in `./gen/cmd/app`, the way the native `gokt` does after a compile (its own digest, `gokt build-digest`). */
    private fun record(dir: Path, env: Map<String, String>, flags: List<String> = emptyList()) {
        val r = native(dir, env, "build-digest", *flags.toTypedArray())
        assertEquals(0, r.code, "gokt build-digest in $dir: ${r.err}")
        val v = r.out.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        write(dir.resolve("build/gokt/last-build"), "inputs ${v.getValue("inputs")}\ngen ${v.getValue("gen")}\nprogram ./gen/cmd/app\n")
    }

    private class Change(val name: String, val flags: List<String> = emptyList(), val env: Map<String, String> = emptyMap(), val apply: (Path) -> Unit = {})

    private fun append(file: Path, text: String) { Files.writeString(file, Files.readString(file) + text) }

    private fun fakeEnv(tmp: Path, jdk: Path, jvmHome: Path): Map<String, String> =
        baseEnv(jvmHome, tmp) + mapOf("JAVA_HOME" to jdk.toString(), "GOKT_JAVA_HOME" to jdk.toString(), "PATH" to "${jdk.resolve("bin")}:${System.getenv("PATH")}")

    @Test
    fun `every input of the digest starts the JVM, nothing to do starts none`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        val jdk = fakeJdk(tmp)
        val jvmHome = fakeJvmHome(tmp)
        val fakeGo = write(tmp.resolve("fakego/go"), "#!/bin/sh\necho go1.99.0\n").also { it.toFile().setExecutable(true) }.parent
        val marker = tmp.resolve("java-started")
        val env = fakeEnv(tmp, jdk, jvmHome)
        // the workspace's go.work does not use the app: the warning of P-239 comes first, as on the JVM
        val upToDate = "gokt: warning: ${ws.resolve("go.work")} does not use this project, so go build, go vet and gopls in $app stop with \"main module ... does not contain package\"; " +
            "add the line `use ./app` to it (gokt builds with GOWORK=off and does not need it)\n" +
            "gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)\n"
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
            record(app, env)
            Files.deleteIfExists(marker)
            val noop = native(app, env, "build")
            assertEquals(0, noop.code, "before '${c.name}': nothing to do: ${noop.err}")
            assertFalse(Files.exists(marker), "before '${c.name}': nothing to do starts no java: ${noop.err}")
            assertEquals(upToDate, noop.err, "before '${c.name}'")
            val digestBefore = native(app, env, "build-digest").out

            c.apply(ws)
            val changedEnv = env + c.env
            if (c.name != "gen/ touched" && c.flags.isEmpty()) {
                val after = native(app, changedEnv, "build-digest").out
                assertNotEquals(digestBefore.lines().first { it.startsWith("inputs=") }, after.lines().first { it.startsWith("inputs=") }, "'${c.name}' changes the digest")
            }
            val forced = native(app, changedEnv, "build", *c.flags.toTypedArray())
            assertEquals(99, forced.code, "'${c.name}' must start the JVM: ${forced.err}")
            assertTrue(Files.exists(marker), "'${c.name}': java was started")
            // P-252b: `build --debug` goes through the request too
            val main = "gokotlin.cli.CompileMain ${app.resolve("build/gokt/request.json")}"
            assertTrue(Files.readString(marker).trim().endsWith(main), "'${c.name}': ${Files.readString(marker)}")
        }
    }

    @Test
    fun `what the launcher decides itself and what it hands to the JVM`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        val jdk = fakeJdk(tmp)
        val marker = tmp.resolve("java-started")
        val env = fakeEnv(tmp, jdk, fakeJvmHome(tmp))
        fun jvmStarted(what: String, dir: Path, vararg args: String): Run {
            Files.deleteIfExists(marker)
            val r = native(dir, env, *args)
            assertEquals(99, r.code, "$what: ${r.err}")
            assertTrue(Files.exists(marker), "$what: java was started")
            return r
        }
        fun decided(what: String, code: Int, dir: Path, vararg args: String): Run {
            Files.deleteIfExists(marker)
            val r = native(dir, env, *args)
            assertEquals(code, r.code, "$what: ${r.err}")
            assertFalse(Files.exists(marker), "$what: no java")
            return r
        }
        val first = jvmStarted("no last build", app, "build")
        assertEquals("", first.out)
        // the go.work of the workspace does not use app: the warning, then the compile request
        assertTrue(first.err.startsWith("gokt: warning: ${ws.resolve("go.work")} does not use this project"), first.err)
        val request = Files.readString(app.resolve("build/gokt/request.json"))
        assertTrue(request.contains("\"libraries\": [{\"name\": \"path: ../lib\", \"module\": \"example.com/lib\""), request)
        assertTrue(request.contains("\"uncompiledTests\": [\"${app.resolve("src/test/kotlin/app/MainTest.kt")}\"]"), request)
        assertEquals(app.resolve("../lib/src/main/kotlin").normalize().toString() + "\n", Files.readString(app.resolve("build/gokt/dependencies.txt")))
        assertFalse(Files.exists(app.resolve("build/gokt/last-build")), "a failed compile records nothing")

        record(app, env)
        val warning = "gokt: warning: ${ws.resolve("go.work")} does not use this project"
        val skipped = decided("recorded: nothing to do", 0, app, "build")
        assertTrue(skipped.err.startsWith(warning) && skipped.err.endsWith("gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)\n"), skipped.err)
        // the lines of a skipped build in a directory below the project and with --verbose: `gokt: project <root>` first, as the JVM prints it
        assertTrue(decided("below the project", 0, app.resolve("src/main/kotlin"), "build").err.startsWith("gokt: project $app\n$warning"))
        assertTrue(decided("--verbose", 0, app, "--verbose", "build").err.startsWith("gokt: project $app\n$warning"))
        jvmStarted("--no-cache", app, "build", "--no-cache")
        record(app, env)
        // P-252b: `build --debug` is a compile request with absolute //line paths (the launcher then builds the debug binary)
        val debug = jvmStarted("--debug", app, "build", "--debug")
        assertTrue(Files.readString(marker).contains("gokotlin.cli.CompileMain ${app.resolve("build/gokt/request.json")}"), debug.err)
        assertTrue(Files.readString(app.resolve("build/gokt/request.json")).contains("\n  \"linePaths\": \"absolute\",\n"), debug.err)
        record(app, env)
        // a command line the table rejects: the JVM's lines, said here
        for ((args, line) in listOf(
            listOf("build", "--frob") to "gokt: unknown option '--frob' for gokt build",
            listOf("build", "x") to "gokt: unexpected argument 'x' for gokt build",
            listOf("build", "--bind-transitive=2") to "gokt: --bind-transitive needs 0 or 1, got '2'",
            listOf("build", "--tags=a-b") to "gokt: --tags needs Go build tags (letters, digits, _ and .) separated by commas, got 'a-b'",
            listOf("build", "--", "x") to "gokt: gokt build takes no program arguments after --",
        )) {
            val r = decided(args.joinToString(" "), 2, app, *args.toTypedArray())
            assertEquals("$line\nusage: gokt build [options]  (gokt build --help)\n", r.err)
        }
        Files.deleteIfExists(marker)
        val badTags = native(app, env + ("GOKT_TAGS" to "a b"), "build")
        assertEquals(1, badTags.code)
        assertFalse(Files.exists(marker), "a bad GOKT_TAGS: no java")
        assertTrue(badTags.err.endsWith("gokt: GOKT_TAGS needs Go build tags (letters, digits, _ and .) separated by commas, got 'a b'\n"), badTags.err)
        // a record of the JVM's command line (no program line) is not trusted by a request toolchain
        Files.writeString(app.resolve("build/gokt/last-build"), Files.readString(app.resolve("build/gokt/last-build")).lines().filter { !it.startsWith("program ") }.joinToString("\n"))
        jvmStarted("a record without the program", app, "build")
        Files.writeString(app.resolve("build/gokt/last-build"), "inputs x\ngen y\nprogram ./gen/cmd/app\n")
        jvmStarted("another record", app, "build")
        // run and test are decided here too: their build is the same digest, so run starts no JVM after a recorded build (the program is the record's)
        record(app, env)
        val run = decided("run after a recorded build: go build of the recorded program", 1, app, "run")
        assertTrue(run.err.contains("gokt: gen/ is up to date"), run.err)
        // a `module:` dependency is resolved here (go mod download -json): offline and unknown, it is the JVM's message without a JVM
        Files.writeString(app.resolve("gokt.yaml"), Files.readString(app.resolve("gokt.yaml")).replace("  - path: ../lib\n", "  - path: ../lib\n  - module: example.com/remote@v1.0.0\n"))
        val remote = native(app, env + mapOf("GOPROXY" to "off", "GOFLAGS" to "-mod=mod"), "build")
        assertEquals(1, remote.code, remote.err)
        assertTrue(remote.err.contains("gokt: cannot fetch the dependency example.com/remote@v1.0.0: ") && remote.err.trim().endsWith("(required by gokt.yaml:5)"), remote.err)
    }

    @Test
    fun `a toolchain without the request format gets its command line, one of another format is refused in one line`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        val jdk = fakeJdk(tmp)
        val marker = tmp.resolve("java-started")
        // before P-252a: build, run and test reach MainKt with their arguments; a build with nothing to do is still decided here (P-251)
        val old = fakeEnv(tmp, jdk, fakeJvmHome(tmp.resolve("old").also { Files.createDirectories(it) }, format = null))
        for (args in listOf(listOf("build", "--frob"), listOf("run", "--", "a"), listOf("test", "--", "-run", "X"))) {
            Files.deleteIfExists(marker)
            assertEquals(99, native(app, old, *args.toTypedArray()).code)
            assertTrue(Files.readString(marker).trim().endsWith("gokotlin.cli.MainKt " + args.joinToString(" ")), Files.readString(marker))
        }
        record(app, old)
        Files.deleteIfExists(marker)
        assertEquals(0, native(app, old, "build").code)
        assertFalse(Files.exists(marker))
        assertFalse(Files.exists(app.resolve("build/gokt/request.json")), "no request for a toolchain that cannot read one")
        // another format: one line, no JVM
        val other = fakeEnv(tmp, jdk, fakeJvmHome(tmp.resolve("new").also { Files.createDirectories(it) }, format = "2"))
        Files.deleteIfExists(marker)
        val r = native(app, other, "build")
        assertEquals(2, r.code)
        assertFalse(Files.exists(marker))
        val version = "v" + Files.readString(repo.resolve("launcher/src/main/kotlin/Build.kt")).substringAfter("GOKT_VERSION = \"").substringBefore('"').removePrefix("v") // the Go version
        assertEquals("gokt: gokotlin $version reads compile requests of format 2, this gokt ($version) writes format 1: use gokt $version (go install github.com/CaspianVahagn/gokotlin/gokt@$version)\n", r.err)
    }

    @Test
    fun `a real build records the program, and run and build after it start no JVM`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = workspace(tmp)
        val app = ws.resolve("app")
        write(app.resolve("go.mod"), "module example.com/app\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        Files.delete(app.resolve("go.sum"))
        val env = baseEnv(installed, tmp) - "GOKT_BIND" + ("GOKT_BIND_DIR" to repo.resolve("bind").toString()) + ("GOWORK" to "off")
        val built = native(app, env, "build")
        assertEquals(0, built.code, built.err)
        assertTrue(Files.readString(app.resolve("build/gokt/last-build")).endsWith("\nprogram ./gen/cmd/app\n"), Files.readString(app.resolve("build/gokt/last-build")))
        assertTrue(Files.readString(app.resolve("build/gokt/response.json")).contains("\"program\":\"gen/cmd/app\""))
        // the same gen/ as the JVM's own command line
        val copy = tmp.resolve("copy")
        app.toFile().copyRecursively(copy.resolve("app").toFile())
        ws.resolve("lib").toFile().copyRecursively(copy.resolve("lib").toFile())
        copy.resolve("app/gen").toFile().deleteRecursively()
        val log = ByteArrayOutputStream()
        assertEquals(0, TestBuild.build(copy.resolve("app"), PrintStream(log, true), env = env, noCache = true).exitCode, log.toString())
        fun tree(d: Path) = Files.walk(d).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { d.relativize(it).toString() to Files.readString(it) }
        assertEquals(tree(copy.resolve("app/gen")).mapValues { (_, v) -> v.replace(copy.toString(), ws.toString()) }, tree(app.resolve("gen")))

        val jdk = fakeJdk(tmp)
        val noJava = env + mapOf("JAVA_HOME" to jdk.toString(), "GOKT_JAVA_HOME" to jdk.toString(), "PATH" to "${jdk.resolve("bin")}:${System.getenv("PATH")}")
        val again = native(app, noJava, "build")
        assertEquals(0, again.code, again.err)
        assertEquals("gokt: gen/ is up to date (no input changed since the last build; --no-cache builds anyway)\n", again.err)
        val run = native(app, noJava, "run")
        assertEquals(0, run.code, run.err)
        assertEquals("hello ws\n", run.out)
        assertFalse(Files.exists(tmp.resolve("java-started")), "no JVM for a build or a run with nothing to compile")
    }
}
