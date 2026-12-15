package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrCallableReference
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrRawFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrRichCallableReference
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-340 (Q793): the reads of Go values that are made non-nil where Kotlin sees them (`rt.OrEmpty(x)`, `rt.OrEmptyMap(m)`).
 *
 * A Go function, field or package variable may hand over a nil slice or map where its binding says a non-null `ByteArray` / `List<T>` / `Map<K, V>` (ADR-0048:
 * slices and maps are never null in a result; a field of a zero struct is nil). As a non-null value the nil reads as empty (`len`, `range`, printing), but a
 * nullable array or collection is the same Go slice or map with nil as `null` (ADR-0019), so once the value reaches a `ByteArray?` / `List<T>?` / `Map<K, V>?`
 * it was `null`: `val b: ByteArray? = trimSpace(blank)`, `b == null` was true. ADR-0019's invariant (every collection the program makes is non-nil) does not
 * cover Go's values; a conversion at every widening was rejected there for the noise. This analysis converts at the Go read, and only where the value may reach
 * such a place: [needs] is true for a read of a Go value (a call of a binding stub, also a field or variable getter) whose type is a non-null array, `List`,
 * `Collection`, `Map`, `MutableMap`, `Set` or `MutableSet` unless every use of it is known to be harmless. A `MutableList` (a Go slice field or variable, read as the
 * address of the place, `&r.Env`) is never nil itself; its slice is made non-nil where the code reads it as a list ([needsDeref], `rt.OrEmpty(*p)`), never the
 * address, through which a write must reach Go. Harmless uses:
 *
 * - an argument of a Go function, method or field write (Go takes nil as it is) and a spread `*xs` into a function with a body (its vararg is made non-nil by
 *   P-325 where that matters) or into a Go variadic;
 * - the harmless uses of [EmptyVarargs]: `xs[i]`, `xs.size`, a `for` loop, a stdlib intrinsic whose result is a scalar, an element or a fresh copy, `asList()`
 *   when that view is used harmlessly;
 * - text: a string template, `print` / `println` (they read the static, non-null type: a nil list prints `[]`);
 * - the initializer of, or an assignment to, a local `val` / `var` of such a non-null type whose every read is harmless;
 * - an argument of a function of the program with a body that cannot be overridden (top-level, local, final member, constructor), in a parameter of such a
 *   non-null type whose every read is harmless (interprocedural; a function in a cycle being decided counts as not harmless);
 * - a `return` of a private or local named function that nothing references or overrides, when each of its calls is used harmlessly (a public function may be
 *   called where this analysis does not look: a library user, Go code), and the `return` of an inlined call whose value is used harmlessly;
 * - an implicit cast to such a non-null type, a `when` branch value or the last statement of a block, when the cast, `when` or block is used harmlessly itself;
 *   a statement whose value is discarded.
 *
 * Anything else counts (a nullable variable, parameter, property, result or element, a store in a property, any other `return`, a capture, `!!`, `== null`,
 * `listOf(x)`, a type parameter, `Any`): such a read is made non-nil, at the read, so the value is the empty array or collection wherever it goes. The common uses (a Go
 * result passed on to Go, iterated, measured, decoded, printed) stay the plain call. Values from Go that enter otherwise (a parameter of a lambda or interface
 * method that Go calls, an element of a Go `[][]byte` / `map[K][]V`, a component of a Go `Pair`, a `Result`) are not covered (see docs/dialect.md).
 */
class GoNilReads(files: List<IrFile>) {
    private val users = files.toSet()
    /** The node that holds a node of interest (an expression of a non-null slice / map type, a read of such a local or parameter, a `when` branch); identity keys. */
    private val parents = java.util.IdentityHashMap<IrElement, IrElement>()
    /** The reads of each local / parameter of a non-null slice / map type; lookups only. */
    private val reads = HashMap<IrValueSymbol, MutableList<IrGetValue>>()
    /** Per symbol: every read harmless; lookups only. A symbol in [deciding] counts as not harmless. */
    private val harmlessSymbols = HashMap<IrValueSymbol, Boolean>()
    private val deciding = HashSet<IrValueSymbol>()
    private val sources: MutableSet<IrCall> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
    /** The calls of each function whose result is a non-null slice / map, the functions named other than by a call (a reference), and those declared where a statement or member is; lookups only. */
    private val calls = HashMap<IrSimpleFunctionSymbol, MutableList<IrCall>>()
    private val referenced = HashSet<IrSymbol>()
    private val declared = HashSet<IrSimpleFunctionSymbol>()
    /** Per function: every call uses the result harmlessly; lookups only. A function in [decidingResults] counts as not harmless. */
    private val harmlessResults = HashMap<IrSimpleFunctionSymbol, Boolean>()
    private val decidingResults = HashSet<IrSimpleFunctionSymbol>()

