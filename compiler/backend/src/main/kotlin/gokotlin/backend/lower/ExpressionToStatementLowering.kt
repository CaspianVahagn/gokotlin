package gokotlin.backend.lower

import gokotlin.backend.codegen.GoImplements
import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktOrigins
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.TempNames
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.statements
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

/**
 * S1-02 expression -> statement lowering (spec 03-core-language.md#expression--statement-s1-02).
 *
 * Go has no value-producing `if`/`when`/block, so every such construct used as a *value* is rewritten into statements
 * placed before the statement that uses it; the value flows through a temporary `_t<n>` (`var _tN T`, each branch ends
 * in `_tN = <branch value>`). Rules:
 *
 * - Branches whose type is `Nothing` (`return`, `throw`, `TODO()`) are emitted as plain statements, no assignment.
 * - A `when` in statement position, or whose value is discarded, becomes a plain `if`/`else if` chain with no temporary.
 *   An `else if` chain shares one temporary (the chain is not nested per level).
 * - Evaluation order: while hoisting an operand, the operands *before* it that are not pure (calls, reads of a `var`)
 *   are first spilled to temporaries, so `g(a(), if (c) b() else d())` still calls `a` first. A condition that needs
 *   statements of its own moves into an `else { ... }` so it is still evaluated lazily.
 * - `while (cond)` whose condition needs statements becomes `while (true) { <stmts>; if (!cond) break; body }`;
 *   `do { body } while (cond)` becomes `do { body; if (!cond) break } while (true)` (so the condition sees the body's variables).
 * - Synthetic blocks (`when` subject, `i++`) are flattened into the enclosing statement list and their compiler
 *   temporaries are renamed to `_t<n>`; a postfix `i++` whose value is unused collapses to a plain increment.
 * - Trees that need none of this are returned untouched, so the output of simple code does not change.
 *
 * - Lambdas and local functions are Go func literals with a body of their own: each is lowered as a function of its own, with
 *   its own temporary counter (`_t1` restarts inside every literal; a literal never sees the temporaries of the function around it,
 *   so the names cannot collide). The enclosing function's statement list is not touched by them.
 * - A `var` that some lambda or local function assigns is not stable: a call between two operands may change it (S1-07, Q41), so
 *   such a read is spilled like a call result when a later operand contains a call.
 *
 * Source offsets of the originating expression are copied to every node created here, which keeps `//line` mapping.
 * - `try` (S4-02) is handled like a `when`: as a value it gets a temporary that the body and every `catch` assign (a branch that ends in
 *   `return`, `throw`, `break` assigns nothing); the `try` itself stays an `IrTry` whose body, catches and `finally` are plain statement blocks,
 *   which IrToGo prints as a func literal with `defer` / `recover` (the closure and the control-flow flags are codegen, not IR).
 *
 * - The value of a statement-template intrinsic (`@GoIntrinsic(into = ...)` / `statement = true`, P-10, Q63 / Q82) is made from statements: `val x = xs.removeAt(0)`
 *   is `val x = xs[0]; xs = slices.Delete(...)` (the value is read before the call), `if (s.add(e))` is `val _t1 = !(e in s); s[e] = {}; if (_t1)`, `sb.append(a).append(b)`
 *   is the two statements on `sb` (the value of `append` is its receiver); see [ValueForm].
 *
 * Runs last before IR -> Go (spec 01-pipeline.md#lowering-order). Elvis/safe calls (S3-09) are
 * left alone and reported by IrToGo as unsupported. Returnable blocks only appear with inlining (S2-01).
 */
class ExpressionToStatementLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) for (d in file.declarations) declaration(d, ctx, file)
    }

    private fun declaration(d: IrDeclaration, ctx: GoktContext, file: IrFile) {
        when (d) {
            is IrSimpleFunction -> if (d.body is IrBlockBody) FunctionLowering(d, ctx, ClosureWrites.of(d)).run()
            is org.jetbrains.kotlin.ir.declarations.IrConstructor -> if (d.body is IrBlockBody) FunctionLowering(d, ctx, ClosureWrites.of(d)).run()
            is IrClass -> d.declarations.forEach { declaration(it, ctx, file) }
            // the body of an enum entry (`ADD { override fun apply... }`) is a class of its own (P-09, Q13)
            is org.jetbrains.kotlin.ir.declarations.IrEnumEntry -> d.correspondingClass?.let { declaration(it, ctx, file) }
            is IrProperty -> {
                d.getter?.let { declaration(it, ctx, file) }
                d.setter?.let { declaration(it, ctx, file) }
                d.backingField?.let { initializer(it, ctx, file) }
            }
            else -> {}
        }
    }

    /**
     * The initializer of a top-level property (S1-09) is lowered like the body of a function `() -> T` that returns it. When that
     * needs no statements the initializer stays the plain expression; otherwise it becomes a block of origin
     * [GoktOrigins.INIT_FUNC] holding that function, which IrToGo prints as `var x = func() T { ...; return v }()`.
     */
    private fun initializer(field: IrField, ctx: GoktContext, file: IrFile) {
        val body = field.initializer ?: return
        val init = body.expression
        if (init is IrConst) return
        val fn = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier("<init-${field.name}>")
            returnType = field.type
            startOffset = init.startOffset
            endOffset = init.endOffset
        }
        fn.parent = file
        val block = ctx.irBuiltIns.irFactory.createBlockBody(init.startOffset, init.endOffset)
        block.statements += IrReturnImpl(init.startOffset, init.endOffset, ctx.irBuiltIns.nothingType, fn.symbol, init)
        fn.body = block
        ReturnableBlocks().lowerBuilt(fn, ctx, file)
        FunctionLowering(fn, ctx, ClosureWrites.of(fn)).run()
        val single = block.statements.singleOrNull() as? IrReturn
        if (single != null) { body.expression = single.value; return }
        val wrapper = IrBlockImpl(init.startOffset, init.endOffset, field.type, GoktOrigins.INIT_FUNC)
        wrapper.statements += fn
        body.expression = wrapper
    }
}

private val TEMP = Name.identifier("_t")

/**
 * The variables that are assigned from inside a function other than the one declaring them (a lambda or local function that
 * captures a `var` and writes it). Shared by the lowering of a top-level function and of all literals nested in it.
 */
