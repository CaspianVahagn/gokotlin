import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `gokt add --move-root` (P-174; `gokt-jvm add` runs it since P-252d): the text rewrites table-checked, and a move on disk. launcherCheck pins a whole flow (launcher/testdata/scaffold.txt). */
class MoveRootTest : TempDirTest() {
    private val v = "v1.2.3"

    /** The plugin line of a split root script, `ROOT(<line>)`, after checking the text around it. */
    private fun rootLine(text: String): String {
        val lines = text.split("\n")
        assertEquals("plugins {", lines[1])
        assertEquals("}", lines[3])
        assertEquals("", lines[4])
        assertEquals(5, lines.size)
        return "ROOT(${lines[2].trim()})"
    }

    private fun split(build: String, catalog: String): Pair<String, String>? {
        val s = MoveRoot.splitBuild(build, catalog) ?: return null
        return Pair(rootLine(s.first), s.second)
    }

    @Test
    fun `the text rewrites of the move keep every other byte`() {
        val id = "id(\"io.github.caspianvahagn.gokotlin\")"
        assertEquals(Pair("ROOT($id version \"v1\" apply false)", "plugins { $id } // pinned\n"), split("plugins { $id version \"v1\" } // pinned\n", ""))
        assertEquals(Pair("ROOT($id apply false)", "plugins {\r\n    $id\r\n    base\r\n}\r\n"), split("plugins {\r\n    $id\r\n    base\r\n}\r\n", ""))
        val catalog = "[plugins]\n\"gokt-plugin\" = { id = \"io.github.caspianvahagn.gokotlin\", version = \"v2\" }\n"
        assertEquals(Pair("ROOT(alias(libs.plugins.gokt.plugin) apply false)", "plugins {\n    $id\n}\n"), split("plugins {\n    alias(libs.plugins.gokt.plugin)\n}\n", catalog))
        assertNull(MoveRoot.splitBuild("plugins {\n    alias(libs.plugins.other)\n}\n", catalog), "an alias of another plugin")
        assertNull(MoveRoot.splitBuild("plugins {\n    // $id\n}\n", ""), "a comment is no declaration")
        assertNull(MoveRoot.splitBuild("subprojects { }\nplugins { $id }\n", ""))

        assertEquals("dependencies:\n  - path: \"../../lib\" # outside\n  - module: x@v1\n  -   path:   '../core'\n",
            MoveRoot.rewriteYamlPaths("dependencies:\n  - path: \"../lib\" # outside\n  - module: x@v1\n  -   path:   './core'\n", false) { if (it == "../lib") "../../lib" else if (it == "./core") "../core" else null })
        assertEquals("source: a\npath: x\n", MoveRoot.rewriteYamlPaths("source: s\npath: x\n", true) { "a" }, "a top-level path: is no dependency")
        assertEquals("replace a => ../x\r\nreplace (\r\n\tb v1 => ../y // c\r\n\tc => d v2\r\n)\r\n",
            MoveRoot.rewriteGoModReplaces("replace a => ./x\r\nreplace (\r\n\tb v1 => ./y // c\r\n\tc => d v2\r\n)\r\n") { "../" + it.removePrefix("./") })
        assertEquals("file(\"N\") project.file(\"N\") layout.projectDirectory.file(\"N\") rootProject.file(\"o\") myfile(\"o\") buildDirectory.file(\"o\") file(\"\$x\") file(\"\")",
            MoveRoot.rewriteFileCalls("file(\"o\") project.file(\"o\") layout.projectDirectory.file(\"o\") rootProject.file(\"o\") myfile(\"o\") buildDirectory.file(\"o\") file(\"\$x\") file(\"\")") { "N" })
        assertEquals("go 1.26\n\nuse (\n\t./d // the root\n\t./core\n)\n", MoveRoot.goWorkMoved("go 1.26\n\nuse (\n\t. // the root\n\t./core\n)\n", "d"))
        assertEquals("use ./d\r\nuse ./x\r\n", MoveRoot.goWorkMoved("use ./\r\nuse ./x\r\n", "d"))
        assertEquals("<configuration default=\"false\" name=\"d goktRun\" type=\"GradleRunConfiguration\">\n<option value=\":d:goktRun\" />\n<option value=\"goktRunner x\" />\n",
            MoveRoot.rewriteRunConfiguration("<configuration default=\"false\" name=\"goktRun\" type=\"GradleRunConfiguration\">\n<option value=\"goktRun\" />\n<option value=\"goktRunner x\" />\n", "d"))
        assertEquals("a/\n/gen\n/d/gen\n#/src\n", MoveRoot.gitignoreCopies("a/\n/gen\n#/src\n", "d", listOf("gen", "src")))
        assertEquals("/gen\n/d/gen\n", MoveRoot.gitignoreCopies("/gen\n/d/gen\n", "d", listOf("gen")), "a copy that is there already is not added again")

        val root = "/w"
        val owned = listOf("go.mod", "src")
        val newBase = "/w/d"
        assertEquals("../core", MoveRoot.remap(root, "d", owned, root, newBase, "./core", false))
        assertEquals("../core", MoveRoot.remap(root, "d", owned, root, newBase, "core", false))
        assertNull(MoveRoot.remap(root, "d", owned, root, newBase, "src/main/kotlin", false))
        assertEquals("../../x", MoveRoot.remap(root, "d", owned, root, newBase, "../x", true))
        assertEquals("../d", MoveRoot.remap(root, "d", owned, "/w/web", "/w/web", "..", false))
        assertEquals("../d", MoveRoot.remap(root, "d", owned, "/w/web", "/w/web", "../", true))
        assertEquals("../d/src/x", MoveRoot.remap(root, "d", owned, "/w/web", "/w/web", "../src/x", true))
        assertNull(MoveRoot.remap(root, "d", owned, "/w/web", "/w/web", "../other", true))
        assertEquals("/w/d/src", MoveRoot.remap(root, "d", owned, root, newBase, "/w/src", false))
        assertNull(MoveRoot.remap(root, "d", owned, root, newBase, "/elsewhere", false))
    }

