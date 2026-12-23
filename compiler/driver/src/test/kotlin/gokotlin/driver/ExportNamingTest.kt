package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.Phases
import gokotlin.backend.codegen.GoNaming
import gokotlin.backend.codegen.GoPackage
import gokotlin.backend.codegen.PackageMap
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-37, ADR-0030: `@GoName` in user code, the export check of the naming pass, and the `internal` names that Go can only see because a project has several packages. */
class ExportNamingTest {
    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val overloads = "fun show(n: Int): String = \"n\"\nfun show(s: String): String = \"s\"\nfun main() {\n    println(show(1) + show(\"a\"))\n}\n"

    @Test
    fun `an exported overload is an error only when exporting`(@TempDir dir: Path) {
        val src = write(dir, "src/o.kt", overloads)
        val normal = Driver.compile(listOf(src), dir.resolve("out1"), dir)
        assertEquals(0, normal.exitCode, normal.diagnostics.toString())
        assertTrue(Files.readString(dir.resolve("out1/o.go")).contains("func Show_Int("))
        val export = Driver.compile(listOf(src), dir.resolve("out2"), dir, exportCheck = true)
        assertEquals(1, export.exitCode)
        assertTrue(export.diagnostics.any { "o.kt:1:1: error: exported overload `show` has the Go names Show_Int, Show_String" in it }, export.diagnostics.toString())
    }

    @Test
    fun `GoName names the overload and the references agree`(@TempDir dir: Path) {
        val src = write(dir, "src/o.kt", "import gokotlin.GoName\n\n@GoName(\"ShowInt\")\nfun show(n: Int): String = \"n\"\nfun show(s: String): String = \"s\"\nfun main() {\n    println(show(1) + show(\"a\"))\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir, exportCheck = true)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        val go = Files.readString(dir.resolve("out/o.go"))
        assertTrue("func ShowInt(" in go && "func Show(" in go && "ShowInt(1) + Show(\"a\")" in go, go)
    }

    @Test
    fun `a user GoName is not read as a binding stub`(@TempDir dir: Path) {
        // the stub reading of the call codegen must not take a user declaration for a Go function (it has no package)
        val src = write(dir, "src/o.kt", "import gokotlin.GoName\n\n@GoName(\"Twice\")\nfun twice(n: Int): Int = n * 2\nfun main() {\n    println(twice(4))\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        assertTrue("func Twice(n int) int" in Files.readString(dir.resolve("out/o.go")))
    }

    @Test
    fun `internal declarations of a multi-package project are listed as exported only by the package boundary`(@TempDir dir: Path) {
        val a = write(dir, "src/a/A.kt", "package a\n\ninternal fun hidden(): Int = 1\n\nfun shown(): Int = 2\n\nprivate fun own(): Int = 3\n")
        val b = write(dir, "src/b/B.kt", "package b\n\nimport a.hidden\n\nfun use(): Int = hidden()\n")
        val fe = FrontendBridge.analyze(listOf(a, b), FrontendOptions(root = dir))
        check(fe is FrontendResult.Success) { fe.diagnostics.joinToString { it.render() } }
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, GoktDiagnostics()))
        val names = GoNaming(fe.userFiles, PackageMap { GoPackage("m/gen/$it", it) })
        assertEquals(listOf("Hidden"), names.internalExports.map { it.goName })
        // one Go package: internal is unexported, nothing to list
        assertTrue(GoNaming(fe.userFiles).internalExports.isEmpty())
    }

