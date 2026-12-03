package gokotlin.intellij

import com.intellij.icons.AllIcons
import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiWhiteSpace
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.breakpoints.XLineBreakpointType
import com.intellij.xdebugger.breakpoints.ui.XBreakpointCustomPropertiesPanel
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import javax.swing.Icon
import javax.swing.JComponent

/** Which Go code a `.kt` line breakpoint stops in (S8-11, ADR-0027). */
enum class BreakpointScope {
    /** wherever the line has code */
    ANY,
    /** the statement of the line, not the body of a lambda that begins on it */
    LINE,
    /** the body of a lambda that begins on the line (a Go func literal with its own `//line`) */
    LAMBDA,
    /** the entry of a Kotlin function: Delve's function breakpoint on its Go names */
    METHOD,
}

/** The persistent state of a gokotlin line breakpoint: the scope, a hit count and, for a method breakpoint, the function and the classes it may be a member of. */
class GoktBreakpointProperties : XBreakpointProperties<GoktBreakpointProperties.State>() {
    class State {
        var scope: String = BreakpointScope.ANY.name
        /** `3` (the third hit), `>= 3`, `% 2`: Delve's hit conditions */
        var hitCount: String = ""
        var function: String = ""
        /** the class that declares the function and its subclasses, comma separated; empty for a top-level function */
        var classes: String = ""
    }

    private var state = State()
    override fun getState(): State = state
    override fun loadState(state: State) { this.state = state }

    var scope: BreakpointScope
        get() = runCatching { BreakpointScope.valueOf(state.scope) }.getOrDefault(BreakpointScope.ANY)
        set(v) { state.scope = v.name }
    var hitCount: String
        get() = state.hitCount
        set(v) { state.hitCount = v.trim() }
    var function: String
        get() = state.function
        set(v) { state.function = v }
    var classes: List<String>
        get() = state.classes.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(v) { state.classes = v.joinToString(",") }

    companion object {
        fun of(scope: BreakpointScope, function: String = "", classes: List<String> = emptyList()) = GoktBreakpointProperties().also { it.scope = scope; it.function = function; it.classes = classes }
    }
}

/**
 * The line breakpoint of `.kt` files in gokotlin modules (S8-09, ADR-0012; S8-11, ADR-0027). The Go plugin's own type accepts only Go files (ADR-0011), and the Kotlin plugin's JVM line
 * breakpoint must not win in these files: this type has a higher [getPriority], which the platform uses to choose when several types can put a breakpoint on a line.
 *
 * S8-11: a line with code before a lambda offers "line" and "lambda" (Kotlin/JVM does the same), a `fun` line offers a method breakpoint; conditions (Go syntax) and log
 * expressions are the platform's fields, the hit count is ours.
 */
class GoktLineBreakpointType : XLineBreakpointType<GoktBreakpointProperties>(ID, "gokotlin Line Breakpoints") {
    override fun createBreakpointProperties(file: VirtualFile, line: Int): GoktBreakpointProperties = GoktBreakpointProperties()

    override fun getPriority(): Int = 1000

    /** The condition and log fields of the breakpoint dialog need an editor: plain text, the expression is Go syntax (ADR-0027). */
    override fun getEditorsProvider(): XDebuggerEditorsProvider = GoktEditorsProvider

    /** [line] is 0-based. */
    override fun canPutAt(file: VirtualFile, line: Int, project: Project): Boolean {
        if (!GoktModules.isGoktFile(project, file)) return false
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
        return holdsCode(project, document, line)
    }

    override fun getDisplayText(breakpoint: XLineBreakpoint<GoktBreakpointProperties>): String {
        val p = breakpoint.properties
        val where = "${breakpoint.shortFilePath}:${breakpoint.line + 1}"
        return when (p?.scope) {
            BreakpointScope.METHOD -> "Method ${p.function}"
            BreakpointScope.LAMBDA -> "Lambda at $where"
            BreakpointScope.LINE -> "Line at $where"
            else -> "Line $where"
        }
    }

