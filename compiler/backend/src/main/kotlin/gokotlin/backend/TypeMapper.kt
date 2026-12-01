package gokotlin.backend

import gokotlin.backend.codegen.FuncTypes
import gokotlin.goast.GoType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.superTypes

/** Kotlin -> Go type mapping for the primitives of dialect rules D1-D9; everything else is unsupported for now. */
object TypeMapper {
    private val PRIMITIVES: Map<String, String> = linkedMapOf(
        "kotlin.Int" to "int",
        "kotlin.Long" to "int64",
        "kotlin.Short" to "int16",
        "kotlin.Byte" to "int8",
        "kotlin.Double" to "float64",
        "kotlin.Float" to "float32",
        "kotlin.Char" to "rune",
        // unsigned types (D4): declared for when the stdlib gets them, nothing produces them yet
        "kotlin.UInt" to "uint",
        "kotlin.ULong" to "uint64",
        "kotlin.UShort" to "uint16",
        "kotlin.UByte" to "uint8",
        "kotlin.Boolean" to "bool",
        "kotlin.String" to "string",
    )

    /** Go types that an untyped constant of the same Kotlin type defaults to (so `x := 0` keeps the Kotlin type). */
    val CONST_DEFAULTS: Set<String> = linkedSetOf("kotlin.Int", "kotlin.Double", "kotlin.Boolean", "kotlin.String", "kotlin.Char")

    fun fqName(type: IrType): String? = if (type is IrSimpleType && !type.isMarkedNullable()) type.classFqName?.asString() else null

    fun isUnit(type: IrType): Boolean = type is IrSimpleType && !type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.Unit"

    /** Null when [type] has no Go mapping yet; the caller reports "unsupported: type ...". */
    fun map(type: IrType): GoType? = fqName(type)?.let(::mapFq) ?: FuncTypes.map(type, ::map) ?: arrayType(type) ?: collectionType(type) ?: classType(type) ?: boxedType(type) ?: anyType(type)

    /** `Any` / `Any?` is the Go empty interface `any` (S3-08): a value of any Go type, `nil` for `Any?` (null). */
    private fun anyType(type: IrType): GoType? = if (isAny(type)) GoType.Named(null, "any") else null

