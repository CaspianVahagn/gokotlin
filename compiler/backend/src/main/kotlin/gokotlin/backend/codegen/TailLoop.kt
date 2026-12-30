package gokotlin.backend.codegen

import gokotlin.backend.lower.isAddressed
import gokotlin.backend.lower.isTailCall
import gokotlin.goast.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrContinueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhileLoopImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-807: a `tailrec` function whose tail calls ([gokotlin.backend.lower.TailCallMarks]) are rounds of a Go loop:
 *
 *     func Sum(n int, acc int) int {
 *         for {
 *             if n == 0 {
 *                 return acc
 *             }
 *             n, acc = n-1, acc+n
 *         }
 *     }
 *
 * The loop body is the function's body as it would be without the loop. IrToGo writes a tail call as [jump], the assignment of all arguments (Go evaluates them before it stores the first,
 * in the order of a call), and the `continue`; [loop] then sees the whole body as Go and finishes it: a parameter that is given itself is left out, a `continue` at the end too.
 *
 * A parameter that a closure of the body keeps, or whose address it takes, needs a variable for each round, and so does one that another variable hides where the call is
 * (`switch l := l.(type) { case *Cons: .. }`): the calls then assign a temporary, `_t1 := n; for { n := _t1; ...; _t1 = n-1 }`. Whether a closure keeps it is a question to the Go of the body,
 * where the lazy forms of the stdlib (a sequence) are closures as well; the literal of a `try`, which is called where it stands, keeps nothing.
 *
 * P-818: the entry code of the function ([entry]: `if xs == nil { xs = []int{} }` for a parameter that Go may hand over as nil) stands before the loop, where no round gives the parameter
 * a value that needs it again ([EntryOnce]), else at the start of each round.
 */
internal class TailLoop(private val function: IrFunction, val calls: Set<IrCall>) {
    /** The loop, for the labels of a `continue` from an inner one. */
    val target: IrWhileLoop = IrWhileLoopImpl(function.startOffset, function.endOffset, function.returnType, null)

    /** The assignments of [jump]; their left sides are the parameters (an empty block for a function without any). Lookups only. */
    private val jumps: MutableSet<GoStmt> = Collections.newSetFromMap(IdentityHashMap())

    fun jump(names: List<GoExpr>, values: List<GoExpr>, at: SourcePos?): GoStmt = (if (names.isEmpty()) Block(emptyList(), at) else Assign(names, "=", values, at)).also { jumps += it }

    /** The entry code, of [IrToGo]'s `varargEntry` (the tests for nil) and `equalsEntry`: each statement sets one parameter. */
    private var nilTests: List<GoStmt> = emptyList()
    private var otherEntry: List<GoStmt> = emptyList()

    fun entry(nilTests: List<GoStmt>, other: List<GoStmt>) {
        this.nilTests = nilTests
        otherEntry = other
    }

    fun next(call: IrCall) = IrContinueImpl(call.startOffset, call.endOffset, call.type, target)

    /**
     * The statements of the function: the loop over the [statements] of the body, after the variables that its rounds assign. [names] are the Go names of the parameters by their declaration,
     * [temp] gives a new temporary, [end] is the `return` of a body that can be left at its end (null: Kotlin knows that it cannot), [label] the label of the loop when a jump named it.
     */
    fun loop(statements: List<GoStmt>, names: List<Pair<IrValueParameter, String>>, temp: () -> String, end: GoStmt?, label: String?, at: SourcePos?): List<GoStmt> {
        val all = names.map { it.second }.toSet()
        // the program may change such a parameter through its pointer: the next round gets the value it has then, in a variable of its own
        val addressed = names.filter { it.first.isAddressed }.mapTo(HashSet()) { it.second }
        for (s in statements) GoTidy.names(s, onAddress = { if (it in all) addressed += it })
        val once = EntryOnce(statements, addressed)
        val first = nilTests.filter(once::test) + otherEntry.filter(once::other)
        val body = (nilTests + otherEntry).filter { it !in first } + statements
        val uses = Uses(all, addressed).also { it.list(body, emptySet()) }
        val held = names.filter { (_, n) -> n in uses.assigned && (n in uses.kept || n in uses.hidden || n in addressed) }.associate { (_, n) -> n to if (n in uses.read) temp() else "_" }
        val rounds = ArrayList<GoStmt>()
        val copied = held.filterValues { it != "_" } // Go refuses a variable that is only assigned, as a parameter may be
        if (copied.isNotEmpty()) rounds += Assign(copied.keys.map { Ident(it, at) }, ":=", copied.values.map { Ident(it, at) }, at)
        // a variable of a literal may have the name, too, and Go refuses a variable that is not used
        rounds += copied.keys.filter { it in uses.unsure }.map { Assign(listOf(Ident("_", at)), "=", listOf(Ident(it, at)), at) }
        rounds += Uses(all, addressed, held).list(body, emptySet())
        val last = rounds.lastOrNull() as? Return
        val done = when {
            last != null -> openEnd(rounds.dropLast(1)) + last
            ends(rounds.lastOrNull()) -> withoutLast(rounds)
            else -> openEnd(rounds) + listOfNotNull(end)
        }
        val loop: GoStmt = For(body = Block(done, at), pos = at)
        val before = if (copied.isEmpty()) emptyList() else listOf(Assign(copied.values.map { Ident(it, at) }, ":=", copied.keys.map { Ident(it, at) }, at))
        return first + before + if (label != null) Labeled(label, loop, at) else loop
    }

