package gokotlin.driver

import gokotlin.frontend.Diagnostic
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-165 (GK-028): `import go.crypto.sha256` is one diagnostic at the import; the unresolved uses of `sha256` in the same file are its consequences and are dropped. */
class GoPackageImportTest {
    @Test
    fun `a Go package imported as a qualifier is one diagnostic and its unresolved uses are dropped`(@TempDir dir: Path) {
        val file = dir.resolve("a.kt")
        Files.writeString(file, "import go.crypto.sha256\n\nfun main() {\n    val h = sha256.new()\n}\n")
        fun d(line: Int, message: String) = Diagnostic(Severity.ERROR, file.toString(), line, 1, message)
        val mapped = goPackageImports(listOf(d(1, "Packages cannot be imported."), d(4, "Unresolved reference 'sha256'."), d(4, "Unresolved reference 'new'."), d(3, "Some other error.")), null)
        assertEquals(
            listOf("Go packages are imported with .* or by member: import go.crypto.sha256.* or import go.crypto.sha256.<member>", "Unresolved reference 'new'.", "Some other error."),
            mapped.map { it.message },
        )
    }

    @Test
    fun `another import and other messages are unchanged`(@TempDir dir: Path) {
        val file = dir.resolve("b.kt")
        Files.writeString(file, "import java.util.Date\n")
        val ds = listOf(Diagnostic(Severity.ERROR, file.toString(), 1, 1, "Packages cannot be imported."), Diagnostic(Severity.ERROR, file.toString(), 2, 1, "Unresolved reference 'x'."))
        assertEquals(ds, goPackageImports(ds, null))
    }
}
