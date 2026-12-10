package gokotlin.driver

import gokotlin.frontend.Diagnostic
import gokotlin.frontend.LibraryNames
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-148 (GK-004): the hint `(import gokotlin.X)` on `Unresolved reference 'X'.`, and the name table it is read from (derived from the shipped library sources). */
class UnresolvedLibraryNameTest {
    private fun error(message: String, severity: Severity = Severity.ERROR) = Diagnostic(severity, "a.kt", 2, 2, message)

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
        val d = unresolvedLibraryName(error("Unresolved reference 'GoTags'."))
        assertEquals("Unresolved reference 'GoTags'. (import gokotlin.GoTags)", d.message)
        assertEquals(2, d.line)
        assertEquals(2, d.col)
        assertEquals("Unresolved reference 'server'. (import gokotlin.http.server)", unresolvedLibraryName(error("Unresolved reference 'server'.")).message)
    }

    @Test
    fun `a name that moved from a library to a Go binding gets the binding's import (P-162)`() {
        assertEquals(listOf("gokotlin.concurrent"), LibraryNames.packagesOf("seconds"))
        assertEquals(emptyList<String>(), LibraryNames.packagesOf("background"))
        assertEquals(listOf("go.context"), LibraryNames.goPackagesOf("background"))
        assertEquals(emptyList<String>(), LibraryNames.goPackagesOf("seconds"))
        assertEquals("Unresolved reference 'background'. (import go.context.background)", unresolvedLibraryName(error("Unresolved reference 'background'.")).message)
        assertEquals("Unresolved reference 'todo'. (import go.context.todo)", unresolvedLibraryName(error("Unresolved reference 'todo'.")).message)
        assertEquals("Unresolved reference 'seconds'. (import gokotlin.concurrent.seconds)", unresolvedLibraryName(error("Unresolved reference 'seconds'.")).message)
    }

    @Test
    fun `other messages and other severities are unchanged`() {
        for (message in listOf(
            "Unresolved reference 'NoSuchLibraryName'.",
            "Unresolved reference 'GoTags' on receiver of type 'Unit'.",
            "Unresolved reference 'GoTags'",
            "Type mismatch: inferred type is Int but String was expected",
        )) {
            assertEquals(message, unresolvedLibraryName(error(message)).message, message)
        }
        val warning = error("Unresolved reference 'GoTags'.", Severity.WARNING)
        assertEquals(warning, unresolvedLibraryName(warning))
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
    fun `an import of a default-imported name from another package says that it needs no import (P-180)`(@TempDir dir: Path) {
        val file = dir.resolve("a.kt")
        Files.writeString(file, "import gokotlin.concurrent.Chan\nimport gokotlin.concurrent.go as spawn\nimport gokotlin.nosuch.Chan\n\nfun main() {\n    val c = Chan<Int>(1)\n}\n")
        fun d(line: Int, col: Int, name: String) = unresolvedLibraryName(Diagnostic(Severity.ERROR, file.toString(), line, col, "Unresolved reference '$name'."), null).message
        assertEquals("Unresolved reference 'Chan'. (Chan is in package kotlin, which every file imports: no import needed)", d(1, 28, "Chan"))
        assertEquals("Unresolved reference 'go'. (go is in package kotlin, which every file imports: import kotlin.go as spawn)", d(2, 28, "go"))
        // a package segment of the import, and a use outside an import, keep the message
        assertEquals("Unresolved reference 'nosuch'.", d(3, 17, "nosuch"))
        assertEquals("Unresolved reference 'Chan'.", d(6, 13, "Chan"))
        // a relative file is read below the root
        val relative = unresolvedLibraryName(Diagnostic(Severity.ERROR, "a.kt", 1, 28, "Unresolved reference 'Chan'."), dir).message
        assertEquals("Unresolved reference 'Chan'. (Chan is in package kotlin, which every file imports: no import needed)", relative)
    }

    @Test
    fun `the golden concurrent_named_imports imports every public name of gokotlin_concurrent by name (P-180)`() {
        val golden = Path.of("../../tests/golden/concurrent_named_imports/concurrent_named_imports.kt").toAbsolutePath().normalize()
        val imported = Regex("""(?m)^import gokotlin\.concurrent\.(\w+)$""").findAll(Files.readString(golden)).map { it.groupValues[1] }.toSortedSet().toList()
        val names = LibraryNames.namesOf("gokotlin.concurrent")
        assertEquals(true, "withLock" in names && "seconds" in names && "Group" in names, names.toString())
        assertEquals(names, imported)
    }
}
