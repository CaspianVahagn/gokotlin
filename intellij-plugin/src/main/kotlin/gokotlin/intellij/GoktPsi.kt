package gokotlin.intellij

import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNamedFunction

/** What the Kotlin PSI says about a source line (S8-11): which breakpoint variants it offers, where `this` and inlined code are. */
class LineShape(
    /** the line has code in front of a lambda that begins on it: a "line" and a "lambda" breakpoint differ */
    val lambdaAfterCode: Boolean,
    /** a function declared on the line (a method breakpoint target) */
    val declaredFunction: String?,
    /** the class that declares [declaredFunction], null for a top-level function */
    val declaredIn: String?,
    /** the class around the line, for `this` in a condition */
    val enclosingClass: String?,
    /** the line is inside the body of an `inline fun`: no Go code of its own (docs/debugging.md "Inlined code") */
    val insideInlineFunction: Boolean,
)

object GoktPsi {
    /** [line] is 0-based. */
    fun shape(project: Project, document: Document, line: Int): LineShape {
        val none = LineShape(false, null, null, null, false)
        if (line < 0 || line >= document.lineCount) return none
        val psi = PsiDocumentManager.getInstance(project).getPsiFile(document) as? KtFile ?: return none
        val start = document.getLineStartOffset(line)
        val end = document.getLineEndOffset(line)
        val first = (start until end).firstOrNull { !document.charsSequence[it].isWhitespace() } ?: return none
        val element = psi.findElementAt(first) ?: return none

        val lambda = (start until end).mapNotNull { psi.findElementAt(it) }.mapNotNull { PsiTreeUtil.getParentOfType(it, KtLambdaExpression::class.java, false) }
            .firstOrNull { document.getLineNumber(it.textRange.startOffset) == line }
        val lambdaAfterCode = lambda != null && lambda.textRange.startOffset > first && document.charsSequence.subSequence(first, lambda.textRange.startOffset).any { it.isLetterOrDigit() }

        val function = PsiTreeUtil.getParentOfType(element, KtNamedFunction::class.java, false)?.takeIf { it.nameIdentifier != null && document.getLineNumber(it.nameIdentifier!!.textRange.startOffset) == line }
        val enclosing = PsiTreeUtil.getParentOfType(element, KtClassOrObject::class.java, false)
        val outer = PsiTreeUtil.getParentOfType(element, KtNamedFunction::class.java, false)
        return LineShape(
            lambdaAfterCode = lambdaAfterCode,
            declaredFunction = function?.name,
            declaredIn = function?.let { PsiTreeUtil.getParentOfType(it, KtClassOrObject::class.java, true)?.name },
            enclosingClass = enclosing?.name,
            insideInlineFunction = generateSequence(outer) { PsiTreeUtil.getParentOfType(it, KtNamedFunction::class.java, true) }
                .any { it.hasModifier(KtTokens.INLINE_KEYWORD) && line > document.getLineNumber(it.textRange.startOffset) },
        )
    }

    /** Is the line inside an `init { }` block or a member property initialiser: the part of a constructor that is the user's code (the step filter keeps it)? [line] is 0-based. */
    fun isInitCode(project: Project, document: Document, line: Int): Boolean {
        if (line < 0 || line >= document.lineCount) return false
        val psi = PsiDocumentManager.getInstance(project).getPsiFile(document) as? KtFile ?: return false
        val first = (document.getLineStartOffset(line) until document.getLineEndOffset(line)).firstOrNull { !document.charsSequence[it].isWhitespace() } ?: return false
        val element = psi.findElementAt(first) ?: return false
        if (PsiTreeUtil.getParentOfType(element, org.jetbrains.kotlin.psi.KtClassInitializer::class.java, false) != null) return true
        val property = PsiTreeUtil.getParentOfType(element, org.jetbrains.kotlin.psi.KtProperty::class.java, false)
        return property != null && property.parent is org.jetbrains.kotlin.psi.KtClassBody && (property.initializer != null || property.delegate != null)
    }

    /** The class [owner] and every class below it, from the declared super types of [declarations] (class name to the names of its super types): the receivers of a method breakpoint on an open member. */
    fun withSubclasses(owner: String, declarations: Map<String, List<String>>): List<String> {
        val result = linkedSetOf(owner)
        var grew = true
        while (grew) {
            grew = false
            for ((name, supers) in declarations.toSortedMap()) if (name !in result && supers.any { it in result }) { result += name; grew = true }
        }
        return result.toList()
    }

    /** The classes of the Kotlin file [psi] with the simple names of their super types. */
    fun declaredSupers(psi: KtFile): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        PsiTreeUtil.findChildrenOfType(psi, KtClassOrObject::class.java).forEach { c ->
            c.name?.let { out[it] = c.superTypeListEntries.mapNotNull { e -> e.typeReference?.text?.substringBefore('<')?.substringAfterLast('.')?.trim() } }
        }
        return out
    }
}
