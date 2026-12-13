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
 * P-303 (ADR-0051 amendment): a Go package gets its qualifier (the `package` object and `go/<path>@qualifier.kt`) only while a source imports it as one. Adding
 * `import go.crypto.sha256` to a built project writes the stubs again and the build compiles it; taking it back drops the qualifier; an unchanged project stays a no-op build.
 */
class QualifierStubsTest {
    private val repo = Path.of(System.getProperty("gokt.repoRoot"))
    private val bindDir = repo.resolve("bind")

    private class Captured { val bytes = ByteArrayOutputStream(); val stream = PrintStream(bytes, true); override fun toString() = bytes.toString() }

    private fun copyTree(from: Path, to: Path) {
        Files.walk(from).use { s ->
            s.filter { Files.isRegularFile(it) && it.none { n -> n.toString() == "gen" || n.toString() == "build" } }.forEach { f ->
                val target = to.resolve(from.relativize(f).toString())
                Files.createDirectories(target.parent)
                Files.copy(f, target)
            }
        }
    }

    /** The `hello` fixture with a copy of `rt` next to it. */
    private fun helloProject(dir: Path): Path {
        copyTree(repo.resolve("rt"), dir.resolve("rt"))
        val project = dir.resolve("hello")
        copyTree(repo.resolve("tests/cli/hello"), project)
        Files.writeString(project.resolve("go.mod"), Files.readString(project.resolve("go.mod")).replace("../../../rt", "../rt"))
        return project
    }

    private fun build(project: Path): TestBuild.Outcome {
        val log = Captured()
        return TestBuild.build(project, log.stream, bindDir).also { assertEquals(0, it.exitCode, log.toString()) }
    }

    private fun run(project: Path): String {
        val out = ByteArrayOutputStream()
        val err = Captured()
        assertEquals(0, TestBuild.run(project, stdout = out, err = err.stream, bindDir = bindDir), err.toString())
        return out.toString()
    }

    /** The files below `build/gokt/bindings/go` that are a qualifier's, relative and with `/`. */
    private fun qualifierFiles(bindings: Path): List<String> =
        Files.walk(bindings.resolve("go")).use { s -> s.filter { Files.isRegularFile(it) && it.fileName.toString().contains("@") }.map { bindings.relativize(it).toString().replace('\\', '/') }.sorted().toList() }

    private fun withObject(bindings: Path): List<String> =
        Files.walk(bindings.resolve("go")).use { s ->
            s.filter { Files.isRegularFile(it) && Files.readString(it).contains("object `package`") }.map { bindings.relativize(it).toString().replace('\\', '/') }.sorted().toList()
        }

    @Test
    fun `adding a qualifier import regenerates the stubs and builds, removing it drops the qualifier, an unchanged project is a no-op build`(@TempDir dir: Path) {
        val project = helloProject(dir)
        val main = project.resolve("src/main/kotlin/hello/Main.kt")
        val bindings = project.resolve("build/gokt/bindings")
        val gen = project.resolve("gen/cmd/hello/Main.go")
        val member = "package hello\n\nimport go.crypto.sha256.sum256\nimport go.encoding.hex.encodeToString\nimport go.strings.*\n\n" +
            "fun main() {\n    println(toUpper(\"hello gokt\"))\n    println(encodeToString(sum256(\"abc\".encodeToByteArray())).take(8))\n}\n"
        val qualified = "package hello\n\nimport go.crypto.sha256\nimport go.encoding.hex.encodeToString\nimport go.strings.*\n\n" +
            "fun main() {\n    println(toUpper(\"hello gokt\"))\n    println(encodeToString(sha256.sum256(\"abc\".encodeToByteArray())).take(8))\n}\n"

        // built without a qualifier import: no package of the stubs has a qualifier
        Files.writeString(main, member)
        assertFalse(build(project).skipped)
        assertTrue(Files.isRegularFile(bindings.resolve("go/crypto/sha256.kt")))
        assertEquals(emptyList<String>(), qualifierFiles(bindings))
        assertEquals(emptyList<String>(), withObject(bindings))
        assertFalse(Files.exists(bindings.resolve("qualifiers.txt")))
        assertTrue(build(project).skipped, "unchanged: a no-op build")

        // the import added: the stubs of crypto/sha256 get the qualifier, no other package does, and the call is the package's own
        Files.writeString(main, qualified)
        assertFalse(build(project).skipped)
        assertEquals(listOf("go/crypto/sha256@qualifier.kt"), qualifierFiles(bindings))
        assertEquals(listOf("go/crypto/sha256.kt"), withObject(bindings))
        assertEquals("crypto/sha256\n", Files.readString(bindings.resolve("qualifiers.txt")))
        assertTrue(Files.readString(gen).contains("sha256.Sum256("), Files.readString(gen))
        assertEquals("HELLO GOKT\nba7816bf\n", run(project))
        assertTrue(build(project).skipped, "unchanged: a no-op build")

        // the import taken back: the package stays bound (member import), its qualifier is gone
        Files.writeString(main, member)
        assertFalse(build(project).skipped)
        assertTrue(Files.isRegularFile(bindings.resolve("go/crypto/sha256.kt")))
        assertEquals(emptyList<String>(), qualifierFiles(bindings))
        assertEquals(emptyList<String>(), withObject(bindings))
        assertFalse(Files.exists(bindings.resolve("qualifiers.txt")))
        assertEquals("HELLO GOKT\nba7816bf\n", run(project))
        assertTrue(build(project).skipped, "unchanged: a no-op build")
    }
}
