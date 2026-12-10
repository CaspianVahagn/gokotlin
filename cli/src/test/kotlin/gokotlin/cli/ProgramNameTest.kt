package gokotlin.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-149 (GK-007): the `program` key of `gokt.yaml` names the directory `gen/cmd/<program>` of the program; without it the layout is unchanged. */
class ProgramNameTest {
    /** A module whose `fun main` is in `package genki.cli`, with [config] as its `gokt.yaml` (none when null). */
    private fun project(dir: Path, config: String?): Path {
        Files.writeString(dir.resolve("go.mod"), "module example.com/genki\n\ngo 1.26\n")
        val src = dir.resolve("src/main/kotlin/genki/cli")
        Files.createDirectories(src)
        Files.writeString(src.resolve("Main.kt"), "package genki.cli\n\nfun main() {\n    println(\"hi\")\n}\n")
        if (config != null) Files.writeString(dir.resolve("gokt.yaml"), config)
        return dir
    }

    @Test
    fun `program names the directory of the program`(@TempDir dir: Path) {
        val layout = ProjectLayout.load(project(dir, "program: genki\n"))
        assertEquals("gen/cmd/genki", layout.genDir)
        assertEquals("./gen/cmd/genki", layout.goTarget)
        assertEquals(dir.resolve("gen/cmd/genki"), layout.outDir)
        assertEquals("main", layout.target("genki.cli").name)
    }

    @Test
    fun `without the key the directory is the last segment of the package of fun main`(@TempDir dir: Path) {
        val layout = ProjectLayout.load(project(dir, null))
        assertEquals("gen/cmd/cli", layout.genDir)
        assertEquals(dir.resolve("gen/cmd/cli"), layout.outDir)
    }

    @Test
    fun `an invalid program name is an error that names the line of gokt yaml`(@TempDir dir: Path) {
        val message = assertThrows<ProjectException> { ProjectLayout.load(project(dir, "source: src/main/kotlin\nprogram: gen-ki\n")) }.message!!
        assertTrue(message.startsWith("gokt.yaml:2: 'program' needs a Go identifier"), message)
    }
}
