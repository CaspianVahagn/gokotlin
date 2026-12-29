package gokotlin.backend.lower

import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.Operators
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.util.isEnumClass
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.properties

/**
 * P-142 (ADR-0044): the effect gate of [CollectionChainFusion]. A stage of a collection chain is fused into one loop with the others only when its lambda
 * has **no effect and cannot throw**: then running `filter(a), map(a), filter(b), map(b)` instead of Kotlin's `filter(a), filter(b), map(a), map(b)` is not
 * observable. A lambda passes when its body is local `val`s and one returned expression made only of:
 *
 * - constants, reads of locals and parameters (a `var` too: nothing in a fused loop writes), reads of `val` / `var` properties with the default accessor of a
 *   final property (no custom getter, not `lateinit`, not delegated), the fields of a Go binding, enum entries;
 * - primitive arithmetic and comparisons (integer `/` and `%` only by a non-zero constant), `!`, `&&`, `||`, `==` of values whose equality runs no user code,
 *   string templates and `+` of numbers, `Boolean`, `Char` and `String`, `if` / `when`, `?.`, `?:`, `is`, `as?`, smart casts;
 * - the calls of [WHITELIST] (pure, total stdlib functions: `length`, `isEmpty`, `startsWith`, `uppercase`, `size`, `contains`, `to`, `abs`, ...), the
 *   `componentN` of a data class, `Pair` / `Triple`, and the constructor of a data class without `init` code.
 *
 * Everything else is refused: any other call (user code, Go interop, stdlib not listed), `!!`, `as`, indexing (`xs[i]` may throw), `throw`, assignments, `return`
 * other than the lambda's value, object reads (an `object` may run its initialiser), nested lambdas, loops. The whitelist lives here and nowhere else.
 */
object FusionGate {
    /** True when the lambda [f] passes the gate. */
    fun lambda(f: IrSimpleFunction): Boolean = lambdaRefusal(f) == null

    /** Why the lambda [f] does not pass the gate, or null when it does (for tests and debugging). */
    fun lambdaRefusal(f: IrSimpleFunction): String? {
        if (f.isSuspend) return "suspend lambda"
        if (f.typeParameters.isNotEmpty()) return "generic lambda"
        if (f.parameters.any { it.kind != IrParameterKind.Regular || it.defaultValue != null }) return "lambda with a receiver or a default value"
        val body = f.body as? IrBlockBody ?: return "lambda without a block body"
        val st = body.statements
        if (st.isEmpty()) return if (f.returnType.isUnit()) null else "empty lambda" // `onEach { }`
        val w = Walker()
        val last = st.last()
        val value = (last as? IrReturn)?.takeIf { it.returnTargetSymbol == f.symbol }
        // P-143 (G2): statements before the value: local `val`s and `var`s, `if` / `when` statements, assignments of the lambda's own locals; a Unit lambda may end in one
        for (s in if (value != null || !f.returnType.isUnit()) st.dropLast(1) else st) if (!w.statement(s)) return w.reason
        if (value == null) {
            if (f.returnType.isUnit() && last !is IrReturn) return null
            return if (last is IrReturn) "a non-local return" else "the lambda does not end in its value"
        }
        return if (w.ok(value.value)) null else w.reason
    }

    /** True when the expression [e] (the `n` of `take(n)`, the initial value of `fold`, the separator of `joinToString`) passes the gate. */
    fun expression(e: IrExpression): Boolean = Walker().ok(e)

    /** Why [e] does not pass the gate, or null. */
    fun expressionRefusal(e: IrExpression): String? = Walker().let { if (it.ok(e)) null else it.reason }

    /** True when a string template or `+` of a value of type [t] runs no user code (`toString` of a number, `Boolean`, `Char` or `String`; `null` prints as `null`). */
    fun plainText(t: IrType): Boolean = t.classOrNull?.owner?.kotlinFqName?.asString() in TEXT_TYPES

    /**
     * True when `==` of two values of type [t] (and their use as a key of a map or set) runs no user code: numbers, `Char`, `Boolean`, `String`, enums, `Pair` / `Triple` of
     * such values, a data class whose `equals` / `hashCode` are the generated ones over such values, a final class without its own `equals` (identity).
     */
    fun equalsSafe(t: IrType): Boolean = equalsSafe(t, HashSet())

