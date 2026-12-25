package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.name.Name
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
 *
 * P-488: it runs a second time after [ReturnableBlocks] ([nulls]), where the value of an inlined call is its expression: what `nul(-1)` of `if (i < 0) return null` is,
 * the literal `null`. Go has no type for `nil` on both sides of `==`, nor as the argument that a type parameter is inferred from. This run decides what a literal `null`
 * decides (`== null`, `===`, `is`, and with them `when`, `?.`, `?:`, `while`), keeps what an operand does as statements before, and gives the operand of `!!`, which must
 * fail at run time, a variable of its type. It folds no other comparison.
 */
class InlinedConstantConditions(private val nulls: Boolean = false) : GoktLowering {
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
        module.transformChildrenVoid(Folder(ctx, assigned, nulls))
    }

    private companion object {
        val TEMPORARIES = setOf(IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER)
        val NO_NULL = setOf("String", "Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Float", "Double", "Boolean", "Char").map { "kotlin.$it" }.toSet()
    }

    private class Folder(private val ctx: GoktContext, private val assigned: Set<IrValueSymbol>, private val nulls: Boolean) : IrElementTransformerVoid() {
        /** The function or property initializer the walk is in: the parent of a variable this pass makes. */
        private var parent: IrDeclarationParent? = null

        override fun visitFile(declaration: IrFile): IrFile {
            parent = declaration
            return super.visitFile(declaration)
        }

        override fun visitDeclaration(declaration: IrDeclarationBase): IrStatement {
            val outer = parent
            if (declaration is IrDeclarationParent) parent = declaration
            val result = super.visitDeclaration(declaration)
            parent = outer
            return result
        }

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
            if (nulls) return nullCall(expression)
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
            // P-496: `if (x == null) x else null` is `Nothing?`, though `x` is read as a `String?` (another Go type)
            if (TypeMapper.isNull(expression.type)) for (br in expression.branches) if (br.result.let { !TypeMapper.isNull(it.type) && !it.type.isNothing() }) {
                val r = br.result
                val none = IrConstImpl.constNull(r.startOffset, r.endOffset, ctx.irBuiltIns.nothingNType)
                br.result = if (isStable(r)) none else block(r, none.type, listOf(r, none))
            }
            return decideWhen(expression)
        }

        private fun decideWhen(expression: IrWhen): IrExpression {
            // P-488: the first condition is decided, and an operand of it does something first: that runs before the `when`
            expression.branches.firstOrNull()?.condition?.let(::decidedAfter)?.let { (before, value) ->
                expression.branches[0].condition = value
                return block(expression, expression.type, before + decideWhen(expression))
            }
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

        /** A `while` over a condition that a literal `null` decides to be false has no body that runs. */
        override fun visitWhileLoop(loop: IrWhileLoop): IrExpression {
            loop.transformChildrenVoid(this)
            if (!nulls) return loop
            if (decided(loop.condition) == false) return IrBlockImpl(loop.startOffset, loop.endOffset, loop.type, null)
            // the condition does something and is false: that runs once
            val (before, value) = decidedAfter(loop.condition) ?: return loop
            return if (decided(value) == false) block(loop, loop.type, before) else loop
        }

        /** `nul(-1) is Int`: `null` is an instance of the nullable types only. */
        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            // P-496: the smart cast of a value that a test found null (`if (x == null) println(x)`): `null`, no read of a Go pointer as an `any`
            if (expression.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isNull(expression.typeOperand) && isStable(expression.argument)) return IrConstImpl.constNull(expression.startOffset, expression.endOffset, ctx.irBuiltIns.nothingNType)
            if (!nulls || (expression.operator != IrTypeOperator.INSTANCEOF && expression.operator != IrTypeOperator.NOT_INSTANCEOF) || TypeMapper.isTypeParam(expression.typeOperand)) return expression
            val before = literalNull(expression.argument) ?: return expression
            return after(expression, before, made(expression, expression.typeOperand.isMarkedNullable() == (expression.operator == IrTypeOperator.INSTANCEOF)))
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            expression.transformChildrenVoid(this)
            if (nulls) for ((i, a) in expression.arguments.withIndex()) {
                if (a is IrConst || a is IrGetValue) continue
                val before = literalNull(a) ?: continue
                expression.arguments[i] = if (before.isEmpty()) IrConstImpl.constNull(a.startOffset, a.endOffset, ctx.irBuiltIns.nothingNType) else typedNull(a, a.type, before) ?: continue
            }
            return expression
        }

        private fun nullCall(c: IrCall): IrExpression {
            val args = c.arguments
            val b = ctx.irBuiltIns
            if (c.symbol == b.booleanNotSymbol) {
                val a = args.singleOrNull() ?: return c
                decided(a)?.let { return made(c, !it) }
                val (before, value) = decidedAfter(a) ?: return c
                return after(c, before, made(c, !decided(value)!!))
            }
            if (c.symbol == b.checkNotNullSymbol) {
                // `nul(-1)!!` throws at run time: `rt.Deref` infers its type from the operand
                val a = args.singleOrNull() ?: return c
                if (a !is IrGetValue && !c.type.isNothing()) literalNull(a)?.let { before -> args[0] = typedNull(a, c.type.makeNullable(), before) ?: a }
                return c
            }
            if ((c.symbol != b.eqeqSymbol && c.symbol != b.eqeqeqSymbol) || args.size != 2) return c
            val l = args[0] ?: return c
            val r = args[1] ?: return c
            val ln = literalNull(l)
            val rn = literalNull(r)
            if (ln != null && rn != null) return after(c, ln + rn, made(c, true))
            val before = ln ?: rn ?: return c
            val other = if (ln != null) r else l
            return when {
                isValue(other) -> after(c, before, made(c, false))
                // a call of a type that has no `nil` in Go still runs, and is never null
                other is IrCall && !other.type.isMarkedNullable() && noNull(other.type) -> after(c, if (ln != null) before + other else listOf<IrStatement>(other) + before, made(c, false))
                else -> c
            }
        }

        /** A block that does something and then is a constant this pass made: what it does, and the constant. */
        private fun decidedAfter(e: IrExpression): Pair<List<IrStatement>, IrExpression>? {
            if (!nulls || e !is IrContainerExpression || e is IrReturnableBlock) return null
            val last = (e.statements.lastOrNull() as? IrExpression)?.takeIf { it in folded } ?: return null
            return e.statements.dropLast(1) to last
        }

        /** [value] after [before], what the operands it replaces do. */
        private fun after(at: IrExpression, before: List<IrStatement>, value: IrExpression): IrExpression = if (before.isEmpty()) value else block(at, value.type, before + value)

        private fun block(at: IrExpression, type: IrType, statements: List<IrStatement>): IrExpression =
            IrBlockImpl(at.startOffset, at.endOffset, type, null).also { it.statements += statements }

        private fun typedNull(at: IrExpression, type: IrType, before: List<IrStatement>): IrExpression? {
            val owner = parent ?: return null
            val v = buildVariable(owner, at.startOffset, at.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("tmp"), type)
            v.initializer = IrConstImpl.constNull(at.startOffset, at.endOffset, ctx.irBuiltIns.nothingNType)
            return block(at, type, before + v + IrGetValueImpl(at.startOffset, at.endOffset, type, v.symbol, null))
        }

        /**
         * P-488: [e] is the literal `null` (also through a cast, a temporary or an inlined parameter that holds it, or as the value of a block): what evaluating it does
         * before, else null. A variable of the program is not followed, Go has its type.
         */
        private fun literalNull(e: IrExpression, depth: Int = 0): List<IrStatement>? {
            if (depth > 16) return null
            return when (e) {
                is IrConst -> if (e.value == null) emptyList() else null
                is IrTypeOperatorCall -> when (e.operator) {
                    IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.SAFE_CAST -> literalNull(e.argument, depth + 1)
                    IrTypeOperator.CAST -> if (e.typeOperand.isMarkedNullable()) literalNull(e.argument, depth + 1) else null
                    else -> null
                }
                is IrGetValue -> temporaryValue(e)?.let { literalNull(it, depth + 1)?.takeIf { before -> before.isEmpty() } }
                is IrReturnableBlock -> returned(e)?.let { literalNull(it, depth + 1) }
                is IrContainerExpression -> {
                    val last = e.statements.lastOrNull() as? IrExpression ?: return null
                    literalNull(last, depth + 1)?.let { e.statements.dropLast(1).filterNot(::isEmptyBlock) + it }
                }
                else -> null
            } ?: if (TypeMapper.isNull(e.type)) listOf(uncast(e)).filterNot { it is IrGetValue } else null // P-496: `xs.first() ?: "none"` of a `List<Nothing?>`
        }

        /** A value that a smart cast can be of: a variable, or a property of one, whose read runs nothing the program could see. */
        private fun isStable(e: IrExpression): Boolean = when (e) {
            is IrGetValue -> true
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isStable(e.argument)
            is IrCall -> (e.symbol.owner.correspondingPropertySymbol?.owner?.isVar == false) && e.arguments.all { it != null && isStable(it) }
            else -> false
        }

        private fun uncast(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) uncast(e.argument) else e

        private fun temporaryValue(e: IrGetValue): IrExpression? {
            val v = e.symbol.owner as? IrVariable ?: return null
            return v.initializer?.takeIf { !v.isVar && !v.isLateinit && v.symbol !in assigned && v.origin in TEMPORARIES }
        }

        /**
         * The value of a returnable block that does nothing but return it. The initializer of a top-level property keeps its blocks ([ReturnableBlocks] lowers functions):
         * `val a = nul(-1) == null`.
         */
        private fun returned(b: IrReturnableBlock): IrExpression? {
            var statements: List<IrStatement> = b.statements
            while (true) {
                statements = statements.filterNot { isEmptyBlock(it) || (it is IrVariable && it.initializer.let { i -> i is IrConst || i is IrGetValue }) }
                val only = statements.singleOrNull()
                if (only is IrContainerExpression && only !is IrReturnableBlock) statements = only.statements else return (only as? IrReturn)?.takeIf { it.returnTargetSymbol == b.symbol }?.value
            }
        }

        /** What the branches that were dropped leave: a block without a statement. */
        private fun isEmptyBlock(s: IrStatement): Boolean = s is IrContainerExpression && s !is IrReturnableBlock && s.statements.all(::isEmptyBlock)

        /** A value that is not null and that dropping loses nothing of. */
        private fun isValue(e: IrExpression, depth: Int = 0): Boolean = depth <= 16 && when (e) {
            is IrConst -> e.value != null
            is IrFunctionExpression -> true
            is IrReturnableBlock -> returned(e)?.let { isValue(it, depth + 1) } == true
            is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { isValue(it, depth + 1) } == true && e.statements.dropLast(1).all(::isEmptyBlock)
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isValue(e.argument, depth + 1)
            is IrGetValue -> temporaryValue(e)?.let { isValue(it, depth + 1) } == true || (!e.type.isMarkedNullable() && noNull(e.type)) ||
                (e.symbol.owner as? IrVariable)?.let { !it.isVar && it.initializer is IrFunctionExpression } == true
            else -> false
        }

        /** What follows a decided branch that never completes (`if (flag) return a`, `throw`) is unreachable: it is dropped, Go vet rejects it. */
        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.origin == IrStatementOrigin.WHEN || expression.origin == IrStatementOrigin.SAFE_CALL || expression.origin == IrStatementOrigin.ELVIS) dropUnreadSubject(expression.statements)
            val jump = cutAfterJumps(expression.statements)
            if (jump != null && !isReturnTarget(expression)) {
                jumps += expression
                if (jump in throws) throws += expression
            }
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
            if (init is IrConst || init is IrGetValue || isValue(init) || (nulls && literalNull(init)?.isEmpty() == true)) statements.removeAt(0) else statements[0] = init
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
         * (what ran before it is constants and reads only), and drops what follows the first statement that never completes. That statement, when there is one: a block that ends in a `return` is one too (P-488: what follows
         * it would read temporaries that nothing else reads, and the code is gone only after Go's last chance to drop them).
         */
        private fun cutAfterJumps(statements: MutableList<IrStatement>): IrStatement? {
            if (statements.any { it in wrappers }) {
                val spliced = statements.flatMap { st -> if (st in wrappers) (st as IrBlock).statements.toList() else listOf(st) }
                statements.clear()
                statements += spliced
            }
            for (k in statements.indices) {
                val st = statements[k]
                val jump = if (st in jumps || st is IrReturn || st is IrBreakContinue) st else operandThatThrows(st)?.also { statements[k] = it; jumps += it }
                if (jump != null) {
                    if (k < statements.lastIndex) statements.subList(k + 1, statements.size).clear()
                    return jump
                }
            }
            return null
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
            decidedAfter(a)?.let { (before, value) ->
                w.branches[0].condition = value
                return block(w, w.type, before + logical(w, andand))
            }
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
            if (c is IrConst) return if (c in folded || nulls && c in ctx.decidedByRanges) c.value as? Boolean else null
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
