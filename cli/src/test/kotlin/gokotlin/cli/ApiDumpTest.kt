package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/** `gokt api-dump` / `api-check` (P-43): the line format itself is tested in the Go module `bind` (internal/api); here the commands, the build in export mode and the directory without Kotlin. */
class ApiDumpTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))

    private class Result(val code: Int, val out: String, val err: String)

    private fun gokt(cwd: Path, vararg args: String): Result {
        val out = ByteArrayOutputStream(); val err = ByteArrayOutputStream()
        val code = Cli.execute(args.toList(), cwd, PrintStream(out, true), PrintStream(err, true))
        return Result(code, out.toString(), err.toString())
    }

    private fun library(dir: Path, kotlin: String): Path {
        Files.writeString(dir.resolve("go.mod"), "module example.com/api\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin/shapes"))
        Files.writeString(src.resolve("Shapes.kt"), kotlin)
        return src.resolve("Shapes.kt")
    }

    private val base = "package shapes\n\nclass Box(val width: Int) {\n    fun area(): Int = width * width\n}\n\nfun make(w: Int): Box = Box(w)\n"

    @Test
    fun `api-dump twice is byte-identical, api-check passes, an addition passes without --strict, a removal and a field turning into a method fail (P-43)`(@TempDir dir: Path) {
        val source = library(dir, base)
        val dump = gokt(dir, "api-dump")
        assertEquals(0, dump.code, dump.err)
        val first = Files.readString(dir.resolve("api.txt"))
        assertTrue(first.lines().first() == "# gokt api v1", first)
        assertTrue("shapes: field Box.Width int" in first && "shapes: method (*Box) Area() int" in first && "shapes: func Make(int) *Box" in first, first)
        assertEquals(0, gokt(dir, "api-dump").code)
        assertEquals(first, Files.readString(dir.resolve("api.txt")))

        assertEquals(0, gokt(dir, "api-check", "--strict").code)

        Files.writeString(source, base + "\nfun makeTwo(w: Int): Box = Box(w * 2)\n")
        val added = gokt(dir, "api-check")
        assertEquals(0, added.code, added.err)
        assertTrue(added.out.contains("+ shapes: func MakeTwo(int) *Box"), added.out)
        val strict = gokt(dir, "api-check", "--strict")
        assertEquals(1, strict.code)
        assertTrue(strict.err.contains("+ shapes: func MakeTwo(int) *Box"), strict.err)

        // the field `Width` becomes the method `Width()`: a removal and an addition
        Files.writeString(source, base.replace("class Box(val width: Int) {", "class Box(w: Int) {\n    val width: Int get() = 1"))
        val flipped = gokt(dir, "api-check")
        assertEquals(1, flipped.code, flipped.out + flipped.err)
        assertTrue(flipped.err.contains("- shapes: field Box.Width int") && flipped.err.contains("+ shapes: method (*Box) Width() int"), flipped.err)

        Files.writeString(source, base.replace("    fun area(): Int = width * width\n", ""))
        val removed = gokt(dir, "api-check")
        assertEquals(1, removed.code)
        assertTrue(removed.err.contains("- shapes: method (*Box) Area() int"), removed.err)
    }

    @Test
    fun `a directory without Kotlin sources is described like the project (the distributed module, P-43)`(@TempDir dir: Path, @TempDir tree: Path) {
        library(dir, base)
        assertEquals(0, gokt(dir, "api-dump").code)
        // only the generated Go and a go.mod, as in an exported tree: no Kotlin, no gokt.yaml
        Files.writeString(tree.resolve("go.mod"), Files.readString(dir.resolve("go.mod")))
        for (p in Files.walk(dir.resolve("gen")).use { s -> s.filter { Files.isRegularFile(it) }.toList() }) {
            val to = tree.resolve(dir.resolve("gen").relativize(p).toString())
            Files.createDirectories(to.parent)
            Files.copy(p, to)
        }
        val dump = gokt(tree, "api-dump", "--dir", ".", "--out", "api.txt")
        assertEquals(0, dump.code, dump.err)
        assertEquals(Files.readString(dir.resolve("api.txt")), Files.readString(tree.resolve("api.txt")))
        assertEquals(0, gokt(tree, "api-check", "--dir", ".", "--strict").code)
        assertTrue(Files.notExists(tree.resolve("build")), "nothing is built into a distributed tree")
    }

    @Test
    fun `usage errors and a missing directory are reported`(@TempDir dir: Path) {
        assertEquals(2, gokt(dir, "api-check", "--bogus").code)
        val missing = gokt(dir, "api-dump", "--dir", "nowhere")
        assertEquals(1, missing.code)
        assertTrue(missing.err.contains("not a directory"), missing.err)
    }
}