    /** The variants of a line (S8-11): line / lambda when a lambda begins after code, a method breakpoint on a `fun` line. */
    override fun computeVariants(project: Project, position: XSourcePosition): List<XLineBreakpointVariant> {
        val document = FileDocumentManager.getInstance().getDocument(position.file) ?: return emptyList()
        val shape = GoktPsi.shape(project, document, position.line)
        val variants = ArrayList<XLineBreakpointVariant>()
        val range = TextRange(document.getLineStartOffset(position.line), document.getLineEndOffset(position.line))
        if (shape.lambdaAfterCode) {
            variants += Variant("Line", AllIcons.Debugger.Db_set_breakpoint, range, GoktBreakpointProperties.of(BreakpointScope.LINE))
            variants += Variant("Lambda", AllIcons.Debugger.Db_set_breakpoint, range, GoktBreakpointProperties.of(BreakpointScope.LAMBDA))
        }
        if (shape.declaredFunction != null) {
            val classes = shape.declaredIn?.let { owner -> GoktPsi.withSubclasses(owner, declaredSupersOfProject(project, position.file)) } ?: emptyList()
            variants += Variant("Line", AllIcons.Debugger.Db_set_breakpoint, range, GoktBreakpointProperties.of(BreakpointScope.ANY))
            variants += Variant("Method ${shape.declaredFunction}", AllIcons.Debugger.Db_method_breakpoint, range, GoktBreakpointProperties.of(BreakpointScope.METHOD, shape.declaredFunction, classes))
        }
        return variants
    }

    override fun variantAndBreakpointMatch(breakpoint: XLineBreakpoint<GoktBreakpointProperties>, variant: XLineBreakpointVariant): Boolean {
        val wanted = (variant as? Variant)?.props ?: return super.variantAndBreakpointMatch(breakpoint, variant)
        val have = breakpoint.properties ?: return false
        return have.scope == wanted.scope && have.function == wanted.function
    }

    private fun declaredSupersOfProject(project: Project, file: VirtualFile): Map<String, List<String>> {
        val dir = GoktModules.projectDir(file) ?: return emptyMap()
        val result = LinkedHashMap<String, List<String>>()
        val sources = dir.findFileByRelativePath(GoktModules.SOURCE_ROOT) ?: return result
        com.intellij.openapi.vfs.VfsUtilCore.iterateChildrenRecursively(sources, null) { f ->
            if (f.extension == "kt") (PsiDocumentManager.getInstance(project).let { com.intellij.psi.PsiManager.getInstance(project).findFile(f) } as? org.jetbrains.kotlin.psi.KtFile)?.let { result.putAll(GoktPsi.declaredSupers(it)) }
            true
        }
        return result
    }

    private inner class Variant(private val text: String, private val icon: Icon, private val range: TextRange, val props: GoktBreakpointProperties) : XLineBreakpointVariant() {
        override fun getText(): String = text
        override fun getIcon(): Icon = icon
        override fun getHighlightRange(): TextRange = range
        override fun createProperties(): GoktBreakpointProperties = props
    }

    override fun createCustomPropertiesPanel(project: Project): XBreakpointCustomPropertiesPanel<XLineBreakpoint<GoktBreakpointProperties>> = HitCountPanel()

    /** "Hit count": `3` stops on the third hit, `>= 3` from the third on, `% 2` on every second (Delve's hit conditions). */
    private class HitCountPanel : XBreakpointCustomPropertiesPanel<XLineBreakpoint<GoktBreakpointProperties>>() {
        private val field = JBTextField(8)
        private val panel = FormBuilder.createFormBuilder().addLabeledComponent(JBLabel("Hit count:"), field).addComponent(JBLabel("<html>3 = the 3rd hit, &gt;= 3 = from the 3rd on, % 2 = every 2nd</html>")).panel

        override fun getComponent(): JComponent = panel
        override fun loadFrom(breakpoint: XLineBreakpoint<GoktBreakpointProperties>) { field.text = breakpoint.properties?.hitCount.orEmpty() }
        override fun saveTo(breakpoint: XLineBreakpoint<GoktBreakpointProperties>) { breakpoint.properties?.hitCount = field.text }
    }

    companion object {
        const val ID = "gokotlin-line"

        /**
         * A line accepts a breakpoint unless it is blank, `package` / `import` or a lone closing brace. A comment line does too (S8-11): the breakpoint is created and
         * marked invalid with the reason, or reported at the next line with code ("could not find statement", ADR-0027), as the ticket asks.
         */
        fun holdsCode(project: Project, document: Document, line: Int): Boolean {
            if (line < 0 || line >= document.lineCount) return false
            val start = document.getLineStartOffset(line)
            val end = document.getLineEndOffset(line)
            val text = document.charsSequence.subSequence(start, end).toString().trim()
            if (text.isEmpty() || text == "}" || text.startsWith("package ") || text.startsWith("import ")) return false
            val psi = PsiDocumentManager.getInstance(project).getPsiFile(document) ?: return true
            val first = (start until end).firstOrNull { !document.charsSequence[it].isWhitespace() } ?: return false
            val element = psi.findElementAt(first) ?: return false
            return element !is PsiWhiteSpace
        }
    }
}
