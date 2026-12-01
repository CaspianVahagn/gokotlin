package gokotlin.backend

import gokotlin.backend.codegen.GoTyping
import gokotlin.backend.codegen.OpResult
import gokotlin.backend.codegen.Operand
import gokotlin.backend.codegen.Operators
import gokotlin.goast.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.fileOrNull

/**
 * IR -> Go AST for the S0-05 subset: top-level functions, locals, arithmetic and comparisons, `if` / `while` as
 * statements, calls, literals. Everything else produces an "unsupported: ..." [GoktDiagnostic] and generation
 * continues, so one run lists every problem.
 *
 * Package: all user files go into Go package `main` for now; package naming and several packages are S1-10 / S8-01.
 */
class IrToGo(private val diagnostics: GoktDiagnostics) {
    /** One [GoFile] per user [IrFile], in the given order. */
    fun generate(userFiles: List<IrFile>): List<GoFile> {
        val users = userFiles.toSet()
        return userFiles.map { FileGen(it, users).generate() }
    }

    private companion object {
        val INCDEC = setOf(IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.PREFIX_DECR, IrStatementOrigin.POSTFIX_INCR, IrStatementOrigin.POSTFIX_DECR)
        val COMPOUND: Map<IrStatementOrigin, String> = linkedMapOf(
            IrStatementOrigin.PLUSEQ to "+", IrStatementOrigin.MINUSEQ to "-", IrStatementOrigin.MULTEQ to "*",
            IrStatementOrigin.DIVEQ to "/", IrStatementOrigin.PERCEQ to "%",
        )
    }

    private inner class FileGen(private val file: IrFile, private val userFiles: Set<IrFile>) {
        private val imports = ImportRegistry()
        private var currentFn: IrSimpleFunction? = null
        private val loops = ArrayList<IrLoop>()

        fun generate(): GoFile {
            val decls = ArrayList<GoDecl>()
            for (d in file.declarations) {
                if (d is IrSimpleFunction) function(d)?.let { decls += it }
                else unsupported(d, "declaration ${d.javaClass.simpleName.removePrefix("Ir").removeSuffix("Impl")}")
            }
            return GoFile("main", imports.toImports(), decls, SourcePos(file.fileEntry.name, 1, 1))
        }

        // ------------------------------------------------------------ positions and diagnostics

        private fun pos(e: IrElement): SourcePos? {
            if (e.startOffset < 0) return null
            val fe = file.fileEntry
            return SourcePos(fe.name, fe.getLineNumber(e.startOffset) + 1, fe.getColumnNumber(e.startOffset) + 1)
        }

        private fun unsupported(e: IrElement, what: String) {
            val p = pos(e)
            diagnostics.report(GoktDiagnostic(file.fileEntry.name, p?.line ?: 0, p?.col ?: 0, "unsupported: $what"))
        }

        /** A name safe to put in the Go AST; Go keywords and invalid names are reported (escaping is S1-10). */
        private fun ident(e: IrElement, name: String): String? =
            if (GoNames.isValidIdentifier(name) && name !in GoNames.KEYWORDS) name
            else { unsupported(e, "name '$name' is not a valid Go identifier (escaping is S1-10)"); null }

        private fun goType(e: IrElement, t: IrType): GoType? =
            TypeMapper.map(t) ?: run { unsupported(e, "type ${TypeMapper.describe(t)}"); null }

        // ------------------------------------------------------------ declarations

        private fun function(f: IrSimpleFunction): FuncDecl? {
            val name = ident(f, f.name.asString())
            val body = f.body
            if (f.typeParameters.isNotEmpty() || f.dispatchReceiverParameter != null || f.parameters.any { it.kind != IrParameterKind.Regular }) {
                unsupported(f, "function shape of ${f.name} (receivers and generics)"); return null
            }
            val params = f.parameters.map { p -> Param(ident(p, p.name.asString()) ?: "_", goType(p, p.type) ?: GoType.Any()) }
            val results = if (TypeMapper.isUnit(f.returnType)) emptyList() else listOf(Param(null, goType(f, f.returnType) ?: GoType.Any()))
            if (body !is IrBlockBody) { unsupported(f, "function ${f.name} without a block body"); return null }
            currentFn = f
            val stmts = ArrayList<GoStmt>()
            body.statements.forEach { statement(it, stmts) }
            currentFn = null
            if (name == null) return null
            return FuncDecl(null, name, sig = Signature(params, results), body = Block(stmts, pos(f)), pos = pos(f))
        }

        // ------------------------------------------------------------ statements

        private fun block(body: IrElement): Block {
            val out = ArrayList<GoStmt>()
            if (body is IrContainerExpression) body.statements.forEach { statement(it, out) } else statement(body, out)
            return Block(out, pos(body))
        }

        private fun statement(e: IrElement, out: MutableList<GoStmt>) {
            val p = pos(e)
            when (e) {
                is IrVariable -> variable(e, out)
                is IrSetValue -> setValue(e)?.let { out += it }
                is IrReturn -> out += ret(e)
                is IrWhen -> whenStmt(e)?.let { out += it }
                is IrWhileLoop -> whileLoop(e)?.let { out += it }
                is IrBreak -> if (loops.lastOrNull() === e.loop && e.label == null) out += Break(null, p) else unsupported(e, "labeled or non-innermost break (S1-04)")
                is IrContinue -> if (loops.lastOrNull() === e.loop && e.label == null) out += Continue(null, p) else unsupported(e, "labeled or non-innermost continue (S1-04)")
                is IrTypeOperatorCall ->
                    if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) statement(e.argument, out) else unsupported(e, "type operator ${e.operator}")
                is IrBlock -> if (e.origin == null) out += block(e) else unsupported(e, "block with origin ${e.origin}")
                is IrCall -> expr(e)?.let { out += ExprStmt(it, p) }
                is IrConst, is IrGetValue -> { /* a value without effect: nothing to emit */ }
                else -> unsupported(e, describe(e))
            }
        }

