package gokotlin.driver

import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.LibraryNames
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-148 (GK-004): the hint `(import gokotlin.X)` on `Unresolved reference 'X'.`, and the name table it is read from (derived from the shipped library sources).
 * P-199: the hint is the frontend bridge's, decided on the diagnostic's parameters and the FIR tree; the cases compile real sources.
 */
class UnresolvedLibraryNameTest {
    @TempDir
    lateinit var dir: Path

    /** The errors of [main] (`a.kt`, with the [others] files `name -> text`) as `line:col message`. */
    private fun errors(main: String, others: Map<String, String> = emptyMap()): List<String> {
        val files = others.map { (name, text) -> Files.writeString(dir.resolve(name), text) } + listOf(Files.writeString(dir.resolve("a.kt"), main))
        return FrontendBridge.analyze(files, FrontendOptions(root = dir)).diagnostics.filter { it.file == "a.kt" && it.severity == Severity.ERROR }.map { "${it.line}:${it.col} ${it.message}" }
    }

    @Test
    fun `the annotations of package gokotlin are in the table`() {
        for (name in listOf("GoTags", "GoTag", "GoName", "GoEmbed", "GoBuild", "GoBlankImport", "GoOverloads", "GoNamedType")) {
            assertEquals(listOf("gokotlin"), LibraryNames.packagesOf(name), name)
        }
        assertEquals(listOf("gokotlin"), LibraryNames.packagesOf("embedded"))
    }

    @Test
    fun `the packages gokotlin dot names are in the table, the internal and unknown names are not`() {
        assertEquals(listOf("gokotlin.http"), LibraryNames.packagesOf("server"))
        assertEquals(listOf("gokotlin.sync"), LibraryNames.packagesOf("WaitGroup"))
        assertEquals(emptyList<String>(), LibraryNames.packagesOf("NoSuchLibraryName"))
        assertEquals(emptyList<String>(), LibraryNames.packagesOf("println"))
    }

    @Test
    fun `an unresolved library name gets the import that brings it in`() {
        assertEquals(
            listOf("2:2 Unresolved reference 'GoTags'. (import gokotlin.GoTags)", "5:5 Unresolved reference 'server'. (import gokotlin.http.server)"),
            errors("// the position is Kotlin's\n@GoTags(\"json\") data class X(val a: Int)\n\nfun main() {\n    server()\n}\n"),
        )
    }

    @Test
    fun `a name that moved from a library to a Go binding gets the binding's import (P-162)`() {
        assertEquals(listOf("gokotlin.concurrent"), LibraryNames.packagesOf("seconds"))
        assertEquals(emptyList<String>(), LibraryNames.packagesOf("background"))
        assertEquals(listOf("go.context"), LibraryNames.goPackagesOf("background"))
        assertEquals(emptyList<String>(), LibraryNames.goPackagesOf("seconds"))
        assertEquals(
            listOf(
                "2:5 Unresolved reference 'background'. (import go.context.background)",
                "3:5 Unresolved reference 'todo'. (import go.context.todo)",
                "4:13 Unresolved reference 'seconds'. (import gokotlin.concurrent.seconds)",
            ),
            errors("fun main() {\n    background()\n    todo()\n    println(seconds)\n}\n"),
        )
    }

    @Test
    fun `other errors are unchanged`() {
        // P-199: the hint reads the factory and parameters of `UNRESOLVED_REFERENCE` / `UNRESOLVED_IMPORT`, not the message: a message of another shape, or a warning
        // with that text, cannot reach it; the warning that the frontend does report keeps its message
        val main = "fun main() {\n    NoSuchLibraryName()\n    val u = Unit\n    u.GoTags\n    val s: String = 1\n    println(s)\n}\n"
        assertEquals(
            listOf(
                "2:5 Unresolved reference 'NoSuchLibraryName'.",
                "4:7 Unresolved reference 'GoTags' on receiver of type 'Unit'.",
                "5:19 Initializer type mismatch: expected 'String', actual 'Int'.",
            ),
            errors(main),
        )
    }

