package gokotlin.frontend

import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.fir.FirEvaluatorResult
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.utils.evaluatedInitializer
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.expressions.FirBooleanOperatorExpression
import org.jetbrains.kotlin.fir.expressions.FirComparisonExpression
import org.jetbrains.kotlin.fir.expressions.FirEqualityOperatorCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirOperation
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirStringConcatenationCall
import org.jetbrains.kotlin.contracts.description.LogicOperationKind
import org.jetbrains.kotlin.fir.expressions.UnresolvedExpressionTypeAccess
import org.jetbrains.kotlin.fir.expressions.builder.buildLiteralExpression
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.resultOrNull
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.types.ConeIntegerLiteralType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.ConstantValueKind

/** A value of the 64-bit mini evaluator (S0-09a). `Int` and `Long` are both a Kotlin `Long` here: D1 makes `Int` 64 bit. */
internal sealed interface ConstValue {
    enum class Kind { BYTE, SHORT, INT, LONG, CHAR }

    data class Integral(val kind: Kind, val v: Long) : ConstValue
    data class Str(val v: String) : ConstValue
    data class Bool(val v: Boolean) : ConstValue
}

/** A const expression that cannot be given 64-bit `Int` semantics (reported by [IntConstRewriter] as an error, S0-09b). */
internal class ConstProblem(val file: KtSourceFile?, val offset: Int, val message: String)

/**
 * S0-09a/b. The frontend folds `const val` initializers with the JVM's 32-bit `Int` semantics (`FirExpressionEvaluator`, no flag,
 * Q21), but D1 makes `Int` 64 bit. After FIR resolution and before fir2ir, every `const val` is re-evaluated here from the
 * original FIR `initializer` and the result replaces `evaluatedInitializer`; fir2ir builds the field constant and inlines it into
 * every use from there (`ConstInliner`), so uses see the 64-bit value. A 64-bit value that does not fit a 32-bit `Int` becomes an
 * `Int`-typed literal of kind `Long` (the IR constant then has kind Long, type Int, which the backend prints as a plain number).
 *
 * Whatever the evaluator does not know falls back to the guard (S0-09b): if the expression contains a call that is typed
 * `Int`/`Short`/`Byte` (so the frontend may have folded it with 32-bit arithmetic) it is an error with a source position, else
 * the frontend result is kept (it cannot involve 32-bit arithmetic).
 */
@OptIn(DirectDeclarationsAccess::class, SymbolInternals::class)
internal class IntConstRewriter {
    private val memo = HashMap<FirPropertySymbol, ConstValue?>()
    private val inProgress = HashSet<FirPropertySymbol>()
    private val problems = ArrayList<ConstProblem>()

    fun run(files: List<FirFile>): List<ConstProblem> {
        for (file in files) for (d in file.declarations) visitDeclaration(file, d)
        return problems
    }

    private fun visitDeclaration(file: FirFile, d: Any) {
        when (d) {
            is FirProperty -> if (d.isConst) rewrite(file, d)
            is FirRegularClass -> for (m in d.declarations) visitDeclaration(file, m)
        }
    }

    private fun rewrite(file: FirFile, p: FirProperty) {
        val evaluated = p.evaluatedInitializer?.resultOrNull<FirLiteralExpression>() ?: return // the frontend reported the error
        val init = p.initializer ?: return
        val value = valueOf(p.symbol)
        if (value == null) {
            val risky = IntConstGuard.firstInt32Call(init)
            if (risky != null) {
                problems += ConstProblem(
                    file.sourceFile, risky.source?.startOffset ?: init.source?.startOffset ?: 0,
                    "constant expression cannot be evaluated with 64-bit Int semantics (D1): the compiler would fold it with 32-bit Int; " +
                        "use a non-const val or a simpler expression",
                )
            }
            return
        }
        val type = evaluated.resolvedType
        val cls = type.classId
        when {
            value is ConstValue.Str && cls == StandardClassIds.String && evaluated.value != value.v ->
                p.evaluatedInitializer = FirEvaluatorResult.Evaluated(buildLiteralExpression(evaluated.source, ConstantValueKind.String, value.v, setType = true))
            value is ConstValue.Integral && (cls == StandardClassIds.Int || cls == StandardClassIds.Long) && (evaluated.value as? Number)?.toLong() != value.v -> {
                val lit = buildLiteralExpression(evaluated.source, ConstantValueKind.Long, value.v, setType = true)
                lit.replaceConeTypeOrNull(type)
                p.evaluatedInitializer = FirEvaluatorResult.Evaluated(lit)
            }
        }
    }

