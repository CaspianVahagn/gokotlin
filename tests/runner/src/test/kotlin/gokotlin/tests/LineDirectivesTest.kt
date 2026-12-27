package gokotlin.tests

import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LineDirectivesTest {
    private fun problem(dir: Path, directive: String): String? {
        val kt = Files.writeString(dir.resolve("a.kt"), "fun main() {\n}\n")
        val go = Files.writeString(dir.resolve("a.go"), "package main\n\n$directive\nfunc main() {}\n")
        return LineDirectives.problem(listOf(go), listOf(kt))
    }

    @Test fun `a place inside the source is fine, also the column behind a line`(@TempDir d: Path) {
        assertNull(problem(d, "//line a.kt:1:13"))
        assertNull(problem(d, "//line a.kt:2:1"))
        assertNull(problem(d, "//line @gokt-library/Other.kt:48:1")) // no source of the case
    }

    @Test fun `a line or column past the end is reported (P-732)`(@TempDir d: Path) {
        assertTrue("2 lines" in problem(d, "//line a.kt:3:1")!!)
        assertTrue("line 2 of a.kt" in problem(d, "//line ../a.kt:2:17514")!!)
    }
}
