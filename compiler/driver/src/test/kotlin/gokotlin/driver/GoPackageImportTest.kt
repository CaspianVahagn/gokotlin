package gokotlin.driver

import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.Severity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-165 (GK-028): `import go.crypto.sha256` is one diagnostic at the import; the unresolved uses of `sha256` in the same file are its consequences and are dropped.
 * P-199: the frontend bridge decides it on the FIR tree (the import, the receiver-less unresolved references); the cases compile real sources.
 */
class GoPackageImportTest {
    @TempDir
    lateinit var dir: Path

    /** The errors of `a.kt` ([main]) next to a file declaring [pkg], as `line:col message`. */
    private fun errors(main: String, pkg: String): List<String> {
        val files = listOf(Files.writeString(dir.resolve("pkg.kt"), "package $pkg\n\nfun new(): Int = 1\n"), Files.writeString(dir.resolve("a.kt"), main))
        return FrontendBridge.analyze(files, FrontendOptions(root = dir)).diagnostics.filter { it.file == "a.kt" && it.severity == Severity.ERROR }.map { "${it.line}:${it.col} ${it.message}" }
    }

    @Test
    fun `a Go package imported as a qualifier is one diagnostic and its unresolved uses are dropped`() {
        val got = errors("import go.crypto.sha256\n\nfun main() {\n    val h = sha256.new()\n    val s: String = 1\n}\n", "go.crypto.sha256")
        assertEquals(
            listOf("1:18 Go packages are imported with .* or by member: import go.crypto.sha256.* or import go.crypto.sha256.<member>", "5:19 Initializer type mismatch: expected 'String', actual 'Int'."),
            got,
        )
    }

    @Test
    fun `another import and other messages are unchanged`() {
        assertEquals(
            listOf("1:13 Packages cannot be imported.", "4:13 Unresolved reference 'strs'."),
            errors("import util.strs\n\nfun main() {\n    println(strs.new())\n}\n", "util.strs"),
        )
    }
}