    private fun valueOf(sym: FirPropertySymbol): ConstValue? {
        if (sym in memo) return memo[sym]
        if (!inProgress.add(sym)) return null
        val init = sym.fir.initializer
        val v = if (sym.fir.isConst && init != null) eval(init) else null
        inProgress.remove(sym)
        memo[sym] = v
        return v
    }

    @OptIn(UnresolvedExpressionTypeAccess::class)
    private fun eval(e: FirExpression): ConstValue? = when (e) {
        is FirLiteralExpression -> literal(e)
        is FirStringConcatenationCall -> {
            val sb = StringBuilder()
            var ok = true
            for (a in e.argumentList.arguments) {
                val s = eval(a)?.let(::asString)
                if (s == null) { ok = false; break }
                sb.append(s)
            }
            if (ok) ConstValue.Str(sb.toString()) else null
        }
        is FirPropertyAccessExpression -> {
            val sym = e.calleeReference.toResolvedCallableSymbol()
            when {
                sym is FirPropertySymbol && sym.isConst -> valueOf(sym)
                sym is FirPropertySymbol && sym.name.asString() == "code" && sym.callableId?.classId == StandardClassIds.Char ->
                    (e.explicitReceiver?.let(::eval) as? ConstValue.Integral)?.let { ConstValue.Integral(ConstValue.Kind.INT, it.v) }
                else -> null
            }
        }
        is FirFunctionCall -> call(e)
        is FirEqualityOperatorCall -> {
            val args = e.argumentList.arguments.map { eval(it) ?: return null }
            if (args.size != 2) null else when (e.operation) {
                FirOperation.EQ -> equal(args[0], args[1])?.let(ConstValue::Bool)
                FirOperation.NOT_EQ -> equal(args[0], args[1])?.let { ConstValue.Bool(!it) }
                else -> null
            }
        }
        is FirComparisonExpression -> {
            val c = e.compareToCall
            val l = c.explicitReceiver?.let(::eval) as? ConstValue.Integral
            val r = c.argumentList.arguments.singleOrNull()?.let(::eval) as? ConstValue.Integral
            if (l == null || r == null) null else {
                val cmp = l.v.compareTo(r.v)
                when (e.operation) {
                    FirOperation.LT -> ConstValue.Bool(cmp < 0)
                    FirOperation.LT_EQ -> ConstValue.Bool(cmp <= 0)
                    FirOperation.GT -> ConstValue.Bool(cmp > 0)
                    FirOperation.GT_EQ -> ConstValue.Bool(cmp >= 0)
                    else -> null
                }
            }
        }
        is FirBooleanOperatorExpression -> {
            val l = (eval(e.leftOperand) as? ConstValue.Bool)?.v
            val r = (eval(e.rightOperand) as? ConstValue.Bool)?.v
            if (l == null || r == null) null else ConstValue.Bool(if (e.kind == LogicOperationKind.AND) l && r else l || r)
        }
        else -> null
    }

    private fun equal(a: ConstValue, b: ConstValue): Boolean? = when {
        a is ConstValue.Integral && b is ConstValue.Integral -> a.v == b.v
        a is ConstValue.Str && b is ConstValue.Str -> a.v == b.v
        a is ConstValue.Bool && b is ConstValue.Bool -> a.v == b.v
        else -> null
    }

    private fun asString(v: ConstValue): String = when (v) {
        is ConstValue.Str -> v.v
        is ConstValue.Bool -> v.v.toString()
        is ConstValue.Integral -> if (v.kind == ConstValue.Kind.CHAR) String(Character.toChars(v.v.toInt())) else v.v.toString()
    }

