package gokotlin.intellij

import com.intellij.icons.AllIcons
import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.AdditionalDataConfigurable
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.openapi.projectRoots.SdkAdditionalData
import com.intellij.openapi.projectRoots.SdkModel
import com.intellij.openapi.projectRoots.SdkModificator
import com.intellij.openapi.projectRoots.SdkType
import com.intellij.openapi.projectRoots.impl.SdkConfigurationUtil
import com.intellij.openapi.roots.OrderRootType
import org.jdom.Element
import javax.swing.Icon

/**
 * P-223 (ADR-0014): the module SDK of the gokotlin analysis modules. An SDK with no home and no roots: K2 builds the module's SDK
 * library from the `CLASSES` roots, so no `java.*` class reaches the module (what "no SDK" gave), and the Kotlin plugin's
 * "Project JDK is not defined / Setup SDK" banner, which shows for a JVM-platform module whose SDK is `null`, stays away.
 * Not a `JavaSdkType`, so nothing treats it as a JDK. The same idea as the Kotlin plugin's own `KotlinSdkType` for non-JVM modules.
 */
class GoktSdkType : SdkType(TYPE_NAME) {
    @Suppress("OVERRIDE_DEPRECATION") // abstract in SdkType, so it must be implemented
    override fun suggestHomePath(): String? = null
    override fun isValidSdkHome(path: String): Boolean = true
    override fun suggestSdkName(currentSdkName: String?, sdkHome: String): String = GoktSdk.NAME
    override fun getPresentableName(): String = "gokt (no JDK)"
    override fun getIcon(): Icon = AllIcons.Nodes.PpLib
    /** No home directory on purpose: without this override the SDK is shown as invalid (red) in Project Structure. */
    override fun sdkHasValidPath(sdk: Sdk): Boolean = true
    override fun getVersionString(sdk: Sdk): String = GoktSdk.version()
    /** Nothing can be added in the SDK editor, least of all JDK jars. */
    override fun isRootTypeApplicable(type: OrderRootType): Boolean = false
    /** Created by the plugin ([GoktSdk.getOrCreate]), not from the "+" of Project Structure. */
    override fun allowCreationByUser(): Boolean = false
    override fun createAdditionalDataConfigurable(sdkModel: SdkModel, sdkModificator: SdkModificator): AdditionalDataConfigurable? = null
    override fun saveAdditionalData(additionalData: SdkAdditionalData, additional: Element) {}

    companion object {
        /** The persisted id of the type: it keeps the name of 0.22.2, what the IDE shows is [getPresentableName]. */
        const val TYPE_NAME = "gokotlin"
        fun getInstance(): GoktSdkType = findInstance(GoktSdkType::class.java)
    }
}

/** The one gokotlin SDK of a project's SDK table (the application table; the environment's view for a WSL / remote project). */
object GoktSdk {
    const val NAME = "gokt"
    /** The name up to 0.22.2; an SDK of that name is renamed to [NAME] ([getOrCreate]). */
    const val OLD_NAME = "gokotlin"
    private const val PLUGIN_ID = "io.github.caspianvahagn.gokotlin"

    fun version(): String = PluginManagerCore.getPlugin(PluginId.getId(PLUGIN_ID))?.version ?: "dev"

    fun table(project: Project): ProjectJdkTable = ProjectJdkTable.getInstance(project)

    fun isGoktSdk(sdk: Sdk?): Boolean = sdk?.sdkType is GoktSdkType

    /** The existing gokt SDK: preferably the one named [NAME] or [OLD_NAME], else any of the type (the user may have renamed it); null if none. */
    fun find(project: Project): Sdk? {
        val ours = table(project).getSdksOfType(GoktSdkType.getInstance())
        return ours.firstOrNull { it.name == NAME } ?: ours.firstOrNull { it.name == OLD_NAME } ?: ours.firstOrNull()
    }

    /** Through [ProjectJdkTable.updateJdk], which tells the modules of the open projects the new name; a change of the SDK alone would leave them without one. */
    private fun rename(table: ProjectJdkTable, sdk: Sdk) {
        val renamed = sdk.clone() as Sdk
        renamed.sdkModificator.apply { name = SdkConfigurationUtil.createUniqueSdkName(NAME, table.allJdks.asList()) }.commitChanges()
        table.updateJdk(sdk, renamed)
    }

    /**
     * The gokotlin SDK, created and added to the table when there is none, so there is exactly one across runs and projects.
     * Must run inside a write action (`ProjectJdkTable.addJdk`); [GoktModuleSdk.apply] calls it in the write action of its commit.
     */
    fun getOrCreate(project: Project): Sdk {
        ApplicationManager.getApplication().assertWriteAccessAllowed()
        find(project)?.let { sdk ->
            // P-850: the SDK of an earlier plugin is renamed, never doubled; a name the user gave stays
            if (sdk.name == OLD_NAME) rename(table(project), sdk)
            // after a plugin update (runs only when a module needs the SDK, i.e. after a sync: no write of its own)
            if (sdk.versionString != version()) sdk.sdkModificator.apply { versionString = version() }.commitChanges()
            return sdk
        }
        val table = table(project)
        val type = GoktSdkType.getInstance()
        // another SDK (a JDK the user named "gokt") keeps its name; ours becomes "gokt (1)"
        val name = SdkConfigurationUtil.createUniqueSdkName(NAME, table.allJdks.asList())
        val sdk = table.createSdk(name, type)
        sdk.sdkModificator.apply { versionString = version() }.commitChanges()
        table.addJdk(sdk)
        return sdk
    }
}
