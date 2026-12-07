package gokotlin.intellij

import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** What the listener does after a Gradle sync (P-101). */
enum class GoktSyncAction { NOTHING, RUN, RUN_THEN_REIMPORT }

/** The decision, free of the IDE (GoktSyncRunnerTest). */
object GoktSyncPlan {
    /** The directories below a project dir that `goktSync` fills; the IDE needs them as source roots (`build/gokt/bindings`, `build/gokt/stdlib`) and for `gen/`. */
    val generatedDirs = listOf("build/gokt/bindings", "build/gokt/stdlib", "gen")

    /** The directories the sync needs to exist at import time for the source roots to be there: the analysis ones (not `gen/`). */
    val sourceRootDirs = generatedDirs.take(2)

    /**
     * @param enabled the setting "Run goktSync after Gradle sync"
     * @param isGoktProject the imported project has gokotlin modules
     * @param selfTriggered this import is the one we asked for after `goktSync`: it never runs the task again (no loop)
     * @param sourceRootsExisted both generated source roots existed when the import finished; if not, the import saw no roots and needs exactly one more
     */
    fun decide(enabled: Boolean, isGoktProject: Boolean, selfTriggered: Boolean, sourceRootsExisted: Boolean): GoktSyncAction = when {
        selfTriggered || !enabled || !isGoktProject -> GoktSyncAction.NOTHING
        sourceRootsExisted -> GoktSyncAction.RUN
        else -> GoktSyncAction.RUN_THEN_REIMPORT
    }

    fun sourceRootsExist(projectDirs: List<Path>): Boolean = projectDirs.all { d -> sourceRootDirs.all { Files.isDirectory(d.resolve(it)) } }
}

/**
 * P-101 (Q223): a Gradle sync runs no task, so after a version bump or a changed `import go.*` the stubs are stale. After each import of a project with
 * gokotlin modules this runs `goktSync` through the external-system task API (Build tool window, cancellable), refreshes the VFS of the generated
 * directories and, only when the source roots were missing at import time (a fresh clone), asks for one more import.
 */
object GoktSyncRunner {
    private val gradle = ProjectSystemId("GRADLE")
    private val reimporting = ConcurrentHashMap.newKeySet<String>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    fun afterImport(project: Project) {
        if (project.isDisposed) return
        val base = project.basePath ?: return
        val dirs = gokotlinProjectDirs(project)
        // the import we asked for ourselves: consume the flag and stop here
        val self = reimporting.remove(base)
        val action = GoktSyncPlan.decide(GoktSettings.getInstance().runSyncAfterImport, dirs.isNotEmpty(), self, GoktSyncPlan.sourceRootsExist(dirs))
        if (action == GoktSyncAction.NOTHING || !running.add(base)) return
        val reimport = action == GoktSyncAction.RUN_THEN_REIMPORT
        runSync(project, base, dirs, 0, reimport)
    }

    /** The Gradle project directories that are gokotlin projects, in module order without duplicates. */
    private fun gokotlinProjectDirs(project: Project): List<Path> =
        ModuleManager.getInstance(project).modules.filter { GoktModuleSdk.isGoktProjectModule(it) }
            .mapNotNull { ExternalSystemApiUtil.getExternalProjectPath(it) }.map { Path.of(it) }.distinct()
            .filter { GoktModuleSdk.isGoktProjectDir(it) }

    private fun runSync(project: Project, base: String, dirs: List<Path>, index: Int, reimport: Boolean) {
        if (index >= dirs.size || project.isDisposed) return finish(project, base, dirs, reimport, index >= dirs.size)
        val settings = ExternalSystemTaskExecutionSettings().apply {
            externalProjectPath = dirs[index].toString()
            taskNames = listOf("goktSync")
            externalSystemIdString = gradle.id
        }
        ExternalSystemUtil.runTask(settings, DefaultRunExecutor.EXECUTOR_ID, project, gradle, object : TaskCallback {
            override fun onSuccess() = runSync(project, base, dirs, index + 1, reimport)
            override fun onFailure() = finish(project, base, dirs, reimport = false, completed = false) // the failure is in the Build window; no re-import on top
        }, ProgressExecutionMode.IN_BACKGROUND_ASYNC, false)
    }

    private fun finish(project: Project, base: String, dirs: List<Path>, reimport: Boolean, completed: Boolean) {
        running.remove(base)
        if (project.isDisposed) return
        val files = dirs.flatMap { d -> GoktSyncPlan.generatedDirs.map { d.resolve(it) } }.map { it.toFile() }
        LocalFileSystem.getInstance().refreshIoFiles(files, true, true) {
            if (reimport && completed && !project.isDisposed) {
                reimporting.add(base)
                ApplicationManager.getApplication().invokeLater {
                    if (project.isDisposed) return@invokeLater
                    dirs.forEach { ExternalSystemUtil.refreshProject(it.toString(), com.intellij.openapi.externalSystem.importing.ImportSpecBuilder(project, gradle)) }
                }
            }
        }
    }
}
