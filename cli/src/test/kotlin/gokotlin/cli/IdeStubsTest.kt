package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-435: the stubs of the modules that `go.mod` requires directly exist for the IDE without an import (`gokt bind`, and after a build), `gen/` and the compile are the same
 * bytes without them (`bind.ide: false`, `GOKT_IDE_STUBS=0`), and a module over the cap or an `// indirect` one is not stubbed. A local module through `replace`
 * (the pattern of `tests/e2e/go_value_structs`).
 */
class IdeStubsTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")

    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { s ->
            s.filter { Files.isRegularFile(it) && it.none { n -> n.toString() == "gen" || n.toString() == "build" } }.forEach { f ->
                val target = to.resolve(from.relativize(f).toString())
                Files.createDirectories(target.parent)
                Files.copy(f, target)
            }
        }
    }

    private fun goFile(dir: Path, name: String, pkg: String) {
        Files.createDirectories(dir.resolve(name).parent)
        Files.writeString(dir.resolve(name), "package $pkg\n\nfunc Hello() string { return \"hi\" }\n")
    }

    /** The `hello` project with `example.com/dep` (a root package, `sub`, `deep/x`, `internal/i`, `cmd/tool`) required directly and `example.com/ind` indirectly, both through `replace`. */
    private fun project(dir: Path, name: String, yaml: String? = null): Path {
        copyTree(repo.resolve("rt"), dir.resolve("rt"))
        val dep = dir.resolve("dep")
        Files.createDirectories(dep)
        Files.writeString(dep.resolve("go.mod"), "module example.com/dep\n\ngo 1.26\n")
        goFile(dep, "dep.go", "dep")
        goFile(dep, "sub/sub.go", "sub")
        goFile(dep, "deep/x/x.go", "x")
        goFile(dep, "internal/i/i.go", "i")
        Files.createDirectories(dep.resolve("cmd/tool"))
        Files.writeString(dep.resolve("cmd/tool/main.go"), "package main\n\nfunc main() {}\n")
        val ind = dir.resolve("ind")
        Files.createDirectories(ind)
        Files.writeString(ind.resolve("go.mod"), "module example.com/ind\n\ngo 1.26\n")
        goFile(ind, "ind.go", "ind")
        val project = dir.resolve(name)
        copyTree(repo.resolve("tests/cli/hello"), project)
        Files.writeString(
            project.resolve("go.mod"),
            "module example.com/hello\n\ngo 1.26\n\nrequire (\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.0.0\n\texample.com/dep v0.0.0\n\texample.com/ind v0.0.0 // indirect\n)\n\n" +
                "replace github.com/CaspianVahagn/gokotlin/rt => ../rt\n\nreplace example.com/dep => ../dep\n\nreplace example.com/ind => ../ind\n",
        )
        if (yaml != null) Files.writeString(project.resolve("gokt.yaml"), yaml)
        return project
    }

    private fun stubFiles(project: Path): List<String> {
        val go = project.resolve("build/gokt/bindings/go")
        if (!Files.isDirectory(go)) return emptyList()
        return Files.walk(go).use { s -> s.filter { Files.isRegularFile(it) }.map { go.relativize(it).toString().replace('\\', '/') }.sorted().toList() }
    }

    private fun genTree(project: Path): Map<String, String> =
        Files.walk(project.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.toList() }.associate { project.relativize(it).toString() to Files.readString(it) }

    private fun bind(project: Path, env: Map<String, String> = System.getenv()): String {
        val err = ByteArrayOutputStream()
        val out = TestBuild.stubs(project, PrintStream(err, true), bindDir, env)
        assertTrue(out != null, err.toString())
        return err.toString()
    }

    private fun build(project: Path, env: Map<String, String> = System.getenv()): TestBuild.Outcome {
        val log = ByteArrayOutputStream()
        return TestBuild.build(project, PrintStream(log, true), bindDir, env = env).also { assertEquals(0, it.exitCode, log.toString()) }
    }

    @Test
    fun `bind writes the stubs of a direct requirement without an import, a build keeps them and leaves gen unchanged, the opt-outs remove them`(@TempDir dir: Path) {
        val project = project(dir, "on")
        bind(project)
        val ide = listOf("example.com/dep.kt", "example.com/dep/sub.kt")
        val plain = stubFiles(project).filter { it.startsWith("example.com/") }
        assertEquals(ide, plain, "the root and first-level packages of dep; not deep/x, internal, cmd, nor the // indirect module")

        build(project)
        assertEquals(ide, stubFiles(project).filter { it.startsWith("example.com/") }, "a build leaves the IDE's stubs in place")
        assertTrue(build(project).skipped, "unchanged: a no-op build")

        // the same project with bind.ide: false and with GOKT_IDE_STUBS=0: the same gen/
        val off = project(dir.resolve("off").also { Files.createDirectories(it) }, "off", "bind:\n  ide: false\n")
        build(off)
        assertEquals(emptyList<String>(), stubFiles(off).filter { it.startsWith("example.com/") }, "bind.ide: false")
        val env = System.getenv() + ("GOKT_IDE_STUBS" to "0")
        val offEnv = project(dir.resolve("env").also { Files.createDirectories(it) }, "env")
        build(offEnv, env)
        assertEquals(emptyList<String>(), stubFiles(offEnv).filter { it.startsWith("example.com/") }, "GOKT_IDE_STUBS=0")
        val a = genTree(project).mapKeys { it.key }
        assertEquals(a, genTree(off), "gen/ is the same with and without the IDE's stubs")
        assertEquals(a, genTree(offEnv))
        assertEquals(readDigest(project), readDigest(offEnv), "the build digest is the same (GOKT_IDE_STUBS is no input of the build)")

        // turned off in an existing project: the next bind removes them
        bind(project, env)
        assertFalse(stubFiles(project).any { it.startsWith("example.com/") })
    }

    private fun readDigest(project: Path): String {
        val f = project.resolve("build/gokt/last-build")
        return if (Files.isRegularFile(f)) Files.readString(f).lines().first { it.isNotBlank() } else ""
    }
}
