package gokotlin.frontend

import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithSource
import org.jetbrains.kotlin.diagnostics.Severity as KSeverity
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirCatch
import org.jetbrains.kotlin.fir.expressions.FirComponentCall
import org.jetbrains.kotlin.fir.expressions.FirDoWhileLoop
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.FirWrappedExpression
import org.jetbrains.kotlin.fir.references.FirErrorNamedReference
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.references.isError
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.types.ConeErrorType
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-187 / P-193 (GK-030): `val (ctx, cancel) = background().withCancel()` with an unresolved `withCancel` (or `for ((i, s) in xs.nosuch())`) makes the frontend
 * report, next to the `Unresolved reference 'withCancel'`, one `COMPONENT_FUNCTION_MISSING` per variable (the failed call's type has no `componentN()`) and an
 * `UNRESOLVED_REFERENCE` at each call `cancel()` of a variable of that error type. They are consequences of the first error and dropped; the first error stays
 * (the driver adds its import hint).
 *
 * The decision is made on the FIR tree of the file, the way `FirDestructuringDeclarationChecker` finds what it reports:
 * - a destructured variable is a local property whose source is a `DESTRUCTURING_DECLARATION_ENTRY` and whose initializer is a [FirComponentCall] that failed;
 *   the component call's receiver is the `<destruct>` property, whose initializer is the destructured expression, or for a `for` loop `<iterator>.next()`, where
 *   the destructured expression is the loop's iterable, the receiver of the `<iterator>` property's `iterator()` call (an `iterator()` of the stdlib may resolve on
 *   the error type, so the variables are of a real type such as `Char` that has no `componentN()`);
 * - that expression *failed* when its type is an error type or its own call is unresolved (not when an argument failed: `take(nosuch())` of type `Int` has a real
 *   `componentN` error);
 * - the `COMPONENT_FUNCTION_MISSING` errors are matched by the source range the checker reports them at (the initializer; for a `for` loop the `next()` call, whose
 *   source is the `in` expression), the unresolved uses by the source range of their reference;
 * - a use is an unresolved call or access whose explicit receiver is a plain read of a failed destructured variable, or without receiver whose name is,
 *   at that place, the innermost local declaration of a failed destructured variable (the `componentN()` of a failed expression may resolve, e.g. `List<T>.component1()`,
 *   so it need not be an error). The scopes are those of the tree: blocks in statement order (a local is visible after its declaration, a nested block's `val` of the same
 *   name shadows), function and lambda parameters, `catch` parameters, `when` subjects, the members of an enclosing class or object (conservative: they shadow).
 *
 * Fail-safe: a destructuring is only dropped when an error inside its expression's source range is reported that it does not drop itself (the root), so the build
 * always keeps an error that explains the dropped ones; a destructuring over a lambda parameter (`{ (a, b) -> }`), an unexpected tree or any exception drops nothing.
 */
@OptIn(DirectDeclarationsAccess::class)
internal object DestructuringCascade {
    /**
     * The diagnostics of [diagnostics] (all reported in [file]) that are consequences of a failed destructured expression; compared by identity.
     * P-801: also the unresolved uses of a reference in [references] (`val f = ::work; f()` and `::work.name`), the errors that [ContextParameters.consequences] drops.
     */
    fun consequences(file: FirFile, diagnostics: List<KtDiagnostic>, references: Collection<KtDiagnostic> = emptySet()): Set<KtDiagnostic> {
        val none = emptySet<KtDiagnostic>()
        if (diagnostics.none { it.factory == FirErrors.COMPONENT_FUNCTION_MISSING || it.factory == FirErrors.COMPONENT_FUNCTION_AMBIGUITY || it.factory == FirErrors.UNRESOLVED_REFERENCE }) return none
        val cascades = runCatching { Walker(references.mapNotNullTo(HashSet(), ::range)).also { file.accept(it) }.cascades }.getOrNull() ?: return none
        val result: MutableSet<KtDiagnostic> = Collections.newSetFromMap(IdentityHashMap())
        for (c in cascades) {
            val drops = diagnostics.filter { d -> c.drops(d) }
            if (drops.isEmpty()) continue
            // the root: an error in the destructured expression that this destructuring does not drop (another one may: it is then explained by its own root, and the
            // chain ends, because a destructuring only drops diagnostics at or after its own expression)
            val rooted = c.byReference || diagnostics.any { d ->
                val r = range(d)
                d.severity == KSeverity.ERROR && r != null && r.first >= c.rootStart && r.second <= c.rootEnd && drops.none { it === d }
            }
            if (rooted) result += drops
        }
        return result
    }

    private fun range(d: KtDiagnostic): Pair<Int, Int>? = (d as? KtDiagnosticWithSource)?.element?.let { it.startOffset to it.endOffset }

    /**
     * One destructuring whose destructured expression failed: [start], [end] is the source range of its `COMPONENT_FUNCTION_MISSING` errors, [rootStart], [rootEnd]
     * the range that holds the failed expression (and so its error); [uses] are the source ranges of the unresolved uses of its variables.
     */
    private class Cascade(val start: Int, val end: Int, val rootStart: Int, val rootEnd: Int) {
        val uses = ArrayList<Pair<Int, Int>>()

        /** P-801: the failed expression is a callable reference, whose own error is reported at the declaration it names. */
        var byReference = false

        fun drops(d: KtDiagnostic): Boolean {
            val r = range(d) ?: return false
            return when (d.factory) {
                // P-503: `componentN` of a list and of an array are both candidates on the error type, an ambiguity instead of a missing one
                FirErrors.COMPONENT_FUNCTION_MISSING, FirErrors.COMPONENT_FUNCTION_AMBIGUITY -> r.first == start && r.second == end
                FirErrors.UNRESOLVED_REFERENCE -> r in uses
                else -> false
            }
        }
    }

    /** Marks a name in a scope that is not a failed destructured variable (a parameter, a local function, a class member, any other local). */
    private val OTHER = Any()

    /** [references]: the source ranges of the errors of callable references. */
    private class Walker(private val references: Set<Pair<Int, Int>>) : FirVisitorVoid() {
        val cascades = ArrayList<Cascade>()

        /** Innermost last; a value is the symbol of a failed destructured variable's [Cascade] key, or [OTHER]. */
        private val scopes = ArrayList<HashMap<Name, Any>>().apply { add(HashMap()) }

        /** The local properties seen so far (the `<destruct>` and `<iterator>` temporaries are read through them). */
        private val locals = HashMap<FirBasedSymbol<*>, FirProperty>()

        /** The failed destructured variables, with their destructuring. */
        private val failed = HashMap<FirBasedSymbol<*>, Cascade>()

        /** The destructuring of each `<destruct>` property that has one (the variables of a declaration share it). */
        private val byDestruct = HashMap<FirBasedSymbol<*>, Cascade>()

        private fun declare(name: Name, value: Any) {
            scopes.last()[name] = value
        }

        private inline fun scoped(block: () -> Unit) {
            scopes.add(HashMap())
            try { block() } finally { scopes.removeAt(scopes.size - 1) }
        }

        private fun lookup(name: Name): Cascade? {
            for (i in scopes.indices.reversed()) {
                val v = scopes[i][name] ?: continue
                return (v as? FirBasedSymbol<*>)?.let { failed[it] }
            }
            return null
        }

        override fun visitElement(element: FirElement) {
            when (element) {
                is FirBlock -> scoped { for (s in element.statements) s.accept(this) }
                // the condition of `do { val x = ... } while (x ...)` sees the body's locals
                is FirDoWhileLoop -> scoped {
                    for (s in element.block.statements) s.accept(this)
                    element.condition.accept(this)
                }
                is FirProperty -> {
                    element.acceptChildren(this)
                    if (element.isLocal) {
                        locals[element.symbol] = element
                        val cascade = destructuringOf(element) ?: referenceOf(element.initializer)
                        if (cascade != null) failed[element.symbol] = cascade
                        declare(element.name, if (cascade != null) element.symbol else OTHER)
                    }
                }
                is FirFunction -> {
                    if (element is FirNamedFunction && element.isLocal) declare(element.name, OTHER)
                    scoped {
                        for (p in element.valueParameters) declare(p.name, OTHER)
                        element.acceptChildren(this)
                    }
                }
                is FirClass -> {
                    if (element is FirRegularClass && element.isLocal) declare(element.name, OTHER)
                    scoped {
                        for (d in element.declarations) {
                            when (d) {
                                is FirConstructor -> if (d.isPrimary) for (p in d.valueParameters) declare(p.name, OTHER)
                                is FirCallableDeclaration -> d.symbol.callableId?.callableName?.let { declare(it, OTHER) }
                                is FirRegularClass -> declare(d.name, OTHER)
                                else -> {}
                            }
                        }
                        element.acceptChildren(this)
                    }
                }
                is FirCatch -> scoped {
                    declare(element.parameter.name, OTHER)
                    element.acceptChildren(this)
                }
                is FirWhenExpression -> scoped { element.acceptChildren(this) }
                is FirQualifiedAccessExpression -> {
                    use(element)
                    element.acceptChildren(this)
                }
                else -> element.acceptChildren(this)
            }
        }

        /** An unresolved call or access without receiver of a name whose innermost local declaration is a failed destructured variable. */
        private fun use(e: FirQualifiedAccessExpression) {
            val ref = e.calleeReference as? FirErrorNamedReference ?: return
            val receiver = e.explicitReceiver
            // with an explicit receiver: a plain read of a failed destructured variable (`ctx.err()`; its `componentN()` may resolve, e.g. `List<T>.component1()`)
            val cascade = if (receiver == null) lookup(ref.name) else symbolOf(receiver)?.let { failed[it] } ?: referenceOf(receiver) ?: return
            if (cascade == null) return
            val src = ref.source ?: return
            cascade.uses += src.startOffset to src.endOffset
        }

        /** P-801: the cascade of [e] when it is a callable reference with one of the errors of [references]. */
        private fun referenceOf(e: FirExpression?): Cascade? {
            val at = (e as? FirCallableReferenceAccess)?.source ?: return null
            if (references.none { (s, end) -> s >= at.startOffset && end <= at.endOffset }) return null
            return Cascade(at.startOffset, at.startOffset, at.startOffset, at.endOffset).also { it.byReference = true; cascades += it }
        }

        /** The failed destructuring of [p] when it is a destructured variable whose `componentN()` call failed on a failed expression. */
        private fun destructuringOf(p: FirProperty): Cascade? {
            if (p.source?.elementType != KtNodeTypes.DESTRUCTURING_DECLARATION_ENTRY) return null
            val call = p.initializer as? FirComponentCall ?: return null
            val destruct = locals[symbolOf(call.explicitReceiver)] ?: return null // a lambda's `<destruct>` parameter: not handled
            byDestruct[destruct.symbol]?.let { return it }
            val init = destruct.initializer ?: return null
            // `for ((a, b) in xs)`: `<destruct> = <iterator>.next()` with `<iterator> = xs.iterator()`; what failed is `xs`
            val iterator = locals[symbolOf(receiverOf(init))]?.takeIf { it.name == SpecialNames.ITERATOR }
            val expression = if (iterator != null) receiverOf(iterator.initializer ?: return null) ?: return null else init
            if (!failed(expression)) return null
            // where `COMPONENT_FUNCTION_MISSING` is reported: `FirDestructuringDeclarationChecker` takes the iterable when the `next()` call's source is the `for`,
            // otherwise the initializer (with LightTree the `next()` call, whose source is the `in` expression)
            val position = if (init.source?.elementType == KtNodeTypes.FOR) {
                receiverOf(locals[symbolOf(receiverOf(init))]?.initializer ?: return null) ?: return null
            } else init
            val at = position.source ?: return null
            val root = expression.source ?: return null
            return Cascade(at.startOffset, at.endOffset, minOf(at.startOffset, root.startOffset), maxOf(at.endOffset, root.endOffset))
                .also { cascades += it; byDestruct[destruct.symbol] = it }
        }

        /** The explicit receiver of a call, as `FirDestructuringDeclarationChecker` reads it (a smart cast or wrapper unwrapped; only a qualified access). */
        private fun receiverOf(e: FirExpression): FirQualifiedAccessExpression? {
            val r = (e as? FirQualifiedAccessExpression)?.explicitReceiver ?: return null
            val unwrapped = when (r) {
                is FirSmartCastExpression -> r.originalExpression
                is FirWrappedExpression -> r.expression
                else -> r
            }
            return unwrapped as? FirQualifiedAccessExpression
        }

        private fun symbolOf(e: FirExpression?): FirBasedSymbol<*>? = ((e as? FirQualifiedAccessExpression)?.calleeReference as? FirResolvedNamedReference)?.resolvedSymbol

        /** The expression's own resolution failed: an error type, or its own call is unresolved (not one of its arguments). */
        private fun failed(e: FirExpression): Boolean =
            e.resolvedType is ConeErrorType || (e as? FirQualifiedAccessExpression)?.calleeReference?.isError() == true
    }
}
