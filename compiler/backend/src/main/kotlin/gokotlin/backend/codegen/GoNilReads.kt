package gokotlin.backend.codegen

import gokotlin.backend.ExternalTests
import gokotlin.backend.Builtins
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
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
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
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
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.util.parentClassOrNull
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
 * - text: a string template, `print` / `println`, `"" + xs` (they read the static, non-null type: a nil list prints `[]`);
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
 * result passed on to Go, iterated, measured, decoded, printed) stay the plain call.
 *
 * P-346 (Q799): the other ways a Go nil enters Kotlin, judged by the same uses:
 * - a property of a class whose instances Go receives ([goFilled]: an argument of a Go function or method, `json.Unmarshal(data, doc)`; a class with struct tags;
 *   the classes of their properties): Go may have written nil into it, so a read of a non-null array, list, map or set property of such a class is a Go read too;
 * - a parameter of a function that Go may call ([needsEntry]: a lambda or a function named by a reference, which may become a Go func value, a method that
 *   implements a method of a Go interface; not a lambda kept in a local `val` that is only called): the function makes it non-nil on entry
 *   (`if p == nil { p = []byte{} }`, as P-325's varargs) where its reads may show the nil;
 * - a variable that a destructured Go call with several results sets (`val (lines, n) = f()`, [needsLocal]): made non-nil after the call where its reads may;
 * - a `MutableList` local that holds a Go slice field or variable (`val env = cmd.env`, the address `&cmd.Env`): read as a list it is `rt.OrEmpty(*env)`
 *   where that read may show the nil ([needsDeref]).
 * Not covered (docs/dialect.md): an element of a Go collection other than a `[][]byte` result (`m[k]` of a Go `map[K][]V` whose value is nil), a component of
 * the pairs of a Go `iter.Seq2`.
 *
 * P-198d ([libraryMode], ADR-0045 "Amended in P-198d" rule 7): a library compiled alone does not see the programs that hand its instances to Go or pass its functions
 * to Go as values, so every class and every function that a program can reach ([consumerReachable]: no `private` on it or a class around it) counts as given to Go:
 * its classes are [goFilled] seeds, its functions Go may call ([needsEntry]). Sound without the program's facts, and the library's Go does not depend on the program.
 *
 * P-412 (Q903): the same for the functions of a library that is built with its sources (a project without a top-level `fun main`, [exportedApi]): Go code calls its
 * exported functions and members directly ([exported]: `public` or `protected` all the way up, `internal` where the project has several Go packages), so a non-null
 * array, list, map or set parameter of one is non-nil on entry when the body lets it reach a nullable place. The `gokt export` wrappers (`@Throws`, `@GoOverloads`)
 * only change the results and fill in defaults; they do not look at a nil argument.
 *
 * P-198c (ADR-0045 B'): whether the library's own code gives a class's instances to Go is in its bodies, which a library header does not have: the header records
 * it (`gofilled`, [isFilled] of the library's compile), and [headerFilled] are those classes of the headers a program is compiled against, [filled] from the start.
 */
class GoNilReads(files: List<IrFile>, private val libraryMode: Boolean = false, headerFilled: Collection<IrClass> = emptyList(), private val exportedApi: Boolean = false) {
    private val users = files.toSet()
    /** The node that holds a node of interest (an expression of a non-null slice / map type, a read of such a local or parameter, a `when` branch); identity keys. */
    private val parents = java.util.IdentityHashMap<IrElement, IrElement>()
    /** The reads of each local / parameter of a non-null slice / map type; lookups only. */
    private val reads = HashMap<IrValueSymbol, MutableList<IrGetValue>>()
    /** Per symbol: every read harmless; lookups only. A symbol in [deciding] counts as not harmless. */
    private val harmlessSymbols = HashMap<IrValueSymbol, Boolean>()
    private val deciding = HashSet<IrValueSymbol>()
    /** P-455: per symbol, [insertedInto] over non-null places and over all places (also nullable ones); the symbols whose reads [convert] has judged; lookups only. */
    private val inserted = HashMap<IrValueSymbol, Boolean>()
    private val written = HashMap<IrValueSymbol, Boolean>()
    private val inserting = HashSet<IrValueSymbol>()
    private val converted = HashSet<IrValueSymbol>()
    /** P-455: the conversions whose result reaches a nullable place that is written through, with the name of that place ([writeThroughNullable]). */
    private val conflicts = java.util.IdentityHashMap<IrExpression, String>()
    private val sources: MutableSet<IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
    /** P-346: the classes of the program whose properties Go may set ([goFilled]); the `MutableList` locals that hold a Go slice place; lookups only. */
    private val filled = HashSet<IrClass>()
    private val goMutableLocals = HashSet<IrValueSymbol>()
    /** The functions of lambdas and anonymous functions (`{ p -> }`, `fun(p) {}`), those of them that only Kotlin calls; lookups only. */
    private val functionValues = HashSet<IrSymbol>()
    private val onlyInvoked = HashSet<IrSymbol>()
    private val lambdaLocals = HashMap<IrValueSymbol, IrSymbol>()
    private val lambdaReads = HashMap<IrValueSymbol, MutableList<Pair<IrGetValue, IrElement?>>>()
    /** The calls of each function whose result is a non-null slice / map, the functions named other than by a call (a reference), and those declared where a statement or member is; lookups only. */
    private val calls = HashMap<IrSimpleFunctionSymbol, MutableList<IrCall>>()
    private val referenced = HashSet<IrSymbol>()
    private val declared = HashSet<IrSimpleFunctionSymbol>()
    /** Per function: every call uses the result harmlessly; lookups only. A function in [decidingResults] counts as not harmless. */
    private val harmlessResults = HashMap<IrSimpleFunctionSymbol, Boolean>()
    private val decidingResults = HashSet<IrSimpleFunctionSymbol>()

    init {
        val candidates = ArrayList<IrExpression>()
        val propertyReads = ArrayList<IrExpression>()
        val seeds = ArrayList<IrClass>()
        val stack = ArrayList<IrElement>()
        for (f in files) {
            stack += f
            f.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    val parent = stack.lastOrNull()
                    if (parent != null) {
                        when {
                            element is IrGetValue && (nilShaped(element.symbol.owner.type) || mapShaped(element.symbol.owner.type)) -> { parents[element] = parent; reads.getOrPut(element.symbol) { ArrayList() } += element }
                            element is IrExpression && (nilShaped(element.type) || mutableList(element.type) || mapShaped(element.type)) -> parents[element] = parent
                            element is IrCall && isAppendToFresh(element.symbol.owner) -> parents[element] = parent
                            element is IrBranch || element is IrSpreadElement -> parents[element] = parent
                        }
                    }
                    if (element is IrCall && nilShaped(element.type)) calls.getOrPut(element.symbol) { ArrayList() } += element
                    if (element is IrCall && (nilShaped(element.type) || mutableList(element.type)) && isGoRead(element)) candidates += element
                    // P-346: a property read that Go may have written ([goFilled] decides the class once every class is seen)
                    if ((element is IrCall || element is IrGetField) && nilShaped((element as IrExpression).type) && propertyClass(element) != null) propertyReads += element
                    // P-346: a class whose instance is given to Go (`unmarshal(data, doc)`), or that carries struct tags
                    if (element is IrFunctionAccessExpression && GoStub.ofFunction(element.symbol.owner) != null) for (a in element.arguments) if (a != null) seeds += classesIn(uncast(a).type)
                    if (element is IrClass && hasTags(element)) seeds += element
                    // P-198d: in library mode a program may hand any instance of a class it can reach to Go
                    if (libraryMode && element is IrClass && consumerReachable(element)) seeds += element
                    // P-346: `val env = cmd.env`, a MutableList local of a Go slice place
                    if (element is IrVariable && !element.isVar && mutableList(element.type) && (element.initializer as? IrCall)?.let { mutableList(it.type) && isGoRead(it) } == true) goMutableLocals += element.symbol
                    when (element) {
                        is IrCallableReference<*> -> reference(element.symbol)
                        is IrRawFunctionReference -> reference(element.symbol)
                        is IrRichCallableReference<*> -> element.reflectionTargetSymbol?.let(::reference)
                        is IrFunctionExpression -> functionValues += element.function.symbol
                        // `val f = { xs -> ... }`: the lambda of a local whose reads are calls of it (decided after the walk)
                        is IrVariable -> if (!element.isVar) (element.initializer as? IrFunctionExpression)?.let { lambdaLocals[element.symbol] = it.function.symbol }
                        is IrGetValue -> if (element.symbol in lambdaLocals) lambdaReads.getOrPut(element.symbol) { ArrayList() } += (element to parent)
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
        // a lambda that only Kotlin calls: kept in a local `val` whose every read is the receiver of its `invoke`
        for ((v, fn) in lambdaLocals) if (lambdaReads[v].orEmpty().all { (read, parent) -> parent is IrCall && parent.symbol.owner.name.asString() == "invoke" && parent.arguments.firstOrNull() === read }) onlyInvoked += fn
        // P-198c: what the library's code gives to Go is not in its header, which records the classes it fills
        seeds += headerFilled
        for (c in seeds) fill(c)
        for (r in propertyReads) if (propertyClass(r) in filled) candidates += r
        for (c in candidates) if (isMap(c.type)) convert(c, c) else if (!harmless(c)) sources += c
    }

    /** P-346: [c] and the classes of the program that its properties hold (`List<Inner>`, `Map<String, Inner>`, `Inner?`) are [filled]. */
    private fun fill(c: IrClass) {
        if (c.fileOrNull !in users || !filled.add(c)) return
        for (d in c.declarations) {
            val field = (d as? IrProperty)?.backingField ?: continue
            classesIn(field.type).forEach(::fill)
        }
    }

    /** The classes of the program in [t] and its type arguments. */
    private fun classesIn(t: IrType): List<IrClass> {
        val out = ArrayList<IrClass>()
        fun walk(x: IrType, depth: Int) {
            if (depth > 8 || x !is IrSimpleType) return
            TypeMapper.userClass(x)?.let { out += it }
            for (a in x.arguments) (a as? IrTypeProjection)?.type?.let { walk(it, depth + 1) }
        }
        walk(t, 0)
        return out
    }

    /** The class of the program that owns the property [e] reads (a default getter call, a read of the backing field); null for any other expression. */
    private fun propertyClass(e: IrElement): IrClass? {
        val field = when (e) {
            is IrGetField -> e.symbol.owner
            is IrCall -> e.symbol.owner.takeIf { f -> f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }?.correspondingPropertySymbol?.owner?.takeIf { it.getter === e.symbol.owner }?.backingField
            else -> null
        } ?: return null
        val c = field.parentClassOrNull ?: return null
        return c.takeIf { it.fileOrNull in users }
    }

    /** A class with struct tags (`@GoTags("json")`, a preset, `@GoTag` on a property): made for a Go codec, which may write nil into its properties. */
    private fun hasTags(c: IrClass): Boolean = hasStructTags(c)

    /** [e] without the implicit casts around it. */
    private fun uncast(e: IrExpression): IrExpression {
        var x = e
        while (x is IrTypeOperatorCall && (x.operator == IrTypeOperator.IMPLICIT_CAST || x.operator == IrTypeOperator.IMPLICIT_NOTNULL)) x = x.argument
        return x
    }

    /** [s] is named other than by a call: a function reference, a property reference (its accessors). */
    private fun reference(s: IrSymbol) {
        referenced += s
        (s.owner as? IrProperty)?.let { p -> p.getter?.let { referenced += it.symbol }; p.setter?.let { referenced += it.symbol } }
    }

    /** P-412: the project has several Go packages, so `internal` is exported (the rule of `GoNaming.exportInternal`). */
    private val severalPackages: Boolean = files.filter(ExternalTests::countsAsPackage).map { it.packageFqName.asString() }.distinct().size > 1

    /**
     * P-412: true when Go code can name [d] (a function or constructor of a library): neither it, nor its property, nor a class around it is `private` or local, and
     * none is `internal` unless the project has several Go packages (then `internal` is exported).
     */
    private fun exported(d: IrDeclaration): Boolean {
        var x: IrDeclaration = (d as? IrSimpleFunction)?.correspondingPropertySymbol?.owner ?: d
        repeat(64) {
            val v = (x as? org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility)?.visibility
            if (v == DescriptorVisibilities.PRIVATE || v == DescriptorVisibilities.PRIVATE_TO_THIS || v == DescriptorVisibilities.LOCAL) return false
            if (v == DescriptorVisibilities.INTERNAL && !severalPackages) return false
            x = when (val p = x.parent) {
                is IrFile -> return true
                is IrClass -> p
                else -> return false
            }
        }
        return false
    }

    /**
     * P-198d: true when a program that uses the library can name [d]: neither [d] (for an accessor: its property) nor a class around it is `private` or local
     * (`internal` and `protected` count: a library's internal is exported in library mode, and an `inline` body or a subclass of the program reaches them).
     */
    private fun consumerReachable(d: IrDeclaration): Boolean {
        var x: IrDeclaration = (d as? IrSimpleFunction)?.correspondingPropertySymbol?.owner ?: d
        repeat(64) {
            val v = (x as? org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility)?.visibility
            if (v == DescriptorVisibilities.PRIVATE || v == DescriptorVisibilities.PRIVATE_TO_THIS || v == DescriptorVisibilities.LOCAL) return false
            x = when (val p = x.parent) {
                is IrFile -> return true
                is IrClass -> p
                else -> return false
            }
        }
        return false
    }

    /**
     * P-198c: true when Go may write nil into a property of the class [c] of the program ([fill]) that holds an array, list, map or set (a read of it is made non-nil):
     * the header role `gofilled`. A class without such a property of its own needs no role: the classes its properties hold are [fill]ed again by the program.
     */
    fun isFilled(c: IrClass): Boolean = c in filled && c.declarations.any { d -> (d as? org.jetbrains.kotlin.ir.declarations.IrProperty)?.backingField?.let { nilShaped(it.type) } == true }

    /** True when the Go read [e] is made non-nil (`rt.OrEmpty` / `rt.OrEmptyMap`, see [GoNilReads]). */
    fun needs(e: IrExpression): Boolean = (e is IrCall || e is IrGetField || e is IrGetValue) && nilShaped(e.type) && e in sources

    /**
     * P-455: the name of the nullable variable or parameter when the conversion at [e] ([needs]) gives it a map or set that is written through it (`n!![k] = v`,
     * `n?.put`): the write into a nil one would go into a new map and be lost, and keeping the nil would make the value `null`, so the program is reported.
     */
    fun writeThroughNullable(e: IrExpression): String? = conflicts[e]

    /**
     * True when the slice of the Go read [e], a `MutableList` (the address of a Go field or variable, `&r.Env`, never nil itself), is made non-nil where it is
     * read as a list (`rt.OrEmpty(*p)`, see [GoNilReads]). The address itself stays as it is: a write through it (`cmd.env.add(x)`) must reach the Go field.
     */
    fun needsDeref(e: IrExpression): Boolean =
        (e is IrCall && mutableList(e.type) && e in sources) || (e is IrGetValue && e.symbol in goMutableLocals && mutableList(e.type) && !harmless(e))

    /**
     * P-346 (Q799): true when [f] makes its parameter [p] non-nil on entry (`if p == nil { p = []byte{} }`): [p] is a non-null array, list, map or set, Go may call
     * [f] with a nil there (a lambda or a referenced function, which may become a Go func value; a method that implements a method of a Go interface), and a read of
     * [p] in the body may reach a place where nil reads as `null`. A call from Kotlin never passes such a nil (a Go read given to it is made non-nil at the read).
     */
    fun needsEntry(f: IrFunction, p: IrValueParameter): Boolean {
        if (p.kind != IrParameterKind.Regular || p.varargElementType != null || !nilShaped(p.type) || f.body == null) return false
        if (!goMayCall(f)) return false
        return needsValue(p.symbol, p.type)
    }

    /** P-346 (Q799): true when the variable [v] of a destructured Go call (`val (lines, n) = f()`) is made non-nil after the call: its reads may show the nil. */
    fun needsLocal(v: IrVariable): Boolean = nilShaped(v.type) && needsValue(v.symbol, v.type)

    /** True when the variable or parameter [s] is made non-nil where it is set; a map that is inserted into stays as it is, its other reads are converted (P-455). */
    private fun needsValue(s: IrValueSymbol, type: IrType): Boolean {
        if (isMap(type) && insertedInto(s, false)) {
            convertReads(s)
            return false
        }
        return !readsHarmless(s)
    }

    /** Every read of [s] is harmless (see [harmlessSymbol], without its question who calls a parameter's function). */
    private fun readsHarmless(s: IrValueSymbol): Boolean {
        harmlessSymbols[s]?.let { return it }
        entryReads[s]?.let { return it }
        if (!deciding.add(s)) return false
        val result = try { reads[s].orEmpty().all { harmless(it) } } finally { deciding.remove(s) }
        entryReads[s] = result
        return result
    }

    private val entryReads = HashMap<IrValueSymbol, Boolean>()

    /** A function that Go may call: a lambda, a function named by a reference (both may become a Go func value), an implementation of a Go interface's method. */
    private fun goMayCall(f: IrFunction): Boolean {
        if (f.symbol in referenced) return true
        // P-198d: in library mode a program may name any function it can reach as a value and give it to Go
        if (libraryMode && (f.parent is IrFile || f.parent is IrClass) && consumerReachable(f)) return true
        // P-412 (Q903): a function that Go code calls directly: the exported API of a library built from its sources
        if (exportedApi && (f.parent is IrFile || f.parent is IrClass) && exported(f)) return true
        if (f.symbol in functionValues) return f.symbol !in onlyInvoked
        return f is IrSimpleFunction && implementsGo(f, 0)
    }

    private fun implementsGo(f: IrSimpleFunction, depth: Int): Boolean = depth < 32 && f.overriddenSymbols.any { o ->
        (o.owner.parent as? IrClass)?.let { GoStub.isStubClass(it) } == true || implementsGo(o.owner, depth + 1)
    }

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

    /**
     * P-455: where the map or set [e], which may be nil, is made non-nil. A value that is not inserted into is converted here when it is not [harmless]. One that
     * may be inserted into ([insertedInto]) stays Go's own map, so that the write into a nil one panics and is never lost in a new map; the conversion moves on to
     * the reads of it that are neither harmless nor inserted into (`val q: Map<K, V>? = m`). [leaf]: the innermost read on the way to [e], where it is emitted.
     */
    private fun convert(e: IrExpression, leaf: IrExpression) {
        if (harmless(e)) return
        val at = if (e is IrGetValue || e is IrCall || e is IrGetField) e else leaf
        if (!insertedInto(e, false)) {
            sources += at
            writtenAlias(e)?.let { conflicts[at] = it.owner.name.asString() }
            return
        }
        when (val p = parents[e]) {
            is IrVariable -> convertReads(p.symbol)
            is IrSetValue -> convertReads(p.symbol)
            is IrTypeOperatorCall -> convert(p, at)
            is IrBranch -> (parents[p] as? IrWhen)?.let { convert(it, at) }
            is IrContainerExpression -> convert(p, at)
            is IrReturn -> (p.returnTargetSymbol.owner as? IrReturnableBlock)?.let { convert(it, at) }
            is IrFunctionAccessExpression -> {
                val i = p.arguments.indexOfFirst { it === e }
                val callee = p.symbol.owner
                if (!(i == 0 && isInsert(callee))) callee.parameters.getOrNull(i)?.let { convertReads(it.symbol) }
            }
            else -> {}
        }
    }

    private fun convertReads(s: IrValueSymbol) {
        if (converted.add(s)) reads[s].orEmpty().forEach { convert(it, it) }
    }

    /**
     * The nullable map or set variable or parameter that the value [e] reaches, also through locals and parameters of the non-null type, and that is written
     * through; null when there is none. [seen]: the non-null symbols already followed.
     */
    private fun writtenAlias(e: IrExpression, seen: MutableSet<IrValueSymbol> = HashSet()): IrValueSymbol? {
        fun of(s: IrValueSymbol): IrValueSymbol? = when {
            mapShaped(s.owner.type) && s.owner.type.isMarkedNullable() -> s.takeIf { insertedInto(it, true) }
            nilShaped(s.owner.type) && seen.add(s) -> reads[s].orEmpty().firstNotNullOfOrNull { writtenAlias(it, seen) }
            else -> null
        }
        return when (val p = parents[e]) {
            is IrVariable -> of(p.symbol)
            is IrSetValue -> of(p.symbol)
            is IrTypeOperatorCall -> writtenAlias(p, seen)
            is IrBranch -> (parents[p] as? IrWhen)?.let { writtenAlias(it, seen) }
            is IrContainerExpression -> if (p.statements.lastOrNull() === e) writtenAlias(p, seen) else null
            is IrReturn -> (p.returnTargetSymbol.owner as? IrReturnableBlock)?.let { writtenAlias(it, seen) }
            is IrFunctionAccessExpression -> {
                val callee = p.symbol.owner
                callee.parameters.getOrNull(p.arguments.indexOfFirst { it === e })?.takeIf { staticTarget(callee) }?.let { of(it.symbol) }
            }
            else -> null
        }
    }

    /**
     * P-455: true when the map or set [e] may be inserted into (`m[k] = v`, `put`, `add`), also through a local, the value of an inlined call (`apply`, `also`,
     * `getOrPut`) or a parameter of a function of the program; with [nullable] also through nullable places and `!!`.
     */
    private fun insertedInto(e: IrExpression, nullable: Boolean): Boolean {
        fun follows(t: IrType) = if (nullable) mapShaped(t) else nilShaped(t)
        val p = parents[e] ?: return false
        return when (p) {
            is IrVariable -> p.initializer === e && follows(p.type) && insertedInto(p.symbol, nullable)
            is IrSetValue -> p.value === e && follows(p.symbol.owner.type) && insertedInto(p.symbol, nullable)
            is IrTypeOperatorCall -> follows(p.type) && insertedInto(p, nullable)
            is IrBranch -> p.result === e && (parents[p] as? IrWhen)?.let { follows(it.type) && insertedInto(it, nullable) } == true
            is IrContainerExpression -> p.statements.lastOrNull() === e && follows(p.type) && insertedInto(p, nullable)
            is IrReturn -> p.value === e && (p.returnTargetSymbol.owner as? IrReturnableBlock)?.let { follows(it.type) && insertedInto(it, nullable) } == true
            is IrFunctionAccessExpression -> {
                val i = p.arguments.indexOfFirst { it === e }
                val callee = p.symbol.owner
                if (nullable && callee.name.asString() == "CHECK_NOT_NULL") return insertedInto(p, true)
                val param = callee.parameters.getOrNull(i) ?: return false
                (i == 0 && isInsert(callee)) || (staticTarget(callee) && follows(param.type) && insertedInto(param.symbol, nullable))
            }
            else -> false
        }
    }

    private fun insertedInto(s: IrValueSymbol, nullable: Boolean): Boolean {
        val memo = if (nullable) written else inserted
        memo[s]?.let { return it }
        if (!inserting.add(s)) return false
        val result = try { reads[s].orEmpty().any { insertedInto(it, nullable) } } finally { inserting.remove(s) }
        // a `false` found inside a recursion is not final
        if (result || inserting.isEmpty()) memo[s] = result
        return result
    }

    /** `m.get(k)`, `m.remove(k)`, the Go read `m[k]`: the result is an element, never the map, and Go reads a nil map. */
    private fun isElementRead(f: IrFunction): Boolean = f.name.asString().let { it == "get" || it == "remove" || it == "getOrZero" } && isStdlib(f) &&
        f.parameters.firstOrNull()?.type?.classFqName?.asString().let { it == "kotlin.collections.Map" || it == "kotlin.collections.MutableMap" }

    /** A declaration of the stdlib, not a function of the program or of Go that has the same name (`fun add(m: MutableMap<K, V>)`). */
    private fun isStdlib(f: IrFunction): Boolean = f.getPackageFragment().packageFqName.asString().let { it == "kotlin.collections" || it == "gokotlin.internal" }

    /** A member of `MutableMap` / `MutableSet` that adds an entry to its receiver (`putAll`, `addAll`, `getOrPut` and `+=` of the stdlib are inlined to these). */
    private fun isInsert(f: IrFunction): Boolean = f.name.asString() in INSERTS && isStdlib(f) && f.parameters.firstOrNull()?.type?.classFqName?.asString().let { it == "kotlin.collections.MutableMap" || it == "kotlin.collections.MutableSet" }

    /** The argument [i] of [c], a value of a non-null slice / map type. */
    private fun argument(c: IrFunctionAccessExpression, i: Int): Boolean {
        val callee = c.symbol.owner
        // Go takes nil as it is: a parameter, a receiver, the value of a field write
        if (GoStub.ofFunction(callee) != null) return true
        if (i == 0 && isElementRead(callee)) return true
        if (c is IrCall) {
            val f = c.symbol.owner
            if (isPrint(f)) return true
            // P-346: `"" + xs` is text of the static, non-null type, as a template is (`rt.ToString`: a nil list prints `[]`)
            if (i == 1 && isStringPlus(f)) return true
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

    /**
     * `*xs` into a function with a body (P-325 makes its vararg non-nil where that matters), one of a library header (P-198c: the library's compile does so from
     * its body) or a Go variadic (Go passes nil for no arguments itself).
     */
    private fun spreadTarget(v: IrVararg): Boolean {
        val callee = calleeOfVararg(v) ?: return false
        return GoStub.ofFunction(callee) != null || (callee.body != null && callee.fileOrNull in users) || gokotlin.backend.HeaderDeclarations.inHeader(callee)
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

    /** `String.plus(other: Any?)`: the text of [other]. */
    private fun isStringPlus(f: IrSimpleFunction): Boolean =
        f.name.asString() == "plus" && (f.parent as? IrClass)?.let { it.name.asString() == "String" && (it.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" } == true

    /** A read of a Go value: a call of a binding stub (a function, method, field or package variable getter). */
    private fun isGoRead(c: IrCall): Boolean {
        val callee = c.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner
        if (property != null && property.setter === callee) return false
        // P-452: a Go map of structs itself is only read by operations that take nil; an empty map in its place would swallow a write (`rt.OrEmptyMap(s.Items)[k] = v`)
        val stub = GoStub.ofFunction(callee) ?: return false
        if (stub.recv == "elements" && stub.returns.firstOrNull().orEmpty().let { it.isEmpty() || it == "bytes" }) return false // P-799: `append([]string{}, s...)`
        return !GoSlices.isMapPlace(c)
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

        /** A map or set type, nullable or not. */
        private fun mapShaped(t: IrType): Boolean = t is IrSimpleType && t.classFqName?.asString() in MAPS

        /** True for a map type ([nilShaped]): `rt.OrEmptyMap`, else `rt.OrEmpty`. */
        fun isMap(t: IrType): Boolean = t.classFqName?.asString() in MAPS

        /** The template of a stdlib copy into a new slice: `append([]$T0{}, $0...)`, `&append($R{}, $0...)`. */
        private val FRESH_COPY = Regex("""&?append\((\[]\$\w+|\$\w+)\{}, \$0\.\.\.\)""")

        private val INSERTS = setOf("set", "put", "putAll", "add", "addAll")

        private val MAPS = setOf("kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.Set", "kotlin.collections.MutableSet")
        private val COLLECTIONS = MAPS + setOf("kotlin.collections.List", "kotlin.collections.EntrySet", "kotlin.collections.Collection")
    }
}
