package gokotlin.backend.lower

import gokotlin.backend.Builtins
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.SimpleTypeNullability
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-497 (ADR-0064): the stdlib has one body per collection function, an inline `for` over an `Iterable<T>`. What the loop walks is decided by the static type of the argument once the
 * body is inlined: [ReturnableBlocks] gives the receiver variable that type ([narrowed]) or puts a range or a view of a map in the place of the parameter ([isRange], [isView]), and
 * [ForLoopsLowering] makes the Go loop of it: `range` over a slice or a Go map, a counting loop, `Iterator()` / `HasNext()` / `Next()` only for a value of the type `Iterable`.
 */
internal object IterableSources {
    private const val COLLECTIONS = "kotlin.collections."
    private val ITERABLES = setOf("Iterable", "MutableIterable").map { COLLECTIONS + it }.toSet()
    private val COLLECTION = setOf("Collection", "MutableCollection").map { COLLECTIONS + it }.toSet()
    /** `Color.entries` and `m.entries` are lists (slices) as well. */
    private val LISTS = setOf("List", "MutableList", "EntrySet").map { COLLECTIONS + it }.toSet() + "kotlin.enums.EnumEntries"
    private val SETS = setOf("Set", "MutableSet", "LinkedHashSet", "LinkedKeys", "LinkedValues", "LinkedEntries").map { COLLECTIONS + it }.toSet()
    private val MAPS = setOf("Map", "MutableMap", "LinkedHashMap").map { COLLECTIONS + it }.toSet()
    private val RANGES = listOf("Int", "Long", "Char", "UInt", "ULong").flatMap { listOf("kotlin.ranges.${it}Range", "kotlin.ranges.${it}Progression") }.toSet()
    /** The ranges whose elements `rt.RangeCap` counts. */
    private val COUNTED = listOf("Int", "Long").flatMap { listOf("kotlin.ranges.${it}Range", "kotlin.ranges.${it}Progression") }.toSet()
    private const val ARRAY_SOURCE = "kotlin.ArraySource"
    private val VIEWS = setOf("<get-keys>", "<get-values>", "<get-entries>")

    fun isRange(t: IrType): Boolean = t.fq() in RANGES

    fun isSetType(t: IrType): Boolean = t.fq() in SETS

    /**
     * The type that a parameter of the declared type [declared] takes from its argument of the type [given]: a list, a set or a `Collection` given to an `Iterable`, a set given to a
     * `Collection` (which is a Go slice otherwise). A type parameter (`C : List<T>`) is its bound. Null when the parameter keeps its own type.
     */
    fun narrowed(declared: IrType, argument: IrType): IrType? {
        val d = declared.fq() ?: return null
        val given = bound(argument) ?: return null
        val g = given.fq() ?: return null
        if (given.isMarkedNullable() && !declared.isMarkedNullable()) return null
        // P-499: an `ArrayDeque` keeps its type, a nullable one that is smart cast is no `Iterable` value to assert
        // P-503: a function written once for every array (`ArraySource<T>.map`) walks the array it is given
        if (d == ARRAY_SOURCE) return given.takeIf { Builtins.isArrayClass(g) }
        val narrower = d in ITERABLES && (g in LISTS || g in SETS || g in COLLECTION || g == COLLECTIONS + "ArrayDeque") || d in COLLECTION && g in SETS
        return if (narrower) given else null
    }

    private fun bound(t: IrType): IrType? {
        var type = t
        repeat(8) {
            val parameter = (type.classifierOrNull as? IrTypeParameterSymbol)?.owner ?: return when {
                t.isMarkedNullable() -> type.makeNullable()
                t !== type && (t as? IrSimpleType)?.nullability == SimpleTypeNullability.DEFINITELY_NOT_NULL -> type.makeNotNull() // `C & Any`
                else -> type
            }
            type = parameter.superTypes.firstOrNull { s -> s.fq().let { it in LISTS || it in SETS } || s.classifierOrNull is IrTypeParameterSymbol } ?: return null
        }
        return null
    }

    /** A read that was put in the place of an `Iterable` parameter keeps the type of the parameter; the variable says what it is (`xs` of a default argument `n: Int = xs.count { }`). */
    fun retypeRead(e: IrExpression) {
        if (e is IrGetValue) narrowed(e.type, e.symbol.owner.type)?.let { e.type = it }
    }

    /** The element type of a list, a set, a `Collection` or an `Iterable`; null for any other type. */
    fun elementType(t: IrType): IrType? {
        val fq = t.fq() ?: return null
        if (fq !in ITERABLES && fq !in COLLECTION && fq !in LISTS && fq !in SETS) return null
        return ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type
    }

