package gokotlin.backend

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-516 (ADR-0061): a warning for a byte position given to `take` / `drop` / `takeLast` / `dropLast` of a `String`, which count characters: the argument is directly
 * `indexOf` (or `lastIndexOf`, `indexOfFirst`, ...), `length` or `lastIndex` of a `String`, also plus or minus a constant. A value that went through a variable is
 * not found. Like [KeyValuePairs] it runs on the IR of the program's files before any lowering, reports and never rewrites.
 */
object CharCountArguments {
    private val FORMS = mapOf("take" to "substring(0, n)", "drop" to "substring(n)", "takeLast" to "substring(length - n)", "dropLast" to "substring(0, length - n)")
    private val INDEX_CALLS = setOf("indexOf", "lastIndexOf", "indexOfFirst", "indexOfLast", "indexOfAny", "lastIndexOfAny")

    fun check(files: List<IrFile>, diagnostics: GoktDiagnostics) {
        for (file in files) file.acceptChildrenVoid(Scanner(file, diagnostics))
    }

    private class Scanner(private val file: IrFile, private val diagnostics: GoktDiagnostics) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitCall(expression: IrCall) {
            val name = expression.symbol.owner.name.asString()
            val form = FORMS[name]
            if (form != null && ofString(expression.symbol.owner)) {
                expression.arguments.getOrNull(1)?.let(::byteCount)?.let { counted ->
                    val fe = file.fileEntry
                    diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(expression.startOffset) + 1, fe.getColumnNumber(expression.startOffset) + 1,
                        "$name counts characters, `$counted` counts bytes: use $form", warning = true))
                }
            }
            super.visitCall(expression)
        }
    }

    /** True for a function of the `String` of the stdlib: its member or an extension of `kotlin.text`. */
    private fun ofString(f: IrSimpleFunction): Boolean {
        val property = f.correspondingPropertySymbol?.owner
        val receiver = f.parameters.firstOrNull { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver } ?: return false
        val name = (property ?: f).fqNameWhenAvailable?.asString() ?: return false
        return receiver.type.classFqName?.asString() == "kotlin.String" && name.startsWith("kotlin.")
    }

    /** The name of the byte count that [e] is (`indexOf`, `length`, `lastIndex`, also plus or minus a constant), or null. */
    private fun byteCount(e: IrExpression): String? {
        if (e !is IrCall) return null
        val f = e.symbol.owner
        val property = f.correspondingPropertySymbol?.owner?.name?.asString()
        val name = property ?: f.name.asString()
        if ((name == "length" || name == "lastIndex" || property == null && name in INDEX_CALLS) && ofString(f)) return name
        if ((name == "plus" || name == "minus") && e.arguments.size == 2 && f.parameters.firstOrNull()?.type?.classFqName?.asString() == "kotlin.Int") {
            val (left, right) = e.arguments[0] to e.arguments[1]
            if (right is IrConst) return left?.let(::byteCount)
            if (left is IrConst && name == "plus") return right?.let(::byteCount)
        }
        return null
    }
}