    private fun equalsSafe(t: IrType, seen: MutableSet<IrClass>): Boolean {
        val cls = t.classOrNull?.owner ?: return false
        val fq = cls.kotlinFqName.asString()
        if (fq in TEXT_TYPES || fq in UNSIGNED_TYPES) return true
        if (cls.isEnumClass) return true
        if (fq == "kotlin.Pair" || fq == "kotlin.Triple") return (t as? IrSimpleType)?.arguments?.all { a -> a.typeOrNull?.let { equalsSafe(it, seen) } == true } == true
        if (fq.startsWith("kotlin.")) return false
        if (!seen.add(cls)) return true
        val own = cls.declarations.filterIsInstance<IrSimpleFunction>().filter { (it.name.asString() == "equals" || it.name.asString() == "hashCode") && !it.isFakeOverride }
        if (cls.isData) {
            if (own.any { it.origin != IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER }) return false
            val ctor = cls.primaryConstructor ?: return false
            return ctor.parameters.filter { it.kind == IrParameterKind.Regular }.all { equalsSafe(it.type, seen) }
        }
        if (cls.kind != ClassKind.CLASS || cls.modality != Modality.FINAL) return false
        // identity: neither the class nor a superclass of the program declares equals / hashCode
        var c: IrClass? = cls
        while (c != null && !c.kotlinFqName.asString().startsWith("kotlin.")) {
            if (c.declarations.any { it is IrSimpleFunction && (it.name.asString() == "equals" || it.name.asString() == "hashCode") && !it.isFakeOverride }) return false
            c = c.superTypes.mapNotNull { it.classOrNull?.owner }.firstOrNull { it.kind == ClassKind.CLASS }
        }
        return true
    }

    private val TEXT_TYPES = Operators.OWNERS + setOf("kotlin.String")

    private val FLOATING = setOf("kotlin.Double", "kotlin.Float")

    /** Members of the primitive classes that are a Go operator or conversion and cannot fail (`div` / `rem` are checked apart). */
    private val PRIMITIVE_PURE = setOf(
        "plus", "minus", "times", "unaryMinus", "unaryPlus", "inc", "dec", "not", "and", "or", "xor", "shl", "shr", "ushr", "inv", "compareTo", "equals", "hashCode", "toString",
        "toInt", "toLong", "toShort", "toByte", "toChar", "toDouble", "toFloat", "toUInt", "toULong", "<get-code>",
    )

    /** Integer division: allowed only by a constant other than zero (Go panics on a zero divisor where Kotlin throws `ArithmeticException`). */
    private val DIVISION = setOf("div", "rem", "mod", "floorDiv")

