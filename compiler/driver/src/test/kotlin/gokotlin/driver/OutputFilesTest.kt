package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

/** P-188: generated trees that are IDE source roots are written file by file, an unchanged file keeps its time. */
class OutputFilesTest {
    private val old = FileTime.fromMillis(1_000_000L)

    private fun file(p: Path, text: String) = p.also { Files.createDirectories(it.parent); Files.writeString(it, text); Files.setLastModifiedTime(it, old) }

    @Test
    fun `write leaves a file with the same bytes alone and writes a changed, a new and a shorter one`(@TempDir dir: Path) {
        val same = file(dir.resolve("a/same.txt"), "abc")
        assertFalse(OutputFiles.write(same, "abc"))
        assertEquals(old, Files.getLastModifiedTime(same))

        val changed = file(dir.resolve("a/changed.txt"), "abc")
        assertTrue(OutputFiles.write(changed, "abd"))
        assertEquals("abd", Files.readString(changed))
        val shorter = file(dir.resolve("a/shorter.txt"), "abc")
        assertTrue(OutputFiles.write(shorter, "ab"))
        assertEquals("ab", Files.readString(shorter))
        assertTrue(OutputFiles.write(dir.resolve("new/deep/file.txt"), byteArrayOf(1, 2)))
        assertEquals(listOf<Byte>(1, 2), Files.readAllBytes(dir.resolve("new/deep/file.txt")).toList())
        // an empty file is a file too
        val empty = file(dir.resolve("empty.txt"), "")
        assertFalse(OutputFiles.write(empty, ""))
    }

    @Test
    fun `write replaces a symbolic link, a directory where a file goes and a file where a directory goes`(@TempDir dir: Path) {
        val target = file(dir.resolve("elsewhere.txt"), "outside")
        val link = Files.createSymbolicLink(dir.resolve("gen/link.txt").also { Files.createDirectories(it.parent) }, target)
        assertTrue(OutputFiles.write(link, "outside"), "a link is never taken for the file it points to")
        assertFalse(Files.isSymbolicLink(link))
        assertEquals("outside", Files.readString(target))

        file(dir.resolve("gen/was-dir/inner.txt"), "x")
        assertTrue(OutputFiles.write(dir.resolve("gen/was-dir"), "now a file"))
        assertEquals("now a file", Files.readString(dir.resolve("gen/was-dir")))

        file(dir.resolve("gen/assets"), "a file")
        assertTrue(OutputFiles.write(dir.resolve("gen/assets/a.txt"), "in a directory"))
        assertEquals("in a directory", Files.readString(dir.resolve("gen/assets/a.txt")))
    }

    @Test
    fun `prune removes the files that are not kept and the directories that became empty`(@TempDir dir: Path) {
        val root = dir.resolve("gen")
        val kept = file(root.resolve("cmd/main/Main.go"), "m")
        file(root.resolve("cmd/main/Stale.go"), "s")
        file(root.resolve("gone/pkg/Gone.go"), "g")
        Files.createDirectories(root.resolve("empty/dir"))
        // relative and unnormalized paths name the same file
        OutputFiles.prune(root, listOf(dir.resolve("gen/cmd/./main/../main/Main.go")))
        assertEquals(listOf("cmd", "cmd/main", "cmd/main/Main.go"), Files.walk(root).use { s -> s.filter { it != root }.map { root.relativize(it).toString() }.sorted().toList() })
        assertEquals(old, Files.getLastModifiedTime(kept))

        OutputFiles.prune(root, emptyList())
        assertTrue(Files.isDirectory(root) && Files.list(root).use { !it.findAny().isPresent }, "the root stays")
        OutputFiles.prune(root, emptyList(), removeEmptyRoot = true)
        assertFalse(Files.exists(root))
        OutputFiles.prune(root, emptyList(), removeEmptyRoot = true) // no directory: nothing to do
    }

    @Test
    fun `prune removes a symbolic link without following it`(@TempDir dir: Path) {
        val outside = file(dir.resolve("outside/keep.txt"), "k")
        val root = dir.resolve("gen")
        Files.createDirectories(root)
        Files.createSymbolicLink(root.resolve("linked"), outside.parent)
        OutputFiles.prune(root, emptyList())
        assertFalse(Files.exists(root.resolve("linked"), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertTrue(Files.isRegularFile(outside), "the target of the link is untouched")
    }
}
