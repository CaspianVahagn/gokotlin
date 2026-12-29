package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-473: a compiler temporary that is read once is not written when its value is the same where it is read: `{ val tmp0 = q.tx; val tmp1 = q.ctx; tmp0.query(tmp1, sql) }`
 * (what the inliner leaves of `tx.first(ctx, sql)`) is `q.tx.query(q.ctx, sql)`, and `a && { val tmp0 = b[j]; isHex(tmp0) }` is `a && isHex(b[j])`: one Go condition
 * instead of a result variable that an `if` assigns.
 *
 * The rule is about the IR, whose order of evaluation is strict (operands left to right, statements in order), before any pass that makes temporaries for Go's sake:
 * the result is the IR the program would have if the expression had been written at the read, and [IntrinsicLowering], [GoPointerReceiverLowering] and
 * [ExpressionToStatementLowering] treat it as such (they still hold an operand that Go would evaluate too late or twice).
 *
 * The initializer `e` of the temporary, a plain expression ([Effects.STATEMENT] is none), moves to the one read when
 *  - the read runs at most once per evaluation of `e`: not in a loop, a lambda or a local function that the temporary is outside of;
 *  - nothing that is evaluated between the temporary and the read can change the value of `e`, or can be told from `e`: nothing at all is asked of an `e` that is stable
 *    (constants, `val`s, parameters, `val` fields of them); an `e` that reads a `var` crosses no assignment of it; one that reads what a call may change or may fail
 *    crosses nothing that runs code or may fail; one that runs code crosses only what is stable;
 *  - `e` is evaluated when it was before: an `e` that runs code or may fail does not move into a branch, the right side of `&&` / `||`, or a `try`;
 *  - the operands to the right of the read, which Go does not order with it, read nothing that `e` may change and run nothing that may change `e`;
 *  - no declaration between takes the name of a local that `e` reads (the parameters and locals of a lambda are not between: the read is outside it).
 *
 * A temporary that is never read keeps its initializer (`f(xs[9])` of an inline `f` that ignores its argument still fails). Only the temporaries of the compiler are touched
 * (`IR_TEMPORARY_VARIABLE`, Go's `_t<n>`): a parameter of a lambda, `it` and every local of the program stay variables that a debugger shows.
 *
 * P-645 (GG-007): the temporaries of `g[0, 1] += x` and `a[0]++` that hold a constant are written out at every read, however many there are.
 */
class SingleUseTemporaries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val answers = CalleeAnswers()
        for (file in module.files) for (d in file.declarations) declaration(d, answers)
    }

    private fun declaration(d: IrDeclaration, answers: CalleeAnswers) {
        when (d) {
            // the generated `equals` / `hashCode` / `toString` / `copy` have a form of their own
            is IrFunction -> if (d.body != null && !isGenerated(d)) Pass(d, answers).run()
            is IrProperty -> { for (a in listOfNotNull(d.getter, d.setter)) declaration(a, answers) }
            is org.jetbrains.kotlin.ir.declarations.IrClass -> d.declarations.forEach { declaration(it, answers) }
            is org.jetbrains.kotlin.ir.declarations.IrEnumEntry -> d.correspondingClass?.let { declaration(it, answers) }
            else -> {}
        }
    }

    private class Pass(private val fn: IrFunction, private val answers: CalleeAnswers) {
        private val effects by lazy { Effects(fn, answers) }

        /**
         * How often the function reads each value. A temporary may be read outside the statements after it: the condition of a `do { } while` sees the variables of the body. Moving an
         * initializer moves the reads in it and makes none, so the numbers stay right. Lookups only.
         */
        private val allReads by lazy {
            HashMap<IrValueSymbol, Int>().also { n ->
                fn.accept(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                    override fun visitGetValue(expression: IrGetValue) { n[expression.symbol] = (n[expression.symbol] ?: 0) + 1 }
                }, null)
            }
        }

        fun run() {
            var any = false
            fn.body!!.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!any) element.acceptChildren(this, null) }
                override fun visitVariable(declaration: IrVariable) { if (candidate(declaration) || isIndex(declaration)) any = true else super.visitVariable(declaration) }
            }, null)
            if (!any) return
            (fn.body as? IrBlockBody)?.let { body ->
                body.transformChildrenVoid(blocks)
                constants(body.statements)
                inline(body.statements)
            } ?: fn.body!!.transformChildrenVoid(blocks)
        }

        private val blocks = object : IrElementTransformerVoid() {
            override fun visitBlockBody(body: IrBlockBody): IrBody {
                body.transformChildrenVoid(this)
                constants(body.statements)
                inline(body.statements)
                return body
            }

            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                expression.transformChildrenVoid(this)
                constants(expression.statements)
                if (expression.origin !in PLAIN) return expression // the temporary of an elvis, a `when` subject, a loop or `i++` is part of a shape that later passes read
                if (!inline(expression.statements) || expression !is IrBlock) return expression
                // what is left is the one expression: it is an operand where it stands
                val only = expression.statements.singleOrNull() as? IrExpression ?: return expression
                return if (only.type == expression.type) only else expression
            }
        }

        private fun candidate(v: IrVariable): Boolean =
            v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !v.isVar && !v.isLateinit && v.initializer != null && !v.name.isSpecial && v.isMultiResult != true

        /** fir2ir's `<index_0>` of `g[0, 1] += x` and `a[0]++`: a special name, so not a [candidate]. */
        private fun isIndex(v: IrVariable): Boolean =
            v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !v.isVar && !v.isLateinit && v.name.isSpecial && v.name.asString().startsWith("<index")

        /** Writes the constant indices of [stmts] at their reads: a constant is the same however often and whenever it is evaluated. */
        private fun constants(stmts: MutableList<IrStatement>) {
            var i = 0
            while (i < stmts.size) {
                val v = stmts[i] as? IrVariable
                val e = v?.takeIf(::isIndex)?.initializer
                if (v == null || e == null || !isConstant(e) || !sameGoType(e.type, v.type)) { i++; continue }
                val replace = object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == v.symbol) e.deepCopyWithSymbols() else expression
                }
                stmts.removeAt(i)
                for (j in i until stmts.size) stmts[j] = stmts[j].transform(replace, null) as IrStatement
            }
        }

        /** A non-negative number, a text, ... or a `const val` of one: a negative index stays in its temporary (`xs[-1]` does not compile in Go). */
        private fun isConstant(e: IrExpression): Boolean = e is IrConst && e.value.let { it != null && !(it is Number && it.toDouble() < 0) } ||
            e is IrCall && e.arguments.all { it == null } && (Builtins.classify(e.symbol.owner, e.arguments.size) as? CalleeKind.PropertyRead)?.property
                ?.takeIf { it.isConst }?.backingField?.initializer?.expression?.let { it is IrConst && isConstant(it) } == true

        /** Moves the initializers of the temporaries of [stmts] that may move, the last one first (`tmp1` into `f(tmp0, tmp1)`, then `tmp0`); true when one did. */
        private fun inline(stmts: MutableList<IrStatement>): Boolean {
            var changed = false
            for (i in stmts.indices.reversed()) {
                val v = stmts[i] as? IrVariable ?: continue
                if (!candidate(v)) continue
                val e = v.initializer!!
                if (!sameGoType(e.type, v.type) || e.type.isNothing() || e.type.isUnit()) continue
                if (isNull(e)) continue // `null` has a Go type from its variable only: `nil == nil` is no Go
                val rest = stmts.subList(i + 1, stmts.size)
                if (allReads[v.symbol] != 1 || reads(rest, v.symbol) != 1) continue
                val move = Move(v.symbol, e)
                if (!move.possible || !move.into(rest)) continue
                val replace = object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == v.symbol) e else expression
                }
                stmts.removeAt(i)
                for (j in i until stmts.size) stmts[j] = stmts[j].transform(replace, null) as IrStatement
                changed = true
            }
            return changed
        }

        /** Whether [e], the initializer of [tmp], may be evaluated at the one read of [tmp] instead (see the class comment). */
        private inner class Move(private val tmp: IrValueSymbol, private val e: IrExpression) {
            private val bits = effects.of(e)
            private val runs = bits and Effects.RUNS != 0
            private val fails = runs || bits and Effects.FAILS != 0
            private val shared = bits and Effects.SHARED != 0
            private val reads by lazy { effects.readsBeforeCall(e) }
            private val variables = HashSet<IrValueSymbol>() // the locals [e] reads; lookups only
            private val names = HashSet<String>() // and their names; lookups only

            init {
                e.accept(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                    override fun visitGetValue(expression: IrGetValue) {
                        variables += expression.symbol
                        goNames(expression.symbol)
                    }
                }, null)
            }

            val possible: Boolean = bits and (Effects.STATEMENT or Effects.CLOSURE or Effects.WRITES) == 0

            /** The Go names that a read of [s] may get: its own, and for a compiler temporary that copies another local (`_t<n>`, which nothing hides) that local's. */
            private fun goNames(s: IrValueSymbol) {
                var o: Any? = s.owner
                val seen = HashSet<Any>()
                while (o is IrVariable && o.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && seen.add(o)) o = (o.initializer as? IrGetValue)?.symbol?.owner ?: return
                (o as? org.jetbrains.kotlin.ir.declarations.IrValueDeclaration)?.let { if (!it.name.isSpecial) names += it.name.asString() }
            }

            /** [e] may be evaluated after [s] instead of before it. */
            private fun crosses(s: IrStatement?): Boolean {
                if (s == null) return true
                val b = effects.of(s)
                return when {
                    runs -> b and (Effects.RUNS or Effects.FAILS or Effects.SHARED or Effects.WRITES) == 0
                    fails || shared -> b and (Effects.RUNS or Effects.FAILS or Effects.WRITES) == 0
                    else -> !assigns(s)
                }
            }

            /** Go may evaluate the operand [o] to the right of the read before [e] or after it. */
            private fun beside(o: IrStatement?): Boolean {
                if (o == null) return true
                val b = effects.of(o)
                return when {
                    runs -> b and (Effects.SHARED or Effects.FAILS or Effects.STATEMENT) == 0
                    // what [e] reads inside a call of its own is read before the calls of [o], which Go runs after that call
                    fails || shared -> b and Effects.STATEMENT == 0 && !Effects.overtaken(reads, effects.calls(o)) && (b and Effects.RUNS == 0 || !assigns(o))
                    else -> !assigns(o)
                }
            }

            private fun assigns(s: IrStatement): Boolean {
                if (bits and Effects.VARIABLE == 0) return false
                var found = false
                s.accept(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                    override fun visitSetValue(expression: IrSetValue) { if (expression.symbol in variables) found = true else super.visitSetValue(expression) }
                }, null)
                return found
            }

            fun into(rest: List<IrStatement>): Boolean = !hides(rest) && statements(rest)

            private fun statements(list: List<IrStatement>): Boolean {
                val k = list.indexOfFirst(::holds)
                return k >= 0 && list.subList(0, k).all(::crosses) && place(list[k])
            }

            /** True when everything that [s] evaluates before the read of [tmp] in it may be crossed, and the read runs as often as [e] did. */
            private fun place(s: IrStatement): Boolean = when (s) {
                is IrGetValue -> true
                is IrVariable -> place(s.initializer!!)
                is IrSetValue -> place(s.value)
                is IrSetField -> if (s.receiver?.let(::holds) == true) place(s.receiver!!) && beside(s.value) else crosses(s.receiver) && place(s.value)
                is IrReturn -> place(s.value)
                is IrThrow -> place(s.value)
                // a type test that the static types decide is a constant beside the statement `effect()`; with the value in it, it is `rt.Const(effect(), false)`
                is IrTypeOperatorCall -> (e is IrGetValue || (s.operator != IrTypeOperator.INSTANCEOF && s.operator != IrTypeOperator.NOT_INSTANCEOF)) && place(s.argument)
                is IrGetField -> place(s.receiver!!)
                is IrDelegatingConstructorCall, is IrEnumConstructorCall -> false
                is IrFunctionAccessExpression -> !(s is IrCall && (Effects.isPtr(s) || isCallOfTemporary(s) || isMemberOfNewEntry(s))) && operands(s.arguments)
                is IrStringConcatenation -> operands(s.arguments)
                is IrVararg -> operands(s.elements.map { if (it is IrSpreadElement) it.expression else it as IrExpression })
                is IrWhen -> branches(s)
                // the variables of a block are in scope for the rest of it only; what follows the block is not evaluated with it
                is IrContainerExpression -> statements(s.statements)
                // a failure of [e] would reach the `catch`, and `finally` would run after it
                is IrTry -> !fails && place(listOf(s.tryResult, s.finallyExpression).firstOrNull { it != null && holds(it) } ?: return false) &&
                    (holds(s.tryResult) || bits and (Effects.SHARED or Effects.VARIABLE) == 0)
                else -> false // a loop, a lambda, a local function or class, anything unknown
            }

            /** `tmp(x)`: the function value that is called stays a variable, `make()(x)` is no better Go. */
            private fun isCallOfTemporary(c: IrCall): Boolean = c.symbol.owner.name.asString() == "invoke" && (c.arguments.firstOrNull() as? IrGetValue)?.symbol == tmp

            /** `rt.Entry[K, V]{Key: key, Value: value}.Value`: a member of an entry that is made for it reads better with the variable. */
            private fun isMemberOfNewEntry(c: IrCall): Boolean = TypeMapper.isEntry(e.type) && e !is IrGetValue && (c.arguments.firstOrNull() as? IrGetValue)?.symbol == tmp

            private fun operands(args: List<IrExpression?>): Boolean {
                val k = args.indexOfFirst { it != null && holds(it) }
                return args.subList(0, k).all(::crosses) && place(args[k]!!) && args.subList(k + 1, args.size).all(::beside)
            }

            private fun branches(w: IrWhen): Boolean {
                val first = w.branches.first()
                if (holds(first.condition)) return place(first.condition)
                if (fails) return false // it would not be evaluated on every path
                for (b in w.branches) {
                    if (holds(b.condition)) return place(b.condition)
                    if (!crosses(b.condition)) return false
                    if (holds(b.result)) return place(b.result)
                }
                return false
            }

            private fun holds(s: IrElement): Boolean = reads(listOf(s), tmp) > 0

            /** True when a declaration in [list] has the name of a local that [e] reads: Go would read that one where [e] is put. */
            private fun hides(list: List<IrStatement>): Boolean {
                if (names.isEmpty()) return false
                var found = false
                for (st in list) st.accept(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                    override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString() in names) found = true; super.visitVariable(declaration) }
                    // the names inside a function or lambda end with it, and the read is never inside one ([place]): `slices.SortStableFunc(a, func(a, b string) int {...})`
                    override fun visitFunctionExpression(expression: IrFunctionExpression) {}
                    override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (declaration.name.asString() in names) found = true }
                }, null)
                return found
            }
        }

        /** A value of [from] is a value of [to] in Go as it is: the same type, or a `List` read as a `Collection` (the same slice; not a list of entries, P-767, a set there). */
        private fun sameGoType(from: IrType, to: IrType): Boolean {
            if (from == to) return true
            if (from.isMarkedNullable() != to.isMarkedNullable() || TypeMapper.isTypeParam(from) || TypeMapper.isTypeParam(to)) return false
            if (from.fq() in LISTS && to.fq() in LISTS) return (from as IrSimpleType).arguments == (to as IrSimpleType).arguments &&
                (!TypeMapper.isEntrySetType(TypeMapper.map(to.makeNotNull())) || TypeMapper.isEntrySetType(TypeMapper.map(from.makeNotNull())))
            return TypeMapper.map(from)?.let { it == TypeMapper.map(to) } == true
        }

        private fun isNull(e: IrExpression): Boolean = if (e is IrTypeOperatorCall) isNull(e.argument) else e is IrConst && e.value == null

        private fun reads(list: List<IrElement>, s: IrValueSymbol): Int {
            var n = 0
            for (st in list) st.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) n++ }
            }, null)
            return n
        }
    }

    internal companion object {
        private val GENERATED = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER)
        private val LISTS = setOf("kotlin.collections.List", "kotlin.collections.Collection", "kotlin.collections.EntrySet")

        /** A member that the compiler writes for a data class or a value class. */
        fun isGenerated(f: IrFunction): Boolean = f.origin in GENERATED

        /** The blocks whose temporaries are the operands of a call: of the inliner, of arguments given in another order, and a block of statements. */
        private val PLAIN = setOf(null, IrStatementOrigin.INLINE_ARGS_CONTAINER, IrStatementOrigin.ARGUMENTS_REORDERING_FOR_CALL, GoktOrigins.TAIL_BODY)
    }
}
