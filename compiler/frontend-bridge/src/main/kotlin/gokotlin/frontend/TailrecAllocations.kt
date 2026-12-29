package gokotlin.frontend

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirNamedFunctionChecker
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirAnonymousInitializer
import org.jetbrains.kotlin.fir.declarations.FirAnonymousObject
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirReceiverParameter
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.declarations.InlineStatus
import org.jetbrains.kotlin.fir.declarations.utils.isData
import org.jetbrains.kotlin.fir.declarations.utils.isInfix
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.declarations.utils.isInlineOrValue
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.declarations.utils.isLateInit
import org.jetbrains.kotlin.fir.declarations.utils.isLocal
import org.jetbrains.kotlin.fir.declarations.utils.isOperator
import org.jetbrains.kotlin.fir.declarations.utils.isOverride
import org.jetbrains.kotlin.fir.declarations.utils.isSuspend
import org.jetbrains.kotlin.fir.declarations.utils.isTailRec
import org.jetbrains.kotlin.fir.declarations.utils.modality
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirArgumentList
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirBooleanOperatorExpression
import org.jetbrains.kotlin.fir.expressions.FirCheckNotNullCall
import org.jetbrains.kotlin.fir.expressions.FirElvisExpression
import org.jetbrains.kotlin.fir.expressions.FirEqualityOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirImplicitInvokeCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirOperation
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirSafeCallExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirTryExpression
import org.jetbrains.kotlin.fir.expressions.FirVariableAssignment
import org.jetbrains.kotlin.fir.expressions.FirWhenBranch
import org.jetbrains.kotlin.fir.expressions.FirWhenExpression
import org.jetbrains.kotlin.fir.expressions.FirWrappedArgumentExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.resolvedArgumentMapping
import org.jetbrains.kotlin.fir.references.FirReference
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.references.toResolvedVariableSymbol
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.resolve.providers.firProvider
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.FirTypeProjectionWithVariance
import org.jetbrains.kotlin.fir.types.FirTypeRef
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.isAny
import org.jetbrains.kotlin.fir.types.isBasicFunctionType
import org.jetbrains.kotlin.fir.types.isExtensionFunctionType
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.fir.types.isSomeFunctionType
import org.jetbrains.kotlin.fir.types.isUnit
import org.jetbrains.kotlin.fir.types.renderReadable
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.text

/**
 * P-817: an argument of a tail call that is a new value on the heap in each round, where the recursion had it on its stack. A `tailrec` function is a loop in Go (P-807), and a loop
 * has no stack for each round. The kinds are a lambda that captures something, a new object of a class, and the box of a nullable primitive or `String?`.
 *
 * The warning is only right where the loop is slower than the calls were, so the new value must not leave the function: Go had put it on the heap before, too, when it is returned, stored,
 * captured by what is stored, or given to something that Go cannot look into. [Flow] follows the parameter, with the rules of Go's escape analysis as far as this file needs them, and calls
 * every use that it does not know a way out of the function. That is the safe side: a missed warning is better than one that sends the user to rewrite code that is as fast as it can be.
 * Facts of Go that the twins of golden `tailrec_allocates` have shown (`testing.AllocsPerRun` of the loop and of the same function without `tailrec`):
 * - a call through an interface (an open class, a `fun interface`) or a function value (a local function) lets its arguments and its receiver escape;
 * - a new value in a loop that is given to the function itself is on the heap, whatever the parameter does: a tail call in a `for` or `while` of the source is silent;
 * - a constructor that Go does not inline (an `init` with a `require`, a superclass) returns a heap object. Which one is small enough is Go's secret, so only plain constructors count.
 *
 * The message says what to write for the parameter at hand (owner, 2026-12-29): [Advice] names the new parameters and their types where the change is mechanical, and says what to do in general
 * where it is not. What it says always compiles.
 *
 * Missed on purpose: objects made by another function, bound references (`x::f`), values for a parameter of type `Any` or of an interface, list and array literals, `suspend` functions, an object that
 * holds the one of the round before (`Cons(x, acc)`: no parameter can replace it).
 */
internal class TailrecAllocations(private val files: Set<FirFile>) : FirNamedFunctionChecker(MppCheckerKind.Common) {
    /** A new value of a round. */
    private sealed class New(val what: String) {
        /** [properties]: what the primary constructor sets. */
        class Object(val k: FirRegularClassSymbol, val properties: List<FirValueParameterSymbol>) : New("a new '${k.classId.shortClassName.asString()}'")

        /** [captures] are the names, [grows]: the lambda of the round before is one of them. */
        class Lambda(val literal: FirAnonymousFunction, val captures: List<String>, val grows: Boolean) : New("a new lambda")
        class Box(val type: String) : New("a box of '$type?'")
    }