    @Test
    fun `the helper of a default argument that another package calls is listed as internal (P-230)`(@TempDir dir: Path) {
        val a = write(dir, "src/a/A.kt", "package a\n\nprivate val start = 1\n\nfun count(from: Int = start): Int = from\n\nfun local(): Int = count()\n")
        val b = write(dir, "src/b/B.kt", "package b\n\nimport a.count\n\nfun use(): Int = count()\n")
        val fe = FrontendBridge.analyze(listOf(a, b), FrontendOptions(root = dir))
        check(fe is FrontendResult.Success) { fe.diagnostics.joinToString { it.render() } }
        val diagnostics = GoktDiagnostics()
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, diagnostics))
        assertTrue(diagnostics.all.isEmpty(), diagnostics.all.toString())
        val names = GoNaming(fe.userFiles, PackageMap { GoPackage("m/gen/$it", it) })
        assertEquals(listOf("CountDefaultFrom"), names.internalExports.map { it.goName })
        assertEquals(listOf("internal a CountDefaultFrom"), names.apiMarks().map { "${it.mark} ${it.kotlinPackage} ${it.name}" })
    }

    @Test
    fun `protected members of a multi-package project are exported and marked protected (P-328)`(@TempDir dir: Path) {
        val a = write(dir, "src/a/A.kt", "package a\n\nopen class Base protected constructor() {\n    protected var name: String = \"a\"\n    protected open fun label(): String = name\n    fun shown(): String = label()\n}\n")
        val b = write(dir, "src/b/B.kt", "package b\n\nimport a.Base\n\nclass Sub : Base() {\n    override fun label(): String = \"b\" + super.label() + name\n}\n")
        val fe = FrontendBridge.analyze(listOf(a, b), FrontendOptions(root = dir))
        check(fe is FrontendResult.Success) { fe.diagnostics.joinToString { it.render() } }
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, GoktDiagnostics()))
        val marks = GoNaming(fe.userFiles, PackageMap { GoPackage("m/gen/$it", it) }).apiMarks().map { "${it.mark} ${it.kotlinPackage} ${it.name}" }
        assertTrue(marks.containsAll(listOf("protected a Base.Label", "protected a Base.Name")), marks.toString())
        // the protected constructor is no member: the subclass of another package runs it through InitBase
        assertTrue(marks.none { "NewBase" in it }, marks.toString())
        // one Go package: protected is unexported, nothing to mark
        assertTrue(GoNaming(fe.userFiles).apiMarks().none { it.mark == "protected" && "Label" in it.name })
    }

    @Test
    fun `a member is not the method that Go calls by itself, with the exact signature only (P-445)`(@TempDir dir: Path) {
        val src = write(dir, "src/m.kt", """
            import gokotlin.GoName

            class A(val n: Int) {
                fun string(): String = "a"
                fun goString(): String = "g"
                fun error(): String = "e"
                fun HashCode(): Int = 1
                fun Equals(o: Any?): Boolean = true
                @Throws fun marshalText(): List<UByte> = emptyList()
                @Throws fun unmarshalText(p: List<UByte>) {}
            }
            class B(val n: Int) {
                fun string(key: String): String = key
                fun error(message: String): String = message
                fun goString(): String? = null
                fun hashCode(seed: Int): Int = seed
                fun len(): Int = 1
                fun less(i: Int, j: Int): Boolean = i < j
                fun swap(i: Int, j: Int) {}
                fun unwrap(): Int = 1
                @Throws fun marshalText(): List<Byte> = emptyList()
            }
            class C(val string: String) { override fun toString(): String = string }
            class D(val n: Int) { @GoName("String") fun string(): String = "d" }
            class E(val n: Int) { fun string(): String = "e"; fun string(n: Int): String = "e" }
        """.trimIndent())
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        val go = Files.readString(dir.resolve("out/m.go"))
        val methods = Regex("(?m)^func \\(\\w+ \\*([A-Z])\\) (\\w+)\\(").findAll(go).map { it.groupValues[1] + "." + it.groupValues[2] }.toList()
        assertEquals(
            listOf("A.String_", "A.GoString_", "A.Error_", "A.HashCode_", "A.Equals_", "A.marshalText", "A.unmarshalText", "A.MarshalText_", "A.UnmarshalText_"),
            methods.filter { it.startsWith("A.") },
        )
        assertEquals(listOf("B.String", "B.Error", "B.GoString", "B.HashCode", "B.Len", "B.Less", "B.Swap", "B.Unwrap", "B.marshalText", "B.MarshalText"), methods.filter { it.startsWith("B.") })
        assertEquals(listOf("C.String"), methods.filter { it.startsWith("C.") })
        assertTrue("String_ string" in go, go)
        assertEquals(listOf("D.String"), methods.filter { it.startsWith("D.") })
        assertEquals(listOf("E.String_None", "E.String_Int"), methods.filter { it.startsWith("E.") })
    }

    @Test
    fun `GoName cannot take the String of a class with toString (P-445)`(@TempDir dir: Path) {
        val src = write(dir, "src/m.kt", "import gokotlin.GoName\n\nclass A(val n: Int) {\n    @GoName(\"String\") fun text(): String = \"a\"\n    override fun toString(): String = \"t\"\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertEquals(1, r.exitCode)
        assertTrue(r.diagnostics.any { "@GoName(\"String\") is taken" in it }, r.diagnostics.toString())
    }
}
