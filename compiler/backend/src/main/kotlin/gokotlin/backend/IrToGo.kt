package gokotlin.backend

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
                is IrSetValue -> expr(e.value)?.let { v -> ident(e, e.symbol.owner.name.asString())?.let { n -> out += Assign(listOf(Ident(n)), "=", listOf(v), p) } }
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

        private fun variable(v: IrVariable, out: MutableList<GoStmt>) {
            val name = ident(v, v.name.asString()) ?: return
            val type = goType(v, v.type) ?: return
            val init = v.initializer?.let { expr(it) ?: return }
            val p = pos(v)
            val natural = init != null && TypeMapper.fqName(v.type) in TypeMapper.CONST_DEFAULTS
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
            return cond?.let { For(cond = it, body = body, pos = pos(w)) }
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
                is Double ->
                    if (v.isNaN() || v.isInfinite()) { unsupported(c, "non-finite Double constant"); null }
                    else if (v < 0 || (v == 0.0 && 1 / v < 0)) Unary("-", BasicLit(LitKind.FLOAT, (-v).toString(), p), p)
                    else BasicLit(LitKind.FLOAT, v.toString(), p)
                else -> { unsupported(c, "constant of type ${TypeMapper.describe(c.type)}"); null }
            }
        }

        private fun number(v: Long, p: SourcePos?): GoExpr =
            if (v < 0) Unary("-", BasicLit(LitKind.INT, (if (v == Long.MIN_VALUE) "9223372036854775808" else (-v).toString()), p), p) else BasicLit.int(v, p)

        private fun call(c: IrCall): GoExpr? {
            val callee = c.symbol.owner
            val p = pos(c)
            val args = c.arguments
            return when (val kind = Builtins.classify(callee, args.size)) {
                is CalleeKind.Operator -> operator(c, kind, p)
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

        /** An argument for a parameter of type `Any?`: an untyped Go constant would default to `int`, so wrap other numeric types. */
        private fun argFor(a: IrExpression, param: IrType?): GoExpr? {
            val g = expr(a) ?: return null
            if (a is IrConst && TypeMapper.fqName(a.type) !in TypeMapper.CONST_DEFAULTS) {
                val t = TypeMapper.map(a.type) ?: return g
                return Conversion(t, g, pos(a))
            }
            return g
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
            if (types[0] != types[1] || !Builtins.isComparable(types[0])) {
                unsupported(c, "operator ${c.symbol.owner.name} on ${args.joinToString { TypeMapper.describe(it.type) }} (conversions are S1-01)"); return null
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