    /** The map that [e] is a view of (`m.keys`, `m.values`, `m.entries` of a Kotlin map); null for any other expression. */
    fun mapOfView(e: IrExpression): IrExpression? {
        val c = e as? IrCall ?: return null
        if (c.arguments.size != 1 || c.symbol.owner.name.asString() !in VIEWS) return null
        return c.arguments[0]?.takeIf { it.type.fq() in MAPS }
    }

    /** The receiver of [e] when it is the call `x.withIndex()` of an `Iterable` (the one of a list makes a list, the one of an array is only a `for` source); null otherwise. */
    fun indexed(e: IrExpression): IrExpression? {
        val c = e as? IrCall ?: return null
        val f = c.symbol.owner
        if (f.name.asString() != "withIndex" || c.arguments.size != 1 || (f.parent as? IrPackageFragment)?.packageFqName?.asString().let { it != "kotlin.collections" && it != "kotlin" }) return null
        return c.arguments[0].takeIf { f.parameters[0].type.fq().let { it in ITERABLES || Builtins.isArrayClass(it) } } // P-503: and the one of an array
    }

    /**
     * The sequence of [e] when it is the call `walk()` of the stdlib (P-498): the source of the bodies of the `Iterable` functions that a `Sequence` shares, so its terminal
     * operations are those loops, `for x := range seq`. Only the stdlib can call it; `Sequence.asIterable()` stays refused.
     */
    fun walked(e: IrExpression): IrExpression? {
        val c = e as? IrCall ?: return null
        val f = c.symbol.owner
        if (f.name.asString() != "walk" || c.arguments.size != 1 || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.sequences") return null
        return c.arguments[0]
    }

    /** The string of [e] when it is the call `walkChars()` of the stdlib (P-500): the source of the `Iterable` bodies for a `String`, so they are `for (c in s)`. */
    fun chars(e: IrExpression): IrExpression? {
        val c = e as? IrCall ?: return null
        val f = c.symbol.owner
        if (f.name.asString() != "walkChars" || c.arguments.size != 1 || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.text") return null
        return c.arguments[0]
    }

    /** An expression that a loop walks without making it: the view of a map, `withIndex()` of an `Iterable` or the walk of a sequence. */
    fun isView(e: IrExpression): Boolean = mapOfView(e) != null || indexed(e) != null || walked(e) != null || chars(e) != null

    /** `sizeHint(source)` of the stdlib: the number of elements when it is known without a walk. */
    fun isSizeHint(c: IrCall): Boolean = c.symbol.owner.let { it.name.asString() == "sizeHint" && (it.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.ranges" }

    /** P-543: `m.values.size` / `m.keys.isEmpty()` as the call on the map; null for any other call. */
    fun viewSize(c: IrCall): IrCall? {
        val f = c.symbol.owner
        val name = f.name.asString()
        if (c.arguments.size != 1 || name != "<get-size>" && name != "isEmpty" || (f.parent as? org.jetbrains.kotlin.ir.declarations.IrClass)?.kotlinFqName?.asString()?.startsWith(COLLECTIONS) != true) return null
        val map = c.arguments[0]?.let(::mapOfView) ?: return null
        val cls = map.type.classOrNull?.owner ?: return null
        val on = if (name == "isEmpty") cls.functions.firstOrNull { it.name.asString() == name && it.parameters.size == 1 } else cls.properties.firstOrNull { it.name.asString() == "size" }?.getter
        return IrCallImpl(c.startOffset, c.endOffset, c.type, on?.symbol ?: return null, 0, c.origin, null).also { it.arguments[0] = map }
    }

    /** `x.size` or `x.isEmpty()` of a collection. */
    private fun isSize(c: IrCall): Boolean = c.arguments.size == 1 && c.symbol.owner.let { f ->
        (f.name.asString() == "<get-size>" || f.name.asString() == "isEmpty") && (f.parent as? org.jetbrains.kotlin.ir.declarations.IrClass)?.kotlinFqName?.asString()?.startsWith(COLLECTIONS) == true
    }

    /** True when every read of [s] in [stmts] is the source of a `for` loop, of a size hint (itself, or inside a view that is one) or, for the view [view] of a map, of its size. */
    fun onlyWalked(stmts: List<IrStatement>, s: IrValueSymbol, view: IrExpression): Boolean {
        val sized = mapOfView(view) != null
        var ok = true
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (ok) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) ok = false }
            override fun visitCall(expression: IrCall) {
                if ((expression.origin == IrStatementOrigin.FOR_LOOP_ITERATOR || isSizeHint(expression)) && root(expression.arguments.getOrNull(0))?.symbol == s) return
                if (sized && isSize(expression) && (expression.arguments[0] as? IrGetValue)?.symbol == s) return
                super.visitCall(expression)
            }
        }, null)
        return ok
    }