private class ClosureWrites(private val symbols: Set<IrValueSymbol>) {
    operator fun contains(s: IrValueSymbol) = s in symbols

    val isEmpty: Boolean get() = symbols.isEmpty()

    companion object {
        fun of(root: IrFunction): ClosureWrites {
            val declaredIn = HashMap<IrValueSymbol, IrFunction>()
            val written = HashSet<IrValueSymbol>()
            val stack = ArrayList<IrFunction>().apply { add(root) }
            root.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitFunction(declaration: IrFunction) {
                    stack += declaration
                    super.visitFunction(declaration)
                    stack.removeAt(stack.size - 1)
                }
                override fun visitVariable(declaration: IrVariable) {
                    declaredIn[declaration.symbol] = stack.last()
                    super.visitVariable(declaration)
                }
                override fun visitSetValue(expression: IrSetValue) {
                    // a variable of the enclosing function that is not declared in the literal being visited
                    val owner = declaredIn[expression.symbol]
                    if (owner != null && owner !== stack.last()) written += expression.symbol
                    super.visitSetValue(expression)
                }
            }, null)
            return ClosureWrites(written)
        }
    }
}

/** [selectBlock]: [fn] is the lambda of a `select { }` (P-232), whose statements are the cases of the Go `select`. */
private class FunctionLowering(private val fn: IrFunction, private val ctx: GoktContext, private val closureWrites: ClosureWrites, private val selectBlock: Boolean = false) {
    private val temps = TempNames()
    private val builtIns = ctx.irBuiltIns

    fun run() {
        val body = fn.body as IrBlockBody
        lowerNested(body)
        if (!hasWork(body)) return
        val out = ArrayList<IrStatement>()
        if (selectBlock) selectCases(body.statements, out)
        else for (s in body.statements) { statement(s, out); if (terminates(s)) break }
        body.statements.clear()
        body.statements.addAll(out)
        if (fn is IrSimpleFunction && GoImplements.stubMethod(fn)?.let { GoImplements.directMulti(fn, it) } == true) returnInBranches(body)
        numberTemporaries(body)
    }

