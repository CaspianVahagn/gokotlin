package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * S2-01: what the IR inliner leaves ([InlinePhase]) -> plain blocks the later passes know. After the inliner a call is
 * `RETURNABLE_BLOCK { INLINED_BLOCK { <argument variables>; body; return@block value } }`, optionally inside a
 * `INLINE_ARGS_CONTAINER` block that evaluates the arguments once, in order. This pass, per function body:
 *
 * 1. **Positions.** Everything that came from the callee (or from a lambda written elsewhere) gets the offsets of the call site, so
 *    `//line` of inlined code points at the call (docs/debugging.md). Lambdas written at the call site keep their own lines.
 * 2. **Names.** Variables declared by the callee are renamed (`x` -> `x_1`) when the name is used by user code of the function or by an
 *    enclosing inlined callee, so an inlined body can never capture a user variable; lambda parameters that shadow an enclosing
 *    inlined lambda parameter (`it` in `it`) get a distinct name.
 * 3. **Argument variables.** An inlined parameter whose argument is a constant or a read of a `val` is replaced by that argument (unless a
 *    variable of that name is declared in its scope); one that is never read is dropped (its argument is kept as a statement when it
 *    has an effect). Everything else stays a local, so an argument is evaluated once and in order.
 * 4. **Blocks.** `return@block v`: a single `return` at the end is just the block's value (`{ stmts; v }`); returns in tail position of
 *    `if`/`when` become assignments of a result temporary `_t` (no jump); any other return becomes `_t = v; break` out of a
 *    wrapper `for { ...; break }` (Go has no labeled block to break out of; labels of the wrapper come from the usual loop labels).
 *    A block that declares variables and is used as a value is `var _t T; { ...; _t = v }; _t`, so its variables stay in their own braces.
 *
 * Non-local `return` from an inlined lambda needs nothing: it targets the enclosing function and is a plain Go `return`.
 */
class ReturnableBlocks : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) for (d in file.declarations) declaration(d, ctx, file)
    }

    /**
     * A function that a later pass builds around an expression (the initializer of a top-level property, S1-09, see [ExpressionToStatementLowering]):
     * its inlined blocks are converted as those of a function of the file. Without it, the `return` of an inlined body (`lazy(mode, init)` of S3-28)
     * would reach IrToGo as a return of the callee.
     */
    fun lowerBuilt(fn: IrFunction, ctx: GoktContext, file: IrFile) {
        if (fn.body != null && containsInlined(fn)) FunctionPass(fn, ctx, file).run()
    }

    private fun declaration(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration, ctx: GoktContext, file: IrFile) {
        when (d) {
            is IrSimpleFunction -> if (d.body != null && containsInlined(d)) FunctionPass(d, ctx, file).run()
            is org.jetbrains.kotlin.ir.declarations.IrConstructor -> if (d.body != null && containsInlined(d)) FunctionPass(d, ctx, file).run()
            is IrProperty -> { d.getter?.let { declaration(it, ctx, file) }; d.setter?.let { declaration(it, ctx, file) } }
            is org.jetbrains.kotlin.ir.declarations.IrClass -> d.declarations.forEach { declaration(it, ctx, file) }
            // the body of an enum entry is a class of its own (P-09, Q13)
            is org.jetbrains.kotlin.ir.declarations.IrEnumEntry -> d.correspondingClass?.let { declaration(it, ctx, file) }
            else -> {}
        }
    }

    private fun containsInlined(f: IrFunction): Boolean {
        var found = false
        f.body?.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression is IrReturnableBlock || expression is IrInlinedFunctionBlock) found = true else super.visitContainerExpression(expression)
            }
        }, null)
        return found
    }
}

private val TEMP = Name.identifier("_t")

private class FunctionPass(private val fn: IrFunction, ctx: GoktContext, private val file: IrFile) {
    private val b = ctx.irBuiltIns
    private val calleeVars = ArrayList<Pair<IrVariable, IntArray>>()
    private val userNames = HashSet<String>()
    private val stmtBlocks = java.util.IdentityHashMap<IrElement, Boolean>()
    private val functions = ArrayList<IrFunction>().apply { add(fn) }
    private val aliasName = java.util.IdentityHashMap<IrVariable, String>() // user temporary -> user name of the parameter that aliased it
    private val preferred = LinkedHashMap<IrVariable, String>() // callee variable -> the user name of the lambda parameter that was its alias

