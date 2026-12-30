import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P-206 (Q553): the native `gokt add` finds the program with the text rule [mainDeclaredIn]; the shared corpus `tests/main-detection` says what it must find (the `<text>`
 * column of expected.txt), the same corpus that cli's MainDetectionCorpusTest runs through the parse and the Gradle plugin's rule (`gokt-jvm add` runs this one, P-252d).
 */
class MainDeclarationTest : TempDirTest() {
    private class Case(val name: String, val text: Boolean)

    private fun cases(): List<Case> {
        val out = mutableListOf<Case>()
        for (line in readText(findUp("tests/main-detection/expected.txt")).split("\n")) {
            if (line.isEmpty() || line.startsWith("#")) continue
            val hash = line.indexOf("#")
            val words = (if (hash >= 0) line.substring(0, hash) else line).split(" ").filter { it.isNotEmpty() }
            assertEquals(3, words.size, line)
            out.add(Case(words[0], words[2] == "main"))
        }
        return out
    }

    @Test
    fun `the text rule reads every case of the corpus as expected`() {
        val dir = findUp("tests/main-detection/cases")
        val cases = cases()
        assertEquals(listNames(dir).sorted(), cases.map { it.name }.sorted())
        val wrong = mutableListOf<String>()
        for (c in cases) if (mainDeclaredIn(readText(join(dir, c.name))) != c.text) wrong.add(c.name)
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `gokt add finds the program of a project of each case`() {
        val dir = findUp("tests/main-detection/cases")
        val tmp = tempDir()
        for (c in cases()) {
            val project = join(tmp, c.name.substring(0, c.name.length - 3))
            writeText(join(project, "src", "main", "kotlin", c.name), readText(join(dir, c.name)))
            val found = mainFileOf(project)
            if (c.text) assertEquals("src/main/kotlin/${c.name}", found, c.name) else assertNull(found, c.name)
        }
    }

    @Test
    fun `a project whose only entry is an annotated suspend fun main after a license comment is a program, no library`() {
        val ws = join(tempDir(), "ws")
        assertEquals(0, runInit(InitOptions(ws, "example.com/ws", null, false, null, "v1.2.3", false, true)))
        assertEquals(0, runAdd(parseAdd(listOf("lib", "core"))!!, ws))
        assertEquals(0, runAdd(parseAdd(listOf("app", "app-a"))!!, ws))
        writeText(join(ws, "app-a", "src", "main", "kotlin", "Main.kt"), "/*\n * Copyright 2026 The Authors\n */\npackage app\n\n@Suppress(\"RedundantSuspendModifier\")\nsuspend fun main() {\n    println(\"hi\")\n}\n")
        assertEquals("src/main/kotlin/Main.kt", mainFileOf(join(ws, "app-a")))
        // a program is no dependency: `gokt add dep core app-a` refuses it
        assertEquals(1, runAdd(parseAdd(listOf("dep", "core", "app-a"))!!, ws))
        assertTrue(!readText(join(ws, "core", "gokt.yaml")).contains("app-a"))
    }
}