    /**
     * Stdlib functions that are pure and total, as `<package or class>.<name>/<parameter count>` (the count includes the receiver). A `contains` / `containsKey`
     * additionally needs an element whose `==` runs no user code; `min` / `max` / `abs` / `minOf` / `maxOf` need primitive operands.
     */
    val WHITELIST: Set<String> = linkedSetOf(
        "kotlin.String.<get-length>/1", "kotlin.String.isEmpty/1", "kotlin.String.plus/2", "kotlin.String.compareTo/2", "kotlin.String.hashCode/1", "kotlin.String.toString/1",
        "kotlin.uppercase/1", "kotlin.lowercase/1",
        "kotlin.text.uppercase/1", "kotlin.text.lowercase/1", "kotlin.text.trim/1", "kotlin.text.startsWith/2", "kotlin.text.endsWith/2", "kotlin.text.contains/2",
        "kotlin.text.isBlank/1", "kotlin.text.isNotBlank/1", "kotlin.text.isNotEmpty/1", "kotlin.text.isEmpty/1", "kotlin.text.toIntOrNull/1", "kotlin.text.toLongOrNull/1",
        "kotlin.text.toDoubleOrNull/1",
        "kotlin.collections.Collection.<get-size>/1", "kotlin.collections.Collection.isEmpty/1", "kotlin.collections.Collection.contains/2",
        "kotlin.collections.List.<get-size>/1", "kotlin.collections.List.isEmpty/1", "kotlin.collections.List.contains/2",
        "kotlin.collections.Set.<get-size>/1", "kotlin.collections.Set.isEmpty/1", "kotlin.collections.Set.contains/2",
        "kotlin.collections.Map.<get-size>/1", "kotlin.collections.Map.isEmpty/1", "kotlin.collections.Map.containsKey/2",
        "kotlin.collections.isNotEmpty/1",
        "kotlin.collections.IndexedValue.<get-index>/1", "kotlin.collections.IndexedValue.<get-value>/1", "kotlin.collections.IndexedValue.component1/1", "kotlin.collections.IndexedValue.component2/1",
        "kotlin.Pair.<get-first>/1", "kotlin.Pair.<get-second>/1", "kotlin.Pair.component1/1", "kotlin.Pair.component2/1",
        "kotlin.Triple.<get-first>/1", "kotlin.Triple.<get-second>/1", "kotlin.Triple.<get-third>/1", "kotlin.Triple.component1/1", "kotlin.Triple.component2/1", "kotlin.Triple.component3/1",
        "kotlin.Enum.<get-name>/1", "kotlin.Enum.<get-ordinal>/1",
        "kotlin.to/2",
        "kotlin.math.abs/1", "kotlin.math.min/2", "kotlin.math.max/2", "kotlin.comparisons.minOf/2", "kotlin.comparisons.maxOf/2",
        "kotlin.comparisons.minOf/3", "kotlin.comparisons.maxOf/3", "kotlin.comparisons.minOf/4", "kotlin.comparisons.maxOf/4",
    )

    private val NEEDS_PRIMITIVES = setOf("abs", "min", "max", "minOf", "maxOf")

    private val TYPE_OPS = setOf(
        IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF,
        IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.IMPLICIT_INTEGER_COERCION,
    )

    /** The declaration a fake override stands for. */
    private fun real(f: IrSimpleFunction): IrSimpleFunction {
        var g = f
        while (g.isFakeOverride) g = g.overriddenSymbols.firstOrNull()?.owner ?: break
        return g
    }

    private fun key(f: IrSimpleFunction): String {
        val container = when (val p = f.parent) {
            is IrClass -> p.kotlinFqName.asString()
            is IrPackageFragment -> p.packageFqName.asString()
            else -> "<local>"
        }
        return "$container.${f.name.asString()}/${f.parameters.size}"
    }

    /** P-143: how deep the program's own `inline` functions may nest in a lambda (`isVip` calling `isBig` calling `atLeast`); a fourth level is refused. */
    const val INLINE_DEPTH = 3

    private class Walker {
        var reason: String = ""

        /** The locals declared by the code being judged (the lambda, the inlined bodies in it): the only variables it may assign (G2). */
        private val own = HashSet<IrValueSymbol>()

        /** The nesting of the inlined bodies of the program's `inline` functions around the expression being judged. */
        private var depth = 0

        private fun no(why: String): Boolean { reason = why; return false }

        /** A statement of the lambda (or of an inlined body) before its value: a local `val` / `var`, or an expression that passes ([ok]): an `if`, an assignment of an own local. */
        fun statement(s: IrStatement): Boolean = when (s) {
            is IrVariable -> {
                if (s.isLateinit) no("a lateinit local")
                else if (s.initializer?.let(::ok) == false) false
                else { own += s.symbol; true }
            }
            is IrExpression -> ok(s)
            else -> no("a ${s::class.simpleName} in the lambda")
        }

