package gokotlin.backend.codegen

import gokotlin.backend.lower.neverChanges
import gokotlin.backend.lower.settledBeforeReads
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBreakContinue
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrThrow
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitor
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-344 (GM-07 suggestion 7): the explicit casts `x as T` of a file that cannot fail, because an `is` test dominates them. Kotlin smart-casts `x` after
 * `if (x is T)`, but an explicit cast the user still writes there (`if (x is Rejecter) (x as Rejecter).rejects(2)`, where `x: Shape` stays a `Shape`
 * to fir2ir) is a `CAST`, which IrToGo would emit as the checked `rt.As[T](x, "T")`. A cast of this set is emitted as the smart cast it is (the
 * narrowed temporary of the `if`, the binding of a type switch, or `x.(T)`).
 *
 * The proof, on the lowered IR, for a cast `x as T` (non-null `T`, a class without type parameters) of a read of a **stable** value `x` (a regular
 * parameter or a `val` that nothing assigns after its declaration, IR passes included; a `val` whose initialiser is the read of another stable value is
 * that value): some test `x is S` with `S` a subclass of `T` (or `T`) is true wherever the cast runs, because
 * - the cast is in the result of a `when` branch whose condition is that test, or a conjunction (`&&`) with it, or `!(x !is S)`;
 * - or an earlier branch of the same `when` has the condition `x !is S` (or `!(x is S)`, or a disjunction `||` with it), which was false;
 * - or an earlier statement of the same block is a `when` whose every branch other than `else` never completes (`if (x !is S) return`, `throw`,
 *   `break`, `continue`, a call of type `Nothing`) and one of whose conditions is such a negative test, so only the paths that found it false go on.
 * A stable value never changes, so a fact holds in every lambda and local function inside the region too; it does not enter a class declaration.
 * Everything else (a `var`, a property, a test stored in a variable of the user's, loops, `as?`, `as T?`, generic targets) is not proven and keeps the checked
 * cast; a test that a lowering stored in a temporary `val` counts as the test (P-384).
 *
 * Stateless: [find] keeps its state in locals.
 */
object GuaranteedCasts {
    fun find(file: IrFile): Set<IrTypeOperatorCall> {
        val assigned: MutableSet<IrValueSymbol> = Collections.newSetFromMap(IdentityHashMap())
        file.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSetValue(expression: IrSetValue) {
                if ((expression.symbol.owner as? IrVariable)?.settledBeforeReads != true) assigned += expression.symbol
                super.visitSetValue(expression)
            }
        })
        val out: MutableSet<IrTypeOperatorCall> = Collections.newSetFromMap(IdentityHashMap())
        file.accept(Walker(assigned, out), null)
        return out
    }

    /** What is known at a point: `value is cls`, chained to the facts of the enclosing region (persistent, so a branch adds facts without undoing). */
    private class Fact(val value: IrValueSymbol, val cls: IrClass, val next: Fact?)

    private class Walker(private val assigned: Set<IrValueSymbol>, private val out: MutableSet<IrTypeOperatorCall>) : IrVisitor<Unit, Fact?>() {
        override fun visitElement(element: IrElement, data: Fact?) = element.acceptChildren(this, data)

        // a class has its own `this` and runs its code at other times: no fact of the enclosing function goes in
        override fun visitClass(declaration: IrClass, data: Fact?) = declaration.acceptChildren(this, null)

        override fun visitBlockBody(body: IrBlockBody, data: Fact?) = statements(body.statements, data)

        override fun visitContainerExpression(expression: IrContainerExpression, data: Fact?) = statements(expression.statements, data)

        override fun visitWhen(expression: IrWhen, data: Fact?) {
            var facts = data
            for (b in expression.branches) {
                b.condition.accept(this, facts)
                b.result.accept(this, whenTrue(b.condition, facts))
                facts = whenFalse(b.condition, facts)
            }
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall, data: Fact?) {
            expression.acceptChildren(this, data)
            if (expression.operator != IrTypeOperator.CAST || expression.typeOperand.isMarkedNullable()) return
            val target = plainClass(expression.typeOperand) ?: return
            if (target.typeParameters.isNotEmpty()) return
            val value = stable(expression.argument as? IrGetValue ?: return) ?: return
            var f = data
            while (f != null) {
                if (f.value == value && isSubclass(f.cls, target)) { out += expression; return }
                f = f.next
            }
        }

        private fun statements(list: List<IrStatement>, data: Fact?) {
            var facts = data
            for (s in list) {
                s.accept(this, facts)
                facts = after(s, facts)
            }
        }

        /** The facts after the statement [s]: those of a `when` whose branches other than `else` all leave (a guard) are the falsity of its conditions. */
        private fun after(s: IrStatement, facts: Fact?): Fact? {
            if (s !is IrWhen || s.origin == IrStatementOrigin.ANDAND || s.origin == IrStatementOrigin.OROR) return facts
            if (s.branches.any { !isElse(it.condition) && !leaves(it.result) }) return facts
            var f = facts
            for (b in s.branches) if (!isElse(b.condition)) f = whenFalse(b.condition, f)
            return f
        }

        private fun isElse(c: IrExpression): Boolean = c is IrConst && c.value == true

        /** True when [e] never completes normally: control leaves the enclosing statement list (or the program stops). */
        private fun leaves(e: IrExpression): Boolean = when {
            e is IrReturn || e is IrThrow || e is IrBreakContinue -> true
            // a `return` to a returnable block completes that block: only a block that is no return target is looked into
            e is IrReturnableBlock -> false
            e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::leaves) == true
            else -> e.type.isNothing()
        }

        /** [facts] and what [c] being true proves. */
        private fun whenTrue(c: IrExpression, facts: Fact?): Fact? {
            test(c, IrTypeOperator.INSTANCEOF)?.let { (v, cls) -> return Fact(v, cls, facts) }
            not(c)?.let { return whenFalse(it, facts) }
            val w = c as? IrWhen ?: return facts
            // `a && b` is `when { a -> b; else -> false }`: both are true
            if (w.origin == IrStatementOrigin.ANDAND && w.branches.size == 2 && isElse(w.branches[1].condition)) return whenTrue(w.branches[0].result, whenTrue(w.branches[0].condition, facts))
            return facts
        }

        /** [facts] and what [c] being false proves. */
        private fun whenFalse(c: IrExpression, facts: Fact?): Fact? {
            test(c, IrTypeOperator.NOT_INSTANCEOF)?.let { (v, cls) -> return Fact(v, cls, facts) }
            not(c)?.let { return whenTrue(it, facts) }
            val w = c as? IrWhen ?: return facts
            // `a || b` is `when { a -> true; else -> b }`: both are false
            if (w.origin == IrStatementOrigin.OROR && w.branches.size == 2 && isElse(w.branches[1].condition)) return whenFalse(w.branches[1].result, whenFalse(w.branches[0].condition, facts))
            return facts
        }

        /**
         * `x is S` ([op] INSTANCEOF) or `x !is S` (NOT_INSTANCEOF) of a stable value and a non-null class `S`: the value and `S`. P-384: also the read of a compiler
         * temporary `val` whose initializer is such a test (ExpressionToStatementLowering moves an interface test into one, `val _t1 = x is S` before `if (!_t1)`):
         * the temporary and the stable value cannot change, so it still holds the test's answer.
         */
        private fun test(c: IrExpression, op: IrTypeOperator): Pair<IrValueSymbol, IrClass>? {
            val t = c as? IrTypeOperatorCall ?: storedTest(c) ?: return null
            if (t.operator != op || t.typeOperand.isMarkedNullable()) return null
            val cls = plainClass(t.typeOperand) ?: return null
            var arg = t.argument
            while (arg is IrTypeOperatorCall && arg.operator == IrTypeOperator.IMPLICIT_CAST) arg = arg.argument
            val v = stable(arg as? IrGetValue ?: return null) ?: return null
            return v to cls
        }

        /** P-384: the test that the temporary `val` read by [c] holds, or null (a user's `val b = x is S` is not looked into, see the class comment). */
        private fun storedTest(c: IrExpression): IrTypeOperatorCall? {
            val v = (c as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
            if (v.isVar || v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.symbol in assigned) return null
            return v.initializer as? IrTypeOperatorCall
        }

        /** The operand of `!c` (`Boolean.not`), or null. */
        private fun not(c: IrExpression): IrExpression? {
            val call = c as? IrCall ?: return null
            val f = call.symbol.owner
            if (f.name.asString() != "not" || call.arguments.size != 1) return null
            if ((f.parent as? IrClass)?.kotlinFqName?.asString() != "kotlin.Boolean") return null
            return call.arguments[0]
        }

        /** The value [g] reads when it is stable (see the class comment), through `val y = x` aliases; null otherwise. */
        private fun stable(g: IrGetValue): IrValueSymbol? {
            var s = g.symbol
            repeat(32) {
                if (s in assigned) return null
                when (val o = s.owner) {
                    is IrValueParameter -> return s.takeIf { o.kind == IrParameterKind.Regular }
                    is IrVariable -> {
                        if (!o.neverChanges) return null
                        if (o.isVar) return s // its initializer is only the left side of an elvis
                        val init = o.initializer as? IrGetValue ?: return s
                        if (init.symbol in assigned || init.symbol.owner.let { it is IrVariable && it.isVar || it is IrValueParameter && it.kind != IrParameterKind.Regular }) return s
                        s = init.symbol
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun plainClass(t: IrType): IrClass? = ((t as? IrSimpleType)?.classifier as? IrClassSymbol)?.takeIf { it.isBound }?.owner

        private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean =
            c == ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }
    }
}
