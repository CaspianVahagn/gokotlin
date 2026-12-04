package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path

/** P-50: the supported Go range is enforced by `gokt build` ("Go 1.26 or newer required"). */
class GoVersionCheckTest {
    @Test
    fun `the minor is read from release, release candidate and distribution strings`() {
        assertEquals(26, GoVersionCheck.minor("go1.26.11"))
        assertEquals(27, GoVersionCheck.minor("go1.27rc1"))
        assertEquals(27, GoVersionCheck.minor("go1.27.2-X:nodwarf5"))
        assertEquals(9, GoVersionCheck.minor("go1.9"))
        assertNull(GoVersionCheck.minor("devel go1.28-abc"))
        assertNull(GoVersionCheck.minor("unknown"))
    }

    @Test
    fun `older minors are a problem, the supported range and newer minors are not`() {
        for (v in listOf("go1.25.9", "go1.24", "go1.9.7")) {
            val p = GoVersionCheck.problem(v)
            assertTrue(p != null && p.startsWith("Go 1.26 or newer required") && p.contains(v), "$v: $p")
        }
        for (v in listOf("go1.26.0", "go1.26.11", "go1.27.2-X:nodwarf5", "go1.28rc1", "devel go1.29-abc")) assertNull(GoVersionCheck.problem(v), v)
    }

    @Test
    fun `build stops with the message on an old go and does not touch gen`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("go.mod"), "module example.com/old\n\ngo 1.26\n")
        val src = Files.createDirectories(dir.resolve("src/main/kotlin"))
        Files.writeString(src.resolve("A.kt"), "fun main() { println(1) }\n")
        val bytes = ByteArrayOutputStream()
        val outcome = Gokt.build(dir, PrintStream(bytes, true), goVersion = { "go1.25.4" })
        assertEquals(1, outcome.exitCode)
        assertTrue(bytes.toString().contains("gokt: Go 1.26 or newer required (found go1.25.4)"), bytes.toString())
        assertFalse(Files.exists(dir.resolve("gen")))
    }
}