        fun ok(e: IrExpression): Boolean = when (e) {
            is IrConst -> true
            is IrGetValue -> if ((e.symbol.owner as? IrVariable)?.isLateinit == true) no("a lateinit local") else true
            // G2: an assignment of a local of the lambda (`var n = it.pages; if (n > 3) n *= 2`); one of a variable outside is an effect
            is IrSetValue -> if (e.symbol !in own) no("an assignment of ${e.symbol.owner.name}, which the lambda does not declare") else ok(e.value)
            is IrGetField -> e.receiver?.let(::ok) ?: true
            is IrGetEnumValue -> true
            // `Unit` (the value of a lambda that ends in a Unit call); any other object may run its `init` on the first read
            is org.jetbrains.kotlin.ir.expressions.IrGetObjectValue -> if (e.symbol.owner.kotlinFqName.asString() == "kotlin.Unit") true else no("the object ${e.symbol.owner.name}")
            is IrStringConcatenation -> e.arguments.all { if (!plainText(it.type)) no("a string template of ${it.type.classOrNull?.owner?.name} (its toString may be user code)") else ok(it) }
            is IrTypeOperatorCall -> if (e.operator !in TYPE_OPS) no("type operator ${e.operator}") else ok(e.argument)
            is IrReturnableBlock -> inlined(e)
            is IrWhen -> e.branches.all { ok(it.condition) && ok(it.result) }
            is IrBlock -> e.statements.all(::statement)
            is IrCall -> call(e)
            is IrConstructorCall -> constructor(e)
            else -> no(e::class.simpleName ?: "an unknown expression")
        }

        /**
         * P-143 (I1-I3): the body of a call of the program's own `inline` function (or of a lambda argument of one), inlined by the first round of the inliner before this
         * pass: its parameters are locals bound to the arguments, so the body is judged as it runs here, with the arguments substituted. It passes when its
         * statements pass and it ends in the one `return` of its value (any other `return` leaves it early: refused); a recursion has no inline form (the frontend refuses
         * it; one through a non-inline function is a call), and nesting deeper than [INLINE_DEPTH] is refused.
         */
        private fun inlined(rb: IrReturnableBlock): Boolean {
            val ofFunction = rb.statements.any { it is IrInlinedFunctionBlock && it.inlinedFunctionSymbol != null }
            if (ofFunction && depth == INLINE_DEPTH) return no("inline functions nested deeper than $INLINE_DEPTH")
            val st = rb.statements.flatMap { if (it is IrInlinedFunctionBlock) it.statements else listOf(it) }
            if (ofFunction) depth++
            try {
                val last = st.lastOrNull() ?: return true
                for (s in st.dropLast(1)) if (!statement(s)) return false
                return when {
                    last is IrReturn && last.returnTargetSymbol == rb.symbol -> ok(last.value)
                    last is IrReturn -> no("a return out of an inlined body")
                    rb.type.isUnit() -> statement(last)
                    else -> no("an inlined body that does not end in its value")
                }
            } finally {
                if (ofFunction) depth--
            }
        }

        private fun arguments(c: IrFunctionAccessExpression): Boolean {
            val f = c.symbol.owner
            for ((i, a) in c.arguments.withIndex()) {
                if (a == null) {
                    // a default value is evaluated by the callee: only a constant one is known to be harmless
                    if (f.parameters.getOrNull(i)?.defaultValue?.expression !is IrConst) return no("a call that leaves out an argument")
                } else if (!ok(a)) return false
            }
            return true
        }