    // ------------------------------------------------------------ the ends of a round

    /** True when nothing after [s] runs: a jump, a `return`, or a statement whose paths all end in one. */
    private fun ends(s: GoStmt?): Boolean = when (s) {
        is Continue -> true
        is Block -> ends(s.stmts.lastOrNull())
        is If -> s.els != null && ends(s.then) && ends(s.els)
        is Switch -> s.cases.any { it.exprs == null } && s.cases.all { ends(it.body.lastOrNull()) && !TryShapes.breaks(it.body, null) }
        is TypeSwitch -> s.cases.any { it.types == null } && s.cases.all { ends(it.body.lastOrNull()) && !TryShapes.breaks(it.body, null) }
        else -> TryShapes.terminating(s)
    }

    /** [stmts] without the plain `continue` at the end of each path: the round is over there. */
    private fun withoutLast(stmts: List<GoStmt>): List<GoStmt> {
        val last = when (val s = stmts.lastOrNull()) {
            is Continue -> return if (s.label == null) stmts.dropLast(1) else stmts
            is Block -> withoutLast(s)
            is If -> s.copy(then = withoutLast(s.then), els = when (val e = s.els) { is Block -> withoutLast(e); is If -> withoutLast(listOf(e)).single(); else -> e })
            is Switch -> s.copy(cases = s.cases.map { it.copy(body = withoutLast(it.body)) })
            is TypeSwitch -> s.copy(cases = s.cases.map { it.copy(body = withoutLast(it.body)) })
            else -> return stmts
        }
        return stmts.dropLast(1) + last
    }

    private fun withoutLast(b: Block): Block = b.copy(stmts = withoutLast(b.stmts))

    /** `if a { ..; continue } else { b() }` at the end of a body that goes on to its `return`: `if a { ..; continue }; b()`. */
    private fun openEnd(stmts: List<GoStmt>): List<GoStmt> {
        val last = stmts.lastOrNull() as? If ?: return stmts
        val rest = when (val e = last.els) { is Block -> e.stmts; is If -> listOf(e); else -> return stmts }
        if (last.init != null || !ends(last.then) || rest.any { it is VarStmt || it is Labeled || it is Assign && it.op == ":=" }) return stmts
        return stmts.dropLast(1) + last.copy(els = null) + openEnd(rest)
    }

    // ------------------------------------------------------------ the entry code

    /** The parameter that a statement of the entry code sets: `if xs == nil { xs = []int{} }`, `other = rt.Unbox[int](other)`. */
    private fun setBy(entry: GoStmt): String = ((if (entry is If) entry.then.stmts.single() else entry) as Assign).lhs.single().let { (it as Ident).name }

