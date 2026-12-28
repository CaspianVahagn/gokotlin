package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.IrType

/**
 * A constant of [kind] and any [type]. P-514: Kotlin 2.5 has only a factory for each kind. An `Int` that needs 64 bits (D1) is of the kind `Long` with the type `Int`;
 * a [value] of another class than its [kind] fails here, at the lowering that makes it.
 */
internal fun irConst(startOffset: Int, endOffset: Int, type: IrType, kind: IrConstKind, value: Any?): IrConstImpl = when (kind) {
    IrConstKind.Null -> IrConstImpl.constNull(startOffset, endOffset, type)
    IrConstKind.Boolean -> IrConstImpl.boolean(startOffset, endOffset, type, value as Boolean)
    IrConstKind.Char -> IrConstImpl.char(startOffset, endOffset, type, value as Char)
    IrConstKind.Byte -> IrConstImpl.byte(startOffset, endOffset, type, value as Byte)
    IrConstKind.Short -> IrConstImpl.short(startOffset, endOffset, type, value as Short)
    IrConstKind.Int -> IrConstImpl.int(startOffset, endOffset, type, value as Int)
    IrConstKind.Long -> IrConstImpl.long(startOffset, endOffset, type, value as Long)
    IrConstKind.Float -> IrConstImpl.float(startOffset, endOffset, type, value as Float)
    IrConstKind.Double -> IrConstImpl.double(startOffset, endOffset, type, value as Double)
    IrConstKind.String -> IrConstImpl.string(startOffset, endOffset, type, value as String)
}
