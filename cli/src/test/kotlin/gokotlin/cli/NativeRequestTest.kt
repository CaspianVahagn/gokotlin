package gokotlin.cli

import gokotlin.driver.stubgen.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture

/**
 * P-252a: the native `gokt` resolves the project of a build (launcher/src/main/kotlin/Resolve.kt) and sends the JVM a compile request. Until P-252c moves the JVM's other
 * callers (Gradle plugin, `gokt-jvm`, e2e runner, these tests) to requests, the JVM keeps its own resolution for their command lines (`ProjectLayout.load`, `Dependencies.resolve`).
 * This test holds the two together: the request that the launcher's hidden `gokt build-request` prints names the same files, libraries and settings as the JVM's layout, for
 * every e2e app with and without the tests, a workspace with a `path:` dependency and genki's layout (a library at the root, its app `path: ..`).
 */
class NativeRequestTest {
    companion object {
        private val repo: Path = Path.of(System.getProperty("gokt.repoRoot"))
        private lateinit var gokt: Path

        @BeforeAll
        @JvmStatic
        fun buildLauncher(@TempDir bin: Path) {
            gokt = bin.resolve("gokt")
            val p = ProcessBuilder("go", "build", "-o", gokt.toString(), "./gokt").directory(repo.toFile()).redirectErrorStream(true).start()
            val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
            check(p.waitFor() == 0) { "go build ./gokt failed:\n$out" }
        }
    }

    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private val env: Map<String, String> = System.getenv().filterKeys { it !in setOf("GOKT_TAGS", "GOKT_BIND_TRANSITIVE", "GOKT_VERBOSE", "GOWORK") }

