package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * Q163: a method of a named non-struct Go type that has a pointer receiver (`func (l *Level) UnmarshalText(...)` of `slog.Level`) needs an addressable receiver
 * in Go; `f().unmarshalText(b)` on a call result is a Go compile error. The receiver that is not a variable or a field is moved into a temporary first,
 * `{ val _t1 = f(); _t1.unmarshalText(b) }`, which Go takes the address of (`_t1.UnmarshalText(b)`); the expression lowering flattens the block.
 */
class GoPointerReceiverLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        for (file in module.files) file.transformChildrenVoid(Rewriter(kit))
    }

    private class Rewriter(private val kit: IrKit) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val owner = fn ?: return expression
            val callee = expression.symbol.owner
            val stub = GoStub.ofFunction(callee) ?: return expression
            if (stub.recv != "pointer" || (callee.parent as? IrClass)?.let { GoStub.isValue(it) } != true) return expression
            val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val receiver = expression.arguments.getOrNull(index) ?: return expression
            if (addressable(receiver)) return expression
            val t = kit.temp(owner, receiver)
            expression.arguments[index] = kit.read(t, receiver)
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, listOf(t, expression))
        }

        /** A variable, a field, or the read of a property that is one (Go's `x`, `p.f`, `x.F`). */
        private fun addressable(e: IrExpression): Boolean = when (e) {
            is IrGetValue, is IrGetField -> true
            is IrCall -> {
                val getter = e.symbol.owner
                val property = getter.correspondingPropertySymbol?.owner
                property != null && property.getter === getter && (GoStub.ofFunction(getter) != null || getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR)
            }
            else -> false
        }
    }
}
