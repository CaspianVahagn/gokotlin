package gokotlin.driver

import gokotlin.backend.ClosedWorld
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.goast.BasicLit
import gokotlin.goast.Binary
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Index
import gokotlin.goast.Selector
import gokotlin.goast.Unary
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-401 (ADR-0057 "Gate"): the closed set of a `--prod` compile, from the lowered IR: the exclusions, tests adding an implementation, SAM conversions, local and anonymous classes.
 * A Go supertype keeps nothing open since Q1030 (owner 2026-12-20); it needs binding stubs, so golden `prod_exclusions` (`Label : go.fmt.Stringer`, direct) pins it.
 */
class ClosedWorldTest {
    private val repo = Path.of("../..").toAbsolutePath().normalize()

    /** The lowered files of [sources] (name -> text) and the closed world of them. */
    private fun world(dir: Path, sources: Map<String, String>, libraryFiles: Set<String> = emptySet(), testFiles: Set<String> = emptySet(), constrained: Set<String> = emptySet()): Pair<ClosedWorld, List<IrFile>> {
        val paths = sources.map { (name, text) -> dir.resolve(name).also { Files.writeString(it, text) } }
        val fe = FrontendBridge.analyze(paths, FrontendOptions(root = repo)) as FrontendResult.Success
        val diagnostics = GoktDiagnostics()
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, diagnostics))
        assertFalse(diagnostics.hasErrors, diagnostics.all.toString())
        fun abs(n: String) = dir.resolve(n).toString()
        return ClosedWorld.compute(fe.userFiles, libraryFiles.map(::abs).toSet(), testFiles.map(::abs).toSet(), emptySet(), constrained.map(::abs).toSet()) to fe.userFiles
    }

    private fun classes(files: List<IrFile>): Map<String, IrClass> {
        val out = LinkedHashMap<String, IrClass>()
        for (f in files) f.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { element.acceptChildrenVoid(this) }
            override fun visitClass(declaration: IrClass) { out.putIfAbsent(declaration.name.asString(), declaration); super.visitClass(declaration) }
        })
        return out
    }

    /** `Closed(K)` or `Open(REASON)` of class [name], `none` for a class without a verdict. */
    private fun verdict(w: ClosedWorld, files: List<IrFile>, name: String): String {
        val c = classes(files)[name] ?: return "missing"
        return when (val v = w.verdict(c)) {
            null -> "none"
            is ClosedWorld.Verdict.Closed -> "Closed(${v.implementation.name})"
            is ClosedWorld.Verdict.Open -> "Open(${v.reason})"
        }
    }

    @Test
    fun `one implementation is closed, the exclusions are open with their reason`(@TempDir dir: Path) {
        val (w, files) = world(dir, mapOf("a.kt" to """
            interface One { fun f(): Int }
            class OnlyOne : One { override fun f() = 1 }
            abstract class Base { abstract fun g(): Int }
            class Leaf : Base() { override fun g() = 2 }
            interface Obj { fun h(): Int }
            object Single : Obj { override fun h() = 3 }
            interface Two { fun f(): Int }
            class TwoA : Two { override fun f() = 1 }
            class TwoB : Two { override fun f() = 2 }
            interface None { fun f(): Int }
            interface Gen<T> { fun get(): T }
            class GenImpl : Gen<Int> { override fun get() = 1 }
            abstract class Failure(m: String) : Exception(m) { abstract fun code(): Int }
            class NotFound : Failure("nf") { override fun code() = 404 }
            open class OpenOnly { open fun v() = 1 }
            interface ByEnum { fun e(): Int }
            enum class E : ByEnum { A; override fun e() = 0 }
            interface ByValue { fun s(): Int }
            value class V(val x: Int) : ByValue { override fun s() = x }
            interface ByGeneric { fun w(): Int }
            class GenericImpl<T>(val t: T) : ByGeneric { override fun w() = 5 }
            interface ByCompanion { fun m(): Int }
            class Owner { companion object : ByCompanion { override fun m() = 3 } }
            sealed interface Shape
            class Circle : Shape
            fun main() {}
        """.trimIndent()))
        val expected = linkedMapOf(
            "One" to "Closed(OnlyOne)", "Base" to "Closed(Leaf)", "Obj" to "Closed(Single)",
            "Two" to "Open(SEVERAL_IMPLEMENTATIONS)", "None" to "Open(NO_IMPLEMENTATION)", "Gen" to "Open(GENERIC)",
            "Failure" to "Open(THROWABLE)", "OpenOnly" to "Open(NOT_NAMEABLE)", "ByEnum" to "Open(NOT_NAMEABLE)", "ByValue" to "Open(NOT_NAMEABLE)",
            "ByGeneric" to "Open(NOT_NAMEABLE)", "ByCompanion" to "Open(NOT_NAMEABLE)", "Shape" to "Closed(Circle)",
            // a final class is no Go interface: no verdict
            "OnlyOne" to "none", "Leaf" to "none",
        )
        assertEquals(expected, expected.keys.associateWith { verdict(w, files, it) })
    }

    @Test
    fun `a test source adds an implementation, and one declared there is never called from main code`(@TempDir dir: Path) {
        val main = """
            interface Store { fun load(): String }
            class FileStore : Store { override fun load() = "f" }
            interface Clock { fun now(): Int }
            fun use(s: Store, c: Clock) = s.load() + c.now()
        """.trimIndent()
        val test = """
            class FakeStore : Store { override fun load() = "fake" }
            class TestClock : Clock { override fun now() = 1 }
        """.trimIndent()
        val (mainOnly, mainFiles) = world(dir.resolve("m").also { Files.createDirectories(it) }, mapOf("main.kt" to main))
        assertEquals("Closed(FileStore)", verdict(mainOnly, mainFiles, "Store"))
        assertEquals("Open(NO_IMPLEMENTATION)", verdict(mainOnly, mainFiles, "Clock"))
        val (withTests, files) = world(dir.resolve("t").also { Files.createDirectories(it) }, mapOf("main.kt" to main, "main_test.kt" to test), testFiles = setOf("main_test.kt"))
        assertEquals("Open(SEVERAL_IMPLEMENTATIONS)", verdict(withTests, files, "Store"))
        assertEquals("Open(NOT_NAMEABLE)", verdict(withTests, files, "Clock"), "the only implementation is in a _test.go file, which main code cannot name")
    }

    @Test
    fun `a SAM conversion is one more implementation of the fun interface and its superinterfaces`(@TempDir dir: Path) {
        val (w, files) = world(dir, mapOf("a.kt" to """
            interface Named { fun name(): String }
            fun interface Rule : Named { fun check(x: Int): Boolean; override fun name() = "r" }
            fun interface Format { fun format(x: Int): String }
            class Hex : Format { override fun format(x: Int) = x.toString(16) }
            fun interface Lonely { fun go(): Int }
            fun main() { val r = Rule { it > 0 }; println(r.check(1)); println(Lonely { 1 }.go()) }
        """.trimIndent()))
        assertEquals("Open(SAM_CONVERSION)", verdict(w, files, "Rule"))
        assertEquals("Open(SAM_CONVERSION)", verdict(w, files, "Named"))
        assertEquals("Open(SAM_CONVERSION)", verdict(w, files, "Lonely"), "the func type alone has no class to call")
        assertEquals("Closed(Hex)", verdict(w, files, "Format"))
    }

    @Test
    fun `local and anonymous classes are implementations, and no type to call`(@TempDir dir: Path) {
        val (w, files) = world(dir, mapOf("a.kt" to """
            interface A { fun a(): Int }
            class NamedA : A { override fun a() = 1 }
            fun anon(): A = object : A { override fun a() = 2 }
            interface L { fun l(): Int }
            class NamedL : L { override fun l() = 1 }
            fun local(): L { class LocalL : L { override fun l() = 2 }; return LocalL() }
            interface OnlyAnon { fun o(): Int }
            fun onlyAnon(): OnlyAnon = object : OnlyAnon { override fun o() = 3 }
        """.trimIndent()))
        assertEquals("Open(SEVERAL_IMPLEMENTATIONS)", verdict(w, files, "A"))
        assertEquals("Open(SEVERAL_IMPLEMENTATIONS)", verdict(w, files, "L"))
        assertEquals("Open(NOT_NAMEABLE)", verdict(w, files, "OnlyAnon"))
    }

    @Test
    fun `the types of a library compiled with the program and of @GoBuild files are never closed`(@TempDir dir: Path) {
        val (w, files) = world(dir, mapOf(
            "lib.kt" to "package lib\ninterface Codec { fun encode(): String }\nclass Json : Codec { override fun encode() = \"{}\" }\n",
            "app.kt" to "package app\ninterface Sink { fun put(s: String) }\nclass Out : Sink { override fun put(s: String) { println(s) } }\ninterface Probe { fun probe(): Int }\n",
            "probe_linux.kt" to "@file:gokotlin.GoBuild(\"linux\")\npackage app\nclass LinuxProbe : Probe { override fun probe() = 1 }\n",
        ), libraryFiles = setOf("lib.kt"), constrained = setOf("probe_linux.kt"))
        assertEquals("none", verdict(w, files, "Codec"), "rule 6: a library type is no candidate")
        assertEquals("Closed(Out)", verdict(w, files, "Sink"))
        assertEquals("Open(CONSTRAINED)", verdict(w, files, "Probe"), "another selection of the build has another implementation")
    }

    @Test
    fun `an argument is inert when evaluating it has no effect and no panic but a nil dereference`() {
        val x = Ident("x")
        assertTrue(ClosedWorld.inert(x))
        assertTrue(ClosedWorld.inert(BasicLit.string("s", null)))
        assertTrue(ClosedWorld.inert(Selector(Selector(x, "a"), "b")))
        assertTrue(ClosedWorld.inert(Binary("+", x, Ident("y"))))
        assertTrue(ClosedWorld.inert(Unary("&", CompositeLit(GoType.Named(null, "P"), listOf(x)))))
        assertTrue(ClosedWorld.inert(Conversion(GoType.Named(null, "int64"), x)))
        assertFalse(ClosedWorld.inert(Call(Ident("f"), emptyList())), "a call has effects")
        assertFalse(ClosedWorld.inert(Unary("<-", x)), "a receive")
        assertFalse(ClosedWorld.inert(Index(x, listOf(Ident("i")))), "an index may panic out of bounds")
        assertFalse(ClosedWorld.inert(Binary("/", x, Ident("y"))), "a division by zero panics")
        assertFalse(ClosedWorld.inert(Binary("==", x, Ident("y"))), "an interface compare may panic")
        assertFalse(ClosedWorld.inert(Conversion(GoType.Pointer(GoType.Array(BasicLit.int(4L, null), GoType.Named(null, "byte"))), x)), "a slice to array pointer conversion may panic")
        assertFalse(ClosedWorld.inert(Binary("+", x, Call(Ident("f"), emptyList()))), "nested")
    }

    @Test
    fun `export builds, library mode and dev builds make no direct calls`(@TempDir dir: Path) {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, "interface I { fun f(): Int }\nclass K : I { override fun f() = 1 }\nfun use(i: I) = i.f()\nfun main() { println(use(K())) }\n")
        fun go(out: String, exportCheck: Boolean, closed: Boolean): String {
            val r = Driver.compile(listOf(src), dir.resolve(out), dir, exportCheck = exportCheck, closedWorld = closed)
            assertTrue(r.ok, r.diagnostics.toString())
            return Files.readString(dir.resolve("$out/t.go"))
        }
        assertTrue("i.(*K).F()" in go("prod", exportCheck = false, closed = true))
        assertFalse(".(*K)" in go("dev", exportCheck = false, closed = false))
        assertFalse(".(*K)" in go("export", exportCheck = true, closed = true), "rule 3: an export build has no closed world")
        assertNull(Driver.compile(listOf(src), dir.resolve("dev2"), dir).closedWorldDirect, "a dev compile has no closed world")
        val lib = dir.resolve("lib").also { Files.createDirectories(it) }.resolve("l.kt")
        Files.writeString(lib, "package lib\ninterface I { fun f(): Int }\nclass K : I { override fun f() = 1 }\nfun use(i: I) = i.f()\n")
        val r = Driver.compileLibrary(listOf(lib), dir.resolve("libout"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        assertNull(r.closedWorldDirect, "rule 4: library mode has no closed world")
    }
}
