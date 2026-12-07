package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** P-101: the after-sync decision runs without the IDE. */
class GoktSyncRunnerTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun decide(enabled: Boolean = true, goktProject: Boolean = true, self: Boolean = false, roots: Boolean = true) =
        GoktSyncPlan.decide(enabled, goktProject, self, roots)

    @Test fun runsForAGokotlinProjectWithItsSourceRoots() = assertEquals(GoktSyncAction.RUN, decide())

    @Test fun missingSourceRootsMeanOneReimportAfterTheRun() = assertEquals(GoktSyncAction.RUN_THEN_REIMPORT, decide(roots = false))

    @Test fun settingOffRunsNothing() {
        assertEquals(GoktSyncAction.NOTHING, decide(enabled = false))
        assertEquals(GoktSyncAction.NOTHING, decide(enabled = false, roots = false))
    }

    @Test fun otherProjectsRunNothing() = assertEquals(GoktSyncAction.NOTHING, decide(goktProject = false, roots = false))

    @Test fun theImportWeTriggeredNeverRunsAgain() {
        // no loop: the re-import's own import-finished event is NOTHING, whether or not the roots exist now
        assertEquals(GoktSyncAction.NOTHING, decide(self = true, roots = false))
        assertEquals(GoktSyncAction.NOTHING, decide(self = true, roots = true))
    }

    @Test fun atMostOneReimportInASequence() {
        // import 1 (fresh clone) -> run + reimport; import 2 (ours) -> nothing; a later user sync with roots present -> run, no reimport
        val actions = listOf(decide(roots = false), decide(self = true, roots = true), decide(roots = true))
        assertEquals(listOf(GoktSyncAction.RUN_THEN_REIMPORT, GoktSyncAction.NOTHING, GoktSyncAction.RUN), actions)
        assertEquals(1, actions.count { it == GoktSyncAction.RUN_THEN_REIMPORT })
    }

    @Test fun sourceRootsExistNeedsBindingsAndStdlibInEveryProjectDir() {
        val a = tmp.newFolder("a").toPath()
        val b = tmp.newFolder("b").toPath()
        assertFalse(GoktSyncPlan.sourceRootsExist(listOf(a)))
        a.resolve("build/gokt/bindings").toFile().mkdirs()
        assertFalse(GoktSyncPlan.sourceRootsExist(listOf(a)))
        a.resolve("build/gokt/stdlib").toFile().mkdirs()
        assertTrue(GoktSyncPlan.sourceRootsExist(listOf(a)))
        assertFalse(GoktSyncPlan.sourceRootsExist(listOf(a, b)))
    }
}
