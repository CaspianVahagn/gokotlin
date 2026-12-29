package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.lower.IterableSources
import gokotlin.backend.lower.capturedByObject
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * ADR-0004: which local `MutableList` variables stay a plain Go slice (`xs := []int{1, 2}; xs = append(xs, 3)`) and which are
 * a pointer to one (`xs := &[]int{1, 2}; *xs = append(*xs, 3)`).
 *
 * A `MutableList<T>` is `*[]T` wherever the list can be seen by two holders: a parameter, a result, a property, an element of
 * another collection. Only a local that nobody else can reach is the bare slice, because no other holder can miss an `append`
 * to it. A local is such a *private* list when
 * - every value stored into it is a fresh list (a call of a `@GoIntrinsic` factory such as `mutableListOf`), and
 * - every read of it is a *borrow*: the receiver or an argument of an intrinsic (`xs.add(1)`, `xs.size`, `xs[i]`, `for (x in xs)`),
 *   an argument for a read-only `List` / `Collection` / `Iterable` parameter, or the value of a `List`-typed variable or `return`.
 *
 * `val w = xs.withIndex()` is no borrow (P-815): the view reads the list when it is walked. A loop over `xs.withIndex()` has no such call any more here.
 *
 * Everything else (`val ys = xs`, `f(xs)` with `f(l: MutableList<Int>)`, a captured-by-value use, a branch value ...) makes the
 * variable shared, hence boxed. Closures capture Go variables by reference, so a private list used inside a lambda needs no box.
 * An object expression is a struct with a field for the list (P-586: [capturedByObject]), a holder of its own.
 */
class MutableLists(files: List<IrFile>) {
    private val privateLists = HashSet<IrValueSymbol>() // lookups only, never iterated

    init {
        for (f in files) f.acceptChildren(Analysis(), null)
    }

    /** True when [v] is a local `MutableList` that is a bare Go slice. */
    fun isPrivate(v: IrValueSymbol): Boolean = v in privateLists