    init {
        val candidates = ArrayList<IrCall>()
        val stack = ArrayList<IrElement>()
        for (f in files) {
            stack += f
            f.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    val parent = stack.lastOrNull()
                    if (parent != null) {
                        when {
                            element is IrGetValue && nilShaped(element.symbol.owner.type) -> { parents[element] = parent; reads.getOrPut(element.symbol) { ArrayList() } += element }
                            element is IrExpression && (nilShaped(element.type) || mutableList(element.type)) -> parents[element] = parent
                            element is IrCall && isAppendToFresh(element.symbol.owner) -> parents[element] = parent
                            element is IrBranch || element is IrSpreadElement -> parents[element] = parent
                        }
                    }
                    if (element is IrCall && nilShaped(element.type)) calls.getOrPut(element.symbol) { ArrayList() } += element
                    if (element is IrCall && (nilShaped(element.type) || mutableList(element.type)) && isGoRead(element)) candidates += element
                    when (element) {
                        is IrCallableReference<*> -> reference(element.symbol)
                        is IrRawFunctionReference -> reference(element.symbol)
                        is IrRichCallableReference<*> -> element.reflectionTargetSymbol?.let(::reference)
                        // a named function: a member, an accessor, a top-level or local declaration (a lambda's function sits in an expression)
                        is IrSimpleFunction -> if (parent is IrFile || parent is IrClass || parent is IrProperty || parent is IrBlockBody || (parent is IrContainerExpression && parent.origin == null)) declared += element.symbol
                        else -> {}
                    }
                    stack += element
                    element.acceptChildrenVoid(this)
                    stack.removeAt(stack.size - 1)
                }
            })
            stack.clear()
        }
        for (c in candidates) if (!harmless(c)) sources += c
    }

    /** [s] is named other than by a call: a function reference, a property reference (its accessors). */
    private fun reference(s: IrSymbol) {
        referenced += s
        (s.owner as? IrProperty)?.let { p -> p.getter?.let { referenced += it.symbol }; p.setter?.let { referenced += it.symbol } }
    }

    /** True when the Go read [e] is made non-nil (`rt.OrEmpty` / `rt.OrEmptyMap`, see [GoNilReads]). */
    fun needs(e: IrExpression): Boolean = e is IrCall && nilShaped(e.type) && e in sources

    /**
     * True when the slice of the Go read [e], a `MutableList` (the address of a Go field or variable, `&r.Env`, never nil itself), is made non-nil where it is
     * read as a list (`rt.OrEmpty(*p)`, see [GoNilReads]). The address itself stays as it is: a write through it (`cmd.env.add(x)`) must reach the Go field.
     */
    fun needsDeref(e: IrExpression): Boolean = e is IrCall && mutableList(e.type) && e in sources

    /** True when [e], a value of a non-null slice / map type, cannot reach a place where nil reads as `null` (see [GoNilReads]). */
    private fun harmless(e: IrExpression): Boolean {
        val p = parents[e] ?: return false
        return when (p) {
            is IrVariable -> p.initializer === e && !p.isLateinit && nilShaped(p.type) && harmlessSymbol(p.symbol)
            is IrSetValue -> p.value === e && nilShaped(p.symbol.owner.type) && harmlessSymbol(p.symbol)
            is IrTypeOperatorCall -> when (p.operator) {
                IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> true
                IrTypeOperator.IMPLICIT_CAST -> nilShaped(p.typeOperand) && nilShaped(p.type) && harmless(p)
                else -> false
            }
            is IrBranch -> p.result === e && (parents[p] as? IrWhen)?.let { it.type.isUnitType() || (nilShaped(it.type) && harmless(it)) } == true
            // a statement whose value nobody reads, or the value of the block
            is IrContainerExpression -> p.statements.lastOrNull() !== e || p.type.isUnitType() || (nilShaped(p.type) && harmless(p))
            is IrBlockBody -> true
            is IrWhileLoop -> if (p.condition === e) p.origin in EmptyVarargs.RANGE_LOOPS else p.body === e
            is IrDoWhileLoop -> p.body === e
            is IrStringConcatenation -> true
            is IrReturn -> p.value === e && when (val target = p.returnTargetSymbol.owner) {
                // the value of an inlined call
                is IrReturnableBlock -> nilShaped(target.type) && harmless(target)
                is IrSimpleFunction -> harmlessResult(target)
                else -> false
            }
            is IrSpreadElement -> (parents[p] as? IrVararg)?.let { spreadTarget(it) } == true
            is IrVararg -> calleeOfVararg(p)?.let { GoStub.ofFunction(it) != null } == true
            is IrFunctionAccessExpression -> {
                val i = p.arguments.indexOfFirst { it === e }
                if (i < 0) return false
                argument(p, i)
            }
            else -> false
        }
    }

    /** The argument [i] of [c], a value of a non-null slice / map type. */
    private fun argument(c: IrFunctionAccessExpression, i: Int): Boolean {
        val callee = c.symbol.owner
        // Go takes nil as it is: a parameter, a receiver, the value of a field write
        if (GoStub.ofFunction(callee) != null) return true
        if (c is IrCall) {
            val f = c.symbol.owner
            if (isPrint(f)) return true
            if (EmptyVarargs.harmlessArgument(c, f, i) { nilShaped(it) || mutableList(it) }) return true
            if (i == 0 && EmptyVarargs.isView(c)) return harmless(c)
            // a copy into a new slice (`toList()`, `toMutableList()`: `append([]$T0{}, $0...)`), never the receiver itself
            if (i == 0 && EmptyVarargs.stdlibTemplate(c)?.let { FRESH_COPY.matches(it) } == true && f.parameters.firstOrNull()?.type?.let(::nilShaped) == true) return true
            // P-308: `appendToFresh(go.os.environ(), "K=v")` is `append(fresh, "K=v")`, never nil with an element that is no spread; with only spreads (and
            // `appendAllToFresh`) the result is nil for nil, harmless where it goes to Go itself (`c.Env = append(os.Environ(), kv...)`)
            if (i == 0 && isAppendToFresh(f)) {
                if (f.name.asString() == "appendToFresh" && (c.arguments.getOrNull(1) as? IrVararg)?.elements?.any { it !is IrSpreadElement } == true) return true
                return harmless(c)
            }
        }
        val param = callee.parameters.getOrNull(i) ?: return false
        return staticTarget(callee) && param.varargElementType == null && param.kind != IrParameterKind.DispatchReceiver && nilShaped(param.type) && harmlessSymbol(param.symbol)
    }

    /** `*xs` into a function with a body (P-325 makes its vararg non-nil where that matters) or a Go variadic (Go passes nil for no arguments itself). */
    private fun spreadTarget(v: IrVararg): Boolean {
        val callee = calleeOfVararg(v) ?: return false
        return GoStub.ofFunction(callee) != null || (callee.body != null && callee.fileOrNull in users)
    }

    /** The function whose vararg argument [v] is ([parents] knows [v]: its type is a non-null array). */
    private fun calleeOfVararg(v: IrVararg): IrFunction? = (parents[v] as? IrFunctionAccessExpression)?.symbol?.owner

    /**
     * True when every read of the local or parameter [s] is harmless. Only locals and the parameters of a function of the program whose calls reach its body
     * ([staticTarget]) are decided; a symbol being decided (a recursion) counts as not harmless.
     */
    private fun harmlessSymbol(s: IrValueSymbol): Boolean {
        harmlessSymbols[s]?.let { return it }
        val owner = s.owner
        val known = when (owner) {
            is IrVariable -> !owner.isLateinit
            is IrValueParameter -> (owner.parent as? IrFunction)?.let { staticTarget(it) } == true
            else -> false
        }
        if (!known || !deciding.add(s)) return false
        val result = try { reads[s].orEmpty().all { harmless(it) } } finally { deciding.remove(s) }
        harmlessSymbols[s] = result
        return result
    }

    /**
     * True when every call of [f] uses its result harmlessly: a private or local named function of the program that nothing references and nothing overrides,
     * so its calls are all in [calls] (a public one may be called by a library user or Go code, which this analysis does not see). A function being decided
     * (a recursion) counts as not harmless.
     */
    private fun harmlessResult(f: IrSimpleFunction): Boolean {
        harmlessResults[f.symbol]?.let { return it }
        val known = f.body != null && f.fileOrNull in users && (f.visibility == DescriptorVisibilities.PRIVATE || f.visibility == DescriptorVisibilities.LOCAL) &&
            !f.isFakeOverride && f.overriddenSymbols.isEmpty() && f.symbol !in referenced && f.symbol in declared && (f.origin == IrDeclarationOrigin.DEFINED || f.origin == IrDeclarationOrigin.LOCAL_FUNCTION) &&
            GoStub.ofFunction(f) == null && nilShaped(f.returnType)
        if (!known || !decidingResults.add(f.symbol)) return false
        val result = try { calls[f.symbol].orEmpty().all { harmless(it) } } finally { decidingResults.remove(f.symbol) }
        harmlessResults[f.symbol] = result
        return result
    }

    /** A function of the program whose body every call runs: a top-level, local or extension function, a final member, a constructor; not a fake override. */
    private fun staticTarget(f: IrFunction): Boolean {
        if (f.body == null || f.fileOrNull !in users || GoStub.ofFunction(f) != null) return false
        if (f is IrSimpleFunction && (f.isFakeOverride || (f.dispatchReceiverParameter != null && f.modality != Modality.FINAL))) return false
        return true
    }

    /** `gokotlin.internal.appendToFresh` / `appendAllToFresh` (P-308): `&append($0, $1)`, `&append($0, $1...)`, the elements appended to the slice itself. */
    private fun isAppendToFresh(f: IrSimpleFunction): Boolean =
        f.name.asString().let { it == "appendToFresh" || it == "appendAllToFresh" } && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "gokotlin.internal"

    /** `print` / `println` of the stdlib: the text of the value's static (non-null) type. */
    private fun isPrint(f: IrSimpleFunction): Boolean =
        (f.name.asString() == "println" || f.name.asString() == "print") && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.io"

    /** A read of a Go value: a call of a binding stub (a function, method, field or package variable getter). */
    private fun isGoRead(c: IrCall): Boolean {
        val callee = c.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null && property.setter === callee) return false
        return GoStub.ofFunction(callee) != null
    }

    private fun IrType.isUnitType(): Boolean = classFqName?.asString() == "kotlin.Unit"

    companion object {
        /** A non-null type that is a Go slice or map that may be nil: an array, a read-only list, a map or a set. */
        fun nilShaped(t: IrType): Boolean {
            if (t !is IrSimpleType || t.isMarkedNullable()) return false
            val fq = t.classFqName?.asString() ?: return false
            return Builtins.isArrayClass(fq) || fq in COLLECTIONS
        }

        /** A non-null `MutableList`: the address of a slice (`*[]T`), whose slice may be nil (a Go field or variable, `&r.Env`). */
        fun mutableList(t: IrType): Boolean = t is IrSimpleType && !t.isMarkedNullable() && t.classFqName?.asString() == "kotlin.collections.MutableList"

        /** True for a map type ([nilShaped]): `rt.OrEmptyMap`, else `rt.OrEmpty`. */
        fun isMap(t: IrType): Boolean = t.classFqName?.asString() in MAPS

        /** The template of a stdlib copy into a new slice: `append([]$T0{}, $0...)`, `&append($R{}, $0...)`. */
        private val FRESH_COPY = Regex("""&?append\((\[]\$\w+|\$\w+)\{}, \$0\.\.\.\)""")

        private val MAPS = setOf("kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.Set", "kotlin.collections.MutableSet")
        private val COLLECTIONS = MAPS + setOf("kotlin.collections.List", "kotlin.collections.Collection")
    }
}
