package gokotlin.driver

import gokotlin.goast.ToolEnv
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-229: the `go.*` names of the sources are resolved to Go packages with one batched `go list` for all candidates and one `go list -e <module>/...` per module, not one
 * `go list` per candidate and name. The result is the one of the sequential resolution before P-229 ([reference], kept here as the oracle), with the real `go` (offline:
 * local replaces, `GOPROXY=off`).
 */
class GoNameResolutionTest {
    private fun write(file: Path, text: String): Path { Files.createDirectories(file.parent); Files.writeString(file, text); return file }

    private val baseEnv = System.getenv().filterKeys { it != "GOFLAGS" && it != "GOWORK" } + mapOf("GOPROXY" to "off")

    /**
     * `example.com/dep` (replaced by `../dep`): packages at several depths, a directory whose name Kotlin cannot spell (`foo-bar`), a package with an error of its own, one
     * that imports a missing package, one whose files are all behind a build tag, a directory without Go files above a package, a directory with tests only, and a nested
     * module `example.com/dep/nested` that is required too. The consumer `example.com/a` has a package of its own.
     */
    private fun fixture(tmp: Path): Path {
        write(tmp.resolve("dep/go.mod"), "module example.com/dep\n\ngo 1.26\n")
        write(tmp.resolve("dep/dep.go"), "package dep\n\nfunc Fn() {}\n")
        write(tmp.resolve("dep/x/x.go"), "package x\n\nfunc F() int { return 1 }\n")
        write(tmp.resolve("dep/deep/a/a.go"), "package a\n\ntype T int\n")
        write(tmp.resolve("dep/deep/a/b/b.go"), "package b\n\ntype T int\n")
        write(tmp.resolve("dep/empty/c/c.go"), "package c\n\ntype T int\n")
        write(tmp.resolve("dep/foo-bar/fb.go"), "package foobar\n\nfunc G() {}\n")
        write(tmp.resolve("dep/syntax/s.go"), "package syntax\n\nfunc {\n")
        write(tmp.resolve("dep/broken/br.go"), "package broken\n\nimport \"example.com/dep/missing\"\n\nvar V = missing.X\n")
        write(tmp.resolve("dep/tagged/t.go"), "//go:build foo\n\npackage tagged\n\nfunc T() {}\n")
        write(tmp.resolve("dep/testsonly/t_test.go"), "package testsonly\n")
        write(tmp.resolve("dep/cycle1/c.go"), "package cycle1\n\nimport _ \"example.com/dep/cycle2\"\n")
        write(tmp.resolve("dep/cycle2/c.go"), "package cycle2\n\nimport _ \"example.com/dep/cycle1\"\n")
        write(tmp.resolve("dep/usescycle/u.go"), "package usescycle\n\nimport _ \"example.com/dep/cycle2\"\n")
        write(tmp.resolve("dep/nested/go.mod"), "module example.com/dep/nested\n\ngo 1.26\n")
        write(tmp.resolve("dep/nested/n.go"), "package nested\n\nfunc N() {}\n")
        write(tmp.resolve("dep/nested/inner/i.go"), "package inner\n\nfunc I() {}\n")
        val a = tmp.resolve("a")
        write(
            a.resolve("go.mod"),
            "module example.com/a\n\ngo 1.26\n\nrequire (\n\texample.com/dep v0.0.0\n\texample.com/dep/nested v0.0.0\n)\n\n" +
                "replace example.com/dep => ../dep\n\nreplace example.com/dep/nested => ../dep/nested\n",
        )
        write(a.resolve("own/own.go"), "package own\n\nvar V = 1\n")
        return a
    }

    /** The names of the fixture: every outcome of the resolution, a duplicate, a standard package. */
    private val names = listOf(
        "example.com.dep.x.F", "example.com.dep.deep.a.b.T", "example.com.dep.deep.a.T", "example.com.dep.deep.T", "example.com.dep.empty.c.T", "example.com.dep.empty.T",
        "example.com.dep.foo_bar.G", "example.com.dep.foo_bar", "example.com.dep.syntax.F", "example.com.dep.broken.V", "example.com.dep.tagged.T",
        "example.com.dep.testsonly.T", "example.com.dep.cycle1.X", "example.com.dep.Fn", "example.com.dep", "example.com.dep.nested.N", "example.com.dep.nested.inner.I",
        "example.com.dep.nested.missing.M", "example.com.a.own.V", "example.com.other.Z", "example.com.dep.x.F", "strings.Builder", "net.http.Request",
    )

