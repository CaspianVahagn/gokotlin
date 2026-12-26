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
    fun `an import that spells the package of a go_mod module wrong names it (P-451, NG-011)`() {
        dir.resolve("go.mod").writeText("module example.com/app\n\ngo 1.26\n\nrequire (\n\tgithub.com/nats-io/nats.go v1.52.0 // indirect\n)\n\nrequire gopkg.in/yaml.v3 v3.0.1\n")
        val got = errors(
            """
            import go.github.com.nats_io.nats_go.connect
            import go.github.com.nats_io.nats.go.jetstream.nope
            import go.gopkg.in_yaml.v3.marshal
            """,
        )
        val nats = "is not bound: the Go module github.com/nats-io/nats.go is the Kotlin package go.github.com.nats_io.nats.go"
        assertEquals(
            listOf(
                "1:8 the Go package of 'go.github.com.nats_io.nats_go.connect' $nats",
                // spelled right: only the package below it is missing
                "2:8 the Go package of 'go.github.com.nats_io.nats.go.jetstream.nope' $unbound",
                "3:8 the Go package of 'go.gopkg.in_yaml.v3.marshal' is not bound: the Go module gopkg.in/yaml.v3 is the Kotlin package go.gopkg.in.yaml.v3",
            ),
            got,
        )
    }

    @Test
    fun `a name that the binding stub leaves out is said with its reason (P-643, GG-015)`() {
        val stub = """
            package go.a.b

            // omitted: func Rename: pointer to an interface

            @gokotlin.GoName(name = "Own", pkg = "a/b")
            public external class Own {
                // omitted: method Loan: 4 results (Kotlin has Pair and Triple)

                @gokotlin.GoName(name = "Keep", recv = "pointer")
                public fun keep()

                // omitted: field Raw: an anonymous struct type
            }

            // omitted: methods of Header (MarshalXML): the program does not call them

            @gokotlin.GoName(name = "NewOwn", pkg = "a/b", results = 1)
            public external fun newOwn(): Own

            // omitted: func Zero: unsafe.Pointer has no Kotlin type
        """.trimIndent()
        val got = errors(
            """
            import go.a.b.rename
            import go.a.b.*

            fun main() {
                newOwn().loan()
                println(newOwn().raw)
                go.a.b.zero()
                zeroResult()
                header()
                newOwn().nope()
            }
            """,
            mapOf("b.kt" to stub),
        )
        assertEquals(
            listOf(
                "1:15 Unresolved reference 'rename'. (the binding leaves out the Go func Rename: pointer to an interface)",
                "5:14 Unresolved reference 'loan' on receiver of type 'Own'. (the binding leaves out the Go method Loan: 4 results (Kotlin has Pair and Triple))",
                "6:22 Unresolved reference 'raw' on receiver of type 'Own'. (the binding leaves out the Go field Raw: an anonymous struct type)",
                "7:12 Unresolved reference 'zero'. (the binding leaves out the Go func Zero: unsafe.Pointer has no Kotlin type)",
                "8:5 Unresolved reference 'zeroResult'. (the binding leaves out the Go func Zero: unsafe.Pointer has no Kotlin type)",
                "9:5 Unresolved reference 'header'.",
                "10:14 Unresolved reference 'nope' on receiver of type 'Own'.",
            ),
            got,
        )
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
    fun `a type after a Go package qualifier gets its import, two qualifiers of one name the alias (P-295)`() {
        // the stubs' form (ADR-0051): the object `package` in the package's own file, the typealias in the package above
        val packages = mapOf(
            "sha256.kt" to "package go.crypto.sha256\nclass Digest\nfun new(): Int = 1\nobject `package` { fun new(): Int = 1 }\n",
            "sha256q.kt" to "package go.crypto\ntypealias sha256 = go.crypto.sha256.`package`\n",
            "crand.kt" to "package go.crypto.rand\nfun int(): Int = 1\nobject `package` { fun int(): Int = 1 }\n",
            "crandq.kt" to "package go.crypto\ntypealias rand = go.crypto.rand.`package`\n",
            "mrand.kt" to "package go.math.rand\nfun intn(n: Int): Int = n\nobject `package` { fun intn(n: Int): Int = n }\n",
            "mrandq.kt" to "package go.math\ntypealias rand = go.math.rand.`package`\n",
        )
        val got = errors(
            """
            import go.crypto.sha256 as h
            import go.crypto.rand
            import go.math.rand

            fun main() {
                println(h.new())
                val d: h.Digest? = null
                println(h.Digest())
                val n: h.Nope? = null
                println(rand.intn(1) + rand.int())
            }
            """,
            packages,
        )
        assertEquals(
            listOf(
                "2:18 Conflicting import: imported name 'rand' is ambiguous. (two Go packages are named rand: import one with an alias, import go.crypto.rand as <name>)",
                "3:16 Conflicting import: imported name 'rand' is ambiguous. (two Go packages are named rand: import one with an alias, import go.math.rand as <name>)",
                "7:14 Unresolved reference 'Digest'. (a Go package qualifier has the package's functions, variables and constants; a type is imported by name: import go.crypto.sha256.Digest)",
                "8:15 Unresolved reference 'Digest'. (a Go package qualifier has the package's functions, variables and constants; a type is imported by name: import go.crypto.sha256.Digest)",
                // not a type of the package: Kotlin's message alone
                "9:14 Unresolved reference 'Nope'.",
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

    /** A binding stub as the binder writes one (an `external` class with `@GoName` on its members), analysed as a stub. */
    private val elfStub = """
        @file:Suppress("WRONG_MODIFIER_TARGET", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "ABSTRACT_MEMBER_NOT_IMPLEMENTED", "REDECLARATION", "NOTHING_TO_INLINE")
        package go.debug.elf

        @gokotlin.GoName(name = "Closer", pkg = "io")
        public external interface Closer {
            @gokotlin.GoName(name = "Close", recv = "interface", error = true)
            public fun close(): Unit
        }

        @gokotlin.GoName(name = "FileHeader", pkg = "debug/elf")
        public external class FileHeader {
            @gokotlin.GoName(recv = "zero")
            public constructor()

            @gokotlin.GoName(name = "Entry", returns = "uint64")
            public var entry: ULong
        }

        @gokotlin.GoName(name = "File", pkg = "debug/elf")
        public external class File : Closer {
            @gokotlin.GoName(recv = "zero")
            public constructor()

            @gokotlin.GoName(name = "FileHeader", returns = "val")
            public var fileHeader: FileHeader

            @gokotlin.GoName(name = "Progs")
            public var progs: MutableList<Int>

            @gokotlin.GoName(name = "Entry", via = "FileHeader", returns = "uint64")
            public var entry: ULong

            @gokotlin.GoName(name = "Class", via = "FileHeader")
            public var `class`: Int

            @gokotlin.GoName(name = "Section", recv = "pointer", results = 1)
            public fun section(name: String): Int?

            @gokotlin.GoName(name = "Close", recv = "pointer", error = true)
            public override fun close(): Unit
        }
    """.trimIndent() + "\n"

    @Test
    fun `a Go name on a bound Go type names the Kotlin member (P-240, GK-061)`() {
        val stub = dir.resolve("elf.kt").also { it.writeText(elfStub) }
        val main = dir.resolve("a.kt").also {
            it.writeText(
                """
                import go.debug.elf.File
                import go.debug.elf.FileHeader

                class Mine(val n: Int)

                fun check(f: File, h: FileHeader, m: Mine) {
                    println(f.FileHeader)
                    println(f.Progs.size)
                    println(f.Section("x"))
                    println(f.Close())
                    println(f.Class)
                    println(h.Entry)
                    println(f.NoSuch)
                    println(f.fileheader)
                    println(m.N)
                }
                """.trimIndent() + "\n",
            )
        }
        val got = FrontendBridge.analyze(listOf(main), FrontendOptions(root = dir, stubSources = listOf(stub))).diagnostics
            .filter { it.file == "a.kt" && it.severity == Severity.ERROR }
            .map { "${it.line}:${it.col} ${it.message}" }
        assertEquals(
            listOf(
                "7:15 Unresolved reference 'FileHeader' on receiver of type 'File'. (the embedded Go field FileHeader is 'fileHeader')",
                "8:15 Unresolved reference 'Progs' on receiver of type 'File'. (the Go field Progs is 'progs')",
                "9:15 Unresolved reference 'Section' on receiver of type 'File'. (the Go method Section is 'section()')",
                // a member of a Go interface the class implements
                "10:15 Unresolved reference 'Close' on receiver of type 'File'. (the Go method Close is 'close()')",
                "11:15 Unresolved reference 'Class' on receiver of type 'File'. (the Go field Class is '`class`')",
                "12:15 Unresolved reference 'Entry' on receiver of type 'FileHeader'. (the Go field Entry is 'entry')",
                // no member of that Go name, a misspelled Kotlin name, a class of the program: no hint
                "13:15 Unresolved reference 'NoSuch' on receiver of type 'File'.",
                "14:15 Unresolved reference 'fileheader' on receiver of type 'File'.",
                "15:15 Unresolved reference 'N' on receiver of type 'Mine'.",
            ),
            got,
        )
    }

    @Test
    fun `onTimeout in a select names onAfter (P-240, GK-071)`() {
        val got = errors(
            """
            fun main() {
                val ch = Chan<Int>(1)
                select {
                    onReceive(ch) { v -> println(v) }
                    onTimeout(1000) { println("late") }
                }
                select {
                    onReceive(ch) { v -> onTimeout(5) { } }
                    this.onTimeout(2) { }
                }
                onTimeout(3) { }
            }
            """,
        )
        val hint = "(use onAfter(d) { }, the Go time.After case: import gokotlin.concurrent.onAfter)"
        assertEquals(
            listOf(
                "5:9 Unresolved reference 'onTimeout'. $hint",
                // P-541: `select` has a type parameter; its last statement is the unresolved call, so Kotlin cannot infer it
                "7:5 Cannot infer type for type parameter 'R'. Specify it explicitly.",
                "8:30 Unresolved reference 'onTimeout'. $hint",
                "9:14 Unresolved reference 'onTimeout' on receiver of type 'SelectScope<TypeVariable(R)>'. $hint",
                // outside of a select: no hint
                "11:5 Unresolved reference 'onTimeout'.",
            ),
            got,
        )
    }

    @Test
    fun `the Result twin of a Go interface method names its import (P-441, MQ-011)`() {
        val io = dir.resolve("io.kt").also {
            it.writeText("""
                @file:Suppress("WRONG_MODIFIER_TARGET", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "WRONG_EXTERNAL_DECLARATION")
                package go.io

                @gokotlin.GoName(name = "Closer", pkg = "io")
                public external interface Closer { public fun close(); public fun sync() }

                @gokotlin.GoName(name = "Close", recv = "interface", error = true, asResult = true)
                public external fun Closer.closeResult(): Result<Unit>

                @gokotlin.GoName(name = "Sync", recv = "interface", error = true, asResult = true)
                public external fun Closer.syncResult(): Result<Unit>
            """.trimIndent() + "\n")
        }
        val net = dir.resolve("net.kt").also {
            it.writeText("""
                @file:Suppress("WRONG_MODIFIER_TARGET", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "WRONG_EXTERNAL_DECLARATION")
                package go.net

                @gokotlin.GoName(name = "Conn", pkg = "net")
                public external interface Conn : go.io.Closer

                @gokotlin.GoName(name = "Close", recv = "interface", error = true, asResult = true)
                public external fun Conn.closeResult(): Result<Unit>
            """.trimIndent() + "\n")
        }
        val main = dir.resolve("a.kt").also { it.writeText("fun f(c: go.net.Conn) {\n    c.closeResult()\n    c.syncResult()\n    c.openResult()\n}\n") }
        val got = FrontendBridge.analyze(listOf(main), FrontendOptions(root = dir, stubSources = listOf(io, net))).diagnostics
            .filter { it.file == "a.kt" && it.severity == Severity.ERROR }.map { "${it.line}:${it.col} ${it.message}" }
        assertEquals(
            listOf(
                "2:7 Unresolved reference 'closeResult' on receiver of type 'Conn'. (an extension function of its Go package: import go.net.closeResult)",
                "3:7 Unresolved reference 'syncResult' on receiver of type 'Conn'. (an extension function of its Go package: import go.io.syncResult)",
                "4:7 Unresolved reference 'openResult' on receiver of type 'Conn'.",
            ),
            got,
        )
    }
}
