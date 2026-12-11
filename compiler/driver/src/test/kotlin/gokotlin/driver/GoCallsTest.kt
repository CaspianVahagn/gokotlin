package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S5-07: calls into Go through the real bindings (`gokt-bind` over the standard library) and the Go that they generate. */
class GoCallsTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver
    private val bindings = GoBindings(repo.resolve("bind"), repo.resolve("build/test-bindings"))

    private fun compile(dir: Path, source: String): Pair<CompileResult, String> {
        val kt = dir.resolve("t.kt")
        Files.writeString(kt, source)
        val r = Driver.compile(listOf(kt), dir.resolve("out"), dir, stubs = bindings.stubsFor("calls", listOf(kt)))
        return r to (if (r.ok) Files.readString(dir.resolve("out/t.go")) else r.diagnostics.joinToString("\n") + (r.internalError ?: ""))
    }

    @Test
    fun `two Go packages named rand get distinct qualifiers and a package that nothing calls is not imported`(@TempDir dir: Path) {
        val (r, go) = compile(dir, """
            import go.crypto.rand.read
            import go.math.rand.intn
            import go.os.*

            fun main() {
                println(intn(10) >= 0)
                val buf = ByteArray(4)
                println(read(buf))
            }
        """.trimIndent() + "\n")
        assertTrue(r.ok, go)
        assertTrue(go.contains("\t\"math/rand\"\n"), go)
        assertTrue(go.contains("\trand2 \"crypto/rand\"\n"), go)
        assertTrue(go.contains("rand.Intn(10)") && go.contains("rand2.Read("), go)
        assertFalse(go.contains("\"os\""), go)
    }

    @Test
    fun `a Go package that only a type of the program mentions is not imported either`(@TempDir dir: Path) {
        val (r, go) = compile(dir, "import go.strings.Builder\nimport go.io.Writer\n\nfun main() {\n    val b = Builder()\n    println(b.len())\n}\n")
        assertTrue(r.ok, go)
        assertTrue(go.contains("\t\"strings\"\n"), go)
        assertFalse(go.contains("\"io\""), go)
    }

    @Test
    fun `the call of a Go function that fails is a statement or an expression`(@TempDir dir: Path) {
        val (r, go) = compile(dir, """
            import go.os.*
            import go.strconv.*

            fun twice(s: String): Int = atoi(s) * 2

            fun main() {
                chdir(".")
                println(twice("21") + (atoiResult("1").getOrNull() ?: 0))
            }
        """.trimIndent() + "\n")
        assertTrue(r.ok, go)
        assertTrue(go.contains("rt.Check(os.Chdir(\".\"))"), go)
        assertTrue(go.contains("return rt.Must(strconv.Atoi(s)) * 2"), go)
        assertEquals(1, Regex("rt\\.ResultOf\\(strconv\\.Atoi").findAll(go).count(), go)
    }
}

/** P-60: the packages that the binder finds in the sources: plain imports, `as` aliases and qualified names with no import. */
class GoImportScanTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize()
    private val bindings = GoBindings(repo.resolve("bind"), repo.resolve("build/test-bindings"))

    @Test
    fun `an aliased import and a qualified name bind their package, an unbound name binds nothing`() {
        val source = """
            import go.archive.tar.newReader as tarReader
            import go.compress.gzip.newReader as gzipReader
            import go.os.*

            fun main() {
                println(go.path.filepath.base("a/b"))
                println(go.nosuch.pkg.f(1))
            }
        """.trimIndent() + "\n"
        assertEquals(listOf("archive/tar", "compress/gzip", "os", "path/filepath"), bindings.importedPackages(source))
    }

    @Test
    fun `P-200 every form of a directive binds its package, a name in a comment or string binds nothing`() {
        val source = """
            import go.fmt.println // print
            import go.strings.toUpper;
            import go.crypto.`md5`.sum
            import go.compress
                .gzip.newReader
              import go.unicode.utf8.*
            import go.bytes.Buffer; import go.encoding.`hex`.encodeToString as hexOf

            // go.os.Args in a comment, go.net.http in KDoc and a string
            /** [go.net.http.get] */
            fun main() {
                println("go.net.url.parse")
                println(go
                    .path
                    .base("a/b"))
                val t: go.time.Duration? = null
            }
        """.trimIndent() + "\n"
        assertEquals(
            listOf("fmt", "strings", "crypto/md5", "compress/gzip", "unicode/utf8", "bytes", "encoding/hex", "path", "time"),
            bindings.importedPackages(source),
        )
    }

    @Test
    fun `P-200 the request selects an extension by its parsed import, not by a comment`(@TempDir dir: Path) {
        val a = dir.resolve("a.kt").also { Files.writeString(it, "import gokotlin.concurrent.group\n// gokotlin.http is not used here\nfun main() {}\n") }
        val r = bindings.request(listOf(a))
        assertEquals(listOf("concurrent"), r.extensions)
        assertEquals(listOf("context", "sync", "sync/atomic", "time"), r.packages)
    }
}
