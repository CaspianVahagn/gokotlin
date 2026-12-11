package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * The calls that make a Go `select` (S5-06, P-99): `select { }` of package `kotlin` and its cases, the members of `kotlin.SelectScope` and the `SelectScope`
 * extensions `onDone` / `onAfter` / `onTick` of `gokotlin.concurrent`. Shared by the expression lowering, which evaluates the arguments of the cases before
 * the `select` (P-232), and IrToGo, which reads the block in place.
 */
object SelectCalls {
    /** `select { … }` of package `kotlin`. */
    fun isSelect(c: IrCall): Boolean {
        val callee = c.symbol.owner
        return callee.name.asString() == "select" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"
    }

    /** The name of a case function of `gokotlin.concurrent` (P-99, ADR-0039), null for any other function. */
    fun caseExtension(f: IrSimpleFunction): String? {
        if ((f.parent as? IrPackageFragment)?.packageFqName?.asString() != "gokotlin.concurrent") return null
        val name = f.name.asString()
        if (name != "onDone" && name != "onAfter" && name != "onTick") return null
        val receiver = f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classFqName?.asString()
        return name.takeIf { receiver == "kotlin.SelectScope" }
    }

    /** A member of `SelectScope` or one of the case functions of `gokotlin.concurrent`. */
    fun isCaseFunction(f: IrSimpleFunction): Boolean = (f.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.SelectScope" || caseExtension(f) != null

    /**
     * The case call that the statement [s] of a `select` block is (also when its `Unit` is dropped), on the block's receiver [scope]; null for any other statement.
     * Its arguments between the receiver and the case's block are the values that the Go `select` evaluates when it is reached.
     */
    fun caseCall(s: IrStatement, scope: IrValueSymbol?): IrCall? {
        val call = (s as? IrCall) ?: ((s as? IrTypeOperatorCall)?.takeIf { it.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT }?.argument as? IrCall) ?: return null
        return call.takeIf { isCaseFunction(it.symbol.owner) && (it.arguments.firstOrNull() as? IrGetValue)?.symbol == scope }
    }
}
