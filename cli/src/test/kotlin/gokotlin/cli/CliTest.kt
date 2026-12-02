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

class CliTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")
    private fun fixture(name: String) = repo.resolve("tests/cli/$name")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    @Test
    fun `run prints the program output, from a subdirectory, and the second run hits the bind cache`() {
        val hello = fixture("hello")
        hello.resolve("gen").toFile().deleteRecursively()
        hello.resolve("build").toFile().deleteRecursively()

        val log1 = Captured()
        val first = Gokt.build(hello.resolve("src/main/kotlin/hello"), log1.stream, bindDir) // found go.mod upwards
        assertEquals(0, first.exitCode, log1.toString())
        assertTrue(log1.toString().contains("bind cache miss strings"), log1.toString())
        val out = ByteArrayOutputStream()
        assertEquals(0, Gokt.run(first.layout!!, emptyList(), stdout = out))
        assertEquals("HELLO GOKT\nababab\n", out.toString())

        val log2 = Captured()
        assertEquals(0, Gokt.build(hello, log2.stream, bindDir).exitCode, log2.toString())
        assertTrue(log2.toString().contains("bind cache hit strings"), log2.toString())
        assertTrue(Files.isRegularFile(hello.resolve("gen/cmd/hello/Main.go")))
        // gofmt -l gen prints nothing
        val gofmt = ProcessBuilder("gofmt", "-l", "gen").directory(hello.toFile()).redirectErrorStream(true).start()
        assertEquals("", gofmt.inputStream.readBytes().toString(Charsets.UTF_8))
    }

    @Test
    fun `a project with several Kotlin packages is several Go packages that run together (S8-02)`() {
        val dir = fixture("multi_package")
        dir.resolve("gen").toFile().deleteRecursively()
        val log = Captured()
        val built = Gokt.build(dir, log.stream, bindDir)
        assertEquals(0, built.exitCode, log.toString())
        val out = ByteArrayOutputStream()
        assertEquals(0, Gokt.run(built.layout!!, emptyList(), stdout = out))
        assertEquals(
            "main says hi to gokt\nutil says hello to util\nHELLO!\n3\n42\n2\n4\ncircle r=2.0 area=12.0\nsquare side=3.0 area=9.0\n21.0\nGREEN #00f\nlocal\n",
            out.toString(),
        )
        // one directory per Kotlin package, the program is gen/cmd/<name>; the Go package is named after the last segment
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/app/Main.go")))
        val util = Files.readString(dir.resolve("gen/app/util/Util.go"))
        assertTrue(util.contains("package util"), util)
        assertTrue(util.contains("func Secret("), "internal is exported when there are several packages:\n$util")
        val main = Files.readString(dir.resolve("gen/cmd/app/Main.go"))
        assertTrue(main.contains("\"example.com/multi/gen/app/util\"") && main.contains("util.Greet("), main)
        for (cmd in listOf(listOf("gofmt", "-l", "gen"), listOf("go", "vet", "./gen/..."))) {
            val p = ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).also { it.environment()["GOWORK"] = "off"; it.environment()["GOFLAGS"] = "-mod=mod" }.start()
            assertEquals("", p.inputStream.readBytes().toString(Charsets.UTF_8), cmd.toString())
        }
        // the output does not depend on the run: building again gives the same bytes
        fun snapshot() = Files.walk(dir.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.sorted().map { it.toString() + "\n" + Files.readString(it) }.toList() }
        val first = snapshot()
        assertEquals(0, Gokt.build(dir, log.stream, bindDir).exitCode)
        assertEquals(first, snapshot())
    }

    @Test
    fun `fun main in two packages is an error that lists both files, and packages that use each other are reported (S8-02)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/two\n\ngo 1.27\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("A.kt"), "package a\n\nfun main() { println(1) }\n")
        Files.writeString(src.resolve("B.kt"), "package b\n\nfun main() { println(2) }\n")
        val log = Captured()
        assertEquals(1, Gokt.build(dir, log.stream, bindDir).exitCode)
        assertTrue(log.toString().contains("several files declare fun main") && log.toString().contains("A.kt") && log.toString().contains("B.kt"), log.toString())

        Files.delete(src.resolve("B.kt"))
        Files.writeString(src.resolve("A.kt"), "package a\n\nimport b.fromB\n\nfun fromA(): Int = 1\n\nfun main() { println(fromB()) }\n")
        Files.writeString(src.resolve("C.kt"), "package b\n\nimport c.fromC\n\nfun fromB(): Int = fromC()\n")
        Files.writeString(src.resolve("D.kt"), "package c\n\nimport a.fromA\n\nfun fromC(): Int = fromA()\n")
        val log2 = Captured()
        assertEquals(1, Gokt.build(dir, log2.stream, bindDir).exitCode)
        assertTrue(log2.toString().contains("the program's `main` package") || log2.toString().contains("depend on each other"), log2.toString())
        assertFalse(Files.exists(dir.resolve("gen")))
    }

    @Test
    fun `extending an open class of another package is a diagnostic, not wrong Go (S8-02)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/open\n\ngo 1.27\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Base.kt"), "package lib\n\nopen class Base { open fun hi(): String = \"base\" }\n")
        Files.writeString(src.resolve("Main.kt"), "package app\n\nimport lib.Base\n\nclass Sub : Base() { override fun hi(): String = \"sub\" }\n\nfun main() { println(Sub().hi()) }\n")
        val log = Captured()
        assertEquals(1, Gokt.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertTrue(log.toString().contains("Main.kt:5:1: error: unsupported: Sub extends or implements Base of another Kotlin package"), log.toString())
    }

    @Test
    fun `testing for an object of another package is a diagnostic, not wrong Go (Q180)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/obj\n\ngo 1.27\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Model.kt"), "package model\n\nsealed interface R\n\nclass Ok(val n: Int) : R\n\nobject None : R\n")
        Files.writeString(src.resolve("Main.kt"), "package app\n\nimport model.*\n\nfun show(r: R): String = when (r) {\n    is Ok -> \"ok\"\n    is None -> \"none\"\n}\n\nfun main() { println(show(None)) }\n")
        val log = Captured()
        assertEquals(1, Gokt.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertTrue(log.toString().contains("object None of another Kotlin package"), log.toString())
    }

    @Test
    fun `a compile error prints the diagnostics, exits 1 and leaves no generated code`() {
        val broken = fixture("broken")
        val log = Captured()
        val r = Gokt.build(broken, log.stream, bindDir)
        assertEquals(1, r.exitCode)
        assertTrue(log.toString().contains("src/main/kotlin/Main.kt:2:16: error"), log.toString())
        assertFalse(Files.exists(broken.resolve("gen")))
    }

    @Test
    fun `a directory without go_mod is a clear error`(@TempDir dir: Path) {
        val log = Captured()
        val r = Gokt.build(dir, log.stream, bindDir)
        assertEquals(1, r.exitCode)
        assertTrue(log.toString().contains("no go.mod found"), log.toString())
    }

    @Test
    fun `two files with fun main are listed`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/two\n\ngo 1.27\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("A.kt"), "fun main() { println(1) }\n")
        Files.writeString(src.resolve("B.kt"), "fun main() { println(2) }\n")
        val log = Captured()
        assertEquals(1, Gokt.build(dir, log.stream, bindDir).exitCode)
        assertTrue(log.toString().contains("A.kt") && log.toString().contains("B.kt"), log.toString())
    }

    @Test
    fun `stubs writes the binding stubs of a project without compiling it (S8-03)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/ide\n\ngo 1.27\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "import go.strings.*\n\nfun main() { println(Builder().len()) }\n")
        val log = Captured()
        val root = Gokt.stubs(dir, log.stream, bindDir)
        assertEquals(dir.toRealPath().resolve("build/gokt/bindings"), root?.toRealPath(), log.toString())
        val stub = Files.readString(root!!.resolve("go/strings.kt"))
        assertTrue(stub.contains("package go.strings"), stub)
        assertTrue(stub.contains("@file:Suppress(\"WRONG_MODIFIER_TARGET\""), stub) // analysable as Kotlin/JVM by the IDE
        assertFalse(Files.exists(dir.resolve("gen")), "stubs must not compile")
    }

    @Test
    fun `stubs of loose sources use the offline module below the work directory (S8-03)`(@TempDir dir: Path) {
        val srcs = Files.createDirectories(dir.resolve("cases"))
        Files.writeString(srcs.resolve("a.kt"), "import go.strings.*\n\nfun main() { println(Builder().len()) }\n")
        val log = Captured()
        val root = Gokt.stubs(listOf(srcs), dir.resolve("work"), log.stream, bindDir)
        assertEquals(dir.resolve("work/bindings"), root, log.toString())
        assertTrue(Files.isRegularFile(root!!.resolve("go/strings.kt")))
    }
}
