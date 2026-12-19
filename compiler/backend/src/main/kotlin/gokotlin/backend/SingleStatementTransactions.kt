package gokotlin.backend

import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-407: a warning for a `transaction { }` / `readTransaction { }` of `gokotlin.sql` whose block provably runs exactly one SQL statement. A single statement is atomic on its own, so
 * the transaction adds a `BEGIN` and a `COMMIT` and nothing else; the warning says so and the build goes on. The transaction is never rewritten or removed (P-398: that is not
 * semantics-preserving in general, the owner decides).
 *
 * The block "provably runs one statement" when all of these hold, else there is no warning (a missed warning is fine, a false one is not):
 * - the block argument is a lambda written at the call (`IrFunctionExpression`), not a function value;
 * - its body is one statement: the call itself, `return` of it, or the call followed by `return Unit` (an implicit coercion to `Unit` or an implicit cast around it is looked through);
 * - that call is one of the statement functions of a `Tx` ([STATEMENT_DSL]: the `gokotlin.sql` extensions `queryAll`, `queryFirst`, `queryFirstOrNull`, `forEachRow`, `queryValue`,
 *   `queryValueOrNull`, each one query whose rows are read and closed inside the call; [STATEMENT_GO]: Go's `Tx.Exec` / `Tx.ExecContext`, also as their `Result` twins), with the block's
 *   `Tx` receiver as its receiver. Go's `Tx.Query` / `QueryRow` are not: their rows outlive the call;
 * - the block's `Tx` is read exactly once in the whole lambda, by that call: no argument, row lambda, nested lambda, local function or class can reach the transaction, so no other
 *   statement runs in it (a helper that receives the `Tx`, a `Queries(this)` wrapper, a second call all read it again);
 * - the SQL text is a constant string (a literal or a `const val`) without a `;` before its end: `exec("INSERT ...; INSERT ...")` runs several statements (the SQLite drivers do),
 *   and a computed text is not known.
 * Statements on the `DB` inside the block are not part of the transaction and do not count.
 *
 * It runs on the IR of the program's files before any lowering, like [KeyValuePairs]: the block is still the lambda argument of the call (the inliner would splice it in), and a
 * transaction in an `inline` function is reported once, at the function. The position is the `transaction` call; the message names the receiver of the transaction (`DB` or `Conn`).
 */
object SingleStatementTransactions {
    private const val SQL_PACKAGE = "gokotlin.sql"
    private val TRANSACTIONS = setOf("transaction", "readTransaction")
    private val STATEMENT_DSL = setOf("queryAll", "queryFirst", "queryFirstOrNull", "forEachRow", "queryValue", "queryValueOrNull")
    private val STATEMENT_GO = setOf("Exec", "ExecContext")

    fun check(files: List<IrFile>, diagnostics: GoktDiagnostics) {
        for (file in files) file.acceptChildrenVoid(Scanner(file, diagnostics))
    }

    private class Scanner(private val file: IrFile, private val diagnostics: GoktDiagnostics) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitCall(expression: IrCall) {
            singleStatementOn(expression)?.let { on ->
                val fe = file.fileEntry
                diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(expression.startOffset) + 1, fe.getColumnNumber(expression.startOffset) + 1,
                    "this transaction runs a single statement; a single statement is atomic on its own: call it on the $on, or keep the transaction for consistency with the surrounding code",
                    warning = true))
            }
            super.visitCall(expression)
        }
    }

    /** `DB` or `Conn` when [c] is a `gokotlin.sql` transaction whose block runs exactly one statement, else null. */
    private fun singleStatementOn(c: IrCall): String? {
        val callee = c.symbol.owner
        if (callee.name.asString() !in TRANSACTIONS || packageOf(callee) != SQL_PACKAGE) return null
        val receiver = callee.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver } ?: return null
        val on = when (receiver.type.classFqName?.asString()) {
            "go.database.sql.DB" -> "DB"
            "go.database.sql.Conn" -> "Conn"
            else -> return null
        }
        val blockIndex = callee.parameters.indexOfLast { it.kind == IrParameterKind.Regular }
        val lambda = (c.arguments.getOrNull(blockIndex) as? IrFunctionExpression)?.function ?: return null
        val tx = lambda.parameters.singleOrNull { it.kind == IrParameterKind.ExtensionReceiver } ?: return null
        if (!isTx(tx.type.classFqName?.asString())) return null
        val statement = soleCall(lambda) ?: return null
        if (!isStatementOn(statement, tx)) return null
        if (reads(lambda, tx) != 1) return null
        return on
    }

    /** The one call that the body of [lambda] consists of, or null. */
    private fun soleCall(lambda: IrSimpleFunction): IrCall? {
        val body = lambda.body
        val statements: List<IrStatement> = when (body) {
            is IrBlockBody -> body.statements
            is IrExpressionBody -> listOf(body.expression)
            else -> return null
        }
        val first = when (statements.size) {
            1 -> statements[0]
            // the call, then `return Unit`: a block whose type is Unit
            2 -> statements[0].takeIf { isReturnOfUnit(statements[1], lambda) } ?: return null
            else -> return null
        }
        var e: IrStatement = first
        if (e is IrReturn) {
            if (e.returnTargetSymbol != lambda.symbol) return null
            e = e.value
        }
        while (e is IrTypeOperatorCall && (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT || e.operator == IrTypeOperator.IMPLICIT_CAST)) e = e.argument
        return e as? IrCall
    }

    private fun isReturnOfUnit(s: IrStatement, lambda: IrSimpleFunction): Boolean =
        s is IrReturn && s.returnTargetSymbol == lambda.symbol && s.value.let { it is IrGetObjectValue && it.type.isUnit() }

    /** [c] runs one statement on [tx]: a statement function of `Tx` whose receiver is the read of [tx], with a constant single-statement SQL text. */
    private fun isStatementOn(c: IrCall, tx: IrValueParameter): Boolean {
        val f = c.symbol.owner.let { if (it.isFakeOverride) it.resolveFakeOverride() ?: it else it }
        val receiverKind = when {
            f.name.asString() in STATEMENT_DSL && packageOf(f) == SQL_PACKAGE -> IrParameterKind.ExtensionReceiver
            isGoTxStatement(f) -> IrParameterKind.DispatchReceiver
            else -> return false
        }
        val params = c.symbol.owner.parameters
        val receiverIndex = params.indexOfFirst { it.kind == receiverKind }
        if (receiverIndex < 0 || !isTx(params[receiverIndex].type.classFqName?.asString())) return false
        val receiverArg = c.arguments.getOrNull(receiverIndex)
        if (receiverArg !is IrGetValue || receiverArg.symbol != tx.symbol) return false
        // the SQL text: the first regular `String` parameter (after a `Context`)
        val sqlIndex = params.indexOfFirst { it.kind == IrParameterKind.Regular && it.type.isString() }
        if (sqlIndex < 0) return false
        val sql = constantString(c.arguments.getOrNull(sqlIndex)) ?: return false
        return isOneStatement(sql)
    }

    private fun isGoTxStatement(f: IrSimpleFunction): Boolean {
        if (f.dispatchReceiverParameter == null) return false
        val stub = GoStub.ofFunction(f) ?: return false
        val owner = (f.parent as? IrClass)?.let { GoStub.of(it) } ?: return false
        return owner.pkg == "database/sql" && owner.name == "Tx" && stub.name in STATEMENT_GO
    }

    private fun isTx(fq: String?): Boolean = fq == "go.database.sql.Tx"

    private fun packageOf(f: IrSimpleFunction): String? = (f.parent as? IrPackageFragment)?.packageFqName?.asString()

    /** The value of a string literal or of a read of a `const val` that holds one, else null. */
    private fun constantString(e: IrExpression?): String? {
        if (e is IrConst) return e.value as? String
        if (e is IrCall) {
            val property = e.symbol.owner.correspondingPropertySymbol?.owner ?: return null
            if (!property.isConst) return null
            return (property.backingField?.initializer?.expression as? IrConst)?.value as? String
        }
        return null
    }

    /** No `;` before the end of [sql] (trailing `;` and white space are one statement): a `;` anywhere else may start a second statement, also inside a comment or a quote. */
    fun isOneStatement(sql: String): Boolean {
        val text = sql.trimEnd { it.isWhitespace() || it == ';' }
        return text.isNotBlank() && ';' !in text
    }

    /** How often [lambda] reads [p], in its whole body (nested lambdas, local functions and classes included). */
    private fun reads(lambda: IrSimpleFunction, p: IrValueParameter): Int {
        var n = 0
        lambda.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol == p.symbol) n++
                super.visitGetValue(expression)
            }
        })
        return n
    }
}