    private fun source(names: List<String>) = names.joinToString("") { "import go.$it\n" } + "\nfun main() {}\n"

    /** A `go` on PATH that logs its arguments to [log] and runs the real one. */
    private fun loggingEnv(tmp: Path, log: Path, env: Map<String, String>): Map<String, String> {
        val real = ToolEnv.resolve("go", System.getenv())
        assumeTrue(real.contains('/') && !System.getProperty("os.name").startsWith("Windows"), "a shell wrapper around go")
        val bin = Files.createDirectories(tmp.resolve("bin"))
        val wrapper = write(bin.resolve("go"), "#!/bin/sh\nprintf '%s\\n' \"\$*\" >> '$log'\nexec '$real' \"\$@\"\n")
        wrapper.toFile().setExecutable(true)
        return env + mapOf("PATH" to bin.toString() + java.io.File.pathSeparator + env["PATH"].orEmpty())
    }

    private fun bindings(module: Path, env: Map<String, String> = baseEnv, tags: List<String> = emptyList()) =
        GoBindings(Path.of("unused"), module.resolve("build/gokt"), module, env = env, tags = tags)

    @Test
    fun `the names resolve as the sequential resolution did, with one probe and one listing per module`(@TempDir tmp: Path) {
        val a = fixture(tmp)
        val goMod = Files.readString(a.resolve("go.mod"))
        val expected = reference(a, names, emptyList())
        val log = tmp.resolve("go.log")
        val got = bindings(a, loggingEnv(tmp, log, baseEnv)).importedPackages(source(names))
        assertEquals(expected, got)
        assertEquals(
            listOf(
                "example.com/dep/x", "example.com/dep/deep/a/b", "example.com/dep/deep/a", "example.com/dep", "example.com/dep/empty/c", "example.com/dep",
                "example.com/dep/foo-bar", "example.com/dep/foo-bar", "example.com/dep/syntax", "example.com/dep/broken", "example.com/dep",
                "example.com/dep/testsonly", "example.com/dep/cycle1", "example.com/dep", "example.com/dep", "example.com/dep/nested", "example.com/dep/nested/inner",
                "example.com/dep/nested", "example.com/dep/x", "strings", "net/http",
            ),
            got,
            "pinned: the erroneous packages are found by the listing (-e), a type or function name is not a package",
        )
        val lists = Files.readAllLines(log).filter { it.startsWith("list") && !it.startsWith("list -m") && it != "list std" }
        assertEquals(1, lists.count { it.startsWith("list -e -f") }, lists.joinToString("\n"))
        assertEquals(
            listOf("list example.com/dep/broken", "list -e example.com/dep/...", "list -e example.com/dep/nested/..."),
            lists.filter { !it.startsWith("list -e -f") },
            "one listing per module whose names need it; a package with errors below it is asked on its own",
        )
        assertEquals(goMod, Files.readString(a.resolve("go.mod")))
    }

    @Test
    fun `with tags the tagged package is one`(@TempDir tmp: Path) {
        val a = fixture(tmp)
        val tagged = listOf("example.com.dep.tagged.T", "example.com.dep.x.F", "example.com.dep.Fn")
        val got = bindings(a, tags = listOf("foo")).importedPackages(source(tagged))
        assertEquals(reference(a, tagged, listOf("foo")), got)
        assertEquals(listOf("example.com/dep/tagged", "example.com/dep/x", "example.com/dep"), got)
    }

    @Test
    fun `a request resolves the names of all its sources with one probe, a second request asks only for new names`(@TempDir tmp: Path) {
        val a = fixture(tmp)
        val log = tmp.resolve("go.log")
        val b = bindings(a, loggingEnv(tmp, log, baseEnv))
        val one = write(tmp.resolve("src/one.kt"), source(listOf("example.com.dep.x.F", "example.com.dep.deep.a.T")))
        val two = write(tmp.resolve("src/two.kt"), "fun f() = go.example.com.dep.deep.a.b.T(1)\n")
        val three = write(tmp.resolve("src/three.kt"), source(listOf("example.com.dep.Fn", "example.com.dep.x.F")))
        assertEquals(listOf("example.com/dep/deep/a", "example.com/dep/deep/a/b", "example.com/dep/x"), b.request(listOf(one, two)).packages)
        fun probes() = Files.readAllLines(log).count { it.startsWith("list -e -f") }
        assertEquals(1, probes())
        b.request(listOf(one, two))
        assertEquals(1, probes(), "resolved names are not asked again")
        assertEquals(listOf("example.com/dep", "example.com/dep/x"), b.request(listOf(three)).packages)
        assertEquals(2, probes())
    }

