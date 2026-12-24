package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import gokotlin.goast.*

/** An already translated operand of a primitive operation. [isConst]: an IR constant (Go may type it from context); [isPure]: constant or plain read. */
class Operand(val expr: GoExpr, val fq: String?, val isConst: Boolean, val isPure: Boolean)

sealed interface OpResult {
    class Ok(val expr: GoExpr) : OpResult
    class Fail(val message: String) : OpResult
}

/**
 * S1-01: members of the Kotlin primitives (`Int.plus(Long)`, `Long.ushr(n)`, `Int.toLong()`, `Char.code`, ...) -> Go expressions.
 *
 * Go has no implicit numeric conversion, but Kotlin's promoted overloads (`Int + Long`, `Byte + Byte`) are real calls whose
 * result type is known, so each operand is converted to the *result* type of the call unless it already has it or is an
 * IR constant (an untyped Go constant adapts by itself).
 */
object Operators {
    /** P-07: the unsigned integers (D3), narrowest first. Their literals are the IR constants of the signed type of the same width. */
    val UNSIGNED: Set<String> = linkedSetOf("kotlin.UByte", "kotlin.UShort", "kotlin.UInt", "kotlin.ULong")
    val NUMERIC: Set<String> = linkedSetOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long", "kotlin.Float", "kotlin.Double") + UNSIGNED
    /** The decimal text of the unsigned number that the IR constant [v] of a signed type holds (`200u` is the Byte -56). */
    fun unsignedText(v: Number): String {
        val bits = when (v) { is Byte -> v.toLong() and 0xFF; is Short -> v.toLong() and 0xFFFF; is Int -> v.toLong() and 0xFFFFFFFFL; else -> v.toLong() }
        return java.lang.Long.toUnsignedString(bits)
    }

    val OWNERS: Set<String> = NUMERIC + setOf("kotlin.Char", "kotlin.Boolean")

    private val ARITH: Map<String, String> = linkedMapOf("plus" to "+", "minus" to "-", "times" to "*", "div" to "/", "rem" to "%")
    private val BITWISE: Map<String, String> = linkedMapOf("and" to "&", "or" to "|", "xor" to "^")
    private val CONVERSIONS: Map<String, String> = linkedMapOf(
        "toByte" to "kotlin.Byte", "toShort" to "kotlin.Short", "toInt" to "kotlin.Int", "toLong" to "kotlin.Long",
        "toFloat" to "kotlin.Float", "toDouble" to "kotlin.Double", "toChar" to "kotlin.Char",
        "toUByte" to "kotlin.UByte", "toUShort" to "kotlin.UShort", "toUInt" to "kotlin.UInt", "toULong" to "kotlin.ULong",
    )
    private const val CHAR = "kotlin.Char"

    /** The rt helper of `hashCode()` of each primitive (rt/hash.go): Kotlin's hash of the value, not an identity (D21). */
    private val HASH: Map<String, String> = linkedMapOf(
        "kotlin.Int" to "HashInt", "kotlin.Long" to "HashLong", "kotlin.Short" to "HashInt", "kotlin.Byte" to "HashInt", "kotlin.Char" to "HashChar",
        "kotlin.Boolean" to "HashBool",
        "kotlin.UInt" to "HashUInt", "kotlin.ULong" to "HashULong", "kotlin.UShort" to "HashUInt", "kotlin.UByte" to "HashUInt", "kotlin.Double" to "HashDouble", "kotlin.Float" to "HashFloat", "kotlin.String" to "HashString",
    )

    /** The rt helper of the hash of the primitive [owner] (P-472, `rt.HashPtr(x, rt.HashInt)`). */
    fun hashHelper(owner: String): String = HASH.getValue(owner)

