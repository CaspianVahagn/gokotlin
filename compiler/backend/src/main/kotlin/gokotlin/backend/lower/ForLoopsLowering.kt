package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * S1-04: `for (i in <range expression>)` -> a counting loop (spec 03-core-language.md#loops--ranges-s1-04). fir2ir builds
 * `{ val <iterator> = range.iterator(); while (<iterator>.hasNext()) { val i = <iterator>.next(); body } }`; the iterator never
 * exists here, the expression is read apart instead. This is a focused replacement of backend.common's `ForLoopsLowering`, which
 * needs the real progression classes (`getProgressionLastElement`, `ProgressionHeaderInfo`) and produces `while` loops with
 * hidden induction variables, nothing a Go `for` header can be recognised from.
 *
 * Recognised: `a..b`, `a until b`, `a..<b`, `b downTo a`, each with `step <constant>`, and `reversed()` on those with step 1.
 * `for (i in xs.indices)` is `0 until xs.size`. A loop over a collection (S2-03: `for (x in xs)`, `withIndex()`, a map, `keys`, `values`, a set, an array, a string) becomes
 * a Go `range` loop, see [rangeOver]. Everything else (a range kept in a variable, a non-constant step) is reported as an unsupported construct.
 *
 * Result (see [GoktOrigins.RANGE_FOR]): `{ [val _tN = bound]; var i = first; while (i <cmp> bound) { body; i = step } }`.
 * Operands are evaluated once and in order: a bound that is not stable (a call, a read of a `var`) is first stored in a
 * temporary, and so is the first element when it would be evaluated after such a bound.
 */
class ForLoopsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildrenVoid(Rewriter(file, ctx, IrKit(ctx)))
    }

    private companion object {
        val MAPS = setOf("Map", "MutableMap")
        val SETS = setOf("Set", "MutableSet")
        val LISTS = setOf("List", "MutableList", "Collection", "MutableCollection")
        val CHANS = setOf("kotlin.Chan", "kotlin.RecvChan", "kotlin.RecvValChan")
        val ARRAYS = setOf("kotlin.Array", "kotlin.BooleanArray", "kotlin.CharArray", "kotlin.ByteArray", "kotlin.ShortArray", "kotlin.IntArray", "kotlin.LongArray", "kotlin.FloatArray", "kotlin.DoubleArray")
    }

    /** `first` ... `last` walked by [step] (absolute value) upwards or downwards. [exclusive]: `last` itself is not visited (up only). */
    private class Prog(val first: IrExpression, val last: IrExpression, val down: Boolean, val exclusive: Boolean, val step: Long, val at: IrElement)

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext, private val kit: IrKit) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        /**
         * P-144: the initializer of a top-level property has no function around it, yet its inlined calls leave loops and temporaries. They are lowered with a
         * stand-in function as the owner of the temporaries; ExpressionToStatementLowering later makes the statements the body of the package-level initializer.
         * P-414 (Q196): so has a property of an enum entry body or of a companion object (package variables too, ClassLowering leaves their initializers in place).
         */
        override fun visitField(declaration: IrField): IrStatement {
            val init = declaration.initializer
            if (fn != null || init == null) return super.visitField(declaration)
            val host = ctx.irBuiltIns.irFactory.buildFun {
                name = Name.identifier("<init-${declaration.name}>")
                returnType = declaration.type
                startOffset = init.startOffset
                endOffset = init.endOffset
            }
            host.parent = file
            fn = host
            try { return super.visitField(declaration) } finally { fn = null }
        }

        /**
         * P-323: the arguments of an enum entry without a body (`A(listOf("x").joinToString("+"))`) have no function around them either; ExpressionToStatementLowering
         * makes their statements the body of the entry's argument function (`<entry-A>`), so they are lowered with a stand-in owner like a top-level initializer.
         */
        override fun visitEnumEntry(declaration: org.jetbrains.kotlin.ir.declarations.IrEnumEntry): IrStatement {
            val init = declaration.initializerExpression
            if (fn != null || init == null || declaration.correspondingClass != null) return super.visitEnumEntry(declaration)
            val host = ctx.irBuiltIns.irFactory.buildFun {
                name = Name.identifier("<entry-${declaration.name}>")
                returnType = init.expression.type
                startOffset = init.startOffset
                endOffset = init.endOffset
            }
            host.parent = file
            fn = host
            try { return super.visitEnumEntry(declaration) } finally { fn = null }
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        /** P-123: `progressionCount(a..b)` of the stdlib's range functions is the element count of the range written at the call: a constant, or `rangeLen(first, last, step)`. */
        override fun visitCall(expression: IrCall): IrExpression {
            val callee = expression.symbol.owner
            if (callee.name.asString() != "progressionCount" || (callee.parent as? IrFile)?.packageFqName?.asString() != "kotlin.ranges") return super.visitCall(expression)
            val prog = progression(expression.arguments[0] ?: return expression) ?: return expression // the stdlib's own body: a variable, never emitted
            val int = ctx.irBuiltIns.intType
            val at = expression
            val last = if (!prog.down && prog.exclusive) minusOne(prog.last) else prog.last
            if (last == null) return IrConstImpl(at.startOffset, at.endOffset, int, IrConstKind.Int, 0)
            val f = prog.first
            val ok = (f.type.fq() == "kotlin.Int" || f.type.fq() == "kotlin.Long") && f.type.fq() == last.type.fq()
            if (!ok) return IrConstImpl(at.startOffset, at.endOffset, int, IrConstKind.Int, 0)
            val a = (f as? IrConst)?.value as? Number
            val b = (last as? IrConst)?.value as? Number
            if (a != null && b != null) {
                val s = prog.step
                val n = if (!prog.down) (if (a.toLong() > b.toLong()) 0L else (b.toLong() - a.toLong()) / s + 1) else (if (a.toLong() < b.toLong()) 0L else (a.toLong() - b.toLong()) / s + 1)
                return IrConstImpl(at.startOffset, at.endOffset, int, IrConstKind.Int, n.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            val file = callee.parent as IrFile
            val long = f.type.fq() == "kotlin.Long"
            val len = file.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "rangeLen" && (it.parameters[0].type.fq() == "kotlin.Long") == long } ?: return expression
            val call = IrCallImpl(at.startOffset, at.endOffset, int, len.symbol, 0, null, null)
            call.arguments[0] = f
            call.arguments[1] = last
            val signed = if (prog.down) -prog.step else prog.step
            call.arguments[2] = if (long) IrConstImpl(at.startOffset, at.endOffset, f.type, IrConstKind.Long, signed) else IrConstImpl(at.startOffset, at.endOffset, f.type, IrConstKind.Int, signed.toInt())
            return call
        }

        override fun visitBlock(expression: IrBlock): IrExpression {
            // inner loops first: the body is rewritten before it is moved
            expression.transformChildrenVoid(this)
            if (expression.origin != IrStatementOrigin.FOR_LOOP) return expression
            lowerFor(expression)?.let { return it }
            // a `for` that stays a Go `for` over the methods of an iterator (S3-11, S3-19): its element is an ordinary variable of the body, not a
            // header variable of a Go `range` (IrToGo declares only the header ones)
            ((expression.statements.getOrNull(1) as? IrWhileLoop)?.body as? IrContainerExpression)?.statements?.firstOrNull()?.let { first ->
                if (first is IrVariable && first.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) first.origin = IrDeclarationOrigin.DEFINED
            }
            return expression
        }

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
            val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
            ctx.diagnostics.report(GoktDiagnostic(fe.name, line, col, "unsupported: $message"))
        }

        private fun lowerFor(block: IrBlock): IrExpression? {
            val owner = fn ?: return null
            val iterVar = block.statements.getOrNull(0) as? IrVariable ?: return null
            val loop = block.statements.getOrNull(1) as? IrWhileLoop ?: return null
            val iterCall = iterVar.initializer as? IrCall ?: return null
            val source = iterCall.arguments.getOrNull(0) ?: return null
            val body = loop.body as? IrContainerExpression ?: return null
            val loopVar = body.statements.getOrNull(0) as? IrVariable ?: return null
            // `for ((a, b) in xs)`: the element is a `<destruct>` temporary read by `component1()` / `component2()`
            // `for (x in obj)` over a class of the user's code (S3-11, S3-19): IrToGo prints the iterator's methods, the loop stays as it is (see visitBlock)
            // P-316: a defined Go map or slice type (`jwt.MapClaims`) is walked by Go's `range`, its stub's `iterator()` exists only for the frontend
            val goRange = goRange(iterCall, source)
            if (goRange == null && isIteratorLoop(source)) return null
            if (loopVar.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return rangeOver(block, owner, source, loop, body, goRange)
            if (loopVar.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE) return null

            val prog = if (goRange == null) progression(source) else null
            if (prog == null) return rangeOver(block, owner, source, loop, body, goRange)
            val stmts = ArrayList<IrStatement>()
            // evaluation order: first, then last. A bound that must not be re-evaluated per iteration goes to a temporary.
            var first = prog.first
            var last = prog.last
            val spillLast = !kit.isStable(last)
            if (!kit.isStable(first) && (spillLast || !noControlFlow(first))) {
                val t = kit.temp(owner, first)
                stmts += t
                first = kit.read(t, first)
            }
            if (spillLast) {
                val t = kit.temp(owner, last)
                stmts += t
                last = kit.read(t, last)
            }
            val op = if (prog.down) Cmp.GE else if (prog.exclusive) Cmp.LT else Cmp.LE
            // Q44: a constant end so close to the limit of its type that `i += step` could wrap makes the loop guarded (see GoktOrigins.RANGE_FOR_GUARDED)
            val guardLast = overflowGuard(prog, last, loopVar)
            if (guardLast != null && !kit.isStable(first) && stmts.none { (it as? IrVariable)?.initializer === first }) {
                val t = kit.temp(owner, first)
                stmts += t
                first = kit.read(t, first)
            }
            val cond = kit.cmp(op, if (guardLast != null) first.deepCopyWithSymbols() else kit.read(loopVar, loop), last, prog.at)
            if (cond == null) { report(block, "for loop over a range of ${loopVar.type.fq()} with a bound of another type"); return null }

            loopVar.initializer = first
            loopVar.isVar = true
            val signed = if (prog.down) -prog.step else prog.step
            val stepConst = IrConstImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, signed.toInt().also { check(it.toLong() == signed) })
            val step = IrSetValueImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.unitType, loopVar.symbol, stepConst, GoktOrigins.RANGE_STEP)
            // the test of the next element, made before the step (`i <= max - step`): the one that cannot wrap
            // (carried as an assignment to the induction variable, which the expression lowering keeps; IrToGo reads the value as the test)
            val nextTest: IrExpression? = guardLast?.let { (nextOp, bound) ->
                kit.cmp(nextOp, kit.read(loopVar, loop), bound, prog.at)?.let { IrSetValueImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.unitType, loopVar.symbol, it, GoktOrigins.RANGE_NEXT) }
            }
            if (guardLast != null && nextTest == null) { report(block, "for loop over a range of ${loopVar.type.fq()} with a bound of another type"); return null }

            val user = body.statements.drop(1)
            val userStmts = if (user.size == 1 && user[0] is IrBlock && (user[0] as IrBlock).origin == null) (user[0] as IrBlock).statements.toList() else user
            loop.condition = cond
            loop.origin = if (nextTest != null) GoktOrigins.RANGE_FOR_GUARDED else GoktOrigins.RANGE_FOR
            loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, userStmts + listOfNotNull(nextTest, step))
            stmts += loopVar
            stmts += loop
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, stmts)
        }

        /**
         * Q44: the Go loop `for i := a; i <= b; i += s` never ends when `i += s` wraps past the limit of the type before `i <= b` is false
         * (`Long.MAX_VALUE` as end, a `step` that jumps over it). Provable only for a constant end: when it is closer to the limit than
         * the step the loop is guarded, the result is the comparison and its constant of the *next* element (`i <= b - s`, `i < b` for
         * step 1). A bound that is a variable stays a plain loop (its value would have to be within [step] of the limit of the 64 bit type).
         * Returns null for a plain loop.
         */
        private fun overflowGuard(prog: Prog, last: IrExpression, loopVar: IrVariable): Pair<Cmp, IrExpression>? {
            if (loopVar.type.fq() in UNSIGNED_TYPES) return unsignedGuard(prog, last, loopVar)
            val c = last as? IrConst ?: return null
            val v: Long = when (val x = c.value) { is Long -> x; is Int -> x.toLong(); is Short -> x.toLong(); is Byte -> x.toLong(); else -> return null }
            val (min, max) = when (c.kind) {
                IrConstKind.Long, IrConstKind.Int -> Long.MIN_VALUE to Long.MAX_VALUE
                IrConstKind.Short -> Short.MIN_VALUE.toLong() to Short.MAX_VALUE.toLong()
                IrConstKind.Byte -> Byte.MIN_VALUE.toLong() to Byte.MAX_VALUE.toLong()
                else -> return null
            }
            // an Int is 64 bit in Go, its constants are 32 bit values: never near the limit
            val s = prog.step
            val risky = if (prog.down) v < min + s else if (prog.exclusive) s > 1 && v > max - s + 1 else v > max - s
            if (!risky) return null
            fun like(n: Long): IrExpression? = when (val x = c.value) {
                is Long -> IrConstImpl(c.startOffset, c.endOffset, c.type, IrConstKind.Long, n)
                is Int -> IrConstImpl(c.startOffset, c.endOffset, c.type, IrConstKind.Int, n.toInt())
                is Short -> IrConstImpl(c.startOffset, c.endOffset, c.type, IrConstKind.Short, n.toShort())
                is Byte -> IrConstImpl(c.startOffset, c.endOffset, c.type, IrConstKind.Byte, n.toByte())
                else -> null
            }
            return when {
                prog.down -> if (s == 1L) Cmp.GT to like(v) else Cmp.GE to like(v + s)
                prog.exclusive -> Cmp.LT to like(v - s)
                else -> if (s == 1L) Cmp.LT to like(v) else Cmp.LE to like(v - s)
            }.let { (op, e) -> e?.let { op to it } }
        }

        /**
         * P-07: the same guard for an unsigned induction variable (`UInt` is 64 bit like `Int`, `ULong` 64 bit). Going down it matters for every bound:
         * `i--` past 0 wraps to the maximum and `i >= 0` is always true, so `5u downTo 0u` is a guarded loop (`i > 0` is the test of the next element).
         * A bound that is a constant at least as large as the step cannot be passed and stays a plain loop; a variable bound is guarded for step 1.
         * Going up only a constant end within [step] of the maximum is guarded, like a signed one.
         */
        private fun unsignedGuard(prog: Prog, last: IrExpression, loopVar: IrVariable): Pair<Cmp, IrExpression>? {
            val c = last as? IrConst
            val max = java.math.BigInteger.TWO.pow(64) - java.math.BigInteger.ONE
            val s = java.math.BigInteger.valueOf(prog.step)
            val v: java.math.BigInteger? = (c?.value as? Number)?.let { java.math.BigInteger(gokotlin.backend.codegen.Operators.unsignedText(it)) }
            fun like(n: java.math.BigInteger): IrExpression? = c?.let {
                when (it.value) {
                    is Int -> IrConstImpl(it.startOffset, it.endOffset, it.type, IrConstKind.Int, n.toInt())
                    is Long -> IrConstImpl(it.startOffset, it.endOffset, it.type, IrConstKind.Long, n.toLong())
                    else -> null
                }
            }
            if (prog.down) {
                if (v != null && v >= s) return null
                if (v != null) return (if (prog.step == 1L) Cmp.GT to like(v) else Cmp.GE to like(v + s)).let { (op, e) -> e?.let { op to it } }
                if (prog.step == 1L) return Cmp.GT to last.deepCopyWithSymbols()
                report(last, "unsigned downTo with a step and a bound that is not a constant (the loop could pass 0)")
                return null
            }
            if (v == null) return null
            val risky = if (prog.exclusive) prog.step > 1 && v > max - s + java.math.BigInteger.ONE else v > max - s
            if (!risky) return null
            return (if (prog.exclusive) Cmp.LT to like(v - s) else if (prog.step == 1L) Cmp.LT to like(v) else Cmp.LE to like(v - s)).let { (op, e) -> e?.let { op to it } }
        }

        // ------------------------------------------------------------ collections (S2-03)

        /**
         * `for (x in xs)`, `for ((i, x) in xs.withIndex())`, `for ((k, v) in map)`, `for (k in map.keys)` ... -> a Go `range` loop, see
         * [GoktOrigins.RANGE_VALUE]. The collection is evaluated once (Go does the same); one that needs statements first is stored in a temporary.
         */
        private fun rangeOver(block: IrBlock, owner: IrFunction, source: IrExpression, loop: IrWhileLoop, body: IrContainerExpression, goRange: GoStub.RangeKind? = null): IrExpression? {
            val first = body.statements[0] as IrVariable
            val destructured = first.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE
            val vars = ArrayList<IrVariable?>()      // component 1, component 2 of a destructured element
            var next = 1
            if (destructured) {
                while (next < body.statements.size) {
                    val v = body.statements[next] as? IrVariable ?: break
                    val c = v.initializer as? IrCall ?: break
                    val index = componentIndex(c) ?: break
                    if ((c.arguments.getOrNull(0) as? IrGetValue)?.symbol != first.symbol) break
                    while (vars.size < index) vars += null
                    vars[index - 1] = v
                    next++
                }
            }
            var rest = body.statements.drop(next)
            var elementTemp = false

            // which collection, and which part of it the loop variables are
            var coll = source
            val srcType = source.type.fq()
            val origin: IrStatementOrigin
            val loopVars: List<IrVariable>
            val call = source as? IrCall
            fun blank(i: Int) = vars.getOrNull(i) ?: dummy(owner, first, "_")
            when {
                call != null && call.symbol.owner.name.asString() == "withIndex" && call.arguments.size == 1 && isCollectionsFunction(call) -> {
                    if (!destructured) { report(block, "for loop over withIndex() without destructuring (an IndexedValue object does not exist; write `for ((i, x) in xs.withIndex())`)"); return null }
                    coll = call.arguments[0]!!
                    origin = GoktOrigins.RANGE_PAIR
                    loopVars = listOf(blank(0), blank(1))
                }
                // P-06: `for ((i, x) in seq.withIndex())` ranges over the Go iter.Seq2 of `rt.SeqIndexed(seq)`, the call stays as the loop's source
                call != null && call.symbol.owner.name.asString() == "withIndex" && call.arguments.size == 1 && (call.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.sequences" -> {
                    if (!destructured) { report(block, "for loop over withIndex() without destructuring (an IndexedValue object does not exist; write `for ((i, x) in seq.withIndex())`)"); return null }
                    origin = GoktOrigins.RANGE_PAIR
                    loopVars = listOf(blank(0), blank(1))
                }
                call != null && isMapPart(call, "<get-keys>") -> {
                    if (destructured) return notSupported(block, source)
                    coll = call.arguments[0]!!
                    origin = GoktOrigins.RANGE_KEY
                    loopVars = listOf(first)
                }
                call != null && isMapPart(call, "<get-values>") -> {
                    if (destructured) return notSupported(block, source)
                    coll = call.arguments[0]!!
                    origin = GoktOrigins.RANGE_VALUE
                    loopVars = listOf(first)
                }
                goRange == GoStub.RangeKind.MAP || srcType != null && srcType.startsWith("kotlin.collections.") && srcType.removePrefix("kotlin.collections.") in MAPS -> {
                    if (!destructured) { report(block, "for loop over a map entry object (an Entry does not exist at run time; write `for ((k, v) in map)`, S2-08)"); return null }
                    origin = GoktOrigins.RANGE_PAIR
                    loopVars = listOf(blank(0), blank(1))
                }
                // `for (x in seq)` over a Sequence (P-06): `for x := range seq`, the loop variable is the key of the Go range
                srcType == "kotlin.sequences.Sequence" -> {
                    origin = GoktOrigins.RANGE_KEY
                    loopVars = listOf(first)
                    if (destructured) { rest = body.statements.drop(1); elementTemp = true }
                }
                // `for (x in ch)` over a channel (S5-06): `for x := range ch`, the loop variable is the key of the Go range
                srcType in CHANS -> {
                    origin = GoktOrigins.RANGE_KEY
                    loopVars = listOf(first)
                    if (destructured) { rest = body.statements.drop(1); elementTemp = true }
                }
                // `for ((a, b) in pairs)` over the elements of a list, set or array (S2-08): the loop variable is the `<destruct>` temporary, the components
                // stay the ordinary `val a = <destruct>.component1()` statements of the body (a field read for a Pair, a Triple or a data class)
                srcType != null && srcType.startsWith("kotlin.collections.") && srcType.removePrefix("kotlin.collections.") in SETS -> {
                    origin = GoktOrigins.RANGE_KEY
                    loopVars = listOf(first)
                    if (destructured) { rest = body.statements.drop(1); elementTemp = true }
                }
                goRange == GoStub.RangeKind.SLICE || srcType != null && (srcType.startsWith("kotlin.collections.") && srcType.removePrefix("kotlin.collections.") in LISTS || srcType in ARRAYS || srcType == "kotlin.String" || srcType == "kotlin.enums.EnumEntries") -> {
                    origin = GoktOrigins.RANGE_VALUE
                    loopVars = listOf(first)
                    if (destructured) { rest = body.statements.drop(1); elementTemp = true }
                }
                destructured -> return notSupported(block, source)
                else -> return notSupported(block, source)
            }
            // the `<destruct>` temporary of a destructured element stays a compiler temporary: the loop variable `_t<n>`
            // (an inlined `forEach { (a, b) -> }` has it as its element variable, named `destruct` by the inliner)
            if (!destructured && first.name.asString() == "destruct") elementTemp = true
            for (v in loopVars) {
                v.initializer = null
                if (v === first && elementTemp) { v.name = Name.identifier("_t"); v.origin = IrDeclarationOrigin.IR_TEMPORARY_VARIABLE } else v.origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE
            }

            val stmts = ArrayList<IrStatement>()
            if (!noControlFlow(coll)) {
                val t = kit.temp(owner, coll)
                stmts += t
                coll = kit.read(t, coll)
            }
            val user = rest
            val userStmts = if (user.size == 1 && user[0] is IrBlock && (user[0] as IrBlock).origin == null) (user[0] as IrBlock).statements.toList() else user
            loop.condition = coll
            loop.origin = origin
            loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, loopVars + userStmts)
            stmts += loop
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, stmts)
        }

        /**
         * P-316: the source of a `for` loop that is a value of a defined Go map or slice type, walked by Go's `range` ([GoStub.rangeKind]): [iterCall] is the `iterator()` of its
         * stub (`@GoName(recv = "range")`). Null for any other loop.
         */
        private fun goRange(iterCall: IrCall, source: IrExpression): GoStub.RangeKind? {
            val callee = iterCall.symbol.owner
            if (GoStub.ofFunction(callee)?.recv != "range") return null
            return GoStub.rangeKind(source.type.classOrNull?.owner ?: return null)
        }

        /** True for a source of a class of the user's code: its iterator is a method of that class (S3-11, S3-19). */
        private fun isIteratorLoop(source: IrExpression): Boolean {
            val fq = (source.type.classOrNull?.owner ?: return false).kotlinFqName.asString()
            // an `Iterable` value is the rt interface (Q124): the loop calls its iterator(); `withIndex()` is read apart (its result is a pair walk)
            if (fq == "kotlin.collections.Iterable" || fq == "kotlin.collections.MutableIterable") return !(source is IrCall && source.symbol.owner.name.asString() == "withIndex")
            return !fq.startsWith("kotlin.")
        }

        private fun notSupported(block: IrBlock, source: IrExpression): IrExpression? {
            val rangeType = source.type.classOrNull?.owner?.kotlinFqName?.asString()?.let { it.startsWith("kotlin.ranges.") && it.endsWith("Progression") || it.endsWith("Range") } == true
            // P-123: the body of `IntProgression.map { }` of the stdlib loops over its receiver; it is only ever used inlined, where the receiver is the range expression of the call
            if (rangeType && source is IrGetValue && file.fileEntry.name.startsWith("<stdlib>")) return null
            if (rangeType && source is IrGetValue) {
                report(block, "for loop over ${source.type.fq() ?: source.type}: a range kept in a variable (a range is never an object: write the range at the call, `(a..b).map { }`, or use `for (i in a..b)`; P-123)")
                return null
            }
            report(block, "for loop over ${source.type.fq() ?: source.type} (supported: ranges `a..b`, `until`, `downTo`, `step`, List / Set / Map / Array / String, `withIndex()`, `indices`, `keys`, `values`)")
            return null
        }

        private fun componentIndex(c: IrCall): Int? = (c.origin as? IrStatementOrigin.COMPONENT_N)?.index

        private fun isCollectionsFunction(c: IrCall): Boolean = (c.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString() in setOf("kotlin.collections", "kotlin")

        /** The getter `keys` / `values` of a `Map`. */
        private fun isMapPart(c: IrCall, getter: String): Boolean {
            val f = c.symbol.owner
            val receiver = c.arguments.getOrNull(0)?.type
            val owner = receiver?.fq()?.removePrefix("kotlin.collections.")
            // P-316: `keys` / `values` of a defined Go map type (its stub's intrinsic getters) too
            val goMap = owner !in MAPS && receiver?.classOrNull?.owner?.let { GoStub.rangeKind(it) } == GoStub.RangeKind.MAP
            return f.name.asString() == getter && (owner in MAPS || goMap) && c.arguments.size == 1
        }

        private fun dummy(owner: IrFunction, at: IrElement, name: String): IrVariable =
            buildVariable(owner, at.startOffset, at.endOffset, IrDeclarationOrigin.FOR_LOOP_VARIABLE, Name.identifier(name), ctx.irBuiltIns.anyNType, isVar = false)

        /** True when evaluating [e] needs no statement of its own (no `if`/`when`/block inside), so it may stay a loop initializer. */
        private fun noControlFlow(e: IrExpression): Boolean {
            var ok = true
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitContainerExpression(expression: IrContainerExpression) { ok = false }
                override fun visitWhen(expression: IrWhen) {
                    if (expression.origin == IrStatementOrigin.ANDAND || expression.origin == IrStatementOrigin.OROR) super.visitWhen(expression) else ok = false
                }
            }, null)
            return ok
        }

        // ------------------------------------------------------------ range expressions

        private fun progression(e: IrExpression): Prog? {
            simpleRange(e)?.let { return Prog(it.first, it.last, down = false, exclusive = it.exclusive, step = 1, at = e) }
            val call = e as? IrCall ?: return null
            indicesOf(call)?.let { return it }
            val args = call.arguments
            when {
                isRangesFunction(e, "downTo") && args.size == 2 -> return Prog(args[0]!!, args[1]!!, down = true, exclusive = false, step = 1, at = e)
                isRangesFunction(e, "step") && args.size == 2 -> {
                    val inner = progression(args[0]!!) ?: return null
                    val s = (args[1] as? IrConst)?.value
                    val n = (s as? Number)?.toLong()
                    if (n == null) { report(e, "non-constant step in a for loop (only constant steps are supported; the run-time check for step <= 0 arrives with S4)"); return null }
                    if (n <= 0) { report(e, "step must be positive, got $n"); return null }
                    if (inner.step != 1L) { report(e, "step applied to a progression that already has a step"); return null }
                    return Prog(inner.first, inner.last, inner.down, inner.exclusive, n, e)
                }
                isRangesFunction(e, "reversed") && args.size == 1 -> {
                    val inner = progression(args[0]!!) ?: return null
                    if (inner.step != 1L) { report(e, "reversed() of a stepped progression (its first element is not the last bound)"); return null }
                    return if (inner.down) Prog(inner.last, inner.first, down = false, exclusive = false, step = 1, at = e)
                    else Prog(if (inner.exclusive) minusOne(inner.last) ?: return null else inner.last, inner.first, down = true, exclusive = false, step = 1, at = e)
                }
            }
            return null
        }

        /** `xs.indices` of a collection or array: `0 until xs.size`. */
        private fun indicesOf(call: IrCall): Prog? {
            val f = call.symbol.owner
            if (f.name.asString() != "<get-indices>" || call.arguments.size != 1) return null
            val recv = call.arguments[0] ?: return null
            val cls = recv.type.classOrNull?.owner ?: return null
            val size = cls.properties.firstOrNull { it.name.asString() == "size" }?.getter ?: return null
            val last = IrCallImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, size.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
            last.arguments[0] = recv
            val zero = IrConstImpl(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 0)
            return Prog(zero, last, down = false, exclusive = true, step = 1, at = call)
        }

        /** `e - 1` in the type of [e]: constants are folded, otherwise a call of the type's `minus`. */
        private fun minusOne(e: IrExpression): IrExpression? {
            val c = e as? IrConst
            // P-07: an unsigned bound is folded when it is a constant above 0; `x - 1` of anything else could wrap
            if (e.type.fq() in UNSIGNED_TYPES) {
                val n = (c?.value as? Number)?.let { java.math.BigInteger(gokotlin.backend.codegen.Operators.unsignedText(it)) } ?: return null
                if (n.signum() == 0) return null
                return when (c.value) {
                    is Int -> IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Int, (n - java.math.BigInteger.ONE).toInt())
                    is Long -> IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, (n - java.math.BigInteger.ONE).toLong())
                    else -> null
                }
            }
            when (val v = c?.value) {
                is Int -> if (v != Int.MIN_VALUE) return IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Int, v - 1)
                is Long -> if (v != Long.MIN_VALUE) return IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, v - 1)
            }
            val cls = e.type.classOrNull?.owner ?: return null
            val minus = cls.functions.firstOrNull { f ->
                f.name.asString() == "minus" && f.parameters.size == 2 &&
                    f.parameters[1].type.fq() == (if (cls.name.asString() == "Char") "kotlin.Int" else e.type.fq())
            } ?: return null
            val one: IrExpression = if (cls.name.asString() == "Long") IrConstImpl(e.startOffset, e.endOffset, e.type, IrConstKind.Long, 1L)
            else IrConstImpl(e.startOffset, e.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 1)
            val call = IrCallImpl(e.startOffset, e.endOffset, minus.returnType, minus.symbol, 0, IrStatementOrigin.MINUS, null)
            call.arguments[0] = e
            call.arguments[1] = one
            return call
        }
    }
}
