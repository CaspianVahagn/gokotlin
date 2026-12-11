package gokotlin.cli

import gokotlin.driver.MainDeclaration
import gokotlin.driver.SourceFacts
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/**
 * P-206 (Q553): the shared corpus `tests/main-detection` through the detectors of the JVM side: the parse ([SourceFacts], what `gokt build` and the project layout use), the JVM
 * `gokt add` ([Add.mainFile]) and the text rule of the tools without a parser ([MainDeclaration], compiled into the Gradle plugin; the native launcher has a copy that
 * `launcher/src/test/kotlin/MainDeclarationTest.kt` runs over the same corpus). `expected.txt` documents the cases where the text rule and the parse differ.
 */
class MainDetectionCorpusTest {
    private val dir = Path.of(System.getProperty("gokt.repoRoot")).resolve("tests/main-detection")

    private class Case(val name: String, val parse: Boolean, val text: Boolean, val why: String?)

    private fun cases(): List<Case> = Files.readAllLines(dir.resolve("expected.txt")).filter { it.isNotBlank() && !it.startsWith("#") }.map { line ->
        val why = line.substringAfter('#', "").trim().ifEmpty { null }
        val w = line.substringBefore('#').trim().split(Regex("\\s+"))
        require(w.size == 3 && w[1] in setOf("main", "-") && w[2] in setOf("main", "-")) { "bad line in expected.txt: $line" }
        Case(w[0], w[1] == "main", w[2] == "main", why)
    }

    @Test
    fun `the corpus and its expectations list the same cases, and every difference between parse and text rule is explained`() {
        val listed = cases().map { it.name }
        val files = Files.list(dir.resolve("cases")).use { s -> s.map { it.fileName.toString() }.sorted().toList() }
        assertEquals(files, listed.sorted())
        assertEquals(listed.distinct(), listed)
        for (c in cases()) if (c.parse != c.text) assertTrue(c.why != null, "${c.name}: the parse and the text rule differ, say why in expected.txt")
        assertTrue(cases().any { it.parse } && cases().any { !it.parse })
    }

    @Test
    fun `the parse reads every case as expected`() {
        val wrong = cases().filter { SourceFacts.of(Files.readString(dir.resolve("cases/${it.name}"))).declaresMain != it.parse }.map { it.name }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `the text rule reads every case as expected`() {
        val wrong = cases().filter { MainDeclaration.declaredIn(Files.readString(dir.resolve("cases/${it.name}"))) != it.text }.map { it.name }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `gokt add of the JVM CLI finds the program of a project as the parse does`(@TempDir tmp: Path) {
        for (c in cases()) {
            val project = tmp.resolve(c.name.removeSuffix(".kt"))
            Files.createDirectories(project.resolve("src/main/kotlin"))
            Files.copy(dir.resolve("cases/${c.name}"), project.resolve("src/main/kotlin/${c.name}"))
            assertEquals(if (c.parse) "src/main/kotlin/${c.name}" else null, Add.mainFile(project), c.name)
        }
    }
}
