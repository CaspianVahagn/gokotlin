package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-327 (MK-26): a value class that the compiler makes only to read its property is that property. After the inliner, a receiver lambda over a value class
 * (`inline fun BufWriter.html(block: Html.() -> Unit) = Html(this).block()` with inline members) leaves a temporary `tmp = Html(w)` whose every use is `tmp.w`;
 * Go would make the wrapper and read it back (`_t1 := NewHtml(w)`, `_t1.W().WriteString("<p>")`). Here the reads take the value itself (`w.WriteString("<p>")`).
 *
 * A temporary qualifies when it is a compiler temporary (`IR_TEMPORARY_VARIABLE` or an inlined parameter or receiver; a variable the program names stays), a
 * `val`, initialised with the primary constructor of a value class whose constructor only stores its parameter (no `init` block, no other initialiser: making
 * the value has no effect but the value), and every read of it in the rest of its block (lambdas included) is a read of the property (the default getter or the
 * backing field). Then:
 *
 * - an argument that is a read of a `val` or a parameter (it cannot change in between) replaces each property read, as the inliner replaces its own argument
 *   variables, unless a declaration of the same name in the rest of the block would make it a different variable in Go (a compiler temporary has a Go name
 *   `_t<n>` of its own and cannot be hidden); the temporary goes;
 * - any other argument but a read of a value (a call, a constructor) stays where it is evaluated, as the initializer of the temporary, which now has the type of
 *   the property: one evaluation, in order. A read of a value that is hidden or may change keeps the wrapper.
 *
 * A read of the argument has the argument's type (an `Out` given for a `BufWriter`), as the inliner leaves its own arguments ([ReturnableBlocks]). Anything else (a value read as a whole, `tmp.br()` of a member that is not inline, a constructor with an effect) is left as it is.
 * Runs after [ReturnableBlocks], which has collapsed the inliner's aliases of the temporary.
 */
