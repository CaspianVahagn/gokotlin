import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `gokt init --workspace` and `gokt add` (P-169, P-170; `gokt-jvm add` runs these since P-252d): the text edits table-driven, and the files of a workspace. */
class AddTest : TempDirTest() {
    private val B = BuildFiles.BEGIN
    private val E = BuildFiles.END
    private val S = BuildFiles.SETTINGS_INTRO

    /** One case: [input] edited gives [expected] (null: unchanged), or a problem that contains [problem] and leaves the text as it is. */
    private class Case(val name: String, val input: String, val expected: String?, val problem: String? = null)

    private fun check(cases: List<Case>, edit: (String) -> TextEdit) {
        for (c in cases) {
            val r = edit(c.input)
            if (c.problem != null) {
                val p = r.problem
                assertNotNull(p, c.name)
                assertTrue(p.contains(c.problem), "${c.name}: $p")
                assertEquals(c.input, r.text, "${c.name}: a refusal changes nothing")
                assertFalse(r.changed, c.name)
                continue
            }
            assertNull(r.problem, c.name)
            assertEquals(c.expected ?: c.input, r.text, c.name)
            assertEquals(c.expected != null, r.changed, c.name)
            val again = edit(r.text)
            assertEquals(r.text, again.text, "${c.name}: second run")
            assertFalse(again.changed, "${c.name}: second run")
        }
    }

    @Test
    fun `settings include goes into the marker block, appended once, kept elsewhere`() {
        check(listOf(
            Case("empty file", "", "$S\n$B\ninclude(\"core\")\n$E\n"),
            Case("no markers, user content kept", "rootProject.name = \"app0\"\n\n// my comment\nplugins { }\n",
                "rootProject.name = \"app0\"\n\n// my comment\nplugins { }\n\n$S\n$B\ninclude(\"core\")\n$E\n"),
            Case("no trailing newline", "rootProject.name = \"x\"", "rootProject.name = \"x\"\n\n$S\n$B\ninclude(\"core\")\n$E\n"),
            Case("trailing blank line is not doubled", "a\n\n", "a\n\n$S\n$B\ninclude(\"core\")\n$E\n"),
            Case("empty block", "x\n$B\n$E\ny\n", "x\n$B\ninclude(\"core\")\n$E\ny\n"),
            Case("block with lines keeps order", "$B\ninclude(\"b\")\n// note\ninclude(\"a\")\n$E\n", "$B\ninclude(\"b\")\n// note\ninclude(\"a\")\ninclude(\"core\")\n$E\n"),
            Case("indented markers", "  $B\n  $E\n", "  $B\n  include(\"core\")\n  $E\n"),
            Case("already inside", "$B\ninclude(\"core\")\n$E\n", null),
            Case("already outside the block, with a colon", "include(\":core\")\n$B\n$E\n", null),
            Case("in a list outside", "include(\"a\", \"core\")\n", null),
            Case("a comment does not count", "// include(\"core\")\n$B\n$E\n", "// include(\"core\")\n$B\ninclude(\"core\")\n$E\n"),
            Case("CRLF", "a\r\n$B\r\n$E\r\n", "a\r\n$B\r\ninclude(\"core\")\r\n$E\r\n"),
            Case("CRLF appended", "a\r\n", "a\r\n\r\n$S\r\n$B\r\ninclude(\"core\")\r\n$E\r\n"),
            Case("begin only", "$B\n", null, "add by hand:\n  include(\"core\")"),
            Case("end only", "$E\n", null, "not one pair"),
            Case("reversed", "$E\n$B\n", null, "not one pair"),
            Case("two pairs", "$B\n$E\n$B\n$E\n", null, "not one pair"),
        )) { BuildFiles.settingsInclude(it, "core") }
    }

