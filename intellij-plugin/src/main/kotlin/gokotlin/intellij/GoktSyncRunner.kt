package gokotlin.intellij

import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.externalSystem.importing.ImportSpecBuilder
import com.intellij.openapi.externalSystem.model.ProjectSystemId
import com.intellij.openapi.externalSystem.model.execution.ExternalSystemTaskExecutionSettings
import com.intellij.openapi.externalSystem.service.execution.ProgressExecutionMode
import com.intellij.openapi.externalSystem.task.TaskCallback
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.util.ExternalSystemUtil
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

/** The decisions, free of the IDE (GoktSyncRunnerTest). */
object GoktSyncPlan {
    /** The directories below a project dir that the analysis reads as source roots. The IDE has them as roots only when they exist at import time. */
    val sourceRootDirs = listOf("build/gokt/bindings", "build/gokt/stdlib")

    /**
     * Run `goktSync` after this import?
     * @param enabled the setting "Run goktSync after Gradle sync"
     * @param isGoktProject the imported project has gokotlin modules
     * @param selfTriggered this import is the one we asked for after `goktSync`: it never runs the task again (no loop)
     */
    fun runAfterImport(enabled: Boolean, isGoktProject: Boolean, selfTriggered: Boolean): Boolean = enabled && isGoktProject && !selfTriggered

    /** The [sourceRootDirs] that exist in [projectDir]. Not every project gets both: one with a `stdlibDir` of its own never has `build/gokt/stdlib`. */
    fun sourceRoots(projectDir: Path): Set<String> = sourceRootDirs.filterTo(linkedSetOf()) { Files.isDirectory(projectDir.resolve(it)) }

    private val gradleScripts = listOf("settings.gradle.kts", "settings.gradle", "build.gradle.kts", "build.gradle")

    /**
     * P-653: the [dirs] that Gradle can run in: an imported module (a build [rootOf] knows), or a directory with a build or settings script of its own,
     * not imported yet (a new project, a subproject `gokt add` has just written). Any other, such as a `.genki/` in a Go project, gets no run.
     */
    fun gradleDirs(dirs: List<Path>, rootOf: (Path) -> Path?): List<Path> =
        dirs.filter { dir -> rootOf(dir) != null || gradleScripts.any { Files.isRegularFile(dir.resolve(it)) } }

    /**
     * P-464: the directories to start `goktSync` in, one Gradle run each, for the projects [dirs]. The projects of one Gradle build ([rootOf]) share one
     * run in its root directory, where the task name selects the task of every project; a project alone in its build runs in its own directory.
     */
    fun runDirs(dirs: List<Path>, rootOf: (Path) -> Path?): List<Path> =
        dirs.distinct().groupBy { rootOf(it) ?: it }.map { (root, projects) -> projects.singleOrNull() ?: root }
}

/**
 * P-101 (Q223): a Gradle sync runs no task, so after a version bump or a changed `import go.*` the stubs are stale. After each import of a project with
 * gokotlin modules this runs `goktSync` through the external-system task API (Build tool window, cancellable), refreshes the VFS of the generated
 * directories and, only when the run made new source roots (a fresh clone, a new dependency), asks for one more import.
 *
 * P-464: Gradle starts another daemon (up to its -Xmx, 3 GB in this repository) for every request that arrives while one is busy. So all of this is one
 * chain per IDE project: never two runs, two re-imports or a run and a re-import at a time, one of each per Gradle build and not per gokotlin project,
 * and [GoktSyncMemory] limits the workers or skips the step.
 */
object GoktSyncRunner {
    private val gradle = ProjectSystemId("GRADLE")
    private val reimporting = ConcurrentHashMap.newKeySet<String>()
    private val running = ConcurrentHashMap.newKeySet<String>()

    /** How a `goktSync` run is started; a test replaces it to see which runs the plugin asks for. */
    internal var startTask: (Project, ExternalSystemTaskExecutionSettings, TaskCallback) -> Unit = { project, settings, callback ->
        ExternalSystemUtil.runTask(settings, DefaultRunExecutor.EXECUTOR_ID, project, gradle, callback, ProgressExecutionMode.IN_BACKGROUND_ASYNC, false)
    }

    fun afterImport(project: Project) {
        if (project.isDisposed) return
        val base = project.basePath ?: return
        val dirs = gokotlinProjectDirs(project)
        // the import we asked for ourselves: consume the flag and stop here
        val self = reimporting.remove(base)
        if (!GoktSyncPlan.runAfterImport(GoktSettings.getInstance().runSyncAfterImport, dirs.isNotEmpty(), self)) return
        if (running.add(base)) Chain(project, base, dirs) {}.start()
    }

