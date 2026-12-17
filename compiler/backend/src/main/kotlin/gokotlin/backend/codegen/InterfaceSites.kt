package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * P-377 (Q880): the type tests and casts to an interface of Go that are the type assertion of their site. `rt.Is[I]` / `rt.As[I]` / `rt.AsOrNil[I]` are inlined
 * (P-369), but instantiated with an interface they assert through the dictionary of the generic function (`runtime.assertE2I2`, no cache); `_, ok := x.(I)` at
 * the site has Go's per-site cache. Go writes that assertion only as a statement (an `if` init, a declaration), so [gokotlin.backend.lower.ExpressionToStatementLowering] puts a
 * candidate that is part of a larger expression into a temporary of its own (`val _t1 = x as I`), and IrToGo declares a variable, or the `if`, by the assertion.
 *
 * IR only (the lowering runs before TypeMapper knows the classes of the program): a candidate is `x is I`, `x !is I`, `x as I` or `x as? I` where
 * - `I` is a non-null, non-generic interface or open / abstract / sealed class of the program (a Go interface, ADR-0002), or a non-generic Go interface of a binding stub;
 * - `x` is a value whose Go type is an interface: a read of a local or a regular parameter, a call or a field read, typed `Any` / `Any?` (Go's `any`) or an
 *   interface of the same kind of which `I` is a proper subtype (Go rejects an assertion that no type can pass, as between interfaces with conflicting methods).
 * IrToGo checks the Go it made (the inlined rt helper of the interface) before it writes the assertion; anything else keeps its form.
 */
object InterfaceSites {
    fun candidate(e: IrTypeOperatorCall): Boolean {
        when (e.operator) {
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST -> {}
            else -> return false
        }
        if (e.typeOperand.isMarkedNullable()) return false
        val target = ifaceClass(e.typeOperand) ?: return false
        if (!goInterfaceValue(e.argument)) return false
        val operand = e.argument.type
        if (operand.classFqName?.asString() == "kotlin.Any") return true
        val from = ifaceClass(operand.makeNotNull()) ?: return false
        return from != target && isSubclass(target, from)
    }

    /** A test (`is`, `!is`) among the [candidate]s: no effect, cannot throw. */
    fun isTest(e: IrTypeOperatorCall): Boolean = e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF

    /** The operand kinds whose Go value has the Go type of their Kotlin type (an implicit cast may stand for a value of another Go type). */
    private fun goInterfaceValue(x: IrExpression): Boolean = when (x) {
        is IrGetValue -> when (val v = x.symbol.owner) {
            is IrVariable -> !v.isLateinit
            is IrValueParameter -> v.kind == IrParameterKind.Regular
            else -> false
        }
        is IrCall, is IrGetField -> true
        else -> false
    }

    /** The class of [t] when it is a Go interface of the program or of a Go binding stub, without type arguments; null otherwise. */
    private fun ifaceClass(t: IrType): IrClass? {
        val s = t as? IrSimpleType ?: return null
        if (s.arguments.isNotEmpty()) return null
        val c = s.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (c.typeParameters.isNotEmpty() || c.isValue || c.isInner || c.isExpect) return null
        if (GoStub.isStubClass(c)) return c.takeIf { GoStub.isInterface(it) }
        if (c.isExternal) return null
        val fq = c.kotlinFqName.asString()
        if (fq.startsWith("kotlin.") || fq.startsWith("kotlinx.")) return null
        return c.takeIf { it.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(it) }
    }

    private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean =
        c == ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }
}
