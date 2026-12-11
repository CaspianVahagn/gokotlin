package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

/**
 * P-199: the import messages and hints (P-60, P-165, P-148, P-162, P-180, P-187) are decided on the FIR tree and the diagnostics' parameters, so every formatting the
 * frontend accepts gets them: a trailing comment, a `;`, backticked names, an import or a qualified name split across lines.
 */
class ImportDiagnosticsTest {
    @TempDir
    lateinit var dir: Path

    private val unbound = "is not bound: no package of the standard library or of a module in go.mod is a prefix of this name (a misspelled package, or a module that go.mod does not require)"

    /** The errors of [main] (`a.kt`, analysed with the [others] files `name -> text`) as `line:col message`. */
    private fun errors(main: String, others: Map<String, String> = emptyMap()): List<String> {
        val files = others.map { (name, text) -> dir.resolve(name).also { it.writeText(text) } } + listOf(dir.resolve("a.kt").also { it.writeText(main.trimIndent() + "\n") })
        return FrontendBridge.analyze(files, FrontendOptions(root = dir)).diagnostics
            .filter { it.file == "a.kt" && it.severity == Severity.ERROR }
            .map { "${it.line}:${it.col} ${it.message}" }
    }

    @Test
    fun `an unbound Go package in an import is named whatever the import looks like (P-60)`() {
        val got = errors(
            """
            import go.compress.nosuch.newReader as nosuchReader
            import go.nosuchpkg.thing // a comment
            import go.`nosuch`.x;
            import go
                .nosuch.split
            import go.nosuch.*
            import go
            """,
        )
        assertEquals(
            listOf(
                "1:8 the Go package of 'go.compress.nosuch.newReader' $unbound",
                "2:8 the Go package of 'go.nosuchpkg.thing' $unbound",
                "3:8 the Go package of 'go.nosuch.x' $unbound",
                "4:8 the Go package of 'go.nosuch.split' $unbound",
                "6:8 the Go package of 'go.nosuch' $unbound",
                // one name is no Go path
                "7:8 Unresolved reference 'go'.",
            ),
            got,
        )
    }

    @Test
    fun `an unbound Go package in an expression or a type is the chain of names on go (P-60)`() {
        val got = errors(
            """
            fun main() {
                println(go.nosuch.other.f(1))
                val x: go.nosuch.T? = null
                go.nosuch.y
                val r = go.nosuch::f
                go.nosuch.f(undefinedArg)
                go.nosuch.f(1).g()
                go
                    .nosuch.h()
                val l: List<go.nosuch.E>? = null
            }
            """,
        )
        assertEquals(
            listOf(
                "2:13 the Go package of 'go.nosuch.other.f' $unbound",
                "3:12 the Go package of 'go.nosuch.T' $unbound",
                "4:5 the Go package of 'go.nosuch.y' $unbound",
                "5:13 the Go package of 'go.nosuch' $unbound",
                "6:5 the Go package of 'go.nosuch.f' $unbound",
                // an error in an argument is not a consequence
                "6:17 Unresolved reference 'undefinedArg'.",
                // a call ends the name
                "7:5 the Go package of 'go.nosuch.f' $unbound",
                "8:5 the Go package of 'go.nosuch.h' $unbound",
                "10:17 the Go package of 'go.nosuch.E' $unbound",
            ),
            got,
        )
    }

    @Test
    fun `a go that resolves is left alone (P-60)`() {
        val got = errors(
            """
            fun f(go: String) = go.length
            fun main() {
                val go = listOf(1)
                println(go.size)
                go.nosuch()
            }
            """,
        )
        assertEquals(listOf("5:8 Unresolved reference 'nosuch' on receiver of type 'List<Int>'."), got)
    }

    @Test
    fun `a Go package imported as a qualifier is one error whatever the import looks like (P-165)`() {
        val packages = mapOf(
            "sha256.kt" to "package go.crypto.sha256\nfun new(): Int = 1\n",
            "md5.kt" to "package go.crypto.md5\nfun new(): Int = 1\n",
            "sha1.kt" to "package go.crypto.sha1\nfun new(): Int = 1\n",
        )
        val got = errors(
            """
            import go.crypto.sha256 // the hash
            import go.crypto.`md5`;
            import go.crypto
                .sha1 as s1

            fun main() {
                println(sha256.new() + md5.new() + s1.new())
                val x = 1
                println(x.sha256)
                val d: sha256.Digest? = null
                println(d)
            }
            """,
            packages,
        )
        assertEquals(
            listOf(
                "1:18 Go packages are imported with .* or by member: import go.crypto.sha256.* or import go.crypto.sha256.<member>",
                "2:18 Go packages are imported with .* or by member: import go.crypto.md5.* or import go.crypto.md5.<member>",
                "4:6 Go packages are imported with .* or by member: import go.crypto.sha1.* or import go.crypto.sha1.<member>",
                // a member `sha256` of another receiver is no use of the import
                "9:15 Unresolved reference 'sha256' on receiver of type 'Int'.",
            ),
            got,
        )
    }

    @Test
    fun `an import of a default-imported name gets the hint whatever the import looks like (P-180)`() {
        val got = errors(
            """
            import gokotlin.concurrent.Chan // Chan is in kotlin
            import gokotlin.concurrent.`go` as spawn;
            import gokotlin.concurrent
                .select
            import gokotlin.nosuch.Chan

            fun main() {
                val c = Chan<Int>(1)
                println(c)
            }
            """,
            mapOf("concurrent.kt" to "package gokotlin.concurrent\nfun other() = 1\n"),
        )
        assertEquals(
            listOf(
                "1:28 Unresolved reference 'Chan'. (Chan is in package kotlin, which every file imports: no import needed)",
                "2:28 Unresolved reference 'go'. (go is in package kotlin, which every file imports: import kotlin.go as spawn)",
                "4:6 Unresolved reference 'select'. (select is in package kotlin, which every file imports: no import needed)",
                // a package segment of the import keeps the message
                "5:17 Unresolved reference 'nosuch'.",
            ),
            got,
        )
    }

    @Test
    fun `an unresolved library name gets its import, an extension only on its receiver (P-148, P-162, P-187)`() {
        val got = errors(
            """
            class Context
            fun main(c: Context, n: Context?, i: Int) {
                println(GoTags)
                server()
                background()
                c.withCancel()
                n.withTimeout()
                i.withCancel()
                c + 1
                NoSuchLibraryName()
            }
            """,
        )
        assertEquals(
            listOf(
                "3:13 Unresolved reference 'GoTags'. (import gokotlin.GoTags)",
                "4:5 Unresolved reference 'server'. (import gokotlin.http.server)",
                "5:5 Unresolved reference 'background'. (import go.context.background)",
                "6:7 Unresolved reference 'withCancel' on receiver of type 'Context'. (import gokotlin.concurrent.withCancel)",
                "7:7 Unresolved reference 'withTimeout' on receiver of type 'Context?'. (import gokotlin.concurrent.withTimeout)",
                "8:7 Unresolved reference 'withCancel' on receiver of type 'Int'.",
                // an operator gets no hint
                "9:7 Unresolved reference 'plus' for operator '+' on receiver of type 'Context'.",
                "10:5 Unresolved reference 'NoSuchLibraryName'.",
            ),
            got,
        )
    }
}
