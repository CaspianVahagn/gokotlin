package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

/** P-101, P-464: the after-sync decisions run without the IDE. */
class GoktSyncRunnerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun run(enabled: Boolean = true, goktProject: Boolean = true, self: Boolean = false) = GoktSyncPlan.runAfterImport(enabled, goktProject, self)

    @Test fun runsForAGokotlinProjectOnly() {
        assertTrue(run())
        assertFalse(run(goktProject = false))
    }

    @Test fun settingOffRunsNothing() = assertFalse(run(enabled = false))

    @Test fun theImportWeTriggeredNeverRunsAgain() = assertFalse(run(self = true)) // no loop

    @Test fun sourceRootsAreTheExistingOnes() {
        val a = tmp.newFolder("a").toPath()
        assertEquals(emptySet<String>(), GoktSyncPlan.sourceRoots(a))
        a.resolve("build/gokt/bindings").toFile().mkdirs()
        assertEquals(setOf("build/gokt/bindings"), GoktSyncPlan.sourceRoots(a))
        a.resolve("build/gokt/stdlib").toFile().mkdirs()
        assertEquals(setOf("build/gokt/bindings", "build/gokt/stdlib"), GoktSyncPlan.sourceRoots(a))
    }

    /** P-464: 46 projects of one build were 46 runs and 46 re-imports at once, a Gradle daemon each. */
    @Test fun theProjectsOfOneBuildShareOneRun() {
        val root = Path.of("/r")
        val dirs = (1..46).map { root.resolve("p$it") }
        assertEquals(listOf(root), GoktSyncPlan.runDirs(dirs) { root })
    }

    @Test fun aSingleProjectRunsInItsOwnDirectory() {
        val p = Path.of("/r/p")
        assertEquals(listOf(p), GoktSyncPlan.runDirs(listOf(p, p)) { Path.of("/r") })
        assertEquals(listOf(p), GoktSyncPlan.runDirs(listOf(p)) { null }) // not a Gradle module (yet)
    }

    @Test fun everyBuildHasItsOwnRun() {
        val dirs = listOf("/a/x", "/b/z", "/a/y").map { Path.of(it) }
        assertEquals(listOf(Path.of("/a"), Path.of("/b/z")), GoktSyncPlan.runDirs(dirs) { it.parent })
    }

    /** P-653. */
    @Test fun gradleRunsOnlyInTheDirectoriesOfABuild() {
        val plain = tmp.newFolder("plain").toPath()
        val built = tmp.newFolder("built").toPath().also { it.resolve("build.gradle.kts").toFile().writeText("") }
        val module = tmp.newFolder("module").toPath()
        assertEquals(listOf(built, module), GoktSyncPlan.gradleDirs(listOf(plain, built, module)) { if (it == module) it.parent else null })
    }
}
