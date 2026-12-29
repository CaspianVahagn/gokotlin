package gokotlin.frontend

import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.TokenType
import org.jetbrains.kotlin.com.intellij.psi.tree.IFileElementType
import org.jetbrains.kotlin.com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.error1
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.render
import org.jetbrains.kotlin.toKtLightSourceElement
import org.jetbrains.kotlin.util.getChildren
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-801: context parameters have no Go form in gokotlin. Every `context(...)` that the user writes is reported once, at the word `context`, with the declaration or type to write
 * instead. Nothing else can bring a context into a program: a lambda, a call or a reference gets one only from a declaration or a function type with this list.
 *
 * The lists are found in the syntax tree of the file, not in the FIR: there a function type is resolved to a class type and its parts are spread over bounds, type arguments, casts and
 * aliases, a constructor property has its type twice, and a list that was missed would be Go that does not compile.
 *
 * Not a Kotlin checker: `@Suppress` turns off every error of a checker, and the program would go on to the backend.
 */
internal object ContextParameters {
    private typealias Tree = FlyweightCapableTreeStructure<LighterASTNode>

    fun check(files: List<FirFile>, settings: LanguageVersionSettings, into: BaseDiagnosticsCollector) {
        for (f in files) {
            val file = f.sourceFile ?: continue
            val tree = (f.source as? KtLightSourceElement)?.treeStructure ?: continue
            val context = Unsuppressed(file, settings)
            Reader(tree) { list, text -> with(context) { into.reportOn(list.toKtLightSourceElement(tree), GoktErrors.CONTEXT_PARAMETERS_NOT_SUPPORTED, text) } }.visit(tree.root, null)
        }
    }

    /**
     * The errors of Kotlin that a reported `context(...)` causes or that explain how to write a better one: no context argument at a call, a reference to such a function, a
     * parameter without a name. They only name declarations and types with a list, and each of those is reported.
     */
    fun consequences(all: List<KtDiagnostic>): Set<KtDiagnostic> =
        if (all.none { it.factory == GoktErrors.CONTEXT_PARAMETERS_NOT_SUPPORTED }) emptySet() else all.filterTo(Collections.newSetFromMap(IdentityHashMap())) { it.factory in ABOUT_CONTEXT }

    private val ABOUT_CONTEXT = setOf(
        FirErrors.NO_CONTEXT_ARGUMENT, FirErrors.AMBIGUOUS_CONTEXT_ARGUMENT, FirErrors.CALLABLE_REFERENCE_TO_CONTEXTUAL_DECLARATION, FirErrors.CONTEXTUAL_OVERLOAD_SHADOWED,
        FirErrors.CONTEXT_PARAMETER_WITHOUT_NAME, FirErrors.NAMED_CONTEXT_PARAMETER_IN_FUNCTION_TYPE, FirErrors.MULTIPLE_CONTEXT_LISTS, FirErrors.CONTEXT_PARAMETER_WITH_DEFAULT,
        FirErrors.CONTEXT_PARAMETERS_WITH_BACKING_FIELD, FirErrors.COROUTINE_CONTEXT_AS_CONTEXT_PARAMETER_IS_RESERVED, FirErrors.CONTEXT_PARAMETER_MUST_BE_NOINLINE,
        FirErrors.RECEIVER_SHADOWED_BY_CONTEXT_PARAMETER, FirErrors.AMBIGUOUS_CALL_WITH_IMPLICIT_CONTEXT_RECEIVER, FirErrors.UNSUPPORTED_CONTEXTUAL_DECLARATION_CALL,
    )

    private class Unsuppressed(override val containingFile: KtSourceFile, override val languageVersionSettings: LanguageVersionSettings) : DiagnosticContext {
        override fun isDiagnosticSuppressed(diagnostic: KtDiagnostic): Boolean = false
    }

    /** Gives each declaration or function type with a context to [report]: its (first) list and the message. */
    private class Reader(private val tree: Tree, private val report: (LighterASTNode, String) -> Unit) {
        fun visit(n: LighterASTNode, parent: LighterASTNode?) {
            if (n.tokenType == KtNodeTypes.CONTEXT_PARAMETER_LIST) return // the types in it are part of the message
            val kids = n.getChildren(tree)
            val list = if (n.tokenType == KtNodeTypes.FUNCTION_TYPE || n.tokenType == KtNodeTypes.MODIFIER_LIST) list(kids) else null
            if (list != null && n.tokenType == KtNodeTypes.FUNCTION_TYPE) return report(list, functionType(n))
            // modifiers without a declaration are a syntax error already
            if (list != null && parent != null && parent.tokenType !is IFileElementType && parent.tokenType !in NO_DECLARATION) report(list, declaration(parent))
            for (k in kids) visit(k, n)
        }

        /** The first list with an entry; an empty one is a syntax error already. */
        private fun list(kids: List<LighterASTNode>): LighterASTNode? = kids.firstOrNull { it.tokenType == KtNodeTypes.CONTEXT_PARAMETER_LIST && entries(it).isNotEmpty() }

        private fun functionType(n: LighterASTNode): String =
            "function types with context parameters are not supported; write the context as the first parameter, which a lambda names and a call passes: ${text(n)}"

