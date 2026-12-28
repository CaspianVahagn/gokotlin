package gokotlin.intellij

import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.externalSystem.service.project.IdeModifiableModelsProviderImpl
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.platform.workspace.jps.entities.ContentRootEntity
import com.intellij.platform.workspace.jps.entities.DependencyScope
import com.intellij.platform.workspace.jps.entities.ModuleDependency
import com.intellij.platform.workspace.jps.entities.ModuleDependencyItem
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import com.intellij.platform.workspace.jps.entities.ModuleId
import com.intellij.platform.workspace.jps.entities.ModuleSourceDependency
import com.intellij.platform.workspace.jps.entities.SdkDependency
import com.intellij.platform.workspace.jps.entities.SdkId
import com.intellij.platform.workspace.jps.entities.SourceRootEntity
import com.intellij.platform.workspace.jps.entities.SourceRootTypeId
import com.intellij.platform.workspace.storage.EntitySource
import com.intellij.workspaceModel.ide.NonPersistentEntitySource
import com.intellij.util.concurrency.annotations.RequiresEdt
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.config.CompilerSettings
import org.jetbrains.kotlin.idea.compiler.configuration.IdeKotlinVersion
import org.jetbrains.kotlin.idea.facet.configureFacet
import org.jetbrains.kotlin.idea.facet.getOrCreateFacet
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import java.nio.file.Path

/** A source directory of a [GoktModuleSpec]: a content root of its own; [test]: a test source root. */
data class GoktRoot(val path: Path, val test: Boolean = false)

/**
 * The module of one gokotlin directory without Gradle (ADR-0067): its [roots], and the modules that own the sources of a library: [modules] by name (a Gradle module), [specs] the
 * [name]s of other specs. [name] is the wish: a module of the project that has the name already keeps it ([GoktWorkspaceModules.names]).
 */
data class GoktModuleSpec(val name: String, val roots: List<GoktRoot>, val modules: List<String> = emptyList(), val specs: List<String> = emptyList())

/**
 * P-683 (ADR-0067): the plugin's modules in the workspace model, the IDE model of a gokotlin directory without Gradle: the gokotlin SDK and a Kotlin facet with the compiler
 * arguments of ADR-0010. A shared stdlib module instead of a stdlib root per module does not work: the stubs use `internal` declarations of the stdlib.
 */
object GoktWorkspaceModules {
    /** The compiler arguments of ADR-0010, those of the analysis modules of a Gradle build. */
    val ARGUMENTS = listOf(
        "-Xstdlib-compilation", "-Xallow-kotlin-package", "-Xdont-warn-on-error-suppression", "-XXLanguage:+FullValueClasses", "-XXLanguage:-IntrinsicConstEvaluation",
        "-no-stdlib", "-no-reflect", "-no-jdk",
    )

    /** The Kotlin version of the embedded compiler (gradle/libs.versions.toml). */
    private const val KOTLIN_VERSION = "2.5.0"

    /**
     * The entity source of the modules: nothing of them is written to `.idea` or `*.iml`, and the platform leaves modules with it out of the cache that it keeps of the project
     * model (`RemoveTransientJpsEntities`), so they are added at every project open. A source class of the plugin has no generated metadata: that cache could not be written at all.
     */
    private val source: EntitySource = NonPersistentEntitySource

    /** A module of the plugin: one with a content root (its stubs, its stdlib) in the plugin's work directories. */
    fun isOurs(module: ModuleEntity): Boolean {
        val work = url(GoktWorkDirectory.parent()) + "/"
        return module.entitySource == source && module.contentRoots.any { it.url.url.startsWith(work) }
    }

    /** The names of the plugin's modules in [project]. */
    fun existing(project: Project): Set<String> =
        WorkspaceModel.getInstance(project).currentSnapshot.entities(ModuleEntity::class.java).filter(::isOurs).map { it.name }.toSortedSet()

    /** A name for each of [specs], in order: its own, or with `-2`, `-3`, ... when one of [taken] or an earlier spec has it. */
    fun names(specs: List<GoktModuleSpec>, taken: Set<String>): Map<String, String> {
        val used = taken.toMutableSet()
        return specs.associate { s -> s.name to generateSequence(1) { it + 1 }.map { if (it == 1) s.name else "${s.name}-$it" }.first(used::add) }
    }

