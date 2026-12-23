package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-150: after inlining, `args.drop(1)` still holds `if (n < 0) 0 else if (n < size) n else size` with `n` a temporary of the inlined block that
 * is initialised with the constant `1`. This pass decides the comparisons whose operands are constants that reached the expression through an
 * inlined parameter (`IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER`, followed through the argument temporaries to the literal), evaluates `!`, `&&`,
 * `||` over such results, and drops the `when` branches that are decided. A constant condition the user wrote (`if (true)`, `1 < 2`) never comes
 * through an inlined parameter and stays as written.
 *
 * 64-bit only (S0-09, `docs/research/s0-09-int-folding.md`): the operands are compared as [Long] (an `Int` literal is a `Long`-kind constant after
 * `IntConstRewriter`, or an `Int`-kind one in code the bridge did not rewrite), never truncated to 32 bits, and no arithmetic is folded.
 * P-448: `s == null` of an inlined parameter that was given a value of a type without null is decided too ([Folder.neverNull]).
 * Only reads of `val`s whose initialiser is a constant (or another such read) are followed, so a folded condition never had an effect and
 * dropping a branch never drops a call. Runs before the expression lowering: the `when` is still an expression.
 */
class InlinedConstantConditions : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        // Some passes declare a counter as a `val` and still assign it (the fusion's `index`): a variable that is ever set is no constant.
        val assigned: MutableSet<IrValueSymbol> = Collections.newSetFromMap(IdentityHashMap())
        module.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSetValue(expression: IrSetValue) {
                assigned += expression.symbol
                super.visitSetValue(expression)
            }
        })
        module.transformChildrenVoid(Folder(ctx, assigned))
    }

    private companion object {
        val NO_NULL = setOf("String", "Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Float", "Double", "Boolean", "Char").map { "kotlin.$it" }.toSet()
    }

    private class Folder(private val ctx: GoktContext, private val assigned: Set<IrValueSymbol>) : IrElementTransformerVoid() {
        /** Constants this pass made (identity): a literal `true` in a branch that is not in the set is the user's, or fir2ir's `else`. */
        private val folded: MutableSet<IrExpression> = Collections.newSetFromMap(IdentityHashMap())

        /** The results that replaced a decided `when` and never complete (`return`, `break`, `throw`, ...). */
        private val wrappers: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())
        /** The subset of [jumps] that never completes because it throws (enclosing code never runs): a `return` of an inlined block still completes the block's call. */
        private val throws: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())
        private val jumps: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val args = expression.arguments
            val symbol = expression.symbol
            val b = ctx.irBuiltIns
            if (symbol == b.booleanNotSymbol) {
                val v = args.singleOrNull()?.let(::decided) ?: return expression
                return made(expression, !v)
            }
            val op = compareOp(expression) ?: return expression
            if (op == ConstCompare.Op.EQ && args.size == 2 && ((isNull(args[0]) && neverNull(args[1])) || (isNull(args[1]) && neverNull(args[0])))) return made(expression, false)
            val l = args.getOrNull(0)?.let(::resolve) ?: return expression
            val r = args.getOrNull(1)?.let(::resolve) ?: return expression
            if (!l.viaParameter && !r.viaParameter) return expression
            val result = ConstCompare.compare(op, l.value, r.value) ?: return expression
            return made(expression, result)
        }

        override fun visitWhen(expression: IrWhen): IrExpression {
            expression.transformChildrenVoid(this)
            when (expression.origin) {
                IrStatementOrigin.ANDAND -> return logical(expression, andand = true)
                IrStatementOrigin.OROR -> return logical(expression, andand = false)
            }
            val kept = ArrayList<IrBranch>()
            var dropped = false
            for (br in expression.branches) {
                val c = br.condition
                val d = decided(c)
                if (d == false) { dropped = true; continue }
                kept += br
                if (c is IrConst && c.value == true) break // nothing after it is reachable
                if (d == true) { // a decided `true` is the last branch that runs
                    br.condition = made(c, true)
                    break
                }
            }
            val first = kept.firstOrNull()
            if (first == null) return unitBlock(expression) // every branch decided false: a `when` statement with no else does nothing
            val fc = first.condition
            if (decided(fc) == true || (dropped && fc is IrConst && fc.value == true)) return asResult(expression, first.result)
            if (kept.size == expression.branches.size) return expression
            expression.branches.clear()
            expression.branches += kept
            return expression
        }

        /** What follows a decided branch that never completes (`if (flag) return a`, `throw`) is unreachable: it is dropped, Go vet rejects it. */
        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.origin == IrStatementOrigin.WHEN || expression.origin == IrStatementOrigin.SAFE_CALL || expression.origin == IrStatementOrigin.ELVIS) dropUnreadSubject(expression.statements)
            if (cutAfterJumps(expression.statements) && !isReturnTarget(expression)) { jumps += expression; throws += expression }
            return expression
        }

        /**
         * P-448: the temporary of a `when` subject, a safe call or an elvis (`{ val tmp = c; when { tmp == null -> .. } }`) that no condition reads any more, all of them being
         * decided: Go has no unused variable. A value that runs something is a statement in its place.
         */
        private fun dropUnreadSubject(statements: MutableList<IrStatement>) {
            val tmp = statements.firstOrNull() as? IrVariable ?: return
            if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.isVar || statements.size < 2) return
            val init = tmp.initializer ?: return
            var read = false
            for (s in statements.drop(1)) s.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!read) element.acceptChildrenVoid(this) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == tmp.symbol) read = true }
            })
            if (read) return
            if (init is IrConst || init is IrGetValue) statements.removeAt(0) else statements[0] = init
        }

        /** A returnable block that something `return`s from completes, whatever its last statement does. */
        private fun isReturnTarget(c: IrContainerExpression): Boolean {
            if (c !is IrReturnableBlock) return false
            var found = false
            c.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                override fun visitReturn(expression: IrReturn) {
                    if (expression.returnTargetSymbol == c.symbol) found = true
                    super.visitReturn(expression)
                }
            })
            return found
        }

        override fun visitThrow(expression: IrThrow): IrExpression {
            expression.transformChildrenVoid(this)
            jumps += expression
            throws += expression
            return expression
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            body.transformChildrenVoid(this)
            cutAfterJumps(body.statements)
            return body
        }

        /**
         * Splices the wrapper blocks, turns a statement one of whose operands never completes (`println(<block that throws>)`) into that operand
         * (what ran before it is constants and reads only), and drops what follows the first statement that never completes. True when one does.
         */
        private fun cutAfterJumps(statements: MutableList<IrStatement>): Boolean {
            if (statements.any { it in wrappers }) {
                val spliced = statements.flatMap { st -> if (st in wrappers) (st as IrBlock).statements.toList() else listOf(st) }
                statements.clear()
                statements += spliced
            }
            for (k in statements.indices) {
                val st = statements[k]
                val jump = if (st in jumps) st else operandThatThrows(st)?.also { statements[k] = it; jumps += it }
                if (jump != null) {
                    if (k < statements.lastIndex) statements.subList(k + 1, statements.size).clear()
                    return jump in throws
                }
            }
            return false
        }

        private fun operandThatThrows(st: IrStatement): IrExpression? {
            val operands: List<IrExpression?> = when (st) {
                is IrCall -> st.arguments
                is IrReturn -> listOf(st.value)
                is IrVariable -> listOf(st.initializer)
                is IrSetValue -> listOf(st.value)
                is IrTypeOperatorCall -> listOf(st.argument)
                else -> return null
            }
            for (o in operands) {
                if (o == null) continue
                if (o in throws) return o
                if (o !is IrConst && o !is IrGetValue) return null // something runs before the jump: keep the statement
            }
            return null
        }

        /** `a && c` is `when { a -> c; true -> false }`, `a || c` is `when { a -> true; true -> c }`. */
        private fun logical(w: IrWhen, andand: Boolean): IrExpression {
            val a = w.branches.firstOrNull()?.condition ?: return w
            val aTrue = decided(a) ?: return w
            if (w.branches.size != 2) return w
            // the operand that is still undecided: `c` of `a && c` is the first branch's result, `c` of `a || c` the second's
            val c = (if (andand) w.branches[0] else w.branches[1]).result
            return if (aTrue == andand) c else made(w, !andand)
        }

        private fun made(at: IrExpression, v: Boolean): IrExpression {
            val c = IrConstImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, IrConstKind.Boolean, v)
            folded += c
            return c
        }

        /** The decided branch's result in place of the whole `when`, typed as the `when` was (a `Unit` `when` takes any statement). */
        private fun asResult(w: IrWhen, result: IrExpression): IrExpression {
            if (result.type.isNothing()) { jumps += result; if (result is IrThrow) throws += result }
            if (result.type == w.type) return result
            return IrBlockImpl(w.startOffset, w.endOffset, w.type, null).also {
                it.statements += result
                wrappers += it
                if (result.type.isNothing()) { jumps += it; if (result is IrThrow) throws += it }
            }
        }

        private fun unitBlock(w: IrWhen): IrExpression = IrBlockImpl(w.startOffset, w.endOffset, w.type, null)

        /** The value of a condition this pass has decided: a constant it made, or a read of an inlined parameter that holds a constant. */
        private fun decided(c: IrExpression): Boolean? {
            if (c is IrConst) return if (c in folded) c.value as? Boolean else null
            if (c is IrContainerExpression) return decidedBlock(c)
            if (c is IrReturn) return decided(c.value)
            val r = resolve(c) ?: return null
            return if (r.viaParameter) r.value as? Boolean else null
        }

        /**
         * An inlined predicate lambda is a block `{ val it = x; return@block <condition> }` around its condition. When all it declares are reads of constants
         * (nothing to run) and its value is decided, the block is decided, and dropping it drops no effect.
         */
        private fun decidedBlock(b: IrContainerExpression): Boolean? {
            val last = b.statements.lastOrNull() ?: return null
            for (st in b.statements.dropLast(1)) {
                if (st !is IrVariable || st.isVar) return null
                val init = st.initializer
                if (init != null && init !is IrConst && init !is IrGetValue) return null
            }
            return when (last) {
                is IrExpression -> decided(last)
                else -> null
            }
        }

        private fun isNull(e: IrExpression?): Boolean = e is IrConst && e.value == null

        /**
         * P-448 (NG-010): [e] reads an inlined parameter of a nullable type (`s: String?`) that was given a value of a type that is never null and has no null in Go either
         * ([noNull]: `f()` with the default `s: String? = DEFAULT`, `f(name)`): `s == null` is decided. The read runs nothing, and what the argument itself does stays with the variable. A class or a collection is compared as it is (`x != nil`).
         */
        private fun neverNull(e: IrExpression?): Boolean {
            var cur: IrExpression = e ?: return false
            var viaParam = false
            var steps = 0
            while (steps++ < 16) {
                val v = when (cur) {
                    is IrTypeOperatorCall -> if (cur.operator == IrTypeOperator.IMPLICIT_CAST) { cur = cur.argument; continue } else null
                    is IrGetValue -> (cur.symbol.owner as? IrVariable)?.takeIf { !it.isVar && !it.isLateinit && it.symbol !in assigned }
                    else -> null
                }
                if (viaParam && !cur.type.isMarkedNullable() && noNull(cur.type)) return true
                if (v == null) return false
                if (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) viaParam = true
                cur = v.initializer ?: return false
            }
            return false
        }

        /** A type whose Go form has no nil: a primitive, `String`, an enum or a value class of the program. */
        private fun noNull(t: IrType): Boolean = t.classFqName?.asString() in NO_NULL ||
            t.classOrNull?.takeIf { it.isBound }?.owner?.let { c -> (c.kind == ClassKind.ENUM_CLASS || c.isValue) && !GoStub.isStubClass(c) } == true

        private class Const(val value: Any, val viaParameter: Boolean)

        /** The constant [e] is, following reads of `val`s initialised by a constant; [Const.viaParameter] when an inlined parameter was on the way. */
        private fun resolve(e: IrExpression): Const? {
            var cur: IrExpression = e
            var viaParam = false
            var steps = 0
            while (steps++ < 16) {
                when (cur) {
                    is IrConst -> {
                        val v = cur.value
                        val norm: Any = when (v) {
                            is Int, is Long, is Short, is Byte -> (v as Number).toLong()
                            is Char, is Boolean, is String -> v
                            null -> ConstCompare.NULL
                            else -> return null
                        }
                        return Const(norm, viaParam)
                    }
                    // `String?` parameter given a literal: the argument is wrapped in an implicit cast that changes no value
                    is IrTypeOperatorCall -> {
                        if (cur.operator != IrTypeOperator.IMPLICIT_CAST) return null
                        cur = cur.argument
                    }
                    is IrGetValue -> {
                        val v = cur.symbol.owner as? IrVariable ?: return null
                        if (v.isVar || v.isLateinit || v.symbol in assigned) return null
                        if (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) viaParam = true
                        cur = v.initializer ?: return null
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun compareOp(c: IrCall): ConstCompare.Op? {
            val fn = c.symbol.owner
            if (c.symbol == ctx.irBuiltIns.eqeqSymbol) return ConstCompare.Op.EQ
            if (fn.parent.kotlinFqName.asString() != "kotlin.internal.ir") return null
            return when (fn.name.asString()) {
                "less" -> ConstCompare.Op.LT
                "lessOrEqual" -> ConstCompare.Op.LE
                "greater" -> ConstCompare.Op.GT
                "greaterOrEqual" -> ConstCompare.Op.GE
                else -> null
            }
        }
    }
}

/** The 64-bit comparison rule of [InlinedConstantConditions]: integers (any width) as [Long], [Char] as its code, [Boolean] only for equality; mixed kinds are not decided. */
internal object ConstCompare {
    enum class Op { EQ, LT, LE, GT, GE }

    /** The constant `null` (`==` only). */
    val NULL = Any()

    fun compare(op: Op, l: Any, r: Any): Boolean? {
        if (l === NULL || r === NULL) return if (op == Op.EQ) l === r else null
        if (l is String || r is String) return if (op == Op.EQ && l is String && r is String) l == r else null
        if (l is Boolean || r is Boolean) {
            if (l !is Boolean || r !is Boolean || op != Op.EQ) return null
            return l == r
        }
        val a = number(l) ?: return null
        val b = number(r) ?: return null
        if ((l is Char) != (r is Char)) return null
        return when (op) {
            Op.EQ -> a == b
            Op.LT -> a < b
            Op.LE -> a <= b
            Op.GT -> a > b
            Op.GE -> a >= b
        }
    }

    private fun number(v: Any): Long? = when (v) {
        is Char -> v.code.toLong()
        is Long -> v
        is Int -> v.toLong()
        is Short -> v.toLong()
        is Byte -> v.toLong()
        else -> null
    }
}
