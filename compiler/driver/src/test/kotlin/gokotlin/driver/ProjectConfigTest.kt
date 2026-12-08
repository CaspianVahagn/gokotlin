package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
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
        assertEquals(listOf("fast", "sqlite_fts5"), ProjectConfig.parse("build:\n  tags: [sqlite_fts5, fast, fast]\n").buildTags, "P-128: sorted and distinct")
        assertEquals(listOf("a", "b.c"), ProjectConfig.parse("build:\n  tags:\n    - b.c\n    - a\n").buildTags)
        assertEquals(emptyList<String>(), ProjectConfig.parse("source: a\n").buildTags)
        assertEquals("a#b", ProjectConfig.parse("source: \"a#b\"\n").source, "a # inside quotes is not a comment")
        assertEquals(true, ProjectConfig.parse("bind:\r\n  transitive: true\r\n").bindTransitive, "CRLF")
    }

    @Test
    fun `every problem names its line`() {
        for ((text, expected) in listOf(
            "source: a\nsorce: b\n" to "gokt.yaml:2: unknown key 'sorce' (known: source, test, bind.transitive, bind.extra, build.tags)",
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
            "bind:\n  extra:\n    - a: b\n" to "gokt.yaml:3: maps inside lists are not supported",
            "- a\n" to "gokt.yaml:1: a list item without a key",
            "just text\n" to "gokt.yaml:1: expected 'key: value'",
            "source: a\n   transitive: x\n" to "gokt.yaml:2: unexpected indentation",
            "source: \"a\n" to "gokt.yaml:1: unterminated quote",
            "source: &a x\n" to "gokt.yaml:1: '&' (anchors",
            "source: |\n  x\n" to "gokt.yaml:1: '|' (anchors",
            "---\nsource: a\n" to "gokt.yaml:1: YAML documents are not supported",
            "bind:\n  extra:\n    -\n" to "gokt.yaml:3: empty list item",
        )) {
            val message = error(text)
            assertTrue(message.startsWith(expected), "for ${text.trim().lines().first()}...: expected '$expected', got '$message'")
        }
    }
}
