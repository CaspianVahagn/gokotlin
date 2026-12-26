package gokotlin.frontend

import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.util.getChildren

/**
 * P-643 (GG-015): the Go declarations that the binding stubs leave out, with the reason, so that an unresolved name can say it. The stub generator
 * (`launcher/src/main/kotlin/StubGen.kt`) writes a comment in the place of such a declaration, `// omitted: func Rename: pointer to an interface`, at the top level or in the body
 * of the class whose method or field it is. The comments are tokens of the syntax tree of the stub. They are read only for an unresolved name.
 */
internal object GoOmissions {
    private class Omitted(val kind: String, val goName: String, val reason: String)

    private const val MARK = "// omitted: "
    private val KINDS = setOf("func", "method", "field", "type", "var", "const")

    /** The hint for the unresolved [name] of the Kotlin package [pkg] of a Go package, or null when its stub leaves out nothing of that name. */
    fun inPackage(session: FirSession, pkg: FqName, name: String): String? {
        if (pkg.pathSegments().firstOrNull()?.asString() != "go") return null
        return hint(name, session.firProvider.getFirFilesByPackage(pkg).flatMap { f -> read(f.source) { _, root -> root } })
    }

    /** The hint for the unresolved member [name] of the class [cls] of a stub. */
    fun inClass(cls: FirRegularClass, name: String): String? =
        hint(name, read(cls.source) { tree, node -> node.getChildren(tree).firstOrNull { it.tokenType == KtNodeTypes.CLASS_BODY } })

    /** The Kotlin name differs from the Go name in the case of its first letters; a function that can fail has the twin `<name>Result` as well. */
    private fun hint(name: String, omitted: List<Omitted>): String? {
        val o = omitted.firstOrNull { it.goName.equals(name, ignoreCase = true) } ?: omitted.firstOrNull { (it.goName + "Result").equals(name, ignoreCase = true) } ?: return null
        return "the binding leaves out the Go ${o.kind} ${o.goName}: ${o.reason}"
    }

    private fun read(source: KtSourceElement?, from: (FlyweightCapableTreeStructure<LighterASTNode>, LighterASTNode) -> LighterASTNode?): List<Omitted> {
        val s = source as? KtLightSourceElement ?: return emptyList()
        val out = ArrayList<Omitted>()
        fun visit(n: LighterASTNode) {
            for (k in n.getChildren(s.treeStructure)) {
                if (k.tokenType == KtTokens.EOL_COMMENT) omitted(k.toString())?.let { out += it }
                else if (k.tokenType != KtNodeTypes.CLASS_BODY) visit(k) // the parser puts a comment in front of a declaration into its node
            }
        }
        from(s.treeStructure, s.lighterASTNode)?.let(::visit)
        return out
    }

    /** `// omitted: <kind> <Go name>: <reason>`; the note about the methods of a type (`methods of H (MarshalXML)`) is no declaration. */
    private fun omitted(comment: String): Omitted? {
        val text = comment.removePrefix(MARK).takeIf { it != comment } ?: return null
        val kind = text.substringBefore(' ')
        if (kind !in KINDS) return null
        val goName = text.removePrefix(kind).trimStart().substringBefore(':')
        return Omitted(kind, goName, text.substringAfter(": "))
    }
}
