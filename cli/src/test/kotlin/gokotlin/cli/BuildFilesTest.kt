package gokotlin.cli

import gokotlin.driver.ProjectConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The text edits of `gokt add` (P-169, P-170): table-driven; the launcher's `BuildFilesTest` runs the same table against its port. */
class BuildFilesTest {
    private val B = BuildFiles.BEGIN
    private val E = BuildFiles.END
    private val S = BuildFiles.SETTINGS_INTRO

    /** One case: [input] edited gives [expected] (null: unchanged), or a problem that contains [problem] (and the text unchanged). */
    private class Case(val name: String, val input: String, val expected: String?, val problem: String? = null)

    private fun check(cases: List<Case>, edit: (String) -> TextEdit) {
        for (c in cases) {
            val r = edit(c.input)
            if (c.problem != null) {
                assertNotNull(r.problem, c.name)
                assert(r.problem!!.contains(c.problem)) { "${c.name}: ${r.problem}" }
                assertEquals(c.input, r.text, "${c.name}: a refusal changes nothing")
                assertEquals(false, r.changed, c.name)
                continue
            }
            assertNull(r.problem, c.name)
            assertEquals(c.expected ?: c.input, r.text, c.name)
            assertEquals(c.expected != null, r.changed, c.name)
            // idempotent: a second run of the same edit changes nothing
            val again = edit(r.text)
            assertEquals(r.text, again.text, "${c.name}: second run")
            assertEquals(false, again.changed, "${c.name}: second run")
        }
    }

