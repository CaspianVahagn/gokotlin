package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.PairResults
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * S5-07: `val (a, b) = f()` of a Go function with several results is `a, b := f()`: the variables take the values of the call, no `Pair` is made (the precedent is
 * [DestructuringLowering], which does it for a tuple that is made in place). An `error` after the values is thrown by the next statement,
 * `a, b, _t1 := f(); rt.Check(_t1)`.
 *
 * The shape that the frontend and [ExpressionToStatementLowering] leave: a temporary that holds the call, then one variable per component that the
 * destructuring declares (`val (_, b)` has no first), each `tmp.componentK()`. They are gathered into one block with the origin [GoktOrigins.GO_MULTI], which IrToGo
 * prints as the one assignment: its statements are the (optional) variable for the `error` first, the temporary, the components. It runs last because the expression
 * lowering would flatten the block, and the temporary of the `error` is numbered here after the ones that exist.
 */
class GoMultiResultLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            private var function: IrFunction? = null
            private var next = 0

            override fun visitFunction(declaration: IrFunction): IrStatement {
                val saved = function
                val savedNext = next
                if (saved == null) { function = declaration; next = maxTemp(declaration) + 1 }
                try { return super.visitFunction(declaration) } finally { function = saved; next = savedNext }
            }

            override fun visitBlockBody(body: IrBlockBody): IrBody {
                rewrite(body.statements, ctx)
                return super.visitBlockBody(body)
            }

            override fun visitBlock(expression: IrBlock): IrExpression {
                if (expression.origin != GoktOrigins.GO_MULTI) rewrite(expression.statements, ctx)
                return super.visitBlock(expression)
            }

            private fun rewrite(stmts: MutableList<IrStatement>, ctx: GoktContext) {
                var i = 0
                while (i < stmts.size) { tryRewrite(stmts, i, ctx); i++ }
            }

            private fun tryRewrite(stmts: MutableList<IrStatement>, i: Int, ctx: GoktContext): Boolean {
                val tmp = stmts[i] as? IrVariable ?: return false
                if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.isVar) return false
                val call = tmp.initializer as? IrCall ?: return false
                PairResults.of(call.symbol.owner)?.let { return GoStub.ofFunction(call.symbol.owner) == null && rewritePair(stmts, i, tmp, call, it, ctx) }
                val stub = GoStub.ofFunction(call.symbol.owner) ?: return false
                if (call.symbol.owner.correspondingPropertySymbol != null || stub.asResult || stub.results !in 2..3 || stub.returns.any { it.isNotEmpty() }) return false
                if (!TypeMapper.isTuple(tmp.type)) return false
                // the components, in order, directly after the temporary
                var j = i + 1
                var k = 0
                while (j < stmts.size) {
                    val comp = stmts[j] as? IrVariable ?: break
                    val n = componentIndex(comp.initializer, tmp.symbol) ?: break
                    if (n <= k || n > stub.results) break
                    k = n
                    j++
                }
                if (j == i + 1) return false
                // nothing else reads the temporary
                for (s in stmts.drop(j)) if (reads(s, tmp.symbol)) return false
                val parent = function
                val group = ArrayList<IrStatement>()
                if (stub.error) {
                    parent ?: return false
                    group += buildVariable(parent, tmp.startOffset, tmp.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t$next"), ctx.irBuiltIns.anyNType, isVar = false).also { next++ }
                }
                group += stmts.subList(i, j).toList()
                for (m in i until j) stmts.removeAt(i)
                stmts.add(i, IrBlockImpl(tmp.startOffset, tmp.endOffset, ctx.irBuiltIns.unitType, GoktOrigins.GO_MULTI, group))
                return true
            }

            /**
             * P-349: `val (a, b) = f()` of a Kotlin function with pair results ([PairResults]) is `a, b := f()`. The shape: the temporary of the call, for a
             * nullable result the test of an elvis that jumps (`?: continue`: `if (tmp == null) continue` and the non-null copy `val t2 = tmp`), then the
             * components (`componentK()` of the temporary or its copy), in order, each of the component's own type (a declared wider type goes through the pair).
             * The group holds, first, the variable that the test needs when no component names it (the `ok` flag, or the niche), then the temporary, the test,
             * the copy and the components; IrToGo prints `n, s := p.Open(x); if n == nil { continue }`. A `@Throws` function keeps the pair.
             */
            private fun rewritePair(stmts: MutableList<IrStatement>, i: Int, tmp: IrVariable, call: IrCall, shape: PairResults.Shape, ctx: GoktContext): Boolean {
                if (call.symbol.owner.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" }) return false
                var j = i + 1
                var check: IrWhen? = null
                var copy: IrVariable? = null
                var source = tmp.symbol
                if (tmp.type.isMarkedNullable()) {
                    check = (stmts.getOrNull(j) as? IrWhen)?.takeIf { nullJump(it, tmp.symbol) } ?: return false
                    j++
                    copy = (stmts.getOrNull(j) as? IrVariable)?.takeIf { v -> !v.isVar && v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && readOf(v.initializer) == tmp.symbol } ?: return false
                    source = copy.symbol
                    j++
                }
                val components = LinkedHashMap<Int, IrVariable>()
                var k = 0
                while (j < stmts.size) {
                    val comp = stmts[j] as? IrVariable ?: break
                    val n = componentIndex(comp.initializer, source) ?: break
                    if (n <= k || n > shape.arity || comp.isVar || comp.isLateinit) return false
                    if (!sameType(comp.type, comp.initializer!!.type)) return false
                    components[n] = comp
                    k = n
                    j++
                }
                if (components.isEmpty()) return false
                // nothing else reads the temporary or its copy (the test reads the temporary)
                for (s in stmts.drop(j)) if (reads(s, tmp.symbol) || reads(s, source)) return false
                if (check != null && check.branches.any { reads(it.result, tmp.symbol) || reads(it.result, source) }) return false
                val parent = function ?: return false
                val group = ArrayList<IrStatement>()
                // the variable that the test reads when no component is it: the `ok` flag, or the niche component
                if (check != null && (shape.ok || shape.niche + 1 !in components)) {
                    val type = if (shape.ok) ctx.irBuiltIns.booleanType else (((call.type as? IrSimpleType)?.arguments?.getOrNull(shape.niche) as? IrTypeProjection)?.type ?: return false)
                    group += buildVariable(parent, tmp.startOffset, tmp.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t$next"), type, isVar = false).also { next++ }
                }
                group += tmp
                check?.let { group += it }
                copy?.let { group += it }
                group += components.values
                for (m in i until j) stmts.removeAt(i)
                stmts.add(i, IrBlockImpl(tmp.startOffset, tmp.endOffset, ctx.irBuiltIns.unitType, GoktOrigins.GO_MULTI, group))
                return true
            }
        })
    }

    /** P-349: `if (tmp == null) <jump>`: one branch, no `else`, whose condition tests [tmp] against `null` and whose result cannot complete. */
    private fun nullJump(w: IrWhen, tmp: IrValueSymbol): Boolean {
        val br = w.branches.singleOrNull() ?: return false
        val cond = br.condition as? IrCall ?: return false
        if (cond.symbol.owner.name.asString() != "EQEQ" || cond.arguments.size != 2) return false
        if ((cond.arguments[0] as? IrGetValue)?.symbol != tmp || (cond.arguments[1] as? IrConst)?.value != null || cond.arguments[1] !is IrConst) return false
        val r = br.result
        val last = (r as? IrContainerExpression)?.statements?.lastOrNull() as? IrExpression ?: r
        return last.type.isNothing()
    }

    /** The value that [e] reads, through implicit casts (`val t2 = tmp` of a smart cast). */
    private fun readOf(e: IrExpression?): IrValueSymbol? {
        var x = e
        while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST) x = x.argument
        return (x as? IrGetValue)?.symbol
    }

    /** True when [a] and [b] are the same type: classifier, nullability and arguments (annotations aside). */
    private fun sameType(a: IrType, b: IrType): Boolean {
        if (a !is IrSimpleType || b !is IrSimpleType) return false
        if (a.classifier != b.classifier || a.isMarkedNullable() != b.isMarkedNullable() || a.arguments.size != b.arguments.size) return false
        return a.arguments.indices.all { i ->
            val x = a.arguments[i]
            val y = b.arguments[i]
            when {
                x is IrStarProjection || y is IrStarProjection -> x is IrStarProjection && y is IrStarProjection
                x is IrTypeProjection && y is IrTypeProjection -> x.variance == y.variance && sameType(x.type, y.type)
                else -> false
            }
        }
    }

    /** `K` of `tmp.componentK()`, or null. */
    private fun componentIndex(init: IrExpression?, tmp: IrValueSymbol): Int? {
        val c = init as? IrCall ?: return null
        val name = c.symbol.owner.name.asString()
        if (!name.startsWith("component")) return null
        if (readOf(c.arguments.firstOrNull()) != tmp) return null
        return name.removePrefix("component").toIntOrNull()
    }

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

    /** The highest `_t<n>` among the variables of [f] (nested functions included): the next free number. */
    private fun maxTemp(f: IrFunction): Int {
        var max = 0
        f.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                declaration.name.asString().takeIf { it.startsWith("_t") }?.removePrefix("_t")?.toIntOrNull()?.let { if (it > max) max = it }
                super.visitVariable(declaration)
            }
        }, null)
        return max
    }
}
