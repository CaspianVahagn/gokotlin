package gokotlin.backend.codegen

import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrCatch
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-328 (MK-05): the locals that Go would see declared twice in one block. Kotlin lets a local shadow a parameter (`fun f(n: Int) { var n = n }`), a catch
 * parameter (`catch (e: E) { val e = e.message }`) or, after the lowerings, a local of an `init` block that went into the constructor; in Go the parameters of a
 * function are in the scope of its body's outermost block, a catch parameter is declared in the block of the catch's statements, and `n := n` there is "no new
 * variables on left side of :=". A local that shadows a declaration of an enclosing block (`if (c) { val n = n + 1 }`) is fine in Go and is not reported here.
 *
 * Go's blocks follow the IR here: the parameters of a function (also of a lambda, a local function, a constructor) with the statements of its block body; the
 * catch parameter with the statements of the catch's block; every other container its own block. A `GO_MULTI` block (`a, b := f()`, and P-366's `GO_MULTI_BRANCHES`) declares its variables in
 * the block around it; the variables of a range loop (the first statements of its body) and the induction variable of a counting loop are declared by the loop's
 * header, a scope of their own (`for _, x := range xs { x := x * 2 }` is fine).
 *
 * P-813: the locals that hide a name in Go which is read there. Kotlin evaluates the source of a loop before the loop variable exists, and an inlined or lowered body reads variables from
 * around it next to variables of its own; Go resolves each name at the place where it is written: `for x := 1; x <= x; x++` never ends. The scan keeps the Go blocks around each read and
 * write (and each call of a local function), so that every form has this one rule: where another declaration of the name is nearer than the one that is meant, the nearer one gets a name of
 * its own (`for x_1 := 1; x_1 <= x; x_1++`). `for i, x := range x` and `x := x + 1` in an inner block are fine in Go, whose right side is read before the name is declared.
 *
 * A clash with a parameter of the same function is [Clash.reusable] when the local can be the parameter's Go variable itself (`n = n * 2`, or nothing for `var n = n`):
 * the parameter is read nowhere after the local's declaration (Kotlin's scoping, checked on the IR, not assumed), by no lambda or local function (a closure made
 * before the declaration must keep seeing the parameter) and is no operand of `ptr`. IrToGo still checks that both have the same Go type.
 */
internal object ScopeClashes {
    /** [declaration] (a local variable, parameter or local function) has the name of [other], declared before it in the same Go block or, P-813, hidden by it where [other] is read. */
    class Clash(val declaration: IrDeclaration, val other: IrDeclaration, val reusable: Boolean)

    /** The clashes in the bodies of [roots] (functions or initializer expressions), in IR order; [rawName] is the user's name of a declaration (null: none), [captured] what the anonymous
     * object that a call makes reads there (P-851). */
    fun of(roots: List<IrElement>, captured: (IrConstructorCall) -> List<IrDeclaration>, rawName: (IrDeclaration) -> String?): List<Clash> {
        val out = ArrayList<Clash>()
        Scan(rawName, captured, out).run { roots.forEach { r -> if (r is IrFunction) function(r) else r.accept(visitor, null) } }
        return out
    }

    /**
     * One Go block, inside [outer]. By name (a local function and a value of one name are apart, Q795): [declared] has the first declaration of each, [visible] the one that the name stands
     * for at this point; a declaration that gets a name of its own is in neither. Lookups only.
     */
    private class Scope(val outer: Scope?) {
        val declared = HashMap<String, IrDeclaration>()
        val visible = HashMap<String, IrDeclaration>()
    }

    private class Scan(private val rawName: (IrDeclaration) -> String?, private val captured: (IrConstructorCall) -> List<IrDeclaration>, private val out: MutableList<Clash>) {
        private var scope: Scope? = null

        private fun key(d: IrDeclaration): String? = rawName(d)?.let { if (d is IrSimpleFunction) "()$it" else it }

        private inline fun inScope(outer: Scope? = scope, f: (Scope) -> Unit) {
            val saved = scope
            val own = Scope(outer)
            scope = own
            f(own)
            scope = saved
        }

