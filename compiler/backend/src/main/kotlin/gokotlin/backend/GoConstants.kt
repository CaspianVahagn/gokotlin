package gokotlin.backend

import gokotlin.backend.codegen.Operators
import gokotlin.backend.codegen.Templates
import gokotlin.backend.lower.radixLiteral
import gokotlin.goast.BasicLit
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import java.math.BigDecimal
import java.math.BigInteger

/**
 * P-479: Go evaluates a constant expression exactly and rejects what does not fit its type, a division by zero and an index or slice bound
 * that is negative or out of order; Kotlin wraps, rounds after each step and throws at run time. This is the one place that knows both:
 * which IR expression is a Go constant in the generated code (a literal, a `const val`, operators and conversions over those; P-831: Go's builtins `max` and
 * `min` over those, and the text of a template or a `+`) and what Kotlin's value of it is. [folded] says that Go would not compute that value, so the value is
 * written instead of the expression.
 *
 * A Go constant is not always a constant of Kotlin: `maxOf(1, 2)` is a call there. What depends on Kotlin's rule asks [isKotlinConstant] too.
 */
object GoConstants {
    /**
     * The value of a Go constant expression. [value]: a [BigInteger] (integers, `Char`), a [Double] (`Double`, `Float`) or a [String]; [exact]: for a
     * floating point value, the value that Go's exact constant arithmetic gives the expression as it is written; [typed]: a floating point expression with the name of a
     * typed constant in it. Go rounds a typed constant after every step, as Kotlin does, so what is made of it is Kotlin's value as written.
     */
    class Const(val fq: String, val value: Any, val exact: BigDecimal? = null, val typed: Boolean = false) {
        val int: BigInteger? get() = value as? BigInteger
        val isZero: Boolean get() = int?.signum() == 0 || (value as? Double) == 0.0
        val isFloat: Boolean get() = value is Double
    }

    private val WIDTH: Map<String, Pair<Int, Boolean>> = linkedMapOf(
        "kotlin.Byte" to (8 to true), "kotlin.Short" to (16 to true), "kotlin.Int" to (64 to true), "kotlin.Long" to (64 to true), "kotlin.Char" to (32 to true),
        // P-07: `UInt` is 64 bit as `ULong`
        "kotlin.UByte" to (8 to false), "kotlin.UShort" to (16 to false), "kotlin.UInt" to (64 to false), "kotlin.ULong" to (64 to false),
    )
    private val GO_MATH: Map<String, String> = linkedMapOf(
        "PI" to "3.14159265358979323846264338327950288419716939937510582097494459", "E" to "2.71828182845904523536028747135266249775724709369995957496696763",
    )
    private fun parentName(p: IrDeclarationParent): String? = (p as? IrPackageFragment)?.packageFqName?.asString()
    private val CONVERSIONS = setOf("toByte", "toShort", "toInt", "toLong", "toChar", "toUByte", "toUShort", "toUInt", "toULong", "toFloat", "toDouble")

    /** The low bits of [v] as a number of the integer type [fq] (two's complement), or null when [fq] is no integer type. */
    fun wrap(v: BigInteger, fq: String): BigInteger? {
        val (bits, signed) = WIDTH[fq] ?: return null
        val span = BigInteger.ONE.shiftLeft(bits)
        val low = v.mod(span)
        return if (signed && low.testBit(bits - 1)) low - span else low
    }

    private fun fqOf(t: IrType): String? = if (t.isMarkedNullable()) null else TypeMapper.fqName(t)

    private fun literal(c: IrConst, fq: String): Const? = when (val v = c.value) {
        is Char -> Const(fq, BigInteger.valueOf(v.code.toLong()))
        // -0.0 is `math.Copysign` in Go
        is Float -> if (v.isFinite() && v.toRawBits() != (-0.0f).toRawBits()) Const(fq, v.toDouble(), BigDecimal(v.toString())) else null
        is Double -> if (v.isFinite() && v.toRawBits() != (-0.0).toRawBits()) Const(fq, v, BigDecimal(v.toString())) else null
        is Number -> Const(fq, if (fq in Operators.UNSIGNED) BigInteger(Operators.unsignedText(v)) else BigInteger.valueOf(v.toLong()))
        is String -> Const(fq, v)
        else -> null
    }

