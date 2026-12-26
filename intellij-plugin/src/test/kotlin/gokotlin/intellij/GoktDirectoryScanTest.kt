package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

/** P-683: the search for gokotlin directories, the answers and the work directories, on real directories. */
class GoktDirectoryScanTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base: Path by lazy { tmp.root.toPath().toRealPath() }

    private fun file(path: String, text: String = ""): Path {
        val f = base.resolve(path)
        Files.createDirectories(f.parent)
        return Files.writeString(f, text)
    }

    private fun gokt(dir: String) { for (f in listOf("gokt.yaml", "go.mod")) file(if (dir.isEmpty()) f else "$dir/$f") }

    private fun found(rules: GoktScanRules = GoktScanRules(), start: Path = base) = GoktDirectoryScan.find(base, rules, start).found.map { base.relativize(it).toString() }

    @Test fun findsHiddenAndNestedDirectoriesNearestFirst() {
        listOf("tools/x", ".genki", "a/b/c").forEach(::gokt)
        file("half/gokt.yaml") // no go.mod: gokt itself does not take it
        file("go/go.mod")
        assertEquals(listOf(".genki", "tools/x", "a/b/c"), found())
        gokt("")
        assertEquals(listOf("", ".genki", "tools/x", "a/b/c"), found())
    }

    @Test fun skipsOutputDependenciesExcludedIgnoredAndLinks() {
        listOf("node_modules/x", "build/x", "a/vendor/y", ".git/z", "excluded/sub", "ignored~/x", "ok").forEach(::gokt)
        Files.createSymbolicLink(base.resolve("link"), base.resolve("ok"))
        Files.createSymbolicLink(base.resolve("circle"), base)
        val rules = GoktScanRules(setOf(base.resolve("excluded"))) { it.endsWith("~") }
        assertEquals(listOf("ok"), found(rules))
        // the same rules for a directory that appears later
        assertEquals(emptyList<String>(), found(rules, base.resolve("node_modules/x")))
        assertEquals(emptyList<String>(), found(rules, base.resolve("excluded/sub")))
        assertEquals(listOf("ok"), found(rules, base.resolve("ok")))
        assertEquals("outside the project", emptyList<String>(), found(rules, base.parent))
    }

    @Test fun skipsWorktreesButNotSubmodules() {
        listOf("wt/.genki", "sub/.genki").forEach(::gokt)
        file("wt/.git", "gitdir: /repo/.git/worktrees/wt\n")
        file("sub/.git", "gitdir: ../.git/modules/sub\n")
        assertEquals(listOf("sub/.genki"), found())
        assertTrue(GoktDirectoryScan.isWorktree(base.resolve("wt")))
    }

    /** A worktree that was opened itself is the project, not a copy in it. */
    @Test fun searchesAnOpenedWorktree() {
        gokt(".genki")
        file(".git", "gitdir: /repo/.git/worktrees/wt\n")
        assertEquals(listOf(".genki"), found())
    }

    @Test fun stopsAtTheLimits() {
        for (d in 0 until 30) for (f in 0 until 10) file("d$d/f$f")
        gokt(".genki")
        val few = GoktDirectoryScan.find(base, GoktScanRules(), maxEntries = 100)
        assertFalse(few.complete)
        assertTrue("${few.entries}", few.entries <= 100)
        assertEquals("the level near the root comes first", listOf(base.resolve(".genki")), few.found)
        val deep = (1..GoktDirectoryScan.MAX_DEPTH).joinToString("/") { "n$it" }
        gokt(deep)
        gokt("$deep/deeper")
        assertEquals(listOf(".genki", deep), found())
        for (i in 0 until 30) gokt("many/g$i")
        assertEquals(GoktDirectoryScan.MAX_FOUND, found().size)
    }

    @Test fun answersAreKeptByDirectoryAndForgottenWithIt() {
        val dir = Files.createDirectories(base.resolve("p/.genki"))
        val other = Files.createDirectories(base.resolve("q"))
        val choices = GoktDirectoryChoices()
        assertNull(choices[dir])
        choices[dir] = true
        choices[other] = false
        val again = GoktDirectoryChoices().also { it.loadState(choices.state) }
        assertEquals(true, again[dir])
        assertEquals(false, again[other])
        assertEquals(listOf(dir), again.setUpBelow(base.resolve("p")))
        dir.toFile().deleteRecursively()
        again.prune()
        assertNull("a new directory at the path is asked for", again[dir])
        assertEquals(false, again[other])
        val both = GoktDirectoryChoices.State().also { it.setUp.add("/x"); it.refused.add("/x") }
        assertEquals(false, GoktDirectoryChoices().also { it.loadState(both) }[Path.of("/x")])
    }

    @Test fun workDirectoriesAreOnePerPathAndPruned() {
        val parent = base.resolve("system/projects")
        val a = Files.createDirectories(base.resolve("a/.genki"))
        val b = Files.createDirectories(base.resolve("b/.genki"))
        val (wa, wb) = listOf(a, b).map { d -> GoktWorkDirectory.of(d, parent).also { it.create(d) } }
        assertTrue(wa.root != wb.root && wa.root.parent == parent)
        assertEquals(wa.root, GoktWorkDirectory.of(a, parent).root)
        val foreign = Files.createDirectories(parent.resolve("foreign")) // no project.txt: not ours
        a.toFile().deleteRecursively()
        GoktWorkDirectory.prune(parent)
        assertEquals(setOf(wb.root, foreign), Files.newDirectoryStream(parent).use { it.toSet() })
    }
}