    @Test
    fun `a published project moves into a directory and the root becomes a workspace, a refused move writes nothing`() {
        val top = tempDir()
        val root = join(top, "app0")
        assertEquals(0, runInit(InitOptions(root, "example.com/app0", null, false, null, v, false, false)))
        val build = readText(join(root, "build.gradle.kts"))
        // refused: a Go file of the root module outside the moved entries, an existing directory
        writeText(join(root, "tools", "gen.go"), "package tools\n")
        assertEquals(1, runAdd(parseAdd(listOf("app", "app1", "--move-root", "app0"))!!, root))
        assertFalse(exists(join(root, "app0")) || exists(join(root, "app1")) || exists(join(root, "go.work")))
        go.os.removeAll(join(root, "tools"))
        assertEquals(2, runAdd(parseAdd(listOf("app", "app1", "--move-root", "gen"))!!, root))
        assertEquals(2, runAdd(parseAdd(listOf("app", "app1", "--move-root", "app1"))!!, root))
        assertNull(parseAdd(listOf("dep", ".", "core", "--move-root", "x")))
        assertEquals(build, readText(join(root, "build.gradle.kts")))

        assertEquals(0, runAdd(parseAdd(listOf("app", "app1", "--move-root", "./app0/"))!!, root))
        for (f in listOf("go.mod", "gokt.yaml", "src", ".run/goktRun.run.xml")) assertFalse(exists(join(root, f)), "$f left in the root")
        assertTrue(isFile(join(root, "app0", "src", "main", "kotlin", "Main.kt")))
        assertTrue(readText(join(root, "build.gradle.kts")).contains("id(\"io.github.caspianvahagn.gokotlin\") version \"$v\" apply false"))
        assertTrue(readText(join(root, "app0", "build.gradle.kts")).startsWith("plugins {\n    id(\"io.github.caspianvahagn.gokotlin\")\n}\n"))
        assertEquals(listOf("use ./app0", "use ./app1"), readText(join(root, "go.work")).split("\n").filter { it.startsWith("use ") })
        assertTrue(readText(join(root, ".run", "app0-goktRun.run.xml")).contains("<option value=\":app0:goktRun\" />"))
        assertTrue(readText(join(root, "gradle.properties")).endsWith("gokt.modulePrefix=example.com/app0\n"))
        // the native gokt sees a workspace now: the root is no project, both directories are
        assertNull(findProjectRoot(root))
        assertEquals(root, findWorkspaceRoot(root))
        assertEquals(listOf("app0", "app1"), includedProjects(root))
        assertEquals("1.2.3", pinnedVersion(join(root, "app0")))
    }
}