class ValueClassTemporaries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                rewrite(body.statements)
                return super.visitBlockBody(body)
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                rewrite(expression.statements)
                return super.visitContainerExpression(expression)
            }
        })
    }

    private fun rewrite(stmts: MutableList<IrStatement>) {
        var i = 0
        while (i < stmts.size) {
            if (!tryRewrite(stmts, i)) i++
        }
    }

    private fun temporary(v: IrVariable): Boolean =
        v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER ||
            v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER

    /** The temporary at [i] rewritten (true: removed, so the statement now at [i] is the next one; false: nothing changed or kept in place). */
    private fun tryRewrite(stmts: MutableList<IrStatement>, i: Int): Boolean {
        val v = stmts[i] as? IrVariable ?: return false
        if (v.isVar || !temporary(v)) return false
        val make = v.initializer as? IrConstructorCall ?: return false
        val ctor = make.symbol.takeIf { it.isBound }?.owner ?: return false
        val cls = ctor.parent as? IrClass ?: return false
        if (!cls.isValue || !ctor.isPrimary || cls.typeParameters.isNotEmpty() || noticedCompanion(cls) != null) return false // P-886: the first value starts the companion
        val field = cls.declarations.filterIsInstance<IrProperty>().firstNotNullOfOrNull { it.backingField } ?: return false
        val param = ctor.parameters.singleOrNull() ?: return false
        if (!storesOnly(ctor, field, param)) return false
        val arg = make.arguments.singleOrNull() ?: return false
        if (arg.type.isNothing()) return false
        val rest = stmts.subList(i + 1, stmts.size)
        val reads = propertyReads(rest, v.symbol, field) ?: return false
        if (reads == 0) return false
        val owner = (arg as? IrGetValue)?.symbol?.owner
        val stable = owner != null && (owner is IrValueParameter || (owner is IrVariable && !owner.isVar)) && !owner.isAddressed && !assigned(rest, arg.symbol) &&
            aliasNames(owner).none { declares(rest, it) }
        if (stable) {
            stmts.removeAt(i)
            for (j in i until stmts.size) stmts[j] = stmts[j].transform(ReadsOf(v.symbol, field) { s, e -> IrGetValueImpl(s, e, arg.type, arg.symbol, null) }, null) as IrStatement
            return true
        }
        // a read of a value that is hidden in the block or may change: a copy of it would be a compiler temporary that [ExpressionToStatementLowering] reads as
        // that value again (in the hiding scope), so the wrapper stays
        if (arg is IrGetValue) return false
        // evaluated once, here: the temporary holds the property's value
        v.type = field.type
        v.initializer = arg
        for (j in i + 1 until stmts.size) stmts[j] = stmts[j].transform(ReadsOf(v.symbol, field) { s, e -> IrGetValueImpl(s, e, field.type, v.symbol, null) }, null) as IrStatement
        return false
    }

    /**
     * The Go names a read of [o] may end up as: its own name, unless it is a compiler temporary (a Go `_t<n>` that nothing can hide), and, for a temporary that
     * copies a `val` or a parameter (the inliner's argument container), the names of that one in turn, which [ExpressionToStatementLowering] reads in its
     * place. A declaration of one of them in the rest of the block makes the moved read a different variable in Go (golden `value_class_over_interface`, `shadowed`).
     */
    private fun aliasNames(o: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration): List<String> {
        val out = ArrayList<String>()
        var cur: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration? = o
        val seen = HashSet<org.jetbrains.kotlin.ir.declarations.IrValueDeclaration>()
        while (cur != null && seen.add(cur)) {
            if (cur is IrVariable && cur.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !cur.isVar) {
                cur = (cur.initializer as? IrGetValue)?.symbol?.owner
            } else {
                out += cur.name.asString()
                cur = null
            }
        }
        return out
    }

    /** True when the body of [ctor] stores [param] into [field] and does nothing else (no `init` block, no initialiser of its own). */
    private fun storesOnly(ctor: IrConstructor, field: IrField, param: IrValueParameter): Boolean {
        val body = ctor.body as? IrBlockBody ?: return false
        var stores = 0
        for (s in body.statements) when {
            s is IrSetField && s.symbol.owner === field && (s.value as? IrGetValue)?.symbol == param.symbol -> stores++
            s is IrDelegatingConstructorCall || s is IrInstanceInitializerCall -> {}
            else -> return false
        }
        return stores == 1
    }

    /** True when [e] is a read of the property [field] of the value [v]: the getter (no other parameter) or the backing field. */
    private fun isPropertyRead(e: IrElement, v: IrValueSymbol, field: IrField): Boolean = when (e) {
        is IrCall -> {
            val f = e.symbol.takeIf { it.isBound }?.owner
            f != null && e.superQualifierSymbol == null && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR &&
                f.correspondingPropertySymbol?.owner?.backingField === field && f.parameters.size == 1 && e.arguments.size == 1 &&
                (e.arguments[0] as? IrGetValue)?.symbol == v
        }
        is IrGetField -> e.symbol.owner === field && (e.receiver as? IrGetValue)?.symbol == v
        else -> false
    }

    /** The number of property reads of [v] in [stmts] when they are all of its reads, else null (it is read as a whole somewhere). */
    private fun propertyReads(stmts: List<IrStatement>, v: IrValueSymbol, field: IrField): Int? {
        var all = 0
        var props = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (isPropertyRead(element, v, field)) props++
                element.acceptChildren(this, null)
            }

            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v) all++ }
        }, null)
        return if (all == props) props else null
    }

    /** True when [stmts] assign the value [s] (a parameter that a lowering made writable). */
    private fun assigned(stmts: List<IrStatement>, s: IrValueSymbol): Boolean {
        var found = false
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == s) found = true; super.visitSetValue(expression) }
        }, null)
        return found
    }

    /** True when [stmts] declare a value or a local function named [name] (Go would read that one where the argument is put). */
    private fun declares(stmts: List<IrStatement>, name: String): Boolean {
        var found = false
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString() == name) found = true; super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.name.asString() == name) found = true }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (declaration.name.asString() == name) found = true; super.visitSimpleFunction(declaration) }
        }, null)
        return found
    }

    /** Replaces each property read of [v] ([isPropertyRead]) by [by] (given the offsets of the read). */
    private inner class ReadsOf(val v: IrValueSymbol, val field: IrField, val by: (Int, Int) -> IrExpression) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression =
            if (isPropertyRead(expression, v, field)) by(expression.startOffset, expression.endOffset) else super.visitCall(expression)

        override fun visitGetField(expression: IrGetField): IrExpression =
            if (isPropertyRead(expression, v, field)) by(expression.startOffset, expression.endOffset) else super.visitGetField(expression)
    }
}