    /**
     * P-113: `return if (c) Pair(a, b) else Pair(x, y)` of a member that is the Go method with several results was lowered to `val t; if (c) t = Pair(a, b) else t = Pair(x, y); return t`. The
     * Go method returns the values, not the pair, so the `return` goes into the branches (`return a, b`) and the temporary is dropped. Only when the last two statements are that `when` and
     * the `return` of the temporary, every branch ends in an assignment to it, and nothing else uses it.
     */
    private fun returnInBranches(body: IrBlockBody) {
        val st = body.statements
        if (st.size < 3) return
        val ret = st.last() as? IrReturn ?: return
        val v = ((ret.value as? IrGetValue)?.symbol?.owner as? IrVariable)?.takeIf { it.initializer == null && it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE } ?: return
        val w = st[st.size - 2] as? IrWhen ?: return
        var sets = 0
        fun can(e: IrExpression): Boolean = when {
            e is IrSetValue && e.symbol == v.symbol -> { sets++; true }
            e is IrWhen -> e.branches.isNotEmpty() && e.branches.last() is IrElseBranch && e.branches.all { can(it.result) }
            e is IrContainerExpression && e.statements.isNotEmpty() -> (e.statements.last() as? IrExpression)?.let(::can) == true
            else -> false
        }
        if (!can(w)) return
        var uses = 0
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) uses++ }
        }, null)
        if (uses != 1) return
        fun convert(e: IrExpression): IrExpression = when (e) {
            is IrSetValue -> IrReturnImpl(e.startOffset, e.endOffset, builtIns.nothingType, fn.symbol, e.value)
            is IrWhen -> { for (b in e.branches) b.result = convert(b.result); e }
            is IrContainerExpression -> { e.statements[e.statements.lastIndex] = convert(e.statements.last() as IrExpression); e }
            else -> e
        }
        convert(w)
        st.removeAt(st.size - 1)
        st.remove(v)
    }

    /** The lambdas of the `select { }`s of this function (not of the literals in it): their statements are statements of this function in Go. */
    private val selectBlocks: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** Lambdas and local functions inside [body] are lowered as functions of their own (each recursion handles the literals nested deeper). */
    private fun lowerNested(body: IrBlockBody) {
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {}
            override fun visitCall(expression: IrCall) {
                if (SelectCalls.isSelect(expression)) (expression.arguments.singleOrNull() as? IrFunctionExpression)?.let { selectBlocks += it.function }
                super.visitCall(expression)
            }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.body is IrBlockBody) FunctionLowering(declaration, ctx, closureWrites, declaration in selectBlocks).run()
            }
        }, null)
    }

    /**
     * P-232: the block of `select { }`. Its case calls stay its statements (IrToGo reads them as the cases of the Go `select`); the arguments of the cases (the
     * channels, the sent values, the duration of `onAfter`) are what Go evaluates once, in source order, when the `select` is reached. When one needs statements
     * (`onAfter((if (left < 1L) 1L else left).milliseconds)`), they go into one block of origin [GoktOrigins.SELECT_ARGS] at the start, printed before the `select`.
     * Order: an argument of an earlier case that is not pure is first spilled to a temporary, so that it is still evaluated before those statements. A `val` of
     * the block is a statement of that block too, in its place; any other statement is left as it is and reported by IrToGo (S5-06).
     */
    private fun selectCases(statements: List<IrStatement>, out: MutableList<IrStatement>) {
        val scope = fn.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.symbol
        val pre = ArrayList<IrStatement>()
        val earlier = ArrayList<Pair<IrCall, Int>>() // the arguments of the cases before the one being lowered
        fun spillEarlier(later: List<IrStatement>) {
            for ((call, i) in earlier) {
                val a = call.arguments[i] ?: continue
                if (isPure(a, later)) continue
                val t = temp(a.type, a)
                t.initializer = a
                pre += t
                call.arguments[i] = read(t, a)
            }
        }
        val cases = ArrayList<IrStatement>()
        for (s in statements) {
            val call = SelectCalls.caseCall(s, scope)
            when {
                call != null -> {
                    // the arguments between the receiver and the case's block
                    for (i in 1 until call.arguments.size - 1) {
                        val a = call.arguments[i] ?: continue
                        val p = ArrayList<IrStatement>()
                        val v = value(a, p)
                        if (p.isNotEmpty()) spillEarlier(p)
                        pre += p
                        call.arguments[i] = v
                        earlier += call to i
                    }
                    cases += s
                }
                s is IrVariable -> {
                    val p = ArrayList<IrStatement>()
                    statement(s, p)
                    if (p.size > 1 || containsCall(s)) spillEarlier(p)
                    pre += p
                }
                else -> cases += s
            }
        }
        if (pre.isNotEmpty()) out += IrBlockImpl(fn.startOffset, fn.endOffset, builtIns.unitType, GoktOrigins.SELECT_ARGS, pre)
        out += cases
    }

    /**
     * Names every compiler temporary `_t1`, `_t2`, ... in order of appearance, so the numbers read top to bottom. The temporaries of the arguments of a `select`
     * (P-232) are printed before the Go `select`, in this function: they go on from its numbers instead of starting a second `_t1`.
     */
    private fun numberTemporaries(body: IrBlockBody) {
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

            override fun visitVariable(declaration: IrVariable) {
                if (declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) declaration.name = Name.identifier(temps.next())
                super.visitVariable(declaration)
            }

            override fun visitFunction(declaration: IrFunction) { // a literal numbers its own temporaries
                if (declaration in selectBlocks) declaration.body?.acceptChildren(this, null)
            }
        }, null)
    }

    // ------------------------------------------------------------ detection

    /** True when [e] contains something this pass rewrites. Untouched trees keep their exact IR. */
    private fun hasWork(e: IrElement): Boolean {
        var found = false
        val discarded = HashSet<IrCall>() // a statement-template call whose value nobody uses needs no work (identity: IrCall has no equals)
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (found) return
                element.acceptChildren(this, null)
            }

            override fun visitBlockBody(body: IrBlockBody) {
                body.statements.filterIsInstance<IrCall>().forEach { discarded += it }
                super.visitBlockBody(body)
            }

            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) (expression.argument as? IrCall)?.let { discarded += it }
                super.visitTypeOperator(expression)
            }

            override fun visitCall(expression: IrCall) {
                if (hasValueForm(expression) && expression !in discarded) found = true else super.visitCall(expression)
            }

            override fun visitWhen(expression: IrWhen) {
                if (isLogical(expression)) super.visitWhen(expression) else found = true
            }

            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE) found = true // that one is a function value, see IrToGo
            }

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                if (hasClosureHazard(expression.arguments)) found = true else super.visitMemberAccess(expression)
            }

            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (hasClosureHazard(expression.arguments)) found = true else super.visitStringConcatenation(expression)
            }

            override fun visitVariable(declaration: IrVariable) {
                if (declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) found = true else super.visitVariable(declaration)
            }

            override fun visitWhileLoop(loop: IrWhileLoop) {
                if (hasHoist(loop.condition)) found = true else super.visitWhileLoop(loop)
            }

            override fun visitDoWhileLoop(loop: IrDoWhileLoop) {
                found = true
            }

            override fun visitTry(aTry: IrTry) {
                found = true
            }

            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
        }, null)
        return found
    }

    /** True when evaluating [e] as a value needs statements before it. */
    private fun hasHoist(e: IrExpression): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (found) return
                element.acceptChildren(this, null)
            }

            override fun visitWhen(expression: IrWhen) {
                if (isLogical(expression)) super.visitWhen(expression) else found = true
            }

            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE) found = true // that one is a function value, see IrToGo
            }

            override fun visitTry(aTry: IrTry) {
                found = true
            }

            override fun visitThrow(expression: IrThrow) {
                found = true // a statement of its own when it is a value (`error()` in an expression, S2-09)
            }

            override fun visitCall(expression: IrCall) {
                if (hasValueForm(expression)) found = true else super.visitCall(expression)
            }

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                if (hasClosureHazard(expression.arguments)) found = true else super.visitMemberAccess(expression)
            }

            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (hasClosureHazard(expression.arguments)) found = true else super.visitStringConcatenation(expression)
            }

            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        }, null)
        return found
    }

    /** `a && b` / `a || b` are `when` in IR and stay Go operators as long as no operand needs statements. */
    private fun isLogical(w: IrWhen): Boolean =
        (w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR) && w.branches.none { hasHoist(it.condition) || hasHoist(it.result) }

    // ------------------------------------------------------------ statements

    private fun statement(s: IrStatement, out: MutableList<IrStatement>) {
        when (s) {
            is IrVariable -> {
                // a variable initialised by a `Nothing` expression (`val s: String = error(...)`) is unreachable: its initializer is a statement
                val init = s.initializer
                if (init != null && neverCompletes(init)) { statement(init, out); return }
                // `val x = xs.removeAt(0)`: the variable takes the value read before the call, the call follows it
                if (init is IrCall && hasValueForm(init)) {
                    val form = valueForm(init, out)
                    if (form.before != null) { s.initializer = form.before; out += s; out += init; return }
                    s.initializer = form.after
                    out += init
                    out += s
                    return
                }
                // P-141: `val x: T? = if (c) a else b` / `when` (also as the value of an inlined block, `withTimeoutOrNull`): the variable is declared first and the branches assign it, no result temporary that is copied to it
                if (s.origin == IrDeclarationOrigin.DEFINED && init != null && assignableWhen(init, s.type) != null) {
                    declareThenAssign(s, init, out)
                    return
                }
                val before = out.size
                s.initializer?.let { s.initializer = value(it, out) }
                nameHoistedAfter(s, out, before)
                out += s
            }
            is IrSetValue -> { s.value = value(s.value, out); out += s }
            is IrSetField -> { s.value = value(s.value, out); out += s }
            // a return of a `Nothing` value (`fun f(): Int = TODO()`) is unreachable: the value is a statement, the return is dropped
            is IrReturn -> if (neverCompletes(s.value)) statement(s.value, out) else {
                s.value = value(s.value, out)
                // P-143 (B1): `fun f(xs: List<Int>) = xs.forEach { println(it) }`: what is left of the inlined call is a block (the inliner's argument container) or the
                // loop of type Unit; it is a statement of the function, as in the block body `{ xs.forEach { } }`, and the return keeps no value
                val v = s.value
                if ((v is IrContainerExpression || v is IrLoop) && v.type.isUnit() && (s.returnTargetSymbol.owner as? IrSimpleFunction)?.returnType?.isUnit() == true) {
                    statement(v, out)
                    s.value = unitValue(v)
                }
                out += s
            }
            is IrThrow -> { s.value = value(s.value, out); out += s }
            is IrTypeOperatorCall ->
                if (s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) statement(s.argument, out)
                else out += value(s, out)
            is IrWhen -> whenStmt(s, null, out)
            is IrTry -> tryStmt(s, null, out)
            is IrContainerExpression -> container(s, out)
            is IrWhileLoop -> whileLoop(s, out)
            is IrDoWhileLoop -> doWhileLoop(s, out)
            is IrBreak, is IrContinue -> out += s
            is IrConst, is IrGetValue -> {} // a value without effect
            // a statement-template call whose value is dropped stays the one statement (its operands may still need statements)
            is IrCall -> if (hasValueForm(s)) { operands(s.arguments, out); out += s } else { val v = value(s, out); if (!hasNoEffect(v)) out += v }
            is IrExpression -> { val v = value(s, out); if (!hasNoEffect(v)) out += v }
            else -> out += s
        }
    }

    /** The `when` that [e] is, or that ends the plain block [e] (no statement before it never completes), when it is a branching value of type [type] with an `else`. */
    private fun assignableWhen(e: IrExpression, type: IrType): IrWhen? = when {
        e is IrWhen -> e.takeIf { !isLogical(it) && !it.type.isNothing() && it.type != builtIns.unitType && it.type == type && it.branches.any { b -> b is IrElseBranch } && hasHoist(it) }
        e is IrContainerExpression && e.statements.isNotEmpty() && e.statements.dropLast(1).none { st -> st is IrExpression && neverCompletes(st) } ->
            (e.statements.last() as? IrExpression)?.let { assignableWhen(it, type) }
        else -> null
    }

    private fun declareThenAssign(v: IrVariable, e: IrExpression, out: MutableList<IrStatement>) {
        if (e is IrContainerExpression) {
            for (st in e.statements.dropLast(1)) statement(st, out)
            declareThenAssign(v, e.statements.last() as IrExpression, out)
            return
        }
        v.initializer = null
        out += v
        whenStmt(e as IrWhen, v, out)
    }

    /**
     * `val titles = xs.filter { }.map { }`: the value is the last local that the hoisted blocks declared (`result_1`), named for being that value. It takes the name of [v], which IrToGo
     * then prints as the same Go variable (a `val` that copies a local of its own name declares nothing), so the chain is the loops that fill `titles`, not `titles := result_1` (P-138).
     */
    private fun nameHoistedAfter(v: IrVariable, out: List<IrStatement>, from: Int) {
        val r = (v.initializer as? IrGetValue)?.symbol?.owner as? IrVariable ?: return
        if (v.isVar || (from until out.size).none { out[it] === r } || r.origin != IrDeclarationOrigin.DEFINED || v.origin != IrDeclarationOrigin.DEFINED) return
        if (r.name.asString().startsWith("_t") || r.name.asString().startsWith("<") || v.name.asString().startsWith("_t") || v.name.asString().startsWith("<")) return
        // [r] is one of the locals that this initializer hoisted (not a variable of the user), and the declaration of [v] is its only reader: the name was claimed against the user's variables
        if (!sameGoType(r.type, v.type)) return
        // P-143: a value of a fused loop (named after the next lambda's parameter, `it_1`) that is the user's local of the lambda before it (`var score = 0; ...; score`)
        // takes that local's name: the local is the value, nothing writes it after the lambda (the gate admits no closures)
        if (FusedLocals.keepsName(v) && !FusedLocals.isFused(r) && !TypeMapper.isMutableList(r.type)) { v.name = r.name; return }
        HoistedNames.renamed(r, r.name)
        r.name = v.name
    }

    /** [from] is [to], or a subtype of it with the same nullability (`MutableList<String>` held as `List<String>`: both are the slice). */
    private fun sameGoType(from: IrType, to: IrType): Boolean =
        from == to || (from.isMarkedNullable() == to.isMarkedNullable() && to.classOrNull?.let { from.isSubtypeOfClass(it) } == true)

    /**
     * A statement after which the code is unreachable: an expression of type `Nothing` (`throw`, `return`, `error()`), or a variable that
     * such an expression initialises. The statements after it are dropped, so Go sees no unreachable code (vet) after a `panic`.
     */
    private fun terminates(s: IrStatement): Boolean = when (s) {
        is IrVariable -> s.initializer?.let(::neverCompletes) == true
        is IrExpression -> neverCompletes(s)
        else -> false
    }

    /**
     * True when [e] never completes: its type is `Nothing`, or it is a `throw`, or a block whose last statement is one (the inliner
     * types the body of `TODO()` in `fun f(): Int = TODO()` as `Unit`).
     */
    private fun neverCompletes(e: IrExpression): Boolean = cannotComplete(e)

    /**
     * A comparison or negation of constants and reads, whose value nobody uses: `index >= 0` left over when an inlined function's
     * result is discarded (`list.remove(x)` as a statement). Go rejects such an expression statement.
     */
    private fun hasNoEffect(e: IrExpression): Boolean = when (e) {
        is IrConst, is IrGetValue -> true
        is IrCall -> Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.Operator && e.arguments.all { it != null && hasNoEffect(it) }
        else -> false
    }

    private fun container(c: IrContainerExpression, out: MutableList<IrStatement>) {
        incrementOf(c)?.let { out += it; return }
        // a user block only needs Go braces when it declares something (a `do { } while` is wrapped in a block of its own)
        if (c is IrBlock && c.origin == null && c.statements.any { it is IrVariable }) {
            val inner = ArrayList<IrStatement>()
            for (s in c.statements) { statement(s, inner); if (terminates(s)) break }
            out += IrBlockImpl(c.startOffset, c.endOffset, builtIns.unitType, null, inner)
        } else {
            for (s in c.statements) { statement(s, out); if (terminates(s)) break }
        }
    }

    /**
     * `i++` / `i--` / `++i` / `--i` whose value is unused collapse to the single assignment `i = i.inc()` (which IrToGo prints as
     * `i++`). Postfix: `{ val tmp = i; i = tmp.inc(); tmp }`, the temporary read inside `inc` becomes a read of `i`.
     * Prefix: `{ i = i.inc(); i }`.
     */
    private fun incrementOf(c: IrContainerExpression): IrStatement? {
        val st = c.statements
        when (c.origin) {
            IrStatementOrigin.POSTFIX_INCR, IrStatementOrigin.POSTFIX_DECR -> {
                val tmp = st.getOrNull(0) as? IrVariable ?: return null
                val init = tmp.initializer ?: return null
                val set = st.getOrNull(1) ?: return null
                if (st.size != 3 || (st[2] as? IrGetValue)?.symbol != tmp.symbol) return null
                val call: IrCall
                when {
                    set is IrSetValue && init is IrGetValue && init.symbol == set.symbol -> call = set.value as? IrCall ?: return null
                    set is IrCall && isDefaultSetter(set) && init is IrCall && isGetterOf(init, set) -> call = set.arguments.last() as? IrCall ?: return null
                    else -> return null
                }
                if ((call.arguments[0] as? IrGetValue)?.symbol != tmp.symbol) return null
                // `{ val tmp = i; i = tmp.inc(); tmp }` -> `i = i.inc()`: the temporary read becomes a read of the variable itself
                call.arguments[0] = if (init is IrGetValue) IrGetValueImpl(init.startOffset, init.endOffset, init.type, init.symbol, null) else init
                return set
            }
            IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.PREFIX_DECR -> {
                val set = st.getOrNull(0) ?: return null
                if (st.size != 2) return null
                return when {
                    set is IrSetValue && (st[1] as? IrGetValue)?.symbol == set.symbol -> set
                    set is IrCall && isDefaultSetter(set) && (st[1] as? IrCall)?.let { isGetterOf(it, set) } == true -> set
                    else -> null
                }
            }
            else -> return null
        }
    }

    private fun isDefaultSetter(c: IrCall): Boolean =
        Builtins.classify(c.symbol.owner, c.arguments.size) is CalleeKind.PropertyWrite || isMemberDefault(c.symbol.owner) && c.symbol.owner.correspondingPropertySymbol?.owner?.setter === c.symbol.owner

    private fun isMemberDefault(f: IrSimpleFunction) = f.parent is IrClass && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR

    /** [get] reads the property that the setter call [set] writes (both default accessors of a property; a member's on the same receiver variable). */
    private fun isGetterOf(get: IrCall, set: IrCall): Boolean {
        val g = get.symbol.owner.correspondingPropertySymbol
        if (g == null || g != set.symbol.owner.correspondingPropertySymbol) return false
        if (isMemberDefault(get.symbol.owner)) {
            val a = get.arguments[0] as? IrGetValue ?: return false
            val b = set.arguments[0] as? IrGetValue ?: return false
            return a.symbol == b.symbol && g.owner.getter === get.symbol.owner
        }
        return Builtins.classify(get.symbol.owner, get.arguments.size) is CalleeKind.PropertyRead
    }

    private fun whileLoop(w: IrWhileLoop, out: MutableList<IrStatement>) {
        val condPre = ArrayList<IrStatement>()
        val cond = value(w.condition, condPre)
        val body = w.body?.let { countingLoopBody(w, it) ?: loopBody(it) }
        if (condPre.isEmpty()) {
            w.condition = cond
            w.body = body
            out += w
            return
        }
        // while (true) { <condPre>; if (!cond) break; <body> }: the condition is re-evaluated every iteration
        val exit = IrWhenImpl(cond.startOffset, cond.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        exit.branches += IrBranchImpl(cond.startOffset, cond.endOffset, not(cond), IrBreakImpl(cond.startOffset, cond.endOffset, builtIns.nothingType, w))
        val stmts = ArrayList<IrStatement>(condPre)
        stmts += exit
        if (body is IrContainerExpression) stmts += body.statements else if (body != null) stmts += body
        w.condition = IrConstImpl(w.condition.startOffset, w.condition.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
        w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
        out += w
    }

    /**
     * `do { body } while (cond)` -> `do { body; <cond statements>; if (!cond) break } while (true)`, printed as `for { ... }`.
     * The condition may read variables declared in the body, which is why the test sits inside the same scope. A `continue`
     * would skip the test, so a loop with one keeps its test in the loop header when it can ([GoktOrigins.DO_WHILE_FOR]) and
     * otherwise marks where the test begins ([GoktOrigins.DO_WHILE_GOTO]), for a label that the `continue` jumps to.
     */
    private fun doWhileLoop(w: IrDoWhileLoop, out: MutableList<IrStatement>) {
        val stmts = ArrayList<IrStatement>()
        val body = w.body?.let { loopBody(it) }
        if (body is IrContainerExpression) stmts += body.statements else if (body != null) stmts += body
        val pre = ArrayList<IrStatement>()
        val cond = value(w.condition, pre)
        if (isTrueConst(cond)) {
            stmts += pre
        } else if (!continues(w, stmts)) {
            stmts += pre
            stmts += exitIfNot(cond, w)
            w.origin = GoktOrigins.DO_WHILE
        } else if (pre.isEmpty() && !readsAnyOf(cond, stmts.filterIsInstance<IrVariable>())) {
            w.origin = GoktOrigins.DO_WHILE_FOR
            w.condition = cond
            w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
            out += w
            return
        } else {
            val inner = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, GoktOrigins.DO_WHILE_BODY, ArrayList(stmts))
            stmts.clear()
            stmts += inner
            stmts += pre
            stmts += exitIfNot(cond, w)
            w.origin = GoktOrigins.DO_WHILE_GOTO
        }
        w.condition = IrConstImpl(w.condition.startOffset, w.condition.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
        w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
        out += w
    }

    private fun exitIfNot(cond: IrExpression, w: IrDoWhileLoop): IrStatement {
        val exit = IrWhenImpl(cond.startOffset, cond.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        exit.branches += IrBranchImpl(cond.startOffset, cond.endOffset, not(cond), IrBreakImpl(cond.startOffset, cond.endOffset, builtIns.nothingType, w))
        return exit
    }

    /** True when a `continue` of [loop] is in [body]; a lambda or a local class has jumps of its own. */
    private fun continues(loop: IrLoop, body: List<IrStatement>): Boolean {
        var found = false
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitContinue(jump: IrContinue) { if (jump.loop === loop) found = true }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
        }
        body.forEach { it.accept(visitor, null) }
        return found
    }

    private fun readsAnyOf(e: IrExpression, vars: List<IrVariable>): Boolean {
        if (vars.isEmpty()) return false
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (vars.any { it.symbol == expression.symbol }) found = true }
        }, null)
        return found
    }

    private fun not(e: IrExpression): IrExpression {
        val call = IrCallImpl(e.startOffset, e.endOffset, builtIns.booleanType, builtIns.booleanNotSymbol, 0, IrStatementOrigin.EXCL, null)
        call.arguments[0] = e
        return call
    }

    private fun loopBody(body: IrExpression): IrExpression {
        if (!hasWork(body)) return body
        val stmts = ArrayList<IrStatement>()
        into(body, null, stmts)
        return IrBlockImpl(body.startOffset, body.endOffset, builtIns.unitType, null, stmts)
    }

    /**
     * P-191: the body of a counting loop ([GoktOrigins.RANGE_FOR], [GoktOrigins.RANGE_FOR_GUARDED]) ends with its step (and the next test of a guarded loop), which
     * IrToGo prints as the post statement of the Go `for` header. A user body that ends in `return`, `throw`, `break` or `continue` makes them unreachable *in the
     * body*, but not in Go: `continue` still runs the post statement. So they are kept: the user statements are lowered as before (what follows a jump in them is
     * dropped as anywhere), then the step is appended. Null for any other loop, or a body without that tail (left to [loopBody]).
     */
    private fun countingLoopBody(w: IrWhileLoop, body: IrExpression): IrExpression? {
        if (w.origin != GoktOrigins.RANGE_FOR && w.origin != GoktOrigins.RANGE_FOR_GUARDED) return null
        if (!hasWork(body)) return null
        val all = (body as? IrContainerExpression)?.statements ?: return null
        val tail = if (w.origin == GoktOrigins.RANGE_FOR_GUARDED) 2 else 1
        if (all.size < tail || all.takeLast(tail).zip(listOf(GoktOrigins.RANGE_NEXT, GoktOrigins.RANGE_STEP).takeLast(tail)).any { (s, o) -> (s as? IrSetValue)?.origin != o }) return null
        // as [into] lowers the whole body (each statement on its own, nothing after a jump), but the tail stays
        val stmts = ArrayList<IrStatement>()
        for (s in all.dropLast(tail)) { statement(s, stmts); if (terminates(s)) break }
        for (s in all.takeLast(tail)) statement(s, stmts)
        return IrBlockImpl(body.startOffset, body.endOffset, builtIns.unitType, null, stmts)
    }

    // ------------------------------------------------------------ values

    /** Lowers [e] used as a value: statements it needs are appended to [pre]; the result is a pure-after-[pre] expression. */
    private fun value(e: IrExpression, pre: MutableList<IrStatement>): IrExpression {
        if (!hasHoist(e)) return e
        return when (e) {
            is IrWhen -> {
                if (isLogical(e)) e
                else if (e.type.isNothing() || e.type == builtIns.unitType) { whenStmt(e, null, pre); unitValue(e) }
                else {
                    val t = temp(e.type, e)
                    pre += t
                    whenStmt(e, t, pre)
                    read(t, e)
                }
            }
            is IrTry -> {
                if (e.type.isNothing() || e.type == builtIns.unitType) { tryStmt(e, null, pre); unitValue(e) }
                else {
                    val t = temp(e.type, e)
                    pre += t
                    tryStmt(e, t, pre)
                    read(t, e)
                }
            }
            is IrThrow -> { statement(e, pre); unitValue(e) }
            is IrContainerExpression -> {
                if (e.statements.isEmpty()) return unitValue(e)
                for (s in e.statements.dropLast(1)) { statement(s, pre); if (terminates(s)) return unitValue(e) }
                when (val last = e.statements.last()) {
                    is IrExpression -> value(last, pre)
                    else -> { statement(last, pre); unitValue(e) }
                }
            }
            is IrTypeOperatorCall -> { e.argument = value(e.argument, pre); e }
            is IrStringConcatenation -> {
                val args = e.arguments.toMutableList<IrExpression?>()
                operands(args, pre)
                e.arguments.clear()
                e.arguments.addAll(args.filterNotNull())
                e
            }
            is IrCall -> {
                if (!hasValueForm(e)) { operands(e.arguments, pre); e }
                else {
                    val form = valueForm(e, pre)
                    if (form.before == null) { pre += e; form.after!! }
                    else {
                        val t = temp(form.before.type, form.before)
                        t.initializer = form.before
                        pre += t
                        pre += e
                        read(t, e)
                    }
                }
            }
            is IrMemberAccessExpression<*> -> { operands(e.arguments, pre); e }
            is IrVararg -> {
                val parts = e.elements.map { (it as? IrSpreadElement)?.expression ?: it as IrExpression }.toMutableList<IrExpression?>()
                operands(parts, pre)
                e.elements.forEachIndexed { i, el ->
                    val v = parts[i]!!
                    if (el is IrSpreadElement) el.expression = v else e.elements[i] = v
                }
                e
            }
            else -> e
        }
    }

    /**
     * Evaluation order: operands before the last one that needs statements are spilled unless they are pure. A read of a `var` that
     * a closure assigns is also spilled when a later operand calls something: Go leaves the order of such a read and the call
     * unspecified (gc reads after the call), Kotlin reads first.
     */
    private fun operands(args: MutableList<IrExpression?>, pre: MutableList<IrStatement>) {
        val parts = args.map { a -> ArrayList<IrStatement>().let { p -> p to a?.let { value(it, p) } } }
        val last = parts.indexOfLast { it.first.isNotEmpty() }
        val lastCall = parts.indexOfLast { p -> p.second?.let { containsCall(it) } == true }
        for ((i, part) in parts.withIndex()) {
            pre += part.first
            var r = part.second
            val later = parts.drop(i + 1)
            val spill = r != null && ((i < last && !isPure(r, later.flatMap { it.first })) || (i < lastCall && readsClosureVar(r)))
            if (spill) {
                val t = temp(r.type, r)
                t.initializer = r
                pre += t
                r = read(t, r)
            }
            args[i] = r
        }
    }

    /** True when an operand reads a closure-assigned `var` and a later operand contains a call. */
    private fun hasClosureHazard(args: List<IrExpression?>): Boolean {
        val firstRead = args.indexOfFirst { it != null && readsClosureVar(it) }
        return firstRead >= 0 && args.drop(firstRead + 1).any { it != null && containsCall(it) }
    }

    /**
     * True when [e] reads something that a call elsewhere may change: a `var` that a closure assigns (Q41), a `var` top-level property
     * (S1-09, Q48) or an array element. Go leaves the order of such a read and a later call unspecified.
     */
    private fun readsClosureVar(e: IrElement): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in closureWrites) found = true }
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                val kind = Builtins.classify(callee, expression.arguments.size)
                if ((kind is CalleeKind.PropertyRead && callee.correspondingPropertySymbol?.owner?.isVar == true) || (kind is CalleeKind.ArrayOp && kind.op == "get")) found = true
                else super.visitCall(expression)
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        }, null)
        return found
    }

    /**
     * True when [e] evaluates to the same value after the statements [later] ran, so it needs no spill: constants, reads of
     * `val`s and compiler temporaries (assigned once before any read), and reads of a `var` that [later] never assigns.
     * A `var` that a lambda or local function assigns ([ClosureWrites]) may also change in any call, so such a read counts as assigned
     * when [later] contains a call that is not a primitive operator (S1-07, Q41).
     */
    private fun isPure(e: IrExpression, later: List<IrStatement>): Boolean {
        if (e is IrConst) return true
        val v = (e as? IrGetValue)?.symbol?.owner ?: return false
        if (v !is IrVariable || !v.isVar || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return true
        var assigned = false
        for (s in later) s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol == v.symbol) assigned = true
                super.visitSetValue(expression)
            }
        }, null)
        if (!assigned && v.symbol in closureWrites && later.any { containsCall(it) }) assigned = true
        return !assigned
    }

    private fun containsCall(s: IrStatement): Boolean {
        var found = false
        s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) {
                val kind = Builtins.classify(expression.symbol.owner, expression.arguments.size)
                if (kind is CalleeKind.Operator || kind is CalleeKind.Primitive || kind is CalleeKind.StringPlus || kind is CalleeKind.ArrayOp ||
                    kind is CalleeKind.ArrayFactory || kind is CalleeKind.PropertyRead) super.visitCall(expression) else found = true
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {} // creating a closure runs nothing
        }, null)
        return found
    }

    /** `when` lowered to an if chain; each branch assigns [target] (null: value unused or Unit). */
    private fun whenStmt(w: IrWhen, target: IrVariable?, out: MutableList<IrStatement>) = branches(w, 0, target, out)

    /**
     * The branches of [w] from index [from] on as an if chain appended to [out]. [lowered] is the condition of branch [from] when it was already lowered (its
     * statements are in [out]): lowering rewrites the condition's nodes in place, so a second [value] of it would find nothing to hoist and lose the statements (P-232).
     */
    private fun branches(w: IrWhen, from: Int, target: IrVariable?, out: MutableList<IrStatement>, lowered: IrExpression? = null) {
        val kept = ArrayList<IrBranch>()
        var i = from
        while (i < w.branches.size) {
            val b = w.branches[i]
            if (b is IrElseBranch || isTrueConst(b.condition)) {
                kept += IrElseBranchImpl(b.startOffset, b.endOffset, trueConst(b), branchBody(b.result, target))
                break
            }
            val condPre = ArrayList<IrStatement>()
            val cond = if (i == from && lowered != null) lowered else value(b.condition, condPre)
            if (condPre.isNotEmpty() && kept.isNotEmpty()) {
                // the condition's statements must only run when the earlier conditions failed: nest in else, the statements first
                val rest = ArrayList<IrStatement>(condPre)
                branches(w, i, target, rest, cond)
                kept += IrElseBranchImpl(b.startOffset, b.endOffset, trueConst(b), IrBlockImpl(b.startOffset, b.endOffset, builtIns.unitType, null, rest))
                break
            }
            out += condPre
            kept += IrBranchImpl(b.startOffset, b.endOffset, cond, branchBody(b.result, target))
            i++
        }
        if (kept.size == 1 && kept[0] is IrElseBranch) { out += kept[0].result; return }
        if (kept.isEmpty()) return
        val origin = when (w.origin) {
            IrStatementOrigin.WHEN, GoktOrigins.SWITCH, GoktOrigins.TYPE_SWITCH -> w.origin // the strategy chosen by WhenLowering survives the rebuild
            else -> IrStatementOrigin.IF
        }
        val nw = IrWhenImpl(w.startOffset, w.endOffset, builtIns.unitType, origin)
        nw.branches += kept
        out += nw
    }

    /**
     * `try` lowered in place: the body and every `catch` store their value into [target] (null: the value is dropped), the `finally` block is
     * a plain statement block. The node stays an [IrTry]; IrToGo makes the Go closure (S4-02).
     */
    private fun tryStmt(t: IrTry, target: IrVariable?, out: MutableList<IrStatement>) {
        t.tryResult = branchBody(t.tryResult, target)
        for (c in t.catches) c.result = branchBody(c.result, target)
        t.finallyExpression = t.finallyExpression?.let { branchBody(it, null) }
        out += t
    }

    private fun branchBody(result: IrExpression, target: IrVariable?): IrExpression {
        val stmts = ArrayList<IrStatement>()
        into(result, target, stmts)
        return IrBlockImpl(result.startOffset, result.endOffset, builtIns.unitType, null, stmts)
    }

    /**
     * Evaluates [e] in a scope of its own (a branch or loop body) and stores it into [target]; `Nothing`-typed
     * expressions (`return`, `throw`, ...) store nothing, and with a null [target] the value is dropped.
     * User blocks are flattened into the scope instead of becoming a nested Go block.
     */
    private fun into(e: IrExpression, target: IrVariable?, out: MutableList<IrStatement>) {
        when {
            e is IrContainerExpression && e.statements.isNotEmpty() -> {
                if (target == null) incrementOf(e)?.let { out += it; return }
                // the statements after a `Nothing` statement of a branch body are unreachable (S4-11): dropped, as in `container`
                for (s in e.statements.dropLast(1)) { statement(s, out); if (terminates(s)) return }
                when (val last = e.statements.last()) {
                    is IrExpression -> into(last, target, out)
                    else -> statement(last, out)
                }
            }
            target == null || e.type.isNothing() || e is IrReturn || e is IrThrow || e is IrBreak || e is IrContinue -> statement(e, out)
            e is IrWhen && !isLogical(e) -> whenStmt(e, target, out)
            e is IrTry -> tryStmt(e, target, out)
            // a Unit-valued branch (`println(..)`) is a statement, then the value is `Unit`: Go has no value to store (Q258, ADR-0003)
            e.type.isUnit() && e !is IrGetObjectValue -> {
                statement(e, out)
                out += IrSetValueImpl(e.startOffset, e.endOffset, builtIns.unitType, target.symbol, unitValue(e), null)
            }
            else -> {
                val v = value(e, out)
                out += IrSetValueImpl(e.startOffset, e.endOffset, builtIns.unitType, target.symbol, v, null)
            }
        }
    }

    // ------------------------------------------------------------ values of statement-template intrinsics (P-10)

    /**
     * What a statement-template intrinsic stands for as a value: [before] is an expression that reads the value *before* the call runs (the removed
     * element, the old value of a key, whether the set holds the element) and is kept in a variable; [after] is a value that needs no variable (`true`, the
     * receiver of a `StringBuilder` append). The call itself is the statement that follows.
     */
    private class ValueForm(val before: IrExpression?, val after: IrExpression?)

    private val valueForms: Map<String, String> = linkedMapOf(
        "kotlin.collections.MutableList.add" to "true", "kotlin.collections.MutableList.addAll" to "nonEmpty", "kotlin.collections.MutableList.set" to "get", "kotlin.collections.MutableList.removeAt" to "get",
        "kotlin.collections.MutableSet.add" to "!contains", "kotlin.collections.MutableSet.remove" to "contains",
        "kotlin.collections.MutableMap.put" to "get", "kotlin.collections.MutableMap.remove" to "get",
        "kotlin.text.StringBuilder.append" to "receiver", "kotlin.text.StringBuilder.appendLine" to "receiver",
    )

    /** The key of [c] in [valueForms] when it is a statement-template call that has a value (a `Unit` one has the value `Unit`). */
    private fun formKey(c: IrCall): String? {
        val callee = c.symbol.owner
        val spec = Builtins.intrinsic(callee) ?: return null
        if (!spec.isStatement) return null
        val owner = (callee.parent as? IrClass)?.kotlinFqName?.asString() ?: return if (c.type == builtIns.unitType) "unit" else null
        val key = (owner + "." + callee.name.asString()).takeIf { it in valueForms } ?: return if (c.type == builtIns.unitType) "unit" else null
        // an rt.HashSet's Add / Remove is an expression that already returns the Boolean (HashedCollections): no value form, no `!Has` + `Add` (P-138)
        if (key.startsWith("kotlin.collections.MutableSet.") && c.arguments.firstOrNull()?.type?.let { TypeMapper.isHashed(it) } == true) return null
        return key
    }

    private fun hasValueForm(c: IrCall): Boolean = formKey(c) != null

    /**
     * The value of the statement-template call [c] (see [ValueForm]). The operands are hoisted first; one that is not a constant or a read is moved to a
     * temporary, since the value reads it as well as the call. [c] keeps its place as the statement the caller emits after what this appends to [pre].
     */
    private fun valueForm(c: IrCall, pre: MutableList<IrStatement>): ValueForm {
        val key = formKey(c)!!
        operands(c.arguments, pre)
        for (i in c.arguments.indices) {
            val a = c.arguments[i] ?: continue
            if (a is IrConst || a is IrGetValue) continue
            val t = temp(a.type, a)
            t.initializer = a
            pre += t
            c.arguments[i] = read(t, a)
        }
        fun again(i: Int): IrExpression = c.arguments[i]!!.deepCopyWithSymbols(fn)
        fun call(cls: IrClass, name: String, vararg args: Int): IrExpression {
            val f = memberOf(cls, name, args.size - 1) ?: error("no member $name in ${cls.name}")
            val g = IrCallImpl(c.startOffset, c.endOffset, if (name == "contains") builtIns.booleanType else c.type, f.symbol, 0, null, null)
            for ((k, i) in args.withIndex()) g.arguments[k] = again(i)
            return g
        }
        val cls = (c.symbol.owner.parent as? IrClass) ?: return ValueForm(null, unitValue(c))
        return when (valueForms[key]) {
            "true" -> ValueForm(null, IrConstImpl(c.startOffset, c.endOffset, builtIns.booleanType, IrConstKind.Boolean, true))
            "receiver" -> ValueForm(null, again(0))
            "get" -> ValueForm(call(cls, "get", 0, 1), null)
            "contains" -> ValueForm(call(cls, "contains", 0, 1), null)
            "!contains" -> ValueForm(not(call(cls, "contains", 0, 1)), null)
            // `addAll(elements)` changes the list when there are elements to add
            "nonEmpty" -> {
                val isEmpty = c.arguments[1]?.type?.classOrNull?.owner?.let { memberOf(it, "isEmpty", 0) } ?: error("no isEmpty for the argument of addAll")
                val g = IrCallImpl(c.startOffset, c.endOffset, builtIns.booleanType, isEmpty.symbol, 0, null, null)
                g.arguments[0] = again(1)
                ValueForm(not(g), null)
            }
            else -> ValueForm(null, unitValue(c))
        }
    }

    /** The member [name] of [cls] with [params] value parameters, declared there (a fake override too) or in a supertype. */
    private fun memberOf(cls: IrClass, name: String, params: Int): IrSimpleFunction? {
        cls.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { f -> f.name.asString() == name && f.parameters.count { it.kind == IrParameterKind.Regular } == params }?.let { return it }
        for (t in cls.superTypes) t.classOrNull?.owner?.let { memberOf(it, name, params)?.let { f -> return f } }
        return null
    }

    // ------------------------------------------------------------ builders

    private fun temp(type: IrType, origin: IrElement): IrVariable =
        buildVariable(fn, origin.startOffset, origin.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, type, isVar = true)

    private fun read(v: IrVariable, origin: IrElement): IrExpression = IrGetValueImpl(origin.startOffset, origin.endOffset, v.type, v.symbol, null)

    private fun unitValue(origin: IrElement): IrExpression = IrGetObjectValueImpl(origin.startOffset, origin.endOffset, builtIns.unitType, builtIns.unitClass)

    private fun isTrueConst(e: IrExpression): Boolean = e is IrConst && e.value == true

    private fun trueConst(b: IrBranch): IrExpression = IrConstImpl(b.startOffset, b.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
}
