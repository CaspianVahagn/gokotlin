package gokotlin.frontend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * P-200: the `go.*` and `gokotlin.*` names that the binder reads from the parsed source: every form of an import directive the frontend accepts, the qualified names of
 * expressions and types, and nothing from comments or strings. P-205: the package, `fun main`, the file annotations and the positions, for the project layout.
 */
class SourceNamesTest {
    private fun imports(text: String) = SourceNames.of(text.trimIndent() + "\n").imports.map { it.toString() }
    private fun qualified(text: String) = SourceNames.of(text.trimIndent() + "\n").qualified.map { it.toString() }

    @Test
    fun `an import directive is read whatever its formatting`() {
        val got = imports(
            """
            import go.fmt.println // print
            import go.strings.toUpper;
            import go.crypto.`md5`.sum
            import go.compress
                .gzip.newReader
            import go.os.* /* all */
            import go.strconv.itoa as str
              import go.path.filepath.base
            import go.`bytes`.`equal` as eq; import go.unicode.utf8.*
            import kotlin.math.max
            import go.*
            import gokotlin.http.*
            """,
        )
        assertEquals(
            listOf(
                "go.fmt.println", "go.strings.toUpper", "go.crypto.md5.sum", "go.compress.gzip.newReader", "go.os", "go.strconv.itoa", "go.path.filepath.base",
                "go.bytes.equal", "go.unicode.utf8", "gokotlin.http",
            ),
            got,
        )
    }

    @Test
    fun `a qualified name in an expression ends at a call, a safe call or another selector`() {
        val got = qualified(
            """
            fun main() {
                println(go.path.filepath.base("a/b").length)
                val n = go.os.Args.size
                go.compress
                    .gzip.newReader(null)
                val s = go.strings?.toUpper
                val r = go.strconv::itoa
                val g = go.sort.sort<Int>(x)
                println("${'$'}{go.unicode.isUpper('A')}")
                val k = (go.time).second
                `go`.`sync`.Mutex()
                a.go.fmt.println(1)
                go { }
                go.math
            }
            """,
        )
        assertEquals(
            listOf(
                "go.path.filepath.base", "go.os.Args.size", "go.compress.gzip.newReader", "go.strings", "go.strconv", "go.sort.sort", "go.unicode.isUpper",
                "go.time", "go.sync.Mutex", "go.math",
            ),
            got,
        )
    }

    @Test
    fun `a type name is read from its qualifiers and ends at type arguments`() {
        val got = qualified(
            """
            class H(val r: go.net.http.Request?) : go.io.Writer {
                fun f(m: Map<String, go.time.Duration>): go.container.list.List<Int>.Element? = null
                fun g(x: Any) = x is go.bytes.Buffer
                @go.embed.Thing val e = 1
                fun h(): gokotlin.http.Handler? = null
            }
            """,
        )
        assertEquals(
            listOf("go.net.http.Request", "go.io.Writer", "go.time.Duration", "go.container.list.List", "go.bytes.Buffer", "go.embed.Thing", "gokotlin.http.Handler"),
            got,
        )
    }

    @Test
    fun `names in comments, KDoc and strings do not count`() {
        val got = SourceNames.of(
            """
            // see go.fmt.println and gokotlin.http.server
            /** [go.os.Args] */
            /* go.net.http.get */
            val s = "go.strings.toUpper ${'$'}go.x gokotlin.concurrent"
            val t = ${"\"\"\""}go.bytes.equal${"\"\"\""}
            """.trimIndent() + "\n",
        )
        assertEquals(emptyList<String>(), (got.imports + got.qualified).map { it.toString() })
    }

    @Test
    fun `the extensions are selected by their parsed names`() {
        val names = SourceNames.of(
            """
            import gokotlin.concurrent.group
            // gokotlin.http in a comment
            fun main() { gokotlin.nosuch.x() }
            """.trimIndent() + "\n",
        )
        assertEquals(listOf("concurrent"), ExtSources.usedBy(names).filter { it == "concurrent" || it == "http" })
        assertEquals(listOf("http"), ExtSources.usedBy(SourceNames.of("fun main() {\n    gokotlin.http.server(8080) { }\n}\n")))
    }

