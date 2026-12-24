package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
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

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val owner = fn ?: return expression
            val spec = Builtins.intrinsic(expression.symbol.owner) ?: return expression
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
            // P-77: `"hello".substring(1, 9)` slices a Go constant out of range, which Go rejects at compile time: the receiver is bound to a local
            val constSlice = outOfRangeConstantSlice(expression)
            // P-231: `xs.subList(2, 1)`, `xs.subList(-1, 2)`: Go rejects constant slice indices that are negative or out of order at compile time: the bounds are bound to locals
            val constBounds = badConstantSubListBounds(expression)
            if (!needed && !constSlice && !constBounds) return expression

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
                if (rereadable(a) && !(constSlice && i == 0) && !(constBounds && i >= 1) && !overtaken(i)) continue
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

        /** True for a slicing intrinsic (`$0[$1:$2]`, `$0[$1:]`) of a string constant with a constant bound that is out of range (negative, past the end, or `start > end`). */
        private fun outOfRangeConstantSlice(c: IrCall): Boolean {
            val args = c.arguments
            val text = ((args.firstOrNull() as? IrConst)?.value as? String) ?: return false
            if (c.symbol.owner.name.asString() != "substring" || args.size !in 2..3) return false
            val bounds = args.drop(1).map { (it as? IrConst)?.value as? Int }
            val n = text.toByteArray(Charsets.UTF_8).size
            if (bounds.any { it != null && (it < 0 || it > n) }) return true
            return bounds.size == 2 && bounds[0] != null && bounds[1] != null && bounds[0]!! > bounds[1]!!
        }

        /** True for `List.subList(from, to)` (`$0[$1:$2:$2]`) with a constant bound that is negative or constant bounds with `from > to`: a Go compile error, a run-time panic once they are locals. */
        private fun badConstantSubListBounds(c: IrCall): Boolean {
            val callee = c.symbol.owner
            if (callee.name.asString() != "subList" || (callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.collections") return false
            val args = c.arguments
            if (args.size != 3) return false
            val from = (args[1] as? IrConst)?.value as? Int
            val to = (args[2] as? IrConst)?.value as? Int
            return (from != null && from < 0) || (to != null && to < 0) || (from != null && to != null && from > to)
        }

        private fun rereadable0(e: IrExpression): Boolean = e is IrGetValue || e is IrConst
    }
}
