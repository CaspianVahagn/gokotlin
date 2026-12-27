package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-733: `Result<out T>` is covariant, Go's `*rt.Result[T]` is not. `Result.success(x)` whose value goes to a `Result<W>` (an argument, a result, a variable, a property, a
 * branch of an `if` / `when` / `try` of it) is a `Result.success<W>(x)`: Kotlin infers the narrowest `T` (`Nothing?` for `null`), which Go cannot assign. So is one that
 * is a part of a `Pair` / `Triple` / `a to b`. A `Result` that exists already keeps its type and is converted where it goes (P-744, `rt.WidenResult`); the smart cast
 * of a `Result` that is only the receiver of a member (`v.isSuccess`) is dropped. It runs before the inliners, so their copies have the corrected types.
 */
class ResultTypeArguments : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitVariable(declaration: IrVariable) {
                declaration.initializer?.let { expect(it, declaration.type) }
                super.visitVariable(declaration)
            }

            override fun visitValueParameter(declaration: IrValueParameter) {
                declaration.defaultValue?.let { expect(it.expression, declaration.type) }
                super.visitValueParameter(declaration)
            }

            override fun visitField(declaration: IrField) {
                declaration.initializer?.let { expect(it.expression, declaration.type) }
                super.visitField(declaration)
            }

            override fun visitReturn(expression: IrReturn) {
                (expression.returnTargetSymbol.owner as? IrFunction)?.let { expect(expression.value, it.returnType) }
                super.visitReturn(expression)
            }

            override fun visitSetValue(expression: IrSetValue) {
                expect(expression.value, expression.symbol.owner.type)
                super.visitSetValue(expression)
            }

            override fun visitSetField(expression: IrSetField) {
                expect(expression.value, expression.symbol.owner.type)
                super.visitSetField(expression)
            }

            override fun visitWhen(expression: IrWhen) {
                expect(expression, expression.type)
                super.visitWhen(expression)
            }

            override fun visitCall(expression: IrCall) {
                memberReceiver(expression)
                arguments(expression)
                super.visitCall(expression)
            }

            override fun visitConstructorCall(expression: IrConstructorCall) {
                arguments(expression)
                super.visitConstructorCall(expression)
            }
        })
    }

    /** P-744: a member of `Result` does not depend on the type argument, so a smart cast of its receiver (`v.isSuccess` after `v = Result.success(2)`) converts nothing. */
    private fun memberReceiver(call: IrCall) {
        if ((call.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString() != RESULT) return
        val cast = call.arguments.firstOrNull() as? IrTypeOperatorCall ?: return
        if (cast.operator == IrTypeOperator.IMPLICIT_CAST && cast.argument.type.classFqName?.asString() == RESULT) call.arguments[0] = cast.argument
    }

    private fun arguments(call: IrFunctionAccessExpression) {
        val f = call.symbol.owner
        val map = typeArguments(call) ?: return
        f.parameters.forEachIndexed { i, p ->
            val a = call.arguments.getOrNull(i) ?: return@forEachIndexed
            if (a is IrVararg) {
                val element = a.varargElementType.let { if (map.isEmpty()) it else it.substitute(map) }
                a.elements.forEach { e -> if (e is IrExpression) expect(e, element) }
            } else expect(a, if (map.isEmpty()) p.type else p.type.substitute(map))
        }
    }

    /** The type parameters that the parameter types of [call] can name, with their arguments at this call; null when those of its class are not known. */
    private fun typeArguments(call: IrFunctionAccessExpression): Map<IrTypeParameterSymbol, IrType>? {
        val f = call.symbol.owner
        val map = LinkedHashMap<IrTypeParameterSymbol, IrType>()
        val cls = f.parent as? IrClass
        var own = 0
        if (cls != null && cls.typeParameters.isNotEmpty()) {
            if (call is IrConstructorCall) {
                cls.typeParameters.forEachIndexed { i, p -> map[p.symbol] = call.typeArguments.getOrNull(i) ?: return null }
                own = cls.typeParameters.size
            } else {
                val receiver = (call as IrCall).dispatchReceiver?.type as? IrSimpleType ?: return null
                if (receiver.classOrNull != cls.symbol) return null
                cls.typeParameters.forEachIndexed { i, p -> map[p.symbol] = (receiver.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return null }
            }
        }
        f.typeParameters.forEachIndexed { i, p -> map[p.symbol] = call.typeArguments.getOrNull(own + i) ?: return null }
        return map
    }

    /** [e] goes where a value of [type] is expected: the `Result.success` calls that give its value take the type argument of [type]. */
    private fun expect(e: IrExpression, type: IrType) {
        if (tuple(e, type)) return
        if (type.classFqName?.asString() != RESULT) return
        val wide = ((type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return
        fun walk(x: IrExpression) {
            when (x) {
                is IrCall -> {
                    val f = x.symbol.owner
                    if (!isSuccess(f) || x.typeArguments.singleOrNull() == null) return
                    if (x.typeArguments[0] != wide) {
                        x.typeArguments[0] = wide
                        x.type = f.returnType.substitute(mapOf(f.typeParameters.single().symbol to wide))
                    }
                    val value = x.arguments.lastOrNull() ?: return
                    // the `null` of a `T?` inside a generic declaration is the zero value of `T`, which the type of the constant says
                    if (value is IrConst && value.value == null && wide.classifierOrNull is IrTypeParameterSymbol) value.type = wide
                    // the value may be a `success` of a `Result` itself
                    expect(value, wide)
                }
                is IrWhen -> { if (x.type.classFqName?.asString() == RESULT) x.type = type; x.branches.forEach { walk(it.result) } }
                is IrContainerExpression -> (x.statements.lastOrNull() as? IrExpression)?.let { if (x.type.classFqName?.asString() == RESULT) x.type = type; walk(it) }
                is IrTry -> { if (x.type.classFqName?.asString() == RESULT) x.type = type; walk(x.tryResult); x.catches.forEach { walk(it.result) } }
                is IrTypeOperatorCall -> if (x.operator == IrTypeOperator.IMPLICIT_CAST) walk(x.argument)
                else -> {}
            }
        }
        walk(e)
    }

    /** P-744: the parts of a `Pair(a, b)`, `a to b` or `Triple(a, b, c)` of the tuple type [type]; true when [e] is such a call. */
    private fun tuple(e: IrExpression, type: IrType): Boolean {
        val call = e as? IrFunctionAccessExpression ?: return false
        val f = call.symbol.owner
        val maker = when (f) {
            is IrConstructor -> f.parentAsClass.kotlinFqName.asString().let { it == "kotlin.Pair" || it == "kotlin.Triple" }
            is IrSimpleFunction -> f.kotlinFqName.asString() == "kotlin.to"
        }
        if (!maker) return false
        val parts = (type as? IrSimpleType)?.arguments ?: return true
        if (parts.size == call.arguments.size) parts.forEachIndexed { i, part ->
            val wide = (part as? IrTypeProjection)?.type ?: return@forEachIndexed
            call.arguments[i]?.let { expect(it, wide) }
        }
        return true
    }

    private fun isSuccess(f: IrSimpleFunction): Boolean = f.name.asString() == "success" && f.typeParameters.size == 1 &&
        (f.parent as? IrClass)?.kotlinFqName?.asString() == "$RESULT.Companion"

    private companion object {
        const val RESULT = "kotlin.Result"
    }
}