    /** True for `kotlin.Any`, nullable or not. */
    fun isAny(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Any"

    /** True for a non-null primitive of the table above (`Int`, `Long`, `String`, ...): the Go types a type test of an `Any` can name (S3-08). */
    fun isPrimitive(type: IrType): Boolean = fqName(type)?.let { PRIMITIVES.containsKey(it) } == true

    // ------------------------------------------------------------ nullable value types (S3-09)

    /**
     * The Go type of the value inside a nullable value type: `Int?` -> `int`, `String?` -> `string`, `Color?` -> `Color`; null for anything else
     * (including a nullable class or interface, whose Go type already has `nil`). A nullable value is a pointer to a box that is never written after
     * it was made, so copying the pointer is copying the value.
     */
    fun boxedElem(type: IrType): GoType? {
        if (type !is IrSimpleType || !type.isMarkedNullable()) return null
        val inner = type.makeNotNull()
        val fq = fqName(inner)
        if (fq != null && fq != "kotlin.text.StringBuilder") PRIMITIVES[fq]?.let { return GoType.Named(null, it) }
        return if (isEnum(inner)) classType(inner) else null
    }

    private fun boxedType(type: IrType): GoType? = boxedElem(type)?.let { GoType.Pointer(it) }

    /** True for a nullable type that is a pointer to a box: `Int?`, `String?`, `Color?` (S3-09). */
    fun isBoxed(type: IrType): Boolean = boxedElem(type) != null

    /** The non-null Kotlin type behind a boxed nullable type: `Int?` -> `Int`. */
    fun unboxedFq(type: IrType): String? = (type as? IrSimpleType)?.takeIf { it.isMarkedNullable() }?.makeNotNull()?.let { fqName(it) }

    // ------------------------------------------------------------ user classes (S3-01)

    /** The Go name of a user class, set by [withClassNames] while a module is generated; null for any class that is not one. */
    private val classNames = ThreadLocal<((IrClass) -> String?)?>()

    /**
     * Runs [body] with [names] telling the Go type name of every user class. The mapping of a class type needs the final Go name (`GoNaming`),
     * which no `IrType` carries; this keeps the many `TypeMapper.map` callers free of a naming parameter.
     */
    fun <T> withClassNames(names: (IrClass) -> String?, body: () -> T): T {
        val saved = classNames.get()
        classNames.set(names)
        try { return body() } finally { classNames.set(saved) }
    }

    /** The user class a type is an instance of (nullable or not), or null. */
    fun userClass(type: IrType): IrClass? {
        val c = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        return c.takeIf { classNames.get()?.invoke(it) != null }
    }

    /**
     * A final class is `*T` and a nullable one the same pointer with `nil` as null (D11); an interface is the Go interface value of the
     * same name, nullable or not (`nil` is null, S3-05). Other kinds of class (enum, open ...) have their own ticket and no mapping before it.
     */
    private fun classType(type: IrType): GoType? {
        val c = userClass(type) ?: return null
        val name = classNames.get()!!.invoke(c)!!
        if (c.typeParameters.isNotEmpty()) return null
        return when {
            c.kind == ClassKind.CLASS && c.modality == Modality.FINAL && !c.isData && !c.isValue && !c.isInner -> GoType.Pointer(GoType.Named(null, name))
            c.kind == ClassKind.INTERFACE -> GoType.Named(null, name)
            // an open or abstract class is the Go interface of its virtual methods, nil is null (S3-06, ADR-0002)
            isOpenClass(c) && !c.isData && !c.isValue && !c.isInner -> GoType.Named(null, name)
            // an enum is its ordinal; a nullable enum would be `*Color` (S3-09) and has no mapping yet
            c.kind == ClassKind.ENUM_CLASS && !type.isMarkedNullable() -> GoType.Named(null, name)
            else -> null
        }
    }

    /** True when [type] is an enum class (nullable or not), whether or not it has a Go name yet: for lowerings, which run before naming. */
    fun isEnumClass(type: IrType): Boolean = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.kind == ClassKind.ENUM_CLASS

    /** True for a (non-null) enum type: the Go `type Color int`. */
    fun isEnum(type: IrType): Boolean = userClass(type)?.kind == ClassKind.ENUM_CLASS && classType(type) != null

    /** True for a class that can have subclasses (`open`, `abstract`): it has the `self` field and the virtual-method interface (S3-06, ADR-0002). */
    fun isOpenClass(c: IrClass): Boolean = c.kind == ClassKind.CLASS && (c.modality == Modality.OPEN || c.modality == Modality.ABSTRACT)

    /** The direct superclass of a plain class (not `Any`, not an interface), or null. */
    fun superclass(c: IrClass): IrClass? {
        if (c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT) return null
        return c.superTypes.mapNotNull { (it as? IrSimpleType)?.classOrNull?.takeIf { s -> s.isBound }?.owner }
            .firstOrNull { it.kind == ClassKind.CLASS && it.kotlinFqName.asString() != "kotlin.Any" }
    }

    /** True when a value of [type] can be `null` in Go as `nil`: a class reference or an interface value (nullable or not). */
    fun isNilable(type: IrType): Boolean = classType(type).let { it is GoType.Pointer || (it is GoType.Named && isInterface(type)) } || isBoxed(type) || isAny(type)

    /** True when [type] is a Go interface of a user interface or open class (an assignment of a nullable class reference to it needs a nil check, S3-05). */
    fun isInterface(type: IrType): Boolean = userClass(type)?.let { it.kind == ClassKind.INTERFACE || isOpenClass(it) } == true && classType(type) != null

    private const val COLLECTIONS = "kotlin.collections."
    private const val ENUM_ENTRIES = "kotlin.enums.EnumEntries"
    private val SLICE_TYPES = setOf("List", "Collection", "Iterable")
    private val MAP_TYPES = setOf("Map", "MutableMap")
    private val SET_TYPES = setOf("Set", "MutableSet")

    /** The key types of a Go `map` that keep Kotlin's `equals` (Q11): primitives that compare by value, and `String`. `Float`/`Double` differ for NaN and `-0.0`. */
    private val KEY_TYPES: Set<String> = linkedSetOf(
        "kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Char", "kotlin.Boolean", "kotlin.String",
        "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte",
    )

    /** True for `MutableList<E>`: the one collection that is a pointer to a slice (ADR-0004). */
    fun isMutableList(type: IrType): Boolean = fqName(type) == COLLECTIONS + "MutableList"

    /** True for a read-only view that is a Go slice: `List`, `Collection`, `Iterable`. */
    fun isSliceView(type: IrType): Boolean = fqName(type)?.let { (it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS) in SLICE_TYPES) || it == ENUM_ENTRIES } == true

