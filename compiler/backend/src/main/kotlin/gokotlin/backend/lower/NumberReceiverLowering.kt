package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-542 (PH-027): a `Number` is Go's `any`, so the receiver of `val Number.m get() = Meters(toDouble())` is boxed at the call and a type switch in the getter finds its type again.
 * Where the call knows the type and the function is small, the call is the function's expression with the conversion of that type:
 *
 *     30.m    ->  Meters(30.0)       `NewMeters(30.0)`, before `Number_getM(30)`
 *
 * Small is: a top-level function or getter whose only parameter is the `Number` receiver, whose body is one expression of at most [LIMIT] calls, constants and reads that uses the
 * receiver for `toInt()`, `toDouble()` and the like only, and names nothing that is not public (the expression may land in another package). Everything else keeps the call and its box.
 * The argument is evaluated once and first, as before: one that is no constant or `val` is held in a temporary, which [SingleUseTemporaries] drops where it may.
 */
class NumberReceiverLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val bodies = HashMap<IrSimpleFunction, IrExpression?>()
        for (file in module.files) file.transformChildrenVoid(Rewriter(IrKit(ctx), bodies))
    }

    private class Rewriter(private val kit: IrKit, private val bodies: HashMap<IrSimpleFunction, IrExpression?>) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val arg = expression.arguments.singleOrNull() ?: return expression
            val number = arg.type.takeIf { !it.isMarkedNullable() && it.fq() in PRIMITIVES }?.classOrNull?.owner ?: return expression
            val callee = expression.symbol.owner
            val body = bodies.getOrPut(callee) { smallBody(callee) } ?: return expression
            val held = if (arg is IrConst || kit.isStable(arg) || isStableField(arg)) null else kit.temp(fn ?: return expression, arg)
            val receiver = callee.parameters.single()
            val copy = body.deepCopyWithSymbols(fn).transform(object : IrElementTransformerVoid() {
                override fun visitExpression(expression: IrExpression): IrExpression {
                    expression.transformChildrenVoid(this)
                    return expression
                }

                override fun visitCall(expression: IrCall): IrExpression {
                    if (!isConversionOf(expression, receiver)) return super.visitCall(expression)
                    val name = expression.symbol.owner.name
                    if (arg is IrConst && name.asString() == "toDouble") return IrConstImpl.double(arg.startOffset, arg.endOffset, expression.type, (arg.value as Number).toDouble())
                    val own = number.declarations.first { it is IrSimpleFunction && it.name == name && it.parameters.size == 1 } as IrSimpleFunction
                    return IrCallImpl(expression.startOffset, expression.endOffset, own.returnType, own.symbol, 0, null, null).also {
                        it.arguments[0] = if (held != null) kit.read(held, arg) else if (arg is IrConst) IrConstImpl(arg.startOffset, arg.endOffset, arg.type, arg.kind, arg.value) else arg.deepCopyWithSymbols(fn)
                    }
                }
            }, null)
            // the code belongs to the line of the call
            copy.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.startOffset = expression.startOffset
                    element.endOffset = expression.endOffset
                    element.acceptChildren(this, null)
                }
            }, null)
            return if (held == null) copy else IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, null, listOf(held, copy))
        }
    }

    private companion object {
        const val LIMIT = 8
        val PRIMITIVES = setOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long", "kotlin.Float", "kotlin.Double")
        val CONVERSIONS = setOf("toByte", "toShort", "toInt", "toLong", "toFloat", "toDouble")

        fun isConversionOf(c: IrCall, receiver: IrValueParameter): Boolean =
            c.symbol.owner.name.asString() in CONVERSIONS && (c.symbol.owner.parent as? IrClass)?.let { it.name.asString() == "Number" } == true &&
                (c.arguments.singleOrNull() as? IrGetValue)?.symbol == receiver.symbol

        /** The expression that [f] returns when a call may be replaced by it (see the class comment); null otherwise. */
        fun smallBody(f: IrSimpleFunction): IrExpression? {
            val receiver = f.parameters.singleOrNull()?.takeIf { it.kind == IrParameterKind.ExtensionReceiver && !it.type.isMarkedNullable() && it.type.fq() == "kotlin.Number" } ?: return null
            if (f.parent !is IrFile || f.typeParameters.isNotEmpty() || f.isInline || f.isSuspend || f.isExternal || f.isExpect || inLibraryPackage(f)) return null
            val e = when (val b = f.body) {
                is IrExpressionBody -> b.expression
                is IrBlockBody -> (b.statements.singleOrNull() as? IrReturn)?.takeIf { it.returnTargetSymbol == f.symbol }?.value
                else -> null
            } ?: return null
            if (e.type != f.returnType) return null
            var nodes = 0
            var fits = true
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    nodes++
                    when (element) {
                        is IrCall -> if (isConversionOf(element, receiver)) return else if (!isPublic(element.symbol.owner)) fits = false
                        is IrConstructorCall -> if (!isPublic(element.symbol.owner)) fits = false
                        is IrConst -> {}
                        else -> fits = false // the receiver as a value, a lambda, a branch
                    }
                    if (fits) element.acceptChildren(this, null)
                }
            }, null)
            return e.takeIf { fits && nodes <= LIMIT }
        }

        fun isPublic(d: IrDeclaration): Boolean {
            var at: IrDeclaration? = d
            while (at != null) {
                if (at is IrDeclarationWithVisibility && at.visibility != DescriptorVisibilities.PUBLIC) return false
                at = at.parent as? IrDeclaration
            }
            return true
        }
    }
}