    @Test
    fun `a long chain and a broken file do not fail`() {
        val chain = "go.a" + ".b".repeat(5000)
        assertEquals(5002, SourceNames.of("val x = $chain\n").qualified.single().names.size)
        val deep = "val y = " + "(".repeat(300) + "go.fmt.x" + ")".repeat(300) + "\n"
        assertEquals(listOf("go.fmt.x"), SourceNames.of(deep).qualified.map { it.toString() })
        val broken = SourceNames.of("import go.fmt.println\nfun main( { go.os.\n")
        assertEquals(listOf("go.fmt.println"), broken.imports.map { it.toString() })
    }

    @Test
    fun `P-205 the positions are the directive's for an import and the root's for a qualified name`() {
        val got = SourceNames.of("package app\n\n  import go.fmt.println as p; import go.os.*\nfun main() {\n    val x = 1 + go\n        .strings.toUpper(\"a\")\n}\n")
        assertEquals(listOf("3:3 go.fmt.println as p false", "3:31 go.os as null true"), got.imports.map { "${it.line}:${it.column} $it as ${it.alias} ${it.allUnder}" })
        assertEquals(listOf("5:17 go.strings.toUpper"), got.qualified.map { "${it.line}:${it.column} $it" })
    }

    @Test
    fun `P-205 the package directive whatever its formatting`() {
        fun pkg(text: String) = SourceNames.of(text).packageName
        assertEquals("", pkg("fun main() {}\n"))
        assertEquals("app.store", pkg("package app.store\n"))
        assertEquals("app.store", pkg("/*\npackage not.this\n*/\n@file:Suppress(\"x\") package app.store // the store\n"))
        assertEquals("app.fun.x", pkg("  package app.`fun`\n    .x;\n"))
        assertEquals("app", pkg("// package nope\n/** package nope2 */\npackage app\n\nval s = \"\"\"\npackage nope3\n\"\"\"\n"))
    }

    @Test
    fun `P-205 fun main is a top-level function named main without receiver and type parameters`() {
        fun main(text: String) = SourceNames.of(text).declaresMain
        assertEquals(true, main("fun main() {}\n"))
        assertEquals(true, main("fun main(args: Array<String>) = println(args.size)\n"))
        assertEquals(true, main("suspend fun main() {}\n"))
        assertEquals(true, main("public fun main() {}\n"))
        assertEquals(true, main("@Suppress(\"x\") fun main() {}\n"))
        assertEquals(true, main("  fun `main`() {}\n"))
        assertEquals(true, main("package app\n\n/** the program */\nfun\nmain\n() {}\n"))
        assertEquals(false, main("fun mainly() {}\n"))
        assertEquals(false, main("fun String.main() {}\n"))
        assertEquals(false, main("fun <T> main() {}\n"))
        assertEquals(false, main("object O {\nfun main() {}\n}\n"))
        assertEquals(false, main("class C {\n    fun main() {}\n}\n"))
        assertEquals(false, main("fun run() {\n    fun main() {}\n}\n"))
        assertEquals(false, main("/*\nfun main() {}\n*/\nval s = \"\"\"\nfun main() {}\n\"\"\"\n"))
    }

    @Test
    fun `P-205 file annotations with their type, arguments and position`() {
        val got = SourceNames.of(
            "@file:GoBlankImport(\"time/tzdata\") // tz\n" +
                "@file:gokotlin.GoBlankImport(path = \"embed\") @file:GoBlankImport(\"\"\"modernc.org/sqlite\"\"\")\n" +
                "@file:[GoBlankImport(\"a\\u002Fb\") GoBuild(\"linux\")]\n" +
                "  @file:GoBlankImport(\"x${'$'}y\")\n" +
                "package app\n",
        ).fileAnnotations
        assertEquals(
            listOf(
                "1:1 GoBlankImport [null=time/tzdata]",
                "2:1 gokotlin.GoBlankImport [path=embed]",
                "2:46 GoBlankImport [null=modernc.org/sqlite]",
                "3:8 GoBlankImport [null=a/b]",
                "3:34 GoBuild [null=linux]",
                "4:3 GoBlankImport [null=null]",
            ),
            got.map { a -> "${a.line}:${a.column} ${a.type.joinToString(".")} " + a.arguments.joinToString(prefix = "[", postfix = "]") { "${it.name}=${it.string}" } },
        )
    }
}