    /**
     * P-808: true when [e] is `xs.withIndex()` of a list and [stmts] begin with the loop over [s], its only use (`xs.map { }.withIndex().forEach { }`): the loop counts, no list of the pairs is
     * made. Where something runs before the loop (`fold(initial())`, the room of `map`), the list is made when Kotlin evaluates the receiver.
     */
    fun walkedAtOnce(stmts: List<IrStatement>, s: IrValueSymbol, e: IrExpression): Boolean {
        val f = (e as? IrCall)?.symbol?.owner ?: return false
        if (f.name.asString() != "withIndex" || e.arguments.size != 1 || (f.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.collections" || f.parameters[0].type.fq() !in LISTS) return false
        // the lambda of the call is bound before the loop, which runs nothing
        var first = stmts.firstOrNull { !(it is IrVariable && it.initializer is IrFunctionExpression) }
        while (first is IrBlock && first.origin != IrStatementOrigin.FOR_LOOP) first = first.statements.firstOrNull()
        val iterator = ((first as? IrBlock)?.statements?.firstOrNull() as? IrVariable)?.initializer as? IrCall ?: return false
        return iterator.origin == IrStatementOrigin.FOR_LOOP_ITERATOR && (iterator.arguments[0] as? IrGetValue)?.symbol == s && uses(stmts, s) == 1
    }

    /** How many times [stmts] use [s], but for its size hint (made before the first walk); a use inside a function or a loop counts twice, as it may run again. */
    fun uses(stmts: List<IrStatement>, s: IrValueSymbol): Int {
        var n = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            private var again = false
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) = nested { super.visitFunction(declaration) }
            override fun visitLoop(loop: org.jetbrains.kotlin.ir.expressions.IrLoop) = nested { super.visitLoop(loop) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) n += if (again) 2 else 1 }
            override fun visitCall(expression: IrCall) { if (!isSizeHint(expression)) super.visitCall(expression) }
            private fun nested(f: () -> Unit) {
                val saved = again
                again = true
                try { f() } finally { again = saved }
            }
        }, null)
        return n
    }

    /** The variable that [e] reads, also through the views `m.keys`, `m.values`, `m.entries` and `withIndex()`. */
    private fun root(e: IrExpression?): IrGetValue? = when (e) {
        is IrGetValue -> e
        is IrTypeOperatorCall -> null
        is IrCall -> root(mapOfView(e) ?: indexed(e) ?: walked(e) ?: chars(e))
        else -> null
    }

    /**
     * Replaces the marker `sizeHint(source)` of the stdlib (the room that `map`, `toList`, ... reserve for their result) once the source is known: `xs.size` of a list, a set or a
     * `Collection`, the size of the map behind a view. The hint of a range stays for [ForLoopsLowering], which counts it. A value of the type `Iterable` has no size without a walk: the
     * `ensureCapacity` around the hint goes.
     */
    class SizeHints : IrElementTransformerVoid() {
        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            expression.statements.removeAll { st -> unknown(st) }
            return super.visitContainerExpression(expression)
        }

        override fun visitBlockBody(body: org.jetbrains.kotlin.ir.expressions.IrBlockBody): org.jetbrains.kotlin.ir.expressions.IrBody {
            body.statements.removeAll { st -> unknown(st) }
            return super.visitBlockBody(body)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (!isSizeHint(expression)) return viewSize(expression) ?: expression
            return expression.arguments[0]?.let { size(it, expression) } ?: expression
        }

        private fun unknown(st: IrStatement): Boolean {
            val c = (if (st is IrTypeOperatorCall) st.argument else st) as? IrCall ?: return false
            if (c.symbol.owner.name.asString() != "ensureCapacity") return false
            val room = c.arguments.getOrNull(1) as? IrCall ?: return false
            // `sizeHint(this)`, or `sizeHint(this) + 1` (`runningFold`, P-500: a string has no size without a walk)
            val hint = room.takeIf(::isSizeHint) ?: (room.arguments.getOrNull(0) as? IrCall)?.takeIf(::isSizeHint) ?: return false
            val source = source(hint.arguments[0] ?: return false)
            return source.type.fq() !in COUNTED && size(source, hint) == null
        }

        private fun source(e: IrExpression): IrExpression = (indexed(e)?.let(::source) ?: e).also(::retypeRead)

        private fun size(e: IrExpression, at: IrCall): IrExpression? {
            val counted = source(e).let { mapOfView(it) ?: it }
            val fq = counted.type.fq()
            if (fq !in LISTS && fq !in SETS && fq !in COLLECTION && fq !in MAPS) return null
            val getter = counted.type.classOrNull?.owner?.properties?.firstOrNull { it.name.asString() == "size" }?.getter ?: return null
            val call = IrCallImpl(at.startOffset, at.endOffset, at.type, getter.symbol, 0, IrStatementOrigin.GET_PROPERTY, null)
            call.arguments[0] = counted.deepCopyWithSymbols()
            return call
        }
    }
}
