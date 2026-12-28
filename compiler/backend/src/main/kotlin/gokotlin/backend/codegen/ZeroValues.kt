package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable

/**
 * P-289 (ADR-0050, spec 08 X5): `zeroValue<T>()` of `stdlib/src/gokotlin/Interop.kt`, Go's zero value of the type argument. The type parameter is reified, so the call reaches
 * IrToGo only with the type of an inlined call site (or written with a concrete type); [classify] tells whether Go's zero value of that type is a Kotlin value of it.
 *
 * - [Zero.Declared]: Go's zero value is the Kotlin value: a primitive or `String` (`0`, `""`, `false`), a named Go number type (`time.Duration`), a named Go slice type, and every nullable type whose Go form has `nil` as null
 *   (a box `*int64`, a Go struct pointer, an interface, a nullable collection). A variable initialised with it is Go's `var v T`; elsewhere it is `*new(T)`, which
 *   [GoTidy] writes as the literal where the value is only stored (P-410).
 * - [Zero.Struct]: a Go struct is held by its pointer, whose zero value (`nil`) is no non-null value; the zero struct `&pkg.T{}` is (what `T()` makes, GoCalls).
 * - [Zero.Empty] (P-410, Q710): a non-null array (a nil slice is the `null` of a nullable array), a read-only `List` / `Collection` / `Set` / `Map` (P-424, Q1076: `[]T{}`, `map[K]V{}`; a nil one
 *   would be a collection the program did not create, ADR-0019) and a hash-keyed `Set` / `Map` (a nil `*rt.HashSet`): the empty value.
 * - [Zero.Rejected]: everything else, with the reason. A class of the program, also nullable (an object that Go allocates through `ptr(v)`, `new(T)`, skips the constructor,
 *   its defaults and `init`, spec 08 section 0.5), a value class for the same reason ([valueClass]), and so any type of the program (interface, enum, object); a non-null interface, function type or `Any` (nil); a
 *   mutable collection (a nil `*[]E`, a nil map that panics on a write); a named Go map or function type; a generic Go type; a type parameter (the Go function of an
 *   inline function that a reference names, whose type is not known).
 */
object ZeroValues {
    sealed interface Zero {
        data object Declared : Zero
        data object Struct : Zero
        /** P-410 (Q710): Go's zero value is no Kotlin value, an empty one is: a non-null array (a nil slice would be `null` of `IntArray?`), a hash-keyed `Set` / `Map`. */
        data object Empty : Zero
        data class Rejected(val why: String) : Zero
    }

    /** True for a call of `kotlin.zeroValue`. */
    fun isZeroValue(c: IrCall): Boolean {
        val callee = c.symbol.owner
        return callee.name.asString() == "zeroValue" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" && c.arguments.isEmpty()
    }

