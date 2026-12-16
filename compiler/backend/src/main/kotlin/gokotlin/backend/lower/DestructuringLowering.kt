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
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrValueAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.Name

/**
 * S3-27: `val (a, b) = 1 to "x"` destructures a pair that is made in place. Its temporary (`<destruct>`) is made and read only by the
 * `componentN()` calls that follow it, in order, so the pair is not needed: `a` is the first argument and `b` the second (`a := 1; b := "x"`). The
 * pass rewrites a destructuring of a literal tuple (`kotlin.to` or a `Pair` / `Triple` constructor) when the components are all of it, read in
 * order right after it, and no later argument reads a name that a component declares (Go would read the new variable there: `val (a, b) = 1 to a`).
 * P-331 (MK-22): the same for a tuple that an inlined call builds at each of its exits (`val (w, pos) = indentWidth(line, 0)`, [scalarReplace]): the
 * components are declared first and every exit assigns them, so no `rt.Pair` is made. Anything else is left as it is: the tuple of a call result is still
 * made and read.
 *
 * Runs before [ReturnableBlocks] and [ExpressionToStatementLowering]: the arguments it moves are the same expressions, in the same order.
 */
class DestructuringLowering : GoktLowering {
    // no state in the instance: [Phases] holds it for the life of the JVM, and a field would keep the IR of the last compilation alive (Q190, P-249)
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val unit = ctx.irBuiltIns.unitType
        module.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                rewrite(body.statements, unit)
                return super.visitBlockBody(body)
            }

            override fun visitBlock(expression: IrBlock): IrExpression {
                rewrite(expression.statements, unit)
                return super.visitBlock(expression)
            }
        })
    }

    /** Rewrites every destructuring of a literal tuple in [stmts] (the statements of one block), in place. */
    private fun rewrite(stmts: MutableList<IrStatement>, unit: IrType) {
        var i = 0
        while (i < stmts.size) {
            if (!tryRewrite(stmts, i, unit)) i++
        }
    }

    /** The destructuring at [i]: the temporary is removed and the components take the arguments, or false (nothing changed). */
    private fun tryRewrite(stmts: MutableList<IrStatement>, i: Int, unit: IrType): Boolean {
        val tmp = stmts[i] as? IrVariable ?: return false
        if (tmp.name.asString() != "<destruct>" || tmp.isVar) return false
        val maker = tmp.initializer ?: return false
        val args = tupleArguments(maker) ?: return scalarReplace(stmts, i, tmp, maker, unit)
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

    /**
     * P-331 (MK-22): `val (a, b) = f(x)` of an inline `f` that builds the pair it returns (`return Pair(w, i)`, `return w to i`, at every exit): the pair
     * is never made. Its components are declared before the call and each exit assigns them (`a = w; b = i`), in the order the pair's arguments ran, so the
     * inlined body that [ReturnableBlocks] turns into `for { ...; break }` takes no address (Go moved `&rt.Pair{}` stored in a loop to the heap).
     *
     * The value of [maker] must be made at every exit ([exits]): a tuple literal, an inlined block whose `return`s to it are exits, a block whose last
     * statement is one, an `if` / `when` whose branches are, or something that does not complete (`throw`). The temporary must be read by `componentN`
     * calls right after it and by nothing else (so the pair is not stored, passed or compared). A `Unit` / `Nothing` component is left alone.
     * Names: when [maker] declares or uses a value named like a component, the exits assign compiler temporaries (`_t`) that the components then read,
     * so no inlined declaration can hide a component in Go; otherwise the components themselves are assigned.
     */
    private fun scalarReplace(stmts: MutableList<IrStatement>, i: Int, tmp: IrVariable, maker: IrExpression, unit: IrType): Boolean {
        val tupleClass = (tmp.type as? IrSimpleType)?.classFqName?.asString() ?: return false
        if (!TypeMapper.isTuple(tmp.type) || tmp.type.isMarkedNullable()) return false
        val arity = (tmp.type as IrSimpleType).arguments.size
        // the components: `val a = <destruct>.componentK()` right after the temporary, each K once (a `_` component has no variable)
        val components = LinkedHashMap<Int, IrVariable>()
        var j = i + 1
        while (j < stmts.size) {
            val v = stmts[j] as? IrVariable ?: break
            val k = componentIndex(v.initializer, tmp.symbol) ?: break
            if (k !in 1..arity || k in components || v.isLateinit) return false
            if (TypeMapper.isUnit(v.type) || v.type.isNothing()) return false
            components[k] = v
            j++
        }
        if (components.isEmpty()) return false
        for (s in stmts.drop(j)) if (reads(s, tmp.symbol)) return false
        if (!exits(maker, tupleClass, arity)) return false
        // a value inside [maker] named like a component: assign temporaries instead of the components
        val names = components.values.mapTo(HashSet()) { it.name.asString() }
        val viaTemps = mentionsAny(maker, names)
        val targets = HashMap<Int, IrVariable>()
        val decls = ArrayList<IrStatement>()
        for ((k, comp) in components) {
            val target = if (viaTemps) buildVariable(tmp.parent, comp.startOffset, comp.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), comp.type, isVar = true)
                else comp
            targets[k] = target
            decls += target
            comp.initializer = if (viaTemps) IrGetValueImpl(comp.startOffset, comp.endOffset, target.type, target.symbol, null) else null
        }
        rewriteExit(maker, tupleClass, unit, targets)
        // [i, j) = the temporary and its components -> the targets, the call as a statement, and (with temporaries) the components that read them
        val replaced = ArrayList<IrStatement>()
        replaced += decls
        replaced += maker
        if (viaTemps) replaced += components.values
        for (k in j - 1 downTo i) stmts.removeAt(k)
        stmts.addAll(i, replaced)
        return true
    }

    /** True when every value [e] can complete with is a literal `tupleClass` of [arity] arguments (see [scalarReplace]). */
    private fun exits(e: IrExpression, tupleClass: String, arity: Int): Boolean = when {
        e.type.isNothing() -> true
        tupleArguments(e) != null -> (e.type as? IrSimpleType)?.classFqName?.asString() == tupleClass && tupleArguments(e)!!.size == arity
        e is IrReturnableBlock -> returnsTo(e).all { exits(it.value, tupleClass, arity) } && tailExits(e, tupleClass, arity)
        e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { exits(it, tupleClass, arity) } == true
        e is IrWhen -> e.branches.isNotEmpty() && e.branches.all { exits(it.result, tupleClass, arity) }
        else -> false
    }

    /** The end of an inlined block: a value it completes with without a `return` (none for an inlined body, which ends in one) must be an exit too. */
    private fun tailExits(rb: IrContainerExpression, tupleClass: String, arity: Int): Boolean {
        val last = rb.statements.lastOrNull() as? IrExpression ?: return true
        if (TypeMapper.isUnit(last.type) || last.type.isNothing()) return true
        return exits(last, tupleClass, arity)
    }

    /** Every `return` to [rb] inside it (also from nested blocks), in tree order. */
    private fun returnsTo(rb: IrReturnableBlock): List<IrReturn> {
        val out = ArrayList<IrReturn>()
        rb.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitReturn(expression: IrReturn) {
                if (expression.returnTargetSymbol == rb.symbol) out += expression
                super.visitReturn(expression)
            }
        }, null)
        return out
    }

    /**
     * The exits of [e] ([exits] holds) assign [targets] (component index -> variable) instead of making the tuple; every block on the way completes with `Unit`.
     * Returns the expression that replaces [e] (a tuple literal becomes `{ a = x; b = y }`; anything else is changed in place).
     */
    private fun rewriteExit(e: IrExpression, tupleClass: String, unit: IrType, targets: Map<Int, IrVariable>): IrExpression {
        if (e.type.isNothing()) return e
        tupleArguments(e)?.let { args ->
            val out = ArrayList<IrStatement>()
            for ((k, arg) in args.withIndex()) {
                val target = targets[k + 1]
                when {
                    target != null -> out += IrSetValueImpl(arg.startOffset, arg.endOffset, unit, target.symbol, arg, null)
                    // a `_` component: its argument still runs, in its place (a read or a constant runs nothing; `x / y` may throw)
                    !(arg is IrConst || arg is IrGetValue || arg is IrGetObjectValue) -> out += arg
                }
            }
            return IrBlockImpl(e.startOffset, e.endOffset, unit, null, out)
        }
        when (e) {
            is IrReturnableBlock -> {
                e.type = unit
                for (r in returnsTo(e)) r.value = rewriteExit(r.value, tupleClass, unit, targets)
                retypeTail(e, tupleClass, unit, targets)
            }
            is IrContainerExpression -> {
                e.type = unit
                val n = e.statements.size
                e.statements[n - 1] = rewriteExit(e.statements[n - 1] as IrExpression, tupleClass, unit, targets)
            }
            is IrWhen -> {
                e.type = unit
                for (br in e.branches) br.result = rewriteExit(br.result, tupleClass, unit, targets)
            }
            else -> error("not an exit: ${e.render()}") // [exits] admitted it
        }
        return e
    }

    /** The end of an inlined block after its `return`s were rewritten: nested blocks of the tuple type complete with `Unit` as well. */
    private fun retypeTail(c: IrContainerExpression, tupleClass: String, unit: IrType, targets: Map<Int, IrVariable>) {
        val n = c.statements.size
        val last = c.statements.lastOrNull() as? IrExpression ?: return
        if (TypeMapper.isUnit(last.type) || last.type.isNothing()) return
        c.statements[n - 1] = rewriteExit(last, tupleClass, unit, targets)
    }

    /** `k` when [init] is `tmp.componentK()`. */
    private fun componentIndex(init: IrExpression?, tmp: IrValueSymbol): Int? {
        val c = init as? IrCall ?: return null
        val k = c.symbol.owner.name.asString().removePrefix("component").takeIf { c.symbol.owner.name.asString().startsWith("component") }?.toIntOrNull() ?: return null
        if (c.arguments.size != 1 || (c.arguments[0] as? IrGetValue)?.symbol != tmp) return null
        return k
    }

    /** True when [e] declares (a variable, a parameter, a local function), reads or assigns a value whose name is in [names]. */
    private fun mentionsAny(e: IrExpression, names: Set<String>): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitValueParameter(declaration: IrValueParameter) {
                if (declaration.name.asString() in names) found = true
                super.visitValueParameter(declaration)
            }
            override fun visitVariable(declaration: IrVariable) {
                if (declaration.name.asString() in names) found = true
                super.visitVariable(declaration)
            }
            // a local function is a Go variable of its name
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.name.asString() in names) found = true
                super.visitSimpleFunction(declaration)
            }
            override fun visitValueAccess(expression: IrValueAccessExpression) {
                if (expression.symbol.owner.name.asString() in names) found = true
                super.visitValueAccess(expression)
            }
        }, null)
        return found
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
