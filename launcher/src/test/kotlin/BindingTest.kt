import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P-253: the pieces of the native binding that do not need Go tools: the names of a source ([scanSource]), the literals and names of the stubs (as the JVM writes them), the
 * header of an extension source, and the writing of generated trees (P-188: an unchanged file is not written). P-260 (the JVM's stub generator is gone): the name table, the
 * packages a bind package names and the schema check, which were unit tests of the JVM generator. The binder with Go tools is BinderTest; the generator's output is tested by
 * compiler/driver/.../stubgen/StubGeneratorTest.kt through the hidden `gokt stub-gen`.
 */
class BindingTest : TempDirTest() {
    private fun names(list: List<ScanName>): List<String> = list.map { "${it.names.joinToString(".")}@${it.line}:${it.column}" }

    @Test
    fun `the imports with alias and star, the qualified names and their positions`() {
        val s = scanSource("package a\n\nimport go.net.http\nimport go.fmt as f\nimport go.os.*\n\nfun main() {\n    go.fmt.println(go.strings.toUpper(\"go.os.exit\"))\n}\n")
        assertEquals(listOf("go.net.http@3:1", "go.fmt@4:1", "go.os@5:1"), names(s.imports))
        assertEquals("f", s.imports[1].alias)
        assertTrue(s.imports[2].allUnder)
        assertEquals(listOf("go.fmt.println@8:5", "go.strings.toUpper@8:20"), names(s.qualified))
    }

    @Test
    fun `comments, strings and templates hold no names, the code of a template does`() {
        val s = scanSource("/* go.a /* go.b */ */ val x = \"go.c \$go \${go.fmt.sprint(1)}\" // go.d\nval y = \"\"\"go.e \${\"\${go.io.eof}\"}\"\"\"\n")
        assertEquals(listOf("go.fmt.sprint@1:43", "go.io.eof@2:22"), names(s.qualified))
    }

    @Test
    fun `a receiver type keeps its names, the declared name is dropped`() {
        val s = scanSource("fun go.net.http.Request.name(): String = \"\"\nval go.os.File.size get() = 0\nfun <T> go.sync.Map.load(k: T) = 0\n")
        assertEquals(listOf("go.net.http.Request@1:5", "go.os.File@2:5", "go.sync.Map@3:9"), names(s.qualified))
    }

    @Test
    fun `a name after a selector or a reference is not a root, columns count UTF-16 units`() {
        val s = scanSource("val a = x.go.fmt\nval b = x?.go.io\nval c = ::go\nval d = \"😀\" + go.fmt.sprint(1)\n")
        assertEquals(listOf("go.fmt.sprint@4:16"), names(s.qualified))
    }

    @Test
    fun `file annotations with their string arguments, single and bracketed`() {
        val s = scanSource("@file:GoBlankImport(\"embed\")\n@file:[gokotlin.GoBlankImport(path = \"net/http/pprof\") Suppress(\"x\")]\npackage a\n")
        assertEquals(3, s.fileAnnotations.size)
        val first = s.fileAnnotations[0]
        assertEquals(listOf("GoBlankImport"), first.type)
        assertEquals("embed", first.arguments.single().string)
        assertEquals(Pair(1, 1), Pair(first.line, first.column))
        val second = s.fileAnnotations[1]
        assertEquals(listOf("gokotlin", "GoBlankImport"), second.type)
        assertEquals("path", second.arguments.single().name)
        assertEquals(Pair(2, 8), Pair(second.line, second.column))
    }

    @Test
    fun `string literals and names of the stubs are the JVM's`() {
        assertEquals("\"a\\\"\\\\\\\$\\n\\u00e9\\ud83d\\ude00\"", kotlinString("a\"\\\$\né😀"))
        assertEquals("a\té\u0007A😀", goUnquote("\"a\\té\\a\\x41\\U0001F600\""))
        assertNull(goUnquote("`raw`"))
        assertEquals("i̇", jvmLowercase("İ"))
        assertEquals("οδος", jvmLowercase("ΟΔΟΣ"))
        assertEquals("`in`", stubEscape("in"))
        assertEquals(ULong.MAX_VALUE, "18446744073709551615".toULongOrNull())
        assertEquals(7uL, "+7".toULongOrNull())
        assertNull("18446744073709551616".toULongOrNull())
        assertNull("-1".toULongOrNull())
    }

    @Test
    fun `the Go packages of an extension header`() {
        assertEquals(listOf("net/http", "crypto/tls", "time"), extGoPackages("// gokt-ext-go: net/http crypto/tls,time\npackage gokotlin.http\n"))
        assertEquals(emptyList<String>(), extGoPackages("package x\n// gokt-ext: net/http\n"))
    }

    @Test
    fun `plain import paths for a batched go list`() {
        assertTrue(plainImportPath("github.com/a/b.v2"))
        assertFalse(plainImportPath("all"))
        assertFalse(plainImportPath("./x"))
        assertFalse(plainImportPath("a/.../b"))
        assertFalse(plainImportPath("-x"))
    }

    @Test
    fun `a generated tree is written by change and pruned`() {
        val dir = tempDir()
        val a = join(dir, "go", "a", "A.kt")
        val b = join(dir, "go", "b", "B.kt")
        assertTrue(writeIfChanged(a, "a"))
        assertTrue(writeIfChanged(b, "b"))
        assertFalse(writeIfChanged(a, "a"))
        assertTrue(writeIfChanged(a, "a2"))
        assertEquals("a2", readText(a))
        pruneTree(join(dir, "go"), listOf(a), true)
        assertTrue(exists(a))
        assertFalse(exists(join(dir, "go", "b")))
        pruneTree(join(dir, "go"), emptyList(), true)
        assertFalse(exists(join(dir, "go")))
    }

    @Test
    fun `lowerCamel table`() {
        val cases = listOf(
            Pair("Get", "get"), Pair("ServeHTTP", "serveHTTP"), Pair("URL", "url"), Pair("HTTPServer", "httpServer"), Pair("ID", "id"), Pair("X509Cert", "x509Cert"),
            Pair("a", "a"), Pair("", ""),
            // P-431 (EV-001): a run of capitals followed only by digits is one word
            Pair("RGBA8", "rgba8"), Pair("RGB8", "rgb8"), Pair("HTTP2Server", "http2Server"), Pair("SHA256Sum", "sha256Sum"),
            Pair("X509KeyPair", "x509KeyPair"), Pair("UTF8Valid", "utf8Valid"), Pair("Int64", "int64"), Pair("IPv4", "iPv4"),
            Pair("SHA256", "sha256"), Pair("HTTP2", "http2"), Pair("ServeHTTP2", "serveHTTP2"), Pair("A2b", "a2b"),
        )
        for (c in cases) assertEquals(c.second, stubLowerCamel(c.first), c.first)
    }

    private fun named(n: String, pkg: String): String = "{\"kind\":\"named\",\"name\":\"$n\",\"pkg\":\"$pkg\"}"

    private fun bindPackageJson(path: String, types: String, funcs: String, schema: Int = 1): String =
        "{\"schemaVersion\":$schema,\"path\":\"$path\",\"name\":\"${path.substringAfterLast("/")}\",\"module\":\"std\",\"moduleVersion\":\"\",\"goVersion\":\"go1.27\"," +
            "\"types\":[$types],\"funcs\":[$funcs],\"values\":[]}"

    @Test
    fun `a package names the packages of its exported API once, not itself`() {
        val types = "{\"name\":\"T\",\"kind\":\"struct\",\"fields\":[{\"name\":\"U\",\"type\":{\"kind\":\"pointer\",\"elem\":${named("URL", "net/url")}},\"embedded\":false}," +
            "{\"name\":\"Self\",\"type\":{\"kind\":\"pointer\",\"elem\":${named("T", "p")}},\"embedded\":false}]}"
        val funcs = "{\"name\":\"F\",\"variadic\":false,\"params\":[{\"name\":\"c\",\"type\":${named("Conn", "net")}}," +
            "{\"name\":\"e\",\"type\":{\"kind\":\"func\",\"params\":[{\"name\":\"x\",\"type\":${named("Time", "time")}}],\"results\":[]}}]," +
            "\"results\":[{\"name\":\"\",\"type\":{\"kind\":\"slice\",\"elem\":${named("X", "a/b")}}}]}"
        assertEquals(listOf("a/b", "net", "net/url", "time"), referencedPackagesOf(parseBindPackage(bindPackageJson("p", types, funcs))))
    }

    private fun ptr(n: String, pkg: String): String = "{\"kind\":\"pointer\",\"elem\":${named(n, pkg)}}"

    private fun result(type: String): String = "{\"name\":\"\",\"type\":$type}"

    private fun errorResult(): String = "{\"name\":\"\",\"type\":{\"kind\":\"named\",\"name\":\"error\",\"pkg\":\"\"}}"

    private fun func(name: String, results: String, doc: String = ""): String = "{\"name\":\"$name\",\"variadic\":false,\"doc\":\"$doc\",\"params\":[],\"results\":[$results]}"

    private fun method(name: String, results: String, doc: String = ""): String =
        "{\"name\":\"$name\",\"pointerRecv\":true,\"variadic\":false,\"doc\":\"$doc\",\"params\":[],\"results\":[$results]}"

    private fun structType(name: String, methods: String): String = "{\"name\":\"$name\",\"kind\":\"struct\",\"fields\":[],\"methods\":[$methods]}"

    /** The declarations `fun <name>(...): <type>` (the type is not nullable) of a stub. */
    private fun declared(stub: String, name: String, type: String): Int = stub.lines().count { it.contains("fun $name(") && it.trimEnd().endsWith("): $type") }

    /** The stub of [path] without its qualifier object (P-295), which repeats the package's functions, variables and constants. */
    private fun stubOf(files: List<StubFile>, path: String): String = files.single { it.path == "go/$path.kt" }.text.substringBefore("\n/** The members of the qualifier ")

    @Test
    fun `the P-278 defaults make the results of slog and sql non-null in the stubs`() {
        val slog = parseBindPackage(bindPackageJson("log/slog", structType("Logger", "") + "," + structType("JSONHandler", "") + "," + structType("TextHandler", ""),
            func("New", result(ptr("Logger", "log/slog")), "New creates a new Logger with the given non-nil Handler.") + "," +
                func("NewJSONHandler", result(ptr("JSONHandler", "log/slog")), "If opts is nil, the default options are used.") + "," +
                func("NewTextHandler", result(ptr("TextHandler", "log/slog")), "If opts is nil, the default options are used.")))
        val begin = method("BeginTx", result(ptr("Tx", "database/sql")) + "," + errorResult(), "opts may be nil if defaults should be used.")
        val row = result(ptr("Row", "database/sql"))
        val sql = parseBindPackage(bindPackageJson("database/sql",
            structType("DB", begin + "," + method("QueryRow", row) + "," + method("QueryRowContext", row)) + "," +
                structType("Conn", begin + "," + method("QueryRowContext", row)) + "," +
                structType("Tx", method("QueryRow", row) + "," + method("QueryRowContext", row)) + "," + structType("Row", ""), ""))
        val warnings = ArrayList<String>()
        val files = generateStubs(listOf(slog, sql), emptyList()) { warnings.add(it) }
        assertEquals(emptyList(), warnings)
        val s = stubOf(files, "log/slog")
        assertEquals(1, declared(s, "new", "Logger"), s)
        assertEquals(1, declared(s, "newJSONHandler", "JSONHandler"), s)
        assertEquals(1, declared(s, "newTextHandler", "TextHandler"), s)
        val d = stubOf(files, "database/sql")
        assertEquals(2, declared(d, "beginTx", "Tx"), d)
        assertEquals(2, declared(d, "queryRow", "Row"), d)
        assertEquals(3, declared(d, "queryRowContext", "Row"), d)
        assertFalse(d.contains("): Tx?") || d.contains("): Row?"), d)
    }

    @Test
    fun `a bind nonNull symbol of a package only the tests import is not said on a build, a misspelt one still is (P-266)`() {
        val tests = "{\"name\":\"Load\",\"variadic\":false,\"params\":[],\"results\":[{\"name\":\"\",\"type\":{\"kind\":\"pointer\",\"elem\":${named("T", "example.com/tests")}}}]}"
        val symbols = listOf("example.com/tests.Load", "example.com/tets.Load", "strings.Nope")
        val warnings = ArrayList<String>()
        // the sources bind strings alone: the test package is not bound, a misspelt package is bound by no source either
        generateStubs(listOf(parseBindPackage(bindPackageJson("strings", "", ""))), symbols) { warnings.add(it) }
        val shown = warnings.filterNot { nonNullTestOnly(it, listOf("example.com/tests")) }
        assertEquals(listOf("bind.nonNull: 'example.com/tets.Load' $NON_NULL_UNBOUND (ignored)", "bind.nonNull: 'strings.Nope' is not a function or variable of strings (ignored)"), shown)
        // a build of the tests binds the package: the symbol is listed and no warning is made
        val bound = ArrayList<String>()
        generateStubs(listOf(parseBindPackage(bindPackageJson("example.com/tests", "", tests))), listOf("example.com/tests.Load")) { bound.add(it) }
        assertEquals(emptyList(), bound)
    }

    @Test
    fun `P-297 the additionalData of cipher AEAD Seal and Open takes null, the other byte parameters of interface methods do not`() {
        val bytes = "{\"kind\":\"slice\",\"elem\":{\"kind\":\"basic\",\"name\":\"uint8\"}}"
        fun param(n: String) = "{\"name\":\"$n\",\"type\":$bytes}"
        fun imethod(name: String, params: String, results: String, doc: String = "") =
            "{\"name\":\"$name\",\"pointerRecv\":false,\"variadic\":false,\"doc\":\"$doc\",\"params\":[$params],\"results\":[$results]}"
        val seal = imethod("Seal", listOf("dst", "nonce", "plaintext", "additionalData").joinToString(",") { param(it) }, result(bytes), "Seal encrypts and authenticates plaintext, and appends the result to dst.")
        val open = imethod("Open", listOf("dst", "nonce", "ciphertext", "additionalData").joinToString(",") { param(it) }, result(bytes) + "," + errorResult(), "Open decrypts and authenticates ciphertext, and appends the result to dst.")
        val write = imethod("Write", param("p"), errorResult())
        val aead = parseBindPackage(bindPackageJson("crypto/cipher", "{\"name\":\"AEAD\",\"kind\":\"interface\",\"methods\":[$seal,$open]}", ""))
        val writer = parseBindPackage(bindPackageJson("io", "{\"name\":\"Writer\",\"kind\":\"interface\",\"methods\":[$write]}", ""))
        val files = generateStubs(listOf(aead, writer), emptyList()) { }
        val c = stubOf(files, "crypto/cipher")
        assertTrue(c.contains("fun seal(dst: ByteArray?, nonce: ByteArray, plaintext: ByteArray, additionalData: ByteArray?)"), c)
        assertTrue(c.contains("fun open(dst: ByteArray?, nonce: ByteArray, ciphertext: ByteArray, additionalData: ByteArray?)"), c)
        assertTrue(c.contains("AEAD.openResult(dst: ByteArray?, nonce: ByteArray, ciphertext: ByteArray, additionalData: ByteArray?)"), c)
        val w = stubOf(files, "io")
        assertTrue(w.contains("fun write(p: ByteArray)"), w)
    }

    @Test
    fun `a bind file of another schema version is refused`() {
        val e = assertFailsWith<StubGenException> { parseBindPackage(bindPackageJson("p", "", "", 2)) }
        assertTrue(e.message!!.contains("schema version 2"), e.message)
    }
}
