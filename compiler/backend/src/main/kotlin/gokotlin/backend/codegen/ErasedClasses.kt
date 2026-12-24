package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * The generic final classes of the program that it star-projects somewhere (`Box<*>` as a type, a parameter, a result, a cast, a test): only those get the
 * erased interface `BoxAny` (Q113, ADR-0021). Found by reading every type of the user's files; classes are kept in the order they are met.
 */
object ErasedClasses {
    fun scan(files: List<IrFile>): Set<IrClass> {
        val found = LinkedHashSet<IrClass>()
        fun type(t: IrType) {
            if (t !is IrSimpleType) return
            if (TypeMapper.hasErasedInterface(t)) TypeMapper.userClass(t)?.let { found += it }
            for (a in t.arguments) (a as? IrTypeProjection)?.let { type(it.type) }
        }
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitExpression(expression: IrExpression) { type(expression.type); super.visitExpression(expression) }
            // P-480: `same(D(1), D<Any>(1))`, where Kotlin infers `T = D<out Any>`
            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) { for (t in expression.typeArguments) t?.let(::type); super.visitMemberAccess(expression) }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) { type(expression.typeOperand); super.visitTypeOperator(expression) }
            override fun visitFunction(declaration: IrFunction) { type(declaration.returnType); super.visitFunction(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { type(declaration.type); super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: IrVariable) { type(declaration.type); super.visitVariable(declaration) }
            override fun visitField(declaration: IrField) { type(declaration.type); super.visitField(declaration) }
        }, null)
        return found
    }
}