    private fun literal(e: FirLiteralExpression): ConstValue? {
        val v = e.value
        return when (e.kind) {
            ConstantValueKind.Int -> ConstValue.Integral(ConstValue.Kind.INT, (v as Number).toLong())
            ConstantValueKind.Long -> ConstValue.Integral(ConstValue.Kind.LONG, (v as Number).toLong())
            ConstantValueKind.Byte -> ConstValue.Integral(ConstValue.Kind.BYTE, (v as Number).toLong())
            ConstantValueKind.Short -> ConstValue.Integral(ConstValue.Kind.SHORT, (v as Number).toLong())
            ConstantValueKind.Char -> ConstValue.Integral(ConstValue.Kind.CHAR, (v as Char).code.toLong())
            ConstantValueKind.String -> ConstValue.Str(v as String)
            ConstantValueKind.Boolean -> ConstValue.Bool(v as Boolean)
            ConstantValueKind.IntegerLiteral -> {
                val approx = (e.resolvedType as? ConeIntegerLiteralType)?.getApproximatedType()?.classId
                ConstValue.Integral(if (approx == StandardClassIds.Long) ConstValue.Kind.LONG else ConstValue.Kind.INT, (v as Number).toLong())
            }
            else -> null // Double, Float, unsigned, null
        }
    }

    private fun kindOf(type: ClassId?): ConstValue.Kind? = when (type) {
        StandardClassIds.Byte -> ConstValue.Kind.BYTE
        StandardClassIds.Short -> ConstValue.Kind.SHORT
        StandardClassIds.Int -> ConstValue.Kind.INT
        StandardClassIds.Long -> ConstValue.Kind.LONG
        StandardClassIds.Char -> ConstValue.Kind.CHAR
        else -> null
    }

    private fun call(e: FirFunctionCall): ConstValue? {
        val sym = e.calleeReference.toResolvedCallableSymbol() ?: return null
        val owner = sym.callableId?.classId
        val name = sym.name.asString()
        val recv = e.explicitReceiver?.let { eval(it) ?: return null }
        val args = e.argumentList.arguments.map { eval(it) ?: return null }
        if (recv is ConstValue.Str) return when {
            name == "plus" && args.size == 1 -> ConstValue.Str(recv.v + asString(args[0]))
            else -> null
        }
        if (recv is ConstValue.Bool) return when {
            name == "not" && args.isEmpty() -> ConstValue.Bool(!recv.v)
            else -> null
        }
        if (recv !is ConstValue.Integral || kindOf(owner) == null) return null
        val resultKind = kindOf(e.resolvedType.classId)
        val a = recv.v
        if (args.isEmpty()) {
            return when (name) {
                "unaryMinus" -> intResult(resultKind, -a)
                "unaryPlus" -> intResult(resultKind, a)
                "inv" -> intResult(resultKind, a.inv())
                // Int is 64 bit (D1): Long.toInt() and Int.toLong() keep the value, Byte/Short wrap as in Kotlin
                "toInt" -> ConstValue.Integral(ConstValue.Kind.INT, a)
                "toLong" -> ConstValue.Integral(ConstValue.Kind.LONG, a)
                "toByte" -> ConstValue.Integral(ConstValue.Kind.BYTE, a.toByte().toLong())
                "toShort" -> ConstValue.Integral(ConstValue.Kind.SHORT, a.toShort().toLong())
                else -> null
            }
        }
        val b = (args.singleOrNull() as? ConstValue.Integral)?.v ?: return null
        if (resultKind != ConstValue.Kind.INT && resultKind != ConstValue.Kind.LONG) return null
        return when (name) {
            "plus" -> intResult(resultKind, a + b)
            "minus" -> intResult(resultKind, a - b)
            "times" -> intResult(resultKind, a * b)
            "div" -> if (b == 0L) null else intResult(resultKind, if (b == -1L) -a else a / b)
            "rem" -> if (b == 0L) null else intResult(resultKind, if (b == -1L) 0 else a % b)
            "and" -> intResult(resultKind, a and b)
            "or" -> intResult(resultKind, a or b)
            "xor" -> intResult(resultKind, a xor b)
            // the Go shift (the backend emits `<<`, `>>`): a count of 64 or more shifts everything out, a negative count panics
            "shl" -> if (b < 0) null else intResult(resultKind, if (b >= 64) 0 else a shl b.toInt())
            "shr" -> if (b < 0) null else intResult(resultKind, if (b >= 64) (if (a < 0) -1 else 0) else a shr b.toInt())
            "ushr" -> if (b < 0) null else intResult(resultKind, if (b >= 64) 0 else a ushr b.toInt())
            else -> null
        }
    }

    private fun intResult(kind: ConstValue.Kind?, v: Long): ConstValue? = kind?.let { ConstValue.Integral(it, v) }
}
