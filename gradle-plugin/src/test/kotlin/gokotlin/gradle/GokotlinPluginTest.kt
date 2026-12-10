package gokotlin.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * Functional tests of the plugin (S8-06): a sample project in a temporary directory, outside the repository tree, that includes a copy of the plugin build
 * (`pluginManagement { includeBuild }`), the installed `gokt` (`./gradlew :cli:installDist`) and the Go toolchain on PATH.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GokotlinPluginTest {
    private val repo = File(System.getProperty("gokt.repoRoot"))
    private val pluginDir = File(System.getProperty("gokt.pluginDir"))
    private val goktHome = repo.resolve("cli/build/install/gokt")
    private val sampleFixture = repo.resolve("tests/plugin/sample")

    /** `<tmp>/repo/{gradle-plugin, gradle/libs.versions.toml, gradle.properties}`: the plugin build with the files it reads from the repository root, without its build output. */
    private lateinit var shared: Path
    private lateinit var pluginCopy: File

    @AfterAll
    fun cleanUp() { shared.toFile().deleteRecursively() }

    @BeforeAll
    fun copyPlugin() {
        shared = java.nio.file.Files.createTempDirectory("gokt-plugin-test")
        pluginCopy = shared.resolve("repo/gradle-plugin").toFile()
        copyTree(pluginDir, pluginCopy, setOf("build", ".gradle", ".kotlin"))
        repo.resolve("gradle").resolve("libs.versions.toml").copyTo(shared.resolve("repo/gradle/libs.versions.toml").toFile().also { it.parentFile.mkdirs() })
        repo.resolve("gradle.properties").copyTo(shared.resolve("repo/gradle.properties").toFile())
        // the plugin build compiles LocalReplaces.kt from the driver module (P-48)
        copyTree(repo.resolve("compiler/driver/src/shared"), shared.resolve("repo/compiler/driver/src/shared").toFile(), emptySet())
    }

    private fun copyTree(from: File, to: File, skip: Set<String>) {
        from.walkTopDown().onEnter { it.name !in skip }.filter { it.isFile }.forEach { f -> f.copyTo(to.resolve(f.relativeTo(from)), overwrite = true) }
    }

    private fun sample(dir: Path): File {
        val out = dir.resolve("sample").toFile()
        copyTree(sampleFixture, out, setOf("build", "gen", ".gradle", "expected.out"))
        fun fill(name: String) = out.resolve(name).let { f ->
            f.writeText(f.readText().replace("@PLUGIN_BUILD@", pluginCopy.path).replace("@GOKT_HOME@", goktHome.path).replace("@BIND_DIR@", repo.resolve("bind").path).replace("@RT@", repo.resolve("rt").path))
        }
        listOf("settings.gradle.kts", "build.gradle.kts", "go.mod").forEach(::fill)
        return out
    }

    private fun toolchainPresent() = assumeTrue(goktHome.resolve("lib").isDirectory, "gokt is not installed: run ./gradlew :cli:installDist at the repository root first")

    private fun runner(dir: File, vararg args: String, env: Map<String, String> = emptyMap()) = GradleRunner.create()
        .withProjectDir(dir).withArguments(*args, "--stacktrace", "--max-workers=2", "-Pkotlin.daemon.jvmargs=-Xmx3g")
        .withEnvironment(System.getenv() + mapOf("GOPROXY" to "off", "GOFLAGS" to "-mod=mod") + env) // the sample needs no download: the standard library and the local rt only

    @Test
    fun `goktRun prints the program output`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val r = runner(project, "goktRun", "-q").build()
        // the gokt log lines go to stderr, ahead of the program output (the bind cache lines only with GOKT_VERBOSE, P-87)
        assertTrue(r.output.endsWith(sampleFixture.resolve("expected.out").readText()), r.output)
        assertTrue(project.resolve("gen/cmd/sample/Main.go").isFile)
        // goktStubs wrote the go.* stubs the IDE reads
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile, "stubs missing")
    }

    /** The probe of docs/ide.md: the Kotlin Gradle plugin analyses the sources with the arguments the IDE imports; `e: file:` lines are frontend errors (the JVM backend then gives up, expected). */
    private fun probe(project: File): List<String> =
        runner(project, "-PideProbe", "compileKotlin").buildAndFail().output.lines().filter { it.startsWith("e: file:") }

    @Test
    fun `the IDE model resolves go imports and the gokotlin stdlib with zero errors, and reports a real error`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        assertEquals(emptyList<String>(), probe(project))
        // the probe is not blind: an error in the user's file is reported at its line
        project.resolve("src/main/kotlin/Main.kt").appendText("val brokenProbe: Int = \"x\"\n")
        val errors = probe(project)
        assertEquals(1, errors.size, errors.toString())
        assertTrue(errors.single().contains("Main.kt:") && errors.single().contains("type mismatch"), errors.single())
    }

    @Test
    fun `compile tasks are disabled without the probe and the sample has no JVM stdlib`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val out = runner(project, "build").build().output
        assertTrue(out.contains(":compileKotlin SKIPPED"), out)
        val deps = runner(project, "dependencies", "--configuration", "compileClasspath").build().output
        assertTrue(!deps.contains("kotlin-stdlib"), deps)
    }

    @Test
    fun `a missing Go toolchain is reported by name with an install hint`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val r = runner(project, "goktStubs", env = mapOf("PATH" to "/nonexistent")).buildAndFail()
        assertTrue(r.output.contains("'go' was not found on PATH") && r.output.contains("Install Go"), r.output)
    }

    @Test
    fun `another Kotlin Gradle plugin version is refused with the pinned version in the message`() {
        val e = assertThrows<org.gradle.api.GradleException> { checkKotlinVersion("2.3.0", "2.4.21", "v0.2.0", ":app") }
        assertTrue(e.message!!.contains("needs the Kotlin Gradle plugin 2.4.21") && e.message!!.contains(":app has 2.3.0"), e.message)
        checkKotlinVersion("2.4.21", "2.4.21", "v0.2.0", ":app")
    }

    // ---- P-48: inputs, outputs and the build cache ----

    private fun outcome(r: BuildResult, task: String = ":goktBuild") = r.task(task)?.outcome

    private fun genFiles(project: File): Map<String, String> =
        project.resolve("gen").walkTopDown().filter { it.isFile }.sortedBy { it.path }.associate { it.relativeTo(project).path to it.readText() }

    /** Runs `goktBuild`, expects [expected], and returns the build. */
    private fun build(project: File, expected: TaskOutcome, what: String, vararg more: String, env: Map<String, String> = emptyMap()): BuildResult {
        val r = runner(project, "goktBuild", *more, env = env).build()
        assertEquals(expected, outcome(r), "$what:\n${r.output}")
        return r
    }

    private fun edit(file: File, change: (String) -> String) = file.writeText(change(file.readText()))

    @Test
    fun `goktBuild is up to date when nothing changed and reruns for a source, go_mod, go_sum, a replaced module or the Go environment (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        build(project, TaskOutcome.SUCCESS, "first build")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")
        // a normal build holds no absolute path: the output of one checkout is right in another (LinePaths.RELATIVE)
        for ((name, text) in genFiles(project)) {
            assertFalse(text.contains(project.path) || text.contains(dir.toString()), "$name holds an absolute path")
            assertTrue(!name.endsWith(".go") || text.contains("//line src/main/kotlin/"), "$name: relative //line paths")
        }

        val main = project.resolve("src/main/kotlin/Main.kt")
        edit(main) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "a .kt edit")
        project.resolve("src/main/kotlin/Extra.kt").writeText("fun extra() = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new .kt file")
        project.resolve("README.md").writeText("not an input\n")
        project.resolve("src/main/kotlin/notes.txt").writeText("not Kotlin\n")
        build(project, TaskOutcome.UP_TO_DATE, "files that are not inputs")

        edit(project.resolve("go.mod")) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "go.mod")
        project.resolve("go.sum").writeText("example.com/x v1.0.0 h1:abc\n")
        build(project, TaskOutcome.SUCCESS, "go.sum")
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        build(project, TaskOutcome.SUCCESS, "GOFLAGS", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false"))
        build(project, TaskOutcome.UP_TO_DATE, "GOFLAGS again", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false"))
        build(project, TaskOutcome.SUCCESS, "GOTOOLCHAIN", env = mapOf("GOFLAGS" to "-mod=mod -buildvcs=false", "GOTOOLCHAIN" to "local"))
    }

    @Test
    fun `goktBuild reruns when a file below src_main_resources changes, is added or removed, and copies it next to the Go file (P-117)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val resources = project.resolve("src/main/resources")
        resources.mkdirs()
        resources.resolve("greeting.txt").writeText("one\n")
        project.resolve("src/main/kotlin/Main.kt").writeText(
            "import gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"greeting.txt\")\nval greeting: String = embedded()\n\nfun main() {\n    print(greeting)\n}\n",
        )
        build(project, TaskOutcome.SUCCESS, "first build")
        assertEquals("one\n", project.resolve("gen/cmd/sample/greeting.txt").readText())
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        resources.resolve("greeting.txt").writeText("two\n")
        build(project, TaskOutcome.SUCCESS, "an edited resource")
        assertEquals("two\n", project.resolve("gen/cmd/sample/greeting.txt").readText())
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        resources.resolve("unused.txt").writeText("x")
        build(project, TaskOutcome.SUCCESS, "an added resource")
        resources.resolve("unused.txt").delete()
        build(project, TaskOutcome.SUCCESS, "a removed resource")
        build(project, TaskOutcome.UP_TO_DATE, "settled again")
    }

    @Test
    fun `goktBuild reruns when a file of a path dependency changes, and the IDE model gets its sources as a root (P-145)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        // the library lies beside the project, outside its directory: gokt.yaml names it, the task inputs and the source roots follow
        val lib = dir.resolve("greet-lib").toFile()
        lib.resolve("src/main/kotlin/greet").mkdirs()
        lib.resolve("go.mod").writeText("module example.com/greetlib\n\ngo 1.26\n")
        lib.resolve("src/main/kotlin/greet/Greet.kt").writeText("package greet\n\nfun hello(): String = \"one\"\n")
        project.resolve("gokt.yaml").writeText("dependencies:\n  - path: ../greet-lib\n")
        project.resolve("src/main/kotlin/Main.kt").writeText("import greet.hello\n\nfun main() {\n    println(hello())\n}\n")
        build(project, TaskOutcome.SUCCESS, "first build")
        assertTrue(project.resolve("gen/greet/Greet.go").readText().contains("\"one\""), "the library package is generated below gen/")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        lib.resolve("src/main/kotlin/greet/Greet.kt").writeText("package greet\n\nfun hello(): String = \"two\"\n")
        build(project, TaskOutcome.SUCCESS, "an edit in the library")
        assertTrue(project.resolve("gen/greet/Greet.go").readText().contains("\"two\""))
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        lib.resolve("src/main/kotlin/greet/More.kt").writeText("package greet\n\nfun more() = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new file in the library")
        edit(lib.resolve("go.mod")) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "the library's go.mod")
        assertEquals(lib.resolve("src/main/kotlin").path, project.resolve("build/gokt/dependencies.txt").readText().trim(), "the list that the IDE model reads")
    }

    @Test
    fun `goktBuild reruns when a resource of a path dependency changes and copies it next to the library package (P-175)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val lib = dir.resolve("store-lib").toFile()
        lib.resolve("src/main/kotlin/store").mkdirs()
        lib.resolve("src/main/resources/migrations").mkdirs()
        lib.resolve("go.mod").writeText("module example.com/storelib\n\ngo 1.26\n")
        lib.resolve("src/main/kotlin/store/Store.kt").writeText(
            "package store\n\nimport go.embed.FS\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"migrations\")\nval migrations: FS = embedded()\n\nfun first(): String = migrations.readFile(\"migrations/001.sql\").decodeToString()\n",
        )
        lib.resolve("src/main/resources/migrations/001.sql").writeText("one\n")
        project.resolve("gokt.yaml").writeText("dependencies:\n  - path: ../store-lib\n")
        project.resolve("src/main/kotlin/Main.kt").writeText("import store.first\n\nfun main() {\n    print(first())\n}\n")
        build(project, TaskOutcome.SUCCESS, "first build")
        assertEquals("one\n", project.resolve("gen/store/migrations/001.sql").readText(), "the library's resource is next to its package")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")

        lib.resolve("src/main/resources/migrations/001.sql").writeText("two\n")
        build(project, TaskOutcome.SUCCESS, "an edited resource of the library")
        assertEquals("two\n", project.resolve("gen/store/migrations/001.sql").readText())
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        lib.resolve("src/main/resources/migrations/002.sql").writeText("x\n")
        build(project, TaskOutcome.SUCCESS, "an added resource of the library")
        assertEquals("x\n", project.resolve("gen/store/migrations/002.sql").readText())
    }

    @Test
    fun `goktBuild reruns when a replaced local module changes, which go_mod does not show (P-48, Q36)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val rt = dir.resolve("rt-copy").toFile()
        copyTree(repo.resolve("rt"), rt, setOf("build"))
        edit(project.resolve("go.mod")) { it.replace(repo.resolve("rt").path, rt.path) }
        build(project, TaskOutcome.SUCCESS, "first build")
        build(project, TaskOutcome.UP_TO_DATE, "nothing changed")
        rt.resolve("zz_added.go").writeText("package rt\n\nconst Added = 1\n")
        build(project, TaskOutcome.SUCCESS, "a new file in the replaced module")
        val first = rt.walkTopDown().first { it.isFile && it.name == "go.mod" }
        edit(first) { it + "\n// edited\n" }
        build(project, TaskOutcome.SUCCESS, "an edit in the replaced module")
        build(project, TaskOutcome.UP_TO_DATE, "settled")
    }

    @Test
    fun `goktBuild reruns for another toolchain or gokotlin version, not for the same toolchain in another place (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        build(project, TaskOutcome.SUCCESS, "first build")

        // the same jars, another directory: the classpath is fingerprinted by content
        val home = dir.resolve("gokt-copy").toFile()
        copyTree(goktHome, home, emptySet())
        edit(project.resolve("build.gradle.kts")) { it.replace(goktHome.path, home.path) }
        build(project, TaskOutcome.UP_TO_DATE, "the same toolchain elsewhere")

        // another jar on the toolchain classpath
        java.util.zip.ZipOutputStream(home.resolve("lib/zz-extra.jar").outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("gokotlin/extra.txt")); z.write("x".toByteArray()); z.closeEntry() }
        build(project, TaskOutcome.SUCCESS, "another toolchain jar")
        build(project, TaskOutcome.UP_TO_DATE, "settled")

        edit(project.resolve("build.gradle.kts")) { it + "\ngokotlin { version = \"v9.9.9\" }\n" }
        build(project, TaskOutcome.SUCCESS, "the gokotlin version")
    }

    @Test
    fun `goktStubs is up to date too, and goktRun and goktDebug are never up to date or cacheable (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val first = runner(project, "goktStubs").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktStubs"), first.output)
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktStubs").build(), ":goktStubs"))
        assertTrue(project.resolve("build/gokt/bindings/go/strings.kt").isFile)

        for (i in 1..2) {
            val r = runner(project, "goktRun", "-q").build()
            assertEquals(TaskOutcome.SUCCESS, outcome(r, ":goktRun"), r.output)
        }
        assertTrue(GoktBuildTask::class.java.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java))
        assertTrue(GoktStubsTask::class.java.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java))
        for (c in listOf(GoktRunTask::class.java, GoktDebugTask::class.java, GoktBindTask::class.java)) {
            assertFalse(c.isAnnotationPresent(org.gradle.api.tasks.CacheableTask::class.java), "${c.simpleName} must not be cacheable")
            assertTrue(c.isAnnotationPresent(org.gradle.work.DisableCachingByDefault::class.java), c.simpleName)
        }
    }

    @Test
    fun `goktBuild and goktStubs come from the build cache after the outputs are gone, also in another checkout (P-48)`(@TempDir dir: Path) {
        toolchainPresent()
        val cache = dir.resolve("build-cache").toFile()
        fun checkout(name: String): File = sample(dir.resolve(name).also { java.nio.file.Files.createDirectories(it) }).also { p ->
            p.resolve("settings.gradle.kts").appendText("\nbuildCache { local { directory = file(\"${cache.path.replace('\\', '/')}\") } }\n")
        }
        val a = checkout("a")
        val args = arrayOf("goktBuild", "goktStubs", "--build-cache")
        val first = runner(a, *args).build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktBuild"), first.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktStubs"), first.output)
        val generated = genFiles(a)
        assertTrue(generated.isNotEmpty())
        val stubs = a.resolve("build/gokt/bindings/go/strings.kt").readText()

        // `clean` of the generated outputs: gen/ and the stubs
        a.resolve("gen").deleteRecursively(); a.resolve("build/gokt/bindings").deleteRecursively()
        val again = runner(a, *args).build()
        assertEquals(TaskOutcome.FROM_CACHE, outcome(again, ":goktBuild"), again.output)
        assertEquals(TaskOutcome.FROM_CACHE, outcome(again, ":goktStubs"), again.output)
        assertEquals(generated, genFiles(a))
        assertEquals(stubs, a.resolve("build/gokt/bindings/go/strings.kt").readText())

        // another checkout of the same project (another directory, nothing built): the same inputs, the same cache entry
        val b = checkout("b")
        val other = runner(b, *args).build()
        assertEquals(TaskOutcome.FROM_CACHE, outcome(other, ":goktBuild"), other.output)
        assertEquals(TaskOutcome.FROM_CACHE, outcome(other, ":goktStubs"), other.output)
        assertEquals(generated, genFiles(b), "a cache hit from another checkout is the same output")

        // a changed source is a miss
        edit(b.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(b, "goktBuild", "--build-cache").build(), ":goktBuild"))
    }

    // ---- P-03: gokt.yaml is the one home of the project settings; the CLI and the plugin read the same file ----

    /** The sample with a program that needs `bind.extra` (a type two levels away: net/http -> crypto/tls -> crypto/x509) and its sources moved to `kt/`. */
    private fun depthTwoSample(dir: Path): File {
        val project = sample(dir)
        project.resolve("kt").mkdirs()
        project.resolve("src").deleteRecursively()
        project.resolve("kt/Main.kt").writeText("""
            import go.net.http.*

            fun main() {
                val pool = Transport().tlsClientConfig!!.rootCAs!!
                println(pool.equal(pool))
            }
        """.trimIndent() + "\n")
        return project
    }

    /** `gokt build` of the installed distribution, as a user runs it from the shell (no Gradle involved). */
    private fun gokt(project: File, vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder(goktHome.resolve("bin/gokt-jvm").path, *args).directory(project).redirectErrorStream(true).also {
            it.environment().putAll(mapOf("GOKT_BIND_DIR" to repo.resolve("bind").path, "GOPROXY" to "off", "GOFLAGS" to "-mod=mod"))
            it.environment().remove("GOKT_BIND"); it.environment().remove("GOKT_BIND_TRANSITIVE")
        }.start()
        val out = p.inputStream.bufferedReader().readText()
        return p.waitFor() to out
    }

    @Test
    fun `gokt yaml is read by the plugin and by the CLI, and both generate the same gen (P-03)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = depthTwoSample(dir)

        // without the file: the default source directory does not exist, in both
        val noFile = runner(project, "goktBuild").buildAndFail()
        assertTrue(noFile.output.contains("no Kotlin sources"), noFile.output)
        assertEquals(1, gokt(project, "build").first)

        // source only: the type of depth 2 is opaque, in both
        project.resolve("gokt.yaml").writeText("source: kt\n")
        val opaque = runner(project, "goktBuild").buildAndFail()
        assertTrue(opaque.output.contains("equal"), opaque.output)
        val (code, log) = gokt(project, "build")
        assertEquals(1, code, log)
        assertTrue(log.contains("equal"), log)

        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        val r = runner(project, "goktBuild").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(r), r.output)
        val byGradle = genFiles(project)
        assertTrue(byGradle.isNotEmpty())
        assertTrue(byGradle.values.any { it.contains(".Equal(") })

        project.resolve("gen").deleteRecursively(); project.resolve("build/gokt").deleteRecursively()
        val (cliCode, cliLog) = gokt(project, "build")
        assertEquals(0, cliCode, cliLog)
        assertEquals(byGradle, genFiles(project), "gokt build and goktBuild generate the same gen/ from the same gokt.yaml")

        // bind.transitive is read too: off, crypto/tls (depth 1) is opaque and the program no longer compiles, in both; gokt.yaml is an input of the task
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n  transitive: false\n")
        val off = runner(project, "goktBuild").buildAndFail()
        assertTrue(off.output.contains("rootCAs"), off.output)
        val (offCode, offLog) = gokt(project, "build")
        assertEquals(1, offCode, offLog)
        assertTrue(offLog.contains("rootCAs"), offLog)
        // an error in the file is reported with its line
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  xtra: []\n")
        val bad = runner(project, "goktBuild").buildAndFail()
        assertTrue(bad.output.contains("gokt.yaml:3: unknown key 'bind.xtra'"), bad.output)
    }

    @Test
    fun `a sourceDir in the build script that differs from gokt yaml fails with a message, one that agrees is fine (P-03)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = depthTwoSample(dir)
        project.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        project.resolve("build.gradle.kts").appendText("\ngokotlin { sourceDir = file(\"other\") }\n")
        project.resolve("other").mkdirs()
        val clash = runner(project, "goktBuild").buildAndFail()
        assertTrue(clash.output.contains("`gokotlin { sourceDir }` is 'other', but gokt.yaml says source: kt"), clash.output)

        project.resolve("build.gradle.kts").appendText("\ngokotlin { sourceDir = file(\"kt\") }\n")
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build()))
    }

    // ---- P-49: the warm compiler process ----

    private val workerLine = Regex("""gokt warm compiler pid (\d+): request (\d+) \(gokt (\w+)\) exit code (\d+)""")

    /** `(pid, request number)` of the worker lines in the `--info` output of [r], in output order. */
    private fun workerRuns(r: BuildResult): List<Pair<Long, Int>> = workerLine.findAll(r.output).map { it.groupValues[1].toLong() to it.groupValues[2].toInt() }.toList()

    @Test
    fun `goktBuild and goktStubs run in one warm compiler process that later builds reuse, and gen is the same as without it (P-49)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val first = runner(project, "goktBuild", "goktStubs", "--info").build()
        val a = workerRuns(first)
        assertEquals(2, a.size, "goktStubs and goktBuild: ${first.output}")
        assertEquals(1, a.map { it.first }.distinct().size, "one worker process")
        val generated = genFiles(project)
        assertTrue(generated.isNotEmpty())

        // another Gradle build in the same Gradle daemon: the same worker process serves it (the counter goes on)
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        val second = runner(project, "goktBuild", "--info").build()
        val b = workerRuns(second)
        assertEquals(1, b.size, second.output)
        assertEquals(a.first().first, b.single().first, "the process of the first build serves the second")
        assertTrue(b.single().second > a.maxOf { it.second }, "$a then $b")

        // the fallback: one JVM per task, no worker, the same output
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited again\n" }
        val plain = runner(project, "goktBuild", "-Pgokotlin.worker=false", "--info").build()
        assertEquals(emptyList<Pair<Long, Int>>(), workerRuns(plain), plain.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(plain), plain.output)
        edit(project.resolve("src/main/kotlin/Main.kt")) { it.removeSuffix("\n// edited again\n") }
        val again = runner(project, "goktBuild", "--info").build()
        assertEquals(1, workerRuns(again).size, again.output)
        // gen/ of the worker equals gen/ of a javaexec build of the same sources
        val viaWorker = genFiles(project)
        project.resolve("gen").deleteRecursively(); project.resolve("build/gokt").deleteRecursively()
        runner(project, "goktBuild", "-Pgokotlin.worker=false").build()
        assertEquals(viaWorker, genFiles(project), "the worker and a one-shot JVM generate the same gen/")
    }

    @Test
    fun `two projects with different settings in one build get their own output from one warm process, and the environment of each build reaches it (P-49, Q27)`(@TempDir dir: Path) {
        toolchainPresent()
        val root = sample(dir)
        root.resolve("gokt.yaml").writeText("bind:\n  transitive: false\n")
        // the second project: its sources elsewhere (gokt.yaml), a type two levels away (bind.extra)
        val sub = root.resolve("sub").also { it.mkdirs() }
        root.resolve("go.mod").copyTo(sub.resolve("go.mod"))
        sub.resolve("go.mod").writeText(sub.resolve("go.mod").readText().replace("module example.com/sample", "module example.com/sub"))
        root.resolve("build.gradle.kts").copyTo(sub.resolve("build.gradle.kts"))
        sub.resolve("kt").mkdirs()
        sub.resolve("kt/Main.kt").writeText("""
            import go.net.http.*

            fun main() {
                val pool = Transport().tlsClientConfig!!.rootCAs!!
                println(pool.equal(pool))
            }
        """.trimIndent() + "\n")
        sub.resolve("gokt.yaml").writeText("source: kt\nbind:\n  extra: [crypto/x509]\n")
        root.resolve("settings.gradle.kts").appendText("\ninclude(\"sub\")\n")

        val r = runner(root, "goktBuild", ":sub:goktBuild", "--parallel", "--info").build()
        val runs = workerRuns(r)
        assertEquals(2, runs.size, r.output)
        assertEquals(1, runs.map { it.first }.distinct().size, "both projects were built by one worker: $runs")
        assertEquals(runs.minOf { it.second } + 1, runs.maxOf { it.second }, "one after the other, serialized: $runs")
        val rootGen = genFiles(root).filterKeys { !it.startsWith("sub/") }
        assertTrue(rootGen.keys.any { it == "gen/cmd/sample/Main.go" }, rootGen.keys.toString())
        val subGen = sub.resolve("gen").walkTopDown().filter { it.isFile }.associate { it.relativeTo(sub).path to it.readText() }
        assertTrue(subGen.values.any { it.contains(".Equal(") }, subGen.keys.toString())
        assertTrue(rootGen.values.none { it.contains(".Equal(") } && subGen.values.none { it.contains("ToUpper") }, "no output of one project in the other")
        // nothing of sub/ in root: `gen/` of the root holds only the sample
        assertTrue(root.resolve("gen").walkTopDown().filter { it.isFile }.none { it.readText().contains("example.com/sub") })

        // the environment of a build is the one the worker uses, not the one it started with: GOKT_BIND_TRANSITIVE=0 for this build only (sub needs depth 1)
        sub.resolve("gen").deleteRecursively()
        sub.resolve("build/gokt/last-build").delete()
        val off = runner(root, ":sub:goktBuild", "--info", env = mapOf("GOKT_BIND_TRANSITIVE" to "0")).buildAndFail()
        assertTrue(off.output.contains("rootCAs"), off.output)
        val on = runner(root, ":sub:goktBuild", "--info").build()
        assertEquals(runs.first().first, workerRuns(on).single().first, "the same worker, after a build with another environment: ${on.output}")
        assertTrue(sub.resolve("gen/cmd/sub/Main.go").isFile)
    }

    @Test
    fun `another toolchain class path is another warm process, the memory rule starts a fresh one (P-49)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val a = workerRuns(runner(project, "goktBuild", "--info").build()).single().first

        val home = dir.resolve("gokt-copy").toFile()
        copyTree(goktHome, home, emptySet())
        edit(project.resolve("build.gradle.kts")) { it.replace(goktHome.path, home.path) }
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited\n" }
        val moved = workerRuns(runner(project, "goktBuild", "--info").build()).single()
        assertTrue(moved.first != a, "the toolchain is found at another path: another process")
        assertEquals(1, moved.second)
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// again\n" }
        assertEquals(moved.first, workerRuns(runner(project, "goktBuild", "--info").build()).single().first, "and then the same one")
        java.util.zip.ZipOutputStream(home.resolve("lib/zz-extra.jar").outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("gokotlin/extra.txt")); z.write("x".toByteArray()); z.closeEntry() }
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// edited again\n" }
        val c = workerRuns(runner(project, "goktBuild", "--info").build()).single()
        assertTrue(c.first != a && c.first != moved.first, "another toolchain class path starts a fresh process")
        assertEquals(1, c.second, "its first request")

        // the memory rule: after restartAfter builds the next one is served by a fresh worker
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// third\n" }
        val d = workerRuns(runner(project, "goktBuild", "--info", "-Pgokotlin.worker.restartAfter=2").build()).single()
        assertEquals(c.first to 2, d, "the second request is the last one of this process")
        edit(project.resolve("src/main/kotlin/Main.kt")) { it + "\n// fourth\n" }
        val e = workerRuns(runner(project, "goktBuild", "--info", "-Pgokotlin.worker.restartAfter=2").build()).single()
        assertTrue(e.first != c.first && e.second == 1, "a fresh process after restartAfter builds: $c $d $e")
    }

    @Test
    fun `goktTest compiles the Kotlin tests and runs go test, a failing test fails the build with its kt line, and the IDE model sees the tests (P-45)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        val test = project.resolve("src/test/kotlin/MainTest.kt")
        test.parentFile.mkdirs()
        test.writeText("import kotlin.test.*\n\nclass MainTest {\n    @Test\n    fun passes() {\n        assertEquals(2, 1 + 1)\n    }\n}\n")
        val ok = runner(project, "goktTest", "--args=-v").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktTest"), ok.output)
        assertTrue(ok.output.contains("--- PASS: TestMainTest_passes"), ok.output)
        assertTrue(project.resolve("gen/cmd/sample/MainTest_test.go").isFile, "the test file is generated next to the program")
        // never up to date: it runs the tests
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktTest").build(), ":goktTest"))
        // goktBuild does not compile the tests
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktBuild").build(), ":goktBuild"))
        assertFalse(project.resolve("gen/cmd/sample/MainTest_test.go").exists(), "a build without tests leaves no _test.go")

        // the IDE model analyses the tests with the sources, and reports an error in one
        assertEquals(emptyList<String>(), probe(project))
        test.appendText("\n@Test\nfun fails() {\n    assertEquals(1, 2, \"in the test\")\n}\n")
        val failed = runner(project, "goktTest").buildAndFail()
        assertTrue(failed.output.contains("MainTest.kt:12: in the test. expected:<1> but was:<2>"), failed.output)
        assertTrue(failed.output.contains("go test failed with exit code 1"), failed.output)
        test.appendText("\nval brokenProbe: Int = \"x\"\n")
        val errors = probe(project)
        assertTrue(errors.size == 1 && errors.single().contains("MainTest.kt:") && errors.single().contains("type mismatch"), errors.toString())
    }

    private fun libSample(dir: Path): File {
        val project = sample(dir)
        val lib = project.resolve("src/main/kotlin/lib/Lib.kt")
        lib.parentFile.mkdirs()
        lib.writeText("package lib\n\nfun add(a: Int, b: Int): Int = a + b\n")
        return project
    }

    @Test
    fun `goktApiDump and goktApiCheck write, check and fail on the Go surface, and are up to date when nothing changed (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val dumped = runner(project, "goktApiDump").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(dumped, ":goktApiDump"), dumped.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(dumped, ":goktApiTool"), dumped.output)
        val api = project.resolve("api.txt")
        assertTrue(api.readText().contains("lib: func Add(int, int) int"), api.readText())
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktApiDump").build(), ":goktApiDump"))

        val ok = runner(project, "goktApiCheck").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(ok, ":goktApiCheck"), ok.output)
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktApiCheck").build(), ":goktApiCheck"), "unchanged sources and api.txt")

        // a removed function is a difference: - line; check runs it (api.txt exists, so `check` depends on goktApiCheck)
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it.replace("fun add(a: Int, b: Int): Int = a + b", "fun add(a: Int, b: Int, c: Int): Int = a + b + c") }
        val failed = runner(project, "check").buildAndFail()
        assertEquals(TaskOutcome.FAILED, outcome(failed, ":goktApiCheck"), failed.output)
        assertTrue(failed.output.contains("- lib: func Add(int, int) int"), failed.output)
        assertTrue(failed.output.contains("+ lib: func Add(int, int, int) int"), failed.output)
        // after the dump the check passes again
        runner(project, "goktApiDump").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "check").build(), ":goktApiCheck"))

        // an addition passes, and fails with --strict
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it + "\nfun twice(a: Int): Int = a * 2\n" }
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktApiCheck").build(), ":goktApiCheck"))
        val strict = runner(project, "goktApiCheck", "--strict").buildAndFail()
        assertTrue(strict.output.contains("+ lib: func Twice(int) int"), strict.output)
    }

    @Test
    fun `goktApiCheck is not part of check without api_txt (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val r = runner(project, "check", "--dry-run").build()
        assertFalse(r.output.contains(":goktApiCheck"), r.output)
    }

    @Test
    fun `goktSync runs stdlib, stubs and build, adds goktApiCheck only with api_txt, is up to date and reuses the configuration cache (P-101)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        val plan = runner(project, "goktSync", "--dry-run").build().output
        listOf(":goktStdlib", ":goktStubs", ":goktBuild", ":goktSync").forEach { assertTrue(plan.contains(it), "$it in the plan:\n$plan") }
        assertFalse(plan.contains(":goktApiCheck"), plan)

        val first = runner(project, "goktSync", "--configuration-cache").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.SUCCESS, outcome(first, it), "$it:\n${first.output}") }
        assertTrue(project.resolve("build/gokt/bindings").isDirectory && project.resolve("build/gokt/stdlib").isDirectory && project.resolve("gen").isDirectory)
        val second = runner(project, "goktSync", "--configuration-cache").build()
        listOf(":goktStdlib", ":goktStubs", ":goktBuild").forEach { assertEquals(TaskOutcome.UP_TO_DATE, outcome(second, it), "$it:\n${second.output}") }
        assertTrue(second.output.contains("Reusing configuration cache."), second.output)

        // with api.txt the check joins the sync
        runner(project, "goktApiDump").build()
        val withApi = runner(project, "goktSync", "--dry-run").build().output
        assertTrue(withApi.contains(":goktApiCheck"), withApi)
    }

    @Test
    fun `goktExport twice writes the same bytes, is up to date, and goktExportCheck fails for a stale tree (P-82)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = libSample(dir)
        fun tree(): Map<String, String> = project.resolve("build/gokt/module").walkTopDown().filter { it.isFile }.sortedBy { it.path }.associate { it.relativeTo(project).path to it.readText() }
        val first = runner(project, "goktExport").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(first, ":goktExport"), first.output)
        val a = tree()
        assertTrue(a.keys.any { it.endsWith("lib/Lib.go") } && a.keys.any { it.endsWith("api.txt") }, a.keys.toString())
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktExport").build(), ":goktExport"))
        // forced rerun: byte-identical
        val again = runner(project, "goktExport", "--rerun-tasks").build()
        assertEquals(TaskOutcome.SUCCESS, outcome(again, ":goktExport"), again.output)
        assertEquals(a, tree(), "the second export is byte-identical")

        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
        edit(project.resolve("src/main/kotlin/lib/Lib.kt")) { it + "\nfun twice(a: Int): Int = a * 2\n" }
        val stale = runner(project, "goktExportCheck").buildAndFail()
        assertTrue(stale.output.contains("is not what gokt export writes now"), stale.output)
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExport").build(), ":goktExport"))
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(project, "goktExportCheck").build(), ":goktExportCheck"))
    }

    @Test
    fun `goktTasks prints every task as JSON, custom tasks and escapes included, and reuses the configuration cache (P-102c)`(@TempDir dir: Path) {
        toolchainPresent()
        val project = sample(dir)
        project.resolve("build.gradle.kts").appendText(
            """

            tasks.register("deployDocs") {
                group = "publishing"
                description = "Publishes the docs: a \"quoted\" word and a backslash \\"
                doLast { println("deployed") }
            }
            tasks.register("undocumented")
            """.trimIndent(),
        )
        val first = runner(project, "goktTasks", "-q", "--console=plain", "--configuration-cache").build()
        val line = first.output.lines().first { it.startsWith("[{") }
        val tasks = parseListing(line)
        assertEquals("publishing", tasks["deployDocs"]?.first, line)
        assertEquals("Publishes the docs: a \"quoted\" word and a backslash \\", tasks["deployDocs"]?.second, line)
        assertEquals("other" to "", tasks["undocumented"], line)
        // the plugin's own tasks, with their group and description
        listOf("goktBuild", "goktStubs", "goktSync", "goktTasks", "goktApiCheck").forEach { assertEquals("gokotlin", tasks[it]?.first, "$it in $line") }
        assertTrue(tasks["goktSync"]!!.second.contains("Brings the project up to date"), line)
        assertTrue(tasks.containsKey("build") && tasks.containsKey("tasks"), line)
        // a second run is served from the configuration cache and prints the same
        val second = runner(project, "goktTasks", "-q", "--console=plain", "--configuration-cache").build()
        assertEquals(line, second.output.lines().first { it.startsWith("[{") })
        val verbose = runner(project, "goktTasks", "--configuration-cache").build()
        assertTrue(verbose.output.contains("Reusing configuration cache."), verbose.output)
    }

    /** name -> (group, description) of the one-line JSON listing (flat objects of three string members). */
    private fun parseListing(line: String): Map<String, Pair<String, String>> {
        val str = Regex(""""((?:[^"\\]|\\.)*)"""")
        fun unescape(t: String) = t.replace(Regex("""\\(.)""")) { m -> when (val c = m.groupValues[1]) { "n" -> "\n"; "t" -> "\t"; else -> c } }
        return Regex("""\{[^{}]*\}""").findAll(line).associate { o ->
            val parts = str.findAll(o.value).map { unescape(it.groupValues[1]) }.toList() // name, <name>, group, <group>, description, <description>
            parts[1] to (parts[3] to parts[5])
        }
    }

    /** `gokt <args>` of the installed distribution in [dir] (exit code 0 expected); its settings then include the copy of the plugin build instead of the checkout's. */
    private fun scaffold(dir: File, vararg args: String) {
        val (code, out) = gokt(dir, *args)
        assertEquals(0, code, "gokt ${args.joinToString(" ")}: $out")
    }

    private fun usePluginCopy(root: File) = edit(root.resolve("settings.gradle.kts")) { it.replace("includeBuild(\"${repo.resolve("gradle-plugin").path}\")", "includeBuild(\"${pluginCopy.path}\")") }

    @Test
    fun `a workspace of a library and two apps runs each app, skips the library, tests all and gives every project its IDE model (P-169)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "ws", "--workspace", "--local-rt", repo.resolve("rt").path)
        val ws = top.resolve("ws")
        scaffold(ws, "add", "lib", "core")
        scaffold(ws, "add", "app", "app-a", "--uses", "core")
        scaffold(ws, "add", "app", "app-b", "--uses", "core")
        usePluginCopy(ws)
        // the app's test imports go.strings: so does its program (`gokt stubs` binds the imports of the sources, not of the tests)
        ws.resolve("app-a/src/main/kotlin/Main.kt").writeText("import core.greeting\nimport go.strings.toUpper\n\nfun main() {\n    println(toUpper(greeting(\"app-a\")))\n}\n")

        val r = runner(ws, ":app-a:goktRun", ":app-b:goktRun", "goktTest").build()
        assertTrue(r.output.contains("HELLO, APP-A\n") && r.output.contains("HELLO, GOKOTLIN\n"), r.output)
        for (task in listOf(":app-a:goktRun", ":app-b:goktRun", ":core:goktTest", ":app-a:goktTest", ":app-b:goktTest")) assertEquals(TaskOutcome.SUCCESS, r.task(task)?.outcome, task)

        // goktRun by name runs the programs one after the other and skips the library; the second run reuses the configuration cache
        repeat(2) { i ->
            val all = runner(ws, "goktRun", "--console=plain").build()
            assertEquals(TaskOutcome.SKIPPED, all.task(":core:goktRun")?.outcome, all.output)
            assertTrue(all.output.contains(":core:goktRun skipped: this project is a library"), all.output)
            assertTrue(all.output.contains("HELLO, APP-A\n") && all.output.contains("HELLO, GOKOTLIN\n"), all.output)
            if (i == 1) assertTrue(all.output.contains("Reusing configuration cache."), all.output)
        }
        // in an app's directory only that app runs
        val one = runner(ws.resolve("app-b"), "goktRun", "-q").build()
        assertFalse(one.output.contains("HELLO, APP-A"), one.output)

        // the IDE model of each project: go imports, the stdlib and the library's sources resolve
        val probe = runner(ws, "-PideProbe", "--continue", ":app-a:compileKotlin", ":app-b:compileKotlin", ":core:compileKotlin").buildAndFail()
        assertEquals(emptyList<String>(), probe.output.lines().filter { it.startsWith("e: file:") }, probe.output)
    }

    @Test
    fun `a project added to a single project leaves the root as it was, and both run and test (P-170)`(@TempDir dir: Path) {
        toolchainPresent()
        val top = dir.toFile()
        scaffold(top, "init", "app0", "--module", "example.com/app0", "--local-rt", repo.resolve("rt").path)
        val root = top.resolve("app0")
        usePluginCopy(root)
        assertEquals(TaskOutcome.SUCCESS, outcome(runner(root, "goktBuild").build()))
        val gen = genFiles(root)

        scaffold(root, "add", "lib", "core")
        scaffold(root, "add", "app", "app1", "--uses", "core")
        // in the root, goktRun is the root program's only, and its build has nothing to do: the new projects are no input of the root
        val run = runner(root, "goktRun", "--console=plain").build()
        assertTrue(run.output.contains("gokt: gen/ is up to date"), run.output)
        assertEquals(TaskOutcome.SKIPPED, run.task(":app1:goktRun")?.outcome, run.output)
        assertTrue(run.output.contains(":app1:goktRun skipped: Gradle runs in the gokotlin program"), run.output)
        assertEquals(1, Regex("HELLO, GOKOTLIN\n").findAll(run.output).count(), run.output)
        assertEquals(gen, genFiles(root))

        val app1 = runner(root, ":app1:goktRun", "goktTest").build()
        assertTrue(app1.output.contains("HELLO, GOKOTLIN"), app1.output)
        for (task in listOf(":goktTest", ":core:goktTest", ":app1:goktTest")) assertEquals(TaskOutcome.SUCCESS, app1.task(task)?.outcome, task)

        // the root uses the library too (gokt add dep . core): its IDE model and its program see it
        scaffold(root, "add", "dep", ".", "core")
        root.resolve("src/main/kotlin/Main.kt").writeText("import core.greeting\nimport go.strings.toUpper\n\nfun main() {\n    println(toUpper(greeting(\"app0\")))\n}\n")
        assertTrue(runner(root, "goktRun", "-q").build().output.contains("HELLO, APP0\n"))
        val probe = runner(root, "-PideProbe", "--continue", ":compileKotlin", ":app1:compileKotlin", ":core:compileKotlin").buildAndFail()
        assertEquals(emptyList<String>(), probe.output.lines().filter { it.startsWith("e: file:") }, probe.output)
    }

    @Test
    fun `a hand-written build with a version catalog gets a library that its root program uses (P-170)`(@TempDir dir: Path) {
        toolchainPresent()
        val root = dir.resolve("shop").toFile().also { it.mkdirs() }
        val settings = "// the shop, written by hand\nrootProject.name = \"shop\"\n\npluginManagement {\n    includeBuild(\"${pluginCopy.path}\")\n    repositories { gradlePluginPortal(); mavenCentral() }\n}\n"
        root.resolve("settings.gradle.kts").writeText(settings)
        root.resolve("gradle").mkdirs()
        root.resolve("gradle/libs.versions.toml").writeText("[plugins]\ngokotlin = { id = \"io.github.caspianvahagn.gokotlin\" }\n")
        val build = "plugins {\n    alias(libs.plugins.gokotlin)\n}\n\nrepositories { mavenCentral() }\n\ngokotlin {\n    goktHome = file(\"${goktHome.path}\")\n    bindDir = file(\"${repo.resolve("bind").path}\")\n}\n\n// a task of the user's own\ntasks.register(\"hello\") { doLast { println(\"hi\") } }\n"
        root.resolve("build.gradle.kts").writeText(build)
        root.resolve("go.mod").writeText("module example.com/shop\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt").path}\n")
        root.resolve("gokt.yaml").writeText("# the shop\nsource: src/main/kotlin # sources\n")
        root.resolve("src/main/kotlin").mkdirs()
        root.resolve("src/main/kotlin/Main.kt").writeText("import core.greeting\n\nfun main() {\n    println(greeting(\"shop\"))\n}\n")

        scaffold(root, "add", "lib", "core")
        scaffold(root, "add", "dep", ".", "core")
        assertEquals(build, root.resolve("build.gradle.kts").readText())
        assertTrue(root.resolve("settings.gradle.kts").readText().startsWith(settings))
        assertEquals("# the shop\nsource: src/main/kotlin # sources\n\ndependencies:\n  - path: ./core\n", root.resolve("gokt.yaml").readText())
        val r = runner(root, "goktRun", ":core:goktTest", "hello", "-q").build()
        assertTrue(r.output.contains("hello, shop\n") && r.output.contains("hi\n"), r.output)
    }
}
