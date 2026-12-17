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
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetValue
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
 * A clash with a parameter of the same function is [Clash.reusable] when the local can be the parameter's Go variable itself (`n = n * 2`, or nothing for `var n = n`):
 * the parameter is read nowhere after the local's declaration (Kotlin's scoping, checked on the IR, not assumed), by no lambda or local function (a closure made
 * before the declaration must keep seeing the parameter) and is no operand of `ptr`. IrToGo still checks that both have the same Go type.
 */
internal object ScopeClashes {
    /** [declaration] (a local variable or local function) has the name of [other], declared before it in the same Go block. */
    class Clash(val declaration: IrDeclaration, val other: IrDeclaration, val reusable: Boolean)

    /** The clashes in the bodies of [roots] (functions or initializer expressions), in IR order; [rawName] is the user's name of a declaration (null: none). */
    fun of(roots: List<IrElement>, rawName: (IrDeclaration) -> String?): List<Clash> {
        val out = ArrayList<Clash>()
        Scan(rawName, out).run { roots.forEach { r -> if (r is IrFunction) function(r) else r.accept(visitor, null) } }
        return out
    }

    private class Scan(private val rawName: (IrDeclaration) -> String?, private val out: MutableList<Clash>) {
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) = function(declaration)
            override fun visitClass(declaration: IrClass) = declaration.acceptChildren(this, null)
            override fun visitContainerExpression(expression: IrContainerExpression) {
                // the variables of `a, b := f()` belong to the block around it ([declare])
                if (expression is IrBlock && multi(expression)) expression.acceptChildren(this, null)
                else statements(expression.statements, HashMap(), null)
            }
            // `for _, x := range xs`: the loop's variables, the first statements of its body, are declared by the `for` (a scope around the body's block)
            override fun visitWhileLoop(loop: IrWhileLoop) {
                val body = loop.body as? IrContainerExpression
                val header = when (loop.origin) {
                    GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY -> 1
                    GoktOrigins.RANGE_PAIR -> 2
                    else -> 0
                }
                if (header == 0 || body == null) return super.visitWhileLoop(loop)
                loop.condition.accept(this, null)
                statements(body.statements.drop(header), HashMap(), null)
            }
            override fun visitCatch(aCatch: IrCatch) {
                val scope = HashMap<String, IrDeclaration>()
                rawName(aCatch.catchParameter)?.let { scope[it] = aCatch.catchParameter }
                val result = aCatch.result
                if (result is IrContainerExpression && !(result is IrBlock && multi(result))) statements(result.statements, scope, null)
                else result.accept(this, null)
            }
        }

        /** `a, b := f()` and P-366's `var a, b int` before an `if` / `when` declare their variables in the block around them. */
        private fun multi(b: IrBlock): Boolean = b.origin == GoktOrigins.GO_MULTI || b.origin == GoktOrigins.GO_MULTI_BRANCHES

        fun function(f: IrFunction) {
            val scope = HashMap<String, IrDeclaration>()
            for (p in f.parameters) if (p.kind == IrParameterKind.Regular) rawName(p)?.let { scope.putIfAbsent(it, p) }
            for (p in f.parameters) p.defaultValue?.accept(visitor, null)
            when (val body = f.body) {
                is IrBlockBody -> statements(body.statements, scope, f)
                null -> {}
                else -> body.accept(visitor, null)
            }
        }

        /** The statements of one Go block whose names so far are [scope]; [top] is the function when they are the statements of its block body. */
        private fun statements(list: List<IrStatement>, scope: HashMap<String, IrDeclaration>, top: IrFunction?) {
            for ((i, st) in list.withIndex()) {
                st.accept(visitor, null) // the blocks inside the statement (an initializer, a lambda) are blocks of their own
                when {
                    st is IrVariable || st is IrSimpleFunction -> declare(st as IrDeclaration, scope, top, list, i)
                    st is IrBlock && multi(st) -> for (v in st.statements) if (v is IrVariable) declare(v, scope, top, list, i)
                }
            }
        }

        private fun declare(d: IrDeclaration, scope: HashMap<String, IrDeclaration>, top: IrFunction?, list: List<IrStatement>, index: Int) {
            // the induction variable of a counting loop is declared by the loop's header (`for i := 0; ...`), not in this block
            if (d is IrVariable && d.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) return
            val name = rawName(d) ?: return
            val other = scope[name]
            if (other == null) { scope[name] = d; return }
            // the earlier declaration keeps the name (and stays in the scope: a third one of the name clashes with it as well)
            val reusable = top != null && d is IrVariable && !d.isLateinit && d.initializer != null && other is IrValueParameter && other.parent === top &&
                parameterUnusedAfter(top, other, list, index)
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
