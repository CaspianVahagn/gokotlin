package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.types.Variance

/** The origins of the `equals` / `hashCode` / `toString` that fir2ir writes for a data class or a value class (S3-02, S3-14, P-347). */
private val MEMBER_ORIGINS = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER)

/** True for the member [name] (`equals`, `hashCode`) that fir2ir wrote for a data class or a value class. */
fun isGeneratedMember(f: IrFunction?, name: String): Boolean = f != null && f.origin in MEMBER_ORIGINS && f.name.asString() == name

/**
 * P-472: how two values of one static type compare, where Go code that knows the type gives the answer of `rt.Equals` (which finds it by reflection): the one
 * place for the generated `equals` of a data class and for `xs == ys` anywhere else.
 *
 * | the element type `E` of a list, the value type of a map | the comparison |
 * |---|---|
 * | `String`, an integer, `Char`, `Boolean`, an enum, a defined Go integer / string / bool type, a value class of such properties, a final class without `equals` | Go's `==` ([Go]: `slices.Equal`, `maps.Equal`) |
 * | `Double`, `Float` | `rt.EqDouble`, `rt.EqFloat`: NaN equals NaN, 0.0 is not -0.0 |
 * | `Int?`, `String?`, an enum?, a value class of one such property? (a box) | `rt.EqPtr` |
 * | a data class or another final class with an `equals`, `Pair`, `Triple`, nullable or not | `rt.EqualsRef` |
 * | a `List` of elements of the first row | `slices.Equal` |
 * | an array (P-481) | `rt.SameArray`: an array is equal to itself only |
 * | an `Int?` of one side and an `Int` of the other (P-481; any box and value of the first row) | `rt.EqVal` |
 *
 * Everything else (an interface, an open class, `Any`, a type parameter, a `MutableList`, a `Set` or `Map`, `Double?`, a nullable value class) has no
 * entry: the comparison stays `rt.Equals`, which compares the elements whatever the Go types of the two sides are.
 */
sealed interface ElementEquality {
    /** Go's `==`. */
    data object Go : ElementEquality

    /** The function `func(E, E) bool` [name] of the package [pkg]. */
    class Function(val pkg: String, val name: String) : ElementEquality

    /** The comparison of two collections by the package [pkg] (`slices`, `maps`) with the [equality] of their elements, whose first operand is the second collection when [swapped]. */
    class Elements(val pkg: String, val equality: ElementEquality, val swapped: Boolean = false)