    /**
     * P-818: whether a statement of the entry code is right for all rounds when it runs once, before the loop. Judged by the values that the [statements] of the body give, by name: what is
     * not known to be right counts as wrong, and so does everything about a name when one of its variables is not right. [addressed] are the parameters that the program may set through a
     * pointer.
     */
    private inner class EntryOnce(statements: List<GoStmt>, private val addressed: Set<String>) {
        /** The values that the [jumps] give, and those that every other statement gives to a variable of a name; null for one that is not looked at. Lookups only. */
        private val rounds = HashMap<String, MutableList<GoExpr?>>()
        private val values = HashMap<String, MutableList<GoExpr?>>()
        private val tested = nilTests.mapTo(HashSet(), ::setBy)

        init {
            for (s in statements) GoTidy.nodes(s) { n ->
                val into = if (n in jumps) rounds else values
                fun add(target: GoExpr?, value: GoExpr?) { (target as? Ident)?.let { into.getOrPut(it.name) { ArrayList() } += value } }
                when (n) {
                    is Assign -> n.lhs.forEachIndexed { i, v -> add(v, if (n.lhs.size == n.rhs.size && (n.op == "=" || n.op == ":=")) n.rhs[i] else null) }
                    is VarStmt -> (listOf(n.name) + n.more).forEach { add(Ident(it), n.init.takeIf { n.more.isEmpty() }) }
                    is ForRange -> { add(n.key, null); add(n.value, null) }
                    is TypeSwitch -> n.bind?.let { add(Ident(it), null) }
                    is FuncLit -> n.sig.params.forEach { p -> p.name?.let { add(Ident(it), null) } }
                    is Unary -> if (n.op == "&") add(n.x, null)
                    else -> {}
                }
            }
        }

        /** A test for nil: no round gives the parameter a nil slice or map. */
        fun test(entry: GoStmt): Boolean = setBy(entry).let { p -> p !in addressed && rounds[p].orEmpty().all { it != null && notNil(it, HashSet()) } }

        /** Any other entry code, `other = rt.Unbox[int](other)`: the parameter keeps its value. */
        fun other(entry: GoStmt): Boolean = setBy(entry).let { p -> p !in addressed && p !in values && rounds[p].orEmpty().all { (it as? Ident)?.name == p } }

        /** The slice or map [e] is not nil for certain. [open]: the names that are being looked at; a value made of itself (`result = append(result, x)`) is as good as its others. */
        private fun notNil(e: GoExpr, open: MutableSet<String>): Boolean = when (e) {
            is CompositeLit -> true
            is Paren -> notNil(e.x, open)
            is Slice -> notNil(e.x, open)
            // the names of Go's own functions are never those of the program ([GoNames.PREDECLARED])
            is Call -> when ((e.fn as? Ident)?.name) {
                "make" -> true
                "append" -> e.args.size > 1 && !e.ellipsis || notNil(e.args[0], open)
                else -> false
            }
            // a parameter with a test is not nil in a round, wherever the test stands
            is Ident -> !open.add(e.name) || e.name !in addressed && (e.name in tested || e.name in values) && values[e.name].orEmpty().all { it != null && notNil(it, open) }
            else -> false
        }
    }

    // ------------------------------------------------------------ the parameters in the body

