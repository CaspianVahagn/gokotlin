package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationContainer
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-714: Kotlin has `..`, `..<`, `until`, `downTo` and `in` for every pair of `Byte`, `Short`, `Int` and `Long`. A range of two types is the range of the wider of them
 * (`Int` at least: `IntRange` / `LongRange`), so each such call becomes the call of one type over converted operands, `1..n` with `n: Long` is `1L..n`, and `i in 1L..n`
 * with `i: Int` is `i.toLong() in 1L..n`. The later passes ([RangeValueLowering], [RangeContainsLowering], [ForLoopsLowering], [RangeLimits]) then see ranges of one type
 * only. A constant is converted here, so the Go loop `for i := int64(1); i <= n; i++` is the one of two equal types. An `Int` has 64 bits in Go (D1), so converting a `Long`
 * to it loses nothing: `x in 1..5` of a `Long` `x` compares `int(x)`.
 */
class MixedRangeLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) if (UserCode.isUser(file)) file.transformChildrenVoid(Rewriter(ctx))
    }

    private companion object {
        val TYPES = setOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long")
    }

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            return range(expression) ?: contains(expression) ?: expression
        }

        /** `rangeTo` / `rangeUntil` of an integer type and `until` / `downTo` of `kotlin.ranges`, of operands that are not both of the element type of the result. */
        private fun range(call: IrCall): IrExpression? {
            val f = call.symbol.owner
            val name = f.name.asString()
            val member = name == "rangeTo" || name == "rangeUntil"
            if (!member && name != "until" && name != "downTo" || call.arguments.size != 2) return null
            val a = call.arguments[0] ?: return null
            val b = call.arguments[1] ?: return null
            val owner = f.parent
            if (if (member) (owner as? IrClass)?.kotlinFqName?.asString() !in TYPES else (owner as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.ranges") return null
            val left = f.parameters[0].type.fq()?.takeIf { it in TYPES } ?: return null
            val right = f.parameters[1].type.fq()?.takeIf { it in TYPES } ?: return null
            val element = if (left == "kotlin.Long" || right == "kotlin.Long") "kotlin.Long" else "kotlin.Int"
            if (left == element && right == element) return null
            val functions = if (member) (if (element == "kotlin.Long") ctx.irBuiltIns.longClass else ctx.irBuiltIns.intClass).owner.functions
            else (owner as IrDeclarationContainer).declarations.asSequence().filterIsInstance<IrSimpleFunction>()
            val same = functions.first { it.name.asString() == name && it.parameters.size == 2 && it.parameters.all { p -> p.type.fq() == element } }
            return call(call, same, convert(a, left, element), convert(b, right, element))
        }

        /** `x in r` of an `IntRange` / `LongRange` and an `x` of another integer type: the member of the range, of the converted `x`. */
        private fun contains(call: IrCall): IrExpression? {
            val f = call.symbol.owner
            if (f.name.asString() != "contains" || call.arguments.size != 2 || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.ranges") return null
            val of = f.parameters[1].type.fq()?.takeIf { it in TYPES } ?: return null
            val cls = f.parameters[0].type.classOrNull?.owner ?: return null
            val member = cls.functions.firstOrNull { it.name.asString() == "contains" && it.parameters.size == 2 && it.parameters[1].type.fq() in TYPES } ?: return null
            val element = member.parameters[1].type.fq()?.takeIf { it != of } ?: return null // `contains(Int?)` of the same type is the stdlib's own
            return call(call, member, call.arguments[0] ?: return null, convert(call.arguments[1] ?: return null, of, element))
        }

        private fun call(at: IrCall, f: IrSimpleFunction, a: IrExpression, b: IrExpression): IrExpression =
            IrCallImpl(at.startOffset, at.endOffset, f.returnType, f.symbol, 0, at.origin, null).also {
                it.arguments[0] = a
                it.arguments[1] = b
            }

        /** [e] of the type [from] as a value of the type [to]: a constant of [to], else `e.toInt()` / `e.toLong()`. */
        private fun convert(e: IrExpression, from: String, to: String): IrExpression {
            if (from == to) return e
            val long = to == "kotlin.Long"
            val type = if (long) ctx.irBuiltIns.longType else ctx.irBuiltIns.intType
            val c = (e as? IrConst)?.value as? Number
            if (c != null) return if (long) IrConstImpl(e.startOffset, e.endOffset, type, IrConstKind.Long, c.toLong())
            else IrConstImpl(e.startOffset, e.endOffset, type, IrConstKind.Int, c.toInt())
            val cls = when (from) {
                "kotlin.Byte" -> ctx.irBuiltIns.byteClass
                "kotlin.Short" -> ctx.irBuiltIns.shortClass
                "kotlin.Int" -> ctx.irBuiltIns.intClass
                else -> ctx.irBuiltIns.longClass
            }
            val name = if (long) "toLong" else "toInt"
            val f = cls.owner.functions.first { it.name.asString() == name && it.parameters.size == 1 }
            return IrCallImpl(e.startOffset, e.endOffset, type, f.symbol, 0, GoktOrigins.RANGE_CONVERSION, null).also { it.arguments[0] = e }
        }
    }
}
