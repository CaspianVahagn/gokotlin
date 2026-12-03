package gokotlin.intellij

import com.intellij.icons.AllIcons
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.fileTypes.PlainTextFileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileFactory
import com.intellij.ui.components.JBCheckBox
import com.intellij.util.ui.FormBuilder
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.breakpoints.XBreakpoint
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XBreakpointType
import com.intellij.xdebugger.breakpoints.ui.XBreakpointCustomPropertiesPanel
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProviderBase
import javax.swing.Icon
import javax.swing.JComponent

/** The expression editors of conditions, log messages and the evaluate dialog: plain text, the expressions are Go syntax over the generated names (S8-11, ADR-0027). */
object GoktEditorsProvider : XDebuggerEditorsProviderBase() {
    override fun getFileType(): FileType = PlainTextFileType.INSTANCE
    override fun createExpressionCodeFragment(project: Project, text: String, context: PsiElement?, isPhysical: Boolean): PsiFile =
        PsiFileFactory.getInstance(project).createFileFromText("expression.txt", PlainTextFileType.INSTANCE, text)
}

class GoktExceptionProperties : XBreakpointProperties<GoktExceptionProperties.State>() {
    class State {
        /** a Kotlin class name (`IllegalStateException`); empty: any exception */
        var exceptionClass: String = ""
        var caught: Boolean = true
        var uncaught: Boolean = true
    }

    private var state = State()
    override fun getState(): State = state
    override fun loadState(state: State) { this.state = state }

    var exceptionClass: String
        get() = state.exceptionClass
        set(v) { state.exceptionClass = v.trim() }
    var caught: Boolean
        get() = state.caught
        set(v) { state.caught = v }
    var uncaught: Boolean
        get() = state.uncaught
        set(v) { state.uncaught = v }
}

/**
 * "Kotlin exception thrown" (S8-11, ADR-0027, option (a)): all exceptions or one class (and its subclasses), caught and / or uncaught. Sent to Delve as a breakpoint on
 * `runtime.(*_panic).start` (every throw) or on `rt.Uncaught` ("uncaught only"), see [GoktExceptions]. Add it from View Breakpoints (Ctrl+Shift+F8) with "+" > gokotlin Exception.
 */
class GoktExceptionBreakpointType : XBreakpointType<XBreakpoint<GoktExceptionProperties>, GoktExceptionProperties>(ID, "gokotlin Exception Breakpoints") {
    override fun createProperties(): GoktExceptionProperties = GoktExceptionProperties()

    override fun getEnabledIcon(): Icon = AllIcons.Debugger.Db_exception_breakpoint
    override fun getDisabledIcon(): Icon = AllIcons.Debugger.Db_disabled_exception_breakpoint

    override fun getDisplayText(breakpoint: XBreakpoint<GoktExceptionProperties>): String {
        val p = breakpoint.properties
        val which = p.exceptionClass.ifEmpty { "any exception" }
        val kind = when { p.caught && p.uncaught -> "thrown"; p.uncaught -> "uncaught"; p.caught -> "caught" else -> "never" }
        return "$which $kind"
    }

    override fun getEditorsProvider(): XDebuggerEditorsProvider = GoktEditorsProvider

    override fun isAddBreakpointButtonVisible(): Boolean = true

    override fun addBreakpoint(project: Project, parentComponent: JComponent?): XBreakpoint<GoktExceptionProperties>? {
        val name = Messages.showInputDialog(project, "Kotlin exception class (empty: any exception), e.g. IllegalStateException:", "Add gokotlin Exception Breakpoint", null) ?: return null
        val props = GoktExceptionProperties().also { it.exceptionClass = name }
        return com.intellij.openapi.application.WriteAction.compute<XBreakpoint<GoktExceptionProperties>, RuntimeException> {
            XDebuggerManager.getInstance(project).breakpointManager.addBreakpoint(this, props)
        }
    }

    override fun createCustomPropertiesPanel(project: Project): XBreakpointCustomPropertiesPanel<XBreakpoint<GoktExceptionProperties>> = Panel()

    private class Panel : XBreakpointCustomPropertiesPanel<XBreakpoint<GoktExceptionProperties>>() {
        private val caught = JBCheckBox("Caught exception", true)
        private val uncaught = JBCheckBox("Uncaught exception", true)
        private val panel = FormBuilder.createFormBuilder().addComponent(caught).addComponent(uncaught).panel

        override fun getComponent(): JComponent = panel
        override fun loadFrom(breakpoint: XBreakpoint<GoktExceptionProperties>) { caught.isSelected = breakpoint.properties.caught; uncaught.isSelected = breakpoint.properties.uncaught }
        override fun saveTo(breakpoint: XBreakpoint<GoktExceptionProperties>) { breakpoint.properties.caught = caught.isSelected; breakpoint.properties.uncaught = uncaught.isSelected }
    }

    companion object { const val ID = "gokotlin-exception" }
}
