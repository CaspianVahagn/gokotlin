package gokotlin.frontend

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.ExpressionCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirFunctionCallChecker
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.utils.isOverride
import org.jetbrains.kotlin.fir.expressions.FirArgumentList
import org.jetbrains.kotlin.fir.expressions.FirBlock
import org.jetbrains.kotlin.fir.expressions.FirDesugaredAssignmentValueReferenceExpression
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirFunctionCallOrigin
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirLoop
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirReturnExpression
import org.jetbrains.kotlin.fir.expressions.FirSmartCastExpression
import org.jetbrains.kotlin.fir.expressions.FirThisReceiverExpression
import org.jetbrains.kotlin.fir.expressions.FirTypeOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirVariableAssignment
import org.jetbrains.kotlin.fir.expressions.FirWrappedArgumentExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.references.toResolvedNamedFunctionSymbol
import org.jetbrains.kotlin.fir.references.toResolvedVariableSymbol
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.text

/**
 * P-794: code that needs the overflow of a 32-bit `Int`, which has 64 bits here (D1). The forms are few on purpose: each is hardly ever written for another reason, and a
 * missed one is better than a false alarm. What the forms have in common is that the lower 32 bits of the 64-bit result are the JVM's number, so that `x shl 32 shr 32` gives
 * it; on the JVM the same text changes nothing.
 * - [accumulated]: `h = h * 31 + c.code`, `h *= 16777619`, `h = (h shl 5) + h + c`, also as the result of a `fold`: a variable that is multiplied again and again by a number
 *   that only hashes use ([hashes]). A factorial has a variable factor, a power a small or even one, the digits of a number are read with an even one.
 * - [scrambled]: `seed * 1103515245 + 12345`, a factor of 2^24 or more.
 * - [mixed]: `h xor (h ushr 16)` and `x xor (x shl 13)`, a variable and its own shifted bits; not by 1, which is the Gray code.
 * - [rotated]: `(x shl 13) or (x ushr 19)`, where the counts are 32 together.
 * - [longHash]: `(v xor (v ushr 32)).toInt()` of a `Long`: here `toInt()` drops nothing.
 * - [shifted]: `1 shl 33`, a constant whose shift gives two numbers. `(a shl 32) or b` with a variable `a` is silent: it is never right on the JVM, so it is meant as it is.
 *
 * Silent is also what gives the JVM's number anyway (`and`, `toByte()`), a product that is divided (`%`, `/`: all of it is wanted), and an `override fun hashCode()`: its exact number rarely
 * matters, and what is made of it (the generated `hashCode`, the one of a collection) takes the lower 32 bits (P-806).
 */
internal object IntWidth : ExpressionCheckers() {
    override val functionCallCheckers: Set<FirFunctionCallChecker> = setOf(Calls)

    private const val CUT = "shl 32 shr 32"
    private val LINEAR = setOf("plus", "minus", "xor", "times")
    private val LOW_BITS = setOf("and", "toByte", "toShort", "toChar")
    private val DIVISIONS = setOf("div", "rem", "mod", "floorDiv")
    /** The functions whose lambda gets its last result back, with the place of that parameter. */
    private val FOLDS = mapOf("fold" to 0, "reduce" to 0, "runningFold" to 0, "scan" to 0, "foldIndexed" to 1, "reduceIndexed" to 1, "foldRight" to 1, "reduceRight" to 1)

    private object Calls : FirFunctionCallChecker(MppCheckerKind.Common) {
        context(context: CheckerContext, reporter: DiagnosticReporter)
        override fun check(expression: FirFunctionCall) {
            when (expression.calleeReference.name.asString()) {
                "times" -> { val e = op(expression) ?: return; if (!accumulated(expression, factor(e) ?: return)) scrambled(expression, e) }
                "plus", "minus" -> { val e = op(expression) ?: return; if (shiftFactor(e)?.let { accumulated(expression, it) } != true) rotated(expression, e) }
                "or" -> rotated(expression, op(expression) ?: return)
                "xor" -> { val e = op(expression) ?: return; rotated(expression, e); mixed(expression) }
                "shl", "shr", "ushr" -> shifted(expression, op(expression) ?: return)
                "toInt" -> longHash(expression)
            }
        }
    }

    /** A call of a member of `Int` or `Long`: [name], the receiver [on] and the argument [by]. */
    private class Op(val name: String, val on: FirExpression, val by: FirExpression?)

