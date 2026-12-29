package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-543: `m.keys`, `m.values` and `m.entries` are copies in Go (`rt.Values(m)`), which a call that only asks for the number of elements or for the first one does not need. Before every
 * inliner:
 *
 *     m.values.size, m.keys.isEmpty()    ->  m.size, m.isEmpty()
 *     m.entries.first() / .single()      ->  the function of a `Collection`, which walks the map (`entries` has the type `List` here, whose functions read it by index)
 *
 * P-815: a local `val w = xs.withIndex()` of a list that is only walked is that view at each walk ([LocalViews]).
 */
class MapViewLowering : GoktLowering {
    @OptIn(InternalSymbolFinderAPI::class)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val found = HashMap<String, IrSimpleFunctionSymbol?>()
        fun walking(name: String): IrSimpleFunctionSymbol? = found.getOrPut(name) {
            val all = ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("kotlin.collections"), Name.identifier(name))).filter { it.owner.parameters.size == 1 && it.owner.typeParameters.size == 1 }
            fun on(cls: String) = all.firstOrNull { it.owner.parameters[0].type.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.collections.$cls" }
            on("Collection") ?: on("Iterable")
        }
        val rewriter = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                IterableSources.viewSize(expression)?.let { return it }
                val callee = expression.symbol.owner
                val name = callee.name.asString()
                if (name !in FIRSTS || callee.parameters.size != 1 || callee.typeParameters.size != 1 || (callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.collections") return expression
                if (expression.arguments[0]?.let(IterableSources::mapOfView) == null) return expression
                val target = walking(name)?.takeIf { it != expression.symbol } ?: return expression
                return IrCallImpl(expression.startOffset, expression.endOffset, expression.type, target, 1, expression.origin, null).also {
                    it.typeArguments[0] = expression.typeArguments[0]
                    it.arguments[0] = expression.arguments[0]
                }
            }
        }
        for (file in module.files) {
            if (UserCode.isUser(file)) file.transformChildrenVoid(LocalViews())
            file.transformChildrenVoid(rewriter)
        }
    }

    private companion object {
        val FIRSTS = setOf("first", "firstOrNull", "single")
    }
}

/**
 * P-815: a local `val w = xs.withIndex()` that only loops and inline functions of the stdlib read is no value, as `val r = a..b` is none (P-440): the view stands at each of them, so
 * the loop is `for i, x := range xs`. It reads the list when it is walked, as Kotlin's does. `xs` itself is evaluated at the declaration: in a temporary, unless it is a local that
 * cannot be another list later.
 */
private class LocalViews : IrElementTransformerVoid() {
    override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
        views(expression.statements)
        return super.visitContainerExpression(expression)
    }

    override fun visitBlockBody(body: IrBlockBody): IrBody {
        views(body.statements)
        return super.visitBlockBody(body)
    }

    private fun views(stmts: MutableList<IrStatement>) {
        var i = 0
        while (i < stmts.size) {
            val v = stmts[i] as? IrVariable
            val view = v?.initializer as? IrCall
            val xs = view?.let(IterableSources::indexed)
            if (v == null || xs == null || v.isVar || !IterableSources.isList(xs.type) || xs.type.isMarkedNullable() || !onlyWalked(stmts.subList(i + 1, stmts.size), v.symbol)) { i++; continue }
            if (xs is IrGetValue && isPlainRead(xs) && (xs.symbol.owner as? IrVariable)?.isVar != true) stmts.removeAt(i)
            else {
                val t = buildVariable(v.parent, xs.startOffset, xs.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), xs.type, isVar = false)
                t.initializer = xs
                view.arguments[0] = IrGetValueImpl(xs.startOffset, xs.endOffset, xs.type, t.symbol, null)
                stmts[i++] = t
            }
            for (j in i until stmts.size) stmts[j] = stmts[j].transform(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == v.symbol) view.deepCopyWithSymbols() else expression
            }, null) as IrStatement
        }
    }

    /** True when [stmts] read [s], and only as the source of a `for` or the receiver of an inline function of the stdlib. */
    private fun onlyWalked(stmts: List<IrStatement>, s: IrValueSymbol): Boolean {
        var walks = 0
        var ok = true
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (ok) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) ok = false }
            override fun visitCall(expression: IrCall) {
                if ((expression.arguments.getOrNull(0) as? IrGetValue)?.symbol != s || !walks(expression)) return super.visitCall(expression)
                walks++
                for (a in expression.arguments.drop(1)) a?.accept(this, null)
            }
        }, null)
        return ok && walks > 0
    }

    private fun walks(c: IrCall): Boolean = c.origin == IrStatementOrigin.FOR_LOOP_ITERATOR || c.symbol.owner.let { f ->
        f.isInline && f.parameters.firstOrNull()?.kind == IrParameterKind.ExtensionReceiver && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.collections"
    }
}