    /** The parameter or receiver [symbol] of [f] with the type [type], as it is declared. [given] is what the rounds pass, null where they leave it to the [default]. */
    private class Target(val f: FirNamedFunction, val symbol: FirBasedSymbol<*>, val type: ConeKotlinType, val name: String?, val written: String, val default: FirExpression?, val given: List<FirExpression?>)

    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirNamedFunction) {
        if (!declaration.isTailRec || declaration.isInline || declaration.isSuspend || declaration.symbol.isLocal || !Flow(context.session, files).isStatic(declaration.symbol)) return
        val rounds = Path.find(declaration) { it is FirFunctionCall && isRound(it, declaration) }
        val calls = rounds.filter { isTail(it) }.map { it.element as FirFunctionCall }
        fun check(t: Target, passed: (FirFunctionCall) -> FirExpression?) {
            if (!isUsed(t.symbol, declaration, rounds)) return
            for (c in calls) {
                val value = passed(c)
                val flow = Flow(context.session, files)
                val new = flow.new(value ?: t.default ?: continue, t.symbol, t.type, declaration) ?: continue
                if (flow.leaves(t.symbol, t.type, declaration)) return
                val advice = Advice(context.session, files, t, rounds).of(new)
                return reporter.reportOn(
                    value?.bare()?.source ?: c.source, GoktWarnings.TAILREC_ALLOCATES,
                    "'${declaration.name.asString()}' is slower as a loop: each round puts ${new.what} for ${if (t.name == null) "the receiver" else "'${t.name}'"} on the heap. $advice, or leave out 'tailrec' if the depth is always small",
                )
            }
        }
        val all = rounds.map { it.element as FirFunctionCall }
        declaration.receiverParameter?.let { r -> check(Target(declaration, r.symbol, r.typeRef.coneType, null, written(r.typeRef), null, all.map { it.extensionReceiver })) { it.extensionReceiver } }
        for (p in declaration.valueParameters) if (!p.isVararg) {
            fun passed(c: FirFunctionCall) = c.resolvedArgumentMapping?.entries?.firstOrNull { it.value == p }?.key
            check(Target(declaration, p.symbol, p.returnTypeRef.coneType, p.name.asString(), written(p.returnTypeRef), p.defaultValue, all.map(::passed)), ::passed)
        }
    }

    private fun written(t: FirTypeRef): String = t.source?.text?.toString()?.takeIf { it.length <= 60 && '\n' !in it } ?: t.coneType.renderReadable()

    /** Whether a round reads [p] for more than the next one: Go does not even make a value that nobody reads. */
    private fun isUsed(p: FirBasedSymbol<*>, f: FirNamedFunction, rounds: List<Path>): Boolean {
        val calls = rounds.mapTo(HashSet()) { it.element }
        return Path.find(f) { isRead(it, p) }.any { r -> generateSequence(r) { it.up }.none { it.element in calls || it.element is FirValueParameter && it.up?.element === f } }
    }

    /** A call of [f] itself, on the same object and with its own type arguments: any other is no round of the loop (P-807). */
    private fun isRound(c: FirElement, f: FirNamedFunction): Boolean {
        if (c !is FirFunctionCall || c.calleeReference.toResolvedCallableSymbol() != f.symbol) return false
        c.dispatchReceiver?.let { if (it !is FirThisReceiverExpression) return false }
        return f.typeParameters.indices.all { i ->
            val t = (c.typeArguments.getOrNull(i) as? FirTypeProjectionWithVariance)?.typeRef?.coneType
            t is ConeTypeParameterType && !t.isMarkedNullable && t.lookupTag.typeParameterSymbol == f.typeParameters[i].symbol
        }
    }

    /** Whether [at] is a tail call for Kotlin, and in no loop: everything around it hands its value on to the `return`, or it is the last statement. */
    private fun isTail(at: Path): Boolean {
        var inner = at
        while (true) {
            val e = inner.element
            val up = inner.up ?: return false
            when (val p = up.element) {
                is FirSmartCastExpression, is FirWhenExpression -> Unit
                is FirReturnExpression -> {
                    if (p.target.labeledElement !== at.root) return false
                    return generateSequence(up) { it.up }.all { it.element is FirReturnExpression || it.element is FirBlock || it.element is FirWhenBranch || it.element is FirWhenExpression || it.element is FirElvisExpression || it.element === at.root }
                }
                is FirBlock -> if (p.statements.last() !== e) return false
                is FirWhenBranch -> if (p.result !== e) return false
                is FirElvisExpression -> if (p.rhs !== e) return false
                is FirBooleanOperatorExpression -> if (p.rightOperand !== e) return false
                else -> return p === at.root
            }
            inner = up
        }
    }

    /** An element with those around it, up to the function that was searched. */
    private class Path(val element: FirElement, val up: Path?) {
        val root: FirElement get() = up?.root ?: element

        companion object {
            /** The places in [inside], itself left out, whose element is one of [wanted], in the order of the source. */
            fun find(inside: FirElement, up: Path? = null, wanted: (FirElement) -> Boolean): List<Path> {
                val found = ArrayList<Path>()
                object : FirVisitorVoid() {
                    var around = Path(inside, up)
                    override fun visitElement(element: FirElement) {
                        val before = around
                        around = Path(element, before)
                        if (wanted(element)) found += around
                        element.acceptChildren(this)
                        around = before
                    }
                }.also { inside.acceptChildren(it) }
                return found
            }
        }
    }

    /** The answers for one parameter: what a new value for it is, and whether its value [leaves] the function. */
    @OptIn(SymbolInternals::class, DirectDeclarationsAccess::class)
    private class Flow(private val session: FirSession, private val files: Set<FirFile>) {
        /** The variables that were followed already. What is reached from one start only counts for that start, so a flow is not used twice. */
        private val seen = HashSet<FirBasedSymbol<*>>()

        // ---------------------------------------------------------------- the new values

        /** What the tail call makes new in [e] for the parameter [p] of the type [type]; for an `if` or `?:` the first of its branches that does. */
        fun new(e: FirExpression, p: FirBasedSymbol<*>, type: ConeKotlinType, f: FirFunction): New? {
            val t = type.fullyExpandedType(session)
            return if (isBox(t)) box(e, t) else heap(e, p, t, f)
        }

        private fun heap(e: FirExpression, p: FirBasedSymbol<*>, t: ConeKotlinType, f: FirFunction): New? = when (e) {
            is FirWrappedArgumentExpression -> heap(e.expression, p, t, f)
            is FirSmartCastExpression -> heap(e.originalExpression, p, t, f)
            is FirWhenExpression -> e.branches.firstNotNullOfOrNull { b -> (b.result.statements.lastOrNull() as? FirExpression)?.let { heap(it, p, t, f) } }
            is FirElvisExpression -> heap(e.lhs, p, t, f) ?: heap(e.rhs, p, t, f)
            is FirAnonymousFunctionExpression -> if (t.isBasicFunctionType(session)) lambda(e.anonymousFunction, p) else null
            is FirFunctionCall -> made(e)?.takeIf { it.classId == t.classId }?.let(::instance)
            // `val next = Range(low, mid); return find(next)`: the value must not leave through this name either
            is FirPropertyAccessExpression -> local(e)?.let { v -> heap(v.initializer!!, p, t, f)?.takeIf { !leaves(v.symbol, v.returnTypeRef.coneType, f) } }
            else -> null
        }

        private fun local(e: FirPropertyAccessExpression): FirProperty? =
            (e.calleeReference.toResolvedVariableSymbol() as? FirPropertySymbol)?.takeIf { it.isLocal }?.fir?.takeIf { !it.isVar && it.delegate == null && it.initializer != null }

        /** The box of a value that is never null here. A smart cast reads the box that is there already. */
        private fun box(e: FirExpression, t: ConeKotlinType): New? = when {
            e is FirWrappedArgumentExpression -> box(e.expression, t)
            e is FirSmartCastExpression -> null
            e is FirWhenExpression -> e.branches.firstNotNullOfOrNull { b -> (b.result.statements.lastOrNull() as? FirExpression)?.let { box(it, t) } }
            isValue(e.resolvedType.fullyExpandedType(session)) -> New.Box(t.classId!!.shortClassName.asString())
            e is FirPropertyAccessExpression -> local(e)?.let { box(it.initializer!!, t) }
            else -> null
        }

        /** Go makes no closure on the heap for a literal that captures nothing. One that captures the lambda [p] of the round before grows a chain of them, to compute a result at its end. */
        private fun lambda(l: FirAnonymousFunction, p: FirBasedSymbol<*>): New? {
            val names = LinkedHashSet<String>()
            var own = false
            var grows = false
            val inside = HashSet<FirBasedSymbol<*>>().also { s -> Path.find(l) { d -> d is FirValueParameter || d is FirProperty || d is FirReceiverParameter }.forEach { s += symbolOf(it.element) } }
            for (r in Path.find(l) { it is FirThisReceiverExpression || it is FirPropertyAccessExpression }.map { it.element }) {
                if (r is FirThisReceiverExpression) {
                    val s = r.calleeReference.boundSymbol
                    if (s != null && s !in inside && s != l.receiverParameter?.symbol && (s as? FirRegularClassSymbol)?.classKind != ClassKind.OBJECT) own = true
                    continue
                }
                val s = (r as FirPropertyAccessExpression).calleeReference.toResolvedVariableSymbol() ?: continue
                if (s in inside || !(s is FirValueParameterSymbol || s is FirPropertySymbol && s.isLocal)) continue
                names += s.name.asString()
                if (s == p) grows = true
            }
            if (names.isEmpty() && !own) return null
            return New.Lambda(l, names.toList(), grows)
        }

        private fun symbolOf(d: FirElement): FirBasedSymbol<*> = when (d) { is FirValueParameter -> d.symbol; is FirReceiverParameter -> d.symbol; else -> (d as FirProperty).symbol }

        /** The class whose object the call [c] makes at the place: a constructor, `copy` of a data class, `a to b`. */
        private fun made(c: FirFunctionCall): FirRegularClassSymbol? = when (val s = c.calleeReference.toResolvedCallableSymbol()) {
            is FirConstructorSymbol -> s.takeIf { it.isPrimary || !isOurs(it) }?.getContainingClassSymbol() as? FirRegularClassSymbol
            is FirNamedFunctionSymbol -> if (s.callableId == TO || s.name.asString() == "copy" && isCopied(s)) c.resolvedType.fullyExpandedType(session).toRegularClassSymbol(session) else null
            else -> null
        }

        private fun instance(s: FirRegularClassSymbol): New? {
            if (s.classId in TUPLES) return New.Object(s, emptyList())
            val k = s.fir
            if (!isOurs(s) || k.classKind != ClassKind.CLASS || k.isInlineOrValue || k.isInner || k.isLocal || k.modality != Modality.FINAL) return null
            val constructor = k.declarations.firstNotNullOfOrNull { d -> (d as? FirConstructor)?.takeIf { it.isPrimary } } ?: return null
            if (constructor.valueParameters.any { it.isVararg } || constructor.valueParameters.size > 20) return null
            for (d in k.declarations) when (d) {
                is FirAnonymousInitializer -> return null
is FirProperty -> if (d.delegate != null || d.initializer.let { it != null && !isPlain(it, s) }) return null
                else -> Unit
            }
            if (k.superTypeRefs.any { r -> r.coneType.let { !it.isAny && it.fullyExpandedType(session).toRegularClassSymbol(session)?.classKind != ClassKind.INTERFACE } }) return null
            return New.Object(s, constructor.valueParameters.map { it.symbol })
        }

        /** A literal, or a constructor parameter (`val low` is its property by then): Go still inlines the constructor. */
        private fun isPlain(e: FirExpression, k: FirRegularClassSymbol): Boolean = e is FirLiteralExpression || e is FirPropertyAccessExpression &&
            e.calleeReference.toResolvedVariableSymbol().let { it is FirValueParameterSymbol || it is FirPropertySymbol && it.getContainingClassSymbol() == k && it.fir.getter?.body == null }

        // ---------------------------------------------------------------- where it goes

        /** Whether the value of the variable or receiver [s] of the type [type] can live longer than the call of [f], the function it belongs to or is seen in. */
        fun leaves(s: FirBasedSymbol<*>, type: ConeKotlinType, f: FirFunction): Boolean {
            if (!seen.add(s)) return false // its uses are being followed
            val box = isBox(type.fullyExpandedType(session))
            return Path.find(f) { isRead(it, s) }.any { captured(it) || goesOut(it, box) }
        }

        /** Whether something that lives longer than the function captures the variable that is read [at] a place. A lambda that is inlined is a block. */
        private fun captured(at: Path): Boolean = generateSequence(at.up) { it.up }.takeWhile { it.up != null }.any { p ->
            when (val e = p.element) {
                is FirAnonymousFunctionExpression -> e.anonymousFunction.inlineStatus != InlineStatus.Inline && goesOut(p, box = false)
                is FirAnonymousFunction -> false
                is FirFunction, is FirAnonymousObject, is FirRegularClass -> true
                is FirProperty -> e.delegate != null
                else -> false
            }
        }

        /** Whether the value of the expression [at] a place goes out of the function; [box]: it is the pointer of a nullable primitive, which is only read where the value itself is wanted. */
        private fun goesOut(at: Path, box: Boolean): Boolean {
            val e = at.element
            val up = at.up ?: return true
            return when (val p = up.element) {
                is FirSmartCastExpression, is FirWrappedArgumentExpression, is FirElvisExpression, is FirTryExpression -> goesOut(up, box)
                is FirBlock -> p.statements.last() === e && goesOut(up, box)
                is FirWhenBranch -> p.condition !== e && goesOut(up, box)
                is FirWhenExpression -> p.usedAsExpression && goesOut(up, box)
                is FirArgumentList -> argument(e, up.up ?: return true, box)
                is FirQualifiedAccessExpression -> receiver(e, up, box)
                is FirSafeCallExpression -> if (p.selector === e) goesOut(up, box) else Path.find(p, up.up) { it === p.checkedSubjectRef.value }.let { s -> s.isEmpty() || s.any { goesOut(it, box) } }
                is FirVariableAssignment -> p.rValue === e && !(box && isValue(p.lValue.resolvedType)) &&
                    ((p.lValue as? FirPropertyAccessExpression)?.calleeReference?.toResolvedVariableSymbol() as? FirPropertySymbol).let { v -> v == null || !v.isLocal || v.fir.delegate != null || goesOn(v, v.resolvedReturnType, at) }
                is FirProperty -> p.initializer !== e || !p.symbol.isLocal || !(box && isValue(p.returnTypeRef.coneType)) && goesOn(p.symbol, p.returnTypeRef.coneType, at)
                is FirValueParameter -> !(box && isValue(p.returnTypeRef.coneType)) && goesOn(p.symbol, p.returnTypeRef.coneType, at)
                is FirReturnExpression -> !(box && p.target.labeledElement !is FirAnonymousFunction && isValue(p.target.labeledElement.returnTypeRef.coneType))
                is FirFunction -> false // the last statement of a block body
                else -> true
            }
        }

        private fun goesOn(v: FirBasedSymbol<*>, type: ConeKotlinType, at: Path): Boolean = leaves(v, type, at.root as? FirFunction ?: return true)

        private fun argument(e: FirElement, at: Path, box: Boolean): Boolean {
            val c = at.element
            if (c is FirCheckNotNullCall) return !box && goesOut(at, box)
            if (c is FirEqualityOperatorCall) return !(c.operation == FirOperation.IDENTITY || c.operation == FirOperation.NOT_IDENTITY || c.arguments.any { it.bare() is FirLiteralExpression } ||
                box && c.arguments.all { a -> a.bare().resolvedType.let { isBox(it) || isValue(it) } })
            if (c !is FirFunctionCall || c is FirImplicitInvokeCall) return true
            val callee = c.calleeReference.toResolvedCallableSymbol() as? FirFunctionSymbol<*> ?: return true
            if (box && callee.getContainingClassSymbol()?.classId.let { it in StandardClassIds.primitiveTypes || it == StandardClassIds.String }) return false
            val p = c.resolvedArgumentMapping?.entries?.firstOrNull { it.key.bare() === (e as FirExpression).bare() }?.value ?: return true
            val type = p.returnTypeRef.coneType
            if (box && isValue(type.fullyExpandedType(session))) return false
            if (callee.callableId == WITH) return scoped(c, null, box)
            return p.isVararg || !isStatic(callee) || !isOurs(callee) || leaves(p.symbol, type, callee.fir)
        }

        private fun receiver(e: FirElement, at: Path, box: Boolean): Boolean {
            val a = at.element as FirQualifiedAccessExpression
            val dispatch = a.dispatchReceiver === e
            if (a is FirImplicitInvokeCall || a !is FirPropertyAccessExpression && a !is FirFunctionCall) return !dispatch
            val callee = a.calleeReference.toResolvedCallableSymbol() ?: return true
            if (dispatch && (box || callee.name.asString() == "invoke" && a.dispatchReceiver!!.resolvedType.isBasicFunctionType(session))) return false
            if (!dispatch && box && callee.fir.receiverParameter?.typeRef?.coneType?.let { isValue(it.fullyExpandedType(session)) } == true) return false
            if (!dispatch && callee.callableId in SCOPES) return scoped(a as FirFunctionCall, at, box)
            val owner = callee.getContainingClassSymbol()
            if (dispatch && (owner?.classId in TUPLES && a is FirPropertyAccessExpression || callee is FirNamedFunctionSymbol && isCopied(callee))) return false
            if (!isStatic(callee) || !isOurs(callee)) return true
            if (callee is FirPropertySymbol) {
                val v = callee.fir
                if (!dispatch || v.delegate != null || v.isLateInit || v.setter?.body != null) return true
                return v.getter?.let { it.body != null && leaves(owner!!, a.dispatchReceiver!!.resolvedType, it) } == true
            }
            val f = (callee as? FirFunctionSymbol<*>)?.fir ?: return true
            return leaves(if (dispatch) owner!! else f.receiverParameter!!.symbol, e.let { (it as FirExpression).resolvedType }, f)
        }

        /** The scope functions are inlined: `r.let { it.low }` reads the variable `it`, `with(r) { low }` a receiver. [at] is null for `with`, whose result is that of the lambda. */
        private fun scoped(c: FirFunctionCall, at: Path?, box: Boolean): Boolean {
            val l = (c.arguments.lastOrNull()?.bare() as? FirAnonymousFunctionExpression)?.anonymousFunction ?: return true
            val name = c.calleeReference.name.asString()
            val v = l.valueParameters.singleOrNull()
            if (v != null && !(box && isValue(v.returnTypeRef.coneType)) && leaves(v.symbol, v.returnTypeRef.coneType, l)) return true
            val r = l.receiverParameter
            if (r != null && !(box && isValue(r.typeRef.coneType)) && leaves(r.symbol, r.typeRef.coneType, l)) return true
            return (name == "also" || name == "apply") && goesOut(at!!, box)
        }

        // ---------------------------------------------------------------- types and functions

        private fun plain(t: ConeKotlinType): Boolean = t.classId.let { it in StandardClassIds.primitiveTypes || it in StandardClassIds.unsignedTypes || it == StandardClassIds.String }

        /** `Int?`, `String?`: a pointer in Go. */
        private fun isBox(t: ConeKotlinType): Boolean = t.isMarkedNullable && plain(t)

        private fun isValue(t: ConeKotlinType): Boolean = !t.isMarkedNullable && plain(t)

        /** A function or property whose Go is in this program and has a body that can be read: not of the stdlib, a Go package or a precompiled library. */
        private fun isOurs(s: FirBasedSymbol<*>): Boolean = when (s) {
            is FirRegularClassSymbol -> session.firProvider.getFirClassifierContainerFileIfAny(s)
            is FirCallableSymbol<*> -> session.firProvider.getFirCallableContainerFile(s)
            else -> null
        } in files

        /** `copy` or `component1` of a data class, which only read its properties; not `equals`, `hashCode` and `toString`, which Go calls through interfaces. */
        fun isCopied(s: FirNamedFunctionSymbol): Boolean = s.name.asString().let { it == "copy" || it.startsWith("component") } && (s.getContainingClassSymbol() as? FirRegularClassSymbol).let {
            it != null && (it.classId in TUPLES || it.isData && isOurs(it) && s.fir.origin == FirDeclarationOrigin.Synthetic.DataClassMember)
        }

        /** Go calls [s] by its name, not through an interface or a function value. */
        fun isStatic(s: FirCallableSymbol<*>): Boolean {
            if (s is FirFunctionSymbol<*> && (s.isLocal || s.isSuspend || s is FirConstructorSymbol)) return false
            val k = (s.getContainingClassSymbol() ?: return true) as? FirRegularClassSymbol ?: return false
            return (k.classKind == ClassKind.CLASS || k.classKind == ClassKind.OBJECT) && k.modality == Modality.FINAL && !k.isInlineOrValue && !k.isLocal
        }
    }

    /** What to write instead of the parameter [t], which gets a new value in each round. */
    @OptIn(SymbolInternals::class, DirectDeclarationsAccess::class)
    private class Advice(private val session: FirSession, files: Set<FirFile>, private val t: Target, private val rounds: List<Path>) {
        private val flow = Flow(session, files)
        private val reads = Path.find(t.f) { isRead(it, t.symbol) }
        private val declared = if (t.name == null) "the receiver '${t.written}'" else "'${t.name}: ${t.written}'"

        fun of(new: New): String {
            val way = when (new) {
                is New.Object -> properties(new)
                is New.Lambda -> lambda(new)
                is New.Box -> box(new)
            }
            // an override and an operator keep their parameters
            return if (t.f.isOverride || t.f.isOperator || t.f.isInfix) "Let it call a private 'tailrec' function, and there ${way.replaceFirstChar { it.lowercase() }}" else way
        }

        private fun properties(new: New.Object): String {
            val name = new.k.classId.shortClassName.asString()
            val tuple = TUPLES[new.k.classId]
            val own = new.k.fir.declarations.filterIsInstance<FirProperty>()
            val set = tuple ?: new.properties.map { it.name.asString() }
            if (set.isEmpty()) return "Make one '$name' before the first call and pass it on"
            if (tuple == null && set.any { n -> own.none { it.name.asString() == n && !it.isVar && (it.visibility == Visibilities.Public || it.visibility == Visibilities.Internal) } }) return "Pass the values that it is made of as parameters instead"
            val types = if (tuple != null) t.type.fullyExpandedType(session).typeArguments.map { it as? ConeKotlinType } else new.properties.map { it.resolvedReturnType }
            val plain = set.size <= 4 && null !in types && !t.type.isMarkedNullable && t.default == null && (tuple != null || new.k.fir.typeParameters.isEmpty()) && reads.all { onlyRead(it, set) || handedOn(it) }
            val names = if (plain) names(set, new.k.classId) else null
            if (names != null) return "Replace $declared by ${if (t.name == null) "the parameters " else ""}'${names.indices.joinToString { "${names[it]}: ${types[it]!!.renderReadable()}" }}'"
            val some = set.take(4).joinToString { "'$it'" } + if (set.size > 4) ", ..." else ""
            return if (set.size == 1) "Pass its property $some as a parameter instead" else "Pass its properties $some as parameters instead"
        }

        /** The names of the properties [set], with the one of the parameter in front where the function uses one of them already; null when that does not help. */
        private fun names(set: List<String>, k: ClassId): List<String>? {
            val taken = taken()
            // another parameter whose object becomes such parameters, too
            val others = t.f.valueParameters.filter { it.symbol != t.symbol }.map { it.returnTypeRef.coneType } + listOfNotNull(t.f.receiverParameter?.takeIf { it.symbol != t.symbol }?.typeRef?.coneType)
            for (o in others.map { it.fullyExpandedType(session) }) {
                val c = o.toRegularClassSymbol(session) ?: continue
                taken += TUPLES[c.classId] ?: c.fir.declarations.filterIsInstance<FirProperty>().map { it.name.asString() }
            }
            if (set.none { it in taken }) return set
            return t.name?.let { n -> set.map { n + it.replaceFirstChar(Char::uppercase) } }?.takeIf { l -> l.none { it in taken } }
        }

        /** The names that the function declares or reads without a receiver: a parameter of such a name would hide them. */
        private fun taken(): HashSet<String> {
            val names = HashSet<String>()
            for (e in Path.find(t.f) { it is FirValueParameter || it is FirProperty || it is FirPropertyAccessExpression }.map { it.element }) when (e) {
                is FirValueParameter -> names += e.name.asString()
                is FirProperty -> names += e.name.asString()
                is FirPropertyAccessExpression -> if (e.explicitReceiver == null && e.dispatchReceiver?.let { isRead(it, t.symbol) } != true) names += e.calleeReference.name.asString()
            }
            return names.also { it -= setOfNotNull(t.name) }
        }

        /** `r.low`, `val (a, b) = r` or `r.copy(low = 1)`: what is there without the object, when [set] are the properties of its constructor. Other members of the class need it. */
        private fun onlyRead(at: Path, set: List<String>): Boolean = when (val p = at.up!!.element) {
            is FirSmartCastExpression -> onlyRead(at.up, set)
            is FirProperty -> p.initializer === at.element && p.name.isSpecial
            is FirQualifiedAccessExpression -> p.dispatchReceiver === at.element && p.calleeReference.toResolvedCallableSymbol().let { it is FirPropertySymbol && it.name.asString() in set || it is FirNamedFunctionSymbol && flow.isCopied(it) }
            else -> false
        }

        /** The next round gets the value for the same parameter. */
        private fun handedOn(at: Path): Boolean {
            var e = at
            while (true) {
                val up = e.up ?: return false
                val p = up.element
                if (p is FirQualifiedAccessExpression && t.name == null) return p.extensionReceiver === e.element && rounds.any { it.element === p }
                if (p is FirArgumentList) return (up.up?.element as? FirFunctionCall)?.let { c -> rounds.any { it.element === c } && c.resolvedArgumentMapping?.entries?.firstOrNull { it.key.bare() === (e.element as FirExpression).bare() }?.value?.symbol == t.symbol } == true
                if (!(p is FirSmartCastExpression || p is FirWrappedArgumentExpression || p is FirWhenExpression || p is FirBlock && p.statements.last() === e.element || p is FirWhenBranch && p.result === e.element)) return false
                e = up
            }
        }

        private fun called(at: Path): Boolean = at.up!!.element.let { p -> (p is FirImplicitInvokeCall || p is FirFunctionCall && p.calleeReference.name.asString() == "invoke") && p.dispatchReceiver === at.element }

        private fun lambda(new: New.Lambda): String {
            val type = t.type.fullyExpandedType(session)
            val types = type.typeArguments.map { it as? ConeKotlinType }
            val result = types.lastOrNull()?.fullyExpandedType(session)
            // a result that is itself a box, a lambda or nothing would be the next thing to replace
            val plain = result != null && !result.isUnit && !result.isMarkedNullable && !result.isSomeFunctionType(session) && !type.isMarkedNullable && !type.isExtensionFunctionType(session) && t.default == null && t.name != null && reads.all { called(it) || handedOn(it) }
            if (new.grows) {
                val name = listOf("result", "total").firstOrNull { it !in taken() }
                return if (plain && types.size == 2 && types[0]?.fullyExpandedType(session) == result && name != null) "Replace $declared by the result so far, '$name: ${result.renderReadable()}'" else "Pass the result so far as a parameter instead"
            }
            if (plain && types.size == 1 && isPure(new.literal)) return "Replace $declared by its value, '${t.name}: ${result.renderReadable()}'"
            // `{ next() + step() }`: when it runs may matter, so the types are left to the user
            if (types.size == 1 && result?.isUnit == false) return "Pass the value that it computes as a parameter instead"
            return when (new.captures.size) {
                0 -> "Pass the values that it captures as parameters instead"
                1 -> "Pass '${new.captures.single()}', which it captures, as a parameter instead"
                else -> "Pass what it captures (${new.captures.take(4).joinToString { "'$it'" }}${if (new.captures.size > 4) ", ..." else ""}) as parameters instead"
            }
        }

        /** Whether it makes no difference when the body runs: it computes with numbers, strings and variables that never change. */
        private fun isPure(l: FirAnonymousFunction): Boolean = l.body?.statements?.size == 1 && Path.find(l.body!!) { true }.all { p ->
            when (val e = p.element) {
                is FirPropertyAccessExpression -> when (val v = e.calleeReference.toResolvedVariableSymbol()) {
                    is FirValueParameterSymbol -> true
                    is FirPropertySymbol -> !v.isVar && v.fir.delegate == null && v.fir.getter?.body == null && v.resolvedReturnType.let { !it.isMarkedNullable }
                    else -> false
                }
                is FirFunctionCall -> e.calleeReference.name.asString() in PURE && (e.calleeReference.toResolvedCallableSymbol() as? FirFunctionSymbol<*>)?.getContainingClassSymbol()?.classId in StandardClassIds.primitiveTypes
                is FirReturnExpression, is FirThisReceiverExpression, is FirLiteralExpression, is FirArgumentList, is FirReference, is FirTypeRef -> true
                else -> false
            }
        }

        private fun box(new: New.Box): String {
            // a `var` that starts with it has its type, too, and may get null later
            val nulls = t.given.any { isNullable(it ?: t.default) } || reads.any { (it.up?.element as? FirProperty)?.isVar == true }
            return when {
                nulls -> "Pass it as '${new.type}' instead, with a 'Boolean' parameter that says whether there is a value"
                t.name == null -> "Make the receiver '${new.type}' and start with a value instead of null"
                else -> "Replace $declared by '${t.name}: ${new.type}' with a start value instead of null"
            }
        }

        /** Whether a round may pass null on purpose; what it got itself is a value once the parameter is one. */
        private fun isNullable(e: FirExpression?): Boolean = when (val b = e?.bare()) {
            null -> true
            is FirWhenExpression -> b.resolvedType.isMarkedNullable && b.branches.any { isNullable(it.result.statements.lastOrNull() as? FirExpression) }
            else -> !isRead(b, t.symbol) && e.resolvedType.isMarkedNullable && b.resolvedType.isMarkedNullable
        }
    }

    private companion object {
        val KOTLIN = FqName("kotlin")
        val TO = CallableId(KOTLIN, Name.identifier("to"))
        val WITH = CallableId(KOTLIN, Name.identifier("with"))
        val PURE = setOf("plus", "minus", "times", "unaryMinus", "and", "or", "xor", "shl", "shr", "ushr", "inv", "toLong", "toInt", "toDouble")
        val SCOPES = listOf("let", "run", "also", "apply").map { CallableId(KOTLIN, Name.identifier(it)) }.toSet()
        val TUPLES = mapOf(ClassId(KOTLIN, Name.identifier("Pair")) to listOf("first", "second"), ClassId(KOTLIN, Name.identifier("Triple")) to listOf("first", "second", "third"))

        fun isRead(e: FirElement, s: FirBasedSymbol<*>): Boolean = when (e) {
            is FirThisReceiverExpression -> e.calleeReference.boundSymbol == s
            is FirPropertyAccessExpression -> e.calleeReference.toResolvedVariableSymbol() == s
            else -> false
        }

        fun FirExpression.bare(): FirExpression = when (this) {
            is FirSmartCastExpression -> originalExpression.bare()
            is FirWrappedArgumentExpression -> expression.bare()
            else -> this
        }
    }
}