    @Test
    fun `the batched probe says what go list of each candidate alone says`(@TempDir tmp: Path) {
        val a = fixture(tmp)
        val candidates = listOf(
            "example.com/dep", "example.com/dep/x", "example.com/dep/x/F", "example.com/dep/deep", "example.com/dep/empty", "example.com/dep/foo-bar", "example.com/dep/foo_bar",
            "example.com/dep/syntax", "example.com/dep/broken", "example.com/dep/tagged", "example.com/dep/testsonly", "example.com/dep/cycle1", "example.com/dep/cycle2", "example.com/dep/usescycle", "example.com/dep/nested",
            "example.com/dep/nested/inner", "example.com/a/own", "example.com/other", "strings", "example.com/dep/x@v1.0.0", "example.com/dep/...", "all", "./own",
        )
        for (tags in listOf(emptyList(), listOf("foo"))) {
            val got = bindings(a, tags = tags).probe(a, candidates)
            val alone = candidates.associateWith { go(a, tags, it) == 0 }
            assertEquals(alone, got, "tags $tags")
        }
    }

    @Test
    fun `a plain import path is one argument that go list takes as a path`() {
        for (p in listOf("example.com/dep", "github.com/gin-gonic/gin", "gopkg.in/yaml.v3", "a/_b/c~d+e")) assertTrue(GoBindings.plainImportPath(p), p)
        for (p in listOf("all", "std", "cmd", "example.com/...", "example.com/x@v1", "./x", "../x", "/abs", "-x", "a//b", "a/.hidden", "a b", "")) assertFalse(GoBindings.plainImportPath(p), p)
    }

    /** The exit code of `go list` of one candidate, as the resolution before P-229 asked it. */
    private fun go(dir: Path, tags: List<String>, vararg args: String): Int = run(dir, listOf("go", "list") + tagArgs(tags) + args).first

    private fun tagArgs(tags: List<String>) = if (tags.isEmpty()) emptyList() else listOf("-tags=" + tags.joinToString(","))

    private fun run(dir: Path, cmd: List<String>): Pair<Int, String> {
        val pb = ToolEnv.apply(ProcessBuilder(cmd).directory(dir.toFile()), baseEnv)
        pb.environment().putAll(mapOf("GOWORK" to "off", "GOFLAGS" to "-mod=mod", "GOTOOLCHAIN" to "local"))
        pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val p = pb.start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        return p.waitFor() to out
    }

    /** The resolution before P-229 (GoBindings.resolveUncached / requiredModule of P-60), one `go list` per candidate and a listing per name: the oracle. */
    private fun reference(dir: Path, names: List<String>, tags: List<String>): List<String> {
        val std = run(dir, listOf("go", "list", "std")).second.lines().filter { it.isNotBlank() && !it.startsWith("vendor/") && "/internal" !in it && !it.startsWith("internal/") }.toSet()
        val modules = run(dir, listOf("go", "list", "-m", "-f", "{{if not .Main}}{{.Path}}{{end}}", "all")).second.lines().filter { it.isNotBlank() }
        fun dottedOf(path: String) = path.split('/').joinToString(".") { seg -> seg.split('.').joinToString(".") { gokotlin.driver.stubgen.NameMapper.sanitize(it) } }
        fun resolve(segments: List<String>): String? {
            for (n in segments.size downTo 1) segments.take(n).joinToString("/").let { if (it in std) return it }
            val dotted = segments.joinToString(".")
            val module = modules.filter { dotted == dottedOf(it) || dotted.startsWith(dottedOf(it) + ".") }.maxByOrNull { it.length } ?: return null
            val rest = dotted.removePrefix(dottedOf(module)).removePrefix(".")
            val parts = if (rest.isEmpty()) emptyList() else rest.split('.')
            for (n in parts.size downTo 1) {
                val candidate = (listOf(module) + parts.take(n)).joinToString("/")
                if (go(dir, tags, candidate) == 0) return candidate
            }
            if (parts.isNotEmpty()) {
                val packages = run(dir, listOf("go", "list", "-e") + tagArgs(tags) + "$module/...").second.lines().filter { it.isNotBlank() }
                for (n in parts.size downTo 1) {
                    val wanted = dottedOf(module) + "." + parts.take(n).joinToString(".")
                    packages.firstOrNull { dottedOf(it) == wanted }?.let { return it }
                }
            }
            return module
        }
        return names.mapNotNull { resolve(it.split('.')) }
    }
}
