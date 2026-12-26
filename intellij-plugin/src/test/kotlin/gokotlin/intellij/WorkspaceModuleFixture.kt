package gokotlin.intellij

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.externalSystem.service.project.IdeModifiableModelsProviderImpl
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.platform.backend.workspace.WorkspaceModel
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.platform.workspace.jps.entities.ContentRootEntity
import com.intellij.platform.workspace.jps.entities.ModuleDependencyItem
import com.intellij.platform.workspace.jps.entities.ModuleEntity
import com.intellij.platform.workspace.jps.entities.ModuleSourceDependency
import com.intellij.platform.workspace.jps.entities.SdkDependency
import com.intellij.platform.workspace.jps.entities.SdkId
import com.intellij.platform.workspace.jps.entities.SourceRootEntity
import com.intellij.platform.workspace.jps.entities.SourceRootTypeId
import com.intellij.platform.workspace.storage.EntitySource
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.config.CompilerSettings
import org.jetbrains.kotlin.idea.compiler.configuration.IdeKotlinVersion
import org.jetbrains.kotlin.idea.facet.configureFacet
import org.jetbrains.kotlin.idea.facet.getOrCreateFacet
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import java.nio.file.Path

/** The entity source of a module that only a plugin owns: not a `JpsFileEntitySource`, so the project model is never written to `.idea` or `*.iml` (ADR-0067). */
object GoktEntitySource : EntitySource

/** The compiler arguments of ADR-0010, those of the analysis modules of a Gradle build. */
val ADR_0010_ARGUMENTS = listOf(
    "-Xstdlib-compilation", "-Xallow-kotlin-package", "-Xdont-warn-on-error-suppression", "-XXLanguage:+FullValueClasses",
    "-no-stdlib", "-no-reflect", "-no-jdk",
)

/**
 * ADR-0067 spike: a module made through the workspace model, one content root (= source root) per directory of [roots], the gokotlin SDK,
 * a Kotlin facet with [arguments] (null: no facet at all).
 * A shared stdlib module instead of a stdlib root per module does not work: the stubs use `internal` declarations of the stdlib.
 */
fun addWorkspaceModule(project: Project, name: String, roots: List<Path>, arguments: List<String>? = ADR_0010_ARGUMENTS): Module {
    var module: Module? = null
    ApplicationManager.getApplication().invokeAndWait {
        WriteAction.run<RuntimeException> {
            val sdk = GoktSdk.getOrCreate(project)
            val model = WorkspaceModel.getInstance(project)
            val urls = model.getVirtualFileUrlManager()
            val dependencies = buildList<ModuleDependencyItem> {
                add(SdkDependency(SdkId(sdk.name, sdk.sdkType.name)))
                add(ModuleSourceDependency)
            }
            model.updateProjectModel("gokotlin module $name") { storage ->
                storage.addEntity(ModuleEntity(name, dependencies, GoktEntitySource) {
                    contentRoots = roots.map { root ->
                        val url = urls.getOrCreateFromUrl(VfsUtilCore.pathToUrl(root.toString()))
                        ContentRootEntity(url, emptyList(), GoktEntitySource) {
                            sourceRoots = listOf(SourceRootEntity(url, SourceRootTypeId("java-source"), GoktEntitySource))
                        }
                    }
                })
            }
            module = ModuleManager.getInstance(project).findModuleByName(name)
            if (arguments != null) configureKotlin(project, module!!, arguments)
        }
    }
    return module!!
}

private fun configureKotlin(project: Project, module: Module, arguments: List<String>) {
    val provider = IdeModifiableModelsProviderImpl(project)
    val facet = module.getOrCreateFacet(provider, false, null, false)
    facet.configureFacet(IdeKotlinVersion.get("2.4.21"), JvmPlatforms.defaultJvmPlatform, provider, false, emptyList(), emptyList())
    val settings = facet.configuration.settings
    val parsed = K2JVMCompilerArguments()
    parseCommandLineArguments(arguments, parsed)
    settings.useProjectSettings = false
    settings.compilerArguments = parsed
    settings.compilerSettings = CompilerSettings()
    settings.updateMergedArguments()
    provider.commit()
}
