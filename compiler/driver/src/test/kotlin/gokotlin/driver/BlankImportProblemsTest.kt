package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-205: the `@file:GoBlankImport` paths are read from the parsed file (ADR-0013), every form the frontend accepts, at the position of the annotation. */
class BlankImportProblemsTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize()
    private val bindings = GoBindings(repo.resolve("bind"), repo.resolve("build/test-bindings"))

    private fun problems(dir: Path, text: String): List<String> {
        val f = dir.resolve("Main.kt").also { Files.writeString(it, text) }
        return bindings.blankImportProblems(listOf(f), dir).map { it.substringBefore(": not a Go package") }
    }

    @Test
    fun `every form of the annotation is checked, a known package and a comment are not reported`(@TempDir dir: Path) {
        val got = problems(
            dir,
            """
            @file:GoBlankImport("example.org/nope/driver") // the driver
            @file:GoBlankImport("time/tzdata")
            @file:gokotlin.GoBlankImport(path = "example.org/named") @file:GoBlankImport(${"\"\"\""}example.org/raw${"\"\"\""})
            @file:[GoBlankImport("example.org/list") GoBuild("linux")]
              @file:Blank("example.org/alias")
            // @file:GoBlankImport("example.org/comment")

            package app

            import gokotlin.GoBlankImport
            import gokotlin.GoBlankImport as Blank

            val s = "@file:GoBlankImport(\"example.org/string\")"
            """.trimIndent() + "\n",
        )
        assertEquals(
            listOf(
                "Main.kt:1:1: error: @GoBlankImport(\"example.org/nope/driver\")",
                "Main.kt:3:1: error: @GoBlankImport(\"example.org/named\")",
                "Main.kt:3:58: error: @GoBlankImport(\"example.org/raw\")",
                "Main.kt:4:8: error: @GoBlankImport(\"example.org/list\")",
                "Main.kt:5:3: error: @GoBlankImport(\"example.org/alias\")",
            ),
            got,
        )
    }

    @Test
    fun `a file without the annotation, or with a path that is no literal, has no problem here`(@TempDir dir: Path) {
        assertEquals(emptyList<String>(), problems(dir, "package app\n\nfun main() {}\n"))
        // the backend reports a path that is no string literal (`@GoBlankImport needs a string literal`)
        assertEquals(emptyList<String>(), problems(dir, "@file:GoBlankImport(P)\n\npackage app\n\nconst val P = \"example.org/x\"\n"))
    }
}