    /**
     * Goes through the body with the names that Go's blocks hide at each place, and gives it back with the assignments of the [jumps] written out, for the variables [held].
     * What it finds is about the [params] themselves, not about a variable that hides one. [addressed] are those whose address the body takes.
     */
    private inner class Uses(private val params: Set<String>, private val addressed: Set<String>, private val held: Map<String, String> = emptyMap()) {
        /** The parameters that a jump gives another value. */
        val assigned = HashSet<String>()

        /** Those that a variable hides at a jump that assigns them. */
        val hidden = HashSet<String>()

        /** Those in a closure that may run after the round. */
        val kept = HashSet<String>()

        /** Those that the body reads. */
        val read = HashSet<String>()

        /** Those whose only reads may be of a variable of the same name in a literal. */
        val unsure get() = maybe - sure
        private val maybe = HashSet<String>()
        private val sure = HashSet<String>()

        /** Inside of a literal that is called where it stands. */
        private var inCalled = false

        fun list(stmts: List<GoStmt>, outer: Set<String>): List<GoStmt> {
            val hiding = HashSet(outer)
            val out = ArrayList<GoStmt>()
            for (s in stmts) {
                // the `return` behind a call without a value, which is a jump now
                if (s !is Labeled && out.lastOrNull().let { ends(it) && !TryShapes.terminating(it) }) break
                if (s in jumps) (s as? Assign)?.let { assignment(it, hiding) }?.let { out += it } else out += stmt(s, hiding)
                hiding += declared(s)
            }
            return out
        }

        private fun block(b: Block, hiding: Set<String>): Block = b.copy(stmts = list(b.stmts, hiding))

        private fun declared(s: GoStmt?): List<String> = when (s) {
            is Assign -> if (s.op == ":=") names(s.lhs) else emptyList()
            is VarStmt -> listOf(s.name) + s.more
            is Labeled -> declared(s.stmt)
            else -> emptyList()
        }.filter { it in params }

        private fun names(list: List<GoExpr?>): List<String> = list.mapNotNull { (it as? Ident)?.name }

        private fun stmt(s: GoStmt, hiding: Set<String>): GoStmt {
            fun see(vararg es: GoExpr?) = es.forEach { it?.let { e -> expr(e, hiding) } }
            when (s) {
                is Block -> return block(s, hiding)
                is ExprStmt -> see(s.expr)
                is Assign -> { s.rhs.forEach { see(it) }; if (s.op != ":=") s.lhs.forEach { see(it) } }
                is IncDec -> see(s.x)
                is VarStmt -> see(s.init)
                is If -> {
                    s.init?.let { stmt(it, hiding) }
                    val inner = hiding + declared(s.init)
                    expr(s.cond, inner)
                    return s.copy(then = block(s.then, inner), els = s.els?.let { stmt(it, inner) })
                }
                is For -> {
                    s.init?.let { stmt(it, hiding) }
                    val inner = hiding + declared(s.init)
                    s.cond?.let { expr(it, inner) }
                    s.post?.let { stmt(it, inner) }
                    return s.copy(body = block(s.body, inner))
                }
                is ForRange -> {
                    see(s.x)
                    if (!s.define) see(s.key, s.value)
                    return s.copy(body = block(s.body, if (s.define) hiding + names(listOf(s.key, s.value)) else hiding))
                }
                is Switch -> {
                    s.init?.let { stmt(it, hiding) }
                    val inner = hiding + declared(s.init)
                    s.tag?.let { expr(it, inner) }
                    return s.copy(cases = s.cases.map { c -> c.exprs?.forEach { expr(it, inner) }; c.copy(body = list(c.body, inner)) })
                }
                is TypeSwitch -> {
                    s.init?.let { stmt(it, hiding) }
                    val inner = hiding + declared(s.init)
                    expr(s.x, inner)
                    return s.copy(cases = s.cases.map { c -> c.copy(body = list(c.body, inner + listOfNotNull(s.bind))) })
                }
                is Select -> return s.copy(cases = s.cases.map { c -> c.comm?.let { stmt(it, hiding) }; c.copy(body = list(c.body, hiding + declared(c.comm))) })
                is Return -> s.results.forEach { see(it) }
                is Labeled -> return s.copy(stmt = stmt(s.stmt, hiding))
                is Go -> started(s.call, hiding)
                is Defer -> if (inCalled) see(s.call) else started(s.call, hiding)
                is Send -> see(s.ch, s.value)
                is Break, is Continue, is Goto -> {}
            }
            return s
        }

        /** The call of a `go` or `defer`: its literal runs later, its arguments are evaluated now. */
        private fun started(c: Call, hiding: Set<String>) {
            if (c.fn is FuncLit) keep(c.fn as FuncLit, hiding) else expr(c.fn, hiding)
            c.args.forEach { expr(it, hiding) }
        }

        private fun keep(f: FuncLit, hiding: Set<String>) {
            val own = HashSet<String>()
            val seen = HashSet<String>()
            GoTidy.names(f, onDeclare = { own += it }) { if (it in params && it !in hiding) seen += it }
            kept += seen
            read += seen
            maybe += seen
            sure += seen - own
        }

        private fun expr(e: GoExpr, hiding: Set<String>) {
            when (e) {
                is Ident -> if (e.name in params && e.name !in hiding) { read += e.name; sure += e.name }
                is FuncLit -> keep(e, hiding)
                is BasicLit, is TypeExpr -> {}
                is CompositeLit -> e.elts.forEach { expr(it, hiding) }
                is Call -> {
                    val f = e.fn
                    if (f is FuncLit) {
                        val outer = inCalled
                        inCalled = true
                        list(f.body.stmts, hiding + f.sig.params.mapNotNull { it.name })
                        inCalled = outer
                    } else expr(f, hiding)
                    e.args.forEach { expr(it, hiding) }
                }
                is Selector -> expr(e.x, hiding)
                is Index -> { expr(e.x, hiding); e.indices.forEach { expr(it, hiding) } }
                is Slice -> listOfNotNull(e.x, e.lo, e.hi, e.max).forEach { expr(it, hiding) }
                is TypeAssert -> expr(e.x, hiding)
                is Unary -> expr(e.x, hiding)
                is Binary -> { expr(e.l, hiding); expr(e.r, hiding) }
                is Paren -> expr(e.x, hiding)
                is Star -> expr(e.x, hiding)
                is KeyValue -> { if (!e.field) expr(e.key, hiding); expr(e.value, hiding) }
                is Conversion -> expr(e.x, hiding)
            }
        }

        /** The assignment [s] of a jump: without the parameters that keep their value, `n--` and `acc += n` where Go has them; null when none is left. */
        private fun assignment(s: Assign, hiding: Set<String>): GoStmt? {
            val pairs = s.lhs.map { it as Ident }.zip(s.rhs).filter { (v, value) -> (value as? Ident)?.name != v.name || v.name in hiding || v.name in addressed }
            for ((v, value) in pairs) {
                expr(value, hiding)
                assigned += v.name
                if (v.name in hiding) hidden += v.name
            }
            if (pairs.isEmpty()) return null
            val (v, value) = pairs[0]
            if (pairs.size == 1 && v.name !in held && value is Binary && (value.l as? Ident)?.name == v.name && value.op in COMPOUND) {
                if ((value.r as? BasicLit)?.value == "1" && (value.op == "+" || value.op == "-")) return IncDec(v, inc = value.op == "+", pos = s.pos)
                return Assign(listOf(v), value.op + "=", listOf(value.r), s.pos)
            }
            return Assign(pairs.map { (p, _) -> held[p.name]?.let { Ident(it, p.pos) } ?: p }, "=", pairs.map { it.second }, s.pos)
        }
    }