    @Test
    fun `go work use lines, single and blocks, normalized`() {
        check(listOf(
            Case("template", "go 1.26\n\n$B\n$E\n", "go 1.26\n\n$B\nuse .\nuse ./core\n$E\n"),
            Case("hand-written use block", "go 1.26\n\nuse (\n\t.\n\t./core/\n)\n", null),
            Case("one of two there", "go 1.26\n\nuse .\n", "go 1.26\n\nuse .\n\n${BuildFiles.GO_WORK_INTRO}\n$B\nuse ./core\n$E\n"),
            // P-850: the block of 0.22.2 is found by its markers, the intro line above them stays as it is
            Case("the block of 0.22.2", "go 1.26\n\n// gokotlin projects of this build: gokt add writes the use lines between the markers; keep them.\n$B\nuse ./core\n$E\n", "go 1.26\n\n// gokotlin projects of this build: gokt add writes the use lines between the markers; keep them.\n$B\nuse ./core\nuse .\n$E\n"),
            Case("quoted and commented", "go 1.26\nuse \"./core\" // lib\nuse ./ // root\n", null),
            Case("broken markers", "go 1.26\n$E\n", null, "add by hand:\n  use .\n  use ./core"),
        )) { BuildFiles.goWorkUse(it, listOf(".", "./core")) }
        for ((input, expected) in listOf("./core" to "core", "core/" to "core", "\"./a/./b/\"" to "a/b", "." to ".", "./" to ".", ".." to "..", "../core" to "../core", "/abs/x/" to "/abs/x")) {
            assertEquals(expected, BuildFiles.normalizeDir(input), input)
        }
    }

    @Test
    fun `gokt yaml dependencies keep comments and order`() {
        check(listOf(
            Case("no key: appended", "source: src/main/kotlin\n", "source: src/main/kotlin\n\ndependencies:\n  - path: ../core\n"),
            Case("empty file", "", "dependencies:\n  - path: ../core\n"),
            Case("commented example stays", "# dependencies:\n#   - path: ../lib\n", "# dependencies:\n#   - path: ../lib\n\ndependencies:\n  - path: ../core\n"),
            Case("block, comments and the next key kept", "dependencies:\n  # first\n  - path: ../a   # the a\n\n  - module: m/x@v1.0.0\n# about program\nprogram: p\n",
                "dependencies:\n  # first\n  - path: ../a   # the a\n\n  - module: m/x@v1.0.0\n  - path: ../core\n# about program\nprogram: p\n"),
            Case("item indentation is kept", "dependencies:\n    - path: ../a\n", "dependencies:\n    - path: ../a\n    - path: ../core\n"),
            Case("item fields on two lines", "dependencies:\n  - module: m/x@v1.0.0\n    # note\nsource: s\n", "dependencies:\n  - module: m/x@v1.0.0\n    # note\n  - path: ../core\nsource: s\n"),
            Case("empty value", "dependencies:\nsource: s\n", "dependencies:\n  - path: ../core\nsource: s\n"),
            Case("an indented comment of an empty list comes first", "dependencies: # libs\n  # none yet\n\n# next\nprogram: p\n", "dependencies: # libs\n  # none yet\n  - path: ../core\n\n# next\nprogram: p\n"),
            Case("empty flow list with a comment", "dependencies: []  # none yet\nprogram: p\n", "dependencies: # none yet\n  - path: ../core\nprogram: p\n"),
            Case("quoted key", "\"dependencies\":\n  - path: ../a\n", "\"dependencies\":\n  - path: ../a\n  - path: ../core\n"),
            Case("listed already, another spelling", "dependencies:\n  - path: \"../core/\"\n", null),
            Case("a nested key named dependencies is not the top-level one", "bind:\n  dependencies: x\n", "bind:\n  dependencies: x\n\ndependencies:\n  - path: ../core\n"),
            Case("CRLF", "source: s\r\ndependencies:\r\n  - path: ../a\r\n", "source: s\r\ndependencies:\r\n  - path: ../a\r\n  - path: ../core\r\n"),
            Case("flow list with items", "dependencies: [../a]\n", null, "gokt.yaml:1: `dependencies:` holds '[../a]'"),
            Case("scalar", "x: 1\ndependencies: ../a\n", null, "gokt.yaml:2:"),
        )) { BuildFiles.yamlDependency(it, "../core") }
        assertEquals("src/main/kotlin", BuildFiles.configSource(""))
        assertEquals("kt", BuildFiles.configSource("bind:\n  transitive: true\nsource: ./kt/ # here\n"))
        assertEquals("src/main/kotlin", BuildFiles.configSource("bind:\n  source: x\n"))
    }

    @Test
    fun `an edited gokt yaml of the template parses and lists the dependency after the others`() {
        val template = addTemplate("gokt.yaml.tmpl", emptyList())
        var text = template
        for (p in listOf("../core", "../util", "..")) text = BuildFiles.yamlDependency(text, p).text
        assertEquals(listOf<String?>("../core", "../util", ".."), GoktYaml.parse(text).dependencies.map { it.path })
        // the comments of the template are all still there
        val lines = text.split("\n")
        for (line in template.split("\n")) if (line.startsWith("#")) assertTrue(lines.contains(line), line)
        val withBlock = "source: src/main/kotlin # here\ndependencies:\n  - module: github.com/x/y@v1.2.3\n"
        assertEquals(listOf<String?>("github.com/x/y", null), GoktYaml.parse(BuildFiles.yamlDependency(withBlock, "./core").text).dependencies.map { it.module })
    }