    /**
     * `-0.0`, which a Go constant cannot be (constants have no sign of zero): `math.Copysign(0, -1)`, a float32 for a Float (S3-25).
     */
    fun negativeZero(resultFq: String?, pos: SourcePos?, imports: ImportRegistry): GoExpr {
        val zero = Call(Selector(Ident(imports.use("math")), "Copysign"), listOf(BasicLit(LitKind.INT, "0", pos), Unary("-", BasicLit(LitKind.INT, "1", pos), pos)), pos = pos)
        return if (resultFq == "kotlin.Float") Conversion(GoType.Named(null, "float32"), zero, pos) else zero
    }

    fun member(owner: String, name: String, resultFq: String?, args: List<Operand>, pos: SourcePos?, imports: ImportRegistry): OpResult {
        val recv = args[0]
        val other = args.getOrNull(1)
        fun ok(e: GoExpr) = OpResult.Ok(e)
        fun fail(what: String = "$owner.$name") = OpResult.Fail("operator $what is not supported on ${args.joinToString { it.fq ?: "?" }}")
        if (name in CONVERSIONS) {
            val target = CONVERSIONS.getValue(name)
            if (owner == target) return ok(recv.expr)
            // Q38: `Double.toInt()` / `toLong()` saturate and map NaN to 0 (rt.DoubleToInt / DoubleToLong); a constant is folded by the caller
            if ((owner == "kotlin.Double" || owner == "kotlin.Float") && (target == "kotlin.Int" || target == "kotlin.Long") && !recv.isConst) {
                val arg = if (owner == "kotlin.Float") Conversion(GoType.Named(null, "float64"), recv.expr, pos) else recv.expr
                return ok(Call(Selector(Ident(imports.use(Templates.RT)), if (target == "kotlin.Int") "DoubleToInt" else "DoubleToLong"), listOf(arg), pos = pos))
            }
            // P-406 (Q827): `Double.toByte()` / `toShort()` are `toInt().toByte()` / `toInt().toShort()`: the saturating toInt, then the low bits (a plain Go
            // conversion of NaN or of an out of range value is implementation defined)
            if ((owner == "kotlin.Double" || owner == "kotlin.Float") && (target == "kotlin.Byte" || target == "kotlin.Short") && !recv.isConst) {
                val arg = if (owner == "kotlin.Float") Conversion(GoType.Named(null, "float64"), recv.expr, pos) else recv.expr
                return ok(Conversion(go(target) ?: return fail(), Call(Selector(Ident(imports.use(Templates.RT)), "DoubleToInt"), listOf(arg), pos = pos), pos))
            }
            // P-07: `Double.toUInt()` / `toULong()` saturate like `toInt()` (rt.DoubleToULong); `toUByte()` / `toUShort()` go through the Int
            if ((owner == "kotlin.Double" || owner == "kotlin.Float") && target in UNSIGNED && !recv.isConst) {
                val arg = if (owner == "kotlin.Float") Conversion(GoType.Named(null, "float64"), recv.expr, pos) else recv.expr
                val unsignedWide = target == "kotlin.UInt" || target == "kotlin.ULong"
                val helper = Call(Selector(Ident(imports.use(Templates.RT)), if (unsignedWide) "DoubleToULong" else "DoubleToInt"), listOf(arg), pos = pos)
                return ok(if (target == "kotlin.ULong") helper else Conversion(go(target) ?: return fail(), helper, pos))
            }
            val conv = conversion(target, recv, pos) ?: return fail()
            return ok(conv)
        }
        // S3-02: `x.hashCode()` of a primitive (the generated hashCode of a data class) is the rt helper of its Kotlin hash
        if (name == "hashCode" && other == null) {
            val helper = HASH[owner] ?: return fail()
            // a Short or Byte is a narrower Go integer: the helper takes the int it widens to (Kotlin hashes it as an Int)
            val arg = when (owner) {
                "kotlin.Short", "kotlin.Byte" -> Conversion(GoType.Named(null, "int"), recv.expr, pos)
                "kotlin.UShort", "kotlin.UByte" -> Conversion(GoType.Named(null, "uint"), recv.expr, pos)
                else -> recv.expr
            }
            return ok(Call(Selector(Ident(imports.use(Templates.RT)), helper), listOf(arg), pos = pos))
        }
        // `x.toString()` of a primitive is the conversion of a string template (`"$x"`)
        if (name == "toString" && other == null) return Templates.toStringExpr(owner, recv.expr, pos, imports)?.let { ok(it) } ?: fail()
        // Q205: an explicit `a.compareTo(b)` is the Go `cmp.Compare` (-1, 0, 1), `rt.CompareStrings` for a String (the JVM difference); a Double / Float follows Kotlin's order (rt.Compare)
        if (name == "compareTo" && other != null && owner != "kotlin.Boolean") return compareCall(owner, recv, other, pos, imports)?.let { ok(it) } ?: fail()
        if (owner == "kotlin.Boolean") return boolean(name, recv, other, pos)?.let { ok(it) } ?: fail()
        if (resultFq == null) return fail()
        if (owner == CHAR) {
            return when {
                name == "<get-code>" -> ok(Conversion(go("kotlin.Int") ?: return fail(), recv.expr, pos))
                name == "plus" && other != null -> ok(Binary("+", recv.expr, convTo(other, CHAR, pos) ?: return fail(), pos))
                name == "minus" && other != null && resultFq == "kotlin.Int" -> ok(Conversion(go("kotlin.Int") ?: return fail(), Binary("-", recv.expr, other.expr, pos), pos))
                name == "minus" && other != null -> ok(Binary("-", recv.expr, convTo(other, CHAR, pos) ?: return fail(), pos))
                name == "inc" -> ok(Binary("+", recv.expr, BasicLit.int(1, pos), pos))
                name == "dec" -> ok(Binary("-", recv.expr, BasicLit.int(1, pos), pos))
                else -> fail()
            }
        }
        if (owner !in NUMERIC) return fail()
        val isFloat = owner == "kotlin.Float" || owner == "kotlin.Double"
        when {
            name in ARITH && other != null -> {
                val l = convTo(recv, resultFq, pos) ?: return fail()
                val r = convTo(other, resultFq, pos) ?: return fail()
                if (name == "rem" && resultFq in setOf("kotlin.Float", "kotlin.Double")) {
                    val math = imports.use("math")
                    val mod = Call(Selector(Ident(math), "Mod"), listOf(convTo(recv, "kotlin.Double", pos) ?: return fail(), convTo(other, "kotlin.Double", pos) ?: return fail()), pos = pos)
                    return ok(if (resultFq == "kotlin.Float") Conversion(go(resultFq) ?: return fail(), mod, pos) else mod)
                }
                if (name != "rem" && (resultFq == "kotlin.Double" || resultFq == "kotlin.Float")) foldFloat(name, resultFq, recv, other, pos, imports)?.let { return ok(it) }
                if ((name == "div" || name == "rem") && other.isConst) divByConstZero(name, resultFq, recv, other, l, r, pos, imports)?.let { return ok(it) }
                return ok(Binary(ARITH.getValue(name), l, r, pos))
            }
            name == "unaryMinus" -> {
                val x = convTo(recv, resultFq, pos) ?: return fail()
                // `-0.0` of a literal: a Go constant has no sign of zero, so the literal `-0.0` is `+0.0` (S3-25)
                if (x is BasicLit && x.kind == LitKind.FLOAT && x.value.toDoubleOrNull() == 0.0) return ok(negativeZero(resultFq, pos, imports))
                return ok(Unary("-", x, pos))
            }
            name == "unaryPlus" -> return ok(convTo(recv, resultFq, pos) ?: return fail())
            name == "inc" -> return ok(Binary("+", recv.expr, BasicLit.int(1, pos), pos))
            name == "dec" -> return ok(Binary("-", recv.expr, BasicLit.int(1, pos), pos))
            isFloat -> return fail()
        }
        // Int / Long only from here on
        when {
            name in BITWISE && other != null -> return ok(Binary(BITWISE.getValue(name), recv.expr, other.expr, pos))
            name == "inv" -> return ok(Unary("^", recv.expr, pos))
            (name == "shl" || name == "shr") && other != null && owner != "kotlin.UByte" && owner != "kotlin.UShort" -> {
                // `1L shl n` with a variable count: the constant would take its type from the context, so type it
                val left = if (recv.isConst && owner != "kotlin.Int" && (!other.isConst || owner in UNSIGNED)) Conversion(go(owner) ?: return fail(), recv.expr, pos) else recv.expr
                return ok(Binary(if (name == "shl") "<<" else ">>", left, shiftCount(other, pos), pos))
            }
            name == "ushr" && other != null && owner !in UNSIGNED -> {
                val unsigned = GoType.Named(null, if (owner == "kotlin.Int") "uint" else "uint64")
                return ok(Conversion(go(owner) ?: return fail(), Binary(">>", Conversion(unsigned, recv.expr, pos), shiftCount(other, pos), pos), pos))
            }
        }
        return fail()
    }

