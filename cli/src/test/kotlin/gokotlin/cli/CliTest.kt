package gokotlin.cli

import gokotlin.driver.ProjectConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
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
    /** The environment with `GOKT_VERBOSE=1`: the `bind cache hit|miss` lines are shown only then (P-87). */
    private val verbose: Map<String, String> = System.getenv() + ("GOKT_VERBOSE" to "1")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    @Test
    fun `run prints the program output, from a subdirectory, and the second run hits the bind cache`() {
        val hello = fixture("hello")
        hello.resolve("gen").toFile().deleteRecursively()
        hello.resolve("build").toFile().deleteRecursively()

        val log1 = Captured()
        val first = TestBuild.build(hello.resolve("src/main/kotlin/hello"), log1.stream, bindDir, env = verbose) // found go.mod upwards
        assertEquals(0, first.exitCode, log1.toString())
        assertTrue(log1.toString().contains("bind cache miss strings"), log1.toString())
        val out = ByteArrayOutputStream()
        assertEquals(0, TestBuild.run(hello, stdout = out))
        assertEquals("HELLO GOKT\nababab\n", out.toString())

        val log2 = Captured()
        assertEquals(0, TestBuild.build(hello, log2.stream, bindDir, noCache = true, env = verbose).exitCode, log2.toString()) // a build of unchanged inputs would be skipped (P-04)
        assertTrue(log2.toString().contains("bind cache hit strings"), log2.toString())
        assertTrue(Files.isRegularFile(hello.resolve("gen/cmd/hello/Main.go")))
        // gofmt -l gen prints nothing
        val gofmt = ProcessBuilder("gofmt", "-l", "gen").directory(hello.toFile()).redirectErrorStream(true).start()
        assertEquals("", gofmt.inputStream.readBytes().toString(Charsets.UTF_8))
    }

    @Test
    fun `the bind cache lines are for GOKT_VERBOSE only, and an unchanged build hits every package once (P-87)`() {
        val hello = fixture("hello")
        val quiet = Captured()
        assertEquals(0, TestBuild.build(hello, quiet.stream, bindDir, noCache = true).exitCode, quiet.toString())
        assertFalse(quiet.toString().contains("bind cache"), quiet.toString())

        // the first build of a project writes go.sum; the cache must not key on it, or the next build misses (P-87)
        repeat(2) {
            val log = Captured()
            assertEquals(0, TestBuild.build(hello, log.stream, bindDir, noCache = true, env = verbose).exitCode, log.toString())
            val lines = log.toString().lines().filter { it.startsWith("gokt: bind cache") }
            assertEquals(listOf("gokt: bind cache hit strings"), lines.sorted().filter { it.endsWith("strings") }, log.toString())
            assertTrue(lines.isNotEmpty() && lines.all { it.startsWith("gokt: bind cache hit ") }, log.toString())
            assertEquals(lines.size, lines.map { it.substringAfterLast(' ') }.distinct().size, "one line per package: $lines")
        }
    }

    @Test
    fun `--verbose is GOKT_VERBOSE=1, from before or after the command, and not after -- (P-132, Q423)`() {
        val (rest, env) = Cli.withVerbose(listOf("build", "--verbose", "--no-cache"), emptyMap())
        assertEquals(listOf("build", "--no-cache"), rest)
        assertEquals("1", env["GOKT_VERBOSE"])
        assertEquals(listOf("build"), Cli.withVerbose(listOf("--verbose", "build"), emptyMap()).first)
        val (program, quietEnv) = Cli.withVerbose(listOf("run", "--", "--verbose"), emptyMap())
        assertEquals(listOf("run", "--", "--verbose"), program, "an argument of the program stays")
        assertFalse("GOKT_VERBOSE" in quietEnv)

        val hello = fixture("hello")
        val log = Captured()
        val out = ByteArrayOutputStream()
        val code = Cli.execute(listOf("build", "--verbose", "--no-cache"), cwd = hello, out = java.io.PrintStream(out), err = log.stream, env = System.getenv() + ("GOKT_BIND_DIR" to bindDir.toString()))
        assertEquals(0, code, log.toString())
        assertTrue(log.toString().contains("gokt: bind cache "), log.toString())
        val help = ByteArrayOutputStream()
        assertEquals(0, Cli.execute(listOf("build", "--help"), out = java.io.PrintStream(help)))
        assertTrue(help.toString().contains("--verbose"), help.toString())
    }

    @Test
    fun `a project with several Kotlin packages is several Go packages that run together (S8-02)`() {
        val dir = fixture("multi_package")
        dir.resolve("gen").toFile().deleteRecursively()
        val log = Captured()
        val built = TestBuild.build(dir, log.stream, bindDir)
        assertEquals(0, built.exitCode, log.toString())
        val out = ByteArrayOutputStream()
        assertEquals(0, TestBuild.run(dir, stdout = out))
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
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir, noCache = true).exitCode)
        assertEquals(first, snapshot())
    }

    @Test
    fun `P-205 the program and the packages come from the parsed files, whatever their formatting`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/fmt\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        // the program: `suspend fun main` after a license comment that mentions another package and another main; a library file whose package follows a file annotation
        Files.writeString(src.resolve("A.kt"), "/*\npackage not.this\nfun main() {}\n*/\npackage app // the program\n\nimport tools.twice\n\nsuspend fun main() {\n    println(twice(21))\n}\n")
        Files.writeString(src.resolve("B.kt"), "@file:Suppress(\"unused\") package tools\n\nfun twice(n: Int) = n * 2\n\n// fun main() in a comment is no program\nval doc = \"\"\"\nfun main() {}\n\"\"\"\n")
        val layout = TestBuild.layout(dir)
        assertEquals(src.resolve("A.kt"), layout.mainFile)
        assertEquals(listOf("app", "tools"), layout.kotlinPackages)
    }

    @Test
    fun `P-206 a project whose only entry is an annotated suspend fun main after a license comment is a program for gokt build`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/susp\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "/*\n * Copyright 2026 The Authors. Licensed under the Apache License 2.0.\n */\npackage app\n\n@Suppress(\"RedundantSuspendModifier\")\nsuspend fun main() {\n    println(\"suspended\")\n}\n")
        val log = Captured()
        val built = TestBuild.build(dir, log.stream, bindDir)
        assertEquals(0, built.exitCode, log.toString())
        assertTrue(TestBuild.layout(dir).isProgram)
        val out = ByteArrayOutputStream()
        assertEquals(0, TestBuild.run(dir, stdout = out))
        assertEquals("suspended\n", out.toString())
    }

    @Test
    fun `P-206 the layout reads the facts of unchanged files from build-gokt, and a damaged cache is parsed again`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/facts\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "package app\n\nimport go.strings.toUpper\n\nfun main() { println(toUpper(\"x\")) }\n")
        Files.writeString(src.resolve("Util.kt"), "package app.util\n\nfun twice(n: Int) = n * 2\n")
        val first = TestBuild.layout(dir)
        assertEquals(src.resolve("Main.kt"), first.mainFile)
        val cache = dir.resolve("build/gokt/source-facts")
        val lines = Files.readAllLines(cache)
        assertEquals(4, lines.size, lines.toString()) // header, two files, end
        // the cache is what the layout reads: a hand-made entry that says Main.kt declares no main makes the project a library (no parse happened)
        val forged = lines.map { l -> if (l.contains("\tapp\t1")) l.replace("\tapp\t1", "\tapp\t0") else l }
        assertNotEquals(lines, forged)
        Files.write(cache, forged)
        assertEquals(null, TestBuild.layout(dir).mainFile)
        // a damaged cache (the count at the end does not match) is ignored: the files are parsed again and the cache rewritten
        Files.write(cache, forged.dropLast(1) + "end 7")
        assertEquals(src.resolve("Main.kt"), TestBuild.layout(dir).mainFile)
        assertEquals(lines, Files.readAllLines(cache))
        // an edited file is parsed again
        Files.writeString(src.resolve("Main.kt"), "package app\n\nfun notMain() {}\n")
        assertEquals(null, TestBuild.layout(dir).mainFile)
        assertEquals(listOf("app", "app.util"), TestBuild.layout(dir).kotlinPackages)
    }

    @Test
    fun `fun main in two packages is an error that lists both files, and packages that use each other are reported (S8-02)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/two\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("A.kt"), "package a\n\nfun main() { println(1) }\n")
        Files.writeString(src.resolve("B.kt"), "package b\n\nfun main() { println(2) }\n")
        val log = Captured()
        assertEquals(1, TestBuild.build(dir, log.stream, bindDir).exitCode)
        assertTrue(log.toString().contains("several files declare fun main") && log.toString().contains("A.kt") && log.toString().contains("B.kt"), log.toString())

        Files.delete(src.resolve("B.kt"))
        Files.writeString(src.resolve("A.kt"), "package a\n\nimport b.fromB\n\nfun fromA(): Int = 1\n\nfun main() { println(fromB()) }\n")
        Files.writeString(src.resolve("C.kt"), "package b\n\nimport c.fromC\n\nfun fromB(): Int = fromC()\n")
        Files.writeString(src.resolve("D.kt"), "package c\n\nimport a.fromA\n\nfun fromC(): Int = fromA()\n")
        val log2 = Captured()
        assertEquals(1, TestBuild.build(dir, log2.stream, bindDir).exitCode)
        assertTrue(log2.toString().contains("the program's `main` package") || log2.toString().contains("depend on each other"), log2.toString())
        assertFalse(Files.exists(dir.resolve("gen")))
    }

    @Test
    fun `extending an open class of another package builds, the base is exported and linked through SetBaseSelf (S8-02 limit lifted, P-41)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/open\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Base.kt"), "package lib\n\nopen class Base { open fun hi(): String = \"base\" }\n")
        Files.writeString(src.resolve("Main.kt"), "package app\n\nimport lib.Base\n\nclass Sub : Base() { override fun hi(): String = \"sub\" }\n\nfun main() { println(Sub().hi()) }\n")
        val log = Captured()
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir).exitCode, log.toString())
        val lib = Files.readString(dir.resolve("gen/lib/Base.go"))
        assertTrue(lib.contains("func InitBase(") && lib.contains("func SetBaseSelf("), lib)
        val main = Files.readString(dir.resolve("gen/cmd/app/Main.go"))
        assertTrue(main.contains("lib.SetBaseSelf(&s.BaseBase, s)") && main.contains("lib.InitBase(&s.BaseBase)"), main)
    }

    @Test
    fun `GoBlankImport of an unknown package is a diagnostic and a known one is an underscore import (ADR-0013)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/blank\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "@file:GoBlankImport(\"example.org/nope/driver\")\n\nimport gokotlin.GoBlankImport\n\nfun main() { println(\"x\") }\n")
        val log = Captured()
        assertEquals(1, TestBuild.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertTrue(log.toString().contains("src/main/kotlin/Main.kt:1:1: error: @GoBlankImport(\"example.org/nope/driver\")"), log.toString())
        assertFalse(Files.exists(dir.resolve("gen")))
        Files.writeString(src.resolve("Main.kt"), "@file:GoBlankImport(\"time/tzdata\")\n\nimport gokotlin.GoBlankImport\n\nfun main() { println(\"x\") }\n")
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertTrue(Files.readString(dir.resolve("gen/cmd/blank/Main.go")).contains("_ \"time/tzdata\""))
    }

    @Test
    fun `an object of another package can be tested in a when, its Go type is exported in a multi-package project (P-14)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/obj\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Model.kt"), "package model\n\nsealed interface R\n\nclass Ok(val n: Int) : R\n\nobject None : R\n\nobject Other : R\n")
        Files.writeString(src.resolve("Main.kt"), "package app\n\nimport model.*\n\nfun show(r: R): String = when (r) {\n    is Ok -> \"ok\"\n    is None -> \"none\"\n    Other -> \"other\"\n}\n\nfun main() { println(show(None) + show(Ok(1)) + show(Other)) }\n")
        val log = Captured()
        val outcome = TestBuild.build(dir, log.stream, bindDir)
        assertEquals(0, outcome.exitCode, log.toString())
        val model = Files.readString(dir.resolve("gen/model/Model.go"))
        assertTrue(model.contains("type NoneType struct"), model)
        assertTrue(Files.readString(dir.resolve("gen/cmd/app/Main.go")).contains("case *model.NoneType:"))
        val out = java.io.ByteArrayOutputStream()
        assertEquals(0, TestBuild.run(dir, err = log.stream, stdout = out), log.toString())
        assertEquals("noneokother\n", out.toString())
    }

    @Test
    fun `a compile error prints the diagnostics, exits 1 and leaves no generated code`() {
        val broken = fixture("broken")
        val log = Captured()
        val r = TestBuild.build(broken, log.stream, bindDir)
        assertEquals(1, r.exitCode)
        assertTrue(log.toString().contains("src/main/kotlin/Main.kt:2:16: error"), log.toString())
        assertFalse(Files.exists(broken.resolve("gen")))
    }

    @Test
    fun `a directory without go_mod is a clear error`(@TempDir dir: Path) {
        val log = Captured()
        val r = TestBuild.build(dir, log.stream, bindDir)
        assertEquals(1, r.exitCode)
        assertTrue(log.toString().contains("no go.mod found"), log.toString())
    }

    @Test
    fun `a gokt_yaml without go_mod stops the project search, the parent project is untouched, the root is named when it is not the cwd (P-178, GK-040)`(@TempDir dir: Path) {
        val parent = helloProject(dir)
        val app = parent.resolve("app")
        Files.createDirectories(app.resolve("src/main/kotlin"))
        Files.writeString(app.resolve("gokt.yaml"), "source: src/main/kotlin\n")
        Files.writeString(app.resolve("build.gradle.kts"), "plugins { id(\"io.github.caspianvahagn.gokotlin\") }\n")
        Files.writeString(app.resolve("src/main/kotlin/Main.kt"), "fun main() { println(\"app\") }\n")
        val expected = "gokt: app/gokt.yaml found but no go.mod in app/: a gokotlin project is a Go module, run go mod init <module> in $app (gokt init or gokt add app|lib writes a new project)"
        for (cwd in listOf(app, app.resolve("src/main/kotlin"))) {
            for (cmd in listOf("build", "run", "test", "bind", "stubs", "clean")) {
                val r = gokt(cwd, cmd)
                assertEquals(1, r.code, "$cmd: ${r.err}")
                assertEquals(expected, r.err.trimEnd(), cmd)
            }
        }
        assertFalse(Files.exists(parent.resolve("gen")), "the parent project is not built")
        assertFalse(Files.exists(parent.resolve("build")))

        val sub = gokt(parent.resolve("src/main/kotlin/hello"), "build")
        assertEquals(0, sub.code, sub.err)
        assertTrue(sub.err.lines().contains("gokt: project $parent"), sub.err)
        val here = gokt(parent, "build")
        assertFalse(here.err.contains("gokt: project"), here.err)
        val verbose = gokt(parent, "--verbose", "build")
        assertTrue(verbose.err.lines().contains("gokt: project $parent"), verbose.err)
        val clean = gokt(parent.resolve("src"), "clean")
        assertEquals(0, clean.code, clean.err)
        assertEquals("gokt: project $parent", clean.err.trimEnd())
    }

    @Test
    fun `two files with fun main are listed`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/two\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("A.kt"), "fun main() { println(1) }\n")
        Files.writeString(src.resolve("B.kt"), "fun main() { println(2) }\n")
        val log = Captured()
        assertEquals(1, TestBuild.build(dir, log.stream, bindDir).exitCode)
        assertTrue(log.toString().contains("A.kt") && log.toString().contains("B.kt"), log.toString())
    }

    @Test
    fun `stubs writes the binding stubs of a project without compiling it (S8-03)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/ide\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "import go.strings.*\n\nfun main() { println(Builder().len()) }\n")
        val log = Captured()
        val root = TestBuild.stubs(dir, log.stream, bindDir)
        assertEquals(dir.toRealPath().resolve("build/gokt/bindings"), root?.toRealPath(), log.toString())
        val stub = Files.readString(root!!.resolve("go/strings.kt"))
        assertTrue(stub.contains("package go.strings"), stub)
        assertTrue(stub.contains("@file:Suppress(\"WRONG_MODIFIER_TARGET\""), stub) // analysable as Kotlin/JVM by the IDE
        assertFalse(Files.exists(dir.resolve("gen")), "stubs must not compile")
    }

    @Test
    fun `stubs bind the go imports of the tests too and a build without tests leaves them (P-173)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/ide\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "fun main() {\n    println(\"hi\")\n}\n")
        val test = Files.createDirectories(dir.resolve("src/test/kotlin"))
        Files.writeString(test.resolve("MainTest.kt"), "import go.strings.toUpper\nimport kotlin.test.*\n\n@Test\nfun upper() {\n    assertEquals(\"A\", toUpper(\"a\"))\n}\n")
        val log = Captured()
        val root = TestBuild.stubs(dir, log.stream, bindDir)
        assertTrue(root != null && Files.isRegularFile(root.resolve("go/strings.kt")), "the test's import is bound: $log")
        assertFalse(Files.exists(dir.resolve("gen")), "stubs must not compile")

        // a build without tests compiles the sources alone, and the stubs dir keeps the test's package (written again when it was gone)
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertFalse(Files.readString(dir.resolve("gen/cmd/ide/Main.go")).contains("strings"))
        assertTrue(Files.isRegularFile(root!!.resolve("go/strings.kt")), "a build must not take the test's stubs away")
        dir.resolve("build/gokt/bindings").toFile().deleteRecursively()
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir, noCache = true).exitCode, log.toString())
        assertTrue(Files.isRegularFile(root.resolve("go/strings.kt")), "the build writes the test's stubs: $log")

        // gokt test binds them for its compile, as before
        dir.resolve("gen").toFile().deleteRecursively()
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir, tests = true).exitCode, log.toString())
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/ide/MainTest_test.go")), "gokt test compiles the test with its stub")
    }

    @Test
    fun `a Go package of the tests that cannot be bound fails neither the build nor the stubs of the sources (P-173)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/ide\n\ngo 1.26\n\nrequire example.com/broken v0.0.0\n\nreplace example.com/broken => ./broken\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        Files.createDirectories(dir.resolve("broken"))
        Files.writeString(dir.resolve("broken/go.mod"), "module example.com/broken\n\ngo 1.26\n")
        Files.writeString(dir.resolve("broken/b.go"), "package broken\n\nfunc F() int { return undefinedName }\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Main.kt"), "import go.strings.toUpper\n\nfun main() {\n    println(toUpper(\"hi\"))\n}\n")
        val test = Files.createDirectories(dir.resolve("src/test/kotlin"))
        Files.writeString(test.resolve("MainTest.kt"), "import go.example.com.broken.f\nimport kotlin.test.*\n\n@Test\nfun broken() {\n    assertEquals(1, f())\n}\n")
        val log = Captured()
        assertEquals(0, TestBuild.build(dir, log.stream, bindDir).exitCode, log.toString())
        assertTrue(Files.isRegularFile(dir.resolve("gen/cmd/ide/Main.go")))
        val stubsLog = Captured()
        val root = TestBuild.stubs(dir, stubsLog.stream, bindDir)
        assertTrue(root != null && Files.isRegularFile(root.resolve("go/strings.kt")), stubsLog.toString())
        assertFalse(Files.exists(root!!.resolve("go/example.com/broken.kt")))
        assertTrue(stubsLog.toString().contains("warning: the stubs cover the sources only") && stubsLog.toString().contains("undefinedName"), stubsLog.toString())
        // gokt test reports it
        val testLog = Captured()
        assertEquals(1, TestBuild.build(dir, testLog.stream, bindDir, tests = true).exitCode, testLog.toString())
        assertTrue(testLog.toString().contains("undefinedName"), testLog.toString())
    }

    @Test
    fun `stubs of loose sources use the offline module below the work directory (S8-03)`(@TempDir dir: Path) {
        val srcs = Files.createDirectories(dir.resolve("cases"))
        Files.writeString(srcs.resolve("a.kt"), "import go.strings.*\n\nfun main() { println(Builder().len()) }\n")
        val log = Captured()
        val (code, out, err) = TestBuild.gokt(dir, "bind", "--sources", srcs.toString(), "--work", dir.resolve("work").toString(), bindDir = bindDir)
        assertEquals(0, code, err)
        val root = Path.of(out.trim())
        assertEquals(dir.resolve("work/bindings"), root, log.toString() + err)
        assertTrue(Files.isRegularFile(root!!.resolve("go/strings.kt")))
    }

    // ---- P-04: the no-op skip ----

    /** A copy of the `hello` fixture and of `rt` (the go.mod `replace` target) below [dir], so that a test may edit both. */
    private fun helloProject(dir: Path): Path {
        copyTree(repo.resolve("rt"), dir.resolve("rt"))
        val project = dir.resolve("hello")
        copyTree(fixture("hello"), project)
        Files.writeString(project.resolve("go.mod"), Files.readString(project.resolve("go.mod")).replace("../../../rt", "../rt"))
        return project
    }

    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { s ->
            s.filter { Files.isRegularFile(it) && it.none { n -> n.toString() == "gen" || n.toString() == "build" } }.forEach { f ->
                val target = to.resolve(from.relativize(f).toString())
                Files.createDirectories(target.parent)
                Files.copy(f, target)
            }
        }
    }

    private fun genSnapshot(project: Path): List<String> =
        Files.walk(project.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.sorted().map { project.relativize(it).toString() + "\n" + Files.readString(it) }.toList() }

    @Test
    fun `a second build with unchanged inputs does nothing, and nothing but an input rebuilds (P-04)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val main = project.resolve("src/main/kotlin/hello/Main.kt")
        val gen = project.resolve("gen/cmd/hello/Main.go")
        fun build(): Pair<TestBuild.Outcome, String> { val log = Captured(); return TestBuild.build(project, log.stream, bindDir, env = verbose).also { assertEquals(0, it.exitCode, log.toString()) } to log.toString() }

        val (first, log1) = build()
        assertFalse(first.skipped, log1)
        val full = genSnapshot(project)
        val stamp = Files.getLastModifiedTime(gen)
        Thread.sleep(20)

        val (second, log2) = build()
        assertTrue(second.skipped, log2)
        assertTrue(log2.contains("up to date") && !log2.contains("bind cache"), log2)
        assertEquals(stamp, Files.getLastModifiedTime(gen), "a skipped build must not rewrite gen/")
        assertEquals(full, genSnapshot(project))

        // what is not an input: the mtime of a source, files that are not sources, the build directory
        Files.setLastModifiedTime(main, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000))
        Files.writeString(project.resolve("README.md"), "notes\n")
        Files.writeString(project.resolve("src/main/kotlin/hello/notes.txt"), "not Kotlin\n")
        assertTrue(build().first.skipped)

        // what is: each of these rebuilds once and gives a skip again afterwards
        val rtFile = project.resolve("../rt/go.mod")
        val edits = linkedMapOf<String, () -> Unit>(
            "a .kt file" to { Files.writeString(main, Files.readString(main) + "\n// edited\n") },
            "a new .kt file" to { Files.writeString(project.resolve("src/main/kotlin/hello/Extra.kt"), "package hello\n\nfun extra() = 1\n") },
            "go.mod" to { Files.writeString(project.resolve("go.mod"), Files.readString(project.resolve("go.mod")) + "\n// edited\n") },
            "go.sum" to { Files.writeString(project.resolve("go.sum"), "example.com/x v1.0.0 h1:abc\n") },
            "a replaced module" to { Files.writeString(project.resolve("../rt/zz_edited.go"), "package rt\n\nconst Edited = 1\n") },
            "a replaced module, an existing file" to { Files.writeString(rtFile, Files.readString(rtFile) + "\n// edited\n") },
        )
        for ((what, edit) in edits) {
            edit()
            val (rebuilt, log) = build()
            assertFalse(rebuilt.skipped, "$what must rebuild:\n$log")
            assertTrue(log.contains("bind cache"), "$what: the full pipeline ran:\n$log")
            assertTrue(build().first.skipped, "$what: the build after it is a skip")
        }
        Files.delete(project.resolve("src/main/kotlin/hello/Extra.kt"))
        assertFalse(build().first.skipped, "a deleted .kt file")
    }

    @Test
    fun `a missing or edited gen file, no-cache and the options that change the output rebuild, byte-identically (P-04, DoD 6)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        fun build(debug: Boolean = false, noCache: Boolean = false, transitive: Boolean = true): TestBuild.Outcome {
            val log = Captured()
            return TestBuild.build(project, log.stream, bindDir, debug = debug, noCache = noCache, bindTransitive = transitive).also { assertEquals(0, it.exitCode, log.toString()) }
        }
        build()
        val full = genSnapshot(project)
        val gen = project.resolve("gen/cmd/hello/Main.go")

        Files.writeString(gen, Files.readString(gen) + "// hand edit\n")
        assertFalse(build().skipped, "an edited generated file")
        assertEquals(full, genSnapshot(project), "the rebuild restores the generated output")

        Files.delete(gen)
        assertFalse(build().skipped, "a deleted generated file")
        assertEquals(full, genSnapshot(project))

        project.resolve("gen").toFile().deleteRecursively()
        assertFalse(build().skipped, "no gen/")
        assertEquals(full, genSnapshot(project))

        assertTrue(build().skipped)
        assertFalse(build(noCache = true).skipped, "--no-cache")
        assertEquals(full, genSnapshot(project), "skipped and full build give the same bytes")

        assertFalse(build(debug = true).skipped, "the debug paths are an input")
        assertTrue(Files.readString(gen).contains("//line " + project.toAbsolutePath()), "absolute //line paths")
        assertFalse(build(transitive = false).skipped, "bind.transitive is an input")
        assertTrue(build(transitive = false).skipped)
        assertFalse(build().skipped)
        assertEquals(full, genSnapshot(project))
    }

    @Test
    fun `the toolchain fingerprint follows the jars it runs from`(@TempDir dir: Path) {
        val jar = dir.resolve("a.jar")
        Files.writeString(jar, "one")
        val before = ProjectLayout.toolchainFingerprint(jar.toString())
        assertEquals(before, ProjectLayout.toolchainFingerprint(jar.toString()))
        Files.writeString(jar, "three")
        assertNotEquals(before, ProjectLayout.toolchainFingerprint(jar.toString()))
        assertTrue(before.startsWith(BuildInfo.version + " " + BuildInfo.kotlin), before)
    }

    @Test
    fun `a failed build forgets the last build, so that fixing the file builds again`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val main = project.resolve("src/main/kotlin/hello/Main.kt")
        val good = Files.readString(main)
        val log = Captured()
        assertEquals(0, TestBuild.build(project, log.stream, bindDir).exitCode, log.toString())
        val generated = tree(project.resolve("gen"))
        Files.writeString(main, good + "\nval bad: Int = \"x\"\n")
        assertEquals(1, TestBuild.build(project, log.stream, bindDir).exitCode)
        assertEquals(generated, tree(project.resolve("gen")), "a failed build leaves gen/ byte-identical (P-451, MQ-020)")
        Files.writeString(main, good)
        val again = TestBuild.build(project, log.stream, bindDir)
        assertEquals(0, again.exitCode, log.toString())
        assertFalse(again.skipped)
        assertTrue(Files.isRegularFile(project.resolve("gen/cmd/hello/Main.go")))
    }

    // ---- P-03: the command line ----

    private class Result(val code: Int, val out: String, val err: String)

    private fun gokt(cwd: Path, vararg args: String): Result {
        val out = Captured(); val err = Captured()
        val code = Cli.execute(args.toList(), cwd, out.stream, err.stream)
        return Result(code, out.toString(), err.toString())
    }

    @Test
    fun `--version prints the gokt version and the pinned Kotlin version, --help lists every command with its options and the exit codes (P-03)`(@TempDir dir: Path) {
        val v = gokt(dir, "--version")
        assertEquals(0, v.code)
        assertEquals("gokt ${BuildInfo.goVersion} (Kotlin ${BuildInfo.kotlin})\n", v.out)
        assertTrue(BuildInfo.goVersion.startsWith("v") && BuildInfo.kotlin.matches(Regex("""\d+\.\d+\.\d+""")), v.out)

        for (flag in listOf("--help", "-h", "help")) {
            val h = gokt(dir, flag)
            assertEquals(0, h.code, flag)
            for (c in CommandTable.commands) assertTrue(h.out.contains("gokt ${c.name}"), "${c.name} in:\n${h.out}")
            for ((code, _) in CommandTable.exitCodes) assertTrue(h.out.contains("  $code  "), h.out)
            assertEquals("", h.err)
        }
        // every command has its own help with every option of the table, also under the alias
        for (c in CommandTable.commands) for (name in listOf(c.name) + c.aliases) {
            val h = gokt(dir, name, "--help")
            assertEquals(0, h.code, name)
            assertTrue(h.out.startsWith("usage: gokt ${c.name}"), h.out)
            for (f in c.flags) assertTrue(h.out.contains(f.name), "${f.name} in help of $name:\n${h.out}")
            assertTrue(h.out.contains("exit code:"), h.out)
            assertEquals(0, gokt(dir, name, "-h").code)
        }
        assertTrue(CommandTable.find("stubs") === CommandTable.find("bind"))
        // a help request wins over a missing project
        assertEquals(0, gokt(dir, "build", "--help").code)
    }

    @Test
    fun `usage errors exit 2 with the usage for no command, an unknown command, an unknown option, a missing value, a stray argument (P-03)`(@TempDir dir: Path) {
        val none = gokt(dir)
        assertEquals(2, none.code)
        assertTrue(none.err.startsWith("usage: gokt <command>"), none.err)
        assertEquals("", none.out)

        val unknown = gokt(dir, "frobnicate")
        assertEquals(2, unknown.code)
        assertTrue(unknown.err.contains("unknown command 'frobnicate'") && unknown.err.contains("usage: gokt <command>"), unknown.err)

        for (args in listOf(
            listOf("build", "--nope"), listOf("run", "--debug"), listOf("clean", "--debug"), listOf("bind", "--all"), listOf("init", "--nope"),
            listOf("debug", "--listen"), listOf("debug", "--break"), listOf("bind", "--sources"), listOf("bind", "--sources", "x"),
            listOf("build", "stray"), listOf("build", "--debug=1"), listOf("clean", "--", "x"), listOf("build", "--bind-transitive=2"), listOf("build", "--bind-transitive"),
        )) {
            val r = gokt(dir, *args.toTypedArray())
            assertEquals(2, r.code, "$args: ${r.err}")
            assertTrue(r.err.contains("gokt"), r.err)
            assertEquals("", r.out, "$args")
        }
        val flag = gokt(dir, "build", "--nope")
        assertTrue(flag.err.contains("unknown option '--nope' for gokt build") && flag.err.contains("usage: gokt build"), flag.err)
    }

    @Test
    fun `build --export-check makes an exported overload an error, a normal build keeps the mangling (P-37, ADR-0030 3)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Over.kt"), "package hello\n\nfun show(n: Int): String = \"n\"\n\nfun show(s: String): String = \"s\"\n")
        val normal = gokt(project, "build")
        assertEquals(0, normal.code, normal.err)
        assertTrue(Files.readString(project.resolve("gen/cmd/hello/Over.go")).contains("func Show_Int("))
        val export = gokt(project, "build", "--export-check")
        assertEquals(1, export.code, export.err)
        assertTrue(export.err.contains("Over.kt:3:1: error: exported overload `show` has the Go names Show_Int, Show_String: name all but one with @GoName"), export.err)
        assertTrue(gokt(project, "build", "--help").out.contains("--export-check"))
        Files.writeString(project.resolve("src/main/kotlin/hello/Over.kt"), "package hello\n\nimport gokotlin.GoName\n\n@GoName(\"ShowInt\")\nfun show(n: Int): String = \"n\"\n\nfun show(s: String): String = \"s\"\n")
        val fixed = gokt(project, "build", "--export-check")
        assertEquals(0, fixed.code, fixed.err)
        assertTrue(Files.readString(project.resolve("gen/cmd/hello/Over.go")).let { "func ShowInt(" in it && "func Show(" in it })
    }

    @Test
    fun `gokt build type-checks the generated Go, so a compiler that emits invalid Go is an internal error with the Go position and a bug-report request, exit 1, and the next build checks again (P-426)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        fun build(vararg env: Pair<String, String>, args: List<String> = listOf("build")): Result {
            val out = Captured(); val err = Captured()
            val code = Cli.execute(args, project, out.stream, err.stream, env = System.getenv() + ("GOKT_BIND_DIR" to bindDir.toString()) + env)
            return Result(code, out.toString(), err.toString())
        }
        val broken = build("GOKT_TEST_INVALID_GO" to "1")
        assertEquals(1, broken.code, broken.err)
        assertTrue(broken.err.contains("internal error: the compiler generated Go that does not type-check"), broken.err)
        assertTrue(Regex("gen/cmd/hello/\\w+\\.go:\\d+:\\d+: cannot use \"not an int\"").containsMatchIn(broken.err), broken.err)
        assertTrue(broken.err.contains("(Kotlin: src/main/kotlin/hello/Main.kt:"), "the Kotlin origin of the directive, relative to the project: " + broken.err)
        assertTrue(broken.err.contains("Please report it"), broken.err)
        // the failure is not recorded as a build: the same inputs compile and check again (and are not "up to date")
        val again = build("GOKT_TEST_INVALID_GO" to "1")
        assertEquals(1, again.code, again.err)
        // the escape hatch
        val off = build("GOKT_TEST_INVALID_GO" to "1", "GOKT_TYPECHECK" to "0")
        assertEquals(0, off.code, off.err)
        // a compiler without the bug (the build with the check off was recorded, so --no-cache): the broken file is rewritten and the build is clean
        val fixed = build(args = listOf("build", "--no-cache"))
        assertEquals(0, fixed.code, fixed.err)
        assertTrue(!Files.readString(project.resolve("gen/cmd/hello/Main.go")).contains("gokt_test_invalid_go"))
    }

    @Test
    fun `a plain build of a library warns about exported overloads with mangled Go names, a program and non-exported overloads stay silent (P-300, GK-110)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val src = project.resolve("src/main/kotlin/hello")
        val over = src.resolve("Over.kt")
        val overloads = "package hello\n\nfun show(n: Int): String = \"n\"\n\nfun show(s: String): String = \"s\"\n"
        val warning = "Over.kt:3:1: warning: exported overload `show` has the Go names Show_Int, Show_String: name all but one with @GoName"
        // a program (the project has `fun main`): silent
        Files.writeString(over, overloads)
        val program = gokt(project, "build")
        assertEquals(0, program.code, program.err)
        assertFalse(program.err.contains("exported overload"), program.err)
        // a library (no `fun main`): a warning, the build goes on with the mangled names
        Files.writeString(src.resolve("Main.kt"), "package hello\n\nfun greet(): String = \"hi\"\n")
        val library = gokt(project, "build")
        assertEquals(0, library.code, library.err)
        assertTrue(library.err.contains(warning), library.err)
        assertTrue(Files.readString(project.resolve("gen/hello/Over.go")).contains("func Show_Int("))
        // @GoName on all but one: silent
        Files.writeString(over, "package hello\n\nimport gokotlin.GoName\n\n@GoName(\"ShowInt\")\nfun show(n: Int): String = \"n\"\n\nfun show(s: String): String = \"s\"\n")
        val named = gokt(project, "build")
        assertEquals(0, named.code, named.err)
        assertFalse(named.err.contains("exported overload"), named.err)
        // private and internal overloads are no Go API
        Files.writeString(over, "package hello\n\nprivate fun show(n: Int): String = \"n\"\n\nprivate fun show(s: String): String = \"s\"\n\ninternal fun both(n: Int): Int = n\n\ninternal fun both(s: String): String = s\n")
        val hidden = gokt(project, "build")
        assertEquals(0, hidden.code, hidden.err)
        assertFalse(hidden.err.contains("exported overload"), hidden.err)
    }

    @Test
    fun `build, run and bind of a project through the command line, exit 1 outside a project and for compile errors (P-03)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val sub = project.resolve("src/main/kotlin/hello")

        val outsideDir = Files.createDirectories(dir.resolve("outside"))
        for (cmd in listOf("build", "run", "bind", "stubs", "clean")) {
            val r = gokt(outsideDir, cmd)
            assertEquals(1, r.code, "$cmd: ${r.err}")
            assertTrue(r.err.contains("no go.mod found"), r.err)
        }
        assertEquals(0, gokt(dir, "init", "--help").code)

        val build = Captured().let { err -> Cli.execute(listOf("build"), sub, Captured().stream, err.stream).also { assertEquals(0, it, err.toString()) } }
        assertEquals(0, build)
        assertTrue(Files.isRegularFile(project.resolve("gen/cmd/hello/Main.go")))
        val again = gokt(project, "build")
        assertEquals(0, again.code)
        assertTrue(again.err.contains("up to date"), again.err)
        val forced = gokt(project, "build", "--no-cache", "--bind-transitive=0")
        assertEquals(0, forced.code, forced.err)
        assertFalse(forced.err.contains("bind cache"), "the bind cache lines are for GOKT_VERBOSE only: ${forced.err}")

        val program = ByteArrayOutputStream()
        assertEquals(0, Cli.execute(listOf("run", "--no-cache", "--", "a", "b"), project, Captured().stream, Captured().stream, program))
        assertEquals("HELLO GOKT\nababab\n", program.toString())

        for (name in listOf("bind", "stubs")) {
            val bound = gokt(project, name, "--bind-transitive=1")
            assertEquals(0, bound.code, bound.err)
            assertEquals(project.resolve("build/gokt/bindings").toRealPath(), Path.of(bound.out.trim()).toRealPath())
            assertTrue(Files.isRegularFile(project.resolve("build/gokt/bindings/go/strings.kt")))
        }
        val loose = Files.createDirectories(dir.resolve("loose"))
        Files.writeString(loose.resolve("a.kt"), "import go.strings.*\n\nfun main() { println(Builder().len()) }\n")
        val viaSources = gokt(dir, "bind", "--sources", "loose", "--work=work")
        assertEquals(0, viaSources.code, viaSources.err)
        assertTrue(Files.isRegularFile(dir.resolve("work/bindings/go/strings.kt")))

        // a compile error: exit 1, the diagnostics on stderr, gen/ as the last good build left it
        val generated = tree(project.resolve("gen"))
        Files.writeString(sub.resolve("Main.kt"), Files.readString(sub.resolve("Main.kt")) + "\nval bad: Int = \"x\"\n")
        val broken = gokt(project, "build")
        assertEquals(1, broken.code)
        assertTrue(broken.err.contains("Main.kt:") && broken.err.contains("error"), broken.err)
        assertEquals(1, gokt(project, "run").code)
        assertEquals(generated, tree(project.resolve("gen")))
        // debug without a value or a project problem is a usage or project error, not a start of Delve
        assertEquals(1, gokt(project, "debug").code)
    }

    @Test
    fun `run reports that there is nothing to run for a library (exit 1)`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/lib\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("Lib.kt"), "package lib\n\nfun answer(): Int = 42\n")
        val r = gokt(dir, "run")
        assertEquals(1, r.code, r.err)
        assertTrue(r.err.contains("nothing to run"), r.err)
    }

    @Test
    fun `init writes a project and refuses a bad command line with exit 2 (P-03)`(@TempDir dir: Path) {
        val target = dir.resolve("app")
        val ok = gokt(dir, "init", target.toString(), "--module", "example.com/app")
        assertEquals(0, ok.code, ok.err)
        assertTrue(Files.isRegularFile(target.resolve("go.mod")))
        assertEquals(1, gokt(dir, "init", target.toString()).code, "not empty without --force")
        assertEquals(2, gokt(dir, "init", "a", "b").code)
        assertEquals(2, gokt(dir, "init", "--module").code)
    }

    @Test
    fun `clean removes gen and the work directory but keeps sources, go_mod, gokt-bind and the binding cache, --all removes those too (P-03)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val log = Captured()
        assertEquals(0, TestBuild.build(project, log.stream, bindDir).exitCode, log.toString())
        val work = project.resolve("build/gokt")
        // what a build leaves, and what the Gradle plugin and the CLI keep as the gokt-bind binary
        assertTrue(Files.isRegularFile(work.resolve("gokt-bind")), "the CLI built gokt-bind here")
        val binary = Files.readAllBytes(work.resolve("gokt-bind"))
        Files.createDirectories(work.resolve("bin")); Files.writeString(work.resolve("bin/gokt-bind"), "binary")
        assertTrue(Files.isDirectory(work.resolve("cache")) && Files.isDirectory(work.resolve("bindings")) && Files.isRegularFile(work.resolve("last-build")))
        Files.writeString(project.resolve("build/other.txt"), "not ours")
        fun tree(root: Path, vararg skip: String) = Files.walk(root).use { s -> s.filter { Files.isRegularFile(it) && skip.none { k -> root.relativize(it).toString().startsWith(k) } }.sorted().map { root.relativize(it).toString() + "\n" + Files.readString(it) }.toList() }
        val sources = tree(project, "gen", "build")
        val full = genSnapshot(project)
        val cacheFiles = tree(work.resolve("cache"))

        val r = gokt(project.resolve("src"), "clean") // from a subdirectory
        assertEquals(0, r.code, r.err)
        assertTrue(r.out.contains("removed gen"), r.out)
        assertFalse(Files.exists(project.resolve("gen")))
        assertFalse(Files.exists(work.resolve("bindings")) || Files.exists(work.resolve("last-build")))
        assertTrue(binary.contentEquals(Files.readAllBytes(work.resolve("gokt-bind"))))
        assertEquals("binary", Files.readString(work.resolve("bin/gokt-bind")))
        assertEquals(cacheFiles, tree(work.resolve("cache")))
        assertEquals("not ours", Files.readString(project.resolve("build/other.txt")))
        assertEquals(sources, tree(project, "gen", "build"), "sources, go.mod and the replace target are untouched")
        assertTrue(gokt(project, "clean").out.contains("removed") || gokt(project, "clean").out.contains("nothing to clean"))

        // clean, then build: the same gen/, bytes and all, from a bind cache hit
        val rebuilt = Captured()
        val outcome = TestBuild.build(project, rebuilt.stream, bindDir, env = verbose)
        assertEquals(0, outcome.exitCode, rebuilt.toString())
        assertFalse(outcome.skipped)
        assertTrue(rebuilt.toString().contains("bind cache hit strings"), rebuilt.toString())
        assertEquals(full, genSnapshot(project))

        val all = gokt(project, "clean", "--all")
        assertEquals(0, all.code, all.err)
        assertFalse(Files.exists(work), "clean --all removes the work directory with the binary and the cache")
        assertEquals("not ours", Files.readString(project.resolve("build/other.txt")))
        assertEquals(sources, tree(project, "gen", "build"))
        val fresh = Captured()
        assertEquals(0, TestBuild.build(project, fresh.stream, bindDir, env = verbose).exitCode, fresh.toString())
        assertTrue(fresh.toString().contains("bind cache miss strings"), fresh.toString())
        assertEquals(full, genSnapshot(project))
    }

    @Test
    fun `gokt yaml moves the sources, a broken file is an exit 1 with its line, and the file is an input of the build digest (P-03)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.createDirectories(project.resolve("kt"))
        Files.move(project.resolve("src/main/kotlin/hello"), project.resolve("kt/hello"))
        project.resolve("src").toFile().deleteRecursively()
        val missing = gokt(project, "build")
        assertEquals(1, missing.code, missing.err)
        assertTrue(missing.err.contains("no Kotlin sources") && missing.err.contains("src/main/kotlin"), missing.err)

        Files.writeString(project.resolve("gokt.yaml"), "source: kt\n")
        val ok = gokt(project, "build")
        assertEquals(0, ok.code, ok.err)
        assertTrue(Files.isRegularFile(project.resolve("gen/cmd/hello/Main.go")))
        assertTrue(gokt(project, "build").err.contains("up to date"))

        // comments and blank lines are part of the file: the digest takes the file, not its meaning (simple and safe)
        Files.writeString(project.resolve("gokt.yaml"), "# edited\nsource: kt\n")
        assertFalse(TestBuild.build(project, Captured().stream, bindDir).skipped, "gokt.yaml is an input")

        Files.writeString(project.resolve("gokt.yaml"), "source: kt\nbind:\n  transitiv: 0\n")
        for (cmd in listOf("build", "bind")) {
            val bad = gokt(project, cmd)
            assertEquals(1, bad.code, "$cmd: ${bad.err}")
            assertTrue(bad.err.contains("gokt: gokt.yaml:3: unknown key 'bind.transitiv'"), bad.err)
        }
    }

    @Test
    fun `a changed, added or removed resource file rebuilds, an unchanged one does not, and a pattern without a file is an exit 1 (P-117)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val main = project.resolve("src/main/kotlin/hello/Main.kt")
        Files.writeString(main, "package hello\n\nimport gokotlin.GoEmbed\nimport gokotlin.embedded\n\n@GoEmbed(\"msg.txt\")\nval msg: String = embedded()\n\nfun main() {\n    println(msg)\n}\n")
        val res = project.resolve("src/main/resources")
        Files.createDirectories(res)
        Files.writeString(res.resolve("msg.txt"), "one\n")
        val first = TestBuild.build(project, Captured().stream, bindDir)
        assertEquals(0, first.exitCode)
        val copy = project.resolve("gen/cmd/hello/msg.txt")
        assertEquals("one\n", Files.readString(copy))
        assertTrue(TestBuild.build(project, Captured().stream, bindDir).skipped, "nothing changed")

        Files.writeString(res.resolve("msg.txt"), "two\n")
        val edited = TestBuild.build(project, Captured().stream, bindDir)
        assertEquals(0, edited.exitCode)
        assertFalse(edited.skipped, "the resource is an input of the digest")
        assertEquals("two\n", Files.readString(copy))

        // an unrelated resource is an input too: the digest takes the whole directory
        Files.writeString(res.resolve("other.txt"), "x")
        assertFalse(TestBuild.build(project, Captured().stream, bindDir).skipped)

        Files.delete(res.resolve("msg.txt"))
        val log = Captured()
        val removed = TestBuild.build(project, log.stream, bindDir)
        assertEquals(1, removed.exitCode, log.toString())
        assertTrue(log.toString().contains("Main.kt:7:1: error: @GoEmbed pattern 'msg.txt' matches no files"), log.toString())
    }

    @Test
    fun `bind extra binds a package two levels away, so that its members resolve (P-03, Q156, Q220)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val main = project.resolve("src/main/kotlin/hello/Main.kt")
        // imported: net/http; depth 1: crypto/tls (Transport.TLSClientConfig); depth 2: crypto/x509 (tls.Config.RootCAs), opaque unless bind.extra lists it
        Files.writeString(main, """
            package hello

            import go.net.http.*

            fun main() {
                val pool = Transport().tlsClientConfig!!.rootCAs!!
                println(pool.equal(pool))
            }
        """.trimIndent() + "\n")
        val without = gokt(project, "build")
        assertEquals(1, without.code, without.err)
        assertTrue(without.err.contains("equal"), "the opaque type has no members: ${without.err}")

        Files.writeString(project.resolve("gokt.yaml"), "bind:\n  extra: [crypto/x509]\n")
        val with = gokt(project, "build")
        assertEquals(0, with.code, with.err)
        assertTrue(Files.readString(project.resolve("gen/cmd/hello/Main.go")).contains(".Equal("))
        val stubs = project.resolve("build/gokt/bindings/go/crypto")
        assertTrue(Files.walk(stubs).use { s -> s.anyMatch { it.toString().contains("x509") } }, "the x509 stubs exist")
    }

    // ---- build tags (P-128, ADR-0042)

    /** The hello project with a local Go module `tagged` whose exported API differs per tag (`Mode` of both, `FastOnly` / `PlainOnly`) and a Main that prints `mode()`. */
    private fun taggedProject(dir: Path, main: String): Path {
        val project = helloProject(dir)
        val tagged = project.resolve("tagged")
        Files.createDirectories(tagged)
        Files.writeString(tagged.resolve("go.mod"), "module example.com/tagged\n\ngo 1.26\n")
        Files.writeString(tagged.resolve("plain.go"), "//go:build !fast\n\npackage tagged\n\nfunc Mode() string { return \"plain\" }\n\nfunc PlainOnly() int { return 1 }\n")
        Files.writeString(tagged.resolve("fast.go"), "//go:build fast\n\npackage tagged\n\nfunc Mode() string { return \"fast\" }\n\nfunc FastOnly() int { return 2 }\n")
        Files.writeString(project.resolve("go.mod"), Files.readString(project.resolve("go.mod")) + "\nrequire example.com/tagged v0.0.0\n\nreplace example.com/tagged => ./tagged\n")
        Files.writeString(project.resolve("src/main/kotlin/hello/Main.kt"), "package hello\n\nimport go.example.com.tagged.*\n\n$main\n")
        return project
    }

    private fun run(cwd: Path, vararg args: String): Tested {
        val out = Captured(); val err = Captured(); val program = ByteArrayOutputStream()
        val code = Cli.execute(args.toList(), cwd, out.stream, err.stream, program, verbose)
        return Tested(code, program.toString(), err.toString())
    }

    @Test
    fun `--tags binds a package per tag, passes -tags to go run, and the tags are part of the bind cache key and the build digest (P-128)`(@TempDir dir: Path) {
        val project = taggedProject(dir, "fun main() { println(mode()); println(fastOnly()) }")
        // without tags the binder sees plain.go: fastOnly does not exist
        val plain = run(project, "build")
        assertEquals(1, plain.code, plain.err)
        assertTrue(plain.err.contains("fastOnly"), plain.err)

        val fast = run(project, "run", "--tags", "fast")
        assertEquals(0, fast.code, fast.err)
        assertEquals("fast\n2\n", fast.program, "go run -tags fast")
        assertTrue(fast.err.contains("bind cache miss example.com/tagged"), "another tag set is another cache entry: ${fast.err}")
        val again = run(project, "build", "--tags=fast")
        assertTrue(again.err.contains("up to date"), "the same tags are a skip: ${again.err}")
        val keys = Files.walk(project.resolve("build/gokt/cache")).use { s -> s.filter { it.fileName.toString() == "example.com_tagged.json" }.map { it.parent.fileName.toString() }.toList() }
        assertEquals(2, keys.distinct().size, "two tag sets, two cache keys: $keys")

        // the tags of the flag win over gokt.yaml, GOKT_TAGS over gokt.yaml
        Files.writeString(project.resolve("gokt.yaml"), "build:\n  tags: [fast]\n")
        assertEquals("fast\n2\n", run(project, "run").program, "build.tags of gokt.yaml")
        Files.writeString(project.resolve("src/main/kotlin/hello/Main.kt"), "package hello\n\nimport go.example.com.tagged.*\n\nfun main() { println(mode()); println(plainOnly()) }\n")
        val flagWins = run(project, "run", "--tags", "")
        assertEquals(0, flagWins.code, flagWins.err)
        assertEquals("plain\n1\n", flagWins.program, "--tags= replaces build.tags")

        val bad = run(project, "build", "--tags", "a!b")
        assertEquals(2, bad.code)
        assertTrue(bad.err.contains("--tags needs Go build tags"), bad.err)
    }

    // ---- gokt test (P-45, ADR-0031)

    private class Tested(val code: Int, val program: String, val err: String)

    private fun goktTest(cwd: Path, vararg args: String): Tested {
        val out = Captured(); val err = Captured(); val program = ByteArrayOutputStream()
        val code = Cli.execute(listOf("test") + args, cwd, out.stream, err.stream, program)
        return Tested(code, program.toString(), err.toString())
    }

    private fun writeKotlinTest(project: Path, body: String, file: String = "src/test/kotlin/hello/MainTest.kt") {
        val f = project.resolve(file)
        Files.createDirectories(f.parent)
        Files.writeString(f, "package hello\n\nimport kotlin.test.*\n\n" + body.trimIndent() + "\n")
    }

    @Test
    fun `gokt test compiles the Kotlin tests next to the code, runs go test and passes its flags (P-45)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        writeKotlinTest(project, """
            class MainTest {
                @Test fun first() { assertEquals(2, 1 + 1) }
                @Test fun second() { assertTrue(true) }
            }
        """)
        val r = goktTest(project, "--", "-v", "-run", "MainTest_first")
        assertEquals(0, r.code, r.err + r.program)
        assertTrue(r.program.contains("--- PASS: TestMainTest_first") && !r.program.contains("TestMainTest_second"), r.program)
        assertTrue(Files.isRegularFile(project.resolve("gen/cmd/hello/MainTest_test.go")), "the test file is a _test.go next to the program")
        assertTrue(Files.readString(project.resolve("gen/cmd/hello/MainTest_test.go")).contains("func TestMainTest_first(t *testing.T)"))
    }

    @Test
    fun `a failing Kotlin test exits 1 and names the kt line of the assertion, a build without tests leaves the test files out and the two builds do not serve each other (P-45)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        writeKotlinTest(project, """
            class MainTest {
                @Test fun fails() {
                    assertEquals(1, 2, "numbers")
                }
            }
        """)
        val failed = goktTest(project)
        assertEquals(1, failed.code, failed.err + failed.program)
        assertTrue(failed.program.contains("MainTest.kt:7: numbers. expected:<1> but was:<2>"), failed.program)
        val testFile = project.resolve("gen/cmd/hello/MainTest_test.go")
        assertTrue(Files.isRegularFile(testFile))

        // `gokt build` does not compile the tests: another build, so it is no skip, and gen/ has no test file afterwards
        val log = Captured()
        val plain = TestBuild.build(project, log.stream, bindDir)
        assertEquals(0, plain.exitCode, log.toString())
        assertFalse(plain.skipped, log.toString())
        assertFalse(Files.exists(testFile), "a build without tests has no _test.go")
        assertTrue(TestBuild.build(project, Captured().stream, bindDir).skipped, "the same build again is a skip")
        // and `gokt test` after it compiles them again
        val again = TestBuild.build(project, Captured().stream, bindDir, tests = true)
        assertEquals(0, again.exitCode)
        assertFalse(again.skipped)
        assertTrue(Files.isRegularFile(testFile))
        assertTrue(TestBuild.build(project, Captured().stream, bindDir, tests = true).skipped, "a test build of unchanged inputs is a skip")
        // a test source is an input of the test build
        writeKotlinTest(project, "@Test fun extra() { assertTrue(true) }", "src/test/kotlin/hello/Extra.kt")
        assertFalse(TestBuild.build(project, Captured().stream, bindDir, tests = true).skipped)
    }

    @Test
    fun `gokt test of a project without Kotlin tests runs go test anyway, a compile error in a test is exit 1, test in gokt yaml moves the tests (P-45)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val none = goktTest(project)
        assertEquals(0, none.code, none.err + none.program)
        assertTrue(none.program.contains("no test files"), none.program)

        val good = tree(project.resolve("gen"))
        assertTrue(good.isNotEmpty())
        writeKotlinTest(project, "@Test fun broken() { assertEquals(1, \"a\" + ) }")
        val broken = goktTest(project)
        assertEquals(1, broken.code, broken.err)
        assertTrue(broken.err.contains("MainTest.kt:"), broken.err)
        assertEquals(good, tree(project.resolve("gen")), "a failed build leaves gen/ byte-identical (P-451)")
        assertEquals(emptyList<String>(), Files.list(project).use { l -> l.map { it.fileName.toString() }.filter { it.startsWith(".gen-staging") }.toList() })
        // a plain build does not read the tests
        assertEquals(0, gokt(project, "build").code)

        Files.move(project.resolve("src/test"), project.resolve("tests-kt"))
        writeKotlinTest(project, "@Test fun moved() { assertTrue(true) }", "tests-kt/kotlin/hello/MainTest.kt")
        Files.writeString(project.resolve("gokt.yaml"), "test: tests-kt/kotlin\n")
        val moved = goktTest(project, "--", "-v")
        assertEquals(0, moved.code, moved.err + moved.program)
        assertTrue(moved.program.contains("--- PASS: TestMoved"), moved.program)
    }

    @Test
    fun `a test in a Kotlin package of its own is in that Go package, and a test file never makes the program (P-45)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Util.kt"), "package hello.util\n\nfun twice(n: Int): Int = n * 2\n")
        writeKotlinTest(project, """
            fun main() { println("not the program") }

            class UtilTest { @Test fun twice() { assertEquals(4, hello.util.twice(2)) } }
        """)
        Files.createDirectories(project.resolve("src/test/kotlin/hello/util"))
        Files.writeString(project.resolve("src/test/kotlin/hello/util/UtilTest.kt"), "package hello.util\n\nimport kotlin.test.*\n\nclass InUtilTest { @Test fun twice() { assertEquals(6, twice(3)) } }\n")
        val r = goktTest(project, "--", "-v")
        assertEquals(0, r.code, r.err + r.program)
        assertTrue(Files.isRegularFile(project.resolve("gen/hello/util/UtilTest_test.go")), "next to the code of package hello.util")
        assertTrue(r.program.contains("--- PASS: TestInUtilTest_twice"), r.program)
    }

    @Test
    fun `a package after -- narrows go test, flags alone run every package, and a go_work above that does not use the project is a warning (P-239, GK-084, GK-093)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Util.kt"), "package hello.util\n\nfun twice(n: Int): Int = n * 2\n")
        writeKotlinTest(project, "class MainTest { @Test fun first() { assertEquals(2, 1 + 1) } }")
        Files.createDirectories(project.resolve("src/test/kotlin/hello/util"))
        Files.writeString(project.resolve("src/test/kotlin/hello/util/UtilTest.kt"), "package hello.util\n\nimport kotlin.test.*\n\nclass InUtilTest { @Test fun twice() { assertEquals(6, twice(3)) } }\n")
        // the go.work of the directory above lists rt only (GOWORK of this process is not used: the Go tools of a shell without it would find this file)
        val work = dir.resolve("go.work")
        Files.writeString(work, "go 1.26\n\nuse ./rt\n")
        val env = System.getenv().filterKeys { it != "GOWORK" }
        fun test(vararg args: String): Tested {
            val out = Captured(); val err = Captured(); val program = ByteArrayOutputStream()
            val code = Cli.execute(listOf("test") + args, project, out.stream, err.stream, program, env)
            return Tested(code, program.toString(), err.toString())
        }
        val hint = "gokt: warning: $work does not use this project, so go build, go vet and gopls in $project stop with"

        val narrowed = test("--", "-count=1", "-race", "-v", "./gen/hello/util/")
        assertEquals(0, narrowed.code, narrowed.err + narrowed.program)
        assertTrue(narrowed.program.contains("--- PASS: TestInUtilTest_twice"), narrowed.program)
        assertFalse(narrowed.program.contains("TestMainTest_first") || narrowed.program.contains("example.com/hello/gen/cmd/hello"), "only ./gen/hello/util/: ${narrowed.program}")
        assertEquals(1, narrowed.err.lines().count { it.startsWith(hint) }, narrowed.err)
        assertTrue(narrowed.err.contains("add the line `use ./hello` to it"), narrowed.err)

        val all = test("--", "-run", "InUtilTest", "-count", "1")
        assertEquals(0, all.code, all.err + all.program)
        assertTrue(all.program.contains("example.com/hello/gen/hello/util") && all.program.contains("example.com/hello/gen/cmd/hello"), "-run X still runs ./...: ${all.program}")
        assertEquals(1, all.err.lines().count { it.startsWith(hint) }, "also when the build is up to date: ${all.err}")

        Files.writeString(work, "go 1.26\n\nuse (\n\t./rt\n\t./hello\n)\n")
        val listed = test("--", "-count=1", "./gen/hello/util")
        assertEquals(0, listed.code, listed.err + listed.program)
        assertFalse(listed.err.contains("go.work"), listed.err)
        Files.delete(work)
        val none = test("--", "-count=1", "./gen/hello/util")
        assertEquals(0, none.code, none.err + none.program)
        assertFalse(none.err.contains("go.work"), none.err)
    }

    @Test
    fun `a test declaration used from another package is an error at each use, the tests of one package share their helpers (P-159, GK-029)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Util.kt"), "package hello.util\n\nfun twice(n: Int): Int = n * 2\n")
        Files.createDirectories(project.resolve("src/test/kotlin/hello/util"))
        Files.writeString(project.resolve("src/test/kotlin/hello/util/Fixtures.kt"), """
            |package hello.util
            |
            |const val TEST_IMAGE = "alpine:3"
            |
            |fun fixtureTwice(n: Int): Int = twice(n)
            |
            |class Fixture(val n: Int) { fun doubled() = twice(n) }
            |
            |enum class Mode { FAST, SLOW }
            |""".trimMargin())
        Files.writeString(project.resolve("src/test/kotlin/hello/util/UtilTest.kt"), """
            |package hello.util
            |
            |import kotlin.test.*
            |
            |class UtilTest {
            |    @Test fun helpers() {
            |        assertEquals("alpine:3", TEST_IMAGE)
            |        assertEquals(6, fixtureTwice(3))
            |        assertEquals(8, Fixture(4).doubled())
            |        assertEquals(Mode.FAST, Mode.valueOf("FAST"))
            |    }
            |}
            |""".trimMargin())
        // the tests of package hello.util use the helpers of its other test file: fine
        val same = goktTest(project, "--", "-v")
        assertEquals(0, same.code, same.err + same.program)
        assertTrue(same.program.contains("--- PASS: TestUtilTest_helpers"), same.program)

        writeKotlinTest(project, """
            import hello.util.TEST_IMAGE
            import hello.util.Fixture
            import hello.util.fixtureTwice

            class MainTest {
                @Test fun crossPackage() {
                    assertEquals("alpine:3", TEST_IMAGE)
                    assertEquals(6, fixtureTwice(3))
                    val f: Fixture = Fixture(4)
                    assertEquals(8, f.doubled())
                    assertEquals(hello.util.Mode.FAST, hello.util.Mode.SLOW)
                    val all = listOf<Fixture>()
                    assertTrue(all.isEmpty())
                }
            }
        """)
        val cross = goktTest(project)
        assertEquals(1, cross.code, cross.err + cross.program)
        val err = cross.err
        val msg = "is declared in the tests of hello.util; test declarations are not visible to other packages (Go _test.go): move the helper to src/testFixtures/kotlin, which the tests of every package see"
        assertTrue(Regex("""src/test/kotlin/hello/MainTest\.kt:11:\d+: error: 'TEST_IMAGE' $msg""".replace("(", "\\(").replace(")", "\\)")).containsMatchIn(err), err)
        for ((line, name) in listOf(12 to "'fixtureTwice'", 13 to "'Fixture'", 14 to "'Fixture.doubled'", 15 to "'Mode.FAST'", 15 to "'Mode.SLOW'", 16 to "'Fixture'")) {
            assertTrue(err.contains(Regex("""MainTest\.kt:$line:\d+: error: $name """)), "line $line, $name: $err")
        }
        assertFalse(err.contains("UtilTest.kt"), "uses inside hello.util are fine: $err")
        assertFalse(Files.exists(project.resolve("gen/cmd/hello/MainTest_test.go")), "nothing is generated")
    }

    @Test
    fun `a test fixture is seen by the tests of every package, not by main sources, and sees no test declaration (P-296, ADR-0052)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Util.kt"), "package hello.util\n\nfun twice(n: Int): Int = n * 2\n")
        Files.createDirectories(project.resolve("src/testFixtures/kotlin/hello/util"))
        Files.writeString(project.resolve("src/testFixtures/kotlin/hello/util/Fixtures.kt"), "package hello.util\n\nconst val TEST_IMAGE = \"alpine:3\"\n\nfun fixtureTwice(n: Int): Int = twice(n)\n")
        writeKotlinTest(project, """
            import hello.util.TEST_IMAGE
            import hello.util.fixtureTwice

            class MainTest {
                @Test fun fixtures() {
                    assertEquals("alpine:3", TEST_IMAGE)
                    assertEquals(6, fixtureTwice(3))
                }
            }
        """)
        val ok = goktTest(project, "--", "-v")
        assertEquals(0, ok.code, ok.err + ok.program)
        assertTrue(ok.program.contains("--- PASS: TestMainTest_fixtures"), ok.program)
        assertTrue(Files.exists(project.resolve("gen/hello/util/Fixtures.go")), "an ordinary Go file, not _test.go")
        assertFalse(Files.exists(project.resolve("gen/hello/util/Fixtures_test.go")))

        // a build without the tests does not write them
        val plain = TestBuild.build(project, Captured().stream, bindDir)
        assertEquals(0, plain.exitCode, plain.err)
        assertFalse(Files.exists(project.resolve("gen/hello/util/Fixtures.go")), "gokt build leaves the fixtures out")

        // a main source that uses a fixture
        Files.writeString(project.resolve("src/main/kotlin/hello/Uses.kt"), "package hello\n\nimport hello.util.TEST_IMAGE\n\nfun image(): String = TEST_IMAGE\n")
        val main = goktTest(project)
        assertEquals(1, main.code, main.err + main.program)
        assertTrue(Regex("""src/main/kotlin/hello/Uses\.kt:5:\d+: error: 'TEST_IMAGE' is declared in the test fixtures of hello\.util \(src/testFixtures/kotlin\), which only `gokt test` builds; main sources cannot use it: move the declaration to src/main/kotlin, or use it from a test""").containsMatchIn(main.err), main.err)
        Files.delete(project.resolve("src/main/kotlin/hello/Uses.kt"))

        // a fixture that uses a test declaration
        Files.createDirectories(project.resolve("src/test/kotlin/hello/util"))
        Files.writeString(project.resolve("src/test/kotlin/hello/util/Helper.kt"), "package hello.util\n\nfun testOnly(): Int = 1\n")
        Files.writeString(project.resolve("src/testFixtures/kotlin/hello/util/Fixtures.kt"), "package hello.util\n\nconst val TEST_IMAGE = \"alpine:3\"\n\nfun fixtureTwice(n: Int): Int = twice(n) + testOnly()\n")
        val fixture = goktTest(project)
        assertEquals(1, fixture.code, fixture.err + fixture.program)
        assertTrue(fixture.err.contains("Fixtures.kt:5:") && fixture.err.contains("'testOnly' is declared in the tests of hello.util; a test fixture is an ordinary Go file and does not see test declarations"), fixture.err)
    }

    // ---- P-167 (GK-032): `gokt run` exits with the status of the program ----

    @Test
    fun `gokt run exits with the status of the program and prints no exit status line (P-167, GK-032)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        Files.writeString(project.resolve("src/main/kotlin/hello/Main.kt"), "package hello\n\nimport go.os.*\n\nfun main() {\n    println(\"before the exit\")\n    exit(3)\n}\n")
        val program = ByteArrayOutputStream()
        val err = Captured()
        assertEquals(3, Cli.execute(listOf("run"), project, err.stream, err.stream, program), err.toString())
        assertEquals("before the exit\n", program.toString())
        assertFalse(err.toString().contains("exit status"), err.toString())
    }

    @Test
    fun `a new compiler version is a new build - the same toolchain is a skip, another one rebuilds gen (P-04, GK-032)`(@TempDir dir: Path) {
        val project = helloProject(dir)
        // the toolchain the native gokt fingerprints is the class path the front end names (gokt.toolchain in these tests): one more jar is another compiler
        val base = System.getProperty("gokt.toolchain")
        val extra = Files.write(dir.resolve("extra-0.5.0.jar"), byteArrayOf(1))
        assertEquals(0, TestBuild.build(project, Captured().stream, bindDir).exitCode)
        assertTrue(TestBuild.build(project, Captured().stream, bindDir).skipped, "the same toolchain is a skip")
        try {
            System.setProperty("gokt.toolchain", base + java.io.File.pathSeparator + extra)
            val log = Captured()
            val next = TestBuild.build(project, log.stream, bindDir)
            assertEquals(0, next.exitCode, log.toString())
            assertFalse(next.skipped, "a new compiler rebuilds gen/: $log")
        } finally {
            System.setProperty("gokt.toolchain", base)
        }
    }

    /** Every file below [root] with its text, in the order of its path. */
    private fun tree(root: Path): List<String> = Files.walk(root).use { s -> s.filter { Files.isRegularFile(it) }.sorted().map { root.relativize(it).toString() + "\n" + Files.readString(it) }.toList() }

}
