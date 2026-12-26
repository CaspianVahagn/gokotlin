package gokotlin.frontend

import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.psi.TokenType
import org.jetbrains.kotlin.com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.util.getChildren

/**
 * P-547: a comment inside a function body. [text]: its lines without the delimiters. [target]: the lines (from 1) of the statement or `when` branch it belongs to, the one behind it or,
 * for a comment at the end of a line, the one before it. [owner]: the lines of the outermost function it stands in; of the class for an `init` block or a property.
 */
class BodyComment(val text: List<String>, val target: IntRange, val owner: IntRange)

/**
 * P-547 (PH-020): the comments of the function bodies of a file, from its syntax tree (the IR has none). A comment counts when it stands between the statements of a block or the branches
 * of a `when`; one inside an expression (between arguments, before a `.map { }` of a chain) or behind the last statement of its block has no statement of its own and is left out.
 */
internal object BodyComments {
    private val COMMENTS = setOf(KtTokens.EOL_COMMENT, KtTokens.BLOCK_COMMENT)
    private val OWNERS = setOf(KtNodeTypes.FUN, KtNodeTypes.PROPERTY_ACCESSOR, KtNodeTypes.SECONDARY_CONSTRUCTOR)
    private val LOCAL_DECLARATIONS = setOf(KtNodeTypes.PROPERTY, KtNodeTypes.DESTRUCTURING_DECLARATION, KtNodeTypes.FUN, KtNodeTypes.CLASS)

    /** By file path, in source order. Never fails the build: whatever goes wrong leaves the comments out. */
    fun read(files: List<FirFile>): Map<String, List<BodyComment>> = try {
        val out = HashMap<String, List<BodyComment>>()
        for (f in files) {
            val path = f.sourceFile?.path ?: continue
            val source = f.source as? KtLightSourceElement ?: continue
            Reader(source.treeStructure).read(source.treeStructure.root).takeIf { it.isNotEmpty() }?.let { out[path] = it }
        }
        out
    } catch (e: Exception) { emptyMap() } catch (e: LinkageError) { emptyMap() }

    private class Reader(private val tree: FlyweightCapableTreeStructure<LighterASTNode>) {
        private val out = ArrayList<BodyComment>()
        private val breaks = tree.toString(tree.root).let { s -> s.indices.filter { s[it] == '\n' } }

        private fun line(offset: Int): Int = breaks.binarySearch(offset).let { if (it >= 0) it else -it - 1 } + 1
        private fun lastLine(n: LighterASTNode): Int = line(maxOf(n.startOffset, n.endOffset - 1))
        private fun lines(n: LighterASTNode): IntRange = line(n.startOffset)..lastLine(n)

        /** The lines of a statement without the comments in front that the parser puts into the node of a declaration. */
        private fun extent(n: LighterASTNode): IntRange = line((n.getChildren(tree).firstOrNull(::real) ?: n).startOffset)..lastLine(n)
        private fun real(k: LighterASTNode) = k.tokenType != TokenType.WHITE_SPACE && k.tokenType !in COMMENTS && k.tokenType != KtTokens.SEMICOLON

        fun read(root: LighterASTNode): List<BodyComment> { visit(root, null, null, null); return out }

        private fun visit(n: LighterASTNode, parent: LighterASTNode?, owner: IntRange?, cls: IntRange?) {
            val kids = n.getChildren(tree)
            if (kids.isEmpty()) return
            val own = owner ?: when (n.tokenType) {
                in OWNERS -> lines(n)
                KtNodeTypes.CLASS_INITIALIZER, KtNodeTypes.PROPERTY -> cls ?: lines(n)
                else -> null
            }
            val inClass = if (n.tokenType == KtNodeTypes.CLASS || n.tokenType == KtNodeTypes.OBJECT_DECLARATION) lines(n) else cls
            for ((i, k) in kids.withIndex()) {
                if (k.tokenType !in COMMENTS) visit(k, n, own, inClass)
                else if (own != null) target(n, parent, kids, i)?.let { t -> text(k).takeIf { it.isNotEmpty() }?.let { out += BodyComment(it, t, own) } }
            }
        }

        private fun target(n: LighterASTNode, parent: LighterASTNode?, kids: List<LighterASTNode>, i: Int): IntRange? {
            val before = (i - 1 downTo 0).map { kids[it] }.firstOrNull(::real)
            val after = (i + 1 until kids.size).map { kids[it] }.firstOrNull(::real)
            val trails = before != null && lastLine(before) == line(kids[i].startOffset)
            return when {
                n.tokenType == KtNodeTypes.BLOCK || n.tokenType == KtNodeTypes.WHEN -> {
                    fun statement(k: LighterASTNode?) = k?.takeIf { if (n.tokenType == KtNodeTypes.WHEN) it.tokenType == KtNodeTypes.WHEN_ENTRY else it.tokenType != KtTokens.LBRACE && it.tokenType != KtTokens.RBRACE }
                    (if (trails) statement(before) else null)?.let(::extent) ?: statement(after)?.let(::extent)
                }
                // the parser puts the comments around a local declaration into its node
                n.tokenType in LOCAL_DECLARATIONS && parent?.tokenType == KtNodeTypes.BLOCK -> when {
                    before == null && after != null || after == null && trails -> extent(n)
                    else -> null
                }
                else -> null
            }
        }

        private fun text(k: LighterASTNode): List<String> {
            val s = tree.toString(k).toString()
            return if (k.tokenType == KtTokens.EOL_COMMENT) listOf(s.removePrefix("//").removePrefix(" ").trimEnd()).filter { it.isNotEmpty() }
            else if (s == "/**/") emptyList()
            else SourceFormsCollector.kdocLines("/**" + s.removePrefix("/*").removePrefix("*"))
        }
    }
}
