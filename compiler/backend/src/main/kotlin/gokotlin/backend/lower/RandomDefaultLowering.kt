package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-503: the object `Random.Default` (written `Random`) is `rt.DefaultRandom`, a `*rt.Random` as any other: a call on it is the member of `Random` on the value
 * `defaultRandom()` of the stdlib, the object as a value is that too. Runs before the passes that make the members of a companion object package functions.
 */
class RandomDefaultLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val value = module.files.filter { it.packageFqName.asString() == "kotlin.random" }.flatMap { it.declarations }
            .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "defaultRandom" }?.symbol ?: return
        lateinit var entry: IrFileEntry
        val rewriter = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                val f = expression.symbol.owner
                if ((f.parent as? IrClass)?.kotlinFqName?.asString() == DEFAULT && f.isFakeOverride) {
                    f.overriddenSymbols.singleOrNull()?.let { member ->
                        val call = IrCallImpl(expression.startOffset, expression.endOffset, expression.type, member, expression.typeArguments.size, expression.origin, null)
                        for (i in expression.arguments.indices) call.arguments[i] = expression.arguments[i]
                        for (i in expression.typeArguments.indices) call.typeArguments[i] = expression.typeArguments[i]
                        return super.visitCall(call)
                    }
                }
                return super.visitCall(expression)
            }

            // P-885: `Random::nextInt`, as the call
            override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
                val f = expression.symbol.owner as? IrSimpleFunction
                if ((f?.parent as? IrClass)?.kotlinFqName?.asString() == DEFAULT && f.isFakeOverride) f.overriddenSymbols.singleOrNull()?.let { expression.symbol = it }
                return super.visitFunctionReference(expression)
            }

            override fun visitGetObjectValue(expression: IrGetObjectValue): IrExpression =
                if (expression.symbol.owner.kotlinFqName.asString() != DEFAULT) expression else default(expression)

            // its type is `Random`: a temporary that holds it needs a Go type (`deque.indices.random()`, P-877)
            private fun default(at: IrExpression) = IrCallImpl(at.startOffset, at.endOffset, value.owner.returnType, value, 0, null, null)

            // P-885: for Go the type of the object is `Random`, which every seeded one has too
            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
                super.visitTypeOperator(expression)
                if (expression.typeOperand.classFqName?.asString() != DEFAULT) return expression
                val not = expression.operator == IrTypeOperator.NOT_INSTANCEOF
                if (expression.typeOperand.isMarkedNullable() && (not || expression.operator == IrTypeOperator.INSTANCEOF)) {
                    report(expression, "`is Random.Default?`, the type of one object or null; write `x == null || x is Random.Default`")
                    return expression
                }
                if (not || expression.operator == IrTypeOperator.INSTANCEOF) {
                    // `Random` has no `equals`, and the one of the value must not run
                    val same = IrCallImpl(expression.startOffset, expression.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.eqeqSymbol, 0, if (not) IrStatementOrigin.EXCLEQ else IrStatementOrigin.EQEQ)
                    same.arguments[0] = default(expression)
                    same.arguments[1] = expression.argument
                    return if (!not) same else IrCallImpl(expression.startOffset, expression.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.booleanNotSymbol, 0, IrStatementOrigin.EXCLEQ).also { it.arguments[0] = same }
                }
                if ((expression.operator == IrTypeOperator.CAST || expression.operator == IrTypeOperator.SAFE_CAST) && expression.argument.type.classFqName?.asString() != DEFAULT)
                    report(expression, "a cast to `Random.Default`, the type of one object; test for it instead, `if (x is Random.Default)`, and use `x` there")
                return expression
            }

            private fun report(at: IrExpression, text: String) =
                ctx.diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(at.startOffset) + 1, entry.getColumnNumber(at.startOffset) + 1, "unsupported: $text"))
        }
        for (file in module.files) {
            entry = file.fileEntry
            file.transformChildrenVoid(rewriter)
        }
    }

    private companion object {
        const val DEFAULT = TypeMapper.RANDOM_DEFAULT
    }
}
