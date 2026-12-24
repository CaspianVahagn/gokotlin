package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** P-436: which changes trigger goktSync, the debounce / coalescing queue, no loop, and when a re-import happens; all without the IDE. */
class GoktAutoSyncPlanTest {
    @get:Rule val tmp = TemporaryFolder()

    // --- which events trigger
    @Test fun goModAndGoktYamlOfAProjectTrigger() {
        assertEquals("/p/app", GoktAutoSyncPlan.triggerDir("/p/app/go.mod", "/p"))
        assertEquals("/p/app", GoktAutoSyncPlan.triggerDir("/p/app/gokt.yaml", "/p"))
        assertEquals("/p", GoktAutoSyncPlan.triggerDir("/p/go.mod", "/p"))
    }

    @Test fun otherFilesDoNotTrigger() {
        assertNull(GoktAutoSyncPlan.triggerDir("/p/go.sum", "/p"))
        assertNull(GoktAutoSyncPlan.triggerDir("/p/build.gradle.kts", "/p"))
        assertNull(GoktAutoSyncPlan.triggerDir("go.mod", "/p"))
    }

    @Test fun outputDirectoriesNeverTrigger() {
        assertNull(GoktAutoSyncPlan.triggerDir("/p/build/gokt/bindings/go.mod", "/p"))
        assertNull(GoktAutoSyncPlan.triggerDir("/p/gen/go.mod", "/p"))
        assertNull(GoktAutoSyncPlan.triggerDir("/p/.gradle/x/go.mod", "/p"))
        assertNull(GoktAutoSyncPlan.triggerDir("/p/app/build/go.mod", "/p"))
    }

    @Test fun aParentNamedBuildOutsideTheProjectIsNotIgnored() =
        assertEquals("/build/p", GoktAutoSyncPlan.triggerDir("/build/p/go.mod", "/build/p"))

    @Test fun onlySourcesBelowSrcCount() {
        assertTrue(GoktAutoSyncPlan.isSourceFile("src/main/kotlin/Main.kt"))
        assertTrue(GoktAutoSyncPlan.isSourceFile("src/test/kotlin/MainTest.kt"))
        assertFalse(GoktAutoSyncPlan.isSourceFile("gen/Main.kt"))
        assertFalse(GoktAutoSyncPlan.isSourceFile("build/gokt/bindings/go/strings.kt"))
        assertFalse(GoktAutoSyncPlan.isSourceFile("src/main/resources/x.txt"))
    }

    // --- go imports
    @Test fun goImportsAreNormalisedAndOnlyGoOnes() {
        val text = """
            package app
            import go.crypto.sha256
            import   go.strings  as s // c
            import go.fmt;
            import kotlin.collections.List
            val x = 1
        """.trimIndent()
        assertEquals(setOf("import go.crypto.sha256", "import go.strings as s", "import go.fmt"), GoktAutoSyncPlan.goImports(text))
    }

    @Test fun anAddedRemovedOrChangedImportIsAChangeOtherEditsAreNot() {
        val a = GoktAutoSyncPlan.goImports("import go.fmt\nfun f() {}")
        assertTrue(GoktAutoSyncPlan.importsChanged(a, GoktAutoSyncPlan.goImports("import go.fmt\nimport go.os\n")))
        assertTrue(GoktAutoSyncPlan.importsChanged(a, GoktAutoSyncPlan.goImports("fun f() {}")))
        assertTrue(GoktAutoSyncPlan.importsChanged(a, GoktAutoSyncPlan.goImports("import go.fmt as f\n")))
        assertFalse(GoktAutoSyncPlan.importsChanged(a, GoktAutoSyncPlan.goImports("import go.fmt\nfun f() { println(1) }")))
        assertFalse(GoktAutoSyncPlan.importsChanged(a, GoktAutoSyncPlan.goImports("import   go.fmt // note\n")))
        assertFalse(GoktAutoSyncPlan.importsChanged(null, a))
    }

    // --- the queue
    @Test fun aChangeWhileIdleArmsTheTimerAndFiresOnce() {
        val q = GoktSyncQueue()
        assertTrue(q.request())
        assertTrue(q.request()) // debounce: re-armed, still one run
        assertTrue(q.fire())
        assertFalse(q.fire()) // a stale timer does nothing
        assertFalse(q.finished())
        assertEquals(GoktSyncQueue.State.IDLE, q.state)
    }

    @Test fun changesDuringARunScheduleExactlyOneMore() {
        val q = GoktSyncQueue()
        q.request(); q.fire()
        assertFalse(q.request())
        assertFalse(q.request())
        assertTrue(q.finished())
        assertTrue(q.fire())
        assertFalse(q.finished())
    }

    @Test fun aRunThatKeepsChangingItsInputsStopsAfterTheChainCap() {
        val q = GoktSyncQueue(maxChain = 2)
        q.request(); q.fire()
        var runs = 1
        while (true) {
            q.request() // goktSync rewrote go.mod during the run
            if (!q.finished()) break
            q.fire(); runs++
        }
        assertEquals(3, runs)
        assertEquals(GoktSyncQueue.State.IDLE, q.state)
        // the next real change starts a new chain
        assertTrue(q.request()); assertTrue(q.fire())
    }

    @Test fun busyGoesBackToScheduled() {
        val q = GoktSyncQueue()
        q.request(); q.fire(); q.busy()
        assertEquals(GoktSyncQueue.State.SCHEDULED, q.state)
        assertTrue(q.fire())
    }

    // --- re-import
    private val bindings = "build/gokt/bindings"
    private val stdlib = "build/gokt/stdlib"
    private fun snap(deps: String?, vararg roots: String = arrayOf(bindings, stdlib)) = GoktSyncSnapshot(deps, roots.toSet())

    @Test fun reimportOnlyWhenDependenciesChangedOrRootsAppeared() {
        assertFalse(GoktAutoSyncPlan.reimportNeeded(snap("a\n"), snap("a\n"), true))
        assertTrue(GoktAutoSyncPlan.reimportNeeded(snap("a\n"), snap("a\nb\n"), true))
        assertTrue(GoktAutoSyncPlan.reimportNeeded(snap(null), snap("a\n"), true))
        assertTrue(GoktAutoSyncPlan.reimportNeeded(snap("a", bindings), snap("a", bindings, stdlib), true))
        assertFalse(GoktAutoSyncPlan.reimportNeeded(snap("a"), snap("a"), true))
        // P-464: a project with its own stdlibDir never gets build/gokt/stdlib; that is not a fresh clone
        assertFalse(GoktAutoSyncPlan.reimportNeeded(snap("a", bindings), snap("a", bindings), true))
    }

    @Test fun aFailedRunNeverReimports() = assertFalse(GoktAutoSyncPlan.reimportNeeded(snap("a"), snap("b"), false))

    @Test fun theReimportItTriggersRunsNothing() {
        // no loop with the after-sync path: our re-import is flagged self-triggered, so the import-finished event runs nothing
        assertFalse(GoktSyncPlan.runAfterImport(enabled = true, isGoktProject = true, selfTriggered = true))
    }

    @Test fun snapshotReadsDependenciesAndRoots() {
        val d = tmp.newFolder("proj").toPath()
        assertEquals(GoktSyncSnapshot(null, emptySet()), GoktAutoSyncPlan.snapshot(d))
        d.resolve("build/gokt/bindings").toFile().mkdirs()
        d.resolve("build/gokt/stdlib").toFile().mkdirs()
        d.resolve("build/gokt/dependencies.txt").toFile().writeText("x\n")
        assertEquals(snap("x\n"), GoktAutoSyncPlan.snapshot(d))
    }
}