    /** What [apply] would do: the names to remove and the modules to add; null when everything is as [specs] say. */
    private class Change(val gone: List<String>, val new: Map<String, GoktModuleSpec>, val names: Map<String, String>)

    private fun change(project: Project, specs: List<GoktModuleSpec>): Change? {
        val (ours, others) = WorkspaceModel.getInstance(project).currentSnapshot.entities(ModuleEntity::class.java).toList().partition(::isOurs)
        val names = names(specs, others.mapTo(HashSet()) { it.name })
        val wanted = specs.associateBy { names.getValue(it.name) }
        val stay = ours.filter { m -> wanted[m.name]?.let { isAsWanted(m, it, names) } == true }.mapTo(HashSet()) { it.name }
        val gone = ours.map { it.name }.filter { it !in stay }
        val new = wanted.filterKeys { it !in stay }
        return if (gone.isEmpty() && new.isEmpty()) null else Change(gone, new, names)
    }

    /** Whether [apply] would change something; any thread. */
    fun differs(project: Project, specs: List<GoktModuleSpec>): Boolean = change(project, specs) != null

    /**
     * Makes the plugin's modules of [project] exactly [specs] (distinct names) in one write action. A module that is as its spec says stays, so nothing is indexed again.
     * [arguments] null: no facet (a test).
     */
    @RequiresEdt
    fun apply(project: Project, specs: List<GoktModuleSpec>, arguments: List<String>? = ARGUMENTS) {
        if (project.isDisposed) return
        val change = change(project, specs) ?: return
        val model = WorkspaceModel.getInstance(project)
        WriteAction.run<RuntimeException> {
            val sdk = GoktSdk.getOrCreate(project)
            val sdkDependency = SdkDependency(SdkId(sdk.name, sdk.sdkType.name))
            val urls = model.getVirtualFileUrlManager()
            model.updateProjectModel("gokotlin modules without Gradle") { storage ->
                change.gone.forEach { name -> storage.resolve(ModuleId(name))?.let { storage.removeEntity(it) } }
                for ((name, spec) in change.new) {
                    storage.addEntity(ModuleEntity(name, listOf(sdkDependency) + dependencies(spec, change.names), source) {
                        contentRoots = spec.roots.map { root ->
                            val url = urls.getOrCreateFromUrl(url(root.path))
                            ContentRootEntity(url, emptyList(), source) {
                                sourceRoots = listOf(SourceRootEntity(url, rootType(root), source))
                            }
                        }
                    })
                }
            }
            if (arguments != null) for (name in change.new.keys) ModuleManager.getInstance(project).findModuleByName(name)?.let { configureKotlin(project, it, arguments) }
        }
    }

    private fun isAsWanted(module: ModuleEntity, spec: GoktModuleSpec, names: Map<String, String>): Boolean =
        module.contentRoots.flatMap { it.sourceRoots }.map { it.url.url to it.rootTypeId } == spec.roots.map { url(it.path) to rootType(it) } &&
            module.dependencies.filter { it !is SdkDependency } == dependencies(spec, names)

    /** The module's own sources come first, then the modules of the libraries. */
    private fun dependencies(spec: GoktModuleSpec, names: Map<String, String>): List<ModuleDependencyItem> =
        listOf(ModuleSourceDependency) + (spec.modules + spec.specs.map { names.getValue(it) }).map { ModuleDependency(ModuleId(it), false, DependencyScope.COMPILE, false) }

    private fun url(path: Path): String = VfsUtilCore.pathToUrl(path.toString())

    private fun rootType(root: GoktRoot) = SourceRootTypeId(if (root.test) "java-test" else "java-source")

    private fun configureKotlin(project: Project, module: Module, arguments: List<String>) {
        val provider = IdeModifiableModelsProviderImpl(project)
        val facet = module.getOrCreateFacet(provider, false, null, false)
        facet.configureFacet(IdeKotlinVersion.get(KOTLIN_VERSION), JvmPlatforms.defaultJvmPlatform, provider, false, emptyList(), emptyList())
        val settings = facet.configuration.settings
        val parsed = K2JVMCompilerArguments()
        parseCommandLineArguments(arguments, parsed)
        settings.useProjectSettings = false
        settings.compilerArguments = parsed
        settings.compilerSettings = CompilerSettings()
        settings.updateMergedArguments()
        provider.commit()
    }
}