    private inner class Analysis : IrVisitorVoid() {
        private val candidates = LinkedHashSet<IrVariable>()
        private val borrowed = HashSet<IrGetValue>()   // identity: IrGetValue has no equals
        private val shared = HashSet<IrValueSymbol>()
        private var depth = 0

        override fun visitElement(element: IrElement) {
            val top = depth == 0 && element is IrFunction
            if (top) depth++
            element.acceptChildren(this, null)
            if (top) { depth--; finish() }
        }

        override fun visitVariable(declaration: IrVariable) {
            if (TypeMapper.isMutableList(declaration.type)) {
                candidates += declaration
                val init = declaration.initializer
                if (init != null && !isFresh(init)) shared += declaration.symbol
            } else {
                declaration.initializer.let { init -> if (init is IrGetValue && TypeMapper.isSliceViewOrNullable(declaration.type)) borrowed += init }
            }
            super.visitVariable(declaration)
        }

        override fun visitSetValue(expression: IrSetValue) {
            val target = expression.symbol.owner
            if (target is IrVariable && TypeMapper.isMutableList(target.type)) {
                if (!isFresh(expression.value)) shared += expression.symbol
            } else {
                val v = expression.value
                if (v is IrGetValue && TypeMapper.isSliceViewOrNullable(target.type)) borrowed += v
            }
            super.visitSetValue(expression)
        }

        /** A list stored into a field of a read-only list type (a property initialiser in the constructor): the slice is copied, not shared. */
        override fun visitSetField(expression: IrSetField) {
            val v = expression.value
            if (v is IrGetValue && TypeMapper.isSliceViewOrNullable(expression.symbol.owner.type)) borrowed += v
            super.visitSetField(expression)
        }

        override fun visitReturn(expression: IrReturn) {
            val v = expression.value
            val target = expression.returnTargetSymbol.owner as? IrFunction
            if (v is IrGetValue && target != null && TypeMapper.isSliceViewOrNullable(target.returnType)) borrowed += v
            super.visitReturn(expression)
        }

        override fun visitConstructorCall(expression: IrConstructorCall) {
            borrowArguments(expression, expression.symbol.owner)
            super.visitConstructorCall(expression)
        }

        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) {
            borrowArguments(expression, expression.symbol.owner)
            super.visitDelegatingConstructorCall(expression)
        }

        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) {
            borrowArguments(expression, expression.symbol.owner)
            super.visitEnumConstructorCall(expression)
        }

        override fun visitCall(expression: IrCall) {
            borrowArguments(expression, expression.symbol.owner)
            super.visitCall(expression)
        }

        private fun borrowArguments(expression: IrFunctionAccessExpression, callee: IrFunction) {
            val intrinsic = Builtins.intrinsic(callee) != null
            // P-815: a `withIndex()` that is a value is a view of the list, which has to see what is added to it later
            if (IterableSources.indexed(expression) != null) return
            for ((i, arg) in expression.arguments.withIndex()) {
                // `xs.toString()` receives the list as `Any` through an implicit cast
                val a = (if (arg is IrTypeOperatorCall && arg.operator == IrTypeOperator.IMPLICIT_CAST && readsWhole(callee, i)) arg.argument else arg) as? IrGetValue ?: continue
                val param = callee.parameters.getOrNull(i)
                // `mutableListOf(a)` keeps the list itself; an element of a read-only `List` type (`result.add(chunk)`, `result: MutableList<List<T>>`) is the slice (Q72)
                val stored = param != null && param.type.classifierOrNull is IrTypeParameterSymbol && !storedAsView(expression, param.type.classifierOrNull as IrTypeParameterSymbol)
                if ((intrinsic && !stored) || (param != null && TypeMapper.isSliceView(param.type)) || readsWhole(callee, i) || pairsView(expression, callee, param)) borrowed += a
            }
        }

        /**
         * P-645 (GG-018): `"x" to xs` where the pair's component is a read-only list type: the pair (and the map entry of `mapOf`) holds the slice, a copy of the header
         * whether `xs` is a pointer or the slice itself, so `xs` needs no pointer for it (the result of `flatMap` written inside `mapOf`).
         */
        private fun pairsView(call: IrFunctionAccessExpression, callee: IrFunction, param: IrValueParameter?): Boolean {
            if (callee.name.asString() != "to" || (callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin") return false
            val tp = (param?.type?.classifierOrNull as? IrTypeParameterSymbol)?.owner ?: return false
            return tp.parent == callee && call.typeArguments.getOrNull(tp.index)?.let(TypeMapper::isSliceView) == true
        }

        /**
         * True when argument [i] of [callee] is only read as a whole value: `println(xs)`, `xs.toString()` / `hashCode()` / `equals(ys)`,
         * `xs == ys` (rt.ToString / rt.HashCode / rt.Equals look at the slice and keep nothing) (P-23, Q203).
         */
        private fun readsWhole(callee: IrFunction, i: Int): Boolean {
            val name = callee.name.asString()
            val pkg = (callee.parent as? IrPackageFragment)?.packageFqName?.asString()
            val member = callee.parent is IrClass // `toString` of `Any`, or its fake override in `MutableList` / `Collection`
            return when {
                member -> name == "toString" || name == "hashCode" || name == "equals"
                pkg == "kotlin.io" -> name == "println" || name == "print"
                pkg == "kotlin.internal.ir" -> name == "EQEQ"
                pkg == "kotlin" -> name == "toString" || name == "hashCode"
                else -> false
            }
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            for (a in expression.arguments) if (a is IrGetValue) borrowed += a
            super.visitStringConcatenation(expression)
        }

        /** True when the type parameter [tp] of the member [call] calls is, at this call, a read-only list type (`E` of a `MutableList<List<Int>>`). */
        private fun storedAsView(call: IrFunctionAccessExpression, tp: IrTypeParameterSymbol): Boolean {
            val owner = tp.owner.parent as? IrClass ?: return false
            val receiver = call.arguments.getOrNull(0)?.type as? IrSimpleType ?: return false
            if (receiver.classOrNull?.owner !== call.symbol.owner.parent) return false
            val actual = (receiver.arguments.getOrNull(tp.owner.index) as? IrTypeProjection)?.type ?: return false
            return owner.typeParameters.size == receiver.arguments.size && TypeMapper.isSliceView(actual)
        }

        override fun visitWhileLoop(loop: IrWhileLoop) {
            val c = loop.condition
            val range = loop.origin == GoktOrigins.RANGE_VALUE || loop.origin == GoktOrigins.RANGE_KEY || loop.origin == GoktOrigins.RANGE_PAIR
            if (c is IrGetValue && range) borrowed += c
            // P-259: the variables of a range loop (`for (b in out)` over a `List<MutableList<T>>`, the values of a `Map<K, MutableList<T>>`) are the boxes (`*[]T`) that
            // the collection holds, never a fresh list: an `add` through them changes the element
            if (range) (loop.body as? IrContainerExpression)?.statements?.take(if (loop.origin == GoktOrigins.RANGE_PAIR) 2 else 1)?.forEach { v ->
                if (v is IrVariable && TypeMapper.isMutableList(v.type)) shared += v.symbol
            }
            super.visitWhileLoop(loop)
        }

        override fun visitGetValue(expression: IrGetValue) {
            val v = expression.symbol.owner
            if (v is IrVariable && TypeMapper.isMutableList(v.type) && expression !in borrowed) shared += v.symbol
        }

        private fun finish() {
            for (v in candidates) if (v.symbol !in shared && v.capturedByObject != true) privateLists += v.symbol
            candidates.clear(); borrowed.clear(); shared.clear()
        }
    }

    companion object {
        /**
         * A call that creates a new list: a `@GoIntrinsic` function returning a `MutableList` whose template is `&[]T{...}` (an `*[]T` can
         * only be made that way; `get` of a `List<MutableList<Int>>` returns a `MutableList` too, but an existing one).
         */
        fun isFresh(e: IrExpression): Boolean {
            val c = e as? IrCall ?: return false
            if (!TypeMapper.isMutableList(c.type)) return false
            val spec = Builtins.intrinsic(c.symbol.owner) ?: return false
            return !spec.isStatement && spec.target.trimStart().startsWith("&")
        }
    }
}
