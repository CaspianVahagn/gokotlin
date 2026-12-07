package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-117: the pattern rules of `@GoEmbed` are those of Go's `embed` package. */
class EmbedsTest {
    private fun tree(dir: Path, vararg files: String): Path {
        for (f in files) { Files.createDirectories(dir.resolve(f).parent); Files.writeString(dir.resolve(f), f) }
        return dir
    }

    @Test
    fun `a file, a glob and a directory match, hidden and underscore names only with all (P-117)`(@TempDir dir: Path) {
        val r = tree(dir, "a.txt", "d/x.txt", "d/sub/y.txt", "d/.hidden", "d/_skip", "d/sub/.also", "e/z.md")
        assertEquals(listOf("a.txt"), Embeds.resolve(r, listOf("a.txt")).files)
        assertEquals(listOf("d/sub/y.txt", "d/x.txt"), Embeds.resolve(r, listOf("d")).files)
        assertEquals(listOf("d/.hidden", "d/_skip", "d/sub/.also", "d/sub/y.txt", "d/x.txt"), Embeds.resolve(r, listOf("all:d")).files)
        assertEquals(listOf("d/x.txt"), Embeds.resolve(r, listOf("d/*.txt")).files)
        assertEquals(listOf("d/.hidden"), Embeds.resolve(r, listOf("d/.hidden")).files, "a hidden file named directly is embedded")
        assertEquals(listOf("a.txt", "e/z.md"), Embeds.resolve(r, listOf("e/z.m[d]", "a.?xt")).files)
    }

    @Test
    fun `patterns that Go rejects or that match nothing are problems (P-117)`(@TempDir dir: Path) {
        val r = tree(dir, "a.txt", "x.go", ".h/.only")
        for (bad in listOf("", "/a.txt", "../a.txt", "a/../a.txt", "a//b", "./a.txt", "a\\b", "[a")) assertNotNull(Embeds.resolve(r, listOf(bad)).problem, "'$bad'")
        assertTrue(Embeds.resolve(r, listOf("nothing")).problem!!.contains("matches no files"))
        assertTrue(Embeds.resolve(r, listOf(".h")).problem!!.contains("no embeddable file"))
        assertTrue(Embeds.resolve(r, listOf("x.go")).problem!!.contains(".go file"))
        assertTrue(Embeds.resolve(null, listOf("a.txt")).problem!!.contains("no src/main/resources"))
        assertNull(Embeds.resolve(r, listOf("all:.h")).problem)
    }
}