    /**
     * Q37: arithmetic on two floating point literals, where Go's constant evaluation (exact, arbitrary precision) differs from Kotlin's
     * IEEE arithmetic: `0.1 + 0.2` is `0.3` in Go and `0.30000000000000004` in Kotlin, `1e308 * 10` is a Go compile error and
     * `Infinity` in Kotlin. Only then the result is computed here and printed as one literal (or `math.Inf` / `math.NaN`); a constant
     * expression that both evaluate alike stays as written. A nested constant expression is not looked into (its operand is not a literal).
     */
    private fun foldFloat(name: String, resultFq: String, l: Operand, r: Operand, pos: SourcePos?, imports: ImportRegistry): GoExpr? {
        val float = resultFq == "kotlin.Float"
        val a = constNumber(l.expr) ?: return null
        val b = constNumber(r.expr) ?: return null
        val exactA = exactDecimal(l.expr) ?: return null
        val exactB = exactDecimal(r.expr) ?: return null
        val exact = when (name) {
            "plus" -> exactA.add(exactB)
            "minus" -> exactA.subtract(exactB)
            "times" -> exactA.multiply(exactB)
            "div" -> if (b == 0.0) return null else exactA.divide(exactB, java.math.MathContext(80))
            else -> return null
        }
        val text: String
        val value: Double
        if (float) {
            val fa = a.toFloat(); val fb = b.toFloat()
            val f = when (name) { "plus" -> fa + fb; "minus" -> fa - fb; "times" -> fa * fb; else -> fa / fb }
            if (f.isFinite() && exact.toFloat() == f) return null
            value = f.toDouble(); text = f.toString()
        } else {
            val d = when (name) { "plus" -> a + b; "minus" -> a - b; "times" -> a * b; else -> a / b }
            if (d.isFinite() && exact.toDouble() == d) return null
            value = d; text = d.toString()
        }
        val out: GoExpr = when {
            value.isNaN() -> Call(Selector(Ident(imports.use("math")), "NaN"), emptyList(), pos = pos)
            value.isInfinite() -> Call(Selector(Ident(imports.use("math")), "Inf"), listOf(if (value > 0) BasicLit.int(1, pos) else Unary("-", BasicLit.int(1, pos), pos)), pos = pos)
            value == 0.0 && 1 / value < 0 -> return negativeZero(resultFq, pos, imports)
            value < 0 -> Unary("-", BasicLit(LitKind.FLOAT, text.removePrefix("-"), pos), pos)
            else -> BasicLit(LitKind.FLOAT, text, pos)
        }
        return if (value.isInfinite() || value.isNaN()) (if (float) Conversion(GoType.Named(null, "float32"), out, pos) else out) else out
    }