    companion object {
        /** The comparison of two values of the type [t], or null (see the class comment); [hasEquals]: the class or a superclass overrides `equals`. */
        fun of(t: IrType, hasEquals: (IrClass) -> Boolean): ElementEquality? {
            if (t !is IrSimpleType) return null
            if (goEqual(t, hasEquals)) return Go
            when (TypeMapper.fqName(t)) {
                "kotlin.Double" -> return Function(Templates.RT, "EqDouble")
                "kotlin.Float" -> return Function(Templates.RT, "EqFloat")
            }
            if (t.isMarkedNullable()) {
                val value = t.makeNotNull()
                // P-475: a value class of one property too, where Go's `==` of its value is its equals
                val valueClass = TypeMapper.userClass(value)?.let { it.isValue && !TypeMapper.isMultiFieldValueClass(it) && goEqual(value, hasEquals) } == true
                val box = TypeMapper.isKeyPrimitive(value) || TypeMapper.isEnum(value) || comparableGoScalar(value) || valueClass
                if (box && TypeMapper.isBoxed(t)) return Function(Templates.RT, "EqPtr")
            }
            if (byReference(t, hasEquals)) return Function(Templates.RT, "EqualsRef")
            if (isArray(t)) return Function(Templates.RT, "SameArray")
            if (TypeMapper.isSliceView(t) && TypeMapper.map(t) is GoType.Slice && elementOf(t)?.let { goEqual(it, hasEquals) } == true) return Function("slices", "Equal")
            return null
        }

        /**
         * True when the values of [t] are Go pointers to a class that has an `Equals(any) bool` (`rt.EqualsRef`): a class with an `equals` that is no interface in Go (not
         * open), a `Pair`, a `Triple`.
         */
        fun byReference(t: IrType, hasEquals: (IrClass) -> Boolean): Boolean {
            if (TypeMapper.map(t) !is GoType.Pointer) return false
            if (TypeMapper.isTuple(t)) return true
            val c = TypeMapper.userClass(t) ?: return false
            return c.kind == ClassKind.CLASS && !c.isValue && c.modality == Modality.FINAL && hasEquals(c)
        }

        /** True for an array type (`IntArray`, `Array<T>`), nullable or not. */
        fun isArray(t: IrType): Boolean = TypeMapper.fqName(if (t.isMarkedNullable()) t.makeNotNull() else t)?.let(Builtins::isArrayClass) == true

        /** True when Go's `==` of two values of [t] is Kotlin's `equals` and the answer of `rt.Equals`. */
        private fun goEqual(t: IrType, hasEquals: (IrClass) -> Boolean): Boolean {
            if (t !is IrSimpleType || t.isMarkedNullable()) return false
            if (TypeMapper.isKeyPrimitive(t) || TypeMapper.isEnum(t) || TypeMapper.isRtEnum(t) || comparableGoScalar(t)) return true
            val c = TypeMapper.userClass(t) ?: return false
            if (c.isValue) return !TypeMapper.valueEqualsByMethod(c) && TypeMapper.valueFields(c).all { TypeMapper.goEqualsIsEquals(it.type) }
            // identity: the pointers
            return c.kind == ClassKind.CLASS && c.modality == Modality.FINAL && !c.isInner && !hasEquals(c) && TypeMapper.map(t) is GoType.Pointer
        }

        private fun comparableGoScalar(t: IrType): Boolean = GoScalar.of(t)?.let { !it.isFloat && !it.hasMethod("Equals") } == true

        /**
         * The comparison of the elements of two collections of the types [a] and [b] (`slices.Equal`, `slices.EqualFunc(xs, ys, f)`, `maps.Equal`, `maps.EqualFunc`): both
         * the same Go slice or map type with the same element comparison, or one of boxes and one of their values (P-481); [privateA] and [privateB] say that an operand of
         * the type `MutableList` is a plain Go slice. Null for anything else.
         */
        fun ofElements(a: IrType, b: IrType, privateA: Boolean, privateB: Boolean, hasEquals: (IrClass) -> Boolean): Elements? {
            fun plain(t: IrType) = if (t.isMarkedNullable()) t.makeNotNull() else t
            fun goType(t: IrType, private: Boolean): GoType? {
                val g = TypeMapper.map(t)
                return if (private && TypeMapper.isMutableList(t)) (g as? GoType.Pointer)?.elem else g
            }
            val ta = plain(a)
            val tb = plain(b)
            val ga = goType(ta, privateA)
            val gb = goType(tb, privateB)
            if (ga == null || gb == null) return null
            if (ga is GoType.Map && TypeMapper.isSet(ta) && TypeMapper.isSet(tb)) return if (ga == gb) Elements("maps", Go) else null // the elements are the keys of the Go map
            val pkg = when {
                ga is GoType.Slice && gb is GoType.Slice -> "slices"
                ga is GoType.Map && gb is GoType.Map && ga.key == gb.key && TypeMapper.isMap(ta) && TypeMapper.isMap(tb) -> "maps"
                else -> return null
            }
            val ea = elementOf(ta) ?: return null
            val eb = elementOf(tb) ?: return null
            if (ga != gb) {
                val boxA = isBoxOf(ea, eb, hasEquals)
                return if (boxA || isBoxOf(eb, ea, hasEquals)) Elements(pkg, Function(Templates.RT, "EqVal"), swapped = !boxA) else null
            }
            val eq = of(ea, hasEquals) ?: return null
            // one Go element type is one rule but for a class type (`T?` and `T` are one pointer), where both sides must agree
            val other = of(eb, hasEquals) ?: return null
            if (eq is Go != (other is Go) || eq is Function && (other as Function).name != eq.name) return null
            return Elements(pkg, eq)
        }

        /** True when [box] is the nullable type of [value], in Go a pointer to it, and Go's `==` compares the values (`rt.EqVal(box, value)`). */
        private fun isBoxOf(box: IrType, value: IrType, hasEquals: (IrClass) -> Boolean): Boolean =
            goEqual(value, hasEquals) && (of(box, hasEquals) as? Function)?.name == "EqPtr" && TypeMapper.map(box) == TypeMapper.map(value)?.let { GoType.Pointer(it) }

        /** The element type of a list, the value type of a map. */
        private fun elementOf(t: IrType): IrType? = ((t as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type
    }
}

/**
 * P-472: a value that is a Go number, string or bool under a name of its own: a defined Go type of a binding (`time.Duration`, whose stub names its underlying type) or an
 * enum of the program (`type Color int`). Its hash is the one of the underlying value (`rt.HashLong(int64(d))`, what `rt.HashCode` finds by reflection).
 */
class GoScalar private constructor(private val stub: IrClass?, underlying: String) {
    /** The rt helper of the hash and the Go type that it takes. */
    private val hash: Pair<String, String> = HASH.getValue(underlying)
    val hashHelper: String get() = hash.first
    val hashParam: GoType get() = GoType.Named(null, hash.second)

    /** True when the underlying type is the parameter type of the helper: the box `*time.Duration` converts to a `*int64`. */
    val sameType: Boolean = hash.second == underlying || underlying == "int32" && hash.second == "rune"

    val isFloat: Boolean = underlying == "float64" || underlying == "float32"

    /**
     * P-571: the Kotlin type whose text is the one of the value, and the Go type that its formatter takes (`strconv.Itoa(int(level))`, `string(name)`). Null where `rt.ToString` has
     * to ask the value: `fmt` prints it by a method `Error` or `Format`.
     */
    val text: Pair<String, GoType>? = if (hasMethod("Error") || hasMethod("Format")) null else TEXT.getValue(underlying).let { it.first to GoType.Named(null, it.second) }

    /** True when the Go type has a method called [name], which `rt` would ask (`HashCode`, `Equals`). */
    fun hasMethod(name: String): Boolean = stub != null && stub.declarations.any { GoStub.of(it)?.name == name }

    companion object {
        private val HASH: Map<String, Pair<String, String>> = linkedMapOf(
            "int" to ("HashInt" to "int"), "int8" to ("HashInt" to "int"), "int16" to ("HashInt" to "int"),
            "int32" to ("HashChar" to "rune"), "rune" to ("HashChar" to "rune"), "int64" to ("HashLong" to "int64"),
            "uint" to ("HashUInt" to "uint"), "uint8" to ("HashUByte" to "uint8"), "byte" to ("HashUByte" to "byte"), "uint16" to ("HashUShort" to "uint16"), "uint32" to ("HashUInt" to "uint"),
            "uint64" to ("HashULong" to "uint64"), "uintptr" to ("HashULong" to "uint64"),
            "float64" to ("HashDouble" to "float64"), "float32" to ("HashFloat" to "float32"), "string" to ("HashString" to "string"), "bool" to ("HashBool" to "bool"),
        )

        private val TEXT: Map<String, Pair<String, String>> = linkedMapOf("string" to ("kotlin.String" to "string"), "bool" to ("kotlin.Boolean" to "bool"), "float64" to ("kotlin.Double" to "float64"), "float32" to ("kotlin.Float" to "float32"), "int64" to ("kotlin.Long" to "int64")) +
            listOf("int", "int8", "int16", "int32", "rune").associateWith { "kotlin.Int" to "int" } + listOf("uint", "uint8", "byte", "uint16", "uint32", "uint64", "uintptr").associateWith { "kotlin.ULong" to "uint64" }

        /** The scalar that a value of the type [t], or of its non-null type, is; null for any other type (also a Go type whose stub does not name the underlying type). */
        fun of(t: IrType): GoScalar? {
            val value = if (t.isMarkedNullable()) t.makeNotNull() else t
            if (TypeMapper.isEnum(value)) return GoScalar(null, "int")
            val c = TypeMapper.goClass(value) ?: return null
            val underlying = GoStub.of(c)?.underlying ?: return null
            return if (underlying in HASH) GoScalar(c, underlying) else null
        }
    }
}

/**
 * P-806: which results of a generated `hashCode` need the cut to the 32 bits of Kotlin's `Int`. `result*31 + h` runs in the 64 bits of a Go `int`; its low 32 bits are those of
 * Kotlin's sum whatever the components do above them, so one cut in the `return` is enough: `return int(int32(result))`, the number of `rt.HashCombine` in every step.
 */
object HashWidth {
    /**
     * True when the Go of [e], the value that a generated `hashCode` returns, may have more than 32 bits: the sum of several properties, and the hash of a single property that a
     * `hashCode` of the program may give (it has the 64 bits of `Int`). Not the constant of a `data object`, the hashes of `rt`, nor another generated `hashCode`.
     */
    fun isWide(e: IrExpression): Boolean {
        if (e is IrConst) return false
        val hashed = (e as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "hashCode" }?.arguments?.singleOrNull()?.type ?: return true
        val fq = hashed.classFqName?.asString() ?: return true
        if (fq in NullableHash.HASHED_BY_RT || GoScalar.of(hashed)?.hasMethod("HashCode") == false || Builtins.isArrayClass(fq)) return false
        // a data class and a value class are final: no other hashCode is behind the type
        val c = hashed.classOrNull?.takeIf { it.isBound }?.owner ?: return true
        return !(c.isData || c.isValue) || c.declarations.none { it is IrSimpleFunction && isGeneratedMember(it, "hashCode") }
    }
}

/** P-472: the hash of a nullable property in the generated `hashCode`. */
object NullableHash {
    /** The primitives whose Go type is what their rt helper takes, so `rt.HashPtr(x, rt.HashInt)` hashes the box. Not `Short`, `Byte`: they are converted first. */
    private val BOXED = setOf("kotlin.Int", "kotlin.Long", "kotlin.Char", "kotlin.Boolean", "kotlin.String", "kotlin.Double", "kotlin.Float", "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte")

    private val STRUCTURAL = setOf("kotlin.Pair", "kotlin.Triple") +
        listOf("List", "MutableList", "Collection", "EntrySet", "Set", "MutableSet", "Map", "MutableMap", "IndexedValue").map { "kotlin.collections.$it" }

    private val LIBRARY = STRUCTURAL + setOf("kotlin.Any", "kotlin.Comparable")

    /** The types whose hash `rt` computes itself, from the value or its elements: always 32 bits ([HashWidth]). */
    val HASHED_BY_RT: Set<String> = BOXED + STRUCTURAL + setOf("kotlin.Short", "kotlin.Byte", "kotlin.Number", "kotlin.Result", "kotlinx.coroutines.channels.ChannelResult")

    /**
     * True when the Go of `x.hashCode()` in a generated `hashCode` is 0 for a null [t], so that the test `if (x == null) 0 else x.hashCode()` can go
     * ([gokotlin.backend.lower.DataClassLowering]): the typed helpers `rt.HashPtr` / `rt.HashRef`, and `rt.HashCode`, `rt.HashCodeNull`, `rt.HashCodeNulls`, which answer 0
     * for null themselves. A list of the types that are known; any other one (a narrow number, a function, a channel, an exception, `Segment?`, a star projection)
     * keeps the test. Asked before the Go names exist, so it reads the IR only.
     */
    fun nullSafe(t: IrType): Boolean {
        if (t !is IrSimpleType) return false
        // a `T` without a bound is asked through rt; the members of a bound that is a class of the program are Go methods
        TypeMapper.typeParameter(t)?.let { tp -> return tp.superTypes.all { it.classFqName?.asString() == "kotlin.Any" } }
        val fq = t.classFqName?.asString() ?: return false
        if (fq in BOXED || fq in LIBRARY || Builtins.isArrayClass(fq)) return true
        val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (GoStub.isStubClass(c)) return !GoStub.isContainer(c)
        val pkg = c.fileOrNull?.packageFqName?.asString() ?: return false
        if (pkg == "kotlin" || pkg.startsWith("kotlin.") || pkg == "gokotlin" || pkg.startsWith("gokotlin.")) return false
        if (TypeMapper.isMultiFieldValueClass(c) || isThrowable(c)) return false
        return t.arguments.all { it is IrTypeProjection && it.variance == Variance.INVARIANT }
    }

    private fun isThrowable(c: IrClass): Boolean = c.kotlinFqName.asString() == "kotlin.Throwable" ||
        c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let(::isThrowable) == true }

    /** True for a primitive of [BOXED], given its nullable type. */
    fun isBoxedPrimitive(t: IrType): Boolean = TypeMapper.unboxedFq(t) in BOXED
}

/**
 * P-472: the parts of the `equals` that fir2ir writes for a data class or a value class (`if (this === other) return true`, `if (other !is X) return false`,
 * `val tmp = other as X`, one `if (this.a != tmp.a) return false` per property, `return true`), which Go says in two statements:
 * `o, ok := other.(*X)` and `return ok && (x == o || x.A == o.A && ...)`.
 */
class GeneratedEquals private constructor(
    /** The read of `this` in the identity test, null in a value class (it has no identity). */
    val self: IrExpression?,
    /** `other !is X`. */
    val test: IrTypeOperatorCall,
    /** `val tmp = other as X`. */
    val cast: IrVariable,
    /** The comparisons `this.a == tmp.a` of the properties, in order; never empty. */
    val comparisons: List<IrExpression>,
) {
    companion object {
        /** The parts of [body], the body of [f], or null when [f] is no generated `equals` or a lowering changed its shape: every statement must be one of the above. */
        fun of(f: IrFunction, body: IrBlockBody): GeneratedEquals? {
            if (!isGeneratedMember(f, "equals")) return null
            val list = ArrayList(body.statements)
            fun next(): IrStatement? = list.removeFirstOrNull()
            var s = next()
            var self: IrExpression? = null
            guard(s, true)?.let { c ->
                val call = c as? IrCall ?: return null
                if (call.symbol.owner.name.asString() != "EQEQEQ" || call.arguments.size != 2) return null
                val l = call.arguments[0] as? IrGetValue ?: return null
                val r = call.arguments[1] as? IrGetValue ?: return null
                if (l.symbol != f.dispatchReceiverParameter?.symbol || r.symbol.owner != f.parameters.lastOrNull()) return null
                self = l
                s = next()
            }
            val test = guard(s, false) as? IrTypeOperatorCall ?: return null
            if (test.operator != IrTypeOperator.NOT_INSTANCEOF || test.argument !is IrGetValue) return null
            val cast = next() as? IrVariable ?: return null
            val init = cast.initializer as? IrTypeOperatorCall ?: return null
            if (cast.isVar || init.operator != IrTypeOperator.IMPLICIT_CAST || (init.argument as? IrGetValue)?.symbol != (test.argument as IrGetValue).symbol) return null
            val comparisons = ArrayList<IrExpression>()
            while (list.size > 1) {
                val differs = guard(next(), false) as? IrCall ?: return null
                if (differs.symbol.owner.name.asString() != "not" || differs.arguments.size != 1) return null
                comparisons += (differs.arguments[0] as? IrCall)?.takeIf { it.arguments.size == 2 && it.arguments.all { a -> a is IrGetField } } ?: return null
            }
            val last = next() as? IrReturn ?: return null
            if ((last.value as? IrConst)?.value != true || comparisons.isEmpty()) return null
            return GeneratedEquals(self, test, cast, comparisons)
        }

        /** The condition `c` of `if (c) return [answer]`, or null for any other statement. */
        private fun guard(s: IrStatement?, answer: Boolean): IrExpression? {
            val branch = (s as? IrWhen)?.branches?.singleOrNull() ?: return null
            var result: IrStatement = branch.result
            while (result is IrContainerExpression) result = result.statements.singleOrNull() ?: return null
            val value = (result as? IrReturn)?.value as? IrConst ?: return null
            return branch.condition.takeIf { value.value == answer }
        }
    }
}
