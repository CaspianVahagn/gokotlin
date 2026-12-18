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
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.classOrNull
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
                if (expression.origin != GoktOrigins.GO_MULTI && expression.origin != GoktOrigins.GO_MULTI_BRANCHES) rewrite(expression.statements, ctx)
                return super.visitBlock(expression)
            }

            private fun rewrite(stmts: MutableList<IrStatement>, ctx: GoktContext) {
                var i = 0
                while (i < stmts.size) { tryRewrite(stmts, i, ctx); i++ }
            }

            private fun tryRewrite(stmts: MutableList<IrStatement>, i: Int, ctx: GoktContext): Boolean {
                val tmp = stmts[i] as? IrVariable ?: return false
                if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return false
                if (tmp.isVar) return tmp.initializer == null && rewriteBranches(stmts, i, tmp, ctx)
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
                // nothing else reads the temporary
                for (s in stmts.drop(j)) if (reads(s, tmp.symbol)) return false
                // Q884: `val (_, _) = g.readRune()` declares no component: the call as a statement (`rt.Check` of its error, the values dropped)
                if (j == i + 1) { stmts[i] = call; return true }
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
             * the copy and the components; IrToGo prints `n, s := p.Open(x); if n == nil { continue }`. A `@Throws` function of another
             * package is the same through its wrapper, `n, s := rt.MustValues2(lib.Open(x))` (P-363).
             */
            private fun rewritePair(stmts: MutableList<IrStatement>, i: Int, tmp: IrVariable, call: IrCall, shape: PairResults.Shape, ctx: GoktContext): Boolean {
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
                    // P-366: a `var` is declared by the same `a, b := f()` (a local of the Opt form, P-348, has another Go type than the result: through the pair)
                    if (n <= k || n > shape.arity || comp.isLateinit || optLocal(comp)) return false
                    if (!sameType(comp.type, comp.initializer!!.type)) return false
                    components[n] = comp
                    k = n
                    j++
                }
                if (components.isEmpty()) return false
                // nothing else reads the temporary or its copy (the test reads the temporary)
                for (s in stmts.drop(j)) if (reads(s, tmp.symbol) || reads(s, source)) return false
                if (check != null && check.branches.any { reads(it.result, tmp.symbol) || reads(it.result, source) }) return false
                // P-366: the jump of the elvis runs where Go has declared the components already (`k, v, _t1 := f(); if !_t1 { return k }`): it must not use a
                // variable of a component's name (Kotlin's `?: return k` reads an outer `k`)
                if (check != null && check.branches.any { usesName(it.result, components.values.map { c -> c.name.asString() }.toSet()) }) return false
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

            /**
             * P-366: `val (a, b) = if (c) f() else g()` (also `when`, nested ones, `var`): the expression lowering left the result temporary [tmp] (a `var` without
             * initializer), the `when` that stores every branch's value into it, a copy of it, for a nullable pair the test of an elvis that jumps and the non-null
             * copy, then the components. When every value stored is a call of a function with pair results ([PairResults]) of a form that the destructuring can take,
             * a tuple literal or (nullable) `null`, and at least one is such a call, the statements are grouped as [GoktOrigins.GO_MULTI_BRANCHES]: IrToGo declares
             * the components first and assigns each branch's values to them (`a, b = F()`, `a, b = x, y`), no pair is made. Anything else keeps the pair.
             *
             * The components are declared before the `when` in Go, so a branch must not see another variable of a component's name: one that the branch declares
             * (Go would assign the branch's own) or one of an enclosing scope that it reads (Kotlin reads the outer one there; Go would read the component).
             */
            private fun rewriteBranches(stmts: MutableList<IrStatement>, i: Int, tmp: IrVariable, ctx: GoktContext): Boolean {
                val form = PairResults.formOf(tmp.type) ?: return false
                val w = stmts.getOrNull(i + 1) as? IrWhen ?: return false
                var j = i + 2
                // the copy `val _t2 = _t1` of the destructuring
                var source = tmp.symbol
                val copies = ArrayList<IrVariable>()
                fun copyOf(sym: IrValueSymbol): IrVariable? = (stmts.getOrNull(j) as? IrVariable)?.takeIf { v -> !v.isVar && v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && readOf(v.initializer) == sym }
                copyOf(source)?.let { copies += it; source = it.symbol; j++ }
                var check: IrWhen? = null
                if (form.nullable) {
                    check = (stmts.getOrNull(j) as? IrWhen)?.takeIf { nullJump(it, source) } ?: return false
                    j++
                    val copy = copyOf(source) ?: return false
                    copies += copy
                    source = copy.symbol
                    j++
                }
                val components = LinkedHashMap<Int, IrVariable>()
                var k = 0
                while (j < stmts.size) {
                    val comp = stmts[j] as? IrVariable ?: break
                    val n = componentIndex(comp.initializer, source) ?: break
                    if (n <= k || n > form.arity || comp.isLateinit || optLocal(comp)) return false
                    if (!sameType(comp.type, comp.initializer!!.type)) return false
                    components[n] = comp
                    k = n
                    j++
                }
                if (components.isEmpty()) return false
                // the component types: those of the pair that the components read (non-null after the elvis)
                val types = (components.values.first().initializer as IrCall).arguments[0]!!.type.let { t -> (t as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return false } } ?: return false
                if (types.size != form.arity || types.any { TypeMapper.isUnit(it) || TypeMapper.isNothing(it) }) return false
                // nothing else reads the temporary or its copies, nor stores into the temporary (only the `when` does: IrToGo does not declare it)
                val symbols = listOf(tmp.symbol) + copies.map { it.symbol }
                for (s in stmts.drop(j)) if (symbols.any { reads(s, it) } || writes(s, tmp.symbol)) return false
                val names = components.values.map { it.name.asString() }.toSet()
                // the jump of the elvis runs after the components are declared in Go: it must not use a variable of a component's name either
                if (check != null && check.branches.any { b -> symbols.any { reads(b.result, it) } || usesName(b.result, names) }) return false
                if (!branchValues(w, tmp.symbol, form, types, names)) return false
                val parent = function ?: return false
                val group = ArrayList<IrStatement>()
                // the variable that the test reads when no component is it: the `ok` flag, or the niche component
                if (check != null && (form.ok || form.niche + 1 !in components)) {
                    val type = if (form.ok) ctx.irBuiltIns.booleanType else types[form.niche]
                    group += buildVariable(parent, tmp.startOffset, tmp.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t$next"), type, isVar = false).also { next++ }
                }
                group += stmts.subList(i, j).toList()
                for (m in i until j) stmts.removeAt(i)
                stmts.add(i, IrBlockImpl(tmp.startOffset, tmp.endOffset, ctx.irBuiltIns.unitType, GoktOrigins.GO_MULTI_BRANCHES, group))
                return true
            }
        })
    }

    /**
     * P-366: true when every store into [tmp] inside [w] is a value that IrToGo assigns to the components of the [form] directly: a call of a function with pair
     * results whose form [PairResults.Form.accepts] and whose component types are [types], a `Pair(...)` / `to` / `Triple(...)` of [form]'s arity, or `null` for
     * a nullable [form]; at least one is such a call. False when [w] reads [tmp], stores it inside a function or a `try` (a closure of its own in Go, kept out of
     * this rewrite), or meets a variable named like a component ([names], see [rewriteBranches]).
     */
    private fun branchValues(w: IrWhen, tmp: IrValueSymbol, form: PairResults.Form, types: List<IrType>, names: Set<String>): Boolean {
        var ok = true
        var calls = 0
        w.accept(object : IrVisitorVoid() {
            var depth = 0 // functions and `try`s around
            override fun visitElement(element: IrElement) { if (ok) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
            override fun visitTry(aTry: IrTry) { depth++; super.visitTry(aTry); depth-- }
            override fun visitVariable(declaration: IrVariable) {
                if (declaration.name.asString() in names) ok = false
                super.visitVariable(declaration)
            }
            override fun visitValueParameter(declaration: IrValueParameter) {
                if (declaration.name.asString() in names) ok = false
                super.visitValueParameter(declaration)
            }
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol == tmp || expression.symbol.owner.name.asString() in names) ok = false
                super.visitGetValue(expression)
            }
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol.owner.name.asString() in names) ok = false
                if (expression.symbol == tmp) {
                    if (depth > 0) ok = false
                    when (val v = branchValue(expression.value, form, types)) {
                        null -> ok = false
                        is IrCall -> calls++
                        else -> {}
                    }
                    // the value's own operands (a nested destructuring, a lambda) are looked at as well
                }
                super.visitSetValue(expression)
            }
        }, null)
        return ok && calls > 0
    }

    /** P-366: [value] (implicit casts aside) when it is one that [branchValues] takes, else null: the call, the tuple literal, the `null`. */
    private fun branchValue(value: IrExpression, form: PairResults.Form, types: List<IrType>): IrExpression? {
        var v = value
        while (v is IrTypeOperatorCall && v.operator == IrTypeOperator.IMPLICIT_CAST) v = v.argument
        if (v is IrConst) return v.takeIf { it.value == null && form.nullable }
        if (v is IrCall && v.symbol.owner.kotlinFqName.asString() == "kotlin.to") return v.takeIf { form.arity == 2 && v.arguments.size == 2 && v.arguments.all { it != null } && literalNiche(v.arguments.map { it!! }, form) }
        if (v is IrConstructorCall) {
            val n = v.type.classFqName?.asString()
            val arity = if (n == "kotlin.Pair") 2 else if (n == "kotlin.Triple") 3 else return null
            return v.takeIf { arity == form.arity && v.arguments.size == arity && v.arguments.all { it != null } && literalNiche(v.arguments.map { it!! }, form) }
        }
        if (v !is IrCall) return null
        val callee = v.symbol.owner
        val shape = PairResults.of(callee) ?: return null
        if (GoStub.ofFunction(callee) != null || !form.accepts(shape)) return null
        val callTypes = (v.type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null } ?: return null
        if (callTypes.size != types.size || callTypes.indices.any { !sameType(callTypes[it], types[it]) }) return null
        return v
    }

    /**
     * A local that IrToGo declares as `rt.Opt[X]` (P-348, [TypeMapper.optVariable]: a nullable value class with several properties) has another Go type than the
     * `*X` of a pair's component, so `s, n := f()` would not give it its Go type: such a destructuring keeps the pair. Decided on the declaration (the class names
     * that [TypeMapper.optVariable] needs are not known in a lowering): any nullable value class with several properties.
     */
    private fun optLocal(v: IrVariable): Boolean {
        val t = v.type as? IrSimpleType ?: return false
        if (!t.isMarkedNullable()) return false
        val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        return TypeMapper.isMultiFieldValueClass(c)
    }

    /** P-366: a tuple literal of a nullable form with a niche is not null when its niche argument is not: its Kotlin type is a non-null class of the program. */
    private fun literalNiche(args: List<IrExpression>, form: PairResults.Form): Boolean =
        !form.nullable || form.ok || args[form.niche].type.let { !it.isMarkedNullable() && PairResults.isNiche(it) }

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

    /** P-366: true when [s] reads or stores a variable or parameter whose name is one of [names] (one that [s] declares itself as well: conservative). */
    private fun usesName(s: IrStatement, names: Set<String>): Boolean {
        var found = false
        s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol.owner.name.asString() in names) found = true
                super.visitGetValue(expression)
            }
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol.owner.name.asString() in names) found = true
                super.visitSetValue(expression)
            }
        }, null)
        return found
    }

    /** P-366: true when [s] stores into [sym] somewhere. */
    private fun writes(s: IrStatement, sym: IrValueSymbol): Boolean {
        var found = false
        s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol == sym) found = true
                super.visitSetValue(expression)
            }
        }, null)
        return found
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
