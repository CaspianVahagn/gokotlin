package gokotlin.backend

import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-418 (Q775): a warning for `val n = flag.int("n", 0, "")!!` that is followed by `flag.parse()` in the same body. `flag.int` returns the Go `*int` (`Int?`), and `!!`
 * dereferences it at once, so the value is read before the arguments are parsed and the parsed value is lost. The fix is to keep the `Int?` and apply `!!` after `parse()`.
 * Like [SingleStatementTransactions] it only reports and never rewrites; a missed warning is fine, a false one is not, so it only sees straight-line code:
 * - the statements of one function body (a lambda body is a body of its own), not those of a branch, a loop or a nested block;
 * - a `val` / `var` whose initializer is `!!` of a call of a pointer-returning function of Go's `flag` (a package function, or a member of a `FlagSet` read from a local), or `!!` of a
 *   local `val` that the same body initialised with such a call; a `!!` anywhere else (an argument, a branch, a lambda) is not seen;
 * - a later statement of the same body that is a call of `Parse` of the same set: the package `flag.parse()` for the package functions, `fs.parse(args)` on the same local `fs`.
 * `flag.intVar` writes through a pointer and returns nothing, so it never matches.
 */
object FlagDerefBeforeParse {
    private const val FLAG_PACKAGE = "flag"

    /** The set a call works on: the package-level `CommandLine` (null receiver), or the local that holds the `FlagSet`. */
    private data class SetKey(val local: IrValueDeclaration?)

    fun check(files: List<IrFile>, diagnostics: GoktDiagnostics) {
        for (file in files) file.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitBlockBody(body: IrBlockBody) {
                checkBody(file, body, diagnostics)
                super.visitBlockBody(body)
            }
        })
    }

    private fun checkBody(file: IrFile, body: IrBlockBody, diagnostics: GoktDiagnostics) {
        // locals that hold the pointer of a flag, and the dereferences waiting for a `parse()` of their set
        val pointers = HashMap<IrValueDeclaration, SetKey>()
        val pending = ArrayList<Pair<SetKey, IrExpression>>()
        for (s in body.statements) {
            if (s is IrVariable) {
                val init = s.initializer?.let(::strip)
                if (init is IrCall) {
                    val key = pointerCall(init)
                    if (key != null && !s.isVar) pointers[s] = key
                }
                notNullOperand(init)?.let { operand ->
                    val key = pointerCall(strip(operand)) ?: (strip(operand) as? IrGetValue)?.let { pointers[it.symbol.owner] }
                    if (key != null) pending.add(key to init!!)
                }
            } else {
                val call = strip(s as? IrExpression ?: continue) as? IrCall ?: continue
                val key = parseOf(call) ?: continue
                val hit = pending.filter { it.first == key }
                pending.removeAll(hit)
                for ((_, deref) in hit) {
                    val fe = file.fileEntry
                    diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(deref.startOffset) + 1, fe.getColumnNumber(deref.startOffset) + 1,
                        "this reads the flag before flag.parse(): keep the Int? and apply !! after parse()", warning = true))
                }
            }
        }
    }

    private fun strip(e: IrExpression): IrExpression {
        var x = e
        while (x is IrTypeOperatorCall && (x.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT || x.operator == IrTypeOperator.IMPLICIT_CAST)) x = x.argument
        return x
    }

    /** The operand of `!!` when [e] is one, else null. */
    private fun notNullOperand(e: IrExpression?): IrExpression? {
        if (e !is IrCall) return null
        val f = e.symbol.owner
        if (f.name.asString() != "CHECK_NOT_NULL" || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.internal.ir") return null
        return e.arguments.firstOrNull()
    }

    private fun stubOf(c: IrCall): Pair<IrSimpleFunction, GoStub>? {
        val f = c.symbol.owner.let { if (it.isFakeOverride) it.resolveFakeOverride() ?: it else it }
        val stub = GoStub.ofFunction(f) ?: return null
        val pkg = GoStub.packageOf(f)
        if (pkg != FLAG_PACKAGE) return null
        return f to stub
    }

    /** The set when [c] is a call of a pointer-returning function of `flag` or of a `FlagSet` read from a local, else null. */
    private fun pointerCall(c: IrExpression): SetKey? {
        if (c !is IrCall) return null
        val (f, stub) = stubOf(c) ?: return null
        if (stub.name !in POINTERS) return null
        val type = f.returnType
        if (!type.isMarkedNullable() || type.isUnit()) return null
        return keyOf(c, f)
    }

    private fun parseOf(c: IrCall): SetKey? {
        val (f, stub) = stubOf(c) ?: return null
        if (stub.name != "Parse") return null
        return keyOf(c, f)
    }

    /** `SetKey(null)` for a package function, the local for a member of a `FlagSet` called on a local, else null (unknown set). */
    private fun keyOf(c: IrCall, f: IrSimpleFunction): SetKey? {
        if (f.dispatchReceiverParameter == null) return SetKey(null)
        if ((f.parent as? IrClass)?.let { GoStub.of(it) }?.name != "FlagSet") return null
        val receiver = c.dispatchReceiver as? IrGetValue ?: return null
        return SetKey(receiver.symbol.owner)
    }

    private val POINTERS = setOf("Int", "Int64", "Uint", "Uint64", "String", "Bool", "Float64", "Duration")
}
