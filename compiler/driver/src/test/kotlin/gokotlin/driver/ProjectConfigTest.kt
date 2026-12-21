package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** The restricted YAML subset of `gokt.yaml` (P-03): what is accepted, and the exact `gokt.yaml:line` of everything that is not. */
class ProjectConfigTest {
    private fun error(text: String): String = assertThrows<ConfigException> { ProjectConfig.parse(text) }.message!!

    @Test
    fun `an empty or comment-only file and a missing file are the defaults`(@TempDir dir: Path) {
        for (text in listOf("", "\n\n", "# only a comment\n", "   \n# x\n")) {
            val c = ProjectConfig.parse(text)
            assertEquals("src/main/kotlin", c.source); assertNull(c.bindTransitive); assertEquals(emptyList<String>(), c.bindExtra)
        }
        assertEquals("src/main/kotlin", ProjectConfig.load(dir).source)
        assertEquals("src/test/kotlin", ProjectConfig.load(dir).testSource)
        assertEquals("tests/kt", ProjectConfig.parse("test: tests/kt/\n").testSource)
        Files.writeString(dir.resolve("gokt.yaml"), "source: kt\n")
        assertEquals("kt", ProjectConfig.load(dir).source)
    }

    @Test
    fun `scalars, nested keys, flow and block lists, quotes and comments`() {
        val c = ProjectConfig.parse(
            """
            # settings
            source: "src/kotlin/"   # trailing comment
            bind:
              transitive: false
              extra:
                - net/http/httptest   # a comment
                - 'crypto/x509'
                - github.com/google/uuid
            """.trimIndent(),
        )
        assertEquals("src/kotlin", c.source)
        assertEquals(false, c.bindTransitive)
        assertEquals(listOf("crypto/x509", "github.com/google/uuid", "net/http/httptest"), c.bindExtra, "sorted")

        val flow = ProjectConfig.parse("bind:\n    transitive: 1\n    extra: [ net/url , \"crypto/x509\", net/url ]\n")
        assertEquals(true, flow.bindTransitive)
        assertEquals(listOf("crypto/x509", "net/url"), flow.bindExtra, "distinct")
        assertEquals(emptyList<String>(), ProjectConfig.parse("bind:\n  extra: []\n").bindExtra)
        assertEquals(emptyList<String>(), ProjectConfig.parse("bind:\n  extra:\n").bindExtra)
        assertEquals(true, ProjectConfig.parse("").bindIde, "P-435: on by default")
        assertEquals(false, ProjectConfig.parse("bind:\n  ide: false\n").bindIde)
        assertEquals(true, ProjectConfig.parse("bind:\n  ide: true\n  extra: [net/url]\n").bindIde)
        assertEquals(listOf("fast", "sqlite_fts5"), ProjectConfig.parse("build:\n  tags: [sqlite_fts5, fast, fast]\n").buildTags, "P-128: sorted and distinct")
        assertEquals(listOf("a", "b.c"), ProjectConfig.parse("build:\n  tags:\n    - b.c\n    - a\n").buildTags)
        assertEquals(emptyList<String>(), ProjectConfig.parse("source: a\n").buildTags)
        assertEquals("a#b", ProjectConfig.parse("source: \"a#b\"\n").source, "a # inside quotes is not a comment")
        assertEquals(true, ProjectConfig.parse("bind:\r\n  transitive: true\r\n").bindTransitive, "CRLF")
        assertEquals("genki", ProjectConfig.parse("program: genki\n").program, "P-149: the directory of the program, gen/cmd/genki")
        assertEquals("my_tool2", ProjectConfig.parse("program: 'my_tool2'\n").program)
        assertNull(ProjectConfig.parse("source: a\n").program, "no key: the default name")
    }

    @Test
    fun `every problem names its line`() {
        for ((text, expected) in listOf(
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
        )) {
            val message = error(text)
            assertTrue(message.startsWith(expected), "for ${text.trim().lines().first()}...: expected '$expected', got '$message'")
        }
    }

