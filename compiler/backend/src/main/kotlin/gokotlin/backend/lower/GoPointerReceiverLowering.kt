package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSliceValues
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * Q163: a method of a named non-struct Go type that has a pointer receiver (`func (l *Level) UnmarshalText(...)` of `slog.Level`) needs an addressable receiver
 * in Go; `f().unmarshalText(b)` on a call result is a Go compile error. The receiver that is not a variable or a field is moved into a temporary first,
 * `{ val _t1 = f(); _t1.unmarshalText(b) }`, which Go takes the address of (`_t1.UnmarshalText(b)`); the expression lowering flattens the block.
 *
 * P-799: the `add` of a defined slice type ([GoSliceValues.isAdd], `b = append(b, x)`) must reach the variable that the program reads again, so a receiver that is a copy of the
 * Go slice (a parameter, a `val c = b`, a call result) is reported: the element would be lost without a word.
 */
class GoPointerReceiverLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        for (file in module.files) file.transformChildrenVoid(Rewriter(kit, ctx, file))
    }

    private class Rewriter(private val kit: IrKit, private val ctx: GoktContext, private val file: IrFile) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            val stub = GoStub.ofFunction(callee) ?: return expression
            if (stub.recv != "pointer" || (callee.parent as? IrClass)?.let { GoStub.isValue(it) } != true) return expression
            val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val receiver = expression.arguments.getOrNull(index) ?: return expression
            if (GoSliceValues.isAdd(stub)) {
                lostAdd(receiver, (callee.parent as IrClass).name.asString())?.let { report(expression, it) }
                GoSliceValues.markAdd(expression, inPlace = fn?.let { quiet(it, receiver, expression.arguments.getOrNull(index + 1)) } == true)
                return expression
            }
            val owner = fn ?: return expression
            if (addressable(receiver)) return expression
            val t = kit.temp(owner, receiver)
            expression.arguments[index] = kit.read(t, receiver)
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, listOf(t, expression))
        }

        /** Why an `add` to the [type] that [receiver] reads would be lost, with a way out; null when [receiver] is the variable or field that holds it. */
        private fun lostAdd(receiver: IrExpression, type: String): String? {
            if (receiver is IrGetField) return null
            if (receiver is IrCall) {
                val getter = receiver.symbol.owner
                val property = getter.correspondingPropertySymbol?.owner
                if (property != null && (isFieldRead(getter) || (getter.parent !is IrClass && !property.isDelegated && getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR))) return null
            }
            val v = (receiver as? IrGetValue)?.symbol?.owner
            if (v is IrVariable && v.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && !isCopy(v.initializer)) return null
            val lost = "a $type is a Go slice, so the element would be lost"
            fun own(of: String) = "make a $type of its own: val x = $type(${of}toList()); x.add(...)"
            return when {
                v is IrValueParameter && v.kind == IrParameterKind.Regular && !v.name.isSpecial -> "`add` on the parameter `${v.name}`: $lost for the caller; ${own("${v.name}.")}"
                v is IrValueParameter -> "`add` on the receiver of the function: $lost for the caller; ${own("")}"
                v is IrVariable && v.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE -> "`add` on the loop variable `${v.name}`: $lost for the collection; ${own("${v.name}.")}"
                v is IrVariable && v.origin == IrDeclarationOrigin.DEFINED -> "`add` on `${v.name}`, a copy of another $type: $lost there; call add on that one, or ${own("${v.name}.")}"
                v != null || isCopy(receiver) -> "`add` on a copy of a $type (a list element, a nullable value, a computed or open property, the receiver of `with`, `apply`, `let`): $lost; call add on the variable or final property that holds it, or ${own("...")}, and store x back"
                else -> "`add` on the result of a call: $lost; store the $type first: val x = ...; x.add(...)"
            }
        }

        /** The value of another variable, property or element, whose Go slice a variable with this initialiser shares. */
        private fun isCopy(e: IrExpression?): Boolean = when (e) {
            is IrGetValue, is IrGetField -> true
            is IrTypeOperatorCall -> isCopy(e.argument)
            is IrCall -> e.symbol.owner.correspondingPropertySymbol != null || Builtins.isElementRead(e) || (e.symbol.owner.name.asString() == "CHECK_NOT_NULL" && isCopy(e.arguments[0]))
            else -> false
        }

        /** True when evaluating [element] cannot change the slice that [receiver] reads, so that Go may read it before or after (`b = append(b, x)`). */
        private fun quiet(owner: IrFunction, receiver: IrExpression, element: IrExpression?): Boolean {
            val effects = Effects(owner)
            // a stdlib function of strings and numbers that is Go or rt (`"x".encodeToByteArray()`) runs no code of the program
            fun quiet(e: IrExpression?): Boolean = e == null || (!effects.runsCode(e) && effects.of(e) and Effects.WRITES == 0) ||
                (e is IrCall && Builtins.intrinsic(e.symbol.owner)?.isStatement == false && e.arguments.all { it == null || (it.type.isString() || TypeMapper.isPrimitive(it.type)) && quiet(it) })
            if (quiet(element)) return true
            return receiver is IrGetValue && !changedElsewhere(owner, element!!, receiver.symbol.owner)
        }

        /** Evaluating [element] may change the variable [v] of [owner]: it calls a Go method that does (`b.add(b.pop())`), a lambda or an object captured [v], or a pointer to it exists. */
        private fun changedElsewhere(owner: IrFunction, element: IrExpression, v: IrValueDeclaration): Boolean {
            if (v.capturedByObject == true) return true
            var declared = false
            var elsewhere = false
            element.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitCall(expression: IrCall) {
                    if ((addressOperand(expression) as? IrGetValue)?.symbol == v.symbol) elsewhere = true
                    super.visitCall(expression)
                }
            }, null)
            owner.body?.accept(object : IrVisitorVoid() {
                private var depth = 0
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
                override fun visitVariable(declaration: IrVariable) { if (declaration === v && depth == 0) declared = true; super.visitVariable(declaration) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol && depth > 0) elsewhere = true }
                override fun visitCall(expression: IrCall) {
                    if (Effects.isPtr(expression) && (expression.arguments.firstOrNull() as? IrGetValue)?.symbol == v.symbol) elsewhere = true
                    super.visitCall(expression)
                }
            }, null)
            return !declared || elsewhere
        }

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, "unsupported: $message"))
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
