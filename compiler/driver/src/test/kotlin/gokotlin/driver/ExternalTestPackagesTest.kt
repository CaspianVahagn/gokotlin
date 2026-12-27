package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-453: test files in the external test package (`@file:GoExternalTest`): what they are written as, and the diagnostics for what Go does not give them. */
class ExternalTestPackagesTest {
    private val external = "@file:GoExternalTest\npackage a\n\nimport gokotlin.GoExternalTest\nimport kotlin.test.Test\n\n"

    private fun compile(dir: Path, sources: Map<String, String>): Pair<CompileResult, Path> {
        val files = sources.map { (name, text) -> Files.writeString(Files.createDirectories(dir.resolve("src")).resolve(name), text) }
        val gen = dir.resolve("gen")
        val packages = { k: String ->
            if (k == "app") PackageTarget("m/gen/cmd/app", "main", gen.resolve("cmd/app")) else PackageTarget("m/gen/$k", Driver.goPackageName(k), gen.resolve(k))
        }
        val tests = files.filter { it.fileName.toString().contains("Test") }.toSet()
        return Driver.compile(files, gen, dir, packages = packages, testSources = tests) to gen
    }

    private fun fails(dir: Path, sources: Map<String, String>, vararg expected: String) {
        val (r, _) = compile(dir, sources)
        assertEquals(1, r.exitCode, r.diagnostics.toString())
        for (e in expected) assertTrue(r.diagnostics.any { e in it }, "$e not in ${r.diagnostics}")
    }

    @Test
    fun `an external test file is package a_test next to the package and leaves the Go of the package alone`(@TempDir dir: Path) {
        val main = "A.kt" to "package a\n\nfun twice(n: Int): Int = n * 2\n\ninternal fun hidden(): Int = 1\n"
        val test = "ATest.kt" to external + "@Test\nfun doubles() {\n    check(twice(1) == 2)\n}\n"
        val (with, gen) = compile(dir.resolve("with"), mapOf(main, test))
        assertEquals(0, with.exitCode, with.diagnostics.toString())
        val (without, plain) = compile(dir.resolve("without"), mapOf(main))
        assertEquals(0, without.exitCode, without.diagnostics.toString())
        assertEquals(Files.readString(plain.resolve("a/A.go")), Files.readString(gen.resolve("a/A.go")))
        val go = Files.readString(gen.resolve("a/ATest_test.go"))
        assertTrue("package a_test\n" in go && "\"m/gen/a\"" in go && "a.Twice(1)" in go, go)
    }

    @Test
    fun `an external test starts a companion that it uses as a value (P-654)`(@TempDir dir: Path) {
        val main = "A.kt" to "package a\n\ninterface Named {\n    val name: String\n}\n\nclass L {\n    companion object : Named {\n        init { println(\"L\") }\n        override val name = \"l\"\n    }\n}\n\nfun nameOf(x: Named): String = x.name\n"
        val test = "ATest.kt" to external + "@Test\nfun names() {\n    check(nameOf(L) == \"l\")\n}\n"
        val (r, gen) = compile(dir, mapOf(main, test))
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        assertTrue("func StartLCompanion() {" in Files.readString(gen.resolve("a/A.go")))
        assertTrue("a.StartLCompanion()" in Files.readString(gen.resolve("a/ATest_test.go")))
    }

    @Test
    fun `an internal declaration of a one-package project is not for the external test`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "A.kt" to "package a\n\ninternal fun hidden(): Int = 1\n\nclass Box {\n    internal val secret = 2\n}\n",
                "ATest.kt" to external + "@Test\nfun peeks() {\n    check(hidden() == Box().secret)\n}\n",
            ),
            "ATest.kt:9:11: error: 'hidden' is internal in package a: this file is in the external test package (@file:GoExternalTest)",
            "'secret' is internal in package a",
        )
    }

    @Test
    fun `an internal helper of the tests of the package is not for the external test`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "A.kt" to "package a\n\nfun one(): Int = 1\n",
                "HelperTest.kt" to "package a\n\ninternal fun helper(): Int = 1\n",
                "ATest.kt" to external + "@Test\nfun helps() {\n    check(one() == helper())\n}\n",
            ),
            "'helper' is internal in the tests of a, and this file is in the external test package",
        )
    }

    @Test
    fun `the tests of the package do not see the external test package`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "A.kt" to "package a\n\nfun one(): Int = 1\n",
                "HelperTest.kt" to external + "fun helper(): Int = one()\n",
                "ATest.kt" to "package a\n\nimport kotlin.test.Test\n\n@Test\nfun helps() {\n    check(helper() == 1)\n}\n",
            ),
            "'helper' is declared in the external tests of a",
        )
    }

    @Test
    fun `the annotation in a main source is an error`(@TempDir dir: Path) {
        fails(dir, mapOf("A.kt" to "@file:GoExternalTest\npackage a\n\nimport gokotlin.GoExternalTest\n\nfun one(): Int = 1\n"), "A.kt:1:1: error: @file:GoExternalTest is for the test files of a project (src/test/kotlin)")
    }

    @Test
    fun `an external test cannot use the main package`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "Main.kt" to "package app\n\nfun one(): Int = 1\n\nfun main() {\n    println(one())\n}\n",
                "MainTest.kt" to "@file:GoExternalTest\npackage app\n\nimport gokotlin.GoExternalTest\nimport kotlin.test.Test\n\n@Test\nfun ones() {\n    check(one() == 1)\n}\n",
            ),
            "MainTest.kt:1:1: error: @file:GoExternalTest is not allowed on a test of the program's `main` package, which Go cannot import",
        )
    }

    @Test
    fun `a test file of a package whose name ends in _test is a diagnostic`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf("ATest.kt" to "package a_test\n\nimport kotlin.test.Test\n\n@Test\nfun ones() {\n}\n"),
            "whose Go package name 'a_test' ends in _test",
        )
    }

    @Test
    fun `a default that Go does not export cannot be left out by the external test`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "A.kt" to "package a\n\nprivate fun secret(): Int = 42\n\ninternal fun hid(): Int = 2\n\nfun f(n: Int = secret()): Int = n\n\nfun g(n: Int = hid()): Int = n\n",
                "ATest.kt" to external + "@Test\nfun defaults() {\n    check(f() == g())\n}\n",
            ),
            "leaves out the argument 'n', whose default names a declaration that Go does not export to the external test package",
        )
    }

    @Test
    fun `a cycle that a test closes names the annotation`(@TempDir dir: Path) {
        fails(
            dir,
            mapOf(
                "A.kt" to "package a\n\nfun one(): Int = 1\n",
                "B.kt" to "package b\n\nfun two(): Int = a.one() * 2\n",
                "ATest.kt" to "package a\n\nimport kotlin.test.Test\n\n@Test\nfun twos() {\n    check(b.two() == 2)\n}\n",
            ),
            "a test file that closes the cycle can be in the external test package: @file:GoExternalTest",
        )
    }
}
