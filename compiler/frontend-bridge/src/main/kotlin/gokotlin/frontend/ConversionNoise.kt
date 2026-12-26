package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithSource
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid

/**
 * P-610: `"abcd".chunked(2) { it.toString() }`. In Kotlin the transform of [String.chunked] and [String.windowed] gets a `CharSequence` and `toString()` is needed;
 * gokotlin's gets a `String`, so the frontend calls the conversion redundant. A warning that the same source on the JVM would be wrong without is dropped.
 */
internal object ConversionNoise {
    private const val FACTORY = "REDUNDANT_CALL_OF_CONVERSION_METHOD"

    /** The functions of `kotlin.text` whose transform gets a `CharSequence` in Kotlin. */
    private val TRANSFORMING = setOf("chunked", "chunkedSequence", "windowed", "windowedSequence")

    /**
     * The warnings of [diagnostics] (by file) about a `toString()` of the parameter of such a transform in [files]. Run before fir2ir, which drops the bodies of the
     * FIR tree.
     */
    fun find(files: List<FirFile>, diagnostics: Map<KtSourceFile?, List<KtDiagnostic>>): Set<KtDiagnostic> {
        val found = HashSet<KtDiagnostic>() // lookups only
        for ((source, all) in diagnostics) {
            val candidates = all.filter { it.factoryName == FACTORY }
            if (candidates.isEmpty()) continue
            val file = files.firstOrNull { it.sourceFile?.path == source?.path } ?: continue
            val ranges = runCatching { Walker().also { file.accept(it) }.ranges }.getOrNull() ?: continue
            candidates.filterTo(found) { d -> (d as? KtDiagnosticWithSource)?.element?.let { it.startOffset to it.endOffset } in ranges }
        }
        return found
    }

    private class Walker : FirVisitorVoid() {
        val ranges = HashSet<Pair<Int, Int>>() // lookups only
        private val parameters = HashSet<FirBasedSymbol<*>>() // lookups only

        override fun visitElement(element: FirElement) {
            if (element is FirFunctionCall) call(element)
            element.acceptChildren(this)
        }

        private fun call(c: FirFunctionCall) {
            val symbol = (c.calleeReference as? FirResolvedNamedReference)?.resolvedSymbol as? FirNamedFunctionSymbol ?: return
            val id = symbol.callableId
            if (id.packageName.asString() == "kotlin.text" && id.callableName.asString() in TRANSFORMING) {
                val lambda = c.arguments.lastOrNull() as? FirAnonymousFunctionExpression ?: return
                lambda.anonymousFunction.valueParameters.forEach { parameters += it.symbol }
                return
            }
            if (id.callableName.asString() != "toString") return
            val receiver = (c.explicitReceiver as? FirQualifiedAccessExpression)?.calleeReference as? FirResolvedNamedReference ?: return
            if (receiver.resolvedSymbol !in parameters) return
            for (source in listOfNotNull(c.source, c.calleeReference.source)) ranges += source.startOffset to source.endOffset
        }
    }
}
