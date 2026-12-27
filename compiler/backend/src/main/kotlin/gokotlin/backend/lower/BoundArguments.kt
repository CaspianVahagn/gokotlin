package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.StdlibBounds
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-720: a type parameter bounded by `Iterable` whose Go constraint is `rt.Iterable` (its declaration uses a `T` as an `Iterable`, [StdlibBounds]) takes no list, set, map
 * view or range: their Go values have no `Iterator()`. A call that gives it one is a diagnostic here, not Go that does not compile.
 */
class BoundArguments : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            if (!UserCode.isUser(file)) continue
            file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                    val callee = expression.symbol.owner
                    val parameters = if (callee is IrConstructor) (callee.parent as IrClass).typeParameters else callee.typeParameters
                    for ((i, tp) in parameters.withIndex()) {
                        val bound = tp.superTypes.firstOrNull(StdlibBounds::isIterable) ?: continue
                        val argument = expression.typeArguments.getOrNull(i) ?: continue
                        if (implements(argument) || !StdlibBounds.isConstraint(tp, bound)) continue
                        val fe = file.fileEntry
                        val at = expression.startOffset.coerceAtLeast(0)
                        ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at) + 1, fe.getColumnNumber(at) + 1,
                            "unsupported: ${TypeMapper.describe(argument)} as the type argument ${tp.name} of ${if (callee is IrConstructor) (callee.parent as IrClass).name else callee.name}: " +
                                "the body uses a ${tp.name} as an Iterable, and this Go value has no iterator(); declare the parameter as Iterable<...> instead of ${tp.name}"))
                    }
                    visitElement(expression)
                }
            })
        }
    }

    /** A class of the program or of a library of it (the names of codegen do not exist yet here). */
    private fun isProgramClass(t: IrType): Boolean = t.classFqName?.asString()?.let { !it.startsWith("kotlin.") && !it.startsWith("go.") } == true

    /** True when the Go type of [t] has the methods of `rt.Iterable`: an `Iterable`, a class of the program, a type parameter that is constrained so. */
    private fun implements(t: IrType): Boolean {
        val tp = TypeMapper.typeParameter(t) ?: return StdlibBounds.isIterable(t) || isProgramClass(t)
        return tp.superTypes.any { isProgramClass(it) || StdlibBounds.isIterable(it) && StdlibBounds.isConstraint(tp, it) }
    }
}
