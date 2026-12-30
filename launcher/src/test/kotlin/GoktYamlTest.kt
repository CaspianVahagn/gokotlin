import go.path.filepath.join
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The port of `gokt.yaml` (P-251): the table of compiler/driver/src/test/kotlin/gokotlin/driver/ProjectConfigTest.kt, the same values and the same `gokt.yaml:<line>` problems. */
class GoktYamlTest : TempDirTest() {
    private fun error(text: String): String = assertFailsWith<GoktYamlException> { GoktYaml.parse(text) }.message!!

    @Test
    fun `an empty or comment-only file and a missing file are the defaults`() {
        for (text in listOf("", "\n\n", "# only a comment\n", "   \n# x\n")) {
            val c = GoktYaml.parse(text)
            assertEquals("src/main/kotlin", c.source)
            assertNull(c.bindTransitive)
            assertEquals(emptyList<String>(), c.bindExtra)
        }
        val dir = tempDir()
        assertEquals("src/main/kotlin", GoktYaml.load(dir).source)
        assertEquals("src/test/kotlin", GoktYaml.load(dir).testSource)
        assertEquals("tests/kt", GoktYaml.parse("test: tests/kt/\n").testSource)
        writeText(join(dir, "gokt.yaml"), "source: kt\n")
        assertEquals("kt", GoktYaml.load(dir).source)
    }

    @Test
    fun `scalars, nested keys, flow and block lists, quotes and comments`() {
        val c = GoktYaml.parse(
            "# settings\nsource: \"src/kotlin/\"   # trailing comment\nbind:\n  transitive: false\n  extra:\n    - net/http/httptest   # a comment\n    - 'crypto/x509'\n    - github.com/google/uuid\n",
        )
        assertEquals("src/kotlin", c.source)
        assertEquals(false, c.bindTransitive)
        assertEquals(listOf("crypto/x509", "github.com/google/uuid", "net/http/httptest"), c.bindExtra, "sorted")
        val flow = GoktYaml.parse("bind:\n    transitive: 1\n    extra: [ net/url , \"crypto/x509\", net/url ]\n")
        assertEquals(true, flow.bindTransitive)
        assertEquals(listOf("crypto/x509", "net/url"), flow.bindExtra, "distinct")
        assertEquals(emptyList<String>(), GoktYaml.parse("bind:\n  extra: []\n").bindExtra)
        assertEquals(emptyList<String>(), GoktYaml.parse("bind:\n  extra:\n").bindExtra)
        assertEquals(true, GoktYaml.parse("").bindIde, "P-435: on by default")
        assertEquals(false, GoktYaml.parse("bind:\n  ide: false\n").bindIde)
        assertEquals(true, GoktYaml.parse("bind:\n  ide: true\n  extra: [net/url]\n").bindIde)
        assertEquals(listOf("fast", "sqlite_fts5"), GoktYaml.parse("build:\n  tags: [sqlite_fts5, fast, fast]\n").buildTags, "sorted and distinct")
        assertEquals(listOf("a", "b.c"), GoktYaml.parse("build:\n  tags:\n    - b.c\n    - a\n").buildTags)
        assertEquals(emptyList<String>(), GoktYaml.parse("source: a\n").buildTags)
        assertEquals("a#b", GoktYaml.parse("source: \"a#b\"\n").source, "a # inside quotes is not a comment")
        assertEquals(true, GoktYaml.parse("bind:\r\n  transitive: true\r\n").bindTransitive, "CRLF")
        assertEquals("genki", GoktYaml.parse("program: genki\n").program)
        assertEquals("my_tool2", GoktYaml.parse("program: 'my_tool2'\n").program)
        assertNull(GoktYaml.parse("source: a\n").program)
        assertEquals("a/b", GoktYaml.parse("source: ./a/./b/\n").source, "the . segments are dropped")
    }

