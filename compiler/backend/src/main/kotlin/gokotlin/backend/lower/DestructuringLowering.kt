package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * S3-27: `val (a, b) = 1 to "x"` destructures a pair that is made in place. Its temporary (`<destruct>`) is made and read only by the
 * `componentN()` calls that follow it, in order, so the pair is not needed: `a` is the first argument and `b` the second (`a := 1; b := "x"`). The
 * pass rewrites a destructuring of a literal tuple (`kotlin.to` or a `Pair` / `Triple` constructor) when the components are all of it, read in
 * order right after it, and no later argument reads a name that a component declares (Go would read the new variable there: `val (a, b) = 1 to a`).
 * Anything else is left as it is: the tuple of a call result is still made and read.
 *
 * Runs before [ReturnableBlocks] and [ExpressionToStatementLowering]: the arguments it moves are the same expressions, in the same order.
 */
class DestructuringLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                rewrite(body.statements)
                return super.visitBlockBody(body)
            }

            override fun visitBlock(expression: IrBlock): IrExpression {
                rewrite(expression.statements)
                return super.visitBlock(expression)
            }
        })
    }

    /** Rewrites every destructuring of a literal tuple in [stmts] (the statements of one block), in place. */
    private fun rewrite(stmts: MutableList<IrStatement>) {
        var i = 0
        while (i < stmts.size) {
            if (!tryRewrite(stmts, i)) i++
        }
    }

    /** The destructuring at [i]: the temporary is removed and the components take the arguments, or false (nothing changed). */
    private fun tryRewrite(stmts: MutableList<IrStatement>, i: Int): Boolean {
        val tmp = stmts[i] as? IrVariable ?: return false
        if (tmp.name.asString() != "<destruct>" || tmp.isVar) return false
        val maker = tmp.initializer ?: return false
        val args = tupleArguments(maker) ?: return false
        val n = args.size
        val components = (1..n).map { k -> stmts.getOrNull(i + k) as? IrVariable ?: return false }
        for ((k, comp) in components.withIndex()) {
            if (!readsComponent(comp.initializer, tmp.symbol, k + 1)) return false
        }
        // a later argument reads the name of an earlier component: in Go that name would be the new variable
        val declared = HashSet<String>()
        for ((k, comp) in components.withIndex()) {
            if (readsAny(args[k], declared)) return false
            declared += comp.name.asString()
        }
        // the temporary is read by the components only
        for (s in stmts.drop(i + n + 1)) if (reads(s, tmp.symbol)) return false
        for ((k, comp) in components.withIndex()) comp.initializer = args[k]
        stmts.removeAt(i)
        return true
    }

    /** The arguments of a literal `kotlin.to` call or of a `Pair` / `Triple` constructor call, or null. */
    private fun tupleArguments(e: IrExpression): List<IrExpression>? {
        if (!TypeMapper.isTuple(e.type)) return null
        val args: List<IrExpression?> = when (e) {
            is IrConstructorCall -> e.arguments.toList()
            is IrCall -> if (e.symbol.owner.kotlinFqName.asString() == "kotlin.to") e.arguments.toList() else return null
            else -> return null
        }
        if (args.size !in 2..3 || args.any { it == null }) return null
        return args.map { it!! }
    }

    /** True when [init] is `tmp.componentK()`. */
    private fun readsComponent(init: IrExpression?, tmp: IrValueSymbol, k: Int): Boolean {
        val c = init as? IrCall ?: return false
        if (c.symbol.owner.name.asString() != "component$k") return false
        return (c.arguments.firstOrNull() as? IrGetValue)?.symbol == tmp
    }

    /** True when [e] reads a variable whose name is in [names]. */
    private fun readsAny(e: IrExpression, names: Set<String>): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol.owner.name.asString() in names) found = true
                super.visitGetValue(expression)
            }
        }, null)
        return found
    }

    /** True when [s] reads the variable [sym] anywhere inside it. */
    private fun reads(s: IrStatement, sym: IrValueSymbol): Boolean {
        var found = false
        s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol == sym) found = true
                super.visitGetValue(expression)
            }
        }, null)
        return found
    }
}