    private fun op(e: FirExpression, type: ClassId = StandardClassIds.Int): Op? {
        val c = e.bare() as? FirFunctionCall ?: return null
        val s = c.calleeReference.toResolvedNamedFunctionSymbol() ?: return null
        if (s.callableId.classId != type) return null
        return Op(s.name.asString(), (c.explicitReceiver ?: c.dispatchReceiver ?: return null).bare(), c.arguments.firstOrNull()?.bare())
    }

    private fun FirExpression.bare(): FirExpression = when (this) {
        is FirSmartCastExpression -> originalExpression.bare()
        is FirWrappedArgumentExpression -> expression.bare()
        is FirDesugaredAssignmentValueReferenceExpression -> expressionRef.value.bare()
        else -> this
    }

    private fun FirExpression.isInt() = resolvedType.classId == StandardClassIds.Int

    @OptIn(SymbolInternals::class)
    private fun constant(e: FirExpression?, depth: Int = 0): Long? {
        val b = e?.bare() ?: return null
        if (b is FirLiteralExpression) return (b.value as? Number)?.takeIf { it !is Double && it !is Float }?.toLong()
        (op(b) ?: op(b, StandardClassIds.Long))?.let { o ->
            return when (o.name) {
                "unaryMinus" -> constant(o.on, depth)?.unaryMinus()
                "toInt", "toLong" -> constant(o.on, depth)
                else -> null
            }
        }
        val p = (variable(b) as? FirPropertySymbol)?.fir ?: return null
        return if (p.isVar || p.getter?.body != null || depth == 5) null else constant(p.initializer, depth + 1)
    }

    private fun variable(e: FirExpression?): FirVariableSymbol<*>? = (e?.bare() as? FirPropertyAccessExpression)?.calleeReference?.toResolvedVariableSymbol()

    /** Two reads of one variable, or of one property of the same object. */
    private fun same(a: FirExpression?, b: FirExpression?): Boolean {
        val (x, y) = (a?.bare() ?: return false) to (b?.bare() ?: return false)
        if (x is FirThisReceiverExpression && y is FirThisReceiverExpression) return x.calleeReference.boundSymbol == y.calleeReference.boundSymbol
        val v = variable(x) ?: return false
        if (v != variable(y)) return false
        val (p, q) = (x as FirPropertyAccessExpression).dispatchReceiver to (y as FirPropertyAccessExpression).dispatchReceiver
        return p == null && q == null || same(p, q)
    }

    /** What the elements around the checked one are, from the inside out, without the wrappers. */
    context(context: CheckerContext)
    private fun around(e: FirElement): Sequence<FirElement> =
        context.containingElements.asReversed().asSequence().dropWhile { it === e }.filter { it !is FirArgumentList && it !is FirWrappedArgumentExpression && it !is FirSmartCastExpression }

    /** The largest expression around [e] whose lower 32 bits only depend on those of [e], through [names], and what stands around it. */
    context(context: CheckerContext)
    private fun largest(e: FirExpression, names: Set<String> = LINEAR): Pair<FirExpression, List<FirElement>> {
        val all = around(e).toList()
        var top = e
        for ((i, p) in all.withIndex()) {
            val o = (p as? FirFunctionCall)?.takeIf { it.isInt() }?.let(::op)
            if (o == null || o.name !in names || o.name == "times" && factor(o) == null) return top to all.drop(i)
            top = p
        }
        return top to emptyList()
    }

    /** Whether a multiplication around [e], up to [top], has such a [factor] too: it gives the message for both. */
    context(context: CheckerContext)
    private fun repeated(e: FirExpression, top: FirExpression, such: (Long) -> Boolean): Boolean =
        e !== top && around(e).takeWhile { it !== top }.plus(top).any { p -> (p as? FirFunctionCall)?.let(::op)?.takeIf { it.name == "times" }?.let(::factor)?.let(such) == true }

    /** Whether [o] cuts its operand to the lower 32 bits or fewer. */
    private fun cuts(o: Op?): Boolean = o != null && (o.name in LOW_BITS || o.name == "shl" && (constant(o.by) ?: 0) in 32..63)

    /** Whether [o] cuts a product, or divides it: then all of it is wanted, as in `(h * 31 + c) % 1_000_000_007`. */
    private fun silences(o: Op?): Boolean = cuts(o) || o?.name in DIVISIONS

    /** The constant in a multiplication of a variable. */
    private fun factor(o: Op): Long? = (constant(o.by) ?: constant(o.on))?.takeIf { constant(o.by) == null || constant(o.on) == null }