    @Test
    fun `every problem names its line`() {
        val cases = listOf(
            "source: a\nsorce: b\n" to "gokt.yaml:2: unknown key 'sorce' (known: source, test, bind.transitive, bind.extra, bind.nonNull, bind.ide, build.tags, prod.pgo, prod.devirtualize, program, dependencies)",
            "bind:\n  transitive: true\n  extras: []\n" to "gokt.yaml:3: unknown key 'bind.extras'",
            "bind:\n  transitive: maybe\n" to "gokt.yaml:2: 'bind.transitive' needs true or false, got 'maybe'",
            "bind: yes\n" to "gokt.yaml:1: 'bind' needs nested keys",
            "source: a\nsource: b\n" to "gokt.yaml:2: duplicate key 'source'",
            "test: ../x\n" to "gokt.yaml:1: 'test' must be a directory below the project",
            "source: a\ntest: a\n" to "gokt.yaml:2: 'test' and 'source' are the same directory 'a'",
            "source: /abs\n" to "gokt.yaml:1: 'source' must be a directory below the project",
            "source: ../x\n" to "gokt.yaml:1: 'source' must be a directory below the project",
            "\n\nsource:\n  - a\n" to "gokt.yaml:3: 'source' needs a single value",
            "source:\n  a: b\n" to "gokt.yaml:1: 'source' needs a single value",
            "bind:\n\textra: []\n" to "gokt.yaml:2: tabs are not allowed",
            "bind:\n  extra: [a, b\n" to "gokt.yaml:2: a flow list must close with ']'",
            "bind:\n  extra: [[a]]\n" to "gokt.yaml:2: nested lists and maps are not supported",
            "build:\n  tags: [a, b-c]\n" to "gokt.yaml:2: 'build.tags' needs Go build tags",
            "build:\n  tag: [a]\n" to "gokt.yaml:2: unknown key 'build.tag'",
            "bind:\n  extra: net/http\n" to "gokt.yaml:2: 'bind.extra' needs a list",
            "bind:\n  extra:\n    - a b\n" to "gokt.yaml:2: 'bind.extra' needs Go import paths",
            "bind:\n  extra:\n    - a: b\n" to "gokt.yaml:2: 'bind.extra' needs a list",
            "bind:\n  extra:\n    - x\n    - a: b\n" to "gokt.yaml:4: a list of values and a list of 'key: value' items cannot be mixed",
            "- a\n" to "gokt.yaml:1: a list item without a key",
            "just text\n" to "gokt.yaml:1: expected 'key: value'",
            "source: a\n   transitive: x\n" to "gokt.yaml:2: unexpected indentation",
            "source: \"a\n" to "gokt.yaml:1: unterminated quote",
            "source: &a x\n" to "gokt.yaml:1: '&' (anchors",
            "source: |\n  x\n" to "gokt.yaml:1: '|' (anchors",
            "---\nsource: a\n" to "gokt.yaml:1: YAML documents are not supported",
            "bind:\n  extra:\n    -\n" to "gokt.yaml:3: empty list item",
            "program: gen-ki\n" to "gokt.yaml:1: 'program' needs a Go identifier",
            "source: a\nprogram: 1cmd\n" to "gokt.yaml:2: 'program' needs a Go identifier",
            "program: [genki]\n" to "gokt.yaml:1: 'program' needs a single value",
            "dependencies:\n  - ../lib\n" to "gokt.yaml:1: 'dependencies' needs items like",
            "dependencies: ../lib\n" to "gokt.yaml:1: 'dependencies' needs items like",
            "dependencies:\n  - path: ../a\n    module: m@v1.0.0\n" to "gokt.yaml:2: a dependency has exactly one of",
            "dependencies:\n  - url: x\n" to "gokt.yaml:2: unknown key 'url' in 'dependencies'",
            "dependencies:\n  - path: /abs/lib\n" to "gokt.yaml:2: a dependency 'path:' is relative to the project",
            "dependencies:\n  - module: github.com/x/y\n" to "gokt.yaml:2: 'module:' needs a Go module path and a version",
            "dependencies:\n  - module: github.com/x/y@main\n" to "gokt.yaml:2: 'module:' needs a version such as v1.2.3",
            "dependencies:\n  - module: github.com/x/y@latest\n" to "gokt.yaml:2: 'module:' needs a version such as v1.2.3",
            "dependencies:\n  - path: ../a\n  - path: ../a\n" to "gokt.yaml:3: 'path: ../a' is listed twice (line 2",
            "dependencies:\n  - module: a.b/c@v1.0.0\n  - module: a.b/c@v1.1.0\n" to "gokt.yaml:3: 'module: a.b/c@v1.1.0' is listed twice (line 2",
            "dependencies:\n  - path:\n" to "gokt.yaml:2: 'path' needs a value",
        )
        for (case in cases) {
            val message = error(case.first)
            assertTrue(message.startsWith(case.second), "for ${case.first.trim().lines().first()}...: expected '${case.second}', got '$message'")
        }
    }