    @Test
    fun `rt require and replace, names and identifiers`() {
        val mod = "module example.com/app0\n\ngo 1.26\n\nrequire (\n\tgithub.com/google/uuid v1.6.0\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.4.0 // pinned\n)\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ../gokotlin/rt\n"
        assertEquals("v0.4.0", rtRequireOf(mod))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt => ../../gokotlin/rt", rtReplaceOf(mod))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt v0.4.0 => ../rt", rtReplaceOf("replace (\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.4.0 => ./rt\n)\n"))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt => /abs/rt", rtReplaceOf("replace github.com/CaspianVahagn/gokotlin/rt => /abs/rt\n"))
        assertEquals("", rtReplaceOf("module x\n"))
        assertEquals("v1.0.0", rtRequireOf("require github.com/CaspianVahagn/gokotlin/rt v1.0.0\n"))
        assertNull(rtRequireOf("module x\n"))
        assertEquals("app_a", goIdentOf("app-a"))
        assertEquals("_9lives", goIdentOf("9lives"))
        assertEquals("v1_2", goIdentOf("v1.2"))
        assertNull(projectNameProblem("app-a", false))
        assertNull(projectNameProblem("core", true))
        for (bad in listOf("", "-x", "a/b", "a b", "x.", "a..b", "\u00fc")) assertNotNull(projectNameProblem(bad, false), bad)
        for (reserved in listOf("build", "gen", "src", "gradle", "buildSrc")) assertNotNull(projectNameProblem(reserved, false), reserved)
        for (keyword in listOf("type", "fun", "go", "kotlin", "main", "object")) assertNotNull(projectNameProblem(keyword, true), keyword)
        assertNull(projectNameProblem("type", false))
    }

    @Test
    fun `go versions compare in Go's order and the go line of go work is raised, never lowered (P-186)`() {
        val ordered = listOf("x", "1.9", "1.10", "1.20", "1.20.1", "1.26", "1.26beta1", "1.26rc1", "1.26rc2", "1.26.0", "1.26.1", "1.26.9", "1.26.10", "1.27", "1.27rc1", "1.27.0", "2")
        for (i in ordered.indices) {
            for (j in ordered.indices) {
                val want = if (i < j) -1 else if (i > j) 1 else 0
                assertEquals(want, BuildFiles.compareGoVersions(ordered[i], ordered[j]), "${ordered[i]} vs ${ordered[j]}")
            }
        }
        assertEquals(0, BuildFiles.compareGoVersions("1.20", "1.20.0"))
        assertEquals(0, BuildFiles.compareGoVersions("2", "2.0.0"))
        assertEquals(0, BuildFiles.compareGoVersions("1.026", "x"))
        assertEquals("1.26.0", BuildFiles.goDirective("module a\n\n// go 1.0\ngo 1.26.0 // the toolchain\ntoolchain go1.27.1\n"))
        assertNull(BuildFiles.goDirective("module a\n"))
        check(listOf(
            Case("older", "go 1.26\n\nuse ./a\n", "go 1.26.0\n\nuse ./a\n"),
            Case("comment and CRLF kept", "go 1.26 // pinned\r\nuse ./a\r\n", "go 1.26.0 // pinned\r\nuse ./a\r\n"),
            Case("same", "go 1.26.0\nuse ./a\n", null),
            Case("newer stays", "go 1.27\nuse ./a\n", null),
            Case("a release candidate is older than the release", "go 1.26rc1\n", "go 1.26.0\n"),
            Case("missing", "use ./a\n", "go 1.26.0\n\nuse ./a\n"),
            Case("missing, empty file", "", "go 1.26.0\n"),
        )) { BuildFiles.goWorkGo(it, "1.26.0") }
    }

    @Test
    fun `a module with a newer go line raises the go line of go work when a project is added (P-186)`() {
        val root = join(tempDir(), "app0")
        assertEquals(0, runInit(InitOptions(root, "example.com/app0", null, false, null, "v1.2.3", false, false)))
        writeText(join(root, "go.mod"), readText(join(root, "go.mod")).replace("\ngo 1.26\n", "\ngo 1.26.0\n"))
        assertEquals(0, runAdd(parseAdd(listOf("lib", "core"))!!, root))
        assertTrue(readText(join(root, "go.work")).startsWith("go 1.26.0\n"))
        writeText(join(root, "core", "go.mod"), readText(join(root, "core", "go.mod")).replace("\ngo 1.26\n", "\ngo 1.26.3\n"))
        assertEquals(0, runAdd(parseAdd(listOf("app", "app1"))!!, root))
        assertTrue(readText(join(root, "go.work")).startsWith("go 1.26.3\n"))
        assertEquals(0, runAdd(parseAdd(listOf("lib", "util"))!!, root))
        assertTrue(readText(join(root, "go.work")).startsWith("go 1.26.3\n"))
    }

    private fun snapshot(dir: String, rel: String = "", into: MutableList<Pair<String, String>> = mutableListOf()): List<Pair<String, String>> {
        for (name in listNames(dir)) {
            val p = join(dir, name)
            if (isDirectory(p)) snapshot(p, "$rel/$name", into) else into.add(Pair("$rel/$name", readText(p)))
        }
        return into
    }

    @Test
    fun `a published workspace with a library and an app, and the refusals that change nothing`() {
        val ws = join(tempDir(), "ws")
        assertEquals(0, runInit(InitOptions(ws, "example.com/ws", null, false, null, "v1.2.3", false, true)))
        assertFalse(exists(join(ws, "go.mod")))
        assertTrue(readText(join(ws, "build.gradle.kts")).contains("version \"v1.2.3\" apply false"))
        assertEquals(0, runAdd(parseAdd(listOf("lib", "core"))!!, ws))
        assertEquals(0, runAdd(parseAdd(listOf("app", "app-a", "--uses", "core"))!!, join(ws, "core")))
        assertEquals("// a gokt project of this Gradle build (gokt add wrote this file; it is yours to edit)\nplugins {\n    id(\"io.github.caspianvahagn.gokotlin\")\n}\n", readText(join(ws, "app-a", "build.gradle.kts")))
        assertEquals("module example.com/ws/app-a\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v1.2.3\n", readText(join(ws, "app-a", "go.mod")))
        assertTrue(readText(join(ws, "app-a", "gokt.yaml")).contains("program: app_a\n") && readText(join(ws, "app-a", "gokt.yaml")).endsWith("dependencies:\n  - path: ../core\n"))
        assertTrue(readText(join(ws, "settings.gradle.kts")).endsWith("$B\ninclude(\"core\")\ninclude(\"app-a\")\n$E\n"))
        assertTrue(readText(join(ws, "go.work")).endsWith("$B\nuse ./core\nuse ./app-a\n$E\n"))
        assertTrue(isFile(join(ws, ".run", "app-a-goktRun.run.xml")))
        assertEquals("src/main/kotlin/Main.kt", mainFileOf(join(ws, "app-a")))
        assertNull(mainFileOf(join(ws, "core")))

        val before = snapshot(ws)
        assertEquals(1, runAdd(parseAdd(listOf("app", "app-a"))!!, ws))
        assertEquals(1, runAdd(parseAdd(listOf("dep", "core", "app-a"))!!, ws))
        assertEquals(0, runAdd(parseAdd(listOf("dep", "app-a", "core"))!!, ws), "listed already: nothing to do")
        assertEquals(null, parseAdd(listOf("lib", "x", "--uses", "core")))
        assertEquals(before, snapshot(ws))
        writeText(join(ws, "settings.gradle.kts"), readText(join(ws, "settings.gradle.kts")) + "$B\n")
        val broken = snapshot(ws)
        assertEquals(1, runAdd(parseAdd(listOf("lib", "util"))!!, ws))
        assertEquals(broken, snapshot(ws))
    }

    @Test
    fun `a project of a workspace takes the version and the wrapper of the root of the build`() {
        val ws = join(tempDir(), "ws")
        assertEquals(0, runInit(InitOptions(ws, "example.com/ws", null, false, null, "v1.2.3", false, true)))
        assertEquals(0, runAdd(parseAdd(listOf("app", "web"))!!, ws))
        val web = join(ws, "web")
        assertEquals("1.2.3", pinnedVersion(web))
        assertEquals(ws, gradleRootFor(web))
        // a directory below a build that does not include it is a project of its own
        val stray = join(ws, "stray")
        writeText(join(stray, "go.mod"), "module x\n")
        assertEquals(stray, gradleRootFor(stray))
        assertNull(pinnedVersion(stray))
    }
}
