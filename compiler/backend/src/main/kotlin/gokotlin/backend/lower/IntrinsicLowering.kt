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
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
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
        for (file in module.files) file.transformChildrenVoid(Rewriter(kit))
    }

    private class Rewriter(private val kit: IrKit) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        /** Of the outermost function around the call, so that what a lambda beside it changes is known; made when the first call asks. */
        private var effects: Lazy<Effects>? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            val outer = effects
            fn = declaration
            if (saved == null) effects = lazy { Effects(declaration) }
            try { return super.visitFunction(declaration) } finally { fn = saved; effects = outer }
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
            fun int(i: Int) = args.getOrNull(i)?.let { GoConstants.of(it) }?.int
            val out = LinkedHashSet<Int>()
            fun negative(i: Int) { if ((int(i)?.signum() ?: 0) < 0) out += i }
            SIZE.find(target)?.let { negative(it.groupValues[1].toInt()) }
            val receiver = args.getOrNull(0) ?: return out
            if (TypeMapper.map(receiver.type) is GoType.Map) return out
            val length = (GoConstants.of(receiver)?.value as? String)?.toByteArray(Charsets.UTF_8)?.size?.toBigInteger()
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
                if (kind.op == "size" || (GoConstants.of(index)?.int?.signum() ?: 0) >= 0) return expression
                val t = kit.temp(owner, index)
                expression.arguments[1] = kit.read(t, index)
                return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, listOf<IrStatement>(t, expression))
            }
            if (provenRange(expression)) return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, emptyList())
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
            val needed = changedByCall || (0 until n).any { i -> val a = args[i]; a != null && ((uses[i] > 1 && !rereadable(a)) || (uses[i] == 0 && i >= receiver && !droppable(a))) } ||
                (!ordered && moving.size > 1)
            // P-77, P-231, P-479: `"hello".substring(1, 9)`, `xs.subList(2, 1)`, `s.substring(-1)`: Go rejects the constants, they are bound to locals
            val bounds = rejectedBounds(expression, listOfNotNull(spec.target, spec.into).joinToString(" "))
            if (!needed && bounds.isEmpty()) return expression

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
                val t = kit.temp(owner, a)
                pre += t
                args[i] = kit.read(t, a)
            }
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, pre + expression)
        }

        /** P-474: the range check of `coerceIn` with two constant limits in the right order, which cannot fail: no Go is written for it. */
        private fun provenRange(c: IrCall): Boolean {
            val callee = c.symbol.owner
            val name = callee.name.asString()
            if (name != "checkRange" && name != "checkComparableRange") return false
            if ((callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.ranges" || c.arguments.size != 2) return false
            val min = c.arguments[0]?.let(::constantValue) ?: return false
            val max = c.arguments[1]?.let(::constantValue) ?: return false
            return when {
                min is Int && max is Int -> min <= max
                min is Long && max is Long -> min <= max
                min is Double && max is Double -> !(min > max)
                min is Char && max is Char -> min <= max
                // Go orders strings by code point, Kotlin by UTF-16 unit: both must agree
                min is String && max is String -> min <= max && min.codePoints().toArray().let { a -> java.util.Arrays.compare(a, max.codePoints().toArray()) <= 0 }
                else -> false
            }
        }

        /** The value of a literal, of a negated number literal (`-2L`), or of a `val` that holds one (the temporary the inliner makes for it). */
        private fun constantValue(e: IrExpression): Any? = when {
            e is IrConst -> e.value
            e is IrCall && e.symbol.owner.name.asString() == "unaryMinus" && e.arguments.size == 1 -> when (val v = e.arguments[0]?.let(::constantValue)) {
                is Int -> -v
                is Long -> -v
                is Double -> -v
                else -> null
            }
            e is IrGetValue -> (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar }?.initializer?.let(::constantValue)
            else -> null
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