    private fun exactDecimal(e: GoExpr): java.math.BigDecimal? {
        if (e is Unary && e.op == "-") return exactDecimal(e.x)?.negate()
        return (e as? BasicLit)?.takeIf { it.kind == LitKind.INT || it.kind == LitKind.FLOAT }?.value?.toBigDecimalOrNull()
    }

    private fun constNumber(e: GoExpr): Double? {
        if (e is Unary && e.op == "-") return constNumber(e.x)?.let { -it }
        return (e as? BasicLit)?.takeIf { it.kind == LitKind.INT || it.kind == LitKind.FLOAT }?.value?.toDoubleOrNull()
    }

    /**
     * Q37: a division by the constant zero. Go rejects `n / 0` for an integer at compile time, Kotlin throws `ArithmeticException` at run
     * time: the divisor becomes `rt.ZeroDivisor()`, so Go's own run time error ("integer divide by zero") is the one S4-03 turns into the
     * exception. A floating point division of a constant by zero is an Infinity or NaN in Kotlin and a Go constant error: it is folded
     * to `math.Inf(+-1)` / `math.NaN()` (a Float keeps its type); `x / 0.0` of a variable is valid Go and left alone.
     */
    private fun divByConstZero(name: String, resultFq: String, recv: Operand, other: Operand, l: GoExpr, r: GoExpr, pos: SourcePos?, imports: ImportRegistry): GoExpr? {
        val divisor = constNumber(other.expr)?.takeIf { it == 0.0 } ?: return null
        if (resultFq == "kotlin.Float" || resultFq == "kotlin.Double") {
            if (name != "div") return null
            val dividend = constNumber(recv.expr) ?: return null // a literal, possibly negated (`-1.0` is a call of unaryMinus)
            val math = Ident(imports.use("math"))
            val value: GoExpr = when {
                dividend > 0 -> Call(Selector(math, "Inf"), listOf(BasicLit.int(1, pos)), pos = pos)
                dividend < 0 -> Call(Selector(math, "Inf"), listOf(Unary("-", BasicLit.int(1, pos), pos)), pos = pos)
                else -> Call(Selector(math, "NaN"), emptyList(), pos = pos)
            }
            return if (resultFq == "kotlin.Float") Conversion(GoType.Named(null, "float32"), value, pos) else value
        }
        if (divisor != 0.0) return null
        val zero = Call(Selector(Ident(imports.use(Templates.RT)), "ZeroDivisor"), emptyList(), pos = pos)
        return Binary(ARITH.getValue(name), l, if (resultFq == "kotlin.Int") zero else Conversion(go(resultFq) ?: return null, zero, pos), pos)
    }

