package gokotlin.driver.stubgen

import gokotlin.driver.NativeStubs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * One test per row of the mapping table (docs/spec/06-go-interop.md#stub-mapping, plan S5.3) over small bind JSON documents, plus the omitted-API and keyword cases.
 * P-260: the generator under test is the native `gokt`'s (launcher/src/main/kotlin/StubGen.kt, through its hidden `gokt stub-gen`, [NativeStubs.generate]); the JVM generator
 * these cases were written for is gone. [StubGenerator] below keeps its call shapes. The name table, the referenced packages and the bind JSON model are unit tests of the
 * launcher (launcher/src/test/kotlin/BindingTest.kt).
 */
class StubGeneratorTest {
    /** One generated stub file: [path] relative to the bindings root (`go/net/http.kt`), [text] its content. */
    private class StubFile(val path: String, val text: String)

    /** The old JVM entry points over the native generator: bind JSON texts in, stub files out (any input order); or bind JSON files in, the stubs written below a directory. */
    private object StubGenerator {
        fun generate(packages: List<String>, nonNull: List<String> = emptyList(), qualifiers: List<String> = emptyList(), warn: (String) -> Unit = {}): List<StubFile> {
            val dir = Files.createTempDirectory("gokt-stub-gen")
            try {
                val json = packages.mapIndexed { i, text -> dir.resolve("json/p%03d.json".format(i)).also { Files.createDirectories(it.parent); Files.writeString(it, text) } }
                val out = dir.resolve("out")
                val r = NativeStubs.generate(json, out, nonNull, qualifiers)
                r.warnings.forEach(warn)
                return r.files.map { StubFile(out.relativize(it).toString().replace('\\', '/'), Files.readString(it)) }
            } finally {
                dir.toFile().deleteRecursively()
            }
        }

        fun generate(files: List<Path>, outDir: Path, nonNull: List<String> = emptyList(), qualifiers: List<String> = emptyList(), warn: (String) -> Unit = {}): List<Path> =
            NativeStubs.generate(files, outDir, nonNull, qualifiers).also { it.warnings.forEach(warn) }.files
    }

    // ------------------------------------------------------------ bind JSON builders

    private fun basic(n: String) = """{"kind":"basic","name":"$n"}"""
    private val int = basic("int")
    private val string = basic("string")
    private val error = """{"kind":"named","name":"error"}"""
    private val any = """{"kind":"named","name":"any"}"""
    private fun named(n: String, pkg: String, args: String = "") = """{"kind":"named","name":"$n","pkg":"$pkg"${if (args.isEmpty()) "" else ""","args":[$args]"""}}"""
    private fun ptr(e: String) = """{"kind":"pointer","elem":$e}"""
    private fun slice(e: String) = """{"kind":"slice","elem":$e}"""
    private fun map(k: String, v: String) = """{"kind":"map","key":$k,"elem":$v}"""
    private fun chan(dir: String, e: String) = """{"kind":"chan","dir":"$dir","elem":$e}"""
    private fun func(params: String = "", results: String = "") = """{"kind":"func","params":[$params],"results":[$results]}"""
    private fun p(name: String, type: String) = """{"name":"$name","type":$type}"""
    private fun fn(name: String, params: String = "", results: String = "", variadic: Boolean = false, doc: String = "", tparams: String = "") =
        """{"name":"$name","variadic":$variadic,"doc":${q(doc)},"typeParams":[$tparams],"params":[$params],"results":[$results]}"""
    private fun method(name: String, params: String = "", results: String = "", ptrRecv: Boolean = false, variadic: Boolean = false, doc: String = "", tparams: String = "") =
        """{"name":"$name","pointerRecv":$ptrRecv,"variadic":$variadic,"doc":${q(doc)},"typeParams":[$tparams],"params":[$params],"results":[$results]}"""
    private fun field(name: String, type: String, embedded: Boolean = false) = """{"name":"$name","type":$type,"embedded":$embedded}"""
    private fun struct(name: String, fields: String = "", methods: String = "", impl: String = "", doc: String = "", tparams: String = "") =
        """{"name":"$name","kind":"struct","doc":${q(doc)},"typeParams":[$tparams],"fields":[$fields],"methods":[$methods],"implements":[$impl]}"""
    private fun iface(name: String, methods: String = "", impl: String = "") =
        """{"name":"$name","kind":"interface","underlying":{"kind":"interface"},"methods":[$methods],"implements":[$impl]}"""
    private fun namedType(name: String, underlying: String, methods: String = "", impl: String = "") =
        """{"name":"$name","kind":"named","underlying":$underlying,"methods":[$methods],"implements":[$impl]}"""
    private fun const(name: String, type: String, value: String, doc: String = "") = """{"name":"$name","kind":"const","type":$type,"constValue":${q(value)},"doc":${q(doc)}}"""
    private fun variable(name: String, type: String) = """{"name":"$name","kind":"var","type":$type}"""
    private fun impl(iface: String) = """{"iface":"$iface","viaPointer":false}"""
    /** The type declaration [type] with the lines [lines] of `methodSet` (P-540), as bind writes them. */
    private fun methodSet(type: String, vararg lines: String) = type.dropLast(1) + ""","methodSet":[${lines.joinToString(",") { q(it) }}]}"""
    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    private fun pkg(path: String, types: String = "", funcs: String = "", values: String = "", module: String = "std") =
        """{"schemaVersion":1,"path":"$path","name":"${path.substringAfterLast('/')}","module":"$module","moduleVersion":"","goVersion":"go1.27","types":[$types],"funcs":[$funcs],"values":[$values]}"""

    private fun gen(vararg docs: String, qualifiers: List<String> = emptyList()): Map<String, String> =
        StubGenerator.generate(docs.toList(), qualifiers = qualifiers).associate { it.path to it.text }

    private fun one(path: String, types: String = "", funcs: String = "", values: String = "", module: String = "std"): String =
        gen(pkg(path, types, funcs, values, module)).getValue("go/$path.kt")

    private fun assertHas(text: String, vararg lines: String) { for (l in lines) assertTrue(text.contains(l), "missing: $l\n--- in ---\n$text") }
    private fun assertLacks(text: String, vararg lines: String) { for (l in lines) assertFalse(text.contains(l), "unexpected: $l\n--- in ---\n$text") }

    // ------------------------------------------------------------ the files on disk (P-188)

    @Test fun `P-188 generating again writes no unchanged stub, rewrites a changed one and removes the stub of a package that is gone`(@TempDir dir: Path) {
        fun json(name: String, text: String) = dir.resolve("json/$name.json").also { Files.createDirectories(it.parent); Files.writeString(it, text) }
        val out = dir.resolve("bindings")
        val strings = json("strings", pkg("strings", funcs = fn("ToUpper", p("s", string), p("", string))))
        val hex = json("hex", pkg("encoding/hex", funcs = fn("EncodeToString", p("src", slice(basic("byte"))), p("", string))))
        val first = StubGenerator.generate(listOf(strings, hex), out)
        assertEquals(listOf(out.resolve("go/encoding/hex.kt"), out.resolve("go/strings.kt")), first)
        val old = java.nio.file.attribute.FileTime.fromMillis(1_000_000L)
        first.forEach { Files.setLastModifiedTime(it, old) }

        assertEquals(first, StubGenerator.generate(listOf(strings, hex), out))
        first.forEach { assertEquals(old, Files.getLastModifiedTime(it), "$it was written again") }

        val changed = json("strings", pkg("strings", funcs = fn("ToUpper", p("s", string), p("", string)) + "," + fn("ToLower", p("s", string), p("", string))))
        assertEquals(listOf(out.resolve("go/strings.kt")), StubGenerator.generate(listOf(changed), out))
        assertTrue(Files.getLastModifiedTime(out.resolve("go/strings.kt")) != old && Files.readString(out.resolve("go/strings.kt")).contains("fun toLower("))
        assertFalse(Files.exists(out.resolve("go/encoding")), "the stub of encoding/hex and its empty directory are gone")
    }

    // ------------------------------------------------------------ packages and names

    @Test fun `package net-http is package go-net-http and the file is go-net-http-kt`() {
        val files = gen(pkg("net/http", funcs = fn("Get")))
        assertEquals(listOf("go/net/http.kt"), files.keys.toList())
        assertHas(files.getValue("go/net/http.kt"), "package go.net.http\n")
    }

    @Test fun `P-295 a package with functions, variables or constants is a qualifier, its object in its own file and the typealias in the package above`() {
        val files = gen(
            pkg(
                "crypto/sha256",
                types = struct("Digest"),
                funcs = fn("New", results = p("", named("Digest", "crypto/sha256"))) + "," + fn("Parse", params = p("s", string), results = p("", int) + "," + p("", error)) + "," +
                    fn("ToString", results = p("", string)),
                values = const("Size", int, "32") + "," + variable("Mode", int),
            ),
            qualifiers = listOf("crypto/sha256"),
        )
        assertEquals(listOf("go/crypto/sha256.kt", "go/crypto/sha256@qualifier.kt"), files.keys.toList())
        val own = files.getValue("go/crypto/sha256.kt")
        assertHas(
            own,
            "\"PACKAGE_CONFLICTS_WITH_CLASSIFIER\", \"WRONG_INITIALIZER_OF_EXTERNAL_DECLARATION\", \"WRONG_EXTERNAL_DECLARATION\", \"PARAMETER_NAME_CHANGED_ON_OVERRIDE\", \"DIFFERENT_NAMES_FOR_THE_SAME_PARAMETER_IN_SUPERTYPES\", \"VIRTUAL_MEMBER_HIDDEN\")\npackage go.crypto.sha256\n",
            "@gokotlin.GoName(pkg = \"crypto/sha256\", recv = \"package\")\npublic external object `package` {\n",
            // the members are the top-level text, without `external`, in the same file (so `Digest` is this package's)
            "    @gokotlin.GoName(name = \"New\", pkg = \"crypto/sha256\", results = 1",
            "    public fun new(): Digest",
            "    public fun parse(s: String): Int\n",
            "    public fun parseResult(s: String): Result<Int>\n",
            "    public const val Size: Int = 32\n",
            "    public var mode: Int\n",
        )
        // a member named like one of Any would hide it: only the import by name reaches it
        assertHas(own, "public external fun toString(): String")
        assertLacks(own, "    public fun toString(")
        val qualifier = files.getValue("go/crypto/sha256@qualifier.kt")
        assertHas(qualifier, "package go.crypto\n", "public typealias sha256 = go.crypto.sha256.`package`\n")
    }

    @Test fun `P-295 no qualifier for a package of types only, a name go, or a name that the package above declares`() {
        val files = gen(
            pkg("hash", types = iface("Hash", method("Sum", p("b", slice(basic("byte"))), p("", slice(basic("byte")))))),
            pkg("example.com/go", funcs = fn("Run")),
            pkg("example.com/p", funcs = fn("Sub"), types = struct("Q")),
            pkg("example.com/p/sub", funcs = fn("Run")),
            pkg("example.com/p/Q", funcs = fn("Run")),
            pkg("example.com/p/fine", funcs = fn("Run")),
            // P-303: every one of them imported as a qualifier; the rules above still decide
            qualifiers = listOf("hash", "example.com/go", "example.com/p", "example.com/p/sub", "example.com/p/Q", "example.com/p/fine"),
        )
        assertEquals(
            listOf(
                "go/example.com/go.kt", "go/example.com/p.kt", "go/example.com/p/Q.kt", "go/example.com/p/fine.kt", "go/example.com/p/fine@qualifier.kt",
                "go/example.com/p/sub.kt", "go/example.com/p@qualifier.kt", "go/hash.kt",
            ),
            files.keys.toList(),
        )
        // `sub` is a function of example.com/p, `Q` its type: the qualifiers would clash
        assertLacks(files.getValue("go/example.com/p/sub.kt"), "object `package`")
        assertLacks(files.getValue("go/example.com/p/Q.kt"), "object `package`")
        assertLacks(files.getValue("go/hash.kt"), "object `package`")
        assertHas(files.getValue("go/example.com/p/fine@qualifier.kt"), "package go.example.com.p\n", "public typealias fine = go.example.com.p.fine.`package`\n")
    }

    @Test fun `P-303 without a qualifier import no package gets the qualifier object or file, with one only that package does`() {
        val sha = pkg("crypto/sha256", funcs = fn("New", results = p("", int)), values = const("Size", int, "32"))
        val json = pkg("encoding/json", funcs = fn("Marshal", params = p("v", any), results = p("", slice(basic("byte"))) + "," + p("", error)))
        val strings = pkg("strings", funcs = fn("ToUpper", p("s", string), p("", string)))
        val none = gen(sha, json, strings)
        assertEquals(listOf("go/crypto/sha256.kt", "go/encoding/json.kt", "go/strings.kt"), none.keys.toList())
        for (text in none.values) assertLacks(text, "object `package`", "recv = \"package\"")

        val one = gen(sha, json, strings, qualifiers = listOf("crypto/sha256"))
        assertEquals(listOf("go/crypto/sha256.kt", "go/crypto/sha256@qualifier.kt", "go/encoding/json.kt", "go/strings.kt"), one.keys.toList())
        assertHas(one.getValue("go/crypto/sha256.kt"), "@gokotlin.GoName(pkg = \"crypto/sha256\", recv = \"package\")\npublic external object `package` {\n")
        assertHas(one.getValue("go/crypto/sha256@qualifier.kt"), "package go.crypto\n", "public typealias sha256 = go.crypto.sha256.`package`\n")
        assertLacks(one.getValue("go/encoding/json.kt"), "object `package`")
        assertLacks(one.getValue("go/strings.kt"), "object `package`")
        // the other stubs are byte for byte the ones without the import; the package's own file only gains the object at its end
        assertEquals(none.getValue("go/encoding/json.kt"), one.getValue("go/encoding/json.kt"))
        assertEquals(none.getValue("go/strings.kt"), one.getValue("go/strings.kt"))
        assertTrue(one.getValue("go/crypto/sha256.kt").startsWith(none.getValue("go/crypto/sha256.kt").trimEnd('\n')))
        // a qualifier of a package that is not bound is ignored
        assertEquals(none, gen(sha, json, strings, qualifiers = listOf("net/http")))
    }

    @Test fun `P-303 adding a qualifier writes its file and the object, removing it drops both, the other stubs are not written again`(@TempDir dir: Path) {
        fun json(name: String, text: String) = dir.resolve("json/$name.json").also { Files.createDirectories(it.parent); Files.writeString(it, text) }
        val out = dir.resolve("bindings")
        val strings = json("strings", pkg("strings", funcs = fn("ToUpper", p("s", string), p("", string))))
        val hex = json("hex", pkg("encoding/hex", funcs = fn("EncodeToString", p("src", slice(basic("byte"))), p("", string))))
        val first = StubGenerator.generate(listOf(strings, hex), out)
        val old = java.nio.file.attribute.FileTime.fromMillis(1_000_000L)
        first.forEach { Files.setLastModifiedTime(it, old) }

        val with = StubGenerator.generate(listOf(strings, hex), out, qualifiers = listOf("encoding/hex"))
        assertEquals(listOf("go/encoding/hex.kt", "go/encoding/hex@qualifier.kt", "go/strings.kt").map { out.resolve(it) }, with)
        assertEquals(old, Files.getLastModifiedTime(out.resolve("go/strings.kt")), "strings.kt was written again")
        assertTrue(Files.readString(out.resolve("go/encoding/hex.kt")).contains("object `package`"))

        val without = StubGenerator.generate(listOf(strings, hex), out)
        assertEquals(first, without)
        assertFalse(Files.exists(out.resolve("go/encoding/hex@qualifier.kt")), "the qualifier file is gone")
        assertFalse(Files.readString(out.resolve("go/encoding/hex.kt")).contains("object `package`"))
    }

    @Test fun `a module path keeps its dots and a segment that is a Kotlin keyword is escaped`() {
        assertHas(one("github.com/google/uuid", module = "github.com/google/uuid"), "package go.github.com.google.uuid\n")
        assertHas(one("x/in/gopkg.in/yaml.v3"), "package go.x.`in`.gopkg.`in`.yaml.v3\n")
    }

    @Test fun `functions are lowerCamel and types stay`() {
        val text = one("p", types = struct("HTTPServer"), funcs = fn("ListenAndServe") + "," + fn("ServeHTTP") + "," + fn("URL") + "," + fn("NewRequest"))
        assertHas(text, "public external class HTTPServer", "fun listenAndServe()", "fun serveHTTP()", "fun url()", "fun newRequest()")
    }

    // P-260: the lowerCamel table is a unit test of the launcher (BindingTest, `stubLowerCamel`)

    @Test fun `Go keywords and Kotlin keywords are escaped with backticks`() {
        val text = one("p", funcs = fn("In", params = p("val", int) + "," + p("object", string) + "," + p("fun", int)) + "," + fn("Fun") + "," + fn("Is"))
        assertHas(text, "fun `in`(`val`: Int, `object`: String, `fun`: Int)", "fun `fun`()", "fun `is`()")
    }

    @Test fun `blank and repeated parameter names get positional names`() {
        val text = one("p", funcs = fn("F", params = p("", int) + "," + p("_", int) + "," + p("x", int) + "," + p("x", int)))
        assertHas(text, "fun f(p0: Int, p1: Int, x: Int, x_: Int)")
    }

    // ------------------------------------------------------------ conversions for the call codegen (S5-07)

    private fun annotationOf(text: String, decl: String): String = text.lines().let { lines -> lines[lines.indexOfFirst { it.contains(decl) } - 1] }

    @Test fun `a type that Kotlin holds differently names its conversion in the annotation`() {
        val point = struct("Point", fields = field("X", int))
        val text = one(
            "p", types = point + "," + iface("Reader") + "," + namedType("Mode", basic("uint32")),
            funcs = listOf(
                fn("Bytes", params = p("b", slice(basic("byte"))), results = p("", slice(basic("byte")))),
                fn("Wide", params = p("a", basic("int32")) + "," + p("b", basic("uint64")) + "," + p("c", basic("uint8")), results = p("", basic("uint32"))),
                fn("ByValue", params = p("pt", named("Point", "p")) + "," + p("q", ptr(named("Point", "p"))), results = p("", named("Point", "p"))),
                fn("Err", params = p("e", error), results = p("", error) + "," + p("", error)),
                fn("Plain", params = p("s", string) + "," + p("n", int) + "," + p("r", named("Reader", "p")) + "," + p("m", named("Mode", "p")), results = p("", slice(string))),
                fn("Vary", params = p("fmt", string) + "," + p("args", slice(basic("int32"))), variadic = true),
                fn("Nested", params = p("a", slice(slice(basic("byte")))) + "," + p("f", func(results = p("", int) + "," + p("", error))) + "," + p("g", func(params = p("", int)))),
            ).joinToString(","),
        )
        assertHas(
            text,
            "@gokotlin.GoName(name = \"Bytes\", pkg = \"p\", results = 1, params = \"bytes\", returns = \"bytes\")",
            "@gokotlin.GoName(name = \"Wide\", pkg = \"p\", results = 1, params = \"int32,,\", returns = \"uint32\")",
            "@gokotlin.GoName(name = \"ByValue\", pkg = \"p\", results = 1, params = \"val,\", returns = \"val\")",
            "@gokotlin.GoName(name = \"Vary\", pkg = \"p\", params = \",int32\")",
            "@gokotlin.GoName(name = \"Nested\", pkg = \"p\", params = \"bytes2,fn:>;error,\")",
        )
        // `error` is a GoError? in Kotlin: the parameter and a result that is not the last one are converted, the last one is the exception
        assertHas(text, "@gokotlin.GoName(name = \"Err\", pkg = \"p\", error = true, results = 1, params = \"error\", returns = \"error\")")
        // what needs no conversion has none: the same Go type on both sides, an interface, a named non-struct type
        assertHas(text, "@gokotlin.GoName(name = \"Plain\", pkg = \"p\", results = 1)")
        assertHas(text, "@gokotlin.GoName(name = \"Mode\", pkg = \"p\", recv = \"value\", underlying = \"uint32\")", "@gokotlin.GoName(name = \"Point\", pkg = \"p\")")
        assertLacks(annotationOf(text, "fun plain("), "params")
    }

    @Test fun `a defined number, string or bool type names its underlying type (P-472)`() {
        val text = one("under", types = namedType("Wait", basic("int64")) + "," + namedType("Name", basic("string")) + "," + namedType("On", basic("bool")) + "," + namedType("Rate", basic("float32")) + "," + struct("Point"))
        assertHas(
            text,
            "@gokotlin.GoName(name = \"Wait\", pkg = \"under\", recv = \"value\", underlying = \"int64\")", "@gokotlin.GoName(name = \"Name\", pkg = \"under\", recv = \"value\", underlying = \"string\")",
            "@gokotlin.GoName(name = \"On\", pkg = \"under\", recv = \"value\", underlying = \"bool\")", "@gokotlin.GoName(name = \"Rate\", pkg = \"under\", recv = \"value\", underlying = \"float32\")",
            "@gokotlin.GoName(name = \"Point\", pkg = \"under\")",
        )
    }

    @Test fun `the numbers of a named integer type are kotlin-Int and kotlin-Long also in a package with a Go type Int`() {
        val text = one("big", types = struct("Int", fields = field("V", int)) + "," + namedType("Word", basic("uint")))
        assertHas(
            text,
            "public constructor(value: kotlin.Int)", "public constructor(value: kotlin.Long)", "public fun toInt(): kotlin.Int", "public fun toLong(): kotlin.Long",
            "public operator fun times(n: kotlin.Int): Word", "public operator fun div(n: kotlin.Long): Word",
            "public operator fun compareTo(other: Word): kotlin.Int", "public infix fun shl(bitCount: kotlin.Int): Word",
        )
    }

    @Test fun `a defined string or bool type is made from its Kotlin value and read back (P-571)`() {
        val text = one("text", types = namedType("Name", basic("string")) + "," + namedType("On", basic("bool")) + "," + struct("Point"))
        assertHas(
            text,
            "@gokotlin.GoName(recv = \"convert\")\n    public constructor(value: kotlin.String)", "@gokotlin.GoName(recv = \"convert\")\n    public fun toPlainString(): kotlin.String",
            "@gokotlin.GoName(recv = \"convert\")\n    public constructor(value: kotlin.Boolean)", "@gokotlin.GoName(recv = \"convert\")\n    public fun toBoolean(): kotlin.Boolean",
        )
    }

    @Test fun `a field and a variable carry the conversion of their type`() {
        val text = one("p", types = struct("T", fields = field("Data", slice(basic("byte"))) + "," + field("Inner", named("T", "p")) + "," + field("N", basic("uint32"))), values = variable("Buf", slice(basic("byte"))))
        assertHas(
            text,
            "@gokotlin.GoName(name = \"Data\", returns = \"bytes\")\n    public var data",
            "@gokotlin.GoName(name = \"Inner\", returns = \"val\")\n    public var inner",
            "@gokotlin.GoName(name = \"N\", returns = \"uint32\")\n    public var n",
            "@gokotlin.GoName(name = \"Buf\", pkg = \"p\", returns = \"bytes\")\npublic external var buf",
        )
    }

    @Test fun `the smallest integer of a width is a constant that a Kotlin literal can write`() {
        val text = one("p", values = const("MinI32", basic("untyped int"), "-2147483648") + "," + const("MinI64", basic("untyped int"), "-9223372036854775808"))
        assertHas(text, "const val MinI32: Int = -2147483647 - 1", "const val MinI64: Long = -9223372036854775807 - 1")
    }

    // ------------------------------------------------------------ results

    @Test fun `P-127 a single pointer result of the package is non-null by signature, not by name`() {
        val re = p("", ptr(named("Regexp", "regexp")))
        val text = one(
            "regexp", types = struct("Regexp"),
            funcs = listOf(
                fn("MustCompile", p("str", string), re),
                fn("NewReplacer", p("s", string), re),
                fn("Compile", p("expr", string), re + "," + p("", error)),
                fn("NewFile", p("fd", int), re, doc = "NewFile returns a new File ... or nil if fd is not a valid file descriptor."),
            ).joinToString(","),
        )
        assertHas(text, "fun mustCompile(str: String): Regexp\n", "fun newReplacer(s: String): Regexp\n", "fun newFile(fd: Int): Regexp?")
        assertLacks(text, "fun mustCompile(str: String): Regexp?")
    }

    @Test fun `no result and one result`() {
        val text = one("p", funcs = fn("A") + "," + fn("B", results = p("", string)))
        assertHas(text, "public external fun a()\n", "public external fun b(): String")
        assertLacks(text, "aResult", "bResult")
    }

    @Test fun `R and error is a throwing function and an fResult twin`() {
        val text = one("p", funcs = fn("ReadFile", params = p("name", string), results = p("", slice(basic("byte"))) + "," + p("", error)))
        assertHas(
            text,
            "@gokotlin.GoName(name = \"ReadFile\", pkg = \"p\", error = true, results = 1, returns = \"bytes\")\npublic external fun readFile(name: String): ByteArray",
            "@gokotlin.GoName(name = \"ReadFile\", pkg = \"p\", error = true, asResult = true, results = 1, returns = \"bytes\")\npublic external fun readFileResult(name: String): Result<ByteArray>",
        )
    }

    @Test fun `error only is Unit and throws`() {
        val text = one("p", funcs = fn("Close", results = p("", error)))
        assertHas(text, "error = true)\npublic external fun close()\n", "public external fun closeResult(): Result<Unit>")
    }

    @Test fun `A and B is a Pair, A B and error is a throwing Pair`() {
        val text = one("p", funcs = fn("Cut", results = p("", string) + "," + p("", int)) + "," + fn("Lookup", results = p("", string) + "," + p("", int) + "," + p("", error)))
        assertHas(
            text, "public external fun cut(): Pair<String, Int>\n",
            "public external fun lookup(): Pair<String, Int>\n", "public external fun lookupResult(): Result<Pair<String, Int>>",
        )
    }

    @Test fun `three results are a Triple and more are omitted with a comment`() {
        val three = p("", int) + "," + p("", int) + "," + p("", int)
        val text = one("p", funcs = fn("Three", results = three) + "," + fn("Four", results = three + "," + p("", int)))
        assertHas(text, "fun three(): Triple<Int, Int, Int>", "// omitted: func Four: 4 results (Kotlin has Pair and Triple)")
        assertLacks(text, "fun four")
    }

    // ------------------------------------------------------------ pointers, structs, embedding

    @Test fun `a pointer parameter, result and field are nullable, a pointer inside another type is not`() {
        val req = named("Request", "p")
        val text = one(
            "p", types = struct("Request", fields = field("Next", ptr(req)) + "," + field("Method", string)),
            funcs = fn("Do", params = p("r", ptr(req)) + "," + p("rs", slice(ptr(req))) + "," + p("cb", func(params = p("x", ptr(req)))), results = p("", ptr(req)), doc = "Do returns nil if r is nil."),
        )
        assertHas(text, "public var next: Request?", "public var method: String", "fun `do`(r: Request?, rs: List<Request>, cb: (Request) -> Unit): Request?")
    }

    // P-260: the packages that a bind package names (`referencedPackagesOf`) are a unit test of the launcher (BindingTest)

    @Test fun `a pointer to a basic type is the nullable Kotlin type and a pointer to a slice a MutableList`() {
        val text = one("p", funcs = fn("F", params = p("a", ptr(int)) + "," + p("b", ptr(slice(string))), results = p("", ptr(string))))
        assertHas(text, "fun f(a: Int?, b: MutableList<String>?): String?")
    }

    @Test fun `a struct is a class with a zero value constructor and copy`() {
        val text = one("p", types = struct("Client", fields = field("Timeout", int), doc = "A Client."))
        assertHas(
            text, "/**\n * A Client.\n */\n@gokotlin.GoName(name = \"Client\", pkg = \"p\")\npublic external class Client {",
            "@gokotlin.GoName(recv = \"zero\")\n    public constructor()", "public var timeout: Int", "@gokotlin.GoName(recv = \"copy\")\n    public fun copy(): Client",
        )
    }

    @Test fun `methods keep the receiver kind`() {
        val text = one("p", types = struct("T", methods = method("A") + "," + method("B", ptrRecv = true)))
        assertHas(text, "@gokotlin.GoName(name = \"A\", recv = \"value\")\n    public fun a()", "@gokotlin.GoName(name = \"B\", recv = \"pointer\")\n    public fun b()")
    }

    @Test fun `embedded members are promoted, the struct's own and ambiguous names are not`() {
        val inner = struct("Inner", fields = field("X", int) + "," + field("Y", int), methods = method("Hello") + "," + method("Own"))
        val other = struct("Other", fields = field("Y", int))
        val outer = struct(
            "Outer",
            fields = field("Inner", named("Inner", "p"), embedded = true) + "," + field("Other", ptr(named("Other", "p")), embedded = true),
            methods = method("Own"),
        )
        val text = one("p", types = "$inner,$other,$outer")
        val outerText = text.substring(text.indexOf("public external class Outer"))
        assertHas(outerText, "@gokotlin.GoName(name = \"X\", via = \"Inner\")\n    public var x: Int", "@gokotlin.GoName(name = \"Hello\", recv = \"value\", via = \"Inner\")\n    public fun hello()")
        // `Y` is declared by both embedded types, `Own` by the struct itself
        assertEquals(1, Regex("fun own\\(").findAll(outerText).count())
        assertLacks(outerText, "via = \"Inner\")\n    public var y", "via = \"Other\")\n    public var y")
    }

    // ------------------------------------------------------------ interfaces

    @Test fun `an interface is an external interface of recv interface`() {
        val text = one("io", types = iface("Writer", methods = method("Write", params = p("p", slice(basic("byte"))), results = p("n", int) + "," + p("err", error))))
        assertHas(
            text, "public external interface Writer {",
            "@gokotlin.GoName(name = \"Write\", recv = \"interface\", error = true, results = 1, params = \"bytes\")\n    public fun write(p: ByteArray): Int",
        )
        // P-26: the twin is not a member (a Kotlin class implementing the interface would have to implement it) but an extension of the interface
        assertLacks(text, "    public fun writeResult")
        assertHas(text, "public external fun Writer.writeResult(p: ByteArray): Result<Int>\n")
    }

    @Test fun `a type is a subtype of the interfaces it satisfies, its methods override`() {
        val writer = iface("Writer", methods = method("Write", params = p("p", slice(basic("byte"))), results = p("n", int) + "," + p("err", error)))
        val buffer = struct("Buffer", methods = method("Write", params = p("p", slice(basic("byte"))), results = p("n", int) + "," + p("err", error), ptrRecv = true) + "," + method("Len", results = p("", int)), impl = impl("io.Writer"))
        val text = one("io", types = "$buffer,$writer")
        val cls = text.substring(text.indexOf("public external class Buffer"))
        assertHas(cls, "public external class Buffer : Writer {", "public override fun write(p: ByteArray): Int", "public fun writeResult(p: ByteArray): Result<Int>", "public fun len(): Int")
        assertLacks(cls, "override fun len", "override fun writeResult")
    }

    @Test fun `an override takes the parameter names of the method it implements`() {
        val writer = iface("Writer", methods = method("Write", params = p("p", slice(basic("byte"))), results = p("n", int)))
        val buffer = struct("Buffer", methods = method("Write", params = p("buf", slice(basic("byte"))), results = p("n", int), ptrRecv = true), impl = impl("io.Writer"))
        assertHas(one("io", types = "$buffer,$writer"), "public override fun write(p: ByteArray): Int")
    }

    @Test fun `an interface extends a smaller interface, two with the same methods do not extend each other`() {
        val r = iface("Reader", methods = method("Read", results = p("", int)))
        val c = iface("Closer", methods = method("Close"))
        val rc = iface("ReadCloser", methods = method("Close") + "," + method("Read", results = p("", int)), impl = impl("p.Closer") + "," + impl("p.Reader") + "," + impl("p.ReadCloser"))
        val same = iface("Same", methods = method("Read", results = p("", int)), impl = impl("p.Reader"))
        val text = one("p", types = "$r,$c,$rc,$same")
        assertHas(text, "public external interface ReadCloser : Closer, Reader {", "public override fun close()", "public override fun read(): Int", "public external interface Same {")
        assertLacks(text, "interface Reader :")
    }

    @Test fun `an interface of another package is a supertype by its full name`() {
        val fmt = pkg("fmt", types = iface("Stringer", methods = method("String", results = p("", string))))
        val uuid = pkg("u", types = namedType("Domain", basic("byte"), methods = method("String", results = p("", string)), impl = impl("fmt.Stringer")))
        val text = gen(fmt, uuid).getValue("go/u.kt")
        assertHas(text, "public external class Domain : go.fmt.Stringer {", "public override fun string(): String")
    }

    @Test fun `parameters of an interface method and of its implementation are never null`() {
        val rw = iface("ResponseWriter", methods = method("Header"))
        val handler = iface("Handler", methods = method("ServeHTTP", params = p("w", named("ResponseWriter", "h")) + "," + p("r", ptr(named("Request", "h")))))
        val impl = struct("Mux", methods = method("ServeHTTP", params = p("w", named("ResponseWriter", "h")) + "," + p("r", ptr(named("Request", "h"))), ptrRecv = true), impl = impl("h.Handler"))
        val text = one("h", types = "$rw,$handler,$impl,${struct("Request")}", funcs = fn("Handle", params = p("w", named("ResponseWriter", "h"))))
        assertHas(text, "public fun serveHTTP(w: ResponseWriter, r: Request)", "public override fun serveHTTP(w: ResponseWriter, r: Request)", "fun handle(w: ResponseWriter?)")
    }

    // ------------------------------------------------------------ function types, variadics, collections, channels

    @Test fun `func types are Kotlin function types`() {
        val cb = func(params = p("", string) + "," + p("", int), results = p("", error))
        val two = func(params = p("", int), results = p("", string) + "," + p("", error))
        val text = one("p", funcs = fn("Each", params = p("f", cb)) + "," + fn("Make", results = p("", two)) + "," + fn("Run", params = p("f", func())), types = struct("S", fields = field("OnErr", cb)))
        assertHas(text, "fun each(f: (String, Int) -> GoError?)", "fun make(): ((Int) -> Pair<String, GoError?>)?", "fun run(f: () -> Unit)", "public var onErr: ((String, Int) -> GoError?)?")
    }

    @Test fun `a named function type without methods is a typealias of the Kotlin function type`() {
        val ctx = named("Context", "gin")
        val text = one("context", types = namedType("CancelFunc", func()) + "," + namedType("HandlerFunc", func(params = p("c", ptr(ctx)))) + "," + struct("Context"),
            funcs = fn("Handle", params = p("h", named("HandlerFunc", "context"))))
        assertHas(text, "public typealias CancelFunc = @gokotlin.GoNamedType(name = \"CancelFunc\", pkg = \"context\") () -> Unit", "public typealias HandlerFunc = @gokotlin.GoNamedType(name = \"HandlerFunc\", pkg = \"context\") (go.gin.Context) -> Unit", "fun handle(h: HandlerFunc?)")
        assertLacks(text, "class CancelFunc", "class HandlerFunc")
    }

    @Test fun `P-154 a defined func type is nullable in a result, a field, a parameter and an interface method, not in an element`() {
        val cmd = named("Cmd", "tea")
        val model = named("Model", "tea")
        val text = one("tea",
            types = namedType("Cmd", func(results = p("", any))) + "," +
                iface("Model", methods = method("Init", results = p("", cmd)) + "," + method("Update", params = p("msg", any), results = p("", model) + "," + p("", cmd))) + "," +
                struct("Program", fields = field("Start", cmd)),
            funcs = fn("Batch", params = p("cmds", slice(cmd)), variadic = true, results = p("", cmd)) + "," +
                fn("Many", results = p("", slice(cmd))) + "," + fn("Run", params = p("c", cmd)),
        )
        assertHas(text,
            "public external interface Model", "fun init(): Cmd?", "fun update(msg: Any?): Pair<Model?, Cmd?>",
            "public var start: Cmd?", "fun batch(vararg cmds: Cmd?): Cmd?", "fun many(): List<Cmd>", "fun run(c: Cmd?)",
        )
        assertLacks(text, "fun batch(vararg cmds: Cmd):", "fun many(): List<Cmd?>", "fun init(): Cmd\n", "fun update(msg: Any?): Pair<Model?, Cmd>")
    }

    @Test fun `P-164 a variadic of a func, interface or pointer element takes nil, a variadic of a value and a list element do not`() {
        val cmd = named("Cmd", "tea")
        val node = named("Node", "tea")
        val text = one("tea",
            types = namedType("Cmd", func(results = p("", any))) + "," + struct("Node", fields = field("N", int)) + "," +
                iface("Sink", methods = method("Write", params = p("b", slice(int)), results = p("", int))),
            funcs = fn("Batch", params = p("cmds", slice(cmd)), variadic = true, results = p("", cmd)) + "," +
                fn("Nodes", params = p("ns", slice(ptr(node))), variadic = true) + "," +
                fn("Literal", params = p("fs", slice(func(results = p("", any)))), variadic = true) + "," +
                fn("Sinks", params = p("ss", slice(named("Sink", "tea"))), variadic = true) + "," +
                fn("Ints", params = p("xs", slice(int)), variadic = true) + "," +
                fn("Lists", params = p("xss", slice(slice(int))), variadic = true) + "," +
                fn("Pointers", params = p("ps", slice(ptr(node)))),
        )
        assertHas(text,
            "fun batch(vararg cmds: Cmd?): Cmd?", "fun nodes(vararg ns: Node?)", "fun literal(vararg fs: (() -> Any?)?)",
            "fun sinks(vararg ss: Sink?)", "fun ints(vararg xs: Int)", "fun lists(vararg xss: List<Int>)", "fun pointers(ps: List<Node>)",
        )
        assertLacks(text, "fun ints(vararg xs: Int?)", "fun lists(vararg xss: List<Int?>)", "fun pointers(ps: List<Node?>)")
    }

    @Test fun `P-168 a function whose Go result is a tuple with an error says so in its KDoc, a single error does not (GK-033)`() {
        val text = one("net",
            funcs = fn("Read", results = p("", int) + "," + p("", slice(basic("uint8"))) + "," + p("", error)) + "," +
                fn("Next", results = p("", int) + "," + p("", error), doc = "Next reads the next value.") + "," +
                fn("Close", results = p("", error)),
        )
        assertHas(text,
            " * Go: (int, []byte, error); a non-nil error is thrown as GoError",
            " * Go: (int, error); a non-nil error is thrown as GoError\n *\n * Next reads the next value.",
        )
        assertLacks(text, "Go: (error)")
    }

    @Test fun `P-154 an alias of a defined func type is nullable like its target`() {
        val cmd = named("Cmd", "tea")
        val alias = named("Alias", "tea")
        val text = one("tea", types = namedType("Cmd", func(results = p("", any))) + "," + """{"name":"Alias","kind":"alias","underlying":$cmd}""",
            funcs = fn("Pass", params = p("a", alias), results = p("", alias)))
        assertHas(text, "public typealias Alias = Cmd", "fun pass(a: Alias?): Alias?")
    }

    // ------------------------------------------------------------ P-160: non-null results (GK-025, ADR-0048)

    @Test fun `P-160 the value of a T-and-error result is non-null and checked, the fResult twin, a tuple and a function value stay nullable`() {
        val conn = named("Conn", "net")
        val file = ptr(named("File", "net"))
        val text = one("net",
            types = iface("Conn", methods = method("Close", results = p("", error))) + "," +
                iface("Listener", methods = method("Accept", results = p("", conn) + "," + p("", error))) + "," +
                struct("File", fields = field("Open", func(results = p("", file) + "," + p("", error)))) + "," +
                struct("TCPListener", methods = method("Accept", results = p("", conn) + "," + p("", error), ptrRecv = true), impl = impl("net.Listener")),
            funcs = listOf(
                fn("Dial", p("network", string), p("", conn) + "," + p("", error)),
                fn("Open", p("name", string), p("", file) + "," + p("", error)),
                fn("ParseInt", p("s", string), p("", basic("int64")) + "," + p("", error)),
                fn("Token", results = p("", any) + "," + p("", error)),
                fn("Count", results = p("", ptr(int)) + "," + p("", error)),
                fn("Fail", results = p("", error) + "," + p("", error)),
                fn("Split", results = p("", file) + "," + p("", file) + "," + p("", error)),
                fn("Lines", results = p("", slice(string)) + "," + p("", error)),
                fn("Proxy", p("r", string), p("", file) + "," + p("", error), doc = "Proxy returns the proxy. A nil URL and nil error are returned if no proxy is defined."),
                fn("Do", p("r", string), p("", file) + "," + p("", error), doc = "If the returned error is nil, the File will contain a non-nil Body. When err != nil, ignore it."),
            ).joinToString(","),
        )
        assertHas(text,
            "@gokotlin.GoName(name = \"Dial\", pkg = \"net\", error = true, results = 1, nonNull = \"0\")\npublic external fun dial(network: String): Conn\n",
            "public external fun dialResult(network: String): Result<Conn?>",
            "nonNull = \"0\")\npublic external fun open(name: String): File\n", "public external fun openResult(name: String): Result<File?>",
            "error = true, results = 1)\npublic external fun parseInt(s: String): Long\n",
            "public external fun token(): Any?\n", "public external fun count(): Int?\n", "public external fun fail(): GoError?\n",
            "error = true, results = 2)\npublic external fun split(): Pair<File?, File?>\n",
            "error = true, results = 1)\npublic external fun lines(): List<String>\n",
            // an interface method and the method of a struct that implements it agree; the extension twin of the interface keeps the nullable value
            "@gokotlin.GoName(name = \"Accept\", recv = \"interface\", error = true, results = 1, nonNull = \"0\")\n    public fun accept(): Conn\n",
            "@gokotlin.GoName(name = \"Accept\", recv = \"pointer\", error = true, results = 1, nonNull = \"0\")\n    public override fun accept(): Conn\n",
            "public fun acceptResult(): Result<Conn?>", "public external fun Listener.acceptResult(): Result<Conn?>\n",
            "public var open: (() -> Pair<File?, GoError?>)?",
            // the doc says the value can be nil without an error: nullable; what it says about the error or a non-nil value does not count
            "public external fun proxy(r: String): File?\n", "nonNull = \"0\")\npublic external fun `do`(r: String): File\n",
        )
        assertLacks(text, "fun token(): Any\n", "fun count(): Int\n", "nonNull = \"0\")\npublic external fun parseInt", "nonNull = \"0\")\npublic external fun split")
    }

    @Test fun `P-160 bind-nonNull makes a function result, a method result and a package variable non-null, a symbol that cannot be listed warns`() {
        val color = named("Color", "image/color")
        val enc = ptr(named("Encoding", "encoding/base64"))
        val ctx = named("Context", "net/http")
        val warnings = ArrayList<String>()
        val files = StubGenerator.generate(listOf(
            pkg("image/color", types = iface("Color", methods = method("RGBA", results = p("", int)))),
            pkg("charm.land/lipgloss/v2", funcs = fn("Color", p("s", string), p("", color)) + "," + fn("Width", p("s", string), p("", int))),
            pkg("encoding/base64", types = struct("Encoding"), values = variable("StdEncoding", enc) + "," + variable("RawEncoding", enc) + "," + const("Pad", basic("int32"), "61")),
            pkg("net/http", types = iface("Context", methods = method("Done", results = p("", int))) + "," +
                struct("Request", methods = method("Context", results = p("", ctx), ptrRecv = true) + "," + method("Other", results = p("", ctx), ptrRecv = true)),
                values = variable("Global", ctx)),
        ), listOf(
            "charm.land/lipgloss/v2.Color", "encoding/base64.RawEncoding", "net/http.Request.Other", "net/http.Request.Context",
            "charm.land/lipgloss/v2.Width", "encoding/base64.Pad", "encoding/base64.Missing", "net/http.Context.Done", "nope/pkg.Thing", "net/http.Request.Missing",
        )) { warnings += it }.associate { it.path to it.text }
        assertHas(files.getValue("go/charm.land/lipgloss/v2.kt"),
            "@gokotlin.GoName(name = \"Color\", pkg = \"charm.land/lipgloss/v2\", pkgName = \"v2\", results = 1, nonNull = \"0\")\npublic external fun color(s: String): go.image.color.Color\n")
        // P-320: what the project lists is checked; a symbol of the built-in list (StdEncoding, Request.Context) is trusted, listed by the project or not
        assertHas(files.getValue("go/encoding/base64.kt"),
            "@gokotlin.GoName(name = \"RawEncoding\", pkg = \"encoding/base64\", nonNull = \"0\")\npublic external var rawEncoding: Encoding\n",
            "@gokotlin.GoName(name = \"StdEncoding\", pkg = \"encoding/base64\")\npublic external var stdEncoding: Encoding\n")
        assertHas(files.getValue("go/net/http.kt"),
            "@gokotlin.GoName(name = \"Other\", recv = \"pointer\", results = 1, nonNull = \"0\")\n    public fun other(): Context\n",
            "@gokotlin.GoName(name = \"Context\", recv = \"pointer\", results = 1)\n    public fun context(): Context\n", "public external var global: Context?\n")
        assertEquals(listOf(
            "bind.nonNull: 'charm.land/lipgloss/v2.Width' has no result that can be nil (ignored)",
            "bind.nonNull: 'encoding/base64.Pad' is a constant (ignored)",
            "bind.nonNull: 'encoding/base64.Missing' is not a function or variable of encoding/base64 (ignored)",
            // P-315: an interface method can be listed; this one returns an int
            "bind.nonNull: 'net/http.Context.Done' has no result that can be nil (ignored)",
            "bind.nonNull: 'nope/pkg.Thing' names no bound Go package (a package that no source imports is not bound) (ignored)",
            "bind.nonNull: 'net/http.Request.Missing' is not a method or field of net/http.Request (ignored)",
        ), warnings)
    }

    @Test fun `P-160 the context constructors are non-null by default, without a warning when context is not bound`() {
        val ctx = named("Context", "context")
        val cancel = named("CancelFunc", "context")
        val warnings = ArrayList<String>()
        val text = StubGenerator.generate(listOf(pkg("context",
            types = iface("Context", methods = method("Done", results = p("", int))) + "," + namedType("CancelFunc", func()),
            funcs = fn("Background", results = p("", ctx)) + "," + fn("WithCancel", p("parent", ctx), p("ctx", ctx) + "," + p("cancel", cancel)) + "," +
                fn("Cause", p("c", ctx), p("", error)),
        ))) { warnings += it }.single { it.path == "go/context.kt" }.text
        // P-320: trusted, not checked (`context.Background()`, `ctx, cancel := context.WithCancel(bg)` without rt.NonNil / rt.NonNilResults)
        assertHas(text,
            "@gokotlin.GoName(name = \"Background\", pkg = \"context\", results = 1)\npublic external fun background(): Context\n",
            "results = 2)\npublic external fun withCancel(parent: Context?): Pair<Context, CancelFunc>\n",
        )
        assertEquals(emptyList<String>(), warnings)
        assertTrue(StubGenerator.generate(listOf(pkg("p", funcs = fn("A")))) { warnings += it }.isNotEmpty())
        assertEquals(emptyList<String>(), warnings, "a default of a package that is not bound is silent")
    }

    @Test fun `P-160 a function that makes a defined func type of its package is non-null unless it takes one or its doc says nil`() {
        val option = named("Option", "progress")
        val text = one("progress",
            types = namedType("Option", func(p("m", ptr(named("Model", "progress"))))) + "," + struct("Model", fields = field("Opt", option), methods = method("Next", results = p("", option), ptrRecv = true)) + "," +
                """{"name":"Same","kind":"alias","underlying":$option}""",
            funcs = listOf(
                fn("WithWidth", p("w", int), p("", option)),
                fn("WithSame", results = p("", named("Same", "progress"))),
                fn("Both", p("opts", slice(option)), p("", option), variadic = true),
                fn("Wrap", p("f", func(p("o", option))), p("", option)),
                fn("Maybe", p("s", string), p("", option), doc = "Maybe returns nil when s is empty."),
                fn("Pair", results = p("", option) + "," + p("", option)),
            ).joinToString(","),
        )
        assertHas(text,
            "@gokotlin.GoName(name = \"WithWidth\", pkg = \"progress\", results = 1, nonNull = \"0\")\npublic external fun withWidth(w: Int): Option\n",
            "nonNull = \"0\")\npublic external fun withSame(): Same\n",
            "public external fun both(vararg opts: Option?): Option?\n", "public external fun wrap(f: (Option) -> Unit): Option?\n", "public external fun maybe(s: String): Option?\n",
            "public external fun pair(): Pair<Option?, Option?>\n", "public var opt: Option?\n", "public fun next(): Option?\n",
        )
    }

    // ------------------------------------------------------------ P-166: a Go []byte is a ByteArray (GK-036, ADR-0009 amendment)

    @Test fun `P-166 a byte slice is a ByteArray in a parameter, a result, a field, a function value, a nested slice, an array, a twin and an iterator`() {
        val bytes = slice(basic("byte"))
        val text = one("p",
            types = struct("Msg", fields = field("Body", bytes) + "," + field("Sum", """{"kind":"array","len":32,"elem":${basic("uint8")}}""") + "," +
                field("Hook", func(p("b", bytes), p("", bytes)))) + "," +
                iface("Writer", methods = method("Write", p("p", bytes), p("n", int) + "," + p("err", error))),
            funcs = listOf(
                fn("Marshal", p("v", any), p("", bytes) + "," + p("", error)),
                fn("Unmarshal", p("data", bytes) + "," + p("v", any), p("", error)),
                fn("Join", p("s", slice(bytes)) + "," + p("sep", bytes), p("", bytes)),
                fn("AppendQuote", p("dst", bytes) + "," + p("s", string), p("", bytes)),
                fn("ReplaceFunc", p("src", bytes) + "," + p("f", func(p("b", bytes), p("", bytes))), p("", bytes)),
                fn("Lines", p("s", bytes), p("", named("Seq", "iter", bytes))),
            ).joinToString(","),
        )
        assertHas(text,
            "@gokotlin.GoName(name = \"Marshal\", pkg = \"p\", error = true, results = 1, returns = \"bytes\")\npublic external fun marshal(v: Any?): ByteArray\n",
            "public external fun marshalResult(v: Any?): Result<ByteArray>",
            "params = \"bytes,\")\npublic external fun unmarshal(data: ByteArray?, v: Any?)\n",
            "params = \"bytes2,bytes\", returns = \"bytes\")\npublic external fun join(s: List<ByteArray>, sep: ByteArray?): ByteArray\n",
            // P-68: the leading slice of an append-style function still takes `null` (Go's nil slice)
            "public external fun appendQuote(dst: ByteArray?, s: String): ByteArray\n",
            "params = \"bytes,fn:bytes>bytes\", returns = \"bytes\")\npublic external fun replaceFunc(src: ByteArray?, f: (ByteArray) -> ByteArray): ByteArray\n",
            "returns = \"seqbytes\")\npublic external fun lines(s: ByteArray?): Sequence<ByteArray>\n",
            "@gokotlin.GoName(name = \"Body\", returns = \"bytes\")\n    public var body: ByteArray\n",
            "@gokotlin.GoName(name = \"Sum\", returns = \"bytes[32]\")\n    public var sum: ByteArray\n",
            "public var hook: ((ByteArray) -> ByteArray)?\n",
            "public fun write(p: ByteArray): Int\n", "public external fun Writer.writeResult(p: ByteArray): Result<Int>\n",
        )
        assertLacks(text, "List<Byte>", "MutableList<Byte>")
    }

    // ------------------------------------------------------------ P-236: never-nil defaults, fields and elements of bind.nonNull, nullable []byte parameters (GK-058, GK-063, GK-075)

    @Test fun `P-236 the standard files, the encodings and the reader constructors are non-null by default and trusted (P-320), without a warning`() {
        val file = ptr(named("File", "os"))
        val enc = ptr(named("Encoding", "encoding/base64"))
        val reader = named("Reader", "io")
        val warnings = ArrayList<String>()
        val files = StubGenerator.generate(listOf(
            pkg("io", types = iface("Reader", methods = method("Read", p("p", slice(basic("byte"))), p("n", int) + "," + p("err", error))) + "," +
                iface("ReadCloser", methods = method("Read", p("p", slice(basic("byte"))), p("n", int) + "," + p("err", error)) + "," + method("Close", results = p("", error)))),
            pkg("os", types = struct("File", methods = method("Name", results = p("", string), ptrRecv = true)) + "," + """{"name":"DirEntry","kind":"alias","underlying":${named("DirEntry", "io/fs")}}""",
                funcs = fn("ReadDir", p("name", string), p("", slice(named("DirEntry", "os"))) + "," + p("", error)) + "," +
                    fn("Glob", p("pattern", string), p("", slice(named("DirEntry", "os"))) + "," + p("", error)),
                values = variable("Stdin", file) + "," + variable("Stdout", file) + "," + variable("Stderr", file) + "," + variable("Other", file)),
            pkg("io/fs", types = iface("DirEntry", methods = method("Name", results = p("", string))),
                funcs = fn("ReadDir", p("fsys", any) + "," + p("name", string), p("", slice(named("DirEntry", "io/fs"))) + "," + p("", error))),
            pkg("encoding/base64", types = struct("Encoding", methods = method("EncodeToString", p("src", slice(basic("byte"))), p("", string), ptrRecv = true)),
                values = listOf("StdEncoding", "URLEncoding", "RawStdEncoding", "RawURLEncoding").joinToString(",") { variable(it, enc) }),
            pkg("net/http", types = iface("ResponseWriter", methods = method("WriteHeader", p("code", int))),
                funcs = fn("MaxBytesReader", p("w", named("ResponseWriter", "net/http")) + "," + p("r", named("ReadCloser", "io")) + "," + p("n", basic("int64")), p("", named("ReadCloser", "io")))),
            pkg("bufio", types = struct("Scanner"), funcs = fn("NewScanner", p("r", reader), p("", ptr(named("Scanner", "bufio"))))),
        )) { warnings += it }.associate { it.path to it.text }
        val os = files.getValue("go/os.kt")
        // P-320: the built-in symbols are trusted: non-null without the check (`os.Stdout`, not `rt.NonNil(os.Stdout, "os.Stdout")`)
        assertHas(os,
            "@gokotlin.GoName(name = \"Stdin\", pkg = \"os\")\npublic external var stdin: File\n",
            "@gokotlin.GoName(name = \"Stdout\", pkg = \"os\")\npublic external var stdout: File\n",
            "@gokotlin.GoName(name = \"Stderr\", pkg = \"os\")\npublic external var stderr: File\n",
            "public external var other: File?\n",
            // the entries of a listed function: List<DirEntry>; the twin and an unlisted function keep the nullable element
            "@gokotlin.GoName(name = \"ReadDir\", pkg = \"os\", error = true, results = 1)\npublic external fun readDir(name: String): List<DirEntry>\n",
            "public external fun readDirResult(name: String): Result<List<DirEntry?>>",
            "public external fun glob(pattern: String): List<DirEntry?>\n",
        )
        assertHas(files.getValue("go/io/fs.kt"), "results = 1)\npublic external fun readDir(fsys: Any?, name: String): List<DirEntry>\n")
        assertHas(files.getValue("go/encoding/base64.kt"),
            "\")\npublic external var stdEncoding: Encoding\n", "\")\npublic external var urlEncoding: Encoding\n",
            "\")\npublic external var rawStdEncoding: Encoding\n", "\")\npublic external var rawURLEncoding: Encoding\n",
        )
        assertHas(files.getValue("go/net/http.kt"), "results = 1)\npublic external fun maxBytesReader(w: ResponseWriter?, r: go.io.ReadCloser?, n: Long): go.io.ReadCloser\n")
        // a constructor that P-111 already makes non-null by signature gains no check from the list
        assertHas(files.getValue("go/bufio.kt"), "@gokotlin.GoName(name = \"NewScanner\", pkg = \"bufio\", results = 1)\npublic external fun newScanner(r: go.io.Reader?): Scanner\n")
        assertEquals(emptyList<String>(), warnings)
    }

    @Test fun `P-236 bind-nonNull names a struct field, net-http Request URL is non-null by default, a field that cannot be nil warns`() {
        val url = ptr(named("URL", "net/url"))
        val warnings = ArrayList<String>()
        val files = StubGenerator.generate(listOf(
            pkg("net/url", types = struct("URL", fields = field("Path", string))),
            pkg("net/http", types = struct("Request", fields = field("Method", string) + "," + field("URL", url) + "," + field("Body", named("Reader", "net/http")) + "," + field("Other", url)) + "," +
                iface("Reader", methods = method("Read", results = p("", int))) + "," + struct("Outer", fields = field("Request", named("Request", "net/http"), embedded = true))),
        ), listOf("net/http.Request.Body", "net/http.Request.Method", "net/http.Request.Nope")) { warnings += it }.associate { it.path to it.text }
        val http = files.getValue("go/net/http.kt")
        assertHas(http,
            "@gokotlin.GoName(name = \"URL\", nonNull = \"0\")\n    public var url: go.net.url.URL\n",
            "@gokotlin.GoName(name = \"Body\", nonNull = \"0\")\n    public var body: Reader\n",
            "public var other: go.net.url.URL?\n",
            // a promoted field is the same Go field: non-null and checked through the embedded struct
            "@gokotlin.GoName(name = \"URL\", via = \"Request\", nonNull = \"0\")\n    public var url: go.net.url.URL\n",
        )
        assertEquals(listOf(
            "bind.nonNull: 'net/http.Request.Method' is a field whose type cannot be nil (ignored)",
            "bind.nonNull: 'net/http.Request.Nope' is not a method or field of net/http.Request (ignored)",
        ), warnings)
    }

    @Test fun `P-236 a byte slice parameter of a call takes null, an interface method and its implementation keep ByteArray except the append-style dst`() {
        val bytes = slice(basic("byte"))
        val seal = method("Seal", p("dst", bytes) + "," + p("nonce", bytes) + "," + p("plaintext", bytes) + "," + p("additionalData", bytes), p("", bytes),
            doc = "Seal encrypts and authenticates plaintext, authenticates the\nadditional data and appends the result to dst, returning the updated\nslice.\n\nIt appends nothing else.")
        val text = one("p",
            types = iface("AEAD", methods = seal + "," + method("Fill", p("dst", bytes), p("", bytes), doc = "Fill copies the input.\nIt appends nothing.")) + "," + iface("Writer", methods = method("Write", p("p", bytes), p("n", int) + "," + p("err", error))) + "," +
                struct("Buf", methods = method("Write", p("p", bytes), p("n", int) + "," + p("err", error), ptrRecv = true) + "," + method("Reset", p("b", bytes), ptrRecv = true), impl = impl("p.Writer")) + "," +
                namedType("Hook", func(p("b", bytes))),
            funcs = listOf(
                fn("New", p("key", bytes) + "," + p("n", """{"kind":"array","len":4,"elem":${basic("uint8")}}"""), p("", int)),
                fn("Each", p("f", func(p("b", bytes)))),
                fn("Join", p("sep", bytes) + "," + p("parts", slice(bytes)), p("", bytes), variadic = true),
            ).joinToString(","),
        )
        assertHas(text,
            // a function: nil is a valid slice; an array parameter and a callback's parameter stay non-null; a variadic element stays non-null
            "public external fun new(key: ByteArray?, n: ByteArray): Int\n",
            "public external fun each(f: (ByteArray) -> Unit)\n",
            "public external fun join(sep: ByteArray?, vararg parts: ByteArray): ByteArray\n",
            // the first sentence decides append-style, over line breaks (cipher.AEAD.Seal); a later sentence does not
            "public fun seal(dst: ByteArray?, nonce: ByteArray, plaintext: ByteArray, additionalData: ByteArray): ByteArray\n",
            "public fun fill(dst: ByteArray): ByteArray\n",
            // an interface method and the method that implements it: what a Kotlin class overrides
            "public fun write(p: ByteArray): Int\n", "public override fun write(p: ByteArray): Int\n",
            // a method of a struct that implements nothing, and the call of a func type
            "public fun reset(b: ByteArray?)\n", "public operator fun invoke(b: ByteArray?)",
        )
    }

    // P-314: two results `(T, error)` are an alias now (the P-314 case below); three results stay a class
    @Test fun `a named function type with methods, with a struct parameter or with several results stays a class that can be called`() {
        val text = one("net/http", types = namedType("HandlerFunc", func(params = p("n", int)), methods = method("Serve", params = p("n", int))) + "," +
            namedType("Visit", func(params = p("s", named("T", "net/http")))) + "," + namedType("Pull", func(results = p("", int) + "," + p("", string) + "," + p("", error))) + "," +
            namedType("Check", func(results = p("", error)), methods = method("Name", results = p("", string))) + "," + struct("T"))
        assertHas(text, "public external class HandlerFunc {", "public external class Visit {", "public external class Pull {", "public external class Check {", "@gokotlin.GoName(recv = \"call\")\n    public operator fun invoke(")
        assertLacks(text, "typealias HandlerFunc", "typealias Visit", "typealias Pull", "typealias Check")
    }

    @Test fun `P-287 a named function type with an error parameter or result is a typealias without GoNamedType, its uses carry the fn conversion`() {
        val text = one("io/fs", types = namedType("WalkDirFunc", func(params = p("path", string) + "," + p("err", error), results = p("", error))) + "," +
            namedType("Action", func(results = p("", error))),
            funcs = fn("WalkDir", params = p("root", string) + "," + p("fn", named("WalkDirFunc", "io/fs")), results = p("", error)) + "," +
                fn("Default", results = p("", named("Action", "io/fs"))))
        assertHas(text, "public typealias WalkDirFunc = (String, GoError?) -> GoError?", "public typealias Action = () -> GoError?",
            "params = \",fn:;error>error\")\npublic external fun walkDir(root: String, fn: WalkDirFunc?)", "returns = \"fn:>error\"")
        assertLacks(text, "class WalkDirFunc", "class Action", "GoNamedType(name = \"WalkDirFunc\"")
    }

    @Test fun `P-314 a named function type with the results T and error is a typealias of the function type that returns T, its uses carry the thrown conversion`() {
        val pkg = "example.com/jwt"
        val token = ptr(named("Token", pkg))
        val text = one(pkg, module = pkg, types = struct("Token") + "," + struct("Parser", fields = field("Kf", named("Keyfunc", pkg)) + "," + field("F", func(results = p("", int) + "," + p("", error)))) + "," +
            namedType("Keyfunc", func(params = p("t", token), results = p("", any) + "," + p("", error))) + "," +
            namedType("Lookup", func(params = p("name", string) + "," + p("err", error), results = p("", token) + "," + p("", error))) + "," +
            namedType("ParserOption", func(params = p("p", ptr(named("Parser", pkg))))) + "," +
            // stay classes: three results, a converted value, the error not last, an unexported type in the signature
            namedType("Multi", func(results = p("", int) + "," + p("", string) + "," + p("", error))) + "," +
            namedType("Raw", func(results = p("", slice(basic("uint8"))) + "," + p("", error))) + "," +
            namedType("ErrFirst", func(results = p("", error) + "," + p("", int))) + "," +
            namedType("Hidden", func(results = p("", ptr(named("claims", pkg))) + "," + p("", error))),
            funcs = fn("ParseWithClaims", params = p("tokenString", string) + "," + p("keyFunc", named("Keyfunc", pkg)) + "," + p("options", slice(named("ParserOption", pkg))), variadic = true,
                results = p("", token) + "," + p("", error)) + "," +
                fn("Secret", params = p("key", any), results = p("", named("Keyfunc", pkg))) + "," +
                fn("Find", params = p("l", named("Lookup", pkg))))
        // a pointer that Go passes is non-null (ADR-0048), the `any` result is `Any?`
        assertHas(text, "public typealias Keyfunc = (Token) -> Any?", "public typealias Lookup = (String, GoError?) -> Token?",
            "params = \",fn:>;thrown,\", nonNull = \"0\")\npublic external fun parseWithClaims(tokenString: String, keyFunc: Keyfunc?, vararg options: ParserOption?): Token\n",
            "@gokotlin.GoName(name = \"Kf\", returns = \"fn:>;thrown\")\n    public var kf: Keyfunc?", "returns = \"fn:>;thrown\", nonNull = \"0\")\npublic external fun secret(key: Any?): Keyfunc\n",
            "params = \"fn:;error>;thrown\")\npublic external fun find(l: Lookup?)",
            "public external class Multi {", "public external class Raw {", "public external class ErrFirst {", "public external class Hidden {",
            // an unnamed `func() (int, error)` keeps the Pair of P-47
            "@gokotlin.GoName(name = \"F\", returns = \"fn:>;error\")\n    public var f: (() -> Pair<Int, GoError?>)?")
        assertLacks(text, "class Keyfunc", "class Lookup", "GoNamedType(name = \"Keyfunc\"", "typealias Multi", "typealias Raw", "typealias ErrFirst", "typealias Hidden")
    }

    // ------------------------------------------------------------ P-315: interface methods in bind.nonNull, io.Discard and net.Listener.Addr (RW-16, ADR-0048 amendment P-315)

    @Test fun `P-315 io Discard and net Listener Addr are non-null by default, a listed interface method lists its implementations, Conn addresses stay nullable`() {
        val addr = named("Addr", "net")
        val conn = named("Conn", "net")
        val writer = named("Writer", "io")
        val warnings = ArrayList<String>()
        val files = StubGenerator.generate(listOf(
            pkg("io", types = iface("Writer", methods = method("Write", p("p", slice(basic("byte"))), p("n", int) + "," + p("err", error))),
                values = variable("Discard", writer) + "," + variable("Other", writer)),
            pkg("net", types = listOf(
                iface("Addr", methods = method("Network", results = p("", string))),
                iface("Listener", methods = method("Accept", results = p("", conn) + "," + p("", error)) + "," + method("Addr", results = p("", addr)) + "," + method("Close", results = p("", error))),
                iface("Conn", methods = method("LocalAddr", results = p("", addr)) + "," + method("RemoteAddr", results = p("", addr))),
                iface("PacketConn", methods = method("LocalAddr", results = p("", addr))),
                // an interface that extends Listener (more methods), a struct that implements it, one that implements Conn and PacketConn
                iface("TLSListener", methods = method("Accept", results = p("", conn) + "," + p("", error)) + "," + method("Addr", results = p("", addr)) + "," +
                    method("Close", results = p("", error)) + "," + method("Config", results = p("", int)), impl = impl("net.Listener")),
                struct("TCPListener", methods = method("Accept", results = p("", conn) + "," + p("", error), ptrRecv = true) + "," + method("Addr", results = p("", addr), ptrRecv = true) + "," +
                    method("Close", results = p("", error), ptrRecv = true), impl = impl("net.Listener")),
                struct("UDPConn", methods = method("LocalAddr", results = p("", addr), ptrRecv = true) + "," + method("RemoteAddr", results = p("", addr), ptrRecv = true),
                    impl = impl("net.Conn") + "," + impl("net.PacketConn")),
            ).joinToString(",")),
        ), listOf("net.PacketConn.LocalAddr")) { warnings += it }.associate { it.path to it.text }
        assertHas(files.getValue("go/io.kt"),
            // P-320: a variable of the built-in list is trusted
            "@gokotlin.GoName(name = \"Discard\", pkg = \"io\")\npublic external var discard: Writer\n", "public external var other: Writer?\n")
        val net = files.getValue("go/net.kt")
        assertHas(net,
            // the interface method: non-null and checked at the call, also as a built-in symbol (P-320); a Kotlin implementation may return null (NilableResultOverride)
            "@gokotlin.GoName(name = \"Addr\", recv = \"interface\", results = 1, nonNull = \"0\")\n    public fun addr(): Addr\n",
            // what implements it, a struct and an interface that extends it, is listed too: one non-null result through every type
            "@gokotlin.GoName(name = \"Addr\", recv = \"pointer\", results = 1, nonNull = \"0\")\n    public override fun addr(): Addr\n",
            "@gokotlin.GoName(name = \"Addr\", recv = \"interface\", results = 1, nonNull = \"0\")\n    public override fun addr(): Addr\n",
            // Conn's addresses are "if known": not listed; UDPConn implements PacketConn.LocalAddr, which the user listed
            "@gokotlin.GoName(name = \"RemoteAddr\", recv = \"interface\", results = 1)\n    public fun remoteAddr(): Addr?\n",
            "@gokotlin.GoName(name = \"LocalAddr\", recv = \"interface\", results = 1)\n    public fun localAddr(): Addr?\n",
            "@gokotlin.GoName(name = \"LocalAddr\", recv = \"interface\", results = 1, nonNull = \"0\")\n    public fun localAddr(): Addr\n",
            "@gokotlin.GoName(name = \"LocalAddr\", recv = \"pointer\", results = 1, nonNull = \"0\")\n    public override fun localAddr(): Addr\n",
            "@gokotlin.GoName(name = \"RemoteAddr\", recv = \"pointer\", results = 1)\n    public override fun remoteAddr(): Addr?\n",
        )
        assertEquals(emptyList<String>(), warnings)
    }

    @Test fun `P-304 a named function type with an error whose signature names an unexported type stays a class, its values pass through without a conversion`() {
        val pkg = "example.com/optlib"
        val text = one(pkg, module = pkg, types = namedType("Opt", func(params = p("c", ptr(named("clientConfig", pkg))), results = p("", error))) + "," +
            namedType("Each", func(params = p("xs", slice(named("item", pkg))) + "," + p("err", error))) + "," +
            namedType("Keyed", func(params = p("m", map(string, ptr(named("hidden", pkg)))), results = p("", error))) + "," +
            namedType("Option", func(params = p("c", ptr(named("Config", pkg))), results = p("", error))) + "," + struct("Config"),
            funcs = fn("New", params = p("opts", slice(named("Opt", pkg))), variadic = true, results = p("", error)) + "," +
                fn("WithHost", params = p("h", string), results = p("", named("Opt", pkg))) + "," +
                fn("Connect", params = p("opts", slice(named("Option", pkg))), variadic = true, results = p("", error)))
        assertHas(text, "public external class Opt {", "public external class Each {", "public external class Keyed {",
            "@gokotlin.GoName(recv = \"call\", error = true)\n    public operator fun invoke(c: clientConfig?)",
            "@gokotlin.GoName(name = \"New\", pkg = \"example.com/optlib\", error = true)\npublic external fun new(vararg opts: Opt?)",
            "nonNull = \"0\")\npublic external fun withHost(h: String): Opt\n",
            // an exported signature keeps the alias of P-287
            "public typealias Option = (Config) -> GoError?", "params = \"fn:>error\")\npublic external fun connect(vararg opts: Option?)")
        assertLacks(text, "typealias Opt ", "typealias Each", "typealias Keyed", "params = \"fn:>error\")\npublic external fun new(", "returns = \"fn:>error\")\npublic external fun withHost(")
    }

    @Test fun `a named map type whose methods are Go-side hooks is a typealias, one with methods Kotlin could call stays a class`() {
        val text = one("gin", types = namedType("H", map(string, any), methods = method("MarshalXML", results = p("", error))) + "," +
            namedType("Header", map(string, slice(string)), methods = method("Get", params = p("k", string), results = p("", string))) + "," +
            namedType("Names", slice(string), methods = method("UnmarshalJSON", params = p("b", slice(basic("uint8"))), results = p("", error))) + "," +
            namedType("Raw", slice(basic("uint8"))),
            funcs = fn("Render", params = p("h", named("H", "gin"))))
        assertHas(text, "public typealias H = @gokotlin.GoNamedType(name = \"H\", pkg = \"gin\") Map<String, Any?>", "// omitted: methods of H (MarshalXML): the program does not call them; Go does, on a H value: the compiler converts a Kotlin-built H where it is passed as an `any`", "fun render(h: H)", "public external class Header {")
        assertLacks(text, "class H ")
        assertHas(text, "public typealias Names = @gokotlin.GoNamedType(name = \"Names\", pkg = \"gin\") List<String>")
        // a slice of bytes needs a conversion: not an alias
        assertHas(text, "public external class Raw")
    }

    @Test fun `a defined map type with methods is made by make, a defined slice type by an empty literal (P-158)`() {
        val text = one("net/http", types = namedType("Header", map(string, slice(string)), methods = method("Set", params = p("k", string) + "," + p("v", string))) + "," +
            namedType("Names", slice(string), methods = method("Len", results = p("", int))) + "," +
            namedType("Handler", func(params = p("n", int)), methods = method("Serve", params = p("n", int))) + "," +
            namedType("Mode", basic("uint32"), methods = method("String", results = p("", string))) + "," + struct("Server"))
        assertHas(text,
            "@gokotlin.GoName(name = \"Header\", pkg = \"net/http\", recv = \"value\")\npublic external class Header {\n" +
                "    /** An empty Header that can be written to: Go's `make(Header)` (the zero value of a map type is nil, which panics on a write). */\n" +
                "    @gokotlin.GoName(recv = \"make\")\n    public constructor()\n",
            "@gokotlin.GoName(name = \"Names\", pkg = \"net/http\", recv = \"value\")\npublic external class Names {\n" +
                "    /** An empty Names: Go's `Names{}`. */\n    @gokotlin.GoName(recv = \"empty\")\n    public constructor()\n",
        )
        // only the map and slice types: a func, an integer type and a struct keep their own constructors
        assertEquals(2, Regex("""recv = "make"|recv = "empty"""").findAll(text).count(), text)
        // an aliasable map type (no methods Kotlin calls) is the Kotlin Map and gets nothing
        assertLacks(one("gin", types = namedType("H", map(string, any))), "recv = \"make\"")
    }

    @Test fun `P-316 a defined map or slice type that stays a class gets the map or index members, a Go method keeps its name`() {
        val text = one("jwt", types = namedType("MapClaims", map(string, any), methods = method("GetSubject", results = p("", string) + "," + p("", error))) + "," +
            namedType("Header", map(string, slice(string)), methods = method("Get", params = p("k", string), results = p("", string)) + "," + method("Values", params = p("k", string), results = p("", slice(string)))) + "," +
            namedType("Scopes", slice(string), methods = method("Has", params = p("s", string), results = p("", basic("bool")))) + "," +
            namedType("Sizes", map(string, basic("int32")), methods = method("Total", results = p("", int))) + "," +
            namedType("Raw", slice(basic("uint8")), methods = method("Len", results = p("", int))))
        val claims = text.substringAfter("public external class MapClaims : ").substringBefore("\n}\n")
        assertHas(claims,
            "@gokotlin.internal.GoIntrinsic(\"`github.com/CaspianVahagn/gokotlin/rt`.Lookup(\\\$0, \\\$1)\", refTarget = \"\\\$0[\\\$1]\")\n    public operator fun get(key: String): Any?",
            "@gokotlin.internal.GoIntrinsic(\"\\\$2\", into = \"\\\$0[\\\$1]\")\n    public operator fun set(key: String, value: Any?)",
            "public operator fun contains(key: String): Boolean", "public fun containsKey(key: String): Boolean",
            "@gokotlin.internal.GoIntrinsic(\"delete(\\\$0, \\\$1)\", statement = true)\n    public fun remove(key: String)",
            "@get:gokotlin.internal.GoIntrinsic(\"len(\\\$0)\")\n    public val size: Int", "public fun isEmpty(): Boolean", "public fun clear()",
            "public val keys: Set<String>", "public val values: Collection<Any?>",
            "@gokotlin.GoName(recv = \"range\")\n    public operator fun iterator(): Iterator<Map.Entry<String, Any?>>",
            "public fun getSubject(): String")
        // Go's Get and Values keep their names: no index get, no values property; the free members come in addition
        val header = text.substringAfter("public external class Header {").substringBefore("\n}\n")
        assertHas(header, "public fun get(k: String): String", "public fun values(k: String): List<String>", "public operator fun set(key: String, value: List<String>)",
            "public operator fun iterator(): Iterator<Map.Entry<String, List<String>>>")
        assertLacks(header, "operator fun get(", "public val values")
        // a slice type by index
        val scopes = text.substringAfter("public external class Scopes {").substringBefore("\n}\n")
        assertHas(scopes, "@gokotlin.internal.GoIntrinsic(\"\\\$0[\\\$1]\")\n    public operator fun get(index: Int): String",
            "public operator fun set(index: Int, value: String)", "public val size: Int", "@gokotlin.GoName(recv = \"range\")\n    public operator fun iterator(): Iterator<String>")
        assertLacks(scopes, "containsKey", "keys")
        // values that Kotlin holds as another Go type (int32 as Int, []byte as ByteArray) get none: the Go map would hold what Kotlin did not write
        assertLacks(text.substringAfter("public external class Sizes {").substringBefore("\n}\n"), "GoIntrinsic", "recv = \"range\"")
        val raw = text.substringAfter("public external class Raw {").substringBefore("\n}\n")
        assertHas(raw, "public val size: Int", "public fun isEmpty(): Boolean") // P-799
        assertLacks(raw, "fun get(", "fun set(", "recv = \"range\"")
    }

    @Test fun `P-799 a defined slice type is made from a list, read back by toList and grown by add`() {
        fun cls(text: String, name: String) = text.substringAfter("public external class $name").substringBefore("\n}\n")
        val m = method("Len", results = p("", int))
        val text = one("s", types = namedType("Names", slice(string), methods = m) + "," + namedType("Buffers", slice(slice(basic("uint8"))), methods = m) + "," +
            namedType("IP", slice(basic("uint8")), methods = m) + "," + namedType("Codes", slice(basic("uint32")), methods = m) + "," +
            namedType("Errs", slice(error), methods = method("Add", params = p("e", error)) + "," + m) + "," +
            namedType("Odd", slice(map(string, basic("int32"))), methods = m) + "," + namedType("Header", map(string, string), methods = m))
        assertHas(cls(text, "Names"), "@gokotlin.GoName(recv = \"elements\")\n    public constructor(elements: List<String>)", "@gokotlin.GoName(recv = \"elements\")\n    public fun toList(): List<String>",
            "@gokotlin.GoName(name = \"append\", recv = \"pointer\")\n    public fun add(element: String)")
        assertHas(cls(text, "Buffers"), "@gokotlin.GoName(recv = \"elements\", params = \"bytes2\")\n    public constructor(elements: List<ByteArray>)",
            "@gokotlin.GoName(recv = \"elements\", returns = \"bytes2\")\n    public fun toList(): List<ByteArray>",
            "@gokotlin.GoName(name = \"append\", recv = \"pointer\", params = \"bytes\")\n    public fun add(element: ByteArray)", "public val size: Int")
        assertHas(cls(text, "IP"), "@gokotlin.GoName(recv = \"elements\", params = \"bytes\")\n    public constructor(elements: ByteArray)", "public fun toByteArray(): ByteArray")
        assertLacks(cls(text, "IP"), "fun add(", "toList")
        assertHas(cls(text, "Codes"), "public constructor(elements: List<UInt>)", "public fun add(element: UInt)")
        // Go's Add keeps its name
        assertHas(cls(text, "Errs"), "public constructor(elements: List<GoError?>)", "name = \"Add\"")
        assertLacks(cls(text, "Errs"), "name = \"append\"")
        // elements without a conversion, and a map: only the empty constructor
        for (name in listOf("Odd", "Header")) assertLacks(cls(text, name), "recv = \"elements\"", "fun add(")
    }

    @Test fun `a type with Close returning an error gets a use extension, another Close does not (Q145)`() {
        val text = one("p", types = struct("File", methods = method("Close", results = p("", error))) + "," + struct("Pipe", methods = method("Close")) + "," +
            struct("Conn", methods = method("Close", params = p("n", int), results = p("", error))))
        assertHas(text, "public inline fun <GoRes : File?, GoOut> GoRes.use(block: (GoRes) -> GoOut): GoOut {", "this.close()", "primary.addSuppressed(closeException)")
        assertLacks(text, "GoRes : Pipe?", "GoRes : Conn?")
    }

    @Test fun `an interface extends the interfaces of another bound package with fewer methods (Q168)`() {
        val rw = """{"name":"ResponseWriter","kind":"interface","methods":[${method("Write", params = p("b", slice(basic("uint8"))), results = p("n", int) + "," + p("", error))},${method("Header")},${method("WriteHeader", params = p("c", int))}],"implements":[${impl("io.Writer")},${impl("net/http.ResponseWriter")}]}"""
        val w = """{"name":"Writer","kind":"interface","methods":[${method("Write", params = p("b", slice(basic("uint8"))), results = p("n", int) + "," + p("", error))}]}"""
        val files = gen(pkg("net/http", types = rw), pkg("io", types = w))
        assertHas(files.getValue("go/net/http.kt"), "public external interface ResponseWriter : go.io.Writer {", "public override fun write(")
        assertLacks(files.getValue("go/net/http.kt"), "go.net.http.ResponseWriter")
    }

    @Test fun `a variadic parameter is a vararg of the element type`() {
        val text = one("fmt", funcs = fn("Println", params = p("a", slice(any)), results = p("n", int) + "," + p("err", error), variadic = true) + "," + fn("Sprint", params = p("a", slice(any)), results = p("", string), variadic = true))
        assertHas(text, "fun println(vararg a: Any?): Int", "fun sprint(vararg a: Any?): String")
    }

    @Test fun `slices are List in parameters and results and MutableList in fields and variables`() {
        val text = one(
            "p", types = struct("T", fields = field("Tags", slice(string))),
            funcs = fn("Split", params = p("s", slice(string)), results = p("", slice(string))), values = variable("Names", slice(string)),
        )
        assertHas(text, "public var tags: MutableList<String>", "fun split(s: List<String>): List<String>", "public external var names: MutableList<String>")
    }

    @Test fun `maps are Map in parameters and results and MutableMap in fields`() {
        val text = one("p", types = struct("T", fields = field("H", map(string, slice(string)))), funcs = fn("F", params = p("m", map(string, int)), results = p("", map(string, string))))
        assertHas(text, "public var h: MutableMap<String, List<String>>", "fun f(m: Map<String, Int>): Map<String, String>")
    }

    @Test fun `channels are Chan, RecvChan and SendChan`() {
        val text = one("p", funcs = fn("F", params = p("a", chan("both", int)) + "," + p("b", chan("recv", string)) + "," + p("c", chan("send", int)), results = p("", chan("recv", {
            """{"kind":"struct"}"""
        }()))))
        assertHas(text, "fun f(a: Chan<Int>, b: RecvChan<String>, c: SendChan<Int>): RecvChan<Unit>")
    }

    @Test fun `a channel result is non-null unless its doc mentions nil (P-140)`() {
        val text = one(
            "p",
            funcs = fn("After", results = p("", chan("recv", int))) + "," + fn("Done", doc = "Done may return nil if it can never be canceled.", results = p("", chan("recv", {
                """{"kind":"struct"}"""
            }()))),
        )
        assertHas(text, "fun after(): RecvChan<Int>\n", "fun done(): RecvChan<Unit>?\n")
    }

    @Test fun `a byte array is a ByteArray and an array of a primitive a List, both copied, another array stays an Array (P-47, P-166)`() {
        fun array(len: Int, elem: String) = """{"kind":"array","len":$len,"elem":$elem}"""
        val text = one(
            "p",
            funcs = fn("F", params = p("a", array(16, basic("byte"))) + "," + p("b", array(4, basic("int64"))) + "," + p("c", array(2, basic("uint32"))), results = p("", array(32, basic("byte")))),
        )
        assertHas(text, "fun f(a: ByteArray, b: List<Long>, c: Array<UInt>): ByteArray")
        assertHas(text, "params = \"bytes[16],arr[4],!\", returns = \"bytes[32]\"")
    }

    @Test fun `a pointer to int32 and a type of an unbound package by value are reported with their reason (P-47)`() {
        val text = one("p", funcs = fn("Add", params = p("addr", ptr(basic("int32"))) + "," + p("t", named("Time", "unbound.pkg"))))
        assertHas(text, "params = \"ptr:int32,!?unbound.pkg.Time\"")
    }

    @Test fun `the unsigned Go integers are the unsigned Kotlin types, int32 and uint32 keep a conversion`() {
        val text = one("p", funcs = fn("F", params = p("a", basic("uint8")) + "," + p("b", basic("uint16")) + "," + p("c", basic("int32")) + "," + p("d", basic("uint64")) + "," + p("e", basic("rune")) + "," + p("f", basic("float32")) + "," + p("g", basic("uint"))))
        assertHas(text, "fun f(a: UByte, b: UShort, c: Int, d: ULong, e: Char, f: Float, g: UInt)")
        assertHas(text, "@gokotlin.GoName(name = \"F\", pkg = \"p\", params = \",,int32,,,,\")")
    }

    @Test fun `a uint32 and a uintptr are converted at the call, a byte slice is a ByteArray (P-166)`() {
        val text = one("p", funcs = fn("G", params = p("a", basic("uint32")) + "," + p("b", basic("uintptr")) + "," + p("c", basic("byte")) + "," + p("d", slice(basic("uint8"))) + "," + p("e", slice(basic("uint16"))), results = p("", basic("uint32"))))
        assertHas(text, "fun g(a: UInt, b: ULong, c: UByte, d: ByteArray?, e: List<UShort>): UInt")
        assertHas(text, "params = \"uint32,uintptr,,bytes,\", returns = \"uint32\"")
    }

    // ------------------------------------------------------------ generics

    @Test fun `generic functions and types keep their type parameters without variance`() {
        val any = """{"kind":"named","name":"any"}"""
        val tp = """{"name":"T","constraint":$any},{"name":"K","constraint":{"kind":"named","name":"comparable"}}"""
        val tparam = """{"kind":"typeparam","name":"T"}"""
        val text = one(
            "p", types = struct("Box", fields = field("V", tparam), methods = method("Get", results = p("", tparam)), tparams = """{"name":"T","constraint":$any}"""),
            funcs = fn("Map", params = p("x", tparam), results = p("", tparam), tparams = tp),
        )
        assertHas(text, "public external class Box<T> {", "public var v: T", "public fun get(): T", "public fun copy(): Box<T>", "public external fun <T, K> map(x: T): T")
    }

    @Test fun `a method constraint is an upper bound and a type set is omitted`() {
        val stringer = pkg("fmt", types = iface("Stringer", methods = method("String", results = p("", string))))
        val union = """{"kind":"interface","unions":[[{"tilde":true,"type":$int},{"tilde":false,"type":$string}]]}"""
        val tparam = """{"kind":"typeparam","name":"T"}"""
        val text = gen(
            stringer,
            pkg(
                "q", funcs = fn("Show", params = p("x", tparam), tparams = """{"name":"T","constraint":${named("Stringer", "fmt")}}""") + "," +
                    fn("Sum", params = p("x", tparam), tparams = """{"name":"T","constraint":$union}"""),
            ),
        ).getValue("go/q.kt")
        assertHas(text, "public external fun <T : go.fmt.Stringer> show(x: T)", "// omitted: func Sum: a type-set constraint")
    }

    @Test fun `a type parameter that is used only as a pointer is star, bare is plain, both is mixed (P-26)`() {
        val any = """{"kind":"named","name":"any"}"""
        val tparam = """{"kind":"typeparam","name":"T"}"""
        val text = one(
            "p",
            types = struct("Ptr", methods = method("Load", results = p("", ptr(tparam)), ptrRecv = true) + "," + method("Store", params = p("v", ptr(tparam)), ptrRecv = true), tparams = """{"name":"T","constraint":$any}""") + "," +
                struct("Cell", methods = method("Get", results = p("", tparam), ptrRecv = true), tparams = """{"name":"T","constraint":$any}"""),
            funcs = fn("Both", params = p("x", ptr(tparam)), results = p("", tparam), tparams = """{"name":"T","constraint":$any}""") + "," +
                fn("Id", params = p("x", tparam), results = p("", tparam), tparams = """{"name":"T","constraint":$any}"""),
        )
        assertHas(text, "@gokotlin.GoName(name = \"Ptr\", pkg = \"p\", typeParams = \"*\")", "@gokotlin.GoName(name = \"Cell\", pkg = \"p\")", "typeParams = \"!\")")
        assertLacks(text, "name = \"Id\", pkg = \"p\", results = 1, typeParams")
    }

    @Test fun `a type parameter with a core type is the Kotlin list or map and cmp-Ordered is Comparable (P-26)`() {
        val any = """{"kind":"named","name":"any"}"""
        val e = """{"kind":"typeparam","name":"E"}"""
        val core = """{"kind":"interface","unions":[[{"tilde":true,"type":${slice(e)}}]]}"""
        val ordered = pkg("cmp", types = """{"name":"Ordered","kind":"interface","underlying":{"kind":"interface","unions":[[{"tilde":true,"type":$int},{"tilde":true,"type":$string}]]}}""")
        val s = """{"kind":"typeparam","name":"S"}"""
        val text = gen(
            ordered,
            pkg(
                "q",
                funcs = fn("Sort", params = p("x", s), tparams = """{"name":"S","constraint":$core},{"name":"E","constraint":${named("Ordered", "cmp")}}""") + "," +
                    fn("SortFunc", params = p("x", s) + "," + p("cmp", func(p("a", e) + "," + p("b", e), p("", int))), tparams = """{"name":"S","constraint":$core},{"name":"E","constraint":$any}""") + "," +
                    fn("Clone", params = p("x", s), results = p("", s), tparams = """{"name":"S","constraint":$core},{"name":"E","constraint":$any}"""),
            ),
        ).getValue("go/q.kt")
        assertHas(
            text, "public external fun <E : kotlin.Comparable<E>> sort(x: List<E>)", "typeParams = \"[]E,\")", "public external fun <E> sortFunc(x: List<E>, cmp: (E, E) -> Int)",
            "public external fun <E> clone(x: List<E>): List<E>",
        )
    }

    @Test fun `a type parameter named like a Kotlin type is renamed and an unexported constraint is omitted (P-26, Q404)`() {
        val any = """{"kind":"named","name":"any"}"""
        val t = """{"kind":"typeparam","name":"Int"}"""
        val text = one(
            "q",
            funcs = fn("Id", params = p("x", t), results = p("", t), tparams = """{"name":"Int","constraint":$any}""") + "," +
                fn("N", params = p("n", t), results = p("", t), tparams = """{"name":"Int","constraint":${named("intType", "q")}}"""),
        )
        assertHas(text, "public external fun <Int_> id(x: Int_): Int_", "// omitted: func N: the unexported constraint q.intType")
        assertLacks(text, "<Int>")
    }

    @Test fun `a failing method of a Go interface has an fResult twin as an extension, an inherited one does not (P-26)`() {
        val text = one(
            "p", types = iface("Reader", methods = method("Read", params = p("b", slice(basic("uint8"))), results = p("", int) + "," + p("", error))) + "," +
                iface("ReadCloser", methods = method("Read", params = p("b", slice(basic("uint8"))), results = p("", int) + "," + p("", error)) + "," + method("Close", results = p("", error)), impl = impl("p.Reader")),
        )
        assertHas(
            text, "@gokotlin.GoName(name = \"Read\", recv = \"interface\", error = true, asResult = true, results = 1, params = \"bytes\")\npublic external fun Reader.readResult(b: ByteArray): Result<Int>\n",
            "@gokotlin.GoName(name = \"Close\", recv = \"interface\", error = true, asResult = true)\npublic external fun ReadCloser.closeResult(): Result<Unit>\n",
        )
        assertLacks(text, "ReadCloser.readResult")
    }

    @Test fun `a pointer to a number, a named number or a named slice is the nullable Kotlin type in every position (P-442)`() {
        val text = one(
            "p", types = struct(
                "S", fields = field("A", ptr(basic("uint32"))) + "," + field("B", ptr(basic("uint16"))) + "," + field("C", ptr(basic("int64"))) + "," + field("D", ptr(named("D", "p"))) + "," +
                    field("Ds", slice(ptr(named("D", "p")))) + "," + field("L", ptr(named("L", "p"))) + "," + field("M", ptr(named("M", "p"))) + "," + field("Cb", func(p("d", ptr(named("D", "p"))))),
            ) + "," + namedType("D", basic("int64"), methods = method("String", results = p("", string))) +
                "," + namedType("L", slice(string), methods = method("Add", params = p("s", string), results = p("", ptr(named("L", "p"))), ptrRecv = true)) +
                "," + namedType("M", """{"kind":"map","key":$string,"elem":$string}"""),
            funcs = fn("NewD", results = p("", ptr(named("D", "p"))) + "," + p("", error)) + "," + fn("Get", results = p("", ptr(basic("int32")))) + "," + fn("Put", params = p("x", ptr(basic("uint32")))),
        )
        assertHas(
            text, "@gokotlin.GoName(name = \"A\", returns = \"ptr:uint32\")\n    public var a: UInt?", "@gokotlin.GoName(name = \"B\")\n    public var b: UShort?",
            "@gokotlin.GoName(name = \"C\")\n    public var c: Long?", "@gokotlin.GoName(name = \"D\")\n    public var d: D?", "public var ds: MutableList<D?>", "@gokotlin.GoName(name = \"L\")\n    public var l: L?",
            "public var cb: ((D?) -> Unit)?", "public fun add(s: String): L?",
            // the pointer is no reference to an object: null stays possible, also next to an `error` (it was a value where Go has a pointer)
            "results = 1)\npublic external fun newD(): D?", "returns = \"ptr:int32\")\npublic external fun get(): Int?", "params = \"ptr:uint32\")\npublic external fun put(x: UInt?)",
            // a pointer to a map type that is a Kotlin `Map` has no form
            "// omitted: field M: no conversion between Go and Kotlin yet for this type (pointer)",
        )
    }

    @Test fun `a slice of functions or errors names the conversion of its elements (P-443, MQ-016)`() {
        val event = struct("Event", fields = field("Name", string))
        val hook = func(p("e", named("Event", "p")), p("", basic("bool")) + "," + p("", error))
        val text = one(
            "p", types = "$event," + struct(
                "S", fields = field("Hooks", slice(hook)) + "," + field("Plain", slice(func(p("s", string), p("", int)))) + "," + field("Errs", slice(error)) + "," + field("Events", slice(named("Event", "p"))) + "," +
                    field("Nested", slice(slice(named("Event", "p")))),
            ),
            funcs = fn("Run", params = p("hs", slice(hook)), results = p("", slice(error))),
        )
        assertHas(
            text, "@gokotlin.GoName(name = \"Hooks\", returns = \"fns:val>;error\")\n    public var hooks: MutableList<(Event) -> Pair<Boolean, GoError?>>",
            "@gokotlin.GoName(name = \"Plain\")\n    public var plain: MutableList<(String) -> Int>", "@gokotlin.GoName(name = \"Errs\", returns = \"errors\")\n    public var errs: MutableList<GoError?>",
            "@gokotlin.GoName(name = \"Events\", returns = \"vals\")\n    public var events: MutableList<Event>", "@gokotlin.GoName(name = \"Nested\", returns = \"!\")",
            "results = 1, params = \"fns:val>;error\", returns = \"errors\")\npublic external fun run(hs: List<(Event) -> Pair<Boolean, GoError?>>): List<GoError?>",
        )
    }

    @Test fun `a field or a variable that can be neither read nor set is a comment, no property (P-442)`() {
        val grid = """{"kind":"array","len":2,"elem":{"kind":"array","len":2,"elem":${basic("uint32")}}}"""
        val text = one(
            "p", types = struct("S", fields = field("Grid", grid) + "," + field("At", named("Time", "unbound.pkg")) + "," + field("Ok", int)),
            values = variable("Table", grid) + "," + variable("Count", ptr(basic("uint32"))),
        )
        assertHas(
            text, "// omitted: field Grid: no conversion between Go and Kotlin yet for this type (array)", "// omitted: field At: the Go type unbound.pkg.Time is held by value but its package is not bound",
            "public var ok: Int", "// omitted: var Table: no conversion", "returns = \"ptr:uint32\")\npublic external var count: UInt?",
        )
        assertLacks(text, "var grid", "var at:", "var table")
    }

    @Test fun `an interface has the fResult twin of a method that it inherits from an interface of another package (P-441, MQ-011)`() {
        val files = gen(
            pkg("io", types = iface("Closer", methods = method("Close", results = p("", error)))),
            pkg("net", types = iface("Conn", methods = method("Close", results = p("", error)) + "," + method("Flush", results = p("", error)), impl = impl("io.Closer"))),
        )
        assertHas(files.getValue("go/io.kt"), "public external fun Closer.closeResult(): Result<Unit>")
        assertHas(files.getValue("go/net.kt"), "public external fun Conn.closeResult(): Result<Unit>", "public external fun Conn.flushResult(): Result<Unit>")
    }

    @Test fun `a twin that stays an inline function does not inline its lambdas, also behind a typealias (P-441, NG-012)`() {
        val any = """{"kind":"named","name":"any"}"""
        val t = """{"kind":"typeparam","name":"T"}"""
        val handler = namedType("Handler", func(p("m", string)))
        val alias = """{"name":"OnMsg","kind":"alias","underlying":${named("Handler", "p")}}"""
        val params = p("h", named("Handler", "p")) + "," + p("a", named("OnMsg", "p")) + "," + p("f", func(p("x", t))) + "," + p("n", int)
        val bus = """{"name":"Bus","kind":"interface","underlying":{"kind":"interface"},"typeParams":[{"name":"T","constraint":$any}],"methods":[${method("Sub", params = params, results = p("", t) + "," + p("", error))},${method("Stop", results = p("", error))}]}"""
        // `*uint32` has no form in `rt.ResultOf...`
        val plain = iface("Plain", methods = method("Sub", params = p("h", named("Handler", "p")), results = p("", slice(basic("uint32"))) + "," + p("", error)))
        val text = one("p", types = "$handler,$alias,$bus,$plain")
        assertHas(
            text, "public inline fun <T> Bus<T>.subResult(noinline h: Handler, noinline a: OnMsg, noinline f: (T) -> Unit, n: Int): Result<T> =", "kotlin.Result.success(this.sub(h, a, f, n))",
            "public inline fun <T> Bus<T>.stopResult(): Result<Unit> =", "        this.stop()\n        kotlin.Result.success(Unit)\n", "public inline fun Plain.subResult(noinline h: Handler): Result<List<UInt>> =",
        )
    }

    @Test fun `a method with type parameters of its own is left out, and so is a type parameter that the declaration does not have (P-441, NG-008)`() {
        val t = """{"kind":"typeparam","name":"Int"}"""
        val constraint = named("intType", "q")
        val text = one(
            "q", types = struct(
                "Rand", methods = method("IntN", params = p("n", int), results = p("", int), ptrRecv = true) + "," +
                    method("N", params = p("n", t), results = p("", t), ptrRecv = true, tparams = """{"name":"Int","constraint":$constraint}""") + "," +
                    method("Old", params = p("n", t), results = p("", t), ptrRecv = true),
            ),
        )
        assertHas(
            text, "public fun intN(n: Int): Int", "// omitted: method N: a method with type parameters of its own (Int)",
            "// omitted: method Old: the type parameter Int is not one of the declaration",
        )
        assertLacks(text, "Int_")
    }

    // ------------------------------------------------------------ constants and variables, doc

    @Test fun `constants are const val and variables are properties`() {
        val untypedInt = basic("untyped int")
        val text = one(
            "p", values = const("Max", untypedInt, "1048576") + "," + const("Neg", untypedInt, "-5") + "," + const("Name", basic("untyped string"), "\"a\\\"b\\\\ \$x\\n\\u00e9\"") + "," +
                const("On", basic("untyped bool"), "true") + "," + const("Pi", basic("untyped float"), "3.14159") + "," + const("Letter", basic("rune"), "97") + "," +
                const("Big", basic("uint64"), "18446744073709551615") + "," + variable("DefaultClient", ptr(named("Client", "p"))) + "," + variable("ErrClosed", error),
        )
        assertHas(
            text, "public const val Max: Int = 1048576", "public const val Neg: Int = -5", "public const val Name: String = \"a\\\"b\\\\ \\\$x\\n\\u00e9\"", "public const val On: Boolean = true",
            "public const val Pi: Double = 3.14159", "public const val Letter: Char = '\\u0061'", "public const val Big: ULong = 18446744073709551615uL",
            "public external var defaultClient: Client?", "public external var errClosed: GoError?",
        )
    }

    @Test fun `Err of no parameters is a value, any other error result throws (P-131, Q440)`() {
        val text = one("p", types = iface("Ctx", methods = method("Err", results = p("", error)) + "," + method("Close", results = p("", error))))
        assertHas(text, "@gokotlin.GoName(name = \"Err\", recv = \"interface\", results = 1, returns = \"error\")", "public fun err(): GoError?", "public fun close()")
        assertLacks(text, "errResult")
    }

    @Test fun `an integer constant beyond 32 bits is a Long`() {
        val text = one("p", values = const("Wide", basic("untyped int"), "4294967296") + "," + const("Typed", basic("int64"), "5"))
        assertHas(text, "public const val Wide: Long = 4294967296", "public const val Typed: Long = 5")
    }

    @Test fun `an unsigned constant is an unsigned literal, one beyond 32 bits of a UInt is a ULong`() {
        val text = one("p", values = const("B", basic("uint8"), "255") + "," + const("S", basic("uint16"), "65535") + "," + const("U", basic("uint32"), "4294967295") + "," + const("W", basic("uint"), "4294967296"))
        assertHas(text, "public const val B: UByte = 255u", "public const val S: UShort = 65535u", "public const val U: UInt = 4294967295u", "public const val W: ULong = 4294967296uL")
    }

    @Test fun `a rune constant beyond a Char literal is an external property that reads the Go constant (P-182, GK-046)`() {
        val rune = basic("rune")
        val text = one(
            "p", values = const("KeyUp", rune, "1114113") + "," + const("Max", rune, "2147483647") + "," + const("Neg", rune, "-1") + "," + const("Surrogate", rune, "55296") + "," +
                const("Last", rune, "65535") + "," + const("Ext", basic("untyped rune"), "1114112") + "," + const("Huge", rune, "2147483648"),
        )
        assertHas(
            text,
            "@gokotlin.GoName(name = \"KeyUp\", pkg = \"p\")\npublic external val KeyUp: Char // rune 1114113, beyond a Char literal: the Go constant is read",
            "public external val Max: Char // rune 2147483647", "public external val Neg: Char // rune -1", "public external val Surrogate: Char // rune 55296",
            "public const val Last: Char = '\\uffff'", "public const val Ext: Int = 1114112",
            // not a Go rune value (go/types never gives one): omitted with the value
            "// omitted: const Huge: constant 2147483648 is not a rune",
        )
        assertLacks(text, "is not a Char", "const val KeyUp", "1114113.toChar()")
    }

    @Test fun `a constant of a named Go type is an external property`() {
        val text = one("h", types = namedType("SameSite", int), values = const("SameSiteLaxMode", named("SameSite", "h"), "2"))
        assertHas(text, "public external val SameSiteLaxMode: SameSite")
    }

    @Test fun `an alias is a typealias`() {
        val text = one("p", types = """{"name":"Seeker","kind":"alias","underlying":${named("Seeker", "q")}}""")
        assertHas(text, "public typealias Seeker = go.q.Seeker")
    }

    private fun alias(name: String, target: String, tparams: String = "") = """{"name":"$name","kind":"alias","typeParams":[$tparams],"underlying":$target}"""

    /** [pkg] with the `hidden` types of the package [path] (P-660). */
    private fun hiding(pkg: String, path: String, name: String, types: String) = pkg.trimEnd().dropLast(1) + ""","hidden":[{"path":"$path","name":"$name","types":[$types]}]}"""
    @Test fun `P-660 a type of an internal package has its members under the Go name of its alias`() {
        val buf = "example.com/lib/internal/buf"
        val types = namedType("Format", basic("uint8"), methods = method("Bytes", results = p("", int))) + "," +
            struct("Image", fields = field("Format", named("Format", buf)) + "," + field("Odd", named("Unseen", buf)), methods = method("Width", results = p("", int), ptrRecv = true) + "," + method("Close", results = p("", error), ptrRecv = true)) + "," +
            iface("Sink", methods = method("Flush", results = p("", error)))
        val lib = hiding(
            pkg("example.com/lib", types = listOf(alias("Image", named("Image", buf)), alias("Kind", named("Format", buf)), alias("Sink", named("Sink", buf))).joinToString(","),
                funcs = fn("Draw", p("k", named("Kind", "example.com/lib")) + "," + p("s", named("Sink", "example.com/lib"))), values = const("Gray", named("Format", buf), "0")),
            buf, "buf", types,
        )
        // a second package with an alias of the same type declares nothing twice
        val files = gen(lib, hiding(pkg("example.com/z", types = alias("Late", named("Image", buf))), buf, "buf", types))
        val inner = files.getValue("go/example.com/lib/internal/buf.kt")
        assertHas(inner, "@gokotlin.GoName(name = \"Image\", pkg = \"example.com/lib\")\npublic external class Image", "fun width(): Int\n", "public var format: Format\n",
            "@gokotlin.GoName(name = \"Kind\", pkg = \"example.com/lib\", recv = \"value\", underlying = \"uint8\")\npublic external class Format", "fun bytes(): Int\n",
            "public external interface Sink", "// omitted: field Odd: the Go type $buf.Unseen is held by value but its package is internal, and no bound package exports an alias of it\n")
        assertLacks(inner, "GoRes", "flushResult", "Int.times", "bind.extra")
        // only the type without an alias is opaque
        assertEquals(1, Regex("pkg = \"$buf\"").findAll(inner).count())
        assertHas(inner, "// opaque: a Go type that the stubs mention but that is not part of the bound packages\n@gokotlin.GoName(name = \"Unseen\", pkg = \"$buf\")\npublic external class Unseen\n")
        assertEquals(1, Regex("external class Image").findAll(inner).count())
        // the extensions are imported from the package of the alias
        assertHas(files.getValue("go/example.com/lib.kt"), "public typealias Kind = go.example.com.lib.internal.buf.Format\n",
            "value = \"0\")\npublic external val Gray: ", "fun draw(k: Kind, s: Sink?)\n", "fun <GoRes : Image?, GoOut> GoRes.use(", "fun Sink.flushResult(): Result<Unit>", "kotlin.Int.times(other: Kind): Kind")
        assertLacks(files.getValue("go/example.com/z.kt"), "GoRes")
    }
    @Test fun `P-660 an unexported type with an exported alias has its members, and a type that a bound package declares stays its`() {
        val lib = hiding(pkg("example.com/lib", types = alias("Own", named("own", "example.com/lib")) + "," + alias("Pub", named("Pub", "example.com/internal/q"))),
            "example.com/lib", "lib", struct("own", fields = field("N", int)))
        val text = gen(lib, pkg("example.com/internal/q", types = struct("Pub", fields = field("A", int)))).also {
            assertHas(it.getValue("go/example.com/internal/q.kt"), "@gokotlin.GoName(name = \"Pub\", pkg = \"example.com/internal/q\")\npublic external class Pub")
        }.getValue("go/example.com/lib.kt")
        assertHas(text, "@gokotlin.GoName(name = \"Own\", pkg = \"example.com/lib\")\npublic external class own", "public var n: Int\n", "public typealias Own = own\n")
    }
    @Test fun `P-643 a pointer to an alias is the pointer to its type`() {
        val own = named("OwnAlias", "p")
        val far = named("Far", "p")
        val text = gen(
            pkg("q", types = struct("Point") + "," + alias("Dot", named("Point", "q")) + "," + namedType("Ticks", int)),
            pkg("p", types = struct("Own", methods = method("With", p("n", int), p("", ptr(own)), ptrRecv = true)) + "," + alias("OwnAlias", named("Own", "p")) + "," + alias("Far", named("Dot", "q")) + "," +
                alias("Ticks", named("Ticks", "q")) + "," + alias("Text", string) + "," + alias("Row", slice(int)) + "," +
                struct("Holder", fields = field("Own", ptr(own)) + "," + field("Far", ptr(far))) + "," + struct("Badge", fields = field("OwnAlias", ptr(own), embedded = true)),
                funcs = listOf(
                    fn("NewOwn", results = p("", ptr(own))), fn("Move", p("p", ptr(far)), p("", ptr(far))), fn("All", results = p("", slice(ptr(own)))),
                    fn("Each", p("f", func(p("", ptr(far))))), fn("Open", p("n", string), p("", ptr(own)) + "," + p("", error)),
                    fn("Tick", p("t", ptr(named("Ticks", "p")))), fn("Shout", p("s", ptr(named("Text", "p")))), fn("Grow", p("r", ptr(named("Row", "p")))),
                ).joinToString(",")),
        ).getValue("go/p.kt")
        assertHas(text,
            // the constructor and builder rules (P-111, P-127) see the struct behind the alias
            "@gokotlin.GoName(name = \"NewOwn\", pkg = \"p\", results = 1)\npublic external fun newOwn(): OwnAlias\n", "results = 1)\n    public fun with(n: Int): OwnAlias\n",
            "fun move(p: Far?): Far?\n", "fun all(): List<OwnAlias>\n", "fun each(f: (Far) -> Unit)\n", "fun open(n: String): OwnAlias\n", "fun openResult(n: String): Result<OwnAlias?>",
            // as `*q.Ticks`, `*string` and `*[]int`
            "fun tick(t: go.q.Ticks?)\n", "fun shout(s: String?)\n", "fun grow(r: MutableList<Int>?)\n",
            "public var own: OwnAlias?\n", "public var far: Far?\n", "via = \"OwnAlias\")\n    public fun with(n: Int): OwnAlias?",
        )
        assertLacks(text, "omitted", "= \"!")
    }

    @Test fun `P-643 a pointer to an alias of a type without a Kotlin pointer is left out with the reason`() {
        val text = one("p", types = iface("Namer", methods = method("Name", results = p("", string))) + "," + struct("Own") + "," + alias("Any1", named("Namer", "p")) + "," +
            alias("Ptr", ptr(named("Own", "p"))) + "," + alias("Err", error),
            funcs = fn("Rename", p("n", ptr(named("Any1", "p")))) + "," + fn("Retake", p("p", ptr(named("Ptr", "p")))) + "," + fn("Fail", p("e", ptr(named("Err", "p")))))
        assertHas(text, "// omitted: func Rename: pointer to an interface\n", "// omitted: func Retake: pointer to a pointer type\n", "// omitted: func Fail: pointer to the predeclared type 'error'\n")
    }

    @Test fun `P-643 a pointer to a generic alias is the pointer to the instance of its type`() {
        val any1 = """{"name":"T","constraint":$any}"""
        val t = """{"kind":"typeparam","name":"T"}"""
        val text = one("p", types = struct("Pair", fields = field("A", t), tparams = any1) + "," + alias("Both", named("Pair", "p", t), any1) + "," + alias("Ints", named("Pair", "p", int)),
            funcs = fn("Swap", p("p", ptr(named("Both", "p", string))), p("", ptr(named("Both", "p", string)))) + "," + fn("Sum", p("p", ptr(named("Ints", "p"))), p("", int)))
        assertHas(text, "fun swap(p: Pair<String>?): Pair<String>\n", "fun sum(p: Pair<Int>?): Int\n")
        assertLacks(text, "omitted", "= \"!")
    }

    @Test fun `P-643 a type that Go code outside cannot name has the Go name of its exported alias`() {
        val files = gen(
            pkg("example.com/z", types = alias("Late", named("Buffer", "example.com/lib/internal/buf"))),
            pkg("example.com/lib", types = alias("Buf", named("Buffer", "example.com/lib/internal/buf")) + "," + alias("Secret", named("secret", "example.com/lib")) + "," + alias("Time", named("Time", "time")),
                funcs = fn("NewBuf", results = p("", ptr(named("Buf", "example.com/lib")))) + "," + fn("Peek", results = p("", ptr(named("other", "example.com/lib")))) + "," +
                    fn("NewSecret", results = p("", ptr(named("Secret", "example.com/lib"))))),
        )
        assertHas(files.getValue("go/example.com/lib/internal/buf.kt"), "@gokotlin.GoName(name = \"Buf\", pkg = \"example.com/lib\")\npublic external class Buffer")
        assertHas(files.getValue("go/example.com/lib.kt"), "fun newBuf(): Buf?", "fun newSecret(): Secret?", "@gokotlin.GoName(name = \"Secret\", pkg = \"example.com/lib\")\npublic external class secret",
            // no alias: as before
            "@gokotlin.GoName(name = \"other\", pkg = \"example.com/lib\")\npublic external class other")
        assertHas(files.getValue("go/time.kt"), "@gokotlin.GoName(name = \"Time\", pkg = \"time\")")
    }

    @Test fun `Go doc becomes KDoc and comment delimiters inside it are neutralised`() {
        val text = one("p", funcs = fn("F", doc = "F does a thing.\n\nIt matches */ and /* in\n  indented text.\n"))
        assertHas(text, "/**\n * F does a thing.\n *\n * It matches *&#47; and &#47;* in\n *   indented text.\n */\n@gokotlin.GoName")
    }

    // ------------------------------------------------------------ omitted API, opaque types, shadowing

    @Test fun `an API without a Kotlin form is omitted with a comment, never an error`() {
        val text = one(
            "p", funcs = fn("Raw", params = p("x", basic("unsafe.Pointer"))) + "," + fn("Cplx", results = p("", basic("complex128"))) + "," + fn("Ok", params = p("x", int)),
            types = struct("S", fields = field("A", int) + "," + field("Anon", """{"kind":"struct","fields":[${field("X", int)}]}""")),
        )
        assertHas(
            text, "// omitted: func Raw: unsafe.Pointer has no Kotlin type", "// omitted: func Cplx: complex numbers have no Kotlin type",
            "// omitted: field Anon: an anonymous struct type", "fun ok(x: Int)", "public var a: Int",
        )
        assertLacks(text, "fun raw", "fun cplx")
    }

    @Test fun `a type of a package that was not bound is an opaque class of its package`() {
        val gen = gen(pkg("p", funcs = fn("Now", results = p("", named("Time", "time"))) + "," + fn("Get", results = p("", ptr(named("Config", "crypto/tls"))))))
        assertEquals(listOf("go/crypto/tls.kt", "go/p.kt", "go/time.kt"), gen.keys.toList())
        assertHas(gen.getValue("go/p.kt"), "fun now(): go.time.Time", "fun get(): go.crypto.tls.Config?")
        assertHas(gen.getValue("go/time.kt"), "package go.time", "@gokotlin.GoName(name = \"Time\", pkg = \"time\")\npublic external class Time")
    }

    @Test fun `the package name of a package that differs from its import path is in the annotations (P-103)`() {
        val bound = pkg("charm.land/bubbletea/v2", types = struct("Program"), funcs = fn("Run")).replace("\"name\":\"v2\"", "\"name\":\"tea\"")
        val text = gen(bound).getValue("go/charm.land/bubbletea/v2.kt")
        assertHas(text, "@gokotlin.GoName(name = \"Program\", pkg = \"charm.land/bubbletea/v2\", pkgName = \"tea\")", "pkg = \"charm.land/bubbletea/v2\", pkgName = \"tea\")\npublic external fun run()")
        // an unbound package: the name comes with the reference
        val ref = """{"kind":"named","name":"Event","pkg":"github.com/charmbracelet/ultraviolet","pkgName":"uv"}"""
        val opaque = gen(pkg("p", funcs = fn("F", results = p("", ref)))).getValue("go/github.com/charmbracelet/ultraviolet.kt")
        assertHas(opaque, "@gokotlin.GoName(name = \"Event\", pkg = \"github.com/charmbracelet/ultraviolet\", pkgName = \"uv\")")
        // agreeing names (also past a `/vN` element) add nothing
        assertLacks(gen(pkg("example.com/x/v2", types = struct("T")).replace("\"name\":\"v2\"", "\"name\":\"x\"")).getValue("go/example.com/x/v2.kt"), "pkgName")
    }

    @Test fun `a named empty interface is Any and its alias needs no question mark (P-105)`() {
        val ev = """{"name":"Event","kind":"interface","underlying":{"kind":"interface"},"methods":[],"implements":[]}"""
        val msg = """{"name":"Msg","kind":"alias","underlying":${named("Event", "p")}}"""
        val text = one("p", types = "$ev,$msg", funcs = fn("Send", params = p("m", named("Msg", "p")), results = p("", named("Event", "p"))))
        assertHas(text, "public typealias Event = @gokotlin.GoNamedType(name = \"Event\", pkg = \"p\") Any?", "public typealias Msg = Event", "fun send(m: Msg): Event")
        assertLacks(text, "Event?", "Msg?", "external interface Event")
    }

    @Test fun `a type that the package mentions but does not declare is opaque in the package itself`() {
        val text = one("p", funcs = fn("F", results = p("", named("hidden", "p"))))
        assertHas(text, "fun f(): hidden", "public external class hidden")
    }

    @Test fun `a package type with a standard name makes the standard type qualified`() {
        val text = one("math/big", types = struct("Int", methods = method("Cmp", params = p("y", ptr(named("Int", "math/big"))), results = p("", int))))
        assertHas(text, "public fun cmp(y: Int?): kotlin.Int")
    }

    // ------------------------------------------------------------ determinism, header, files

    @Test fun `every file says that it is generated and the output does not depend on the order of the input`() {
        val a = pkg("a", types = struct("A"), funcs = fn("F", results = p("", named("T", "c"))))
        val b = pkg("b", types = struct("B"))
        val first = StubGenerator.generate(listOf(a, b))
        val second = StubGenerator.generate(listOf(b, a))
        assertEquals(first.map { it.path to it.text }, second.map { it.path to it.text })
        for (f in first) assertTrue(f.text.startsWith("// Code generated by gokt "), f.path)
        assertEquals(first.map { it.text }, StubGenerator.generate(listOf(a, b)).map { it.text })
    }

    @Test fun `files are written below the bindings directory and stale ones are removed`(@TempDir dir: Path) {
        val json = dir.resolve("json").also { Files.createDirectories(it) }
        Files.writeString(json.resolve("net_http.json"), pkg("net/http", funcs = fn("Get")))
        val out = dir.resolve("bindings")
        Files.createDirectories(out.resolve("go/old"))
        Files.writeString(out.resolve("go/old/stale.kt"), "x")
        val written = StubGenerator.generate(listOf(json.resolve("net_http.json")), out)
        assertEquals(listOf(out.resolve("go/net/http.kt")), written)
        assertFalse(Files.exists(out.resolve("go/old/stale.kt")))
        val again = Files.readString(out.resolve("go/net/http.kt"))
        StubGenerator.generate(listOf(json.resolve("net_http.json")), out)
        assertEquals(again, Files.readString(out.resolve("go/net/http.kt")))
    }

    @Test fun `a bind file of another schema version is refused`(@TempDir dir: Path) {
        val (code, err) = NativeStubs.refusal(pkg("p").replace("\"schemaVersion\":1", "\"schemaVersion\":2"), dir)
        assertEquals(1, code, err)
        assertTrue(err.contains("schema version 2"), err)
    }

    // ------------------------------------------------------------ interfaces of packages that do not import each other (P-540, ADR-0066)

    private val speak = method("Speak", results = p("", string))
    private val ptrSpeak = method("Speak", results = p("", string), ptrRecv = true)
    private val speaker = methodSet(iface("Speaker", methods = speak), "Speak()(string)")

    @Test fun `P-540 a class has the interfaces of other packages whose methods it has, in the order of their names and whatever the order of the files`() {
        val dog = pkg("shapes", types = methodSet(struct("Dog", methods = ptrSpeak), "Speak()(string)", "Write([]uint8)(int,error)") + "," + methodSet(struct("Mute"), "Hum()"))
        val draw = pkg("draw", types = speaker)
        val apart = pkg("apart", types = speaker)
        val files = gen(dog, draw, apart)
        assertHas(files.getValue("go/shapes.kt"), "class Dog : go.apart.Speaker, go.draw.Speaker {", "    public fun speak(): String\n")
        assertLacks(files.getValue("go/shapes.kt"), "override", "class Mute :")
        assertEquals(files, gen(apart, draw, dog).toSortedMap())
        // the same class without the other packages: no other member, only no supertype
        assertEquals(files.getValue("go/shapes.kt").replace(" : go.apart.Speaker, go.draw.Speaker", ""), gen(dog).getValue("go/shapes.kt"))
    }

    @Test fun `P-540 a pointer method of a defined type, a sealed, a generic and an empty interface give no supertype`() {
        val text = gen(
            pkg("shapes", types = methodSet(namedType("Level", int, methods = ptrSpeak + "," + method("Hum")), "Hum()") + "," + methodSet(struct("Dog", methods = ptrSpeak), "Speak()(string)", "shapes.seal()")),
            pkg(
                "draw",
                types = speaker + "," + methodSet(iface("Sealed", methods = speak), "Speak()(string)", "draw.seal()") + "," + iface("Any") + "," +
                    methodSet(iface("Hidden"), "shapes.seal()") + "," + iface("Generic", methods = speak),
            ),
        ).getValue("go/shapes.kt")
        assertHas(text, "class Level {", "class Dog : go.draw.Speaker {")
    }

    @Test fun `P-540 an implementation by pointer that bind names is no supertype of a defined type, which Kotlin holds as the value`() {
        val byPointer = """{"iface":"p.Speaker","viaPointer":true}"""
        val text = one("p", types = speaker + "," + namedType("Level", int, methods = ptrSpeak, impl = byPointer) + "," + struct("Dog", methods = ptrSpeak, impl = byPointer))
        assertHas(text, "class Level {", "class Dog : Speaker {")
    }

    @Test fun `P-540 an interface extends one of another package with fewer methods, never one with the same methods`() {
        val loud = methodSet(iface("Loud", methods = method("Shout") + "," + speak), "Shout()", "Speak()(string)")
        val files = gen(pkg("a", types = loud), pkg("b", types = speaker), pkg("c", types = speaker))
        assertHas(files.getValue("go/a.kt"), "interface Loud : go.b.Speaker, go.c.Speaker {")
        assertHas(files.getValue("go/b.kt"), "interface Speaker {")
        assertHas(files.getValue("go/c.kt"), "interface Speaker {")
    }

    @Test fun `P-540 a method that the interface has with nullable parameters keeps the member of the class first`() {
        val pen = pkg("base", types = struct("Pen"))
        val visit = "Visit(*base.Pen)()"
        val params = p("p", ptr(named("Pen", "base")))
        val dog = pkg("shapes", types = methodSet(struct("Dog", methods = method("Visit", params = params, ptrRecv = true)), visit))
        val visitor = pkg("far", types = methodSet(iface("Visitor", methods = method("Visit", params = params)), visit))
        val alone = gen(pen, dog).getValue("go/shapes.kt")
        val text = gen(pen, dog, visitor).getValue("go/shapes.kt")
        assertHas(alone, "    public fun visit(p: go.base.Pen?)\n")
        assertHas(text, "class Dog : go.far.Visitor {", "    public fun visit(p: go.base.Pen?)\n")
        assertTrue(Regex("@kotlin.internal.LowPriorityInOverloadResolution\\n.*\\n    public override fun visit\\(p: go.base.Pen\\)").containsMatchIn(text), text)
        assertLacks(alone, "LowPriorityInOverloadResolution")
    }

    @Test fun `P-540 a constant of a defined integer, string or bool type names its value, one of any other type does not`() {
        val text = one(
            "p",
            types = namedType("Level", int) + "," + namedType("Weight", basic("float64")),
            values = const("High", named("Level", "p"), "1") + "," + const("Heavy", named("Weight", "p"), "1.5") + "," + const("Size", int, "3") + "," + variable("Now", named("Level", "p")),
        )
        assertHas(text, "name = \"High\", pkg = \"p\", value = \"1\")")
        assertLacks(text, "value = \"1.5\"", "value = \"3\"")
    }

    @Test fun `P-868 a type whose held value has Error is a GoErrorValue, and an error parameter takes one`() {
        val err = method("Error", results = p("", string))
        val ptrErr = method("Error", results = p("", string), ptrRecv = true)
        val text = one(
            "p",
            types = methodSet(namedType("Errno", int, methods = err), "Error()(string)") + "," + methodSet(struct("PathError", methods = ptrErr), "Error()(string)") + "," +
                namedType("Level", int, methods = ptrErr) + "," + methodSet(iface("Sink", methods = method("Put", params = p("err", error))), "Put(error)()"),
            funcs = fn("Is", params = p("err", error) + "," + p("target", error)) + "," + fn("Join", params = p("errs", slice(error)), variadic = true) + "," + fn("All", params = p("errs", slice(error))),
        )
        assertHas(text, "class Errno : GoErrorValue", "class PathError : GoErrorValue", "fun `is`(err: GoErrorValue?, target: GoErrorValue?)", "fun join(vararg errs: GoErrorValue?)", "fun all(errs: List<GoError?>)")
        assertLacks(text, "class Level : GoErrorValue")
        // the member that a Kotlin class implements keeps the exception, the extension takes the Go value
        assertHas(text, "public fun put(err: GoError?)", "public external fun Sink.put(err: GoErrorValue?)")
    }
}
