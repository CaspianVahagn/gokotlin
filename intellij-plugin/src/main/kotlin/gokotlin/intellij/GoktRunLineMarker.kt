package gokotlin.intellij

import com.intellij.execution.lineMarker.ExecutorAction
import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.icons.AllIcons
import com.intellij.openapi.components.service
import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtNamedFunction
import java.nio.file.Path

/**
 * Run / Debug gutter icons on the name of a top-level `fun main` in a gokotlin project (S8-09); none in a directory without Gradle inside a project ([GoktStandalone.isRunOff],
 * P-685). The run configuration of the context menu stays there: it is asked for, and without it the Kotlin plugin offers a JVM run that cannot work.
 */
class GoktRunLineMarker : RunLineMarkerContributor() {
    override fun getInfo(element: PsiElement): Info? {
        if (element.node?.elementType != KtTokens.IDENTIFIER) return null
        val function = element.parent as? KtNamedFunction ?: return null
        if (function.nameIdentifier != element || GoktRunConfigurationProducer.mainFunction(function) == null) return null
        val dir = GoktRunConfigurationProducer.projectDirOf(function) ?: return null
        if (element.project.service<GoktStandalone>().isRunOff(Path.of(dir))) return null
        return Info(AllIcons.RunConfigurations.TestState.Run, ExecutorAction.getActions(0)) { "Run / Debug gokotlin program" }
    }
}