    /** `(h shl 5) + h` is `h * 33`; the rest of the sum may stand in between, as in `c + (h shl 6) + (h shl 16) - h`. */
    private fun shiftFactor(o: Op): Long? {
        /** The sum of the 2^n of each `h shl n` in [e]. */
        fun shifts(e: FirExpression?, h: FirExpression): Long {
            val s = op(e ?: return 0) ?: return 0
            if (s.name == "shl") return constant(s.by)?.takeIf { it in 4..30 && same(s.on, h) }?.let { 1L shl it.toInt() } ?: 0
            return if (s.name == "plus") shifts(s.on, h) + shifts(s.by, h) else 0
        }
        val by = o.by ?: return null
        val sum = shifts(o.on, by).takeIf { it != 0L } ?: (if (o.name == "plus") shifts(by, o.on) else 0)
        return if (sum == 0L) null else sum + if (o.name == "plus") 1 else -1
    }

    /**
     * The factors of hash functions: 31, 37, 131, 65599, 16777619, and 33 for `h * 33 + c`. The base of a number system is even, small (3, 5, 7) or, like 45 and 85, no prime.
     */
    private fun hashes(factor: Long): Boolean {
        val k = if (factor < 0) -factor else factor
        return k % 2 == 1L && k >= 17 && (k == 33L || k > 1000 || (3..31 step 2).none { it < k && k % it == 0L })
    }