        /** `x = v`; `x++` / `x--` / `x += v` when the IR is exactly the desugared form of those (readability, same meaning). */
        private fun setValue(e: IrSetValue): GoStmt? {
            val p = pos(e)
            val v = expr(e.value) ?: return null
            val n = ident(e, e.symbol.owner.name.asString()) ?: return null
            val target = Ident(n)
            val rhs = e.value
            val origin = e.origin
            if (origin in INCDEC && rhs is IrCall && (rhs.arguments[0] as? IrGetValue)?.symbol == e.symbol && v is Binary && (v.l as? Ident)?.name == n && v.r is BasicLit) {
                return IncDec(target, inc = v.op == "+", pos = p)
            }
            if (origin in COMPOUND && v is Binary && (v.l as? Ident)?.name == n && v.op == COMPOUND.getValue(origin!!)) {
                return Assign(listOf(target), v.op + "=", listOf(v.r), p)
            }
            return Assign(listOf(target), "=", listOf(v), p)
        }

        private fun variable(v: IrVariable, out: MutableList<GoStmt>) {
            val name = ident(v, v.name.asString()) ?: return
            val type = goType(v, v.type) ?: return
            val init = v.initializer?.let { expr(it) ?: return }
            val p = pos(v)
            // `x := init` keeps the Kotlin type when Go types the initializer the same way: a typed operand, or a constant of a default type
            val natural = init != null && (TypeMapper.fqName(v.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(init))
            out += when {
                init == null -> VarStmt(name, type, null, p)
                natural -> Assign(listOf(Ident(name)), ":=", listOf(init), p)
                else -> VarStmt(name, type, init, p)
            }
        }

        private fun ret(r: IrReturn): GoStmt {
            val v = r.value
            val fn = currentFn
            val unitFn = fn != null && TypeMapper.isUnit(fn.returnType)
            if (unitFn || v.isUnitValue()) return Return(emptyList(), pos(r))
            return Return(listOfNotNull(expr(v)), pos(r))
        }

        private fun IrExpression.isUnitValue(): Boolean =
            this is IrGetObjectValue && TypeMapper.isUnit(type)

        private fun whileLoop(w: IrWhileLoop): GoStmt? {
            val cond = expr(w.condition)
            loops += w
            val body = w.body?.let { block(it) } ?: Block(emptyList())
            loops.removeAt(loops.size - 1)
            // `while (true)` (also what lowered loop conditions become) is Go's bare `for {}`
            return cond?.let { For(cond = if (w.condition.isTrueConst()) null else it, body = body, pos = pos(w)) }
        }

        /** `when` in statement position: an if / else-if / else chain. */
        private fun whenStmt(w: IrWhen): GoStmt? {
            if (w.origin != IrStatementOrigin.IF && w.origin != null && w.origin != IrStatementOrigin.WHEN) {
                unsupported(w, "when with origin ${w.origin}"); return null
            }
            fun chain(i: Int): GoStmt? {
                if (i >= w.branches.size) return null
                val b = w.branches[i]
                if (b is IrElseBranch || b.condition.isTrueConst()) return block(b.result)
                val cond = expr(b.condition)
                val then = block(b.result)
                val els = chain(i + 1)
                return cond?.let { If(cond = it, then = then, els = els as? Block ?: els as? If, pos = pos(b)) }
            }
            return chain(0)
        }

        private fun IrExpression.isTrueConst(): Boolean = this is IrConst && value == true

        // ------------------------------------------------------------ expressions

        private fun expr(e: IrExpression): GoExpr? {
            val p = pos(e)
            return when (e) {
                is IrConst -> const(e)
                is IrGetValue -> ident(e, e.symbol.owner.name.asString())?.let { Ident(it, p) }
                is IrCall -> call(e)
                is IrWhen -> logical(e)
                is IrTypeOperatorCall ->
                    if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) expr(e.argument) else { unsupported(e, "type operator ${e.operator}"); null }
                else -> { unsupported(e, describe(e)); null }
            }
        }

