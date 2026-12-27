package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-325 (MK-17): a Kotlin `vararg` parameter is a Go variadic (`xs ...int`), and Go passes a nil slice for a call without vararg arguments (`f()`, also from Go
 * code and through an interface). A nullable array is the slice itself with `nil` as `null` (ADR-0019, P-166 amendment), whose invariant is that every array the
 * program makes is non-nil: the nil of an empty vararg broke it, `var a: IntArray? = opts; a!!` threw a NullPointerException for `f()`. The function therefore
 * makes its vararg non-nil on entry (`if opts == nil { opts = []int{} }`, no allocation: an empty slice literal points at Go's zero-size base) when the body may
 * let the value reach a place where nil reads as null. P-428: a vararg that is not the last parameter is a Go slice parameter (`opts []int`); a Kotlin call passes a
 * non-nil slice for no elements, but the spread of a nil vararg and a Go caller can still pass nil, so the same rule holds for it.
 *
 * [mayShowNil] is conservative: only the reads that cannot pass the array on are known to be harmless, anything else (a store, a return, passing it to a user
 * function, capturing it in a value, a cast, `listOf(xs)`, `contentToString()` of an `IntArray?`) counts. Harmless are:
 * - `xs[i]`, `xs[i] = v`, `xs.size` (array operations that see no difference between nil and empty, as `len` / indexing do);
 * - `for (x in xs)` (the range loops of the loop lowering, [GoktOrigins.RANGE_VALUE] and the others);
 * - an argument of a `@GoIntrinsic` stdlib function in a non-null array or list parameter (not a type parameter, which may be instantiated by a nullable type) whose
 *   result is a scalar (`contains`, `indexOf`, `size`), an element (`$0[$1]`: `List.get`) or a fresh copy by its template (`append($R{}, $0...)`: `toList`, `copyOf`,
 *   `copyOfRange`). A nullable parameter (`==`) is where nil would be null, so it counts;
 * - `xs.asList()` (the intrinsic `$0`, the same slice as a list, what the inlined `joinToString`, `map`, `filter`, `forEach` of an array start with), when that
 *   list is used in one of these ways itself;
 * - the spread `*xs` into a call of a function with a body (it makes its own vararg non-nil where that matters, [mayShowNil] of that function) or of a Go
 *   function (Go passes nil for no arguments itself: `f(nil...)` is `f()`); the same for `xs` itself as the argument of a vararg that is not the callee's last
 *   parameter (P-428, a Go slice parameter, which the callee treats as its own; what a `@GoOverloads` variant passes on);
 * - a `val` initialised by one of these values with a non-null array or list type (the receiver that the inliner binds for an inlined call), whose reads are
 *   judged the same way.
 */
object EmptyVarargs {
    /** True when the body of [f] may let its vararg parameter [param] reach a place where a nil slice reads as `null`. */
    fun mayShowNil(f: IrFunction, param: IrValueParameter): Boolean {
        val body = f.body ?: return false
        val tracked = HashSet<IrValueSymbol>().apply { add(param.symbol) }
        var shows = false
        // the parameter, an alias of it, or its `asList()` view
        fun isTracked(e: IrElement?): Boolean = when (e) {
            is IrGetValue -> e.symbol in tracked
            is IrCall -> isView(e) && isTracked(e.arguments[0])
            else -> false
        }
        body.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (!shows) element.acceptChildren(this, null)
            }

            override fun visitVariable(declaration: IrVariable) {
                if (!declaration.isVar && isTracked(declaration.initializer) && nonNullSlice(declaration.type)) { tracked += declaration.symbol; return }
                super.visitVariable(declaration)
            }

            override fun visitWhileLoop(loop: IrWhileLoop) {
                if (loop.origin in RANGE_LOOPS && isTracked(loop.condition)) loop.body?.acceptVoid(this) else super.visitWhileLoop(loop)
            }

            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (shows) return
                val callee = expression.symbol.owner
                for ((i, a) in expression.arguments.withIndex()) {
                    if (a == null) continue
                    if (expression is IrCall && isTracked(a) && harmlessArgument(expression, expression.symbol.owner, i)) continue
                    // P-428: the array itself as the argument of a vararg that is not the callee's last parameter (a Go slice parameter: the `@GoOverloads` variant passes
                    // its vararg on as it is), which the callee makes non-nil itself where that matters
                    if (a is IrGetValue && isTracked(a) && callee.parameters.getOrNull(i)?.varargElementType != null && i != callee.parameters.lastIndex &&
                        (callee.body != null || gokotlin.backend.HeaderDeclarations.inHeader(callee))) continue
                    // P-198c: a function of a library header has its body in the library's Go, which treats its vararg as the source compile does
                    if (a is IrVararg && (callee.body != null || GoStub.packageOf(callee) != null || gokotlin.backend.HeaderDeclarations.inHeader(callee))) {
                        // `g(*xs)`, `C(*xs)`, `this(*xs)`: the callee's vararg is a parameter of its own, made non-nil by it where that matters; a Go variadic takes nil
                        for (el in a.elements) {
                            if (el is IrSpreadElement && isTracked(el.expression)) continue
                            el.acceptVoid(this)
                        }
                        continue
                    }
                    a.acceptVoid(this)
                }
            }

            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol in tracked) shows = true
            }
        })
        return shows
    }

    /**
     * The argument [i] of [c] (a read of the array) cannot pass the array on (see [EmptyVarargs]). [accepts]: the declared parameter types that count (a non-null
     * array or list here; P-340's [GoNilReads] adds the maps).
     */
    internal fun harmlessArgument(c: IrCall, callee: IrSimpleFunction, i: Int, accepts: (IrType) -> Boolean = ::nonNullSlice): Boolean {
        val kind = Builtins.classify(callee, c.arguments.size)
        if (kind is CalleeKind.ArrayOp) return i == 0
        val spec = stdlibIntrinsic(callee, kind) ?: return false
        if (!accepts(callee.parameters.getOrNull(i)?.type ?: return false)) return false
        // the slice that the call changes (`$0 = slices.Delete($0, $1, $1 + 1)`, P-443): the place itself, whatever the result is
        if (i == 0 && spec.into != null) return true
        // an element (`$0[$1]`, `List.get`) is never the array itself, whatever its type
        return scalar(c.type) || spec.target == "\$0[\$1]" || spec.target.startsWith("append(\$R{}")
    }

    /** `xs.asList()`: a stdlib intrinsic that is its receiver itself (`$0`), from a non-null array or list to a non-null list. */
    internal fun isView(c: IrCall): Boolean {
        val callee = c.symbol.owner
        val spec = stdlibIntrinsic(callee, Builtins.classify(callee, c.arguments.size)) ?: return false
        return spec.target == "\$0" && c.arguments.size == 1 && callee.parameters.singleOrNull()?.type?.let(::nonNullSlice) == true && nonNullSlice(c.type)
    }

    /** True when [c] is a stdlib intrinsic that changes one of its arguments in place (`$0 = slices.Delete($0, ..)`) or is a Go statement (`slices.Sort($0)`). */
    internal fun changesPlace(c: IrCall): Boolean = c.symbol.owner.let { stdlibIntrinsic(it, Builtins.classify(it, c.arguments.size))?.isStatement == true }

    /** The Go template of [c] when its callee is a `@GoIntrinsic` of the stdlib (`append([]$T0{}, $0...)`), else null. */
    internal fun stdlibTemplate(c: IrCall): String? = c.symbol.owner.let { stdlibIntrinsic(it, Builtins.classify(it, c.arguments.size))?.target }

    private fun stdlibIntrinsic(callee: IrSimpleFunction, kind: CalleeKind): IntrinsicSpec? {
        val spec = (kind as? CalleeKind.GoIntrinsic)?.spec ?: return null
        return spec.takeIf { callee.getPackageFragment().packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") } }
    }

    /**
     * A non-null `Array<T>` / `IntArray` / ... or a read-only `List` / `Collection` / `Iterable` (the same Go slice, ADR-0004), not a type parameter, which may be
     * instantiated by a nullable type. A `MutableList` is a pointer to the slice, never the vararg's slice itself.
     */
    internal fun nonNullSlice(t: IrType): Boolean {
        if (t !is IrSimpleType || t.isMarkedNullable()) return false
        val fq = t.classFqName?.asString() ?: return false
        return Builtins.isArrayClass(fq) || fq in READ_ONLY_LISTS || fq == "kotlin.ArraySource"
    }

    /** A type that cannot hold an array: a primitive, `String`, `Unit`, `IntRange` (also nullable). */
    private fun scalar(t: IrType): Boolean = t.classFqName?.asString() in SCALARS

    internal val RANGE_LOOPS = setOf(GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY, GoktOrigins.RANGE_PAIR)

    private val READ_ONLY_LISTS = setOf("kotlin.collections.List", "kotlin.collections.EntrySet", "kotlin.collections.Collection", "kotlin.collections.Iterable")

    private val SCALARS = setOf(
        "kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Double", "kotlin.Float", "kotlin.Char", "kotlin.Boolean", "kotlin.String", "kotlin.Unit",
        "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte", "kotlin.ranges.IntRange",
    )
}
