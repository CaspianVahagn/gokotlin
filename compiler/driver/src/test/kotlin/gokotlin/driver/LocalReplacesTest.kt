package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class LocalReplacesTest {
    private fun module(dir: Path, goMod: String): Path {
        val m = Files.createDirectories(dir.resolve("m"))
        Files.writeString(m.resolve("go.mod"), goMod)
        return m
    }

    @Test
    fun `targets lists the local replaces of single lines and blocks, not the remote ones`(@TempDir dir: Path) {
        val m = module(dir, """
            module example.com/m

            go 1.26

            require (
                example.com/a v1.0.0
            )

            replace example.com/a => ../a // the sibling
            replace example.com/b v1.2.3 => ./third_party/b
            replace example.com/c => example.org/fork v1.0.0
            replace (
                example.com/d => /abs/d
                example.com/e v1.0.0 => ../e
                example.com/f => example.org/f v2.0.0
            )
            // replace example.com/g => ../g
        """.trimIndent() + "\n")
        assertEquals(listOf("../a", "../e", "./third_party/b", "/abs/d"), LocalReplaces.targets(m))
    }

    @Test
    fun `no go_mod or no replace has no targets and a stable digest`(@TempDir dir: Path) {
        assertEquals(emptyList<String>(), LocalReplaces.targets(dir))
        val m = module(dir, "module example.com/m\n\ngo 1.26\n")
        assertEquals(LocalReplaces.digest(m), LocalReplaces.digest(m))
    }

    @Test
    fun `the digest follows file edits, new files, renames and a missing target, and ignores git, gen and build`(@TempDir dir: Path) {
        val dep = Files.createDirectories(dir.resolve("dep"))
        Files.writeString(dep.resolve("a.go"), "package dep\n")
        val m = module(dir, "module example.com/m\n\nreplace example.com/dep => ../dep\n")
        val d0 = LocalReplaces.digest(m)

        Files.writeString(dep.resolve("a.go"), "package dep\n\nfunc F() {}\n")
        val d1 = LocalReplaces.digest(m)
        assertNotEquals(d0, d1)
        Files.writeString(dep.resolve("b.go"), "package dep\n")
        val d2 = LocalReplaces.digest(m)
        assertNotEquals(d1, d2)
        Files.move(dep.resolve("b.go"), dep.resolve("c.go"))
        assertNotEquals(d2, LocalReplaces.digest(m))
        Files.move(dep.resolve("c.go"), dep.resolve("b.go"))
        assertEquals(d2, LocalReplaces.digest(m), "back to the same files: the same digest")

        Files.createDirectories(dep.resolve(".git")); Files.writeString(dep.resolve(".git/HEAD"), "ref")
        assertEquals(d2, LocalReplaces.digest(m), ".git is not part of the module")

        dep.resolve("a.go").toFile().delete(); dep.resolve("b.go").toFile().delete()
        val empty = LocalReplaces.digest(m)
        dep.toFile().deleteRecursively()
        assertNotEquals(empty, LocalReplaces.digest(m), "a missing target is not an empty one")
    }

    @Test
    fun `a target that contains the module does not see the gen and build directories of the module`(@TempDir dir: Path) {
        fun checkout(name: String): Path {
            val root = Files.createDirectories(dir.resolve(name))
            Files.writeString(root.resolve("go.mod"), "module example.com/m\n\nreplace example.com/up => ../\n")
            Files.writeString(root.resolve("x.go"), "package m\n")
            return root
        }
        val one = checkout("one")
        val before = LocalReplaces.digest(one)
        Files.createDirectories(one.resolve("gen")); Files.writeString(one.resolve("gen/G.go"), "package gen\n")
        Files.createDirectories(one.resolve("build")); Files.writeString(one.resolve("build/x"), "x")
        assertEquals(before, LocalReplaces.digest(one))
    }
}
