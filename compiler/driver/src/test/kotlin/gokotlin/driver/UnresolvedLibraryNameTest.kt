package gokotlin.driver

import gokotlin.frontend.Diagnostic
import gokotlin.frontend.LibraryNames
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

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
}