    @Test
    fun `bind nonNull is a sorted list of Go symbols (P-160)`() {
        val c = ProjectConfig.parse(
            """
            bind:
              nonNull:
                - encoding/base64.StdEncoding
                - charm.land/lipgloss/v2.Color   # a path with dots and a major version
                - net/http.Request.Context
                - context.Background
                - gopkg.in/yaml.v3.Marshal
            """.trimIndent(),
        )
        assertEquals(listOf("charm.land/lipgloss/v2.Color", "context.Background", "encoding/base64.StdEncoding", "gopkg.in/yaml.v3.Marshal", "net/http.Request.Context"), c.bindNonNull)
        assertEquals(listOf("context.TODO"), ProjectConfig.parse("bind:\n  nonNull: [context.TODO, context.TODO]\n").bindNonNull, "distinct")
        assertEquals(emptyList<String>(), ProjectConfig.parse("bind:\n  nonNull: []\n").bindNonNull)
        assertEquals(emptyList<String>(), ProjectConfig.parse("source: a\n").bindNonNull)
        for (bad in listOf("context", "net/http", "context.", "context.1x", "/context.Background", "a//b.C", "net/http/.X", "context.Back ground", "../x.Y")) {
            val message = error("bind:\n  nonNull: ['$bad']\n")
            assertTrue(message.startsWith("gokt.yaml:2: 'bind.nonNull' needs Go symbols"), "'$bad': $message")
        }
        assertTrue(error("bind:\n  nonNul: [a.B]\n").contains("bind.nonNull"), "the known keys list it")
    }

    @Test
    fun `dependencies are path or module items (P-145)`() {
        val c = ProjectConfig.parse(
            """
            source: src/main/kotlin
            dependencies:
              - path: ../genki-dsl   # beside the project
              - path: 'libs/sentinel/'
              - module: github.com/example/genki-sentinel@v0.2.0
              - module: "example.com/x@v1.0.0-rc.1+build.5"
            program: app
            """.trimIndent(),
        )
        assertEquals(4, c.dependencies.size)
        assertEquals("../genki-dsl", c.dependencies[0].path)
        assertEquals(3, c.dependencies[0].line)
        assertEquals("libs/sentinel", c.dependencies[1].path, "a trailing slash is dropped")
        assertNull(c.dependencies[1].module)
        assertEquals("github.com/example/genki-sentinel", c.dependencies[2].module)
        assertEquals("v0.2.0", c.dependencies[2].version)
        assertNull(c.dependencies[2].path)
        assertEquals("v1.0.0-rc.1+build.5", c.dependencies[3].version)
        assertEquals("app", c.program, "the keys after the list still parse")
        assertEquals("module: github.com/example/genki-sentinel@v0.2.0", c.dependencies[2].toString())
        assertEquals(emptyList<ProjectConfig.Dependency>(), ProjectConfig.parse("dependencies: []\n").dependencies)
        assertEquals(emptyList<ProjectConfig.Dependency>(), ProjectConfig.parse("dependencies:\nsource: a\n").dependencies)
        assertEquals(emptyList<ProjectConfig.Dependency>(), ProjectConfig.parse("source: a\n").dependencies)
        // `..` is allowed in a dependency path, not in `source`
        assertEquals("../../shared", ProjectConfig.parse("dependencies:\n  - path: ../../shared\n").dependencies.single().path)
        assertTrue(error("source: ../x\n").startsWith("gokt.yaml:1: 'source' must be a directory below the project"))
        // the keys of one item may be on following lines
        val two = ProjectConfig.parse("dependencies:\n  - path: ../a\n  - module: m.x/y@v1.0.0\n")
        assertEquals(listOf("../a", null), two.dependencies.map { it.path })
    }

    @Test
    fun `prod pgo is a profile file relative to the project (P-379 phase 2)`() {
        val c = ProjectConfig.parse("prod:\n  pgo: profiles/cpu.pgo\n")
        assertEquals("profiles/cpu.pgo", c.prodPgo)
        assertEquals(2, c.prodPgoLine)
        assertNull(ProjectConfig.parse("").prodPgo)
        assertTrue(error("prod:\n  pgo: /abs/cpu.pgo\n").startsWith("gokt.yaml:2: 'prod.pgo' is relative to the project"))
        // P-401: prod.devirtualize, on by default; a value that is no boolean is an error at its line
        assertTrue(ProjectConfig.parse("").prodDevirtualize)
        assertTrue(ProjectConfig.parse("prod:\n  devirtualize: true\n").prodDevirtualize)
        assertFalse(ProjectConfig.parse("prod:\n  pgo: cpu.pgo\n  devirtualize: false\n").prodDevirtualize)
        assertTrue(error("prod:\n  devirtualize: maybe\n").startsWith("gokt.yaml:2:"))
        assertTrue(error("prod:\n  inline: true\n").startsWith("gokt.yaml:2: unknown key 'prod.inline'"))
        assertTrue(error("pgo: x\n").startsWith("gokt.yaml:1: unknown key 'pgo'"))
        assertTrue(error("prod: x\n").startsWith("gokt.yaml:1: 'prod' needs nested keys"))
    }
}
