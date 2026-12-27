package gokotlin.intellij

import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.model.project.ModuleData
import com.intellij.openapi.externalSystem.model.project.ProjectData
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.ExternalSystemModulePropertyManager
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.testFramework.HeavyPlatformTestCase
import com.intellij.testFramework.PlatformTestUtil
import java.nio.file.Files
import java.nio.file.Path

/** P-653: the plugin starts `goktSync` only for a directory that a Gradle build holds. */
class GoktSyncWithoutBuildTest : HeavyPlatformTestCase() {
    private val runs = mutableListOf<String>()
    private lateinit var original: (com.intellij.openapi.project.Project, ExternalSystemTaskExecutionSettings, TaskCallback) -> Unit

    override fun setUp() {
        super.setUp()
        original = GoktSyncRunner.startTask
        // a run "fails" at once: no re-import follows
        GoktSyncRunner.startTask = { _, settings, callback -> runs.add(settings.externalProjectPath); callback.onFailure() }
    }

    override fun tearDown() {
        try {
            GoktSyncRunner.startTask = original
        } finally {
            super.tearDown()
        }
    }

    private fun goktDir(vararg extra: String): Path {
        val dir = createTempDirectory().toPath().resolve(".genki")
        Files.createDirectories(dir.resolve("src/main/kotlin"))
        for (name in listOf("gokt.yaml", "go.mod") + extra) Files.writeString(dir.resolve(name), "")
        return dir
    }

    /** `runAuto` as a change of `go.mod` calls it, to its end; the runs it started. */
    private fun sync(vararg dirs: Path): List<String> {
        runs.clear()
        var done = false
        assertTrue(GoktSyncRunner.runAuto(project, dirs.toList()) { done = true })
        val deadline = System.currentTimeMillis() + 20_000
        while (!done) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            check(System.currentTimeMillis() < deadline) { "the sync did not end" }
            Thread.sleep(10)
        }
        return runs.toList()
    }

    fun testNoRunWithoutAGradleBuild() {
        assertEquals(emptyList<String>(), sync(goktDir()))
        // and the next change is not blocked by it
        val built = goktDir("build.gradle.kts")
        assertEquals(listOf(built.toString()), sync(built))
    }

    /** A new project, or a subproject that `gokt add` has just written: a build that is not imported yet is synced as before. */
    fun testABuildThatIsNotImportedYetRuns() {
        for (file in listOf("build.gradle.kts", "build.gradle", "settings.gradle.kts", "settings.gradle")) {
            val dir = goktDir(file)
            assertEquals(file, listOf(dir.toString()), sync(dir))
        }
    }

    /** An imported module needs no build file of its own (the analysis modules of this repository). */
    fun testAnImportedModuleRuns() {
        val dir = goktDir()
        importedModule(dir)
        assertEquals(listOf(dir.toString()), sync(dir))
    }

    /** The run after a Gradle import, the way a new project gets its stubs, is untouched. */
    fun testAnImportedGoktProjectRunsAfterTheImport() {
        val dir = goktDir("build.gradle.kts")
        importedModule(dir)
        GoktSyncRunner.afterImport(project)
        assertEquals(listOf(dir.toString()), runs.toList())
        // wait for the end of that chain
        val outside = goktDir("build.gradle.kts")
        val deadline = System.currentTimeMillis() + 20_000
        var done = false
        while (!GoktSyncRunner.runAuto(project, listOf(outside)) { done = true } || !done) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            check(System.currentTimeMillis() < deadline) { "the sync did not end" }
            Thread.sleep(10)
        }
    }

    private fun importedModule(dir: Path) {
        val gradle = ProjectSystemId("GRADLE")
        ExternalSystemModulePropertyManager.getInstance(createModule("imported")).setExternalOptions(
            gradle,
            ModuleData("imported", gradle, "java", "imported", dir.toString(), dir.toString()),
            ProjectData(gradle, "outer", dir.parent.toString(), dir.parent.toString()),
        )
    }

    fun testOnlyTheDirectoriesOfABuildRun() {
        val built = goktDir("build.gradle.kts")
        assertEquals(listOf(built.toString()), sync(goktDir(), built))
    }
}
