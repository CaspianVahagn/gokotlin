package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import java.math.BigInteger
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid


/**
 * S2-06: makes every argument of a `@GoIntrinsic` call be evaluated exactly once, in Kotlin's order, however the template writes it
 * (`$0 = append($0, $1)` writes `$0` twice, `$0[$1:]` after `$1` would reorder, a template may drop an argument).
 *
 * An argument that the template writes more than once and that is not a plain read (a call, an operator on a call ...) is moved into
 * a temporary `_t<n>` before the call; one the template does not write at all is evaluated for its effect (a pure one is dropped);
 * when the template changes the order of two arguments that are not plain reads, all of them are moved. The result is a block
 * [GoktOrigins.INTRINSIC_ARGS] `{ val _t1 = a; call(_t1, ...) }` the expression lowering flattens; a call that needs nothing is untouched.
 */
class IntrinsicLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        val checks = module.files.filter { it.packageFqName.asString() == "gokotlin.internal" }.flatMap { it.declarations }
            .filterIsInstance<IrSimpleFunction>().filter { it.name.asString().startsWith("check") }.associateBy { it.name.asString() }
        val answers = CalleeAnswers()
        for (file in module.files) file.transformChildrenVoid(Rewriter(ctx, file, kit, checks, answers))
    }

    private class Rewriter(private val ctx: GoktContext, private val file: IrFile, private val kit: IrKit, private val checks: Map<String, IrSimpleFunction>, private val answers: CalleeAnswers) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        /** Of the outermost function around the call, so that what a lambda beside it changes is known; made when the first call asks. */
        private var effects: Lazy<Effects>? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            val outer = effects
            fn = declaration
            if (saved == null) effects = lazy { Effects(declaration, answers) }
            try { return super.visitFunction(declaration) } finally { fn = saved; effects = outer }
        }

        // P-879: the initializer of a top-level or companion property and the arguments of an enum entry, where the temporaries need a function around the expression
        override fun visitField(declaration: IrField): IrStatement = declaration.also { f -> f.initializer?.let { hosted(it, GoktOrigins.INIT_FUNC) } }

        override fun visitEnumEntry(declaration: IrEnumEntry): IrStatement {
            declaration.correspondingClass?.transform(this, null)
            declaration.initializerExpression?.let { hosted(it, GoktOrigins.ENTRY_ARGS) }
            return declaration
        }

        private fun hosted(body: IrExpressionBody, origin: IrStatementOrigin) {
            val init = body.expression
            if (fn != null || init is IrConst || init is IrBlock && init.origin == origin) { body.transformChildrenVoid(this); return }
            // tried on a copy first: an initializer that needs no temporaries stays what it was
            val needed = needsStatements(inFunction(init.deepCopyWithSymbols(file)).second)
            if (!needed) { body.transformChildrenVoid(this); return }
            val (host, _) = inFunction(init)
            body.expression = IrBlockImpl(init.startOffset, init.endOffset, init.type, origin).apply { statements += host }
        }

        /** A function that returns [init], rewritten as its body, and what it returns now. */
        private fun inFunction(init: IrExpression): Pair<IrFunction, IrExpression> {
            val host = initialiserFunction(init, ctx, file)
            visitFunction(host)
            return host to ((host.body as IrBlockBody).statements.single() as IrReturn).value
        }

        private fun needsStatements(e: IrExpression): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitFunction(declaration: IrFunction) {}
                override fun visitContainerExpression(expression: IrContainerExpression) { if (expression.origin == GoktOrigins.INTRINSIC_ARGS && expression.statements.size > 1) found = true else super.visitContainerExpression(expression) }
            }, null)
            return found
        }

        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            expression.transformChildrenVoid(this)
            val owner = fn ?: return expression
            val spec = Builtins.intrinsic(expression.symbol.owner) ?: return expression
            val bounds = rejectedBounds(expression, listOfNotNull(spec.target, spec.into).joinToString(" "))
            if (bounds.isEmpty()) return expression
            val pre = ArrayList<IrStatement>()
            for (i in 0 until expression.arguments.size) {
                val a = expression.arguments[i] ?: continue
                if (i !in bounds && rereadable0(a)) continue
                val t = kit.temp(owner, a)
                pre += t
                expression.arguments[i] = kit.read(t, a)
            }
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, pre + expression)
        }

        /**
         * P-479 (P-77, P-231): the arguments of [c] that Go rejects as the constants they are: a negative index, slice bound or size in the template
         * [target] (`$0[$1]`, `$0[$1:$2]`, `make($R, $0)`), slice bounds out of order, a bound past the end of a constant string. Bound to locals,
         * they fail at run time as Kotlin does.
         */
        private fun rejectedBounds(c: IrFunctionAccessExpression, target: String): Set<Int> {
            val args = c.arguments
            fun int(i: Int) = args.getOrNull(i)?.let { GoConstants.ofValue(it) }?.int
            val out = LinkedHashSet<Int>()
            fun negative(i: Int) { if ((int(i)?.signum() ?: 0) < 0) out += i }
            SIZE.find(target)?.let { negative(it.groupValues[1].toInt()) }
            val receiver = args.getOrNull(0) ?: return out
            if (TypeMapper.map(receiver.type) is GoType.Map) return out
            val length = (GoConstants.ofValue(receiver)?.value as? String)?.toByteArray(Charsets.UTF_8)?.size?.toBigInteger()
            if (DELETE_AT.containsMatchIn(target)) negative(1)
            var pastEnd = false
            for (m in INDEXED.findAll(target)) {
                val lo = m.groupValues[1].toInt()
                val hi = m.groupValues[2].toIntOrNull()
                val from = int(lo)
                val to = hi?.let(::int)
                // a negative bound, or bounds out of order: both are bound to locals
                if ((from?.signum() ?: 0) < 0 || (to?.signum() ?: 0) < 0 || (from != null && to != null && from > to)) { out += lo; hi?.let(out::add) }
                if (length != null && (from != null && from > length || to != null && to > length)) pastEnd = true
            }
            // a constant string that a constant bound does not fit is bound itself
            if (length != null && (pastEnd || out.isNotEmpty())) out += 0
            return out
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val owner = fn ?: return expression
            val spec = Builtins.intrinsic(expression.symbol.owner)
            if (spec == null) {
                // P-479: `a[-1]` of an array
                val kind = Builtins.classify(expression.symbol.owner, expression.arguments.size) as? CalleeKind.ArrayOp ?: return expression
                val index = expression.arguments.getOrNull(1) ?: return expression
                if (kind.op == "size" || (GoConstants.ofValue(index)?.int?.signum() ?: 0) >= 0) return expression
                val t = kit.temp(owner, index)
                expression.arguments[1] = kit.read(t, index)
                return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, listOf<IrStatement>(t, expression))
            }
            if (provenCheck(expression)) return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, emptyList())
            val args = expression.arguments
            val n = args.size
            fun rereadable(e: IrExpression) = e is IrConst || e is IrGetValue || e is IrGetField || e is IrVararg ||
                // P-473: not the getter of a lazy companion, which would run twice (`*ConfigMade() = append(*ConfigMade(), x)`)
                (e is IrCall && (Builtins.classify(e.symbol.owner, e.arguments.size) as? CalleeKind.PropertyRead)?.let { !isLazyCompanionRead(it.property) } == true && e.arguments.all { it == null || rereadable0(it) }) ||
                kit.isStable(e) || isStableField(e) || goSlicePlace(e, args) // P-473: `*c.items = append(*c.items, x)` of a `val items`
            // P-141: the read of an intrinsic `val` (`Dispatchers.Unconfined`, the ignored context of `launch(context) { }`) runs nothing: dropping it leaves the block where it is
            fun droppable(e: IrExpression): Boolean = kit.isPure(e) ||
                (e is IrCall && e.symbol.owner.correspondingPropertySymbol?.owner?.isVar == false && Builtins.intrinsic(e.symbol.owner) != null && e.arguments.all { it == null || droppable(it) })
            // a member of a companion object is package-level: its dispatch receiver is no argument of the template (Q146, as in IrToGo.expandIntrinsic)
            val callee = expression.symbol.owner
            val receiver = if ((callee.parent as? IrClass)?.isCompanion == true && callee.dispatchReceiverParameter != null) 1 else 0
            val uses = (0 until n).map { if (it < receiver) 0 else spec.uses(it - receiver, n - receiver) }
            val ordered = spec.inCallOrder(n - receiver)
            val moving = (receiver until n).filter { i -> args[i]?.let { !rereadable(it) } == true }
            // P-473: Go leaves open whether `*b.Items` in `append(*b.Items, b.Grow())` is read before the call runs, which may append to the same list: such an argument is evaluated first
            fun bits(i: Int) = effects!!.value.of(args[i])
            val changedByCall = (receiver until n).any { i -> uses[i] > 1 && args[i]?.let(::isStableField) == true } && moving.any { i -> bits(i) and Effects.RUNS != 0 }
            // P-484: an argument check of an intrinsic that constants do not prove: the arguments, then the check, then the call
            val check = argumentCheck(expression)
            val needed = check != null && moving.isNotEmpty() || changedByCall || (0 until n).any { i -> val a = args[i]; a != null && ((uses[i] > 1 && !rereadable(a)) || (uses[i] == 0 && i >= receiver && !droppable(a))) } ||
                (!ordered && moving.size > 1)
            // P-77, P-231, P-479: `"hello".substring(1, 9)`, `xs.subList(2, 1)`, `s.substring(-1)`: Go rejects the constants, they are bound to locals
            val bounds = rejectedBounds(expression, listOfNotNull(spec.target, spec.into).joinToString(" "))
            if (!needed && bounds.isEmpty() && check == null) return expression

            // P-476: a read that stays in the call is evaluated after the arguments that move: it moves too when one of them may change what it reads (`xs.subList(n, bump())`, `xs.subList(n, ++n)`)
            fun overtaken(i: Int): Boolean {
                val a = bits(i)
                val later = (i + 1 until n).filter { args[it]?.let { x -> !rereadable(x) } == true }.fold(0) { b, j -> b or bits(j) }
                return (a and Effects.SHARED != 0 && later and Effects.RUNS != 0) || (a and Effects.VARIABLE != 0 && later and Effects.WRITES != 0)
            }

            val pre = ArrayList<IrStatement>()
            for (i in 0 until n) {
                val a = args[i] ?: continue
                if (uses[i] == 0) {
                    if (i >= receiver && !droppable(a)) pre += a
                    continue
                }
                if (rereadable(a) && i !in bounds && !overtaken(i)) continue
                // P-484: with a check, what the call keeps is evaluated after it: an argument the check does not read may stay when it can do nothing and read nothing that changes
                if (check != null && i !in check.second && i !in bounds && uses[i] == 1 && bits(i) and (Effects.RUNS or Effects.FAILS or Effects.SHARED or Effects.VARIABLE) == 0) continue
                val t = kit.temp(owner, a)
                pre += t
                args[i] = kit.read(t, a)
            }
            check?.let { (test, reads) ->
                reads.forEachIndexed { k, i -> test.arguments[k] = args[i]!!.deepCopyWithSymbols(owner) }
                pre += test
            }
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, pre + expression)
        }

        /**
         * P-484: the check of the intrinsic [c] with the indices of the arguments it reads, when the function has one (the stdlib's inline functions
         * call theirs themselves) and constants do not prove it.
         */
        private fun argumentCheck(c: IrCall): Pair<IrCall, List<Int>>? {
            val callee = c.symbol.owner
            val pkg = (callee.parent as? IrPackageFragment)?.packageFqName?.asString() ?: return null
            val (name, reads) = when ("$pkg.${callee.name.asString()}") {
                "kotlin.collections.subList" -> "checkSubList" to listOf(1, 2)
                "kotlin.copyOfRange" -> "checkCopyRange" to listOf(1, 2)
                "kotlin.decodeToString" -> if (callee.parameters.size == 3) "checkDecodeRange" to listOf(1, 2) else return null
                "kotlin.text.repeat" -> "checkRepeatCount" to listOf(1)
                else -> return null
            }
            val f = checks[name] ?: return null
            if (reads.any { c.arguments.getOrNull(it) == null }) return null
            val test = IrCallImpl(c.startOffset, c.endOffset, f.returnType, f.symbol, 0, null, null)
            reads.forEachIndexed { k, i -> test.arguments[k] = c.arguments[i] }
            return if (provenCheck(test)) null else test to reads
        }

        /**
         * P-474, P-484: an argument check of the stdlib (`checkRange` of `coerceIn`, the `check...` of `gokotlin.internal`) that constants prove to
         * pass, so no Go is written for it.
         */
        private fun provenCheck(c: IrCall): Boolean {
            val callee = c.symbol.owner
            val name = callee.name.asString()
            if (!name.startsWith("check")) return false
            val pkg = (callee.parent as? IrPackageFragment)?.packageFqName?.asString()
            val args = c.arguments
            fun value(i: Int) = args.getOrNull(i)?.let(::constantValue)
            fun int(i: Int) = value(i) as? BigInteger
            if (pkg == "kotlin.ranges") return (name == "checkRange" || name == "checkComparableRange") && args.size == 2 && ordered(value(0), value(1))
            if (pkg != "gokotlin.internal") return false
            return when (name) {
                "checkElementCount", "checkCharCount", "checkRepeatCount", "checkCapacity", "checkInitialCapacity" -> int(0)?.let { it.signum() >= 0 } == true
                "checkChunkSize", "checkWindowSize" -> int(0)?.let { it.signum() > 0 } == true
                // the bounds themselves are tested by the Go slice expression, only their order here
                "checkSubList", "checkCopyRange", "checkDecodeRange" -> ordered(value(0), value(1))
                // `fill(x)` with the default bounds: from 0 to the size of the array that is filled
                "checkFill" -> int(0)?.signum() == 0 && args[1]?.let(::sizeOf)?.let { it == args[2]?.let(::sizeOf) } == true
                else -> false
            }
        }

        private fun ordered(min: Any?, max: Any?): Boolean = when {
            min is BigInteger && max is BigInteger -> min <= max
            min is Double && max is Double -> !(min > max)
            // Go orders strings by code point, Kotlin by UTF-16 unit: both must agree
            min is String && max is String -> min <= max && min.codePoints().toArray().let { a -> java.util.Arrays.compare(a, max.codePoints().toArray()) <= 0 }
            else -> false
        }

        /** The value of a Go constant expression, or of a `val` that holds one (the temporary the inliner makes for it). */
        private fun constantValue(e: IrExpression): Any? =
            GoConstants.of(e)?.value ?: (e as? IrGetValue)?.let { initializerOfVal(it) }?.let(::constantValue)

        private fun initializerOfVal(e: IrGetValue): IrExpression? = (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar }?.initializer

        /** The array whose `size` [e] reads, directly or through a `val`; null for any other value. */
        private fun sizeOf(e: IrExpression): IrValueSymbol? {
            if (e is IrGetValue) return initializerOfVal(e)?.let(::sizeOf)
            val call = e as? IrCall ?: return null
            val size = (Builtins.classify(call.symbol.owner, call.arguments.size) as? CalleeKind.ArrayOp)?.op == "size"
            return if (size) (call.arguments.firstOrNull() as? IrGetValue)?.symbol else null
        }

        /**
         * P-443: true for the read [e] of a Go slice field or variable as a `MutableList`, the address of the place (`&s.Names`), when it is the same place wherever the template writes it:
         * its receiver is a parameter or a `val`, or nothing else that the call evaluates ([args]) runs code. So `s.names.add(x)` is `s.Names = append(s.Names, x)`.
         */
        private fun goSlicePlace(e: IrExpression, args: List<IrExpression?>): Boolean {
            if (e !is IrCall || !GoSlices.isPlace(e)) return false
            return e.arguments.all { it == null || stablePath(it) } || (e.arguments.all { it == null || quiet(it) } && args.all { it == null || it === e || quiet(it) })
        }

        /** A `val` of a `val` ... of a parameter or a local `val`: the same pointer at every read (`this.sub`). */
        private fun stablePath(e: IrExpression): Boolean =
            kit.isStable(e) || (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && stablePath(e.argument)) || (e is IrCall && e.symbol.owner.correspondingPropertySymbol?.owner?.isVar == false && isFieldRead(e.symbol.owner) && e.arguments.all { it == null || stablePath(it) })

        /** An expression that runs no code of the program and changes nothing: reads, constants, a lambda, the conversion of such an element (P-443). */
        private fun quiet(e: IrExpression): Boolean = when (e) {
            is IrConst, is IrGetValue, is IrFunctionExpression -> true
            is IrGetField -> e.receiver?.let(::quiet) != false
            is IrCall -> (isFieldRead(e.symbol.owner) || GoSlices.marker(e.symbol.owner) != null || Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.PropertyRead) && e.arguments.all { it == null || quiet(it) }
            else -> kit.isPure(e)
        }

        private fun rereadable0(e: IrExpression): Boolean = e is IrGetValue || e is IrConst
    }

    private companion object {
        /** `$0[$1]`, `$0[$1:]`, `$0[$1:$2]`, `$0[$1:$2:$2]` of a template: the index, or the slice bounds. */
        val INDEXED = Regex("\\\$0\\[\\\$(\\d)(?::\\\$(\\d))?[\\]:]")
        /** `removeAt(i)`: `slices.Delete($0, $1, $1 + 1)`, its value `$0[$1]`. */
        val DELETE_AT = Regex("slices\\.Delete\\(\\\$0, \\\$1, \\\$1 \\+ 1\\)")
        /** `make($R, $0)`, `slices.Grow($0, $1)` (the capacity of `ArrayList(n)`): the size. */
        val SIZE = Regex("(?:make\\(\\\$R|slices\\.Grow\\(\\\$0), \\\$(\\d)\\)")
    }
}