        /** `a && b` / `a || b` are `when` with origin ANDAND / OROR in IR. */
        private fun logical(w: IrWhen): GoExpr? {
            val b0 = w.branches.firstOrNull()
            val p = pos(w)
            return when {
                w.origin == IrStatementOrigin.ANDAND && b0 != null -> bin("&&", b0.condition, b0.result, p)
                w.origin == IrStatementOrigin.OROR && b0 != null && w.branches.size == 2 -> bin("||", b0.condition, w.branches[1].result, p)
                else -> { unsupported(w, "when/if as an expression (S1-02)"); null }
            }
        }

        private fun bin(op: String, l: IrExpression, r: IrExpression, p: SourcePos?): GoExpr? {
            val gl = expr(l)
            val gr = expr(r)
            return if (gl != null && gr != null) Binary(op, gl, gr, p) else null
        }

        private fun const(c: IrConst): GoExpr? {
            val p = pos(c)
            val v = c.value
            return when (v) {
                is String -> BasicLit.string(v, p)
                is Boolean -> Ident(v.toString(), p)
                is Int -> number(v.toLong(), p)
                is Long -> number(v, p)
                is Byte -> number(v.toLong(), p)
                is Short -> number(v.toLong(), p)
                is Char -> charLit(c, v, p)
                is Double -> floatLit(c, v, p)
                is Float -> floatLit(c, v.toDouble(), p, v.toString())
                else -> { unsupported(c, "constant of type ${TypeMapper.describe(c.type)}"); null }
            }
        }

        private fun floatLit(c: IrConst, v: Double, p: SourcePos?, text: String? = null): GoExpr? =
            if (v.isNaN() || v.isInfinite()) { unsupported(c, "non-finite ${TypeMapper.describe(c.type)} constant"); null }
            else if (v < 0 || (v == 0.0 && 1 / v < 0)) Unary("-", BasicLit(LitKind.FLOAT, text?.removePrefix("-") ?: (-v).toString(), p), p)
            else BasicLit(LitKind.FLOAT, text ?: v.toString(), p)

        private fun charLit(c: IrConst, v: Char, p: SourcePos?): GoExpr? {
            val text = when {
                v == '\'' -> "'\\''"
                v == '\\' -> "'\\\\'"
                v == '\n' -> "'\\n'"
                v == '\r' -> "'\\r'"
                v == '\t' -> "'\\t'"
                v.isSurrogate() -> { unsupported(c, "surrogate Char constant (a Go rune is a whole code point)"); return null }
                v.code < 0x20 || v.code == 0x7f -> "'\\x%02x'".format(v.code)
                v.code < 0x7f -> "'$v'"
                else -> "'\\u%04x'".format(v.code)
            }
            return BasicLit(LitKind.CHAR, text, p)
        }

        private fun number(v: Long, p: SourcePos?): GoExpr =
            if (v < 0) Unary("-", BasicLit(LitKind.INT, (if (v == Long.MIN_VALUE) "9223372036854775808" else (-v).toString()), p), p) else BasicLit.int(v, p)

        private fun call(c: IrCall): GoExpr? {
            val callee = c.symbol.owner
            val p = pos(c)
            val args = c.arguments
            return when (val kind = Builtins.classify(callee, args.size)) {
                is CalleeKind.Operator -> operator(c, kind, p)
                is CalleeKind.Primitive -> primitive(c, kind, p)
                is CalleeKind.GoFunction -> {
                    val qualifier = imports.use(kind.path)
                    val gargs = c.arguments.mapIndexed { i, a -> a?.let { argFor(a, callee.parameters.getOrNull(i)?.type) } ?: return null }
                    Call(Selector(Ident(qualifier), kind.name), gargs, pos = p)
                }
                is CalleeKind.UserFunction -> {
                    val file = callee.fileOrNull
                    if (file == null || file !in userFiles) { unsupported(c, "call to ${callee.name} outside user code"); return null }
                    val name = ident(c, callee.name.asString()) ?: return null
                    val gargs = args.map { a -> a?.let { expr(it) } ?: return null }
                    Call(Ident(name), gargs, pos = p)
                }
                is CalleeKind.Unsupported -> { unsupported(c, kind.what); null }
            }
        }