        private fun call(c: IrCall): Boolean {
            val f = c.symbol.owner
            val name = f.name.asString()
            val parent = f.parent
            if (parent is IrPackageFragment && parent.packageFqName.asString() == "kotlin.internal.ir") {
                return when (name) {
                    "less", "lessOrEqual", "greater", "greaterOrEqual", "ieee754equals", "EQEQEQ" -> arguments(c)
                    // `==`: a null constant on either side is a nil test, otherwise both sides must compare without user code
                    "EQEQ" -> {
                        val a = c.arguments.getOrNull(0); val b = c.arguments.getOrNull(1)
                        val nullTest = (a as? IrConst)?.value == null && a is IrConst || (b as? IrConst)?.value == null && b is IrConst
                        if (!nullTest && (a == null || b == null || !equalsSafe(a.type) || !equalsSafe(b.type))) no("== of values whose equals may be user code") else arguments(c)
                    }
                    // the `else` of an exhaustive `when` over a sealed type or enum: never reached in a closed program
                    "noWhenBranchMatchedException" -> true
                    else -> no("the intrinsic $name")
                }
            }
            val owner = (parent as? IrClass)?.kotlinFqName?.asString()
            if (owner != null && owner in Operators.OWNERS) {
                return when (name) {
                    // a floating result (`Int / Double` too) never panics; an integer one only by a constant other than zero
                    in DIVISION -> if (owner in FLOATING || c.type.classOrNull?.owner?.kotlinFqName?.asString() in FLOATING || nonZeroConstant(c.arguments.getOrNull(1))) arguments(c)
                        else no("integer division by a value that may be zero")
                    in PRIMITIVE_PURE -> arguments(c)
                    else -> no("$owner.$name")
                }
            }
            val g = real(f)
            val k = key(g)
            if (k in WHITELIST) {
                if (g.name.asString() in NEEDS_PRIMITIVES && c.arguments.any { it != null && it.type.classOrNull?.owner?.kotlinFqName?.asString() !in Operators.OWNERS }) return no("$name of non-primitive values")
                if ((g.name.asString() == "contains" || g.name.asString() == "containsKey") && (g.parent as? IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") == true &&
                    c.arguments.getOrNull(1)?.type?.let(::equalsSafe) != true) return no("contains of an element whose equals may be user code")
                if (k == "kotlin.String.plus/2" && c.arguments.getOrNull(1)?.type?.let(::plainText) != true) return no("String + a value whose toString may be user code")
                return arguments(c)
            }
            // `x >= min` in an inline function over `T : Comparable<T>`, inlined with `T` = `Int` / `String` (P-143): the primitive comparison
            if (k == "kotlin.Comparable.compareTo/2") {
                return if (c.arguments.all { it != null && plainText(it.type) && !it.type.isMarkedNullable() }) arguments(c) else no("compareTo of values whose compareTo may be user code")
            }
            // `componentN()` of a data class (a lambda's destructuring)
            if (g.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && name.startsWith("component")) return arguments(c)
            val property = g.correspondingPropertySymbol?.owner
            if (property != null && property.getter === g) {
                if (GoStub.of(property) != null || GoStub.of(g) != null) return arguments(c) // a field (or package variable) of a Go binding: a plain read
                if (g.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) return no("the custom getter of ${property.name}")
                if (property.isLateinit || property.isDelegated || property.backingField == null) return no("the lateinit or delegated property ${property.name}")
                val cls = property.parent as? IrClass
                if (cls != null && (cls.kind == ClassKind.INTERFACE || cls.isCompanion || cls.kind == ClassKind.OBJECT)) return no("a property of an interface or object")
                // an open property of an open class may be overridden by one with a getter of its own
                if (cls != null && property.modality != Modality.FINAL && cls.modality != Modality.FINAL) return no("the open property ${property.name}")
                return arguments(c)
            }
            return no("a call of ${g.name}")
        }

        private fun nonZeroConstant(e: IrExpression?): Boolean {
            val v = (e as? IrConst)?.value ?: return false
            return when (v) { is Int -> v != 0; is Long -> v != 0L; is Short -> v.toInt() != 0; is Byte -> v.toInt() != 0; else -> false }
        }

        private fun constructor(c: IrConstructorCall): Boolean {
            val ctor = c.symbol.owner
            val cls = ctor.parent as? IrClass ?: return no("a constructor call")
            val fq = cls.kotlinFqName.asString()
            if (fq == "kotlin.Pair" || fq == "kotlin.Triple" || fq == "kotlin.collections.IndexedValue") return arguments(c)
            if (!cls.isData || !ctor.isPrimary) return no("a call of the constructor of ${cls.name}")
            if (c.arguments.any { it == null }) return no("a data class constructor that leaves out an argument")
            if (cls.declarations.any { it is IrAnonymousInitializer }) return no("a data class with init code")
            if (cls.superTypes.any { st -> st.classOrNull?.owner?.let { it.kind == ClassKind.CLASS && it.kotlinFqName.asString() != "kotlin.Any" } == true }) return no("a data class with a superclass")
            for (p in cls.properties) {
                val init = p.backingField?.initializer?.expression ?: continue
                if (!(init is IrGetValue && init.symbol.owner is IrValueParameter)) return no("a data class property with an initializer of its own")
            }
            return arguments(c)
        }
    }

    private val UNSIGNED_TYPES = setOf("kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte")
}
