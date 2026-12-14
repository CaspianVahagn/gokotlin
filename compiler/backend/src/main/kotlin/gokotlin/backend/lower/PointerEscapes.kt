package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-309: the `ptr(...)` calls whose pointer leaves the function [of]: the value of a `return` of the function, the value stored into a property (a field write or a
 * setter call) or into a variable that the function does not declare (one of an enclosing function, captured), directly or through a local `val` that holds it,
 * a block that ends in it, or a branch of an `if` / `when`. Used for the warning on `ptr` of a parameter of a function that is not inline (IrToGo).
 */
internal object PointerEscapes {
    fun of(f: IrFunction): Set<IrCall> {
        val body = f.body ?: return emptySet()
        val declared = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrValueDeclaration, Boolean>())
        val stored = ArrayList<IrExpression>()
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { declared += declaration; super.visitVariable(declaration) }
            override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == f.symbol) stored += expression.value; super.visitReturn(expression) }
            override fun visitSetField(expression: IrSetField) { stored += expression.value; super.visitSetField(expression) }
            // a variable that the function declares (before, in the order of the code) is no place the pointer leaves through: its value is followed where it is read (`return p`)
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol.owner !in declared) stored += expression.value; super.visitSetValue(expression) }
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                if (callee.correspondingPropertySymbol?.owner?.setter === callee) expression.arguments.lastOrNull()?.let { stored += it }
                super.visitCall(expression)
            }
        }, null)
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrCall, Boolean>())
        for (e in stored) pointers(e, out, 0)
        return out
    }

    private fun pointers(e: IrExpression?, out: MutableSet<IrCall>, depth: Int) {
        if (e == null || depth > 16) return
        when (e) {
            is IrCall -> if (isPtr(e)) out += e
            is IrTypeOperatorCall -> pointers(e.argument, out, depth + 1)
            is IrContainerExpression -> pointers(e.statements.lastOrNull() as? IrExpression, out, depth + 1)
            is IrWhen -> e.branches.forEach { pointers(it.result, out, depth + 1) }
            is IrGetValue -> (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar }?.let { pointers(it.initializer, out, depth + 1) }
            else -> {}
        }
    }

    private fun isPtr(c: IrCall): Boolean {
        val callee = c.symbol.owner
        return callee.name.asString() == "ptr" && c.arguments.size == 1 && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"
    }
}
