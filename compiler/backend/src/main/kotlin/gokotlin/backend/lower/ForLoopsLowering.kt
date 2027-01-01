package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.StdlibBounds
import gokotlin.backend.codegen.receiverAs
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
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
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
 * a Go `range` loop, see [rangeOver]. The range shapes are read by [RangeShapes]. `for (i in r)` over a local `val r = a..b` arrives here as the range
 * expression over the same bounds ([RangeValueLowering], P-440); everything else (a range in any other variable, a non-constant step) is reported as an
 * unsupported construct.
 *
 * Result (see [GoktOrigins.RANGE_FOR]): `{ [val _tN = bound]; var i = first; while (i <cmp> bound) { body; i = step } }`.
 * Operands are evaluated once and in order: a bound that is not stable (a call, a read of a `var`) is first stored in a
 * temporary, and so is the first element when it would be evaluated after such a bound.
 */
class ForLoopsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val elements = ElementLib.find(module)
        for (file in module.files) file.transformChildrenVoid(Rewriter(file, ctx, IrKit(ctx), elements, EntryArguments(module, ctx)))
    }

    /** Stdlib intrinsics the loops use (P-497): the element of a map's entries and of `withIndex()` as a whole (`rt.Entry[K, V]{...}`, `rt.IndexedValue[T]{...}`), the iterator of a range. */
    private class ElementLib(
        val mapEntry: IrSimpleFunctionSymbol?, val mapReads: (String) -> MapReads?, val indexedValue: IrSimpleFunctionSymbol?, val rangeIterator: IrSimpleFunctionSymbol?, val untilIterator: IrSimpleFunctionSymbol?,
        val progressionLast: (String) -> IrSimpleFunctionSymbol?,
    ) {
        companion object {
            fun find(module: IrModuleFragment): ElementLib {
                fun one(pkg: String, name: String) = module.files.asSequence().filter { it.packageFqName.asString() == pkg }.flatMap { it.declarations.asSequence() }
                    .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == name }?.symbol
                return ElementLib(one("kotlin.collections", "mapEntry"), MapReads.of(module), one("gokotlin.internal", "indexedValue"), one("kotlin.ranges", "rangeIterator"), one("kotlin.ranges", "untilIterator")) { element ->
                    module.files.asSequence().filter { it.packageFqName.asString() == "kotlin.ranges" }.flatMap { it.declarations.asSequence() }
                        .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "progressionLast" && it.parameters[0].type.fq() == element }?.symbol
                }
            }
        }
    }

    private companion object {
        /** `maxRangeCap` of rt: the most room that is reserved for the elements of a range, which may be left early. */
        const val MAX_CAP = 1L shl 16
        val MAPS = setOf("Map", "MutableMap", "LinkedHashMap")
        val SETS = setOf("Set", "MutableSet", "LinkedHashSet", "LinkedKeys", "LinkedValues", "LinkedEntries")
        val LISTS = setOf("List", "MutableList", "Collection", "MutableCollection", "EntrySet")
        val CHANS = setOf("kotlin.Chan", "kotlin.RecvChan", "kotlin.RecvValChan")
        val ARRAYS = setOf("kotlin.Array", "kotlin.BooleanArray", "kotlin.CharArray", "kotlin.ByteArray", "kotlin.ShortArray", "kotlin.IntArray", "kotlin.LongArray", "kotlin.FloatArray", "kotlin.DoubleArray")
    }

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext, private val kit: IrKit, private val lib: ElementLib, private val arguments: EntryArguments) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null
        private val shapes = RangeShapes(ctx, "in a for loop") { at, message -> report(at, message) }

        private val limits = RangeLimits(file)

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

        /** P-123: `progressionCount(a..b)` of the stdlib's range functions (P-497: and `sizeHint(a..b)`) is the element count of the range written at the call: a constant, or `rangeCap(first, last, step)`. */
        override fun visitCall(expression: IrCall): IrExpression {
            val callee = expression.symbol.owner
            if (callee.name.asString() == "iterator" && expression.origin != IrStatementOrigin.FOR_LOOP_ITERATOR) rangeIterator(expression)?.let { return it }
            if ((callee.name.asString() != "progressionCount" && !IterableSources.isSizeHint(expression)) || (callee.parent as? IrFile)?.packageFqName?.asString() != "kotlin.ranges") return super.visitCall(expression)
            var range = expression.arguments[0] ?: return expression
            while (true) range = IterableSources.indexed(range) ?: break // `(1..5).withIndex()` has the elements of the range
            val prog = shapes.progression(range) ?: return expression // the stdlib's own body: a variable, never emitted
            val int = ctx.irBuiltIns.intType
            val at = expression
            val last = if (!prog.down && prog.exclusive) shapes.minusOne(prog.last) else prog.last
            if (last == null) return irConst(at.startOffset, at.endOffset, int, IrConstKind.Int, 0)
            val f = prog.first
            val ok = (f.type.fq() == "kotlin.Int" || f.type.fq() == "kotlin.Long") && f.type.fq() == last.type.fq()
            if (!ok) return irConst(at.startOffset, at.endOffset, int, IrConstKind.Int, 0)
            val a = (f as? IrConst)?.value as? Number
            val b = (last as? IrConst)?.value as? Number
            if (a != null && b != null) {
                val s = prog.step
                val n = if (!prog.down) (if (a.toLong() > b.toLong()) 0L else (b.toLong() - a.toLong()) / s + 1) else (if (a.toLong() < b.toLong()) 0L else (a.toLong() - b.toLong()) / s + 1)
                return irConst(at.startOffset, at.endOffset, int, IrConstKind.Int, (if (n < 0) MAX_CAP else n.coerceAtMost(MAX_CAP)).toInt())
            }
            val file = callee.parent as IrFile
            val long = f.type.fq() == "kotlin.Long"
            val len = file.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "rangeCap" && it.parameters[0].type.fq() == f.type.fq() } ?: return expression
            val call = IrCallImpl(at.startOffset, at.endOffset, int, len.symbol, 0, null, null)
            call.arguments[0] = f
            call.arguments[1] = last
            val signed = if (prog.down) -prog.step else prog.step
            call.arguments[2] = if (long) irConst(at.startOffset, at.endOffset, f.type, IrConstKind.Long, signed) else irConst(at.startOffset, at.endOffset, f.type, IrConstKind.Int, signed.toInt())
            return call
        }

        /** P-497: `(a..b).iterator()` as a value (`zip` of the stdlib asks the other side for one): `rt.RangeIterator[T](a, b, step)`. */
        private fun rangeIterator(call: IrCall): IrExpression? {
            val range = call.arguments.singleOrNull()?.takeIf { IterableSources.isRange(it.type) && it is IrCall } ?: return null
            range.transformChildrenVoid(this)
            val prog = shapes.progression(range) ?: return null
            // P-649: `(a until b).reversed()` with a b that may be the smallest value: `rt.UntilIterator[T](a, b, -1)`, which makes no `b - 1` then
            val untilDown = prog.until.takeIf { prog.down }
            val f = (if (prog.exclusive || untilDown != null) lib.untilIterator else lib.rangeIterator) ?: return null
            val signed = if (prog.down) -prog.step else prog.step
            // `(a..b).reversed()` evaluates a, its last element, before b
            val before = prog.last.takeIf { prog.reversed && untilDown == null && !kit.isStable(it) }?.let { kit.temp(fn ?: file, it) }
            val made = IrCallImpl(call.startOffset, call.endOffset, call.type, f, 1, null, null).also {
                it.typeArguments[0] = prog.first.type
                it.arguments[0] = if (untilDown != null) prog.last else prog.first
                it.arguments[1] = untilDown ?: before?.let { t -> kit.read(t, prog.last) } ?: prog.last
                it.arguments[2] = irConst(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, signed.toInt())
            }
            return if (before == null) made else IrBlockImpl(call.startOffset, call.endOffset, call.type, null, listOf(before, made))
        }

        override fun visitBlock(expression: IrBlock): IrExpression {
            // inner loops first: the body is rewritten before it is moved
            expression.transformChildrenVoid(this)
            if (expression.origin != IrStatementOrigin.FOR_LOOP) return expression
            val before = hoisted(expression)
            val lowered = lowerFor(expression)
            if (before.isNotEmpty()) {
                val loop = if (lowered is IrBlock && lowered.origin == IrStatementOrigin.FOR_LOOP) lowered.statements else listOf(lowered ?: expression)
                return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, IrStatementOrigin.FOR_LOOP, before + loop)
            }
            if (lowered != null) return lowered
            elementOfSource(expression)
            // a `for` that stays a Go `for` over the methods of an iterator (S3-11, S3-19): its element is an ordinary variable of the body, not a
            // header variable of a Go `range` (IrToGo declares only the header ones)
            ((expression.statements.getOrNull(1) as? IrWhileLoop)?.body as? IrContainerExpression)?.statements?.firstOrNull()?.let { first ->
                if (first is IrVariable && first.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) first.origin = IrDeclarationOrigin.DEFINED
            }
            return expression
        }

        /**
         * P-885: the loop [block] over the iterator of an `Iterable<Int>` in an inlined function whose `T` is wider (`ints + null`, `T` = `Int?`): the iterator and `next()` have the element type
         * of the source, as their Go types do, and the variable of the loop is converted from it (`x := rt.Ptr(_t1.Next())`) or holds the element as it is ([narrowed]), as in a `range`.
         */
        private fun elementOfSource(block: IrBlock) {
            val iterator = block.statements.getOrNull(0) as? IrVariable ?: return
            val loop = block.statements.getOrNull(1) as? IrWhileLoop ?: return
            val iterCall = iterator.initializer as? IrCall ?: return
            val body = (loop.body as? IrContainerExpression)?.statements ?: return
            val v = body.firstOrNull() as? IrVariable ?: return
            val next = v.initializer as? IrCall ?: return
            val declaring = iterCall.symbol.owner.parent as? IrClass ?: return
            val source = iterCall.arguments.getOrNull(0)?.type ?: return
            val element = ProgramGenerics.argument(receiverAs(source, declaring)?.takeIf { declaring.kotlinFqName.asString().startsWith("kotlin.collections.") } ?: return, 0) ?: return
            if (TypeMapper.withIdentityNames { TypeMapper.map(element) == TypeMapper.map(next.type) }) return
            iterCall.type = iterCall.type.classOrNull!!.typeWith(element)
            iterator.type = iterCall.type
            next.type = element
            for (r in listOf(next.arguments[0], (loop.condition as? IrCall)?.arguments?.getOrNull(0))) (r as? IrGetValue)?.type = iterator.type
            val user = body.drop(1)
            if (!convertsElement(element, v, user)) narrowed(v, element, user)
        }

        /**
         * P-673: `for (i in (s ?: return).indices)` of a string, whose `indices` is inlined: the range (or that of `(s ?: return).indices.reversed()`) is the value of a block that
         * first evaluates the receiver. Takes those statements, which run before anything else of the loop, out of the loop [block]; they stand in front of it.
         */
        private fun hoisted(block: IrBlock): List<IrStatement> {
            val before = ArrayList<IrStatement>()
            var user = (block.statements.getOrNull(0) as? IrVariable)?.initializer as? IrCall ?: return before
            while (true) {
                val range = user.arguments.getOrNull(0) ?: return before
                // P-862: the lambda of `xs.flatMap { it..it + 1 }` gives an `Iterable`, which is the type of the block
                val value = valueOf(range)
                if (!IterableSources.isRange(value.type)) return before
                if (range is IrBlock) {
                    if (value !is IrCall) return before
                    statementsBefore(range, before)
                    user.arguments[0] = value
                }
                user = user.arguments[0] as? IrCall ?: return before
            }
        }

        /** The value of the block [e], also through blocks in it; [e] itself for any other expression. */
        private fun valueOf(e: IrExpression): IrExpression = if (e is IrBlock) (e.statements.lastOrNull() as? IrExpression)?.let(::valueOf) ?: e else e

        /** The statements of the block [e] that run before its value ([valueOf]). */
        private fun statementsBefore(e: IrBlock, to: MutableList<IrStatement>) {
            to += e.statements.dropLast(1)
            (e.statements.last() as? IrBlock)?.let { statementsBefore(it, to) }
        }

        /**
         * P-862: `for (i in 1..error("x"))`: a bound that never completes. The range is evaluated, its first bound before its last, and no element is ever read: the loop is not there.
         * Null for any other range.
         */
        private fun neverStarts(prog: Prog, block: IrBlock): IrExpression? {
            val bounds = if (prog.reversed) listOf(prog.last, prog.first) else listOf(prog.first, prog.last)
            val end = bounds.indexOfFirst { it.type.isNothing() }
            if (end < 0) return null
            val before = bounds.take(end).filter { !kit.isStable(it) }.map { IrTypeOperatorCallImpl(it.startOffset, it.endOffset, ctx.irBuiltIns.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, ctx.irBuiltIns.unitType, it) }
            return IrBlockImpl(block.startOffset, block.endOffset, ctx.irBuiltIns.nothingType, null, before + bounds[end])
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
            val iterated = iterCall.arguments.getOrNull(0) ?: return null
            // P-498: `walk()` of a sequence is the sequence itself; P-500: `walkChars()` of a string is the string
            val source = IterableSources.walked(iterated) ?: IterableSources.chars(iterated) ?: iterated
            IterableSources.retypeRead(source)
            val body = loop.body as? IrContainerExpression ?: return null
            val loopVar = body.statements.getOrNull(0) as? IrVariable ?: return null
            IterableSources.indexed(source)?.let { inner -> indexedLoop(block, owner, iterVar, loop, body, inner)?.let { return it } }
            if (isEntries(source)) return entriesLoop(block, owner, (source as IrCall).arguments[0]!!, loop, body)
            // `for ((a, b) in xs)`: the element is a `<destruct>` temporary read by `component1()` / `component2()`
            // `for (x in obj)` over a class of the user's code (S3-11, S3-19): IrToGo prints the iterator's methods, the loop stays as it is (see visitBlock)
            // P-316: a defined Go map or slice type (`jwt.MapClaims`) is walked by Go's `range`, its stub's `iterator()` exists only for the frontend
            val goRange = goRange(iterCall, source)
            if (goRange == null && isIteratorLoop(source)) return null
            if (loopVar.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return rangeOver(block, owner, source, loop, body, goRange)
            if (loopVar.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE) return null

            val prog = if (goRange == null) shapes.progression(source) else null
            if (prog == null) return rangeOver(block, owner, source, loop, body, goRange)
            neverStarts(prog, block)?.let { return it }
            // P-862: the elements of a range that is an `Iterable<Any>` (`xs.flatMap<Int, Any> { 1..it }`) are those of its bounds
            if (prog.first.type.fq() == prog.last.type.fq()) narrowed(loopVar, prog.first.type, body.statements.drop(1))
            val stmts = ArrayList<IrStatement>()
            // evaluation order: first, then last. A bound that must not be re-evaluated per iteration goes to a temporary.
            var first = prog.first
            var last = prog.last
            val spillLast = !kit.isStable(last)
            fun spillLast() {
                if (!spillLast) return
                val t = kit.temp(owner, last)
                stmts += t
                last = kit.read(t, last)
            }
            if (prog.reversed) spillLast() // P-649: `(a..b).reversed()` evaluates a, its last element, before b
            // P-649: the b of `(a until b).reversed()` that may be the smallest value: `if b > a { for i := b - 1; .. }`, no loop from the wrapped `b - 1`
            val until = prog.until?.takeIf { prog.down && it.type.fq() != "kotlin.Char" }?.let { b ->
                if (kit.isStable(b)) b else {
                    val t = kit.temp(owner, b)
                    stmts += t
                    kit.read(t, b).also { first = shapes.minusOne(it.deepCopyWithSymbols()) ?: return null }
                }
            }
            if (!kit.isStable(first) && !isStableField(first) && (spillLast && !prog.reversed || !noControlFlow(first))) {
                val t = kit.temp(owner, first)
                stmts += t
                first = kit.read(t, first)
            }
            if (!prog.reversed) spillLast()
            val op = if (prog.down) Cmp.GE else if (prog.exclusive) Cmp.LT else Cmp.LE
            // Q44: a constant end so close to the limit of its type that `i += step` could wrap makes the loop guarded (see GoktOrigins.RANGE_FOR_GUARDED)
            val guardLast = overflowGuard(prog, namedConstant(prog.last) ?: last, loopVar)
            // P-700: the source shows that the end may be the limit of its type (`fun end() = Long.MAX_VALUE`)
            val limit = guardLast == null && (loopVar.type.fq() !in UNSIGNED_TYPES || !prog.down) && limits.mayPass(prog)
            if ((guardLast != null || limit) && !kit.isStable(first) && stmts.none { (it as? IrVariable)?.initializer === first }) {
                val t = kit.temp(owner, first)
                stmts += t
                first = kit.read(t, first)
            }
            if (limit) return limitLoop(block, owner, prog, op, stmts, first, last, loopVar, loop, body) ?: run { report(block, otherBound(loopVar.type)); null }
            val cond = kit.cmp(op, if (guardLast != null) first.deepCopyWithSymbols() else kit.read(loopVar, loop), last, prog.at)
            if (cond == null) { report(block, otherBound(loopVar.type)); return null }

            loopVar.initializer = first
            loopVar.isVar = true
            val step = stepOf(prog, loopVar, loop)
            // the test of the next element, made before the step (`i <= max - step`): the one that cannot wrap
            // (carried as an assignment to the induction variable, which the expression lowering keeps; IrToGo reads the value as the test)
            val nextTest: IrExpression? = guardLast?.let { (nextOp, bound) ->
                kit.cmp(nextOp, kit.read(loopVar, loop), bound, prog.at)?.let { IrSetValueImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.unitType, loopVar.symbol, it, GoktOrigins.RANGE_NEXT) }
            }
            if (guardLast != null && nextTest == null) { report(block, otherBound(loopVar.type)); return null }

            val userStmts = bodyOf(body)
            loop.condition = cond
            loop.origin = if (nextTest != null) GoktOrigins.RANGE_FOR_GUARDED else GoktOrigins.RANGE_FOR
            loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, userStmts + listOfNotNull(nextTest, step))
            val some = until?.let { kit.cmp(Cmp.GT, it.deepCopyWithSymbols(), last.deepCopyWithSymbols(), prog.at) }
            if (some == null) { stmts += loopVar; stmts += loop }
            else stmts += onlyIf(some, block, loopVar, loop)
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, stmts)
        }

        /** `i = <signed step>`, the last statement of a counting loop. */
        private fun stepOf(prog: Prog, loopVar: IrVariable, loop: IrWhileLoop): IrStatement {
            val signed = if (prog.down) -prog.step else prog.step
            val stepConst = if (signed == signed.toInt().toLong()) irConst(loop.startOffset, loop.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, signed.toInt())
                else irConst(loop.startOffset, loop.endOffset, ctx.irBuiltIns.intType, IrConstKind.Long, signed) // `step Int.MAX_VALUE`
            return IrSetValueImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.unitType, loopVar.symbol, stepConst, GoktOrigins.RANGE_STEP)
        }

        /** The statements of the user in the [body] of a `for`, after its loop variable. */
        private fun bodyOf(body: IrContainerExpression): List<IrStatement> {
            val user = body.statements.drop(1)
            return if (user.size == 1 && user[0] is IrBlock && (user[0] as IrBlock).origin == null) (user[0] as IrBlock).statements.toList() else user
        }

        /** `if (some) { for i := .. }` */
        private fun onlyIf(some: IrExpression, block: IrBlock, loopVar: IrVariable, loop: IrWhileLoop): IrStatement =
            IrWhenImpl(block.startOffset, block.endOffset, ctx.irBuiltIns.unitType, IrStatementOrigin.IF).also {
                it.branches += IrBranchImpl(block.startOffset, block.endOffset, some, IrBlockImpl(block.startOffset, block.endOffset, ctx.irBuiltIns.unitType, IrStatementOrigin.FOR_LOOP, listOf(loopVar, loop)))
            }

        /**
         * P-700: the loop over [prog] whose end [last] is no constant but may be the limit of its type ([RangeLimits]). [first] and [last] are read more than once. The step that
         * wraps around is no harm when the loop ends by `!=`: `if a <= b { for i := a; i != b+1; i++ { } }`, which costs nothing per element. It needs a start that the loop cannot
         * reach again; any other start (`Long.MIN_VALUE..end()`) has the guarded form of a constant end ([GoktOrigins.RANGE_FOR_GUARDED]). With a step the last element is computed
         * first, as Kotlin does (`rt.ProgressionLast`).
         */
        private fun limitLoop(
            block: IrBlock, owner: IrFunction, prog: Prog, op: Cmp, stmts: MutableList<IrStatement>, first: IrExpression, last: IrExpression, loopVar: IrVariable, loop: IrWhileLoop, body: IrContainerExpression,
        ): IrExpression? {
            fun IrExpression.copy() = deepCopyWithSymbols()
            val unsigned = loopVar.type.fq() in UNSIGNED_TYPES
            val some = kit.cmp(op, first.copy(), last.copy(), prog.at) ?: return null
            var end = if (prog.exclusive) shapes.minusOne(last.copy()) ?: last.copy() else last.copy()
            if (prog.step > 1 && !unsigned) {
                val f = lib.progressionLast(loopVar.type.fq() ?: return null) ?: return null
                val at = prog.at
                val signed = if (prog.down) -prog.step else prog.step
                val call = IrCallImpl(at.startOffset, at.endOffset, loopVar.type, f, 0, null, null)
                call.arguments[0] = first.copy()
                call.arguments[1] = end
                call.arguments[2] = like(loopVar.type, signed, at)
                val t = kit.temp(owner, call)
                stmts += t
                end = kit.read(t, at)
            }
            val user = bodyOf(body)
            loopVar.initializer = first
            loopVar.isVar = true
            val step = stepOf(prog, loopVar, loop)
            if (shapes.isSmall(prog.first) && prog.step < Int.MAX_VALUE) {
                val past = arithmetic(if (prog.down) "minus" else "plus", end, like(loopVar.type, prog.step, prog.at), prog.at) ?: return null
                loop.condition = kit.notEqual(kit.read(loopVar, loop), past, prog.at)
                loop.origin = GoktOrigins.RANGE_FOR
                loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, user + step)
                stmts += onlyIf(some, block, loopVar, loop)
            } else {
                val i = kit.read(loopVar, loop)
                // of two unsigned numbers the end is not below the element, so the difference is no less than what it is
                val more = if (!unsigned || prog.step == 1L) kit.cmp(if (prog.down) Cmp.GT else Cmp.LT, i, end, prog.at)
                    else arithmetic("minus", end, i, prog.at)?.let { kit.cmp(Cmp.GE, it, like(loopVar.type, prog.step, prog.at), prog.at) }
                loop.condition = some
                loop.origin = GoktOrigins.RANGE_FOR_GUARDED
                val next = IrSetValueImpl(loop.startOffset, loop.endOffset, ctx.irBuiltIns.unitType, loopVar.symbol, more ?: return null, GoktOrigins.RANGE_NEXT)
                loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, user + next + step)
                stmts += loopVar
                stmts += loop
            }
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, stmts)
        }

        /** The constant [n] of the integer type [type]. */
        private fun like(type: IrType, n: Long, at: IrElement): IrExpression =
            if ((type.fq() == "kotlin.Int" || type.fq() == "kotlin.UInt") && n == n.toInt().toLong()) irConst(at.startOffset, at.endOffset, type, IrConstKind.Int, n.toInt())
            else irConst(at.startOffset, at.endOffset, type, IrConstKind.Long, n)

        /** `l + r` or `l - r` ([name]) of two values of one integer type. */
        private fun arithmetic(name: String, l: IrExpression, r: IrExpression, at: IrElement): IrExpression? {
            val f = l.type.classOrNull?.owner?.functions?.firstOrNull { it.name.asString() == name && it.parameters.size == 2 && it.parameters[1].type.fq() == l.type.fq() } ?: return null
            return IrCallImpl(at.startOffset, at.endOffset, f.returnType, f.symbol, 0, if (name == "plus") IrStatementOrigin.PLUS else IrStatementOrigin.MINUS, null).also {
                it.arguments[0] = l
                it.arguments[1] = r
            }
        }

        /** P-479: the end of a range that is a Go constant under a name (`x..MAX` of a `const val`) as the constant it is, so that Q44 applies to it. */
        private fun namedConstant(e: IrExpression): IrConst? {
            if (e is IrConst) return null
            val v = GoConstants.of(e)?.int?.toLong() ?: return null
            return when (e.type.fq()) {
                "kotlin.Long", "kotlin.ULong" -> irConst(e.startOffset, e.endOffset, e.type, IrConstKind.Long, v)
                "kotlin.Int", "kotlin.UInt" -> irConst(e.startOffset, e.endOffset, e.type, IrConstKind.Int, v.toInt()).takeIf { v == v.toInt().toLong() && (v >= 0 || e.type.fq() == "kotlin.Int") } // `UInt.MAX_VALUE` has 64 bits, not the 32 of an `Int` -1
                    ?: irConst(e.startOffset, e.endOffset, e.type, IrConstKind.Long, v)
                else -> null
            }
        }

        /**
         * Q44: the Go loop `for i := a; i <= b; i += s` never ends when `i += s` wraps past the limit of the type before `i <= b` is false
         * (`Long.MAX_VALUE` as end, a `step` that jumps over it). Provable only for a constant end: when it is closer to the limit than
         * the step the loop is guarded, the result is the comparison and its constant of the *next* element (`i <= b - s`, `i < b` for
         * step 1). A bound that is a variable stays a plain loop, unless the source shows that it may be the limit ([RangeLimits], [limitLoop]).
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
                is Long -> irConst(c.startOffset, c.endOffset, c.type, IrConstKind.Long, n)
                is Int -> irConst(c.startOffset, c.endOffset, c.type, IrConstKind.Int, n.toInt())
                is Short -> irConst(c.startOffset, c.endOffset, c.type, IrConstKind.Short, n.toShort())
                is Byte -> irConst(c.startOffset, c.endOffset, c.type, IrConstKind.Byte, n.toByte())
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
                    is Int -> irConst(it.startOffset, it.endOffset, it.type, IrConstKind.Int, n.toInt())
                    is Long -> irConst(it.startOffset, it.endOffset, it.type, IrConstKind.Long, n.toLong())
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
            // P-514: `for ((val value, val key) in map)` reads the properties by name, in any order and also twice
            val byName = destructured && next == 1 && (((body.statements.getOrNull(1) as? IrVariable)?.initializer as? IrCall)?.arguments?.getOrNull(0) as? IrGetValue)?.symbol == first.symbol

            // which collection, and which part of it the loop variables are
            var coll = source
            val srcType = source.type.fq()
            val origin: IrStatementOrigin
            val loopVars: List<IrVariable>
            val call = source as? IrCall
            fun blank(i: Int) = vars.getOrNull(i) ?: dummy(owner, first, "_")
            when {
                call != null && call.symbol.owner.name.asString() == "withIndex" && call.arguments.size == 1 && isCollectionsFunction(call) -> {
                    coll = call.arguments[0]!!
                    // P-808: the element of an inlined `xs.withIndex().forEach { (i, x) -> }`, or of `for (e in xs.withIndex())`, is read by name too
                    if (!destructured || byName) return indexedByName(block, owner, loop, body, coll) ?: notSupported(block, source)
                    origin = GoktOrigins.RANGE_PAIR
                    loopVars = listOf(blank(0), blank(1))
                }
                // P-06: `for ((i, x) in seq.withIndex())` ranges over the Go iter.Seq2 of `rt.SeqIndexed(seq)`; any other use of the call, also `for (p in seq.withIndex())`, is a
                // sequence of `IndexedValue`s (P-496)
                destructured && call != null && call.symbol.owner.name.asString() == "withIndex" && call.arguments.size == 1 && (call.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.sequences" -> {
                    coll = indexedPairs(call) ?: return notSupported(block, source)
                    if (byName) return indexedByName(block, owner, loop, body, coll) ?: notSupported(block, source)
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
                    // P-621: `for (e in map)` is the loop over the entries; the element is made of the key and the value only where it is used as a whole
                    if (!destructured || byName) return entriesLoop(block, owner, source, loop, body) ?: notSupported(block, source)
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

            return rangeLoop(block, owner, loop, body, coll, origin, loopVars, rest)
        }

        /** The Go `range` loop of [origin] over [source]: [loopVars] are its variables, [user] the statements of its body. */
        private fun rangeLoop(block: IrBlock, owner: IrFunction, loop: IrWhileLoop, body: IrContainerExpression, source: IrExpression, origin: IrStatementOrigin, loopVars: List<IrVariable>, user: List<IrStatement>): IrExpression {
            var coll = source
            val stmts = ArrayList<IrStatement>()
            if (!noControlFlow(coll)) {
                val t = kit.temp(owner, coll)
                stmts += t
                coll = kit.read(t, coll)
            }
            val userStmts = if (user.size == 1 && user[0] is IrBlock && (user[0] as IrBlock).origin == null) (user[0] as IrBlock).statements.toList() else user
            val elements = elementTypes(coll, origin)
            val widened = ArrayList<IrStatement>()
            val ranged = loopVars.mapIndexed { i, v ->
                val type = elements.getOrNull(i)?.takeIf { v.name.asString() != "_" } ?: return@mapIndexed v
                if (!convertsElement(type, v, userStmts)) { narrowed(v, type, userStmts); return@mapIndexed v }
                val element = buildVariable(owner, v.startOffset, v.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), type, isVar = false)
                v.origin = IrDeclarationOrigin.DEFINED
                v.initializer = IrGetValueImpl(v.startOffset, v.endOffset, type, element.symbol)
                widened += v
                element
            }
            loop.condition = coll
            loop.origin = origin
            loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, null, ranged + widened + userStmts)
            stmts += loop
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, stmts)
        }

        // ------------------------------------------------------------ elements of two parts (P-497, ADR-0064)

        /** The two parts of the element of a loop over the entries of a map or over `withIndex()`, as variables (null: nothing reads the part), and the body that reads them. */
        private class Parts(val first: IrVariable?, val second: IrVariable?, val body: List<IrStatement>)

        /**
         * Takes the element [element] of a loop apart, so that Go's `range` can give its two parts: `e.key` / `e.component1()` (the getter [names]) read the first, `e.value` /
         * `e.component2()` the second. A part that the body binds first (`val k = e.component1()` of a destructuring) is that variable. Where the body uses the element in any other
         * way, it is made from the two ([make]): `e := rt.Entry[K, V]{Key: key, Value: value}`.
         */
        private fun parts(owner: IrFunction, element: IrVariable, statements: List<IrStatement>, names: Pair<String, String>, types: Pair<IrType, IrType>, make: IrSimpleFunctionSymbol?, makeTypes: List<IrType>, live: LiveValue? = null): Parts? {
            fun part(e: IrExpression?): Int {
                val c = e as? IrCall ?: return 0
                if ((c.arguments.getOrNull(0) as? IrGetValue)?.symbol != element.symbol) return 0
                return when (c.symbol.owner.name.asString()) { "<get-${names.first}>", "component1" -> 1; "<get-${names.second}>", "component2" -> 2; else -> 0 }
            }
            val writes = live?.let { MapWrites(it.map) }
            val body = statements.toMutableList()
            // P-845: an object in an inlined lambda of the body
            if (writes != null && body.any(writes::writesWalked)) arguments.share(body, setOf(element.symbol))
            val objects = AnonymousObjects.madeIn(body) // P-840: their reads count, and are replaced, like those of the body
            val stale = writes?.staleReads(body, setOf(element.symbol), null, partOf = ::part) ?: emptySet()
            // P-630: where a key may be removed in the body, a read of the map falls back to the value of the step, so the variable is needed
            val removes = stale.isNotEmpty() && writes!!.mayRemove(body)
            var whole = false
            val read = booleanArrayOf(false, false)
            for (st in body + objects) st.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) {
                    if (expression.symbol != element.symbol) return
                    if (expression in stale) { read[0] = true; if (removes) read[1] = true } else whole = true
                }
                override fun visitCall(expression: IrCall) {
                    val n = part(expression)
                    if (n == 0) super.visitCall(expression) else if (expression in stale) { read[0] = true; if (removes) read[1] = true } else read[n - 1] = true
                }
            }, null)
            /** The reads in [stale] as reads of the map by the key [key]; a whole entry is made new there. */
            fun current(statements: MutableList<IrStatement>, key: IrVariable, value: IrVariable?) {
                fun now(at: IrElement, fallback: IrExpression?) = live!!.read(kit.read(key, at), fallback)
                val last = if (removes) writes.beforeRemovals(owner, kit, statements, kit.read(value!!, value)) { now(value, it) } else null
                val step = last ?: value
                val reads = object : IrElementTransformerVoid() {
                    fun value(at: IrElement) = now(at, if (removes) kit.read(step!!, at) else null)
                    override fun visitCall(expression: IrCall): IrExpression = if (expression in stale) value(expression) else super.visitCall(expression)
                    override fun visitGetValue(expression: IrGetValue): IrExpression {
                        if (expression !in stale) return expression
                        return entry(expression, make!!, makeTypes, element.type, kit.read(key, expression), value(expression))
                    }
                }
                for (i in statements.indices) statements[i] = statements[i].transform(reads, null) as IrStatement
                for (c in objects) c.transformChildren(reads, null)
                last?.let { statements.add(0, it) }
            }
            if (whole) {
                val a = named(owner, element, names.first, types.first, body)
                val c = named(owner, element, names.second, types.second, body)
                element.initializer = entry(element, make ?: return null, makeTypes, element.type, kit.read(a, element), kit.read(c, element))
                if (element.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) element.origin = IrDeclarationOrigin.DEFINED
                val all = body.toMutableList()
                if (stale.isNotEmpty()) current(all, a, c)
                return Parts(a, c, listOf(element) + all)
            }
            val vars = arrayOfNulls<IrVariable>(2)
            var k = 0
            while (k < body.size) {
                val v = body[k] as? IrVariable ?: break
                val n = part(v.initializer).takeIf { it > 0 && !v.isVar && v.initializer !in stale } ?: break
                if (vars[n - 1] != null) break
                vars[n - 1] = v
                k++
            }
            val rest = body.subList(k, body.size).toMutableList()
            if (read[0] && vars[0] == null) vars[0] = named(owner, element, names.first, types.first, body)
            if (read[1] && vars[1] == null) vars[1] = named(owner, element, names.second, types.second, body)
            val reads = object : IrElementTransformerVoid() {
                override fun visitCall(expression: IrCall): IrExpression {
                    val n = part(expression)
                    if (n == 0 || expression in stale) return super.visitCall(expression)
                    return kit.read(vars[n - 1]!!, expression)
                }
            }
            if (stale.isNotEmpty()) current(rest, vars[0]!!, vars[1])
            for (i in rest.indices) rest[i] = rest[i].transform(reads, null) as IrStatement
            for (c in objects) c.transformChildren(reads, null)
            return Parts(vars[0], vars[1], rest)
        }

        /** How a loop over a map reads the value that the key has now. */
        private class LiveValue(val map: IrType, val read: (key: IrExpression, fallback: IrExpression?) -> IrExpression)

        private fun entry(at: IrElement, make: IrSimpleFunctionSymbol, types: List<IrType>, type: IrType, key: IrExpression, value: IrExpression): IrExpression =
            IrCallImpl(at.startOffset, at.endOffset, type, make, types.size, null, null).also { m ->
                types.forEachIndexed { i, t -> m.typeArguments[i] = t }
                m.arguments[0] = key
                m.arguments[1] = value
            }

        /** A variable for a part of an element, called [base] unless the function has that name already. */
        private fun named(owner: IrFunction, at: IrElement, base: String, type: IrType, body: List<IrStatement>): IrVariable {
            return buildVariable(owner, at.startOffset, at.endOffset, IrDeclarationOrigin.FOR_LOOP_VARIABLE, freeName(owner, body, base), type, isVar = false)
        }

        /** The element variable of a loop and the statements after it, without a `<destruct>` temporary's wrapping block. */
        private fun userBody(body: IrContainerExpression): List<IrStatement> {
            val user = body.statements.drop(1)
            // the components of a destructured element stand before the block of the body
            val last = user.lastOrNull()
            var statements = if (last is IrBlock && last.origin == null && user.dropLast(1).all { it is IrVariable }) user.dropLast(1) + last.statements else user
            // P-808: the inlined lambda of `forEach { (i, x) -> }` is a block of its own in the block of the loop
            while (true) statements = (statements.singleOrNull() as? IrBlock)?.takeIf { it.origin == null }?.statements ?: return statements
        }

        private fun typeParameter(t: IrType): String = "a value of the type parameter " + ((t.classifierOrNull?.owner as? org.jetbrains.kotlin.ir.declarations.IrTypeParameter)?.name ?: "?")

        private fun isEntries(source: IrExpression): Boolean = (source as? IrCall)?.symbol?.owner?.name?.asString() == "<get-entries>" && IterableSources.mapOfView(source) != null

        /** `for (e in m.entries)`: Go's `range` over the map, `for key, value := range m`; no copy of the entries (P-497). */
        private fun entriesLoop(block: IrBlock, owner: IrFunction, map: IrExpression, loop: IrWhileLoop, body: IrContainerExpression): IrExpression? {
            val element = body.statements[0] as IrVariable
            // a defined Go map type (`url.Values`) has no type arguments of its own; the element says what the two parts are
            val args = ((map.type as? IrSimpleType)?.arguments?.takeIf { it.size == 2 } ?: (element.type as? IrSimpleType)?.arguments)?.map { (it as? IrTypeProjection)?.type } ?: return null
            val k = args.getOrNull(0) ?: return null
            val v = args.getOrNull(1) ?: return null
            // the value is read again from the map where the body may have written it: the map is then the one the loop walks, also when its variable changes
            var walked = map
            var kept: IrVariable? = null
            val read = lib.mapReads(map.type.fq() ?: "")?.takeIf { element.ofStdlibLoop != true }?.let { get ->
                LiveValue(map.type) { key, fallback ->
                    if (kept == null && !((walked as? IrGetValue)?.symbol?.owner.let { it != null && (it !is IrVariable || !it.isVar) })) {
                        kept = kit.temp(owner, map).also { walked = kit.read(it, map) }
                    }
                    get.read(walked.deepCopyWithSymbols(), key, fallback, listOf(k, v))
                }
            }
            val p = parts(owner, element, userBody(body), "key" to "value", k to v, lib.mapEntry, listOf(k, v), read) ?: return null
            val vars = listOf(p.first ?: dummy(owner, element, "_"), p.second ?: dummy(owner, element, "_"))
            for (x in vars) { x.initializer = null; x.origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE }
            CapturedTemporaries.name(owner, p.body)
            val lowered = rangeLoop(block, owner, loop, body, walked, GoktOrigins.RANGE_PAIR, vars, p.body) as IrBlock
            kept?.let { lowered.statements.add(0, it) }
            return lowered
        }

        /**
         * `for ((i, x) in source.withIndex())` over anything but a list or an array, whose `range` gives the index itself: the loop over [inner] with a counter,
         * `i := -1; for x := range s { i++; ... }`, or `_t1 := -1; for ... { _t1++; i := _t1; ... }` when a function literal keeps `i` (P-497). An index that nothing reads is not counted.
         */
        private fun indexedLoop(block: IrBlock, owner: IrFunction, iterVar: IrVariable, loop: IrWhileLoop, body: IrContainerExpression, inner: IrExpression): IrExpression? {
            val element = body.statements[0] as IrVariable
            val type = ((element.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return null
            val next = element.initializer as? IrCall ?: return null
            val p = parts(owner, element, userBody(body), "index" to "value", ctx.irBuiltIns.intType to type, lib.indexedValue, listOf(type)) ?: return null
            val fq = inner.type.fq()
            if (fq != null && (fq.startsWith("kotlin.collections.") && fq.removePrefix("kotlin.collections.") in LISTS || fq == "kotlin.enums.EnumEntries" || Builtins.isArrayClass(fq)) && IterableSources.mapOfView(inner) == null) {
                val vars = listOf(p.first ?: dummy(owner, element, "_"), p.second ?: dummy(owner, element, "_"))
                for (x in vars) { x.initializer = null; x.origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE }
                return rangeLoop(block, owner, loop, body, inner, GoktOrigins.RANGE_PAIR, vars, p.body)
            }
            val x = p.second ?: buildVariable(owner, element.startOffset, element.endOffset, IrDeclarationOrigin.FOR_LOOP_VARIABLE, Name.identifier("_"), type, isVar = false)
            // the same loop over the source itself: the types of the iterator and of its element are those of the source
            val iterCall = iterVar.initializer as IrCall
            iterCall.arguments[0] = inner
            iterCall.type = iterCall.type.classOrNull!!.typeWith(type)
            iterVar.type = iterCall.type
            next.type = type
            for (r in listOf(next.arguments[0], (loop.condition as? IrCall)?.arguments?.getOrNull(0))) (r as? IrGetValue)?.type = iterVar.type
            x.initializer = next
            x.origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE
            val stmts = ArrayList<IrStatement>()
            val head = ArrayList<IrStatement>()
            p.first?.let { index ->
                val kept = keptByFunction(index, p.body)
                val counter = if (kept) buildVariable(owner, index.startOffset, index.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), ctx.irBuiltIns.intType, isVar = true) else index
                counter.isVar = true
                counter.initializer = irConst(index.startOffset, index.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, -1)
                if (!kept) counter.origin = IrDeclarationOrigin.DEFINED
                stmts += counter
                head += increment(counter, element)
                if (kept) {
                    index.origin = IrDeclarationOrigin.DEFINED
                    index.initializer = kit.read(counter, element)
                    head += index
                }
            }
            loop.body = IrBlockImpl(body.startOffset, body.endOffset, ctx.irBuiltIns.unitType, body.origin, listOf(x) + head + p.body)
            val walk = IrBlockImpl(block.startOffset, block.endOffset, block.type, IrStatementOrigin.FOR_LOOP, listOf(iterVar, loop))
            val lowered = lowerFor(walk) ?: walk.also { elementOfSource(it); if (x.name.asString() == "_") x.name = Name.identifier("_t"); x.origin = if (x.name.asString() == "_t") IrDeclarationOrigin.IR_TEMPORARY_VARIABLE else IrDeclarationOrigin.DEFINED }
            if (stmts.isEmpty()) return lowered
            return IrBlockImpl(block.startOffset, block.endOffset, block.type, null, stmts + lowered)
        }

        /** True when a function literal, a local function or a class in [body] reads [v]: it keeps the variable, which Go would change under it. */
        private fun keptByFunction(v: IrVariable, body: List<IrStatement>): Boolean {
            var kept = false
            for (st in body) st.accept(object : IrVisitorVoid() {
                private var depth = 0
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
                override fun visitClass(declaration: IrClass) { depth++; super.visitClass(declaration); depth-- }
                override fun visitGetValue(expression: IrGetValue) { if (depth > 0 && expression.symbol == v.symbol) kept = true }
            }, null)
            return kept || AnonymousObjects.madeIn(body).any { v in AnonymousObjects.analyze(it).captures }
        }

        private fun increment(v: IrVariable, at: IrElement): IrStatement {
            val plus = ctx.irBuiltIns.intClass.owner.functions.first { it.name.asString() == "plus" && it.parameters.size == 2 && it.parameters[1].type.fq() == "kotlin.Int" }
            val sum = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, plus.symbol, 0, IrStatementOrigin.PLUS, null)
            sum.arguments[0] = kit.read(v, at)
            sum.arguments[1] = irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.intType, IrConstKind.Int, 1)
            return IrSetValueImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.unitType, v.symbol, sum, IrStatementOrigin.POSTFIX_INCR)
        }

        /** P-514: `for ((val value, val index) in xs.withIndex())`: `for index, value := range xs`; [coll] is what Go ranges over. */
        private fun indexedByName(block: IrBlock, owner: IrFunction, loop: IrWhileLoop, body: IrContainerExpression, coll: IrExpression): IrExpression? {
            val element = body.statements[0] as IrVariable
            val type = ((element.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return null
            val p = parts(owner, element, userBody(body), "index" to "value", ctx.irBuiltIns.intType to type, lib.indexedValue, listOf(type)) ?: return null
            val vars = listOf(p.first ?: dummy(owner, element, "_"), p.second ?: dummy(owner, element, "_"))
            for (x in vars) { x.initializer = null; x.origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE }
            return rangeLoop(block, owner, loop, body, coll, GoktOrigins.RANGE_PAIR, vars, p.body)
        }

        /** The call `seq.indexedPairs()` of the stdlib for `seq.withIndex()` ([call]), or null when the stdlib has no such function. */
        private fun indexedPairs(call: IrCall): IrCall? {
            val f = (call.symbol.owner.parent as? IrFile)?.declarations?.firstOrNull { it is IrSimpleFunction && it.name.asString() == "indexedPairs" } as? IrSimpleFunction ?: return null
            return IrCallImpl(call.startOffset, call.endOffset, call.type, f.symbol, call.typeArguments.size, call.origin).also { c ->
                call.typeArguments.forEachIndexed { i, t -> c.typeArguments[i] = t }
                c.arguments[0] = call.arguments[0]
            }
        }

        /** The types of the elements that Go's `range` over [coll] gives to the loop variables of [origin]; null where the type does not say it. */
        private fun elementTypes(coll: IrExpression, origin: IrStatementOrigin): List<IrType?> {
            val t = coll.type as? IrSimpleType ?: return emptyList()
            val fq = t.fq() ?: return emptyList()
            if (!fq.startsWith("kotlin.")) return emptyList()
            val b = ctx.irBuiltIns
            val primitive = b.primitiveArrayElementTypes[t.classOrNull] ?: b.charType.takeIf { fq == "kotlin.String" }
            val args = if (primitive != null) listOf(primitive) else t.arguments.map { (it as? IrTypeProjection)?.type }
            val map = fq.removePrefix("kotlin.collections.") in MAPS
            return when (origin) {
                GoktOrigins.RANGE_PAIR -> if (map) args else listOf(null, args.singleOrNull())
                GoktOrigins.RANGE_VALUE -> listOf(if (map) args.getOrNull(1) else args.singleOrNull())
                else -> listOf(args.firstOrNull())
            }
        }

        /**
         * P-481 (Q1220): `for (x: Int? in ints)`, and the loops of an inlined function whose `T` is wider than the elements (`assertContentEquals(ints, nullableInts)`): the
         * variable has another Go type than the [element], so it is a variable of its own, `x := rt.Ptr(_t1)`. An element that is only widened (`x: Any` of an `Int`) stays the
         * variable of the `range`, as Go converts it at every use, unless [body] tests or casts it or makes another variable of it, which needs the declared type.
         */
        private fun convertsElement(element: IrType, v: IrVariable, body: List<IrStatement>): Boolean {
            // the Go names of the user's classes are not made yet, so a box is asked for by the kind of the class and not by its Go type
            fun form(t: IrType): Int {
                if (!t.isMarkedNullable()) return 0
                if (TypeMapper.isOpt(t)) return 2
                if (TypeMapper.isBoxed(t)) return 1
                val c = t.classOrNull?.owner ?: return 0
                return if (GoStub.isStubClass(c)) { if (GoStub.isValue(c) && !GoStub.isFuncType(c)) 1 else 0 }
                    else if (c.isValue) { if (TypeMapper.isMultiFieldValueClass(c)) 2 else 1 }
                    else if (c.kind == ClassKind.ENUM_CLASS) 1 else 0
            }
            if (form(element) != form(v.type)) return true
            if (otherTypeParameter(element, v.type)) return true
            if (element.classifierOrNull == v.type.classifierOrNull) return false
            var needed = false
            fun reads(e: IrExpression?) = (e as? IrGetValue)?.symbol == v.symbol
            val visitor = object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!needed) element.acceptChildren(this, null) }
                override fun visitTypeOperator(expression: IrTypeOperatorCall) { if (reads(expression.argument)) needed = true else super.visitTypeOperator(expression) }
                override fun visitVariable(declaration: IrVariable) { if (reads(declaration.initializer)) needed = true else super.visitVariable(declaration) }
            }
            for (s in body) s.accept(visitor, null)
            return needed
        }

        /**
         * P-784: the variable [v] of the `range` holds the element as it is: a `*Sq` where Kotlin declares a `Shape?` (`for (q: Shape? in squares)`, `squares.map<Shape?, R> { }`). [v] and its reads in
         * [body] get the type [element], so that a place that needs a `Shape?` converts it: a nil `*Sq` is the nil interface there, and `--prod` asserts nothing on a value that is no interface.
         */
        private fun narrowed(v: IrVariable, element: IrType, body: List<IrStatement>) {
            val from = v.type.classOrNull ?: return
            if (!element.isSubtypeOfClass(from) || TypeMapper.withIdentityNames { TypeMapper.map(v.type).let { it == null || it == TypeMapper.map(element) } }) return
            v.type = element
            for (s in body) s.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) expression.type = v.type }
            }, null)
        }

        /** P-587: true when [to] has a type parameter where [from] has another one (`S` and `T`, `Pair<String, S>` and `Pair<String, T>` with `S : T`): two Go types. */
        private fun otherTypeParameter(from: IrType, to: IrType): Boolean {
            val (a, b) = (from.classifierOrNull ?: return false) to (to.classifierOrNull ?: return false)
            if (a is IrTypeParameterSymbol && b is IrTypeParameterSymbol) return a != b
            val (x, y) = ((from as? IrSimpleType)?.arguments ?: return false) to ((to as? IrSimpleType)?.arguments ?: return false)
            return a == b && x.size == y.size && x.indices.any { i -> otherTypeParameter((x[i] as? IrTypeProjection)?.type ?: return@any false, (y[i] as? IrTypeProjection)?.type ?: return@any false) }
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
            // P-720: `for (x in t)` of a `T : Iterable<X>` or `T : Iterator<X>` calls the methods of the bound
            TypeMapper.typeParameter(source.type)?.let { tp -> return tp.superTypes.any { TypeMapper.isIterator(it) || StdlibBounds.isIterable(it) } }
            val fq = (source.type.classOrNull?.owner ?: return false).kotlinFqName.asString()
            // `for (x in it)` over an iterator (S3-19), also a cursor of a list (P-498): its own methods
            if (fq.startsWith("kotlin.collections.") && fq.endsWith("Iterator") || fq == "kotlin.collections.ArrayDeque") return true
            // an `Iterable` value is the rt interface (Q124): the loop calls its iterator(); `withIndex()` is read apart (its result is a pair walk)
            if (fq == "kotlin.collections.Iterable" || fq == "kotlin.collections.MutableIterable") return !(source is IrCall && source.symbol.owner.name.asString() == "withIndex")
            return !fq.startsWith("kotlin.")
        }

        /** P-780: the elements of `val a: Iterable<Any> = 1..3` are of a wider type than the bounds; a list of the range has them. */
        private fun otherBound(element: IrType): String =
            "for loop over a range of ${TypeMapper.typeText(element)} with a bound of another type: make a list of the range first, `(a..b).toList()`"

        private fun notSupported(block: IrBlock, source: IrExpression): IrExpression? {
            val rangeType = source.type.classOrNull?.owner?.kotlinFqName?.asString()?.let { it.startsWith("kotlin.ranges.") && it.endsWith("Progression") || it.endsWith("Range") } == true
            // P-123: the body of `IntProgression.map { }` of the stdlib loops over its receiver; it is only ever used inlined, where the receiver is the range expression of the call
            // (P-497: the same for `C.onEach { }`, `M.onEach { }`, whose receiver is a type parameter until it is inlined)
            // (P-506: and of a body over a `MapLike`, which the inlined copies have the class of the argument for)
            val like = source.type.classOrNull?.owner?.kotlinFqName?.asString() in LikeReceivers.LIKE
            if (like && file.fileEntry.name.startsWith("<stdlib>")) return null
            if ((rangeType || source.type.classOrNull == null) && source is IrGetValue && file.fileEntry.name.startsWith("<stdlib>")) return null
            if (rangeType) returnedRange(source)?.let { report(block, it); return null }
            if (rangeType && source is IrGetValue) {
                report(block, "for loop over ${if (source.type.classOrNull == null) typeParameter(source.type) else TypeMapper.typeText(source.type)}: a range that is a parameter, a property, a `var`, or a `val` that is also passed on (a range is never an object: write it at the call, `(a..b).map { }`, or keep it in a local `val` that is only read)")
                return null
            }
            report(block, "for loop over ${if (source.type.classOrNull == null) typeParameter(source.type) else TypeMapper.typeText(source.type)} (supported: ranges `a..b`, `until`, `downTo`, `step`, List / Set / Map / Array / String, `withIndex()`, `indices`, `keys`, `values`)")
            return null
        }

        /**
         * P-820: the message for a loop over the range that a function or property of the program gives, also an own `operator fun rangeTo`, whose loop looks like one over a range that is
         * written there: itself, in a `val`, or as the receiver of `step` / `reversed()`. Null for any other [source].
         */
        private fun returnedRange(source: IrExpression): String? {
            var e: IrExpression = (source as? IrGetValue)?.let { (it.symbol.owner as? IrVariable)?.initializer } ?: source
            while (e is IrCall && (e.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.ranges") e = e.arguments.firstOrNull() ?: return null
            val callee = (e as? IrCall)?.symbol?.owner ?: return null
            if (callee.fileOrNull?.let(UserCode::isUser) != true) return null
            val range = TypeMapper.typeText(callee.returnType)
            val element = range.removeSuffix("?").removeSuffix("Range").removeSuffix("Progression")
            val property = callee.correspondingPropertySymbol?.owner
            return if (property != null) "for loop over the $range `${property.name.asString()}`: a range is no Go value, so a property cannot hold one; make it a List<$element>, `(first..last).toList()`, or write the two bounds in the loop, `for (i in first..last)`"
            else "for loop over the $range that `${callee.name.asString()}` returns: a range is no Go value, so a function cannot return one; return a List<$element>, `(first..last).toList()`, or write the two bounds in the loop, `for (i in first..last)`"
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
    }
}