    /** Whether [e] is read in [inside], reached through [LINEAR] and shifts to the left only. */
    private fun reads(inside: FirExpression, e: (FirExpression) -> Boolean): Boolean {
        val o = op(inside) ?: return e(inside)
        return (o.name in LINEAR || o.name == "shl") && (reads(o.on, e) || o.by != null && o.name != "shl" && reads(o.by, e))
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun accumulated(e: FirFunctionCall, factor: Long): Boolean {
        if (!hashes(factor) || !e.isInt()) return false
        val (top, outer) = largest(e)
        val parent = outer.firstOrNull() ?: return false
        if (repeated(e, top, ::hashes)) return false
        if (parent is FirVariableAssignment) {
            val target = parent.lValue
            val v = variable(target) ?: return false
            if (parent.rValue.bare() !== top.bare() || !target.isInt() || !reads(e) { same(it, target) } || !repeats(v, outer) || reduced(target, outer) || inHashCode()) return false
            val start = (v as? FirPropertySymbol)?.let { constant(initializer(it)) }
            report(top, outer, "'${v.name.asString()}' overflows on the JVM and is cut to 32 bits, but an Int has 64 bits here", rest = from(start, v.name.asString()))
            return true
        }
        // the result of a lambda: the last statement of its body, which the frontend writes as a `return`
        val rest = if (parent is FirReturnExpression) outer.drop(1) else outer
        if ((rest.firstOrNull() as? FirBlock)?.statements?.lastOrNull()?.let { (it as? FirReturnExpression)?.result ?: it as? FirExpression }?.bare() !== top.bare()) return false
        val lambda = rest.getOrNull(1) as? FirAnonymousFunction ?: return false
        val call = rest.firstOrNull { it is FirFunctionCall } as? FirFunctionCall ?: return false
        if (call.calleeReference.toResolvedNamedFunctionSymbol()?.callableId?.let { it.classId == null && it.packageName.startsWith(Name.identifier("kotlin")) } != true) return false
        val p = lambda.valueParameters.getOrNull(FOLDS[call.calleeReference.name.asString()] ?: return false)?.symbol ?: return false
        if (!reads(e) { variable(it) == p } || inHashCode()) return false
        val start = if (call.arguments.size == 2) constant(call.arguments[0]) else null
        report(top, outer, "'${p.name.asString()}' overflows on the JVM and is cut to 32 bits, but an Int has 64 bits here", rest = from(start, ""))
        return true
    }

    @OptIn(SymbolInternals::class)
    private fun initializer(p: FirPropertySymbol): FirExpression? = p.fir.initializer

    /** `0x811C9DC5.toInt()` is a positive number here. */
    private fun from(start: Long?, name: String): String = if (start == null || start == start.toInt().toLong()) "" else ", and start ${if (name.isEmpty()) "" else "'$name' "}with ${start.toInt()}"

    /** Whether the assignment to [v] runs more than once for one [v]: in a loop or a lambda that does not declare it, or a member. */
    private fun repeats(v: FirVariableSymbol<*>, outer: List<FirElement>): Boolean {
        if (v !is FirPropertySymbol) return false
        if (!v.isLocal || v.getContainingClassSymbol() != null) return true // a property of a local class is local too
        return outer.takeWhile { b -> b !is FirBlock || b.statements.none { (it as? FirProperty)?.symbol == v } }.any { it is FirLoop || it is FirAnonymousFunction }
    }

    /** `h %= m` or `h = h and m` next to the assignment: the number stays small. */
    private fun reduced(target: FirExpression, outer: List<FirElement>): Boolean =
        (outer.firstOrNull { it is FirBlock } as? FirBlock)?.statements.orEmpty().any { s -> s is FirVariableAssignment && same(s.lValue, target) && op(s.rValue).let { silences(it) && same(it?.on, target) } }

    /** An odd factor of 2^24 or more, but for 2^n - 1 and 0x01010101, which make masks and grey tones. */
    private fun scrambles(factor: Long): Boolean {
        val k = if (factor < 0) -factor else factor
        return k >= 1 shl 24 && k % 2 == 1L && k and (k + 1) != 0L && k != 0x01010101L
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun scrambled(e: FirFunctionCall, o: Op) {
        if (!scrambles(factor(o) ?: return) || !e.isInt()) return
        val (top, outer) = largest(e)
        if (repeated(e, top, ::scrambles)) return
        val next = (outer.firstOrNull() as? FirFunctionCall)?.let(::op)
        if (silences(next) || inHashCode()) return
        val cut = if (next?.name == "ushr" && next.on === top.bare()) "shl 32 ushr 32" else CUT
        report(top, outer, "The product overflows on the JVM and is cut to 32 bits, but an Int has 64 bits here", cut = cut)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun mixed(e: FirFunctionCall) {
        val (top, outer) = largest(e, setOf("xor"))
        if (top !== e) return // once for `a xor b xor c`
        val leaves = ArrayList<FirExpression>()
        fun collect(x: FirExpression) { op(x)?.takeIf { it.name == "xor" }?.let { collect(it.on); it.by?.let(::collect) } ?: leaves.add(x.bare()) }
        collect(e)
        val v = leaves.firstNotNullOfOrNull { x -> op(x)?.takeIf { (it.name == "shl" || it.name == "ushr") && constant(it.by) in 2L..31L && variable(it.on) != null && leaves.any { y -> same(y, it.on) } }?.on } ?: return
        // `ushr k` brings wrong bits into the lower 32 of a negative number, from bit 32 - k on
        val wrong = leaves.mapNotNull { x -> op(x)?.takeIf { it.name == "ushr" }?.let { constant(it.by) } }.filter { it in 1L..31L }.maxOrNull()?.let { 1L shl (32 - it.toInt()) }
        val next = (outer.firstOrNull() as? FirFunctionCall)?.let(::op)
        val fine = if (next?.name == "and") wrong == null || (constant(next.by) ?: 0) < wrong else if (next?.name in DIVISIONS) wrong == null || constant(next?.by) != null else cuts(next)
        if (fine || inHashCode()) return
        /** `h ushr 16` reads the lower 32 bits only: `h shl 32 ushr 48`. */
        fun text(x: FirExpression, right: Boolean = false): String {
            val o = op(x) ?: return shown(x)
            val n = constant(o.by)
            return when {
                o.name == "xor" && o.by != null -> "${text(o.on)} xor ${text(o.by, right = true)}".let { if (right) "($it)" else it }
                o.name == "ushr" && n in 1L..31L -> "(${operand(o.on)} shl 32 ushr ${32 + n!!})"
                else -> operand(x)
            }
        }
        report(e, outer, "'${shown(v)}' is mixed with its own bits, 32 on the JVM, but an Int has 64 bits here", text(e))
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun rotated(e: FirFunctionCall, o: Op) {
        val (a, b) = op(o.on) to op(o.by ?: return)
        val left = listOf(a, b).singleOrNull { it?.name == "shl" } ?: return
        val right = listOf(a, b).singleOrNull { it?.name == "ushr" } ?: return
        val (m, n) = (left.by ?: return) to (right.by ?: return)
        fun rest(x: FirExpression, of: FirExpression) = op(x).let { it?.name == "minus" && constant(it.on) == 32L && same(it.by, of) }
        val (i, j) = constant(m) to constant(n)
        if (!same(left.on, right.on) || !(if (i != null && j != null) i + j == 32L && i > 0 && j > 0 else rest(m, n) || rest(n, m)) || inHashCode()) return
        val x = shown(left.on)
        val (l, r) = "($x shl ${operand(m)})" to if (j != null) "($x shl 32 ushr ${32 + j})" else "($x shl 32 ushr 32 ushr ${operand(n)})"
        val sign = if (o.name == "plus") "+" else o.name
        report(e, around(e).toList(), "This rotates the 32 bits of an Int of the JVM, but an Int has 64 bits here", if (left === a) "$l $sign $r" else "$r $sign $l")
    }

    private fun operand(e: FirExpression) = if (e is FirFunctionCall && e.origin != FirFunctionCallOrigin.Regular) "(${shown(e)})" else shown(e)

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun longHash(e: FirFunctionCall) {
        val x = op(e, StandardClassIds.Long)?.let { op(it.on, StandardClassIds.Long) }?.takeIf { it.name == "xor" } ?: return
        fun half(a: FirExpression?, b: FirExpression?) = a != null && b != null && op(b, StandardClassIds.Long).let { (it?.name == "ushr" || it?.name == "shr") && constant(it.by) == 32L && same(it.on, a) }
        if (!half(x.on, x.by) && !half(x.by, x.on)) return
        val outer = around(e).toList()
        if (cuts((outer.firstOrNull() as? FirFunctionCall)?.let(::op)) || inHashCode()) return
        report(e, outer, "'toInt()' keeps the 64 bits of the Long here, the JVM cuts it to 32")
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun shifted(e: FirFunctionCall, o: Op) {
        val (c, n) = (constant(o.on) ?: return) to (constant(o.by)?.toInt() ?: return)
        val (here, jvm) = when (o.name) {
            "shl" -> (c shl n) to (c.toInt() shl n)
            "shr" -> (c shr n) to (c.toInt() shr n)
            else -> (c ushr n) to (c.toInt() ushr n)
        }
        if (n and 63 < 32 || here == jvm.toLong()) return
        // `shl 32 shr 32` of a constant is the way out
        val next = (around(e).firstOrNull() as? FirFunctionCall)?.let(::op)
        if (o.name == "shl" && next != null && next.on === e && (next.name == "shr" || next.name == "ushr") && (constant(next.by) ?: 0) in 32..63) return
        val x = shown(o.on)
        val long = if (o.on is FirLiteralExpression || op(o.on).let { it?.name == "unaryMinus" && it.on is FirLiteralExpression }) x + "L" else if (o.on is FirPropertyAccessExpression) "$x.toLong()" else "($x).toLong()"
        report(e.source, "'${shown(e)}' is $here here, where an Int has 64 bits, and $jvm on the JVM. Write '$long ${o.name} ${n and 63}' for the first number, or '$jvm' for the second")
    }

    context(context: CheckerContext)
    private fun inHashCode(): Boolean = context.containingElements.any { it is FirNamedFunction && it.name.asString() == "hashCode" && it.valueParameters.isEmpty() && it.isOverride }

    private val SIGNS = mapOf("plus" to "+", "minus" to "-", "times" to "*")

    /** The source of [e] for a message, `...` where it is long. */
    private fun shown(e: FirExpression): String = e.source?.text?.toString()?.takeIf { it.length <= 60 && '\n' !in it } ?: "..."

    /**
     * Reports [e], which stands in [outer], with the way out: [text], what is written for [e], and [cut] behind it. An assignment is written as a whole (`h *= 31` has no
     * expression to put it behind), and parentheses stand around it where the operator around [e] binds more tightly.
     */
    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun report(e: FirExpression, outer: List<FirElement>, problem: String, text: String? = null, cut: String = CUT, rest: String = "") {
        val next = outer.firstOrNull()
        val assignment = (next as? FirVariableAssignment)?.takeIf { it.rValue.bare() === e.bare() }
        val compound = if (e.source?.kind is KtFakeSourceElementKind.DesugaredAugmentedAssign) op(e) else null
        val value = text ?: compound?.let { o -> SIGNS[o.name]?.let { "${shown(o.on)} $it ${o.by?.let(::operand)}" } } ?: shown(e)
        val call = next as? FirFunctionCall
        val nested = next is FirTypeOperatorCall || call != null && (call.origin != FirFunctionCallOrigin.Regular || call.explicitReceiver?.bare() === e.bare())
        val way = "${if (e is FirFunctionCall && e.origin == FirFunctionCallOrigin.Regular && compound == null) value else "($value)"} $cut"
            .let { if (assignment != null) "${shown(assignment.lValue)} = $it" else if (nested) "($it)" else it }
        report(assignment?.source ?: e.source, "$problem. Write '$way' for the number of the JVM$rest")
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun report(at: KtSourceElement?, text: String) = reporter.reportOn(at, GoktWarnings.INT_HAS_64_BITS, text)
}