    /**
     * P-542: `const TENTH float64 = 0.1`: a `const val` whose decimal number no `float64` has carries its type in Go, which rounds it as Kotlin does; an untyped one
     * would stay exact in a constant expression (`TENTH * TENTH`). `const LIMIT = 3.0` is the same either way. A `Float` one always has its type.
     */
    fun isTyped(init: IrConst): Boolean = when (val v = init.value) {
        is Float -> true
        is Double -> v.isFinite() && BigDecimal(v).compareTo(BigDecimal(v.toString())) != 0
        else -> false
    }

    /** The value of [e] when the generated Go of [e] is a constant expression; null otherwise. */
    fun of(e: IrExpression?): Const? = of(e, blocks = false)

    /**
     * As [of], for a pass before `ExpressionToStatementLowering`: the value of a block is what is left in its place when its statements have moved before it, so the Go of
     * `run { x = 1; "ab" }.substring(4)` is `"ab"[4:]`. The block itself does something: the answer is about the value only.
     */
    fun ofValue(e: IrExpression?): Const? = of(e, blocks = true)

    private fun of(e: IrExpression?, blocks: Boolean): Const? {
        if (blocks && e is IrContainerExpression) return of(e.statements.lastOrNull() as? IrExpression, true)
        if (e is IrConst) return literal(e, fqOf(e.type) ?: TypeMapper.fqName(e.type) ?: return null)
        if (e is IrStringConcatenation) return joined(e.arguments, blocks)
        if (e !is IrCall) return null
        val callee = e.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null && property.isConst && property.getter === callee) {
            val parent = property.parent
            if (parent !is IrFile && (parent as? IrClass)?.isCompanion != true) return null
            val init = property.backingField?.initializer?.expression as? IrConst ?: return null
            val value = literal(init, fqOf(e.type) ?: return null) ?: return null
            return if (value.isFloat && isTyped(init)) Const(value.fq, value.value, BigDecimal(value.value as Double), typed = true) else value
        }
        val fq = fqOf(e.type) ?: return null
        val name = callee.name.asString()
        // the values of the stdlib that are no `const val` but Go constants: `uint(math.MaxUint)`, `math.Pi`, `math.E`
        if (property != null) {
            if (name == "<get-MAX_VALUE>" && fq == "kotlin.UInt") return Const(fq, BigInteger.ONE.shiftLeft(64) - BigInteger.ONE)
            if ((parentName(property.parent) == "kotlin.math") && fq == "kotlin.Double") GO_MATH[property.name.asString()]?.let { return Const(fq, it.toDouble(), BigDecimal(it)) }
        }
        if (name == "<get-length>") {
            val s = of(e.arguments.singleOrNull(), blocks)?.value as? String ?: return null
            return if (callee.parent.let { it is IrClass && it.name.asString() == "String" }) Const(fq, BigInteger.valueOf(s.toByteArray(Charsets.UTF_8).size.toLong())) else null
        }
        builtin(e)?.let { return greatest(it == "max", fq, e.arguments.map { a -> of(a, blocks) ?: return null }) }
        if (radixLiteral(e) != null) return Const(fq, BigInteger((e.arguments[0] as IrConst).value as String, (e.arguments[1] as IrConst).value as Int))
        when (val k = Builtins.classify(callee, e.arguments.size)) {
            CalleeKind.StringPlus -> return joined(e.arguments, blocks)
            is CalleeKind.Primitive -> if (name == "toString" && k.owner in TEXT_OWNERS) return joined(e.arguments, blocks)
            else -> if (isCharPlusText(e)) return joined(e.arguments, blocks)
        }
        indentedText(e)?.let { return Const(fq, it) }
        val kind = Builtins.classify(callee, e.arguments.size) as? CalleeKind.Primitive ?: return null
        if (name == "<get-code>") return of(e.arguments.singleOrNull(), blocks)?.int?.let { Const(fq, it) }
        val args = e.arguments.map { of(it, blocks) ?: return null }
        return when {
            kind.owner == "kotlin.Boolean" || kind.owner == "kotlin.String" -> null
            args.any { it.isFloat } || fq == "kotlin.Float" || fq == "kotlin.Double" -> floating(e, name, fq, args)
            else -> integral(name, fq, args)?.let { Const(fq, it) }
        }
    }

    /** `max` or `min` when the Go of [e] is that builtin (`maxOf(a, b)`, `math.min(a, b)`), whose result is a constant when all its arguments are; null otherwise. */
    fun builtin(e: IrCall): String? {
        val target = Builtins.intrinsic(e.symbol.owner)?.target ?: return null
        return if (target.startsWith("max(")) "max" else if (target.startsWith("min(")) "min" else null
    }

    /** The greatest or least of [args], which all have the type [fq]. A `Float` result is converted to `float32` where it is written, so it is typed. */
    private fun greatest(max: Boolean, fq: String, args: List<Const>): Const? {
        if (args.isEmpty()) return null
        if (args.all { it.int != null }) return args.map { it.int!! }.let { Const(fq, if (max) it.max() else it.min()) }
        val typed = fq == "kotlin.Float" || args.any { it.typed }
        val values = args.map { it.value as? Double ?: return null }
        val exact = args.map { it.exact ?: return null }
        val value = if (max) values.max() else values.min()
        return Const(fq, value, if (typed) BigDecimal(value) else if (max) exact.max() else exact.min(), typed)
    }

    /** `'a' + "b"`, in Go `string('a') + "b"`. */
    private fun isCharPlusText(e: IrCall): Boolean = e.symbol.owner.name.asString() == "plus" && e.arguments.size == 2 && Builtins.intrinsic(e.symbol.owner)?.target?.startsWith("string(") == true

    private val TEXT_OWNERS = setOf("kotlin.String", "kotlin.Char")

    /**
     * The text of a template or a `+` over [parts] when Go computes it: the compiler writes the text of a literal itself, and the text of a constant `String` or `Char` under a
     * name is a constant expression (`TXT`, `string(CH)`). The text of any other value is made by a call (`strconv.Itoa(ONE)`), which Go does not compute.
     */
    private fun joined(parts: List<IrExpression?>, blocks: Boolean): Const? {
        val out = StringBuilder()
        for (p in parts) {
            if (p is IrConst) { out.append(literalText(p) ?: return null); continue }
            val c = of(p, blocks) ?: return null
            when {
                c.value is String -> out.append(c.value)
                c.fq == "kotlin.Char" -> out.appendCodePoint(c.int!!.toInt())
                else -> return null
            }
        }
        return Const("kotlin.String", out.toString())
    }

    /** The text of the literal [c] in a template, or null for a lone surrogate. */
    fun literalText(c: IrConst): String? {
        val unsigned = (c.value as? Number)?.takeIf { TypeMapper.fqName(c.type) in Operators.UNSIGNED }
        return if (c.value == null) "null" else if (unsigned != null) Operators.unsignedText(unsigned) else Templates.constantText(c.value)
    }

    /**
     * P-301: the text of `trimIndent()`, `trimMargin()` / `trimMargin("#")`, `replaceIndent(x)` and `prependIndent(x)` of string literals, computed here by the Kotlin functions
     * themselves (so the result is the JVM one). A blank margin prefix is not folded: it stays the run-time call that throws the `IllegalArgumentException`. Null for
     * anything else (a template receiver trims at run time).
     */
    fun indentedText(c: IrCall): String? {
        val callee = c.symbol.owner
        val name = callee.name.asString()
        if (name != "trimIndent" && name != "trimMargin" && name != "replaceIndent" && name != "prependIndent" || parentName(callee.parent) != "kotlin.text") return null
        val text = (c.arguments.getOrNull(0) as? IrConst)?.value as? String ?: return null
        val arg = if (c.arguments.size > 1) ((c.arguments[1] as? IrConst)?.value as? String ?: return null) else null
        val result = when (name) {
            "trimIndent" -> text.trimIndent()
            "trimMargin" -> if (arg!!.isBlank()) return null else text.trimMargin(arg)
            "replaceIndent" -> text.replaceIndent(arg ?: return null)
            else -> text.prependIndent(arg ?: return null)
        }
        return result.takeUnless { BasicLit.hasLoneSurrogate(it) }
    }

    /**
     * True when the Go constant [e] is a constant of Kotlin's rules too: no `maxOf`, `minOf`, `trimIndent()` or `toInt(radix)` in it, which are calls that run when the program
     * does (the JVM stores the 0 of `val x = minOf(0, 1)` in the constructor, but not that of `val x = 0`).
     */
    fun isKotlinConstant(e: IrExpression?): Boolean = when (e) {
        is IrConst -> true
        is IrStringConcatenation -> e.arguments.all(::isKotlinConstant)
        is IrCall -> of(e) != null && builtin(e) == null && radixLiteral(e) == null && indentedText(e) == null && e.arguments.all(::isKotlinConstant)
        else -> false
    }

    private fun integral(name: String, fq: String, args: List<Const>): BigInteger? {
        val a = args[0].int ?: return null
        val b = args.getOrNull(1)?.let { it.int ?: return null }
        val count = b?.toInt()?.and(63) ?: 0
        val r = when {
            b == null -> when (name) {
                in CONVERSIONS, "unaryPlus" -> a
                "unaryMinus" -> a.negate()
                "inv" -> a.not()
                "inc" -> a + BigInteger.ONE
                "dec" -> a - BigInteger.ONE
                else -> return null
            }
            else -> when (name) {
                "plus" -> a + b
                "minus" -> a - b
                "times" -> a * b
                "div" -> if (b.signum() == 0) return null else a.divide(b)
                "rem" -> if (b.signum() == 0) return null else a.rem(b)
                "and" -> a.and(b)
                "or" -> a.or(b)
                "xor" -> a.xor(b)
                // Q38: the count is masked to 64 bits, whatever its sign
                "shl" -> a.shiftLeft(count)
                "shr" -> a.shiftRight(count)
                "ushr" -> (if (a.signum() < 0) a + BigInteger.ONE.shiftLeft(64) else a).shiftRight(count)
                else -> return null
            }
        }
        return wrap(r, fq)
    }

    /** A floating point step of Kotlin beside Go's exact one. Null when the step is no constant in Go (`math.Mod`, `math.Inf`, `-0.0`, `rt.DoubleToInt`). */
    private fun floating(e: IrCall, name: String, fq: String, args: List<Const>): Const? {
        val a = args[0]
        val toFloating = fq == "kotlin.Float" || fq == "kotlin.Double"
        if (!toFloating) {
            // a conversion of a floating point literal is folded by the backend; of anything else it is the call of an rt helper
            if (name !in CONVERSIONS || e.arguments[0].let { it !is IrConst && (it == null || !gokotlin.backend.lower.isConstRead(it)) }) return null
            val d = a.value as Double
            val whole = if (d >= 9.223372036854775807E18 || d <= -9.223372036854775808E18) BigInteger.valueOf(d.toLong()) else BigDecimal(d).toBigInteger()
            return wrap(whole, fq)?.let { Const(fq, it) }
        }
        val (value, exact) = floatStep(name, fq, args) ?: return null
        if (!value.isFinite() || (value == 0.0 && 1 / value < 0)) return null
        if (args.any { it.typed }) return Const(fq, value, BigDecimal(value), typed = true)
        return Const(fq, value, if (same(fq, exact, value)) exact else BigDecimal(text(fq, value)))
    }

    /** Kotlin's value and Go's exact value of a step whose result is a `Float` or a `Double`. */
    private fun floatStep(name: String, fq: String, args: List<Const>): Pair<Double, BigDecimal>? {
        fun exactOf(c: Const): BigDecimal? = c.exact ?: c.int?.let { BigDecimal(it) }
        fun valueOf(c: Const): Double? = c.value as? Double ?: c.int?.toDouble()
        val a = valueOf(args[0]) ?: return null
        val x = exactOf(args[0]) ?: return null
        val float = fq == "kotlin.Float"
        if (args.size == 1) {
            val v = when (name) { "toFloat", "toDouble", "unaryPlus" -> a; "unaryMinus" -> -a; "inc" -> a + 1; "dec" -> a - 1; else -> return null }
            val exact = when (name) { "unaryMinus" -> x.negate(); "inc" -> x + BigDecimal.ONE; "dec" -> x - BigDecimal.ONE; else -> x }
            return (if (float) v.toFloat().toDouble() else v) to exact
        }
        if (args.size != 2) return null
        val b = valueOf(args[1]) ?: return null
        val y = exactOf(args[1]) ?: return null
        val exact = when (name) {
            "plus" -> x.add(y)
            "minus" -> x.subtract(y)
            "times" -> x.multiply(y)
            "div" -> if (b == 0.0) return null else x.divide(y, java.math.MathContext(80))
            else -> return null
        }
        val value = if (float) {
            val fa = a.toFloat(); val fb = b.toFloat()
            when (name) { "plus" -> fa + fb; "minus" -> fa - fb; "times" -> fa * fb; else -> fa / fb }.toDouble()
        } else when (name) { "plus" -> a + b; "minus" -> a - b; "times" -> a * b; else -> a / b }
        return value to exact
    }

    private fun same(fq: String, exact: BigDecimal, value: Double): Boolean =
        if (fq == "kotlin.Float") exact.toFloat() == value.toFloat() else exact.toDouble() == value

    fun text(fq: String, value: Double): String = if (fq == "kotlin.Float") value.toFloat().toString() else value.toString()

    /**
     * Kotlin's value of the operator or conversion [e] over Go constants when Go cannot compute it: the exact result does not fit the type (`MAX + 1`,
     * `BIG.toByte()`, `uint(NEG)`), or rounds differently (`0.1 + 0.2`), or is no Go constant at all (`1e308 * 10`, `-1.0 * 0.0`). Null where
     * the expression as written has Kotlin's value, or an operand is no constant.
     */
    fun folded(e: IrCall): Const? {
        val kind = Builtins.classify(e.symbol.owner, e.arguments.size) as? CalleeKind.Primitive ?: return null
        val name = kind.name
        if (kind.owner == "kotlin.Boolean" || kind.owner == "kotlin.String" || name == "<get-code>") return null
        val fq = fqOf(e.type) ?: return null
        val args = e.arguments.map { of(it) ?: return null }
        if (fq == "kotlin.Float" || fq == "kotlin.Double") {
            val (value, exact) = floatStep(name, fq, args) ?: return null
            val asWritten = value.isFinite() && !(value == 0.0 && 1 / value < 0) && (args.any { it.typed } || same(fq, exact, value))
            // a conversion of an integer constant is rounded by Go as by Kotlin
            return if (asWritten || (name == "toFloat" || name == "toDouble") && args[0].int != null) null else Const(fq, value)
        }
        if (args.any { it.isFloat }) return null
        val value = integral(name, fq, args) ?: return null
        val a = args[0].int!!
        val b = args.getOrNull(1)?.int
        val exact = when (name) {
            "plus" -> a + b!!
            "minus" -> a - b!!
            "times" -> a * b!!
            "div" -> a.divide(b!!)
            "unaryMinus" -> a.negate()
            "inc" -> a + BigInteger.ONE
            "dec" -> a - BigInteger.ONE
            // `^x` of an unsigned constant is the complement in its type when the constant is typed; an untyped one gives a negative number
            "inv" -> if (fq in Operators.UNSIGNED) null else a.not()
            "shl" -> a.shiftLeft(b!!.toInt() and 63)
            // `int(uint(x) >> n)`: a negative constant has no unsigned conversion
            "ushr" -> if (a.signum() < 0) null else value
            in CONVERSIONS -> a
            else -> value
        }
        return if (exact == value) null else Const(fq, value)
    }
}
