package gokotlin.backend

import gokotlin.backend.codegen.FuncTypes
import gokotlin.goast.GoType
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable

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
    fun map(type: IrType): GoType? = fqName(type)?.let(::mapFq) ?: FuncTypes.map(type, ::map) ?: arrayType(type)

    /** Arrays are Go slices (S1-06): `Array<T>` is `[]T` (`out T` of a `vararg` too), `IntArray` is `[]int`. */
    private fun arrayType(type: IrType): GoType? {
        val fq = fqName(type) ?: return null
        if (!Builtins.isArrayClass(fq)) return null
        val elem: GoType? = if (fq == "kotlin.Array") ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type?.let(::map)
        else mapFq(fq.removeSuffix("Array"))
        return elem?.let { GoType.Slice(it) }
    }

    fun mapFq(fq: String): GoType? = PRIMITIVES[fq]?.let { GoType.Named(null, it) }

    fun describe(type: IrType): String = (type as? IrSimpleType)?.let { t -> t.classFqName?.asString()?.plus(if (t.isMarkedNullable()) "?" else "") } ?: type.toString()
}
