package gokotlin.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

/**
 * P-206 (Q553): the program selection of `goktRun` / `goktDebug` ([programFile]) over the shared corpus `tests/main-detection`: it finds what the `<text>` column of
 * expected.txt says (the column the native `gokt add` is checked against too; cli's MainDetectionCorpusTest checks the parse and documents where the two differ).
 */
class ProgramFileTest {
    private val corpus = File(System.getProperty("gokt.repoRoot")).resolve("tests/main-detection")

    @Test
    fun `programFile finds the program of a project of each case of the corpus`(@TempDir tmp: Path) {
        val cases = corpus.resolve("expected.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
            val w = line.substringBefore('#').trim().split(Regex("\\s+"))
            w[0] to (w[2] == "main")
        }
        assertEquals(corpus.resolve("cases").list()!!.sorted(), cases.map { it.first }.sorted())
        for ((name, text) in cases) {
            val project = tmp.resolve(name.removeSuffix(".kt")).toFile()
            project.resolve("src/main/kotlin").mkdirs()
            project.resolve("go.mod").writeText("module example.com/p\n\ngo 1.26\n")
            corpus.resolve("cases/$name").copyTo(project.resolve("src/main/kotlin/$name"))
            assertEquals(if (text) "src/main/kotlin/$name" else null, programFile(project)?.replace(File.separatorChar, '/'), name)
        }
    }
}