    /** The `zeroValue` call that [e] is, also behind an implicit cast; null for anything else. */
    fun call(e: IrExpression?): IrCall? {
        var x = e
        while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST) x = x.argument
        return (x as? IrCall)?.takeIf(::isZeroValue)
    }

    private const val COLLECTIONS = "kotlin.collections."
    private val READ_ONLY = setOf("List", "Collection", "Set", "Map")

    fun classify(t: IrType): Zero {
        val shown = shortName(t)
        fun rejected(why: String) = Zero.Rejected("zeroValue<$shown>(): $why")
        if (t !is IrSimpleType) return rejected("the type has no Go zero value")
        if (TypeMapper.isTypeParam(t)) {
            return rejected("the type parameter is not known here (the Go function of an inline function that a reference `::f` names): call zeroValue in an inline function whose type parameter is reified, at a call with the type")
        }
        TypeMapper.userClass(t)?.let { c -> return rejected(if (c.isValue) valueClass(c, t.isMarkedNullable()) else userClass(c)) }
        if (t.isMarkedNullable()) {
            val nil = TypeMapper.map(t) != null && (TypeMapper.isNilable(t) || TypeMapper.isNullableCollection(t)) && !TypeMapper.isOpt(t)
            return if (nil) Zero.Declared else rejected("the nullable type has no Go form in which nil is null")
        }
        if (TypeMapper.isPrimitive(t)) return Zero.Declared
        val fq = t.classFqName?.asString()
        val collection = fq?.takeIf { it.startsWith(COLLECTIONS) }?.removePrefix(COLLECTIONS)
        if (collection != null && collection in READ_ONLY) {
            return when (TypeMapper.map(t)) {
                // P-424 (Q1076): a nil slice or map reads as empty but is no empty collection (ADR-0019: the collections of the program are never nil): the empty literal
                is GoType.Slice, is GoType.Map -> Zero.Empty
                null -> rejected("the collection has no Go type")
                // P-410 (Q710): a set or map of keys stored by hash code (`*rt.HashMap`, P-25) is a pointer whose nil is no set: the empty one (`rt.HashSetOf[E]()`)
                else -> if (hashed(t) != null) Zero.Empty else rejected("the collection is a Go pointer, whose zero value is nil; use $shown? if null is meant")
            }
        }
        // P-410 (Q710): an array is a Go slice whose nil is the `null` of the nullable array: the empty slice (`[]int{}`), as `IntArray(0)`
        if (fq != null && Builtins.isArrayClass(fq)) return if (TypeMapper.map(t) is GoType.Slice) Zero.Empty else rejected("the array has no Go type")
        if (collection != null && collection.startsWith("Mutable")) {
            return rejected("Go's zero value of a mutable collection (a nil `*[]E`, a nil map) cannot be written to; use the read-only type (List, Set, Map), or a variable that holds an empty collection")
        }
        TypeMapper.goClass(t)?.let { c -> return goClass(c)?.let(::rejected) ?: if (GoStub.isStruct(c)) Zero.Struct else Zero.Declared }
        return rejected("Go's zero value of the type (nil) is no non-null value of it; use $shown? if null is meant")
    }

    /** P-410 (Q710): the `rt.HashSet` / `rt.HashMap` type that the hash-keyed collection [t] is, null for any other type. */
    fun hashed(t: IrType): GoType.Named? =
        ((TypeMapper.map(t) as? GoType.Pointer)?.elem as? GoType.Named)?.takeIf { it.pkg == "rt" && (it.name == "HashSet" || it.name == "HashMap") }

    /** Why a type of the program has no zero value: an object that Go makes skips what Kotlin runs to make one (spec 08 section 0.5). */
    private fun userClass(c: IrClass): String {
        val name = c.name.asString()
        return when (c.kind) {
            ClassKind.INTERFACE -> "$name is an interface of the program, whose Go zero value is nil, no value of it; pass an instance of a class"
            ClassKind.ENUM_CLASS -> "$name is an enum class of the program, whose Go zero value is the ordinal 0, which no code of the program chose; pass the entry"
            ClassKind.OBJECT -> "$name is an object of the program, whose Go zero value is a nil pointer; use the object itself"
            else -> "$name is a class of the program, whose Go zero value is a nil pointer, and an object that Go makes for it (`new($name)`) skips the constructor, its defaults and `init`; pass an instance (`text.decodeJson($name())` of gokotlin.json)"
        }
    }

    /**
     * P-786 (Q824): why a value class has none. It is no pointer in Go: its zero value is a value (`UserId("")`, `Segment{}`; `null` for a nullable one), but one that Go makes runs neither the
     * constructor nor `init`. The way out is the constructor, written out where every parameter has a plain literal.
     */
    private fun valueClass(c: IrClass, nullable: Boolean): String {
        val name = c.name.asString()
        val ctor = c.constructors.first { it.isPrimary }
        val types = ctor.parameters.filter { it.kind == IrParameterKind.Regular }.map { it.type }
        val zero = if (nullable) "whose Go zero value is `null`, but a value that Go stores there" else "whose Go zero value"
        val why = "$name is a value class of the program, $zero skips the constructor and its `init`"
        val orNull = if (nullable) "use `null` or " else ""
        if (ctor.visibility != DescriptorVisibilities.PUBLIC) return "$why; ${orNull}take a $name that the class itself makes"
        val literals = types.map(::literal)
        if (null in literals) return "$why; ${orNull}call the constructor; for JSON, decode a class with `var` properties and build the $name from it"
        val decode = types.singleOrNull()?.let { t ->
            val property = shortName(t)
            val code = if (nullable && !t.isMarkedNullable()) "text.decodeJson<$property?>()?.let { $name(it) }" else "$name(text.decodeJson<$property>())"
            "decode the property, `$code` of gokotlin.json"
        } ?: "decode a class with `var` properties and build the $name from it"
        return "$why; ${orNull}call the constructor, `$name(${literals.joinToString(", ")})`; for JSON, $decode"
    }

    /** The Kotlin literal of the zero value of a primitive, a `String` or a nullable type; null for any other type. */
    private fun literal(t: IrType): String? = if (t.isMarkedNullable()) "null" else when (t.classFqName?.asString()) {
        "kotlin.String" -> "\"\""
        "kotlin.Boolean" -> "false"
        "kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte" -> "0"
        "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte" -> "0u"
        "kotlin.Double" -> "0.0"
        "kotlin.Float" -> "0f"
        else -> null
    }

    /** Null when the Go type [c] has a zero value that is a non-null Kotlin value of it, else the reason. */
    private fun goClass(c: IrClass): String? {
        if (c.typeParameters.isNotEmpty()) return "a generic Go type has no zero value here"
        if (GoStub.isInterface(c)) return "the zero value of a Go interface is nil, no non-null value of it"
        if (GoStub.isStruct(c)) return null
        if (GoStub.isValue(c)) {
            // a named number type has its conversion `Duration(1L)`, a named slice type its empty constructor (P-158); a named map, function or other type has neither
            val ctors: List<IrConstructor> = c.constructors.toList()
            val number = ctors.any { k -> GoStub.of(k)?.recv == "convert" && k.parameters.singleOrNull()?.let { p -> TypeMapper.isPrimitive(p.type) } == true }
            if (number || ctors.any { k -> GoStub.of(k)?.recv == "empty" }) return null
        }
        return "Go's zero value of the type (a nil map or function, or not known) is no non-null value of it"
    }

    /** `MutableList<String>`, `User?`, `Function0<Unit>`: the type as the program writes it, without packages. */
    fun shortName(t: IrType): String {
        val s = t as? IrSimpleType ?: return t.toString()
        val q = if (s.isMarkedNullable()) "?" else ""
        TypeMapper.typeParameter(s)?.let { return it.name.asString() + q }
        val name = s.classFqName?.shortName()?.asString() ?: return TypeMapper.describe(t)
        val args = s.arguments.map { a -> (a as? IrTypeProjection)?.type?.let(::shortName) ?: "*" }
        return name + (if (args.isEmpty()) "" else args.joinToString(", ", "<", ">")) + q
    }
}