        /** [d] is read, written or called here: what hides it in Go gets another name. A [d] from outside of the scan (a captured value is a field) is nobody's here. */
        private fun use(d: IrDeclaration) {
            val name = key(d) ?: return
            val hiding = ArrayList<Scope>()
            var s = scope
            while (s != null) {
                val found = s.visible[name]
                if (found === d) {
                    for (h in hiding) out += Clash(h.visible.remove(name)!!, d, false)
                    return
                }
                if (found != null) hiding += s
                s = s.outer
            }
        }

        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) = function(declaration)
            // the members of a class are Go declarations outside of this function
            override fun visitClass(declaration: IrClass) = inScope(null) { declaration.acceptChildren(this, null) }
            override fun visitContainerExpression(expression: IrContainerExpression) {
                // the variables of `a, b := f()` belong to the block around it ([declare])
                if (expression is IrBlock && multi(expression)) expression.acceptChildren(this, null)
                else inScope { statements(expression.statements, null) }
            }
            override fun visitGetValue(expression: IrGetValue) = use(expression.symbol.owner)
            override fun visitSetValue(expression: IrSetValue) { super.visitSetValue(expression); use(expression.symbol.owner) }
            override fun visitCall(expression: IrCall) { super.visitCall(expression); use(expression.symbol.owner) }
            override fun visitConstructorCall(expression: IrConstructorCall) { super.visitConstructorCall(expression); captured(expression).forEach(::use) }
            override fun visitFunctionReference(expression: IrFunctionReference) { super.visitFunctionReference(expression); (expression.symbol.owner as? IrSimpleFunction)?.let(::use) }
            // `for _, x := range xs`: the loop's variables, the first statements of its body, are declared by the `for` (a scope around the body's block)
            override fun visitWhileLoop(loop: IrWhileLoop) {
                val body = loop.body as? IrContainerExpression
                val header = when (loop.origin) {
                    GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY -> 1
                    GoktOrigins.RANGE_PAIR -> 2
                    GoktOrigins.RANGE_FOR -> return counting(loop, body, tail = 1)
                    GoktOrigins.RANGE_FOR_GUARDED -> return counting(loop, body, tail = 2)
                    else -> 0
                }
                if (header == 0 || body == null) return super.visitWhileLoop(loop)
                loop.condition.accept(this, null)
                inScope { s ->
                    for (v in body.statements.take(header)) if (v is IrVariable) key(v)?.let { s.visible[it] = v }
                    inScope { statements(body.statements.drop(header), null) }
                }
            }
            // `switch s := s.(type) { case string: ... }`: the binding, named like the subject, is declared in the block of each case
            override fun visitWhen(expression: IrWhen) {
                val subject = if (expression.origin == GoktOrigins.TYPE_SWITCH) boundSubject(expression) else null
                val name = subject?.let(::key) ?: return super.visitWhen(expression)
                for (b in expression.branches) {
                    b.condition.accept(this, null)
                    inScope { s ->
                        s.declared[name] = subject
                        s.visible[name] = subject
                        val result = b.result
                        if (result is IrContainerExpression && !(result is IrBlock && multi(result))) statements(result.statements, null) else result.accept(this, null)
                    }
                }
            }
            override fun visitCatch(aCatch: IrCatch) = inScope { s ->
                key(aCatch.catchParameter)?.let { s.declared[it] = aCatch.catchParameter; s.visible[it] = aCatch.catchParameter }
                val result = aCatch.result
                if (result is IrContainerExpression && !(result is IrBlock && multi(result))) statements(result.statements, null)
                else result.accept(this, null)
            }
        }

        /** The variable whose name the binding of the type switch [w] has: a subject that a branch reads smart-cast, and that has the name of [key] here. */
        private fun boundSubject(w: IrWhen): IrDeclaration? {
            var test: IrExpression? = w.branches.firstOrNull()?.condition
            while (test is IrWhen) test = test.branches.firstOrNull()?.condition // `is A, is B ->`
            val subject = (test as? IrTypeOperatorCall)?.argument as? IrGetValue ?: return null
            var read = false
            val reads = object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!read) element.acceptChildren(this, null) }
                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    if (expression.operator == IrTypeOperator.IMPLICIT_CAST && (expression.argument as? IrGetValue)?.symbol == subject.symbol) read = true else super.visitTypeOperator(expression)
                }
            }
            for (b in w.branches) b.result.accept(reads, null)
            val name = key(subject.symbol.owner)
            return subject.symbol.owner.takeIf { d -> read && generateSequence(scope) { it.outer }.firstNotNullOfOrNull { it.visible[name] } === d }
        }

        /** `a, b := f()` and P-366's `var a, b int` before an `if` / `when` declare their variables in the block around them. */
        private fun multi(b: IrBlock): Boolean = b.origin == GoktOrigins.GO_MULTI || b.origin == GoktOrigins.GO_MULTI_BRANCHES

        /** The induction variable of the counting loop that follows it. */
        private var induction: IrVariable? = null

        /**
         * `for i := first; i < end; i++ { body }`, guarded `for i, more := first, first <= end; more; i, more = i+1, i < end { body }`: the last [tail] statements of the body are written in the
         * header, where the variables of the body are not visible.
         */
        private fun counting(loop: IrWhileLoop, body: IrContainerExpression?, tail: Int) {
            val v = induction
            induction = null
            if (tail == 2) loop.condition.accept(visitor, null)
            inScope { s ->
                v?.let(::key)?.let { s.visible[it] = v }
                if (tail == 1) loop.condition.accept(visitor, null)
                val all = body?.statements.orEmpty()
                inScope { statements(all.dropLast(tail), null) }
                all.takeLast(tail).forEach { it.accept(visitor, null) }
            }
        }

        fun function(f: IrFunction) {
            for (p in f.parameters) p.defaultValue?.accept(visitor, null)
            inScope { s ->
                for (p in f.parameters) if (p.kind == IrParameterKind.Regular) key(p)?.let { s.declared.putIfAbsent(it, p); s.visible[it] = p }
                when (val body = f.body) {
                    is IrBlockBody -> statements(body.statements, f)
                    null -> {}
                    else -> body.accept(visitor, null)
                }
            }
        }

        /** The statements of one Go block, the innermost [scope]; [top] is the function when they are the statements of its block body. */
        private fun statements(list: List<IrStatement>, top: IrFunction?) {
            for ((i, st) in list.withIndex()) {
                if (st is IrSimpleFunction) declare(st, top, list, i) // it may call itself
                st.accept(visitor, null) // the blocks inside the statement (an initializer, a lambda) are blocks of their own
                when {
                    st is IrVariable -> declare(st, top, list, i)
                    st is IrBlock && multi(st) -> for (v in st.statements) if (v is IrVariable) declare(v, top, list, i)
                }
            }
        }

        private fun declare(d: IrDeclaration, top: IrFunction?, list: List<IrStatement>, index: Int) {
            // the induction variable of a counting loop is declared by the loop's header (`for i := 0; ...`), not in this block
            if (d is IrVariable && d.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) { induction = d; return }
            val name = key(d) ?: return
            val here = scope!!
            val other = here.declared[name]
            if (other == null) { here.declared[name] = d; here.visible[name] = d; return }
            // the earlier declaration keeps the name (and stays in the scope: a third one of the name clashes with it as well)
            val reusable = top != null && d is IrVariable && !d.isLateinit && d.initializer != null && other is IrValueParameter && other.parent === top &&
                parameterUnusedAfter(top, other, list, index)
            if (reusable) here.visible[name] = d
            out += Clash(d, other, reusable)
        }

        /** True when [p] is neither read nor written after the statement [index] of [list] (the body of [f]), by no nested function at all, and is no operand of `ptr`. */
        private fun parameterUnusedAfter(f: IrFunction, p: IrValueParameter, list: List<IrStatement>, index: Int): Boolean {
            var ok = true
            val check = object : IrVisitorVoid() {
                var depth = 0
                var after = false
                override fun visitElement(element: IrElement) { if (ok) element.acceptChildren(this, null) }
                override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == p.symbol && (after || depth > 0)) ok = false }
                override fun visitSetValue(expression: IrSetValue) {
                    if (expression.symbol == p.symbol && (after || depth > 0)) ok = false
                    super.visitSetValue(expression)
                }
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    if ((after || depth > 0) && p in captured(expression)) ok = false
                    super.visitConstructorCall(expression)
                }
                override fun visitCall(expression: IrCall) {
                    if (isPtr(expression) && (expression.arguments.singleOrNull() as? IrGetValue)?.symbol == p.symbol) ok = false
                    super.visitCall(expression)
                }
            }
            for ((i, st) in list.withIndex()) {
                check.after = i > index
                st.accept(check, null)
                if (!ok) return false
            }
            for (q in f.parameters) q.defaultValue?.accept(check, null)
            return ok
        }

        private fun isPtr(c: IrCall): Boolean {
            val callee = c.symbol.owner
            return callee.name.asString() == "ptr" && c.arguments.size == 1 && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"
        }
    }
}
