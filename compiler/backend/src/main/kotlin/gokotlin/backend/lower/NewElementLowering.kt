package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-869: `distinct()` and `distinctBy { }` ask an element for its `hashCode` once, as in Kotlin. Their inlined loop is
 *
 *     if (!seen.contains(x)) { seen.add(x); ... }
 *
 * which is the idiom of a Go map (`if _, ok := seen[x]; !ok`), and no code of the program runs for it. The `rt.HashSet` of elements with a `hashCode` of the program (ADR-0043) would ask
 * for the hash twice; its `Add` says whether the element is new: `if seen.Add(x) { ... }`.
 *
 * Right after the inliner: the block still says which function it is, and the set has the element type of the call. The same lines in the program itself stay, there Kotlin asks twice.
 */
class NewElementLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        for (file in module.files) if (UserCode.isUser(file)) file.accept(Visitor, null)
    }

    private object Visitor : IrVisitorVoid() {
        /** The innermost inlined body being visited is one of [NAMES]; the body of their lambda is a block of its own. */
        private var inside = false

        override fun visitElement(element: org.jetbrains.kotlin.ir.IrElement) = element.acceptChildren(this, null)

        override fun visitInlinedFunctionBlock(inlinedBlock: IrInlinedFunctionBlock) {
            val saved = inside
            inside = (inlinedBlock.inlinedFunctionSymbol?.owner as? IrSimpleFunction)?.let { f ->
                f.name.asString() in NAMES && (f.parent as? IrPackageFragment)?.packageFqName?.asString().let { it == "kotlin.collections" || it == "kotlin.sequences" }
            } == true
            try { super.visitInlinedFunctionBlock(inlinedBlock) } finally { inside = saved }
        }

        override fun visitWhen(expression: IrWhen) {
            if (inside) addOnce(expression)
            super.visitWhen(expression)
        }

        private fun addOnce(w: IrWhen) {
            val branch = w.branches.singleOrNull() ?: return
            val asked = (branch.condition as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "not" }?.arguments?.get(0) as? IrCall ?: return
            if (asked.symbol.owner.name.asString() != "contains") return
            val set = asked.arguments[0] as? IrGetValue ?: return
            if (!TypeMapper.isHashed(set.type) || TypeMapper.isLinked(set.type)) return
            val body = branch.result as? IrBlock ?: return
            val added = body.statements.firstOrNull()?.let { s -> ((s as? IrTypeOperatorCall)?.takeIf { it.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT }?.argument ?: s) as? IrCall } ?: return
            if (added.symbol.owner.name.asString() != "add" || !reads(added.arguments[0], set) || !reads(added.arguments[1], asked.arguments[1] as? IrGetValue ?: return)) return
            body.statements.removeAt(0)
            branch.condition = added
        }

        private fun reads(e: IrExpression?, v: IrGetValue): Boolean = (e as? IrGetValue)?.symbol == v.symbol
    }

    private companion object {
        val NAMES = setOf("distinct", "distinctBy")
    }
}
