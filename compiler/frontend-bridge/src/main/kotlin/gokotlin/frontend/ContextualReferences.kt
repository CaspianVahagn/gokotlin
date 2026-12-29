package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.util.getChildren

/** P-810: `::work` of a declaration with context parameters. Kotlin 2.5 refuses it and recommends a compiler option that `gokt` does not have; the way out is a lambda, which takes the context where it stands. */
internal object ContextualReferences {
    fun render(d: KtDiagnostic): String? {
        if (d.factory != FirErrors.CALLABLE_REFERENCE_TO_CONTEXTUAL_DECLARATION) return null
        val e = d as? KtDiagnosticWithParameters1<*> ?: return null
        val symbol = e.a as? FirCallableSymbol<*> ?: return null
        val name = symbol.name.asString()
        // `::work`, not `Runner::work` or `runner::work`; the error is at the name
        val source = e.element as? KtSourceElement
        val reference = source?.let { it.treeStructure.getParent(it.lighterASTNode) }
        val bare = reference?.getChildren(source.treeStructure)?.firstOrNull()?.tokenType == KtTokens.COLONCOLON
        val lambda = if (symbol is FirFunctionSymbol<*>) {
            val names = symbol.valueParameterSymbols.joinToString { it.name.asString() }
            if (names.isEmpty()) "{ $name() }" else "{ $names -> $name($names) }"
        } else "{ $name }"
        return "a reference to '$name' is not supported, because it has context parameters; write a lambda that ${if (symbol is FirFunctionSymbol<*>) "calls" else "reads"} it" + if (bare) ": $lambda" else ""
    }
}