    @Test
    fun `settings include goes into the marker block, appended once, kept elsewhere`() = check(listOf(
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

    @Test
    fun `go work use lines, single and blocks, normalized`() = check(listOf(
        Case("template", "go 1.26\n\n$B\n$E\n", "go 1.26\n\n$B\nuse .\nuse ./core\n$E\n"),
        Case("hand-written use block", "go 1.26\n\nuse (\n\t.\n\t./core/\n)\n", null),
        Case("one of two there", "go 1.26\n\nuse .\n", "go 1.26\n\nuse .\n\n${BuildFiles.GO_WORK_INTRO}\n$B\nuse ./core\n$E\n"),
        Case("quoted and commented", "go 1.26\nuse \"./core\" // lib\nuse ./ // root\n", null),
        Case("broken markers", "go 1.26\n$E\n", null, "add by hand:\n  use .\n  use ./core"),
    )) { BuildFiles.goWorkUse(it, listOf(".", "./core")) }

    @Test
    fun `normalizeDir compares the directories of go work and gokt yaml`() {
        for ((input, expected) in listOf("./core" to "core", "core/" to "core", "\"./a/./b/\"" to "a/b", "." to ".", "./" to ".", ".." to "..", "../core" to "../core", "/abs/x/" to "/abs/x")) {
            assertEquals(expected, BuildFiles.normalizeDir(input), input)
        }
    }

    @Test
    fun `gokt yaml dependencies keep comments and order`() = check(listOf(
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

    @Test
    fun `an edited gokt yaml parses and lists the dependency after the others`() {
        val template = Init.template("gokt.yaml.tmpl", emptyMap())
        var text = template
        for (p in listOf("../core", "../util", "..")) text = BuildFiles.yamlDependency(text, p).text
        assertEquals(listOf("../core", "../util", ".."), ProjectConfig.parse(text).dependencies.map { it.path })
        // the comments of the template are all still there
        for (line in template.lines().filter { it.startsWith("#") }) assert(text.lines().contains(line)) { line }
        val withBlock = "source: src/main/kotlin # here\ndependencies:\n  - module: github.com/x/y@v1.2.3\n"
        assertEquals(listOf("github.com/x/y", null), ProjectConfig.parse(BuildFiles.yamlDependency(withBlock, "./core").text).dependencies.map { it.module })
    }

    @Test
    fun `configSource reads source of gokt yaml as text`() {
        assertEquals("src/main/kotlin", BuildFiles.configSource(""))
        assertEquals("kt", BuildFiles.configSource("bind:\n  transitive: true\nsource: ./kt/ # here\n"))
        assertEquals("src/main/kotlin", BuildFiles.configSource("bind:\n  source: x\n"))
    }

    @Test
    fun `rt require and replace of a root go mod are carried to a project one level below`() {
        val mod = "module example.com/app0\n\ngo 1.26\n\nrequire (\n\tgithub.com/google/uuid v1.6.0\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.4.0 // pinned\n)\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ../gokotlin/rt\n"
        assertEquals("v0.4.0", Add.rtRequire(mod))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt => ../../gokotlin/rt", Add.rtReplace(mod))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt v0.4.0 => ../rt", Add.rtReplace("replace (\n\tgithub.com/CaspianVahagn/gokotlin/rt v0.4.0 => ./rt\n)\n"))
        assertEquals("\nreplace github.com/CaspianVahagn/gokotlin/rt => /abs/rt", Add.rtReplace("replace github.com/CaspianVahagn/gokotlin/rt => /abs/rt\n"))
        assertEquals("", Add.rtReplace("module x\n"))
        assertEquals("v1.0.0", Add.rtRequire("require github.com/CaspianVahagn/gokotlin/rt v1.0.0\n"))
        assertNull(Add.rtRequire("module x\n"))
    }

    @Test
    fun `go versions compare in Go's order (go_version Compare, P-186)`() {
        // the same pairs as Go: go run of go/version.Compare("go"+a, "go"+b) gives these signs
        val ordered = listOf("x", "1.9", "1.10", "1.20", "1.20.1", "1.26", "1.26beta1", "1.26rc1", "1.26rc2", "1.26.0", "1.26.1", "1.26.9", "1.26.10", "1.27", "1.27rc1", "1.27.0", "2")
        for (i in ordered.indices) for (j in ordered.indices) assertEquals(i.compareTo(j).coerceIn(-1, 1), BuildFiles.compareGoVersions(ordered[i], ordered[j]), "${ordered[i]} vs ${ordered[j]}")
        assertEquals(0, BuildFiles.compareGoVersions("1.20", "1.20.0"), "before 1.21 a missing patch is .0")
        assertEquals(0, BuildFiles.compareGoVersions("2", "2.0.0"))
        assertEquals(0, BuildFiles.compareGoVersions("1.026", "x"), "a leading zero is invalid")
        assertEquals("1.26.0", BuildFiles.goDirective("module a\n\n// go 1.0\ngo 1.26.0 // the toolchain\ntoolchain go1.27.1\n"))
        assertNull(BuildFiles.goDirective("module a\n"))
    }

    @Test
    fun `the go line of go work is raised, never lowered, and added when missing (P-186)`() = check(listOf(
        Case("older", "go 1.26\n\nuse ./a\n", "go 1.26.0\n\nuse ./a\n"),
        Case("comment and CRLF kept", "go 1.26 // pinned\r\nuse ./a\r\n", "go 1.26.0 // pinned\r\nuse ./a\r\n"),
        Case("same", "go 1.26.0\nuse ./a\n", null),
        Case("newer stays", "go 1.27\nuse ./a\n", null),
        Case("a release candidate is older than the release", "go 1.26rc1\n", "go 1.26.0\n"),
        Case("missing", "use ./a\n", "go 1.26.0\n\nuse ./a\n"),
        Case("missing, empty file", "", "go 1.26.0\n"),
    )) { BuildFiles.goWorkGo(it, "1.26.0") }

    @Test
    fun `project names and their Go identifiers`() {
        assertEquals("app_a", Add.goIdent("app-a"))
        assertEquals("_9lives", Add.goIdent("9lives"))
        assertEquals("v1_2", Add.goIdent("v1.2"))
        assertNull(Add.nameProblem("app-a", false))
        assertNull(Add.nameProblem("core", true))
        for (bad in listOf("", "-x", "a/b", "a b", "x.", "a..b", "ü")) assertNotNull(Add.nameProblem(bad, false), bad)
        for (reserved in listOf("build", "gen", "src", "gradle", "buildSrc")) assertNotNull(Add.nameProblem(reserved, false), reserved)
        for (keyword in listOf("type", "fun", "go", "kotlin", "main", "object")) assertNotNull(Add.nameProblem(keyword, true), keyword)
        assertNull(Add.nameProblem("type", false), "an app named type is fine: its package is the default one")
    }
}
