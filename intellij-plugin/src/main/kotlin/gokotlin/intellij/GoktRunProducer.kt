package gokotlin.intellij

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.ConfigurationFromContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.psi.KtNamedFunction

/** `fun main` of a gokotlin project -> a "gokotlin" run configuration for the project directory (S8-09). */
class GoktRunConfigurationProducer : LazyRunConfigurationProducer<GoktRunConfiguration>() {
    override fun getConfigurationFactory(): ConfigurationFactory = GoktConfigurationType.getInstance().factory

    override fun setupConfigurationFromContext(configuration: GoktRunConfiguration, context: ConfigurationContext, sourceElement: Ref<PsiElement>): Boolean {
        val main = mainFunction(context.psiLocation) ?: return false
        val dir = projectDirOf(main) ?: return false
        configuration.projectDir = dir
        configuration.name = "gokt " + dir.substringAfterLast('/')
        // the name identifier, as the Kotlin plugin's producers use: the platform ranks a configuration whose source element lies inside another's first,
        // before isPreferredConfiguration is asked, so the whole KtNamedFunction lost against Kotlin's MainKt.main()
        sourceElement.set(main.nameIdentifier ?: main)
        return true
    }

    override fun isConfigurationFromContext(configuration: GoktRunConfiguration, context: ConfigurationContext): Boolean {
        val main = mainFunction(context.psiLocation) ?: return false
        return projectDirOf(main) == configuration.projectDir
    }

    /**
     * In a gokotlin project the Kotlin plugin's producers (Gradle `MainKt.main()`, JVM application) also match `fun main`; the gutter runs the preferred one.
     * Ours wins and discards them: the JVM program cannot run (`ClassNotFoundException: MainKt`, the `:ide-*` modules are analysis-only, ADR-0010).
     */
    override fun isPreferredConfiguration(self: ConfigurationFromContext, other: ConfigurationFromContext): Boolean = other.configuration !is GoktRunConfiguration

    override fun shouldReplace(self: ConfigurationFromContext, other: ConfigurationFromContext): Boolean = other.configuration !is GoktRunConfiguration

    companion object {
        /** The top-level `fun main` that [element] is in (or is), else null. */
        fun mainFunction(element: PsiElement?): KtNamedFunction? =
            PsiTreeUtil.getParentOfType(element, KtNamedFunction::class.java, false)?.takeIf { it.isTopLevel && it.name == "main" }

        fun projectDirOf(function: KtNamedFunction): String? =
            function.containingFile.virtualFile?.let { GoktModules.projectDir(it)?.path }
    }
}