        private fun declaration(d: LighterASTNode): String {
            val kids = d.getChildren(tree)
            val modifiers = kids.first { it.tokenType == KtNodeTypes.MODIFIER_LIST }.getChildren(tree)
            val context = modifiers.filter { it.tokenType == KtNodeTypes.CONTEXT_PARAMETER_LIST }.flatMap(::entries).mapIndexed { i, (name, type) -> (name ?: "p${i + 1}") to type }
            val names = context.map { "'${it.first}'" }.let { if (it.size < 2) it.joinToString() else it.dropLast(1).joinToString() + " and " + it.last() }
            val several = context.size > 1
            val parameters = context.joinToString { "${it.first}: ${it.second}" }
            val name = kids.firstOrNull { it.tokenType == KtTokens.IDENTIFIER }?.toString()
            /** `fun <T> List<T>.name`, as the user wrote it, with the name [n]. */
            fun head(n: String?): String {
                val dot = kids.indexOfFirst { it.tokenType == KtTokens.DOT }
                val receiver = if (dot < 0) null else kids.take(dot).lastOrNull { it.tokenType == KtNodeTypes.TYPE_REFERENCE }
                val generics = kids.firstOrNull { it.tokenType == KtNodeTypes.TYPE_PARAMETER_LIST }
                return "fun" + (generics?.let { " " + text(it) } ?: "") + (if (receiver != null || n != null) " " else "") + (receiver?.let { text(it) + "." } ?: "") + (n ?: "")
            }
            val what = "context parameters are not supported; "
            return what + when (d.tokenType) {
                KtNodeTypes.FUN -> {
                    val more = kids.firstOrNull { it.tokenType == KtNodeTypes.VALUE_PARAMETER_LIST }?.getChildren(tree).orEmpty().any { it.tokenType == KtNodeTypes.VALUE_PARAMETER }
                    val word = listOf(KtTokens.OPERATOR_KEYWORD, KtTokens.INFIX_KEYWORD).firstOrNull { w -> modifiers.any { it.tokenType == w } }
                    val form = head(name) + "($parameters${if (more) ", ..." else ""})"
                    if (word != null) "remove '${word.value}', make $names ${if (several) "ordinary parameters" else "an ordinary parameter"} and call '$name' by its name: $form"
                    else "make $names ${if (several) "ordinary parameters and pass them" else "an ordinary parameter and pass it"} at each call: $form"
                }
                KtNodeTypes.PROPERTY -> {
                    val getter = head(name) + "($parameters)"
                    if (kids.none { it.tokenType == KtTokens.VAR_KEYWORD }) "make '$name' a function that takes $names: $getter"
                    else "replace '$name' by two functions that take $names, $getter and ${head(name?.let { Name.identifier("set" + it.removeSurrounding("`").replaceFirstChar(Char::uppercaseChar)).render() })}($parameters, ...)"
                }
                KtNodeTypes.CLASS, KtNodeTypes.PRIMARY_CONSTRUCTOR, KtNodeTypes.SECONDARY_CONSTRUCTOR -> "make $names ${if (several) "ordinary parameters" else "an ordinary parameter"} of the constructor"
                else -> "pass $names to the functions that need ${if (several) "them as ordinary parameters" else "it as an ordinary parameter"}"
            }
        }

        /** The name (null: `_`, or none) and the type of each entry of a [list]. */
        private fun entries(list: LighterASTNode): List<Pair<String?, String>> =
            list.getChildren(tree).filter { it.tokenType == KtNodeTypes.VALUE_PARAMETER || it.tokenType == KtNodeTypes.CONTEXT_RECEIVER }.map { p ->
                val kids = p.getChildren(tree)
                kids.firstOrNull { it.tokenType == KtTokens.IDENTIFIER }?.toString()?.takeIf { it != "_" } to (kids.firstOrNull { it.tokenType == KtNodeTypes.TYPE_REFERENCE }?.let(::text) ?: "...")
            }

        /** The source of a type or type parameter list on one line, without comments; a function type with a context has it as its first parameters. */
        private fun text(n: LighterASTNode): String = StringBuilder().also { write(n, it) }.trim().replace(SPACES, " ").replace(INSIDE, "")

        private fun write(n: LighterASTNode, out: StringBuilder) {
            val kids = n.getChildren(tree)
            val context = if (n.tokenType == KtNodeTypes.FUNCTION_TYPE) list(kids) else null
            when {
                n.tokenType == TokenType.WHITE_SPACE || n.tokenType in KtTokens.COMMENTS -> out.append(' ')
                kids.isEmpty() -> out.append(n.toString())
                context == null -> kids.forEach { write(it, out) }
                else -> for (k in kids.dropWhile { it !== context }.drop(1)) {
                    if (k.tokenType != KtNodeTypes.VALUE_PARAMETER_LIST) { write(k, out); continue }
                    val own = k.getChildren(tree).filter { it.tokenType == KtNodeTypes.VALUE_PARAMETER }.map(::text)
                    out.append((entries(context).map { it.second } + own).joinToString(prefix = "(", postfix = ")"))
                }
            }
        }
    }

    private val NO_DECLARATION = setOf(KtNodeTypes.CLASS_BODY, KtNodeTypes.BLOCK)
    private val SPACES = Regex(" +")
    private val INSIDE = Regex("(?<=[<(]) | (?=[>),])")
}

/** P-801: the errors that gokotlin reports next to Kotlin's. */
internal object GoktErrors : KtDiagnosticsContainer() {
    val CONTEXT_PARAMETERS_NOT_SUPPORTED by error1<PsiElement, String>()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = Messages

    private object Messages : BaseDiagnosticRendererFactory() {
        override val MAP: KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("gokotlin errors") { map ->
            map.put(CONTEXT_PARAMETERS_NOT_SUPPORTED, "{0}", CommonRenderers.STRING)
        }
    }
}