    /**
     * Q38: Kotlin masks a shift count to the type width, and `Int` and `Long` are both 64 bit here (D1): `n & 63`. A constant count
     * in 0..63 stays as written (plain `x << 3`); another constant is masked at compile time; a variable count is masked in Go
     * (which also keeps a negative count from panicking).
     */
    private fun shiftCount(n: Operand, pos: SourcePos?): GoExpr {
        val e = n.expr
        val neg = e is Unary && e.op == "-"
        val lit = (if (neg) e.x else e) as? BasicLit
        if (n.isConst && lit != null && lit.kind == LitKind.INT) {
            val v = lit.value.toLongOrNull()?.let { if (neg) -it else it }
            if (v != null) return if (v in 0..63) n.expr else BasicLit.int(v and 63, pos)
        }
        return Binary("&", n.expr, BasicLit.int(63, pos), pos)
    }

    private fun compareCall(owner: String, l: Operand, r: Operand, pos: SourcePos?, imports: ImportRegistry): GoExpr? {
        if (owner == "kotlin.String") return Call(Selector(Ident(imports.use(Templates.RT)), "CompareStrings"), listOf(l.expr, r.expr), pos = pos)
        val wide = wider(l, r) ?: return null
        val a = convTo(l, wide, pos) ?: return null
        val b = convTo(r, wide, pos) ?: return null
        // Byte, Short and Char of both sides compare as the JVM does (`Character.compare`): the difference, not -1/0/1
        if (l.fq == r.fq && (wide == CHAR || wide == "kotlin.Byte" || wide == "kotlin.Short")) {
            val int = go("kotlin.Int") ?: return null
            return Binary("-", Conversion(int, l.expr, pos), Conversion(int, r.expr, pos), pos)
        }
        if (wide == "kotlin.Double") return Call(Selector(Ident(imports.use(Templates.RT)), "Compare"), listOf(a, b), pos = pos)
        if (wide == "kotlin.Float") {
            val d = go("kotlin.Double") ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "Compare"), listOf(Conversion(d, a, pos), Conversion(d, b, pos)), pos = pos)
        }
        return Call(Selector(Ident(imports.use("cmp")), "Compare"), listOf(a, b), pos = pos)
    }

    private val RANK = listOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long", "kotlin.Float", "kotlin.Double")
    private val UNSIGNED_RANK = UNSIGNED.toList()

    /** The type that two operands meet in: their own when equal, else the wider of two signed (or two unsigned) numbers; a signed and an unsigned one never meet (a frontend error). */
    private fun wider(l: Operand, r: Operand): String? = when {
        l.fq == r.fq -> l.fq
        l.fq in RANK && r.fq in RANK -> if (RANK.indexOf(l.fq) >= RANK.indexOf(r.fq)) l.fq else r.fq
        l.fq in UNSIGNED_RANK && r.fq in UNSIGNED_RANK -> if (UNSIGNED_RANK.indexOf(l.fq) >= UNSIGNED_RANK.indexOf(r.fq)) l.fq else r.fq
        else -> null
    }

    /**
     * `a.compareTo(b) <op> 0` as the Go comparison `a <op> b`; operands of different numeric types meet in the wider one. P-408: with [imports] (an
     * explicit `compareTo`, not the operator `a < b`) a `Double` / `Float` keeps Kotlin's total order, `rt.Compare(a, b) <op> 0` (NaN greatest and equal to
     * itself, -0.0 < 0.0), which Go's operators on floats are not; integers and `Char` order the same either way and stay `a <op> b`.
     */
    fun compare(op: String, l: Operand, r: Operand, pos: SourcePos?, imports: ImportRegistry? = null): GoExpr? {
        val wide = wider(l, r) ?: return null
        if (imports != null && (wide == "kotlin.Double" || wide == "kotlin.Float")) return Binary(op, compareCall(wide, l, r, pos, imports) ?: return null, BasicLit.int(0, pos), pos)
        return Binary(op, convTo(l, wide, pos) ?: return null, convTo(r, wide, pos) ?: return null, pos)
    }

    private fun boolean(name: String, l: Operand, r: Operand?, pos: SourcePos?): GoExpr? {
        if (r == null) return null
        return when (name) {
            "xor" -> Binary("!=", l.expr, r.expr, pos)
            // Kotlin's non-short-circuit and/or evaluate both sides; Go's && and || do not, so only when the right side has no effect
            "and" -> if (r.isPure) Binary("&&", l.expr, r.expr, pos) else null
            "or" -> if (r.isPure) Binary("||", l.expr, r.expr, pos) else null
            else -> null
        }
    }

    private fun go(fq: String): GoType? = TypeMapper.mapFq(fq)

    private fun conversion(target: String, x: Operand, pos: SourcePos?): GoExpr? = go(target)?.let { Conversion(it, x.expr, pos) }

    /** [x] as a value of Kotlin type [target]: unchanged when it already is one or is a constant, else a Go conversion. */
    private fun convTo(x: Operand, target: String, pos: SourcePos?): GoExpr? =
        if (x.fq == target || x.isConst) x.expr else conversion(target, x, pos)
}

/** Whether a Go expression has a type of its own (`x := e` keeps the Kotlin type) or is an untyped constant that defaults (`x := 1`). */
object GoTyping {
    fun isTyped(e: GoExpr): Boolean = when (e) {
        is BasicLit -> false
        is Ident -> e.name != "nil" // untyped nil (`var cur: Shape? = null`) needs its type
        is Paren -> isTyped(e.x)
        is Unary -> isTyped(e.x)
        is Binary -> when (e.op) {
            "==", "!=", "<", "<=", ">", ">=", "&&", "||" -> true
            "<<", ">>" -> isTyped(e.l)
            else -> isTyped(e.l) || isTyped(e.r)
        }
        else -> true
    }
}