    fun run() {
        fn.body!!.transformChildrenVoid(StripCasts())
        prepare()
        mark(fn.body, true)
        Transformer().let { fn.body!!.transformChildrenVoid(it) }
    }

    // ------------------------------------------------------------ 1 + 2: positions and names

    private fun prepare() {
        fn.parameters.forEach { userNames += it.name.asString() }
        val lambdaParamStack = ArrayList<Set<String>>()
        // `site` null: user code; otherwise the call-site range everything below is mapped to; `range`: the outermost call site
        fun walk(e: IrElement, site: IntArray?, range: IntArray?, near: IntArray? = null) {
            if (site != null) { e.startOffset = site[0]; e.endOffset = site[1] }
            else if (e.startOffset < 0 && near != null) { e.startOffset = near[0]; e.endOffset = near[1] } // compiler-made nodes (argument variables)
            val here = if (e.startOffset >= 0) intArrayOf(e.startOffset, e.endOffset) else near
            var childSite = site
            var childRange = range
            var pushed = false
            when (e) {
                is IrReturnableBlock -> if (site == null) { childSite = intArrayOf(e.startOffset, e.endOffset); childRange = childSite }
                is IrInlinedFunctionBlock -> {
                    val isLambda = e.inlinedFunctionSymbol == null
                    val atCallSite = isLambda && e.inlinedFunctionFileEntry === file.fileEntry && range != null &&
                        e.inlinedFunctionStartOffset >= range[0] && e.inlinedFunctionEndOffset <= range[1]
                    if (atCallSite) {
                        childSite = null
                        val names = e.statements.filterIsInstance<IrVariable>().filter { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER }
                        val ancestors = lambdaParamStack.flatten()
                        for (v in names) {
                            val n = v.name.asString()
                            if (n in ancestors) v.name = Name.identifier(fresh(n))
                        }
                        lambdaParamStack += names.map { it.name.asString() }.toSet()
                        pushed = true
                    }
                }
                is IrVariable -> if (site != null) calleeVars += e to site else userNames += e.name.asString()
                is IrValueParameter -> userNames += e.name.asString()
                is IrSimpleFunction -> if (e !== fn) { if (site == null) userNames += e.name.asString(); functions += e }
                else -> {}
            }
            if (e is IrInlinedFunctionBlock && childSite == null && site != null) { /* lambda written at the call site: user code again */ }
            e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = walk(element, childSite, childRange, here)
            }, null)
            if (pushed) lambdaParamStack.removeAt(lambdaParamStack.size - 1)
        }
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = walk(element, null, null)
        }, null)
        // within one inlined call (outermost call site) names stay distinct, so a callee nested in a callee cannot capture; sibling calls reuse names
        val seen = java.util.IdentityHashMap<IntArray, HashSet<String>>()
        for ((v, site) in calleeVars) {
            val n = v.name.asString()
            if (n.startsWith("<") || n.startsWith("_t")) continue
            val names = seen.getOrPut(site) { HashSet() }
            if (n in userNames || n in names) v.name = Name.identifier(fresh(n))
            names += v.name.asString()
        }
    }

    private val hoisted = HashSet<String>() // names of the variables that hoisted blocks left in the enclosing scope (P-130)

    private fun claim(v: IrVariable) {
        val n = v.name.asString()
        if (n.startsWith("<") || n.startsWith("_t")) return
        if (n in hoisted || n in userNames) v.name = Name.identifier(fresh(n))
        hoisted += v.name.asString()
    }

    private val allNames = HashSet<String>()
    private fun fresh(base: String): String {
        if (allNames.isEmpty()) {
            fn.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { allNames += declaration.name.asString(); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { allNames += declaration.name.asString(); super.visitValueParameter(declaration) }
            }, null)
            allNames += userNames
        }
        var n = 1
        while ("${base}_$n" in allNames) n++
        return "${base}_$n".also { allNames += it }
    }

    // ------------------------------------------------------------ generic substitution leftovers

    private fun isErased(t: IrType): Boolean = t.fq() == "kotlin.Any"

    /**
     * The inliner substitutes a callee's type parameter by its upper bound (`T` -> `Any?`) and wraps the uses in `IMPLICIT_CAST`s.
     * Go code needs the real type, so: argument variables take the type of their argument, and a cast that only restores that type
     * (up to `Any?`, to the same class, to a supertype, or onto a block whose value it types) disappears. Any other cast (a smart cast, S3-08) stays and
     * is reported by IrToGo.
     */
    private inner class StripCasts : IrElementTransformerVoid() {
        private val retyped = java.util.IdentityHashMap<IrVariable, Boolean>()

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            val init = declaration.initializer
            if (init != null && isErased(declaration.type) && !declaration.isVar && !isErased(init.type) &&
                (inlinedParam(declaration) || declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)) {
                declaration.type = init.type
                retyped[declaration] = true
            }
            return declaration
        }

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            val o = expression.symbol.owner
            if (o is IrVariable && retyped.containsKey(o)) expression.type = o.type
            return expression
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.operator != IrTypeOperator.IMPLICIT_CAST) return expression
            val arg = expression.argument
            val target = expression.type
            // `String?` to `String` is a smart cast, not a restored type: it reads the box (S3-09)
            val unboxes = arg.type.isMarkedNullable() && !target.isMarkedNullable()
            return when {
                arg is IrContainerExpression || arg is IrWhen -> { retypeBlock(arg, target); arg }
                isErased(target) -> arg
                !unboxes && arg.type.fq() != null && arg.type.fq() == target.fq() -> arg
                // an upcast (`MutableList<Int>` to `List<Int>`) changes nothing at run time
                !unboxes && target.classOrNull?.let { c -> arg.type.isSubtypeOfClass(c) } == true && arg.type.fq() != null -> arg
                else -> expression
            }
        }

        private fun retypeBlock(e: IrExpression, t: IrType) {
            when (e) {
                is IrContainerExpression -> { e.type = t; (e.statements.lastOrNull() as? IrExpression)?.let { retypeBlock(it, t) } }
                is IrWhen -> { e.type = t; e.branches.forEach { retypeBlock(it.result, t) } }
                else -> {}
            }
        }
    }

    private fun IrType.fq(): String? = (this as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.classFqName?.asString()

    // ------------------------------------------------------------ statement positions

    private fun isUnitish(t: IrType) = TypeMapper.isUnit(t) || t.isNothing()

    private fun mark(e: IrElement?, stmt: Boolean) {
        when (e) {
            null -> {}
            is IrBlockBody -> e.statements.forEach { mark(it, true) }
            is IrContainerExpression -> {
                if (e is IrReturnableBlock && stmt) stmtBlocks[e] = true
                val n = e.statements.size
                e.statements.forEachIndexed { i, s -> mark(s, i < n - 1 || stmt || isUnitish(e.type)) }
            }
            is IrWhen -> e.branches.forEach { mark(it.condition, false); mark(it.result, stmt || isUnitish(e.type)) }
            // the value of a `try` body or catch is the value of the try: a discarded try discards it too (S4-11, `use` as a statement)
            is IrTry -> { mark(e.tryResult, stmt || isUnitish(e.type)); e.catches.forEach { mark(it.result, stmt || isUnitish(e.type)) }; mark(e.finallyExpression, true) }
            is IrLoop -> { mark(e.condition, false); mark(e.body, true) }
            is IrTypeOperatorCall -> mark(e.argument, e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT)
            else -> e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = mark(element, false)
            }, null)
        }
    }

    // ------------------------------------------------------------ 3 + 4: the rewrite

    private inner class Transformer : IrElementTransformerVoid() {
        override fun visitFunction(declaration: IrFunction): IrStatement {
            functions += declaration
            val r = super.visitFunction(declaration)
            functions.removeAt(functions.size - 1)
            return r
        }

        override fun visitBlock(expression: IrBlock): IrExpression {
            expression.transformChildrenVoid(this)
            return when {
                expression is IrReturnableBlock -> convert(expression)
                expression is IrInlinedFunctionBlock -> expression // flattened by its returnable block
                expression.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER -> {
                    collapse(expression.statements) { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
                    expression
                }
                else -> expression
            }
        }
    }

    private fun temp(type: IrType, at: IrElement): IrVariable =
        buildVariable(functions.last(), at.startOffset, at.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, type, isVar = true)

    /** The bounds of the range call [call] that are not pure become temporaries (appended to [out], in evaluation order); a nested range call (`step`, `reversed`) is walked into. */
    private fun spillRange(call: IrCall, out: MutableList<IrStatement>) {
        for (k in call.arguments.indices) {
            val a = call.arguments[k] ?: continue
            if (a is IrCall && isRangeType(a.type)) spillRange(a, out)
            else if (!isPure(a)) {
                val t = buildVariable(functions.last(), a.startOffset, a.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, a.type, isVar = false)
                t.initializer = a
                out += t
                call.arguments[k] = IrGetValueImpl(a.startOffset, a.endOffset, a.type, t.symbol, null)
            }
        }
    }

    private fun isRangeType(t: IrType) = t.classFqName?.asString() in RANGE_TYPES

    private val RANGE_TYPES = setOf("IntRange", "IntProgression", "LongRange", "LongProgression", "CharRange", "CharProgression").map { "kotlin.ranges.$it" }.toSet()

    private fun isPure(e: IrExpression) = e is IrConst || e is IrGetValue || e is IrGetObjectValue

    private fun inlinedParam(v: IrVariable) =
        v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER

    /** Replaces argument variables of [stmts] by their trivial argument, drops unread ones; see the class comment, point 3. */
    private fun collapse(stmts: MutableList<IrStatement>, eligible: (IrVariable) -> Boolean = { inlinedParam(it) }) {
        var i = 0
        while (i < stmts.size) {
            val v = stmts[i] as? IrVariable
            val init = v?.initializer
            if (v == null || init == null || v.isVar || !(inlinedParam(v) || eligible(v))) { i++; continue }
            // P-130: an argument that is an inlined block whose value is a read of a `val` it declares (`xs.filter { }.map { }`: the receiver of `map`) is that block's statements
            // in place, and the `val` is the argument: no temporary for a value that already has a name
            val spliced = hoistedValue(init)
            if (spliced != null) {
                val (hoist, value) = spliced
                stmts.removeAt(i)
                stmts.addAll(i, hoist)
                i += hoist.size
                val read = IrGetValueImpl(init.startOffset, init.endOffset, value.type, value.symbol, null)
                for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, read), null) as IrStatement
                continue
            }
            val rest = stmts.subList(i + 1, stmts.size)
            val reads = countReads(rest, v.symbol)
            val trivial = init is IrConst || init is IrGetObjectValue ||
                (init is IrGetValue && init.symbol.owner.let { o -> (o is IrValueParameter || (o is IrVariable && !o.isVar)) && !declares(rest, (o as org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName).name.asString()) })
            when {
                trivial -> {
                    val o = (init as? IrGetValue)?.symbol?.owner
                    if (o is IrVariable) {
                        val alias = if (inlinedParam(v) && !v.name.asString().startsWith("<")) v.name.asString() else aliasName[v]
                        if (alias != null) { if (o.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && calleeVars.any { it.first === o }) preferred[o] = alias else aliasName[o] = alias }
                    }
                    stmts.removeAt(i)
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                // P-98: a lambda that the callee passes on once as a value (`noinline h` of `fun ServeMux.get(p, noinline h) = handleFunc("GET $p", h)`) is the func literal at that use
                init is IrFunctionExpression && reads == 1 && passedOnce(rest, v.symbol) -> {
                    stmts.removeAt(i)
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                // P-123: a range / progression expression (`(1..5)` of `(1..5).map { }`) read once or twice by the callee (its `for` and the size hint of its result) is that
                // expression there: a range is never a value. A bound that is not pure is evaluated once, in place, into a temporary (so no read repeats an effect).
                init is IrCall && isRangeType(init.type) && reads in 1..2 -> {
                    stmts.removeAt(i)
                    val spilled = ArrayList<IrStatement>()
                    spillRange(init, spilled)
                    stmts.addAll(i, spilled)
                    i += spilled.size
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                reads == 0 -> {
                    if (isPure(init)) stmts.removeAt(i) else stmts[i] = init
                    i++
                }
                else -> i++
            }
        }
    }

    /**
     * The statements and the value of [e] when it is a block (origin `null`, or the argument container of the inliner) that ends in a read of a `val` that it declares
     * (an inlined `xs.filter { }`, nested containers included), else null (P-130). The statements are the block's up to the value.
     */
    private fun hoistedValue(e: IrExpression): Pair<List<IrStatement>, IrGetValue>? {
        fun flat(x: IrExpression): Pair<List<IrStatement>, IrExpression>? {
            if (x !is IrBlock || (x.origin != null && x.origin != IrStatementOrigin.INLINE_ARGS_CONTAINER) || x.statements.isEmpty()) return null
            val last = x.statements.last() as? IrExpression ?: return null
            val inner = flat(last)
            return if (inner == null) x.statements.dropLast(1) to last else x.statements.dropLast(1) + inner.first to inner.second
        }
        val (stmts, v) = flat(e) ?: return null
        val read = v as? IrGetValue ?: return null
        val local = read.symbol.owner as? IrVariable ?: return null
        return if (!local.isVar && stmts.any { it === local }) stmts to read else null
    }

    private class Replace(val symbol: IrValueSymbol, val by: IrExpression) : IrElementTransformerVoid() {
        override fun visitGetValue(expression: IrGetValue): IrExpression {
            if (expression.symbol != symbol) return expression
            val s = expression.startOffset; val e = expression.endOffset
            return when (by) {
                is IrFunctionExpression -> by
                is IrCall -> by.deepCopyWithSymbols()
                is IrConst -> IrConstImpl(s, e, by.type, by.kind, by.value)
                is IrGetValue -> IrGetValueImpl(s, e, by.type, by.symbol, null)
                else -> IrGetObjectValueImpl(s, e, by.type, (by as IrGetObjectValue).symbol)
            }
        }
    }

    /** The only read of [s] is an argument of a call of an external Go function or of the P-100 bridge `callSuspending` (`func(ctx context.Context) T {...}(gctx)`) (the lambda is handed to Go, not called: `func() {...}()` would be worse Go than the call of a local; Kotlin callees keep their golden output). */
    private fun passedOnce(stmts: List<IrStatement>, s: IrValueSymbol): Boolean {
        var args = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: org.jetbrains.kotlin.ir.expressions.IrCall) {
                if (expression.symbol.owner.let { (it.isExternal && it.name.asString() != "invoke") || it.name.asString() == "callSuspending" && it.parent.let { p -> p is IrFile && p.packageFqName.asString() == "gokotlin.internal" } }) args += expression.arguments.count { it is IrGetValue && it.symbol == s }
                super.visitCall(expression)
            }
        }, null)
        return args == 1
    }

    private fun countReads(stmts: List<IrStatement>, s: IrValueSymbol): Int {
        var n = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) n++ }
        }, null)
        return n
    }

    private fun declares(stmts: List<IrStatement>, name: String): Boolean {
        var found = false
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString() == name) found = true; super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.name.asString() == name) found = true }
        }, null)
        return found
    }

    /**
     * `repeat(n) { i -> }`: the loop variable is the callee's `index`, the lambda parameter `i` was collapsed into it. The user's name
     * is better Go (`for i := 0; i < n; i++`) and is taken when nothing else of that name is read or declared in the inlined body.
     */
    private fun adoptUserNames(body: List<IrStatement>) {
        if (preferred.isEmpty()) return
        val declared = HashSet<IrVariable>()
        val names = HashMap<String, Int>() // declared names in the body
        val reads = HashSet<String>() // names of everything read in the body
        for (st in body) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { declared += declaration; names.merge(declaration.name.asString(), 1, Int::plus); super.visitVariable(declaration) }
            override fun visitGetValue(expression: IrGetValue) {
                val o = expression.symbol.owner
                reads += o.name.asString()
            }
        }, null)
        val it = preferred.entries.iterator()
        while (it.hasNext()) {
            val (o, p) = it.next()
            if (o !in declared) continue
            it.remove()
            val old = o.name.asString()
            val clash = (names[p] ?: 0) > 0 || (p in reads && p != old)
            if (!clash && !Regex("_t\\d*").matches(p)) { o.name = Name.identifier(p); names.merge(old, -1, Int::plus) }
        }
    }

    private fun convert(rb: IrReturnableBlock): IrExpression {
        val s = rb.startOffset; val e = rb.endOffset
        val stmtPos = stmtBlocks.containsKey(rb)
        val body = ArrayList<IrStatement>()
        for (st in rb.statements) if (st is IrInlinedFunctionBlock) body += st.statements else body += st
        collapse(body)

        val returns = ArrayList<IrReturn>()
        for (st in body) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == rb.symbol) returns += expression; super.visitReturn(expression) }
        }, null)
        val wantValue = !stmtPos && !isUnitish(rb.type)
        val hasDecls = body.any { it is IrVariable }
        val plainType = if (wantValue) rb.type else b.unitType

        fun effect(out: MutableList<IrStatement>, v: IrExpression) {
            if (!isPure(v)) out += v
        }
        adoptUserNames(body)
        if (returns.isEmpty()) return IrBlockImpl(s, e, if (isUnitish(rb.type) || stmtPos) b.unitType else rb.type, null, body)
        val only = returns.singleOrNull()
        if (only != null && body.last() === only && !(wantValue && hasDecls)) {
            body.removeAt(body.size - 1)
            if (wantValue) body += only.value else effect(body, only.value)
            return IrBlockImpl(s, e, plainType, null, body)
        }

        // P-130: a value-wanted block that ends in `return v` and has no other exit hoists its declarations into the enclosing statement list (the lowering to statements puts
        // them before the statement that uses the value): `xs.map { }` is `result := ...; for ... { }` and the value is `result`, not `var _t T; { ...; _t = result }; _t`.
        // A name that a user variable or an earlier hoisted block has is renamed, so the declarations of siblings do not meet.
        if (only != null && body.last() === only && wantValue && hasDecls) {
            body.removeAt(body.size - 1)
            for (st in body) if (st is IrVariable) claim(st)
            body += only.value
            return IrBlockImpl(s, e, plainType, null, body)
        }

        val tmp = if (wantValue) temp(rb.type, rb) else null
        fun assign(v: IrExpression, out: MutableList<IrStatement>) {
            if (tmp != null) out += IrSetValueImpl(v.startOffset, v.endOffset, b.unitType, tmp.symbol, v, null) else effect(out, v)
        }
        // tail position: the last statement, or the last of the branches of a trailing `if` / `when`
        fun tail(list: MutableList<IrStatement>) {
            val last = list.lastOrNull() ?: return
            when {
                last is IrReturn && last.returnTargetSymbol == rb.symbol -> { list.removeAt(list.size - 1); assign(last.value, list) }
                last is IrWhen -> for (br in last.branches) {
                    val r = br.result
                    if (r is IrReturn && r.returnTargetSymbol == rb.symbol) {
                        val o = ArrayList<IrStatement>()
                        assign(r.value, o)
                        br.result = IrBlockImpl(r.startOffset, r.endOffset, b.unitType, null, o)
                    } else if (r is IrContainerExpression) tail(r.statements)
                }
                last is IrContainerExpression -> tail(last.statements)
            }
        }
        body.let { tail(it) }
        var needsJump = false
        val loop = IrWhileLoopImpl(s, e, b.unitType, null)
        val jump = object : IrElementTransformerVoid() {
            override fun visitReturn(expression: IrReturn): IrExpression {
                expression.transformChildrenVoid(this)
                if (expression.returnTargetSymbol != rb.symbol) return expression
                needsJump = true
                val out = ArrayList<IrStatement>()
                assign(expression.value, out)
                out += IrBreakImpl(expression.startOffset, expression.endOffset, b.nothingType, loop)
                return IrBlockImpl(expression.startOffset, expression.endOffset, b.nothingType, null, out)
            }
        }
        for (i in body.indices) body[i] = body[i].transform(jump, null) as IrStatement

        val out = ArrayList<IrStatement>()
        if (tmp != null) out += tmp
        if (needsJump) {
            if (body.lastOrNull()?.let { it is IrExpression && cannotComplete(it) } != true) body += IrBreakImpl(s, e, b.nothingType, loop)
            loop.condition = IrConstImpl(s, e, b.booleanType, IrConstKind.Boolean, true)
            loop.body = IrBlockImpl(s, e, b.unitType, null, body)
            out += loop
        } else if (wantValue && hasDecls) {
            out += IrBlockImpl(s, e, b.unitType, null, body)
        } else out += body
        if (tmp != null) out += IrGetValueImpl(s, e, tmp.type, tmp.symbol, null)
        return IrBlockImpl(s, e, plainType, null, out)
    }
}