    @Test
    fun `the interop names of package kotlin are default-imported (P-180)`() {
        for (name in listOf("Chan", "RecvChan", "SendChan", "go", "defer", "select", "ptr")) assertEquals("kotlin", LibraryNames.defaultImportPackageOf(name), name)
        assertEquals("kotlin.collections", LibraryNames.defaultImportPackageOf("listOf"))
        assertEquals("kotlin.io", LibraryNames.defaultImportPackageOf("println"))
        // not default-imported: kotlin.math, kotlinx.coroutines, the gokotlin libraries
        assertEquals(null, LibraryNames.defaultImportPackageOf("sqrt"))
        assertEquals(null, LibraryNames.defaultImportPackageOf("launch"))
        assertEquals(null, LibraryNames.defaultImportPackageOf("GoTags"))
        assertEquals(null, LibraryNames.defaultImportPackageOf("NoSuchLibraryName"))
    }

    @Test
    fun `no default-imported name is also a name of a gokotlin library (P-180)`() {
        // the import hint of P-180 wins over the one of P-148 on an import line; a name in both would need both hints
        for (name in listOf("Chan", "go", "defer", "select", "ptr", "listOf", "println")) assertEquals(emptyList<String>(), LibraryNames.packagesOf(name), name)
    }

    @Test
    fun `an import of a default-imported name from another package says that it needs no import (P-180)`() {
        val main = "import gokotlin.concurrent.Chan\nimport gokotlin.concurrent.go as spawn\nimport gokotlin.nosuch.Chan\n\nfun main() {\n    val c = Chan<Int>(1)\n    println(c)\n}\n"
        assertEquals(
            listOf(
                "1:28 Unresolved reference 'Chan'. (Chan is in package kotlin, which every file imports: no import needed)",
                "2:28 Unresolved reference 'go'. (go is in package kotlin, which every file imports: import kotlin.go as spawn)",
                // a package segment of the import keeps the message (the use of `Chan` outside the import resolves to `kotlin.Chan`)
                "3:17 Unresolved reference 'nosuch'.",
            ),
            errors(main, mapOf("concurrent.kt" to "package gokotlin.concurrent\n\nfun other() = 1\n")),
        )
    }

    @Test
    fun `the golden concurrent_named_imports imports every public name of gokotlin_concurrent by name (P-180)`() {
        val golden = Path.of("../../tests/golden/concurrent_named_imports/concurrent_named_imports.kt").toAbsolutePath().normalize()
        val imported = Regex("""(?m)^import gokotlin\.concurrent\.(\w+)$""").findAll(Files.readString(golden)).map { it.groupValues[1] }.toSortedSet().toList()
        val names = LibraryNames.namesOf("gokotlin.concurrent")
        assertEquals(true, "withLock" in names && "seconds" in names && "Group" in names, names.toString())
        assertEquals(names, imported)
    }

    @Test
    fun `an unresolved extension of a library gets its import when the receiver matches (P-187)`() {
        assertEquals(listOf("gokotlin.concurrent"), LibraryNames.extensionPackagesOf("withCancel", "Context"))
        assertEquals(listOf("gokotlin.concurrent"), LibraryNames.extensionPackagesOf("withLock", "go.sync.Mutex"))
        assertEquals(emptyList<String>(), LibraryNames.extensionPackagesOf("withCancel", "String"))
        assertEquals(emptyList<String>(), LibraryNames.extensionPackagesOf("GoTags", "Unit"))
        assertEquals(
            listOf(
                "3:7 Unresolved reference 'withCancel' on receiver of type 'Context'. (import gokotlin.concurrent.withCancel)",
                "4:7 Unresolved reference 'withTimeout' on receiver of type 'Context?'. (import gokotlin.concurrent.withTimeout)",
                "5:7 Unresolved reference 'withCancel' on receiver of type 'Int'.",
            ),
            errors("class Context\nfun f(c: Context, n: Context?, i: Int) {\n    c.withCancel()\n    n.withTimeout()\n    i.withCancel()\n}\n"),
        )
    }
}
