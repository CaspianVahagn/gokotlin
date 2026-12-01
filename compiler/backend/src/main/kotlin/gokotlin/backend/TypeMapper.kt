package gokotlin.backend

import gokotlin.goast.GoType
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable

/** Kotlin -> Go type mapping for the primitives of dialect rules D1-D9; everything else is unsupported for now. */
object TypeMapper {
    private val PRIMITIVES: Map<String, String> = linkedMapOf(
        "kotlin.Int" to "int",
        "kotlin.Long" to "int64",
        "kotlin.Double" to "float64",
        "kotlin.Boolean" to "bool",
        "kotlin.String" to "string",
    )

    /** Go types that an untyped constant of the same Kotlin type defaults to (so `x := 0` keeps the Kotlin type). */
    val CONST_DEFAULTS: Set<String> = linkedSetOf("kotlin.Int", "kotlin.Double", "kotlin.Boolean", "kotlin.String")

    fun fqName(type: IrType): String? = if (type is IrSimpleType && !type.isMarkedNullable()) type.classFqName?.asString() else null

    fun isUnit(type: IrType): Boolean = type is IrSimpleType && !type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.Unit"

    /** Null when [type] has no Go mapping yet; the caller reports "unsupported: type ...". */
    fun map(type: IrType): GoType? = fqName(type)?.let { PRIMITIVES[it] }?.let { GoType.Named(null, it) }

    fun describe(type: IrType): String = (type as? IrSimpleType)?.let { t -> t.classFqName?.asString()?.plus(if (t.isMarkedNullable()) "?" else "") } ?: type.toString()
}