        /**
         * An argument for a parameter of type `Any?`: an untyped Go constant would default to `int`, so wrap other numeric types.
         * A Char would be boxed as a Go `rune`, which prints as a number: reported until boxing exists (S1-05 / S3).
         */
        private fun argFor(a: IrExpression, param: IrType?): GoExpr? {
            val g = expr(a) ?: return null
            val fq = TypeMapper.fqName(a.type)
            if (fq == "kotlin.Char") { unsupported(a, "Char passed as Any? (a rune would print as a number; boxing is S1-05/S3)"); return null }
            if (fq !in TypeMapper.CONST_DEFAULTS && !GoTyping.isTyped(g)) {
                val t = TypeMapper.map(a.type) ?: return g
                return Conversion(t, g, pos(a))
            }
            return g
        }

        /**
         * `300.toByte()` on a constant: Go rejects `int8(300)` and `int(3.9)` at compile time, Kotlin wraps / truncates, so the
         * value is computed here (Kotlin semantics, `Int` widened to 64 bit per D1) and printed as `int8(44)`.
         */
        private fun foldedConversion(c: IrCall, name: String, p: SourcePos?): GoExpr? {
            val a0 = c.arguments.firstOrNull() as? IrConst ?: return null
            if (TypeMapper.fqName(a0.type) == TypeMapper.fqName(c.type)) return null
            val v = a0.value ?: return null
            val n: Long = when (v) {
                is Byte -> v.toLong(); is Short -> v.toLong(); is Int -> v.toLong(); is Long -> v
                is Char -> v.code.toLong(); is Double -> v.toLong(); is Float -> v.toLong()
                else -> return null
            }
            val folded: Long = when (name) {
                "toByte" -> n.toByte().toLong(); "toShort" -> n.toShort().toLong(); "toInt", "toLong" -> n
                else -> return null
            }
            val type = TypeMapper.map(c.type) ?: return null
            return Conversion(type, number(folded, p), p)
        }

        private fun primitive(c: IrCall, kind: CalleeKind.Primitive, p: SourcePos?): GoExpr? {
            if (c.arguments.size == 1) foldedConversion(c, kind.name, p)?.let { return it }
            val operands = c.arguments.map { a ->
                val g = a?.let { expr(it) } ?: return null
                Operand(g, TypeMapper.fqName(a.type), a is IrConst, a is IrConst || a is IrGetValue)
            }
            return when (val r = Operators.member(kind.owner, kind.name, TypeMapper.fqName(c.type), operands, p, imports)) {
                is OpResult.Ok -> r.expr
                is OpResult.Fail -> { unsupported(c, r.message); null }
            }
        }

        private fun operator(c: IrCall, kind: CalleeKind.Operator, p: SourcePos?): GoExpr? {
            val args = c.arguments.map { it ?: run { unsupported(c, "call without argument"); return null } }
            val types = args.map { TypeMapper.fqName(it.type) }
            if (kind.unary) {
                val x = expr(args[0]) ?: return null
                // `!(a == b)` reads better as `a != b`
                if (kind.op == "!" && x is Binary && x.op == "==") return Binary("!=", x.l, x.r, p)
                return Unary(kind.op, x, p)
            }
            // `a < b` on Char (and mixed numeric types) arrives as `less(a.compareTo(b), 0)`
            val cmp = args[0] as? IrCall
            if (cmp != null && (args[1] as? IrConst)?.value == 0 && cmp.arguments.size == 2) {
                val k = Builtins.classify(cmp.symbol.owner, 2)
                if (k is CalleeKind.Primitive && k.name == "compareTo") {
                    val ops = cmp.arguments.map { a ->
                        val g = a?.let { expr(it) } ?: return null
                        Operand(g, TypeMapper.fqName(a.type), a is IrConst, a is IrConst || a is IrGetValue)
                    }
                    return Operators.compare(kind.op, ops[0], ops[1], p) ?: run { unsupported(c, "comparison of ${ops.joinToString { it.fq ?: "?" }}"); null }
                }
            }
            if (types[0] != types[1] || !Builtins.isComparable(types[0])) {
                unsupported(c, "operator ${c.symbol.owner.name} on ${args.joinToString { TypeMapper.describe(it.type) }}"); return null
            }
            return bin(kind.op, args[0], args[1], p)
        }

        private fun describe(e: IrElement): String {
            val kind = e.javaClass.simpleName.removeSuffix("Impl").removePrefix("Ir")
            val origin = (e as? IrContainerExpression)?.origin ?: (e as? IrWhen)?.origin ?: (e as? IrLoop)?.origin
            return if (origin != null) "$kind (origin $origin)" else kind
        }
    }
}
