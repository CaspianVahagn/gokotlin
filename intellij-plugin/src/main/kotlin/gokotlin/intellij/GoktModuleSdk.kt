package gokotlin.intellij

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.externalSystem.util.ExternalSystemApiUtil
import com.intellij.openapi.externalSystem.service.project.manage.ProjectDataImportListener
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.roots.impl.ModifiableModelCommitter
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.VfsUtilCore
import java.nio.file.Files
import java.nio.file.Path

/**
 * S8-13 (Q187, ADR-0014): the IDE-analysis modules (`:ide-*`, `:stdlib`, ADR-0010) must be analysed without a JDK.
 * The Kotlin IDE ignores `-no-jdk` and uses the module SDK that the Gradle import sets (the toolchain JDK); K2 then maps `kotlin.String`, `CharSequence`
 * and the collections to `java.lang` / `java.util`. This replaces the SDK of those modules after every Gradle import and when a project opens.
 * P-97 (Q224): the same for the modules of a user project (`gokt init`, the Gradle plugin): `<root>`, `<root>.main`, `<root>.test`, found by
 * their directory ([isGoktProjectDir]), not by name.
 * P-223 (Q189): the replacement is the empty [GoktSdk] (no roots, so still no JDK class), not `null` any more: the Kotlin plugin shows its
 * "Project JDK is not defined / Setup SDK" banner on every file of a JVM-platform module whose SDK is `null`.
 */
object GoktModuleSdk {
    /** `<root>.ide-e2e-io_writer`, `<root>.ide-e2e-io_writer.main`, ... (IntelliJ appends the source set); `<root>.stdlib.main` only in a project that has `ide-*` modules. */
    fun isAnalysisModule(module: Module, hasIdeModules: Boolean): Boolean {
        val parts = module.name.split('.')
        return parts.any { it.startsWith("ide-") } || (hasIdeModules && parts.drop(1).firstOrNull() == "stdlib")
    }

    fun analysisModules(project: Project): List<Module> {
        val modules = ModuleManager.getInstance(project).modules
        val hasIde = modules.any { m -> m.name.split('.').any { it.startsWith("ide-") } }
        return modules.filter { isAnalysisModule(it, hasIde) || isGoktProjectModule(it) }
    }

    /**
     * A gokotlin project directory: `gokt.yaml` (written by `gokt init`), or a `go.mod` next to `src/main/kotlin` (projects from before
     * `gokt.yaml`). A JVM module never has either, so the repository's compiler modules and other JVM modules keep their JDK.
     */
    fun isGoktProjectDir(dir: Path): Boolean =
        Files.isRegularFile(dir.resolve("gokt.yaml")) ||
            (Files.isRegularFile(dir.resolve("go.mod")) && Files.isDirectory(dir.resolve("src/main/kotlin")))

    /**
     * The module belongs to a gokotlin project: its Gradle project directory, or a content root or one of the three directories above it
     * (`<p>/src/main` of the source-set module `<root>.main` -> `<p>`), is a [isGoktProjectDir].
     */
    fun isGoktProjectModule(module: Module): Boolean {
        val starts = buildList {
            ExternalSystemApiUtil.getExternalProjectPath(module)?.let { add(it) }
            ModuleRootManager.getInstance(module).contentRootUrls.forEach { add(VfsUtilCore.urlToPath(it)) }
        }
        return starts.asSequence()
            .flatMap { start -> generateSequence(Path.of(start)) { it.parent }.take(4) }
            .distinct()
            .any(::isGoktProjectDir)
    }

    /** The module's SDK is not the gokotlin SDK: a JDK, an inherited project SDK, none (`null`, also from plugin versions before P-223). */
    private fun needsGoktSdk(module: Module): Boolean =
        ModuleRootManager.getInstance(module).let { it.isSdkInherited || !GoktSdk.isGoktSdk(it.sdk) }

    /**
     * Sets the module SDK of every analysis module to the gokotlin SDK ([GoktSdk.getOrCreate], created here the first time); returns the
     * modules changed. Idempotent: a second run changes nothing and commits nothing.
     * All modules change in ONE write action and ONE workspace-model commit (`multiCommit`): a commit per module (`ModuleRootModificationUtil`)
     * re-indexes the storage and fires a roots-changed event each time, which froze the EDT for seconds with the ~500 golden/debug case modules (S8-04).
     */
    fun apply(project: Project): List<Module> {
        val app = ApplicationManager.getApplication()
        var changed: List<Module> = emptyList()
        val change = {
            if (!project.isDisposed) {
                val todo = analysisModules(project).filter { !it.isDisposed && needsGoktSdk(it) }
                if (todo.isNotEmpty()) {
                    WriteAction.run<RuntimeException> {
                        val sdk = GoktSdk.getOrCreate(project)
                        val models = todo.map { m -> ModuleRootManager.getInstance(m).modifiableModel.also { it.sdk = sdk } }
                        ModifiableModelCommitter.multiCommit(models, ModuleManager.getInstance(project).getModifiableModel())
                    }
                }
                changed = todo
            }
        }
        if (app.isDispatchThread) change() else app.invokeAndWait(change)
        return changed
    }
}

/** After a Gradle (external system) import the SDK is set again (the toolchain JDK): replace it once the import data is applied. */
class GoktSdkImportListener : ProjectDataImportListener {
    override fun onImportFinished(projectPath: String?) {
        applyAll(projectPath)
        // P-101: only here, not in onFinalTasksFinished (which follows the same import)
        openFor(projectPath).forEach { GoktSyncRunner.afterImport(it) }
    }
    override fun onFinalTasksFinished(projectPath: String?) = applyAll(projectPath)

    private fun applyAll(projectPath: String?) {
        // the listener is registered per project (<projectListeners>), but the topic is also published for the application: match by base path
        openFor(projectPath).forEach { GoktModuleSdk.apply(it) }
    }

    private fun openFor(projectPath: String?): List<Project> =
        ProjectManager.getInstance().openProjects.filter { projectPath == null || it.basePath == projectPath || projectPath.startsWith(it.basePath ?: "\u0000") }
}

/** A project that was opened (not imported) keeps the persisted SDK of the last import: replace it there as well. */
class GoktSdkStartupActivity : ProjectActivity {
    override suspend fun execute(project: Project) {
        GoktModuleSdk.apply(project)
    }
}