    companion object {
        private val COMPOUND = setOf("+", "-", "*", "/", "%")

        /** The loop of the function [f], as the lowerings left it; null when it has no tail call that can be one. */
        fun of(f: IrFunction): TailLoop? {
            if (f !is IrSimpleFunction || !f.isTailrec) return null
            val body = f.body as? IrBlockBody ?: return null
            val calls = Finder(f).also { it.statements(body.statements, true) }.calls
            return if (calls.isEmpty()) null else TailLoop(f, calls)
        }

        /** The marked calls of [f] that are no rounds of [loop]: those with other type arguments ([sameTypes]), or that a pass took out of their place. */
        fun refused(f: IrFunction, loop: TailLoop?): List<IrCall> {
            if (f !is IrSimpleFunction || !f.isTailrec) return emptyList()
            val found = ArrayList<IrCall>()
            f.body?.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitCall(expression: IrCall) {
                    if (expression.isTailCall == true && expression.symbol == f.symbol && loop?.calls?.contains(expression) != true) found += expression
                    super.visitCall(expression)
                }
            })
            return found
        }

        /** Go has one type for each parameter of the loop: the call has the type arguments of the function itself. The receiver of a member never changes, Kotlin counts no other call. */
        fun sameTypes(f: IrSimpleFunction, c: IrCall): Boolean = f.typeParameters.indices.all { isOwn(c.typeArguments.getOrNull(it), f.typeParameters[it]) }

        private fun isOwn(t: IrType?, p: IrTypeParameter): Boolean = t?.classifierOrNull as? IrTypeParameterSymbol == p.symbol && !t.isMarkedNullable()
    }

    /** The marked calls of [f] where a jump can stand: as the value of a `return`, or as the last statement that runs. */
    private class Finder(private val f: IrSimpleFunction) : IrVisitorVoid() {
        val calls: MutableSet<IrCall> = Collections.newSetFromMap(IdentityHashMap())

        fun statements(list: List<IrStatement>, last: Boolean) {
            for ((i, s) in list.withIndex()) {
                val next = list.getOrNull(i + 1)
                val returns = next is IrReturn && next.returnTargetSymbol == f.symbol && next.value.let { it is IrGetObjectValue && it.type.isUnit() }
                statement(s, if (next == null) last else returns)
            }
        }

        private fun statement(s: IrStatement, last: Boolean) {
            when (s) {
                is IrReturn -> if (s.returnTargetSymbol == f.symbol) call(s.value) else s.acceptChildrenVoid(this)
                is IrWhen -> if (last && s.origin != IrStatementOrigin.ANDAND && s.origin != IrStatementOrigin.OROR) for (b in s.branches) { b.condition.acceptVoid(this); statement(b.result, true) } else s.acceptChildrenVoid(this)
                is IrContainerExpression -> statements(s.statements, last)
                is IrTypeOperatorCall, is IrCall -> if (last) call(s) else s.acceptChildrenVoid(this)
                else -> s.acceptVoid(this)
            }
        }

        private fun call(e: IrExpression) {
            val c = callOf(e)
            if (c != null && c.isTailCall == true && c.symbol == f.symbol && sameTypes(f, c)) calls += c
            e.acceptChildrenVoid(this)
        }

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
        override fun visitBlockBody(body: IrBlockBody) = statements(body.statements, false)
        override fun visitContainerExpression(expression: IrContainerExpression) = statements(expression.statements, false)
        override fun visitReturn(expression: IrReturn) = statement(expression, false)
        override fun visitTry(aTry: IrTry) {}
        override fun visitFunction(declaration: IrFunction) {}
        override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        override fun visitClass(declaration: IrClass) {}
    }
}

/** The call that is the value [e], behind the casts that Go does not write. */
internal fun callOf(e: IrExpression): IrCall? {
    var v = e
    while (v is IrTypeOperatorCall && (v.operator == IrTypeOperator.IMPLICIT_CAST || v.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT)) v = v.argument
    return v as? IrCall
}