    @Test
    fun `bind nonNull is a sorted list of Go symbols`() {
        val c = GoktYaml.parse(
            "bind:\n  nonNull:\n    - encoding/base64.StdEncoding\n    - charm.land/lipgloss/v2.Color   # a path with dots\n    - net/http.Request.Context\n    - context.Background\n    - gopkg.in/yaml.v3.Marshal\n",
        )
        assertEquals(listOf("charm.land/lipgloss/v2.Color", "context.Background", "encoding/base64.StdEncoding", "gopkg.in/yaml.v3.Marshal", "net/http.Request.Context"), c.bindNonNull)
        assertEquals(listOf("context.TODO"), GoktYaml.parse("bind:\n  nonNull: [context.TODO, context.TODO]\n").bindNonNull, "distinct")
        for (bad in listOf("context", "net/http", "context.", "context.1x", "/context.Background", "a//b.C", "net/http/.X", "context.Back ground", "../x.Y")) {
            val message = error("bind:\n  nonNull: ['$bad']\n")
            assertTrue(message.startsWith("gokt.yaml:2: 'bind.nonNull' needs Go symbols"), "'$bad': $message")
        }
    }

    @Test
    fun `dependencies are path or module items`() {
        val c = GoktYaml.parse(
            "source: src/main/kotlin\ndependencies:\n  - path: ../genki-dsl   # beside the project\n  - path: 'libs/sentinel/'\n  - module: github.com/example/genki-sentinel@v0.2.0\n  - module: \"example.com/x@v1.0.0-rc.1+build.5\"\nprogram: app\n",
        )
        assertEquals(4, c.dependencies.size)
        assertEquals("../genki-dsl", c.dependencies[0].path)
        assertEquals(3, c.dependencies[0].line)
        assertEquals("libs/sentinel", c.dependencies[1].path, "a trailing slash is dropped")
        assertNull(c.dependencies[1].module)
        assertEquals("github.com/example/genki-sentinel", c.dependencies[2].module)
        assertEquals("v0.2.0", c.dependencies[2].version)
        assertEquals("v1.0.0-rc.1+build.5", c.dependencies[3].version)
        assertEquals("app", c.program, "the keys after the list still parse")
        assertEquals("module: github.com/example/genki-sentinel@v0.2.0", c.dependencies[2].toString())
        assertEquals("path: ../genki-dsl", c.dependencies[0].toString())
        assertEquals(0, GoktYaml.parse("dependencies: []\n").dependencies.size)
        assertEquals(0, GoktYaml.parse("dependencies:\nsource: a\n").dependencies.size)
        assertEquals("../../shared", GoktYaml.parse("dependencies:\n  - path: ../../shared\n").dependencies[0].path)
        assertEquals("..", GoktYaml.parse("dependencies:\n  - path: ..\n").dependencies[0].path, "genki's app: the library is the parent")
    }

    @Test
    fun `prod pgo is a profile file relative to the project (P-379 phase 2)`() {
        val c = GoktYaml.parse("prod:\n  pgo: profiles/cpu.pgo\n")
        assertEquals("profiles/cpu.pgo", c.prodPgo)
        assertEquals(2, c.prodPgoLine)
        assertNull(GoktYaml.parse("").prodPgo)
        assertEquals("../shared/cpu.pgo", GoktYaml.parse("prod:\n  pgo: ..\\shared\\cpu.pgo\n").prodPgo)
        assertTrue(error("prod:\n  pgo: /abs/cpu.pgo\n").startsWith("gokt.yaml:2: 'prod.pgo' is relative to the project"))
        // P-401: prod.devirtualize, on by default; a value that is no boolean is an error at its line
        assertTrue(GoktYaml.parse("").prodDevirtualize)
        assertTrue(GoktYaml.parse("prod:\n  devirtualize: true\n").prodDevirtualize)
        assertFalse(GoktYaml.parse("prod:\n  pgo: cpu.pgo\n  devirtualize: false\n").prodDevirtualize)
        assertTrue(error("prod:\n  devirtualize: maybe\n").startsWith("gokt.yaml:2:"))
        assertTrue(error("prod:\n  inline: true\n").startsWith("gokt.yaml:2: unknown key 'prod.inline'"))
        assertTrue(error("pgo: x\n").startsWith("gokt.yaml:1: unknown key 'pgo'"), "no top-level pgo: plain builds take --pgo=<file>")
        assertTrue(error("prod: x\n").startsWith("gokt.yaml:1: 'prod' needs nested keys"))
    }
}