    /** The request the launcher would send for a build in [dir] with [flags]. */
    private fun request(dir: Path, flags: List<String>): Map<*, *> {
        val pb = ProcessBuilder(listOf(gokt.toString(), "--plain", "build-request") + flags).directory(dir.toFile())
        pb.environment().clear()
        pb.environment().putAll(env)
        val p = pb.start()
        val err = CompletableFuture.supplyAsync { p.errorStream.readAllBytes().toString(Charsets.UTF_8) }
        val out = p.inputStream.readAllBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), "gokt build-request in $dir: ${err.get()}")
        return Json.parse(out) as Map<*, *>
    }

    private fun strings(v: Any?): List<String> = (v as List<*>).map { it as String }

    /** What the JVM resolves for the same build, in the shape of the request. */
    private fun jvm(dir: Path, flags: List<String>): Map<String, Any?> {
        val tests = "--tests" in flags
        val layout = ProjectLayout.load(dir, tests, env)
        val libraryFiles = layout.librarySources
        return linkedMapOf(
            "root" to layout.root.toString(),
            "module" to layout.modulePath,
            "work" to layout.root.resolve("build/gokt").toString(),
            "gen" to layout.root.resolve("gen").toString(),
            "program" to layout.config.program,
            "sources" to layout.sources.filter { it !in libraryFiles && it !in layout.testSources }.map { it.toString() },
            "tests" to layout.testSources.map { it.toString() },
            "uncompiledTests" to layout.uncompiledTestFiles.map { it.toString() },
            "resources" to layout.root.resolve("src/main/resources").toString(),
            "libraries" to layout.libraries.map { l -> listOf(l.name, l.module, l.version, l.dir.toString(), l.sourceDir.toString(), l.sources.map { it.toString() }, l.resourcesDir.toString()) },
            "transitive" to Gokt.resolveBindTransitive(null, layout.config) { env[it] },
            "extra" to layout.config.bindExtra,
            "nonNull" to layout.bindNonNull,
            "tags" to Gokt.resolveTags(null, layout.config) { env[it] },
            "cache" to Gokt.bindCacheDir(layout.root).toString(),
        )
    }

    private fun native(dir: Path, flags: List<String>): Map<String, Any?> {
        val r = request(dir, flags)
        val bind = r["bind"] as Map<*, *>
        return linkedMapOf(
            "root" to r["root"], "module" to r["module"], "work" to r["work"], "gen" to r["gen"], "program" to r["program"],
            "sources" to strings(r["sources"]), "tests" to strings(r["tests"]), "uncompiledTests" to strings(r["uncompiledTests"]), "resources" to r["resources"],
            "libraries" to (r["libraries"] as List<*>).map { l ->
                val m = l as Map<*, *>
                listOf(m["name"], m["module"], m["version"], m["dir"], m["sourceDir"], strings(m["sources"]), m["resources"])
            },
            "transitive" to bind["transitive"], "extra" to strings(bind["extra"]), "nonNull" to strings(bind["nonNull"]), "tags" to strings(bind["tags"]), "cache" to bind["cache"],
        )
    }

    private fun assertSame(dir: Path, flags: List<String>, what: String) {
        val j = jvm(dir, flags)
        val n = native(dir, flags)
        for ((k, v) in j) assertEquals(v, n[k], "$what: $k")
    }

    @Test
    fun `the e2e apps resolve the same on both sides, with and without the tests`() {
        val apps = Files.list(repo.resolve("tests/e2e")).use { s -> s.filter { Files.isRegularFile(it.resolve("go.mod")) }.sorted().toList() }
        assertTrue(apps.size >= 20, "the e2e apps: $apps")
        for (app in apps) {
            val dir = app.toRealPath()
            assertSame(dir, emptyList(), app.fileName.toString())
            assertSame(dir, listOf("--tests"), "${app.fileName} --tests")
        }
    }

    @Test
    fun `a workspace with a path dependency and genki's layout resolve the same on both sides`(@TempDir tmpDir: Path) {
        val tmp = tmpDir.toRealPath()
        val ws = tmp.resolve("ws")
        write(ws.resolve("go.work"), "go 1.26\n\nuse (\n\t./lib\n\t./app\n)\n")
        write(ws.resolve("lib/go.mod"), "module example.com/lib\n\ngo 1.26\n\nrequire github.com/x/y v1.2.0 // indirect\n")
        write(ws.resolve("lib/gokt.yaml"), "bind:\n  nonNull: [os.Getenv, a.B]\n")
        write(ws.resolve("lib/src/main/kotlin/greet/Greet.kt"), "package greet\n\nfun hello(name: String): String = \"hello \" + name\n")
        write(ws.resolve("app/go.mod"), "module example.com/app\n\ngo 1.26\n")
        write(ws.resolve("app/gokt.yaml"), "dependencies:\n  - path: ../lib\nbind:\n  transitive: false\n  extra: [net/http]\n  nonNull: [a.B]\nbuild:\n  tags: [b, a]\nprogram: tool\n")
        write(ws.resolve("app/src/main/kotlin/app/Main.kt"), "package app\n\nfun main() {}\n")
        write(ws.resolve("app/src/test/kotlin/app/MainTest.kt"), "package app\n")
        write(ws.resolve("app/src/test/kotlin/app/notes.txt"), "not Kotlin\n")
        for (flags in listOf(emptyList(), listOf("--tests"))) {
            assertSame(ws.resolve("app"), flags, "app $flags")
            assertSame(ws.resolve("app/src/main/kotlin"), flags, "below the app $flags")
            assertSame(ws.resolve("lib"), flags, "lib $flags")
        }
        val root = tmp.resolve("rootlib")
        write(root.resolve("go.mod"), "module example.com/rootlib\n\ngo 1.26\n")
        write(root.resolve("src/main/kotlin/core/Core.kt"), "package core\n\nfun answer(): Int = 42\n")
        write(root.resolve("app/go.mod"), "module example.com/rootlib/app\n\ngo 1.26\n\nreplace example.com/rootlib => ..\n")
        write(root.resolve("app/gokt.yaml"), "dependencies:\n  - path: ..\nprogram: tool\n")
        write(root.resolve("app/src/main/kotlin/tool/Main.kt"), "package tool\n\nfun main() {\n    println(core.answer())\n}\n")
        assertSame(root.resolve("app"), emptyList(), "path: ..")
        assertSame(root, emptyList(), "the root library")
    }
}
