package gokotlin.intellij

import com.intellij.openapi.editor.Document
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiWhiteSpace
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpointType

/**
 * The line breakpoint of `.kt` files in gokotlin modules (S8-09, ADR-0012). The Go plugin's own type accepts only Go files (ADR-0011), and the Kotlin plugin's JVM line
 * breakpoint must not win in these files: this type has a higher [getPriority], which the platform uses to choose when several types can put a breakpoint on a line.
 * Conditions, log points and the other kinds are S8-11.
 */
class GoktLineBreakpointType : XLineBreakpointType<XBreakpointProperties<*>>(ID, "gokotlin Line Breakpoints") {
    override fun createBreakpointProperties(file: VirtualFile, line: Int): XBreakpointProperties<*>? = null

    override fun getPriority(): Int = 1000

    /** [line] is 0-based. */
    override fun canPutAt(file: VirtualFile, line: Int, project: Project): Boolean {
        if (!GoktModules.isGoktFile(project, file)) return false
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
        return holdsCode(project, document, line)
    }

    companion object {
        const val ID = "gokotlin-line"

        /** A line can hold code if its first token is not a comment, `package` / `import` or a lone closing brace. */
        fun holdsCode(project: Project, document: Document, line: Int): Boolean {
            if (line < 0 || line >= document.lineCount) return false
            val start = document.getLineStartOffset(line)
            val end = document.getLineEndOffset(line)
            val text = document.charsSequence.subSequence(start, end).toString().trim()
            if (text.isEmpty() || text == "}" || text.startsWith("package ") || text.startsWith("import ")) return false
            val psi = PsiDocumentManager.getInstance(project).getPsiFile(document) ?: return true
            val first = (start until end).firstOrNull { !document.charsSequence[it].isWhitespace() } ?: return false
            val element = psi.findElementAt(first) ?: return false
            return element !is PsiComment && element !is PsiWhiteSpace
        }
    }
}