    /**
     * P-436: `goktSync` for [dirs] after changes of go.mod, gokt.yaml or `import go.*` lines. False when a sync of the project is already in flight
     * (the caller tries again); otherwise [onDone] runs on the EDT after the run, the refresh and the re-import, if [GoktAutoSyncPlan.reimportNeeded].
     * The re-import is ours: its import-finished event runs nothing (no loop). Directories outside every build are left out ([GoktSyncPlan.gradleDirs]).
     */
    fun runAuto(project: Project, dirs: List<Path>, onDone: () -> Unit): Boolean {
        val base = project.basePath ?: return true
        val roots = buildRoots(project)
        val gradleDirs = GoktSyncPlan.gradleDirs(dirs) { roots[it] }
        if (gradleDirs.isEmpty()) {
            ApplicationManager.getApplication().invokeLater { if (!project.isDisposed) onDone() }
            return true
        }
        if (!running.add(base)) return false
        Chain(project, base, gradleDirs, onDone).start()
        return true
    }

    /** P-683: takes the place of the one sync of [project] for work that is not Gradle's (`gokt bind`, [GoktStandalone.bind]); false when one is in flight. [release] gives it back. */
    fun acquire(project: Project): Boolean = running.add(project.basePath ?: return false)

    fun release(project: Project) { project.basePath?.let { running.remove(it) } }

    /** The Gradle project directories that are gokotlin projects, in module order without duplicates. */
    private fun gokotlinProjectDirs(project: Project): List<Path> =
        ModuleManager.getInstance(project).modules.filter { GoktModuleSdk.isGoktProjectModule(it) }
            .mapNotNull { ExternalSystemApiUtil.getExternalProjectPath(it) }.map { Path.of(it) }.distinct()
            .filter { GoktModuleSdk.isGoktProjectDir(it) }

    /** Gradle project directory -> root directory of its build, for the modules of [project]. */
    private fun buildRoots(project: Project): Map<Path, Path> = ModuleManager.getInstance(project).modules.mapNotNull { m ->
        val dir = ExternalSystemApiUtil.getExternalProjectPath(m) ?: return@mapNotNull null
        val root = ExternalSystemApiUtil.getExternalRootProjectPath(m) ?: return@mapNotNull null
        Path.of(dir) to Path.of(root)
    }.toMap()

    /** One sync of [dirs]: the Gradle runs one after another, the VFS refresh, the re-imports one after another. It holds [running] until its [end]. */
    private class Chain(private val project: Project, private val base: String, private val dirs: List<Path>, private val onDone: () -> Unit) {
        private val roots = buildRoots(project)
        private val before = dirs.associateWith { GoktAutoSyncPlan.snapshot(it) }

        fun start() = run(GoktSyncPlan.runDirs(dirs) { roots[it] })

        private fun run(todo: List<Path>) {
            if (project.isDisposed) return end()
            val dir = todo.firstOrNull() ?: return refresh(completed = true)
            val workers = GoktSyncMemory.workersNow(project, base) ?: return refresh(completed = false)
            val settings = ExternalSystemTaskExecutionSettings().apply {
                externalProjectPath = dir.toString()
                taskNames = listOf("goktSync")
                scriptParameters = "--max-workers=$workers"
                externalSystemIdString = gradle.id
            }
            startTask(project, settings, object : TaskCallback {
                override fun onSuccess() = run(todo.drop(1))
                override fun onFailure() = refresh(completed = false) // the failure is in the Build window; no re-import on top
            })
        }

        /** Off the EDT: a synchronous recursive refresh so the indexer sees the new stub files at once, then the decision on what the runs changed. */
        private fun refresh(completed: Boolean) {
            ApplicationManager.getApplication().executeOnPooledThread {
                if (project.isDisposed) return@executeOnPooledThread end()
                val lfs = LocalFileSystem.getInstance()
                val files = dirs.flatMap { d -> GoktAutoSyncPlan.refreshPaths.mapNotNull { lfs.refreshAndFindFileByNioFile(d.resolve(it)) } }
                if (files.isNotEmpty()) VfsUtil.markDirtyAndRefresh(false, true, true, *files.toTypedArray())
                val changed = dirs.filter { GoktAutoSyncPlan.reimportNeeded(before.getValue(it), GoktAutoSyncPlan.snapshot(it), completed) }
                reimport(changed.mapNotNull { roots[it] }.distinct())
            }
        }

        private fun reimport(todo: List<Path>) {
            ApplicationManager.getApplication().invokeLater {
                val root = todo.firstOrNull()
                if (project.isDisposed || root == null || GoktSyncMemory.workersNow(project, base) == null) return@invokeLater end()
                reimporting.add(base)
                ExternalSystemUtil.refreshProject(root.toString(), ImportSpecBuilder(project, gradle).withCallback(Consumer<Boolean> { imported ->
                    if (!imported) reimporting.remove(base) // no import-finished event will consume it
                    reimport(todo.drop(1))
                }))
            }
        }

        private fun end() {
            running.remove(base)
            ApplicationManager.getApplication().invokeLater { if (!project.isDisposed) onDone() }
        }
    }
}