    fun isSet(type: IrType): Boolean = fqName(type)?.let { it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS) in SET_TYPES } == true

    /**
     * Collections (D13, D14, ADR-0004): `List<E>` / `Collection<E>` / `Iterable<E>` are `[]E`, `MutableList<E>` is `*[]E`,
     * `Map` / `MutableMap` are `map[K]V`, `Set` / `MutableSet` are `map[E]struct{}`. Null when an element type has no Go type or a key type
     * is not [KEY_TYPES]; [keyProblem] tells the reason.
     */
    private fun collectionType(type: IrType): GoType? {
        val fq = fqName(type) ?: return null
        // `Color.entries` is a read-only list: the slice of the entries
        if (fq == ENUM_ENTRIES) return ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type?.let(::map)?.let { GoType.Slice(it) }
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        val args = (type as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.type }
        if (keyProblem(type) != null) return null
        return when {
            name in SLICE_TYPES && args.size == 1 -> args[0]?.let(::map)?.let { GoType.Slice(it) }
            name == "MutableList" && args.size == 1 -> args[0]?.let(::map)?.let { GoType.Pointer(GoType.Slice(it)) }
            name in SET_TYPES && args.size == 1 -> args[0]?.let(::map)?.let { GoType.Map(it, GoType.Struct()) }
            name in MAP_TYPES && args.size == 2 -> {
                val k = args[0]?.let(::map) ?: return null
                val v = args[1]?.let(::map) ?: return null
                GoType.Map(k, v)
            }
            else -> null
        }
    }

    /** Why a `Map` / `Set` type, or a type that has one as an argument, has no Go type because of its key (Q11), or null. */
    fun keyProblem(type: IrType): String? {
        for (a in (type as? IrSimpleType)?.arguments.orEmpty()) (a as? IrTypeProjection)?.type?.let { t -> keyProblem(t)?.let { return it } }
        val fq = fqName(type) ?: return null
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        if (name !in MAP_TYPES && name !in SET_TYPES) return null
        val key = ((type as IrSimpleType).arguments.firstOrNull() as? IrTypeProjection)?.type ?: return null
        val kfq = fqName(key)
        if (kfq != null && kfq in KEY_TYPES) return null
        if (isEnum(key)) return null // an enum is an int: equality is identity, as in Kotlin
        val what = if (name in SET_TYPES) "set element" else "map key"
        return "$what type ${describe(key)} (only primitive integers, Char, Boolean and String keep Kotlin's equals as a Go map key; class-typed keys are Q11)"
    }

    /** Arrays are Go slices (S1-06): `Array<T>` is `[]T` (`out T` of a `vararg` too), `IntArray` is `[]int`. */
    private fun arrayType(type: IrType): GoType? {
        val fq = fqName(type) ?: return null
        if (!Builtins.isArrayClass(fq)) return null
        val elem: GoType? = if (fq == "kotlin.Array") ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type?.let(::map)
        else mapFq(fq.removeSuffix("Array"))
        return elem?.let { GoType.Slice(it) }
    }

    fun mapFq(fq: String): GoType? = PRIMITIVES[fq]?.let { GoType.Named(null, it) }
        // S2-07: the text buffer is a `*strings.Builder`; its package is imported by the constructor template (`new(strings.Builder)`)
        ?: if (fq == "kotlin.text.StringBuilder") GoType.Pointer(GoType.Named("strings", "Builder")) else null

    fun describe(type: IrType): String = (type as? IrSimpleType)?.let { t -> t.classFqName?.asString()?.plus(if (t.isMarkedNullable()) "?" else "") } ?: type.toString()
}
