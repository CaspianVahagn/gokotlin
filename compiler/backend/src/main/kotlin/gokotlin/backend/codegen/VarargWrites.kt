package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.VariantDemand
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import java.util.IdentityHashMap

/**
 * Q51, P-507: which calls `f(*arr)` pass a copy (`slices.Clone(arr)...`) of the array. Kotlin always copies; Go's `f(arr...)` is the caller's own slice, which is the same
 * program as long as no body that may run writes to its `vararg` parameter or keeps it.
 *
 * **The bodies that may run** ([mayWrite]):
 * - a function that nothing overrides: its own. An inherited member (a fake override): the one of the class that declares it;
 * - an open, abstract or interface member: for each class of the program below the static class of the call the member that the class has, declared or inherited
 *   (`class B : A(), I` runs `A.f` for `I.f`), and each lambda or function that is converted to the `fun interface`; `super.f(*xs)` runs one body;
 * - a member that `I by b` makes hands its own array on, as in Kotlin: the bodies behind the call of `b`;
 * - when other code can add an override (a member of a library's class, and in the Go of a library or of an exported module a member that a user may override), not
 *   all bodies are known and the array is copied;
 * - a Go function or a stdlib function without a body: Go passes the slice, and so do we. The body of a library function is in the library's Go; its header records
 *   the answer ([ROLE]).
 *
 * **What runs during the call** ([mayChange], P-521) is asked for a callee that only reads: its copy is needed when the array may be written meanwhile.
 *
 * **What a body does** ([keeps]) is conservative: only the reads that cannot pass the array on are known to be harmless, everything else (`xs[i] = v`, a store, a return,
 * an argument, a use in a lambda, a local function or an object, which may run later) counts. Harmless are `xs[i]`, `xs.size`, a `for` over it, an argument of a stdlib
 * function that gives a scalar or a new collection, `xs.asList()` used in one of these ways, a `val` that is one of them, and the spread `g(*xs)` into a function with
 * a body, a call that copies itself where `g` needs it.
 */
class VarargWrites(
    /** The files that Go is generated for. */
    private val files: List<IrFile>,
    private val header: HeaderDeclarations? = null,
    /** True when code outside [files] may override the members of their classes that it can see: the Go of a library, an export, a module without a `main`. */
    private val openWorld: Boolean = false,
    /** P-483: the functions ([VariantDemand.function]) that write in another selection of a program with `@file:GoBuild` files. */
    private val otherSelections: Set<String> = emptySet(),
    /** P-521: true in a program with `@file:GoBuild` files, where the other selections' writes are not known here. */
    private val variants: Boolean = false,
) {
    private class Bodies {
        /** The declared functions of which one may run. */
        val functions = LinkedHashSet<IrSimpleFunction>()
        /** The function values converted to the `fun interface`, with the index of the array among their parameters. */
        val values = ArrayList<Pair<IrExpression, Int>>()
    }

    /** By a member with a `vararg`: what a call of it may run; lookups only. */
    private val below: IdentityHashMap<IrSimpleFunction, Bodies> by lazy(LazyThreadSafetyMode.NONE) { scan() }
    private val decided = IdentityHashMap<IrFunction, Boolean>() // lookups only
    private val kept = IdentityHashMap<IrFunction, Boolean>() // lookups only

    /** True when a call of [callee] may change or keep the array given to its `vararg` parameter; [superCall]: `super.f(..)`, which runs the body of the superclass. */
    fun mayWrite(callee: IrFunction, superCall: Boolean = false): Boolean {
        if (superCall && callee is IrSimpleFunction) return named(callee) || real(callee).any { runs(it, HashSet()) }
        return decided.getOrPut(callee) { named(callee) || mayRun(callee, HashSet()) }
    }

    /**
     * P-521: true when something that runs during a call `f(*arr)` of a reading [callee] may write to the array of the type [spread] through another name of it
     * (a global, a field, the capture of a lambda): then Kotlin's copy is needed too. A callee without a Kotlin body (Go, the stdlib) is not asked. Writes of
     * another goroutine that nothing synchronises are a data race in Kotlin as well and do not count.
     *
     * 0. The function's own `vararg` parameter, which it neither writes nor keeps, has no other name that could be written: it is the function's copy, or a caller's
     *    array that this rule found unchanging for the whole call.
     *    The same for a `val` of a new array that the function only reads, writes itself and spreads ([private]): no code of the call can reach it.
     * 1. A closed program that writes to no existing array of the type ([written]) needs no copy.
     * 2. Else no copy only when the bodies that run call nothing that may write ([quiet]): no function value, no open member, no Go function, no stdlib function of
     *    an argument that can run code (`toString` of a class), and no body that writes such an array.
     */
    fun mayChange(callee: IrFunction, superCall: Boolean, spread: IrExpression): Boolean {
        val kind = arrayKind(spread.type) ?: return false
        if (forwarded(spread) || private(spread)) return false
        val bodies = if (superCall && callee is IrSimpleFunction) real(callee) else if (callee is IrSimpleFunction) real(callee) + below[callee]?.functions.orEmpty() else listOf(callee)
        val values = if (superCall || callee !is IrSimpleFunction) emptyList() else below[callee]?.values.orEmpty()
        if (bodies.none { it.body != null || HeaderDeclarations.inHeader(it) } && values.isEmpty()) return false
        if (!openWorld && !variants && kind !in written) return false
        if (!superCall && callee is IrSimpleFunction && canBeOverriddenElsewhere(callee)) return true
        val seen = HashSet<IrFunction>()
        return bodies.any { !quiet(it, kind, seen) } || values.any { (e, _) -> (e as? IrFunctionExpression)?.let { !quiet(it.function, kind, seen) } ?: true }
    }

    /** True when [spread] reads the `vararg` parameter of a function that only reads it ([keeps]). */
    private fun forwarded(spread: IrExpression): Boolean {
        val param = (spread as? IrGetValue)?.symbol?.owner as? IrValueParameter ?: return false
        if (param.varargElementType == null) return false
        val f = param.parent as? IrFunction ?: return false
        return f.body != null && !runs(f, HashSet())
    }

    /** True when [spread] reads a `val` that holds a new array which nothing else can have: the function neither stores it, passes it on nor uses it in a lambda. */
    private fun private(spread: IrExpression): Boolean {
        val v = (spread as? IrGetValue)?.symbol?.owner as? IrVariable ?: return false
        if (v.isVar || v.initializer?.let(::isFresh) != true) return false
        return !keeps(homes[v] ?: return false, v.symbol, ownWrites = true)
    }

    /** The body of the function that declares each local; lookups only. */
    private val homes: IdentityHashMap<IrVariable, IrBody> by lazy(LazyThreadSafetyMode.NONE) {
        val out = IdentityHashMap<IrVariable, IrBody>()
        for (file in files) file.acceptChildren(object : IrVisitorVoid() {
            var body: IrBody? = null
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) {
                val outer = body
                body = declaration.body
                super.visitFunction(declaration)
                body = outer
            }
            override fun visitVariable(declaration: IrVariable) {
                body?.let { out[declaration] = it }
                super.visitVariable(declaration)
            }
        }, null)
        out
    }

    /** The Go element types of which an array of the type [t] can be, as a name; null when [t] is no array. */
    private fun arrayKind(t: IrType): String? = t.classFqName?.asString()?.takeIf { Builtins.isArrayClass(it) }

    /** The array types that some code of the program may write to after their creation, or hand to code that may. */
    private val written: Set<String> by lazy(LazyThreadSafetyMode.NONE) {
        val out = HashSet<String>() // lookups only
        for (file in files) file.acceptChildren(object : IrVisitorVoid() {
            val fresh = HashSet<IrValueSymbol>()
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) {
                // a new array written by the function that made it, or its own `vararg`, outside every lambda, is no array of a caller's
                val outer = HashSet(fresh)
                fresh.clear()
                vararg(declaration)?.let { fresh += it.symbol } // its own `vararg`: a copy where it writes it
                super.visitFunction(declaration)
                fresh.clear()
                fresh += outer
            }
            override fun visitVariable(declaration: IrVariable) {
                if (!declaration.isVar && declaration.initializer?.let(::isFresh) == true) fresh += declaration.symbol
                super.visitVariable(declaration)
            }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                written(expression, fresh)?.let { out += it }
                if (foreign(expression.symbol.owner)) {
                    val variadic = expression.symbol.owner.parameters
                    for ((i, a) in expression.arguments.withIndex()) if (a != null && variadic.getOrNull(i)?.varargElementType == null) arrayKind(unwrapped(a).type)?.let { out += it }
                    arrayKind(expression.type)?.let { out += it }
                }
                super.visitFunctionAccess(expression)
            }
        }, null)
        out
    }

    /** True for a function of a Go package or of a gokotlin library, whose body is not known here. */
    private fun foreign(f: IrFunction): Boolean = HeaderDeclarations.inHeader(f) || GoStub.ofFunction(f) != null || f.parentClassOrNull?.let { GoStub.isStubClass(it) } == true

    private fun unwrapped(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall) unwrapped(e.argument) else e

    private fun stdlib(f: IrFunction): Boolean {
        var p = f.parent
        while (p is IrDeclaration) p = p.parent
        val name = (p as? IrPackageFragment)?.packageFqName?.asString() ?: return false
        return (name == "kotlin" || name.startsWith("kotlin.") || name == "gokotlin" || name.startsWith("gokotlin.")) && !foreign(f) && (p !is IrFile || p !in fileSet)
    }

    /** The array type that the call [c] writes to (`a[i] = v`, `sort()`), or null; not an array of [fresh]. */
    private fun written(c: IrFunctionAccessExpression, fresh: Set<IrValueSymbol>): String? {
        if (c !is IrCall) return null
        val callee = c.symbol.owner
        val kind = Builtins.classify(callee, c.arguments.size)
        val changes = if (kind is CalleeKind.ArrayOp) kind.op == "set" else stdlib(callee) && callee.name.asString() in MUTATORS
        if (!changes) return null
        // `copyInto(destination)` writes its argument, every other one its receiver
        val receiver = c.arguments.getOrNull(if (callee.name.asString() == "copyInto") 1 else 0) ?: return null
        val target = unwrapped(receiver)
        if (target is IrGetValue && target.symbol in fresh) return null
        return arrayKind(receiver.type) // the type after a smart cast or `as`
    }

    /** True for an expression that is a new array. */
    private fun isFresh(e: IrExpression): Boolean = when (e) {
        is IrTypeOperatorCall -> isFresh(e.argument)
        is IrVararg -> true
        is IrConstructorCall -> arrayKind(e.type) != null
        is IrCall -> stdlib(e.symbol.owner) && e.symbol.owner.name.asString().let { it == "arrayOf" || it.endsWith("ArrayOf") || it.endsWith("Array") && (it.startsWith("to") || it.startsWith("copy") || it == "emptyArray") || it in FRESH }
        is IrBlock -> (e.statements.lastOrNull() as? IrExpression)?.let(::isFresh) == true
        else -> false
    }

    /** True for `x.iterator()` of the stdlib on a value that is [inert]. */
    private fun iteratesInert(e: IrExpression): Boolean = e is IrCall && e.symbol.owner.name.asString() == "iterator" && stdlib(e.symbol.owner) && e.arguments.all { a -> a == null || inert(a.type) }

    /**
     * A value of this type runs no code of the program when a stdlib function compares, hashes, prints or iterates it. Not `Iterable` and `Iterator`: a class of the
     * program can be one. The other [COLLECTIONS] are types that no class of the program can implement, inert when their type arguments are.
     */
    private fun inert(t: IrType): Boolean {
        val fq = t.classFqName?.asString() ?: return false
        if (fq in INERT) return true
        if (!Builtins.isArrayClass(fq) && fq !in COLLECTIONS) return false
        return (t as? IrSimpleType)?.arguments.orEmpty().all { a -> (a as? IrTypeProjection)?.type?.let(::inert) == true }
    }

    private val quietly = IdentityHashMap<IrFunction, HashMap<String, Boolean>>() // lookups only

    /** True when nothing that the body of [f] runs may write an array of the type [kind]; [seen]: the functions on the way, which add nothing a second time. */
    private fun quiet(f: IrFunction, kind: String, seen: MutableSet<IrFunction>): Boolean {
        quietly[f]?.get(kind)?.let { return it }
        if (!seen.add(f)) return true
        // P-521: a library's header says whether its function is quiet for an array of its `vararg`'s type ([QUIET_ROLE])
        if (HeaderDeclarations.inHeader(f)) return vararg(f)?.let { arrayKind(it.type) == kind } == true && header?.name(f, QUIET_ROLE) != null
        // a property accessor that the compiler makes reads or sets its field
        if (f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !foreign(f)) return true
        val body = f.body?.takeIf { !foreign(f) } ?: return false
        var quiet = true
        val fresh = HashSet<IrValueSymbol>()
        vararg(f)?.let { fresh += it.symbol }
        /** The iterators of the `for` loops over a value that is [inert]: their `hasNext` / `next` run no code. */
        val silent = HashSet<IrValueSymbol>()
        val walker = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (quiet) element.acceptChildren(this, null) }
            // a lambda or a local function runs where it is called: a call of a function value or of a member is loud there
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitClass(declaration: IrClass) {}
            override fun visitVariable(declaration: IrVariable) {
                if (!declaration.isVar && declaration.initializer?.let(::isFresh) == true) fresh += declaration.symbol
                if (!declaration.isVar && declaration.initializer?.let(::iteratesInert) == true) silent += declaration.symbol
                super.visitVariable(declaration)
            }
            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (expression.arguments.any { !inert(it.type) }) quiet = false else super.visitStringConcatenation(expression)
            }
            override fun visitGetObjectValue(expression: IrGetObjectValue) { if (expression.type.classFqName?.asString() !in INERT) quiet = false }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (!quiet) return
                val callee = expression.symbol.owner
                val op = (callee as? IrSimpleFunction)?.let { Builtins.classify(it, expression.arguments.size) }
                quiet = when {
                    written(expression, fresh) == kind -> false
                    op is CalleeKind.ArrayOp -> true
                    stdlib(callee) && callee.name.asString().let { it == "hasNext" || it.startsWith("next") } && expression.arguments.singleOrNull().let { it is IrGetValue && it.symbol in silent } -> true
                    foreign(callee) -> false
                    expression is IrConstructorCall && !stdlib(callee) -> constructs(callee.parent as IrClass, kind, seen) && quiet(callee, kind, seen)
                    // the operators of a primitive or a String and the stdlib functions of values that run no code; `===`, `== null`
                    stdlib(callee) || callee.parentClassOrNull == null && op !is CalleeKind.UserFunction ->
                        callee.name.asString() in SILENT || expression.arguments.all { a -> a == null || a is IrConst || inert(a.type) || a is IrVararg && a.elements.all { el -> inert((if (el is IrSpreadElement) el.expression else el as IrExpression).type) } }
                    callee is IrSimpleFunction && (callee.modality != Modality.FINAL && callee.parentClassOrNull?.modality != Modality.FINAL && callee.parentClassOrNull != null) -> false
                    callee is IrSimpleFunction && callee.isFakeOverride -> real(callee).all { quiet(it, kind, seen) }
                    else -> quiet(callee, kind, seen)
                }
                if (quiet) expression.acceptChildren(this, null)
            }
        }
        body.acceptVoid(walker)
        for (p in f.parameters) p.defaultValue?.acceptVoid(walker)
        if (!quiet || seen.size == 1) quietly.getOrPut(f) { HashMap() }[kind] = quiet
        return quiet
    }

    /** True when the property initializers and `init` blocks of [c] are quiet ([quiet]). */
    private fun constructs(c: IrClass, kind: String, seen: MutableSet<IrFunction>): Boolean {
        if (c.declarations.any { it is IrAnonymousInitializer }) return false
        return c.declarations.filterIsInstance<IrProperty>().all { p -> p.backingField?.initializer?.expression.let { it == null || it is IrConst || it is IrGetValue } }
    }

    /** For the header of a library ([ROLE]): the `vararg` parameter that the body of [f] itself writes to or keeps, or null. */
    fun writtenParameter(f: IrFunction): String? = vararg(f)?.takeIf { runs(f, HashSet()) }?.name?.asString()

    /** For the header of a library ([QUIET_ROLE]): the `vararg` parameter of [f] when nothing that the body runs may write an array of its type ([quiet]), or null. */
    fun quietParameter(f: IrFunction): String? = vararg(f)?.takeIf { p -> writtenParameter(f) == null && arrayKind(p.type)?.let { quiet(f, it, HashSet()) } == true }?.name?.asString()

    /** P-483: the functions of the files that may write, for the compile of another selection. */
    fun demand(): Set<String> = (VariantDemand.declarations(files) + header?.declarations.orEmpty().asSequence()).filterIsInstance<IrFunction>()
        .filter { vararg(it) != null && mayWrite(it) }.map(VariantDemand::function).toSet()

    private fun named(f: IrFunction): Boolean = otherSelections.isNotEmpty() && VariantDemand.function(f) in otherSelections

    /** [mayWrite] of a call through [callee]; [seen]: the functions on the way, which add nothing a second time (`I by b` of an object that is given to itself). */
    private fun mayRun(callee: IrFunction, seen: MutableSet<IrFunction>): Boolean {
        if (callee !is IrSimpleFunction) return runs(callee, seen)
        if (canBeOverriddenElsewhere(callee)) return true
        val all = below[callee]
        return real(callee).any { runs(it, seen) } || all != null && (all.functions.any { runs(it, seen) } || all.values.any { (f, i) -> valueKeeps(f, i) })
    }

    /** True when the body of the declared function [f] may write to its vararg or keep it. */
    private fun runs(f: IrFunction, seen: MutableSet<IrFunction>): Boolean {
        val param = vararg(f) ?: return false
        if (f.origin == IrDeclarationOrigin.DELEGATED_MEMBER) {
            if (!seen.add(f)) return false
            val target = delegate(f, param) ?: return true
            return mayRun(target, seen)
        }
        if (HeaderDeclarations.inHeader(f)) return header?.name(f, ROLE) != null
        val body = f.body ?: return false
        return kept.getOrPut(f) { keeps(body, param.symbol) }
    }

    /** The member that the body of [f], made for `I by b`, calls with its own array. */
    private fun delegate(f: IrFunction, param: IrValueParameter): IrFunction? {
        var target: IrFunction? = null
        f.body?.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                if (expression.arguments.any { (it as? IrGetValue)?.symbol == param.symbol }) target = expression.symbol.owner
                super.visitCall(expression)
            }
        })
        return target
    }

    /** True when a class that is not in [files] can override the member [f] of the static class of a call. */
    private fun canBeOverriddenElsewhere(f: IrSimpleFunction): Boolean {
        val c = f.parentClassOrNull ?: return false
        if (f.modality == Modality.FINAL || c.modality == Modality.FINAL || f.visibility == DescriptorVisibilities.PRIVATE) return false
        if (HeaderDeclarations.inHeader(c)) return true
        if (!openWorld) return false
        var x: IrClass? = c
        while (x != null) {
            if (x.visibility != DescriptorVisibilities.PUBLIC && x.visibility != DescriptorVisibilities.PROTECTED) return false
            x = x.parent as? IrClass
        }
        return f.visibility != DescriptorVisibilities.INTERNAL
    }

    /** The declared functions behind [f]: itself, or those a fake override stands for. */
    private fun real(f: IrSimpleFunction): List<IrSimpleFunction> = if (!f.isFakeOverride) listOf(f) else f.overriddenSymbols.flatMap { real(it.owner) }

    private fun scan(): IdentityHashMap<IrSimpleFunction, Bodies> {
        val found = IdentityHashMap<IrSimpleFunction, Bodies>()
        fun above(f: IrSimpleFunction, seen: MutableSet<IrSimpleFunction>) { if (seen.add(f)) f.overriddenSymbols.forEach { above(it.owner, seen) } }
        for (file in files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {
                for (m in declaration.functions) {
                    if (vararg(m) == null) continue
                    val runs = real(m)
                    for (a in LinkedHashSet<IrSimpleFunction>().also { above(m, it) }) found.getOrPut(a) { Bodies() }.functions += runs
                }
                super.visitClass(declaration)
            }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.SAM_CONVERSION) {
                    val method = expression.typeOperand.classOrNull?.owner?.functions?.singleOrNull { it.modality == Modality.ABSTRACT }
                    val at = method?.parameters?.filter { it.kind == IrParameterKind.Regular }?.indexOfFirst { it.varargElementType != null } ?: -1
                    if (at >= 0) for (a in LinkedHashSet<IrSimpleFunction>().also { above(method!!, it) }) found.getOrPut(a) { Bodies() }.values += expression.argument to at
                }
                super.visitTypeOperator(expression)
            }
        }, null)
        return found
    }

    /** True when the function value [e], converted to a `fun interface` whose method has the `vararg` as its parameter [at], may write to that array or keep it. */
    private fun valueKeeps(e: IrExpression, at: Int): Boolean {
        val f = when (e) {
            is IrFunctionExpression -> e.function
            is IrFunctionReference -> e.symbol.owner.takeIf { !it.isInline && (it !is IrSimpleFunction || it.modality == Modality.FINAL && !it.isFakeOverride) } ?: return true
            else -> return true
        }
        val body = f.body ?: return true
        if (f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) return true
        return keeps(body, f.parameters.filter { it.kind == IrParameterKind.Regular }.getOrNull(at)?.symbol ?: return true)
    }

    private fun vararg(f: IrFunction): IrValueParameter? = f.parameters.firstOrNull { it.varargElementType != null }

    /**
     * True when [body] uses the array [array] in another way than the harmless ones of the class comment. [ownWrites]: `a[i] = v` outside lambdas is harmless too, for
     * a local of [body] ([private]).
     */
    private fun keeps(body: IrBody, array: IrValueSymbol, ownWrites: Boolean = false): Boolean {
        val tracked = HashSet<IrValueSymbol>().apply { add(array) }
        var keeps = false
        fun isTracked(e: IrElement?): Boolean = when (e) {
            is IrGetValue -> e.symbol in tracked
            is IrCall -> EmptyVarargs.isView(e) && isTracked(e.arguments[0])
            else -> false
        }
        body.acceptVoid(object : IrVisitorVoid() {
            /** Inside a lambda, a local function or a class: the code may run after the call. */
            var later = false

            override fun visitElement(element: IrElement) { if (!keeps) element.acceptChildren(this, null) }

            private fun nested(element: IrElement) {
                val before = later
                later = true
                visitElement(element)
                later = before
            }
            override fun visitFunction(declaration: IrFunction) = nested(declaration)
            override fun visitClass(declaration: IrClass) = nested(declaration)

            override fun visitVariable(declaration: IrVariable) {
                if (!later && !declaration.isVar && isTracked(declaration.initializer) && EmptyVarargs.nonNullSlice(declaration.type)) { tracked += declaration.symbol; return }
                super.visitVariable(declaration)
            }

            override fun visitWhileLoop(loop: IrWhileLoop) {
                if (!later && loop.origin in EmptyVarargs.RANGE_LOOPS && isTracked(loop.condition)) loop.body?.acceptVoid(this) else super.visitWhileLoop(loop)
            }

            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (later) return super.visitFunctionAccess(expression)
                val callee = expression.symbol.owner
                for ((i, a) in expression.arguments.withIndex()) {
                    if (a == null) continue
                    if (expression is IrCall && isTracked(a) && (onlyReads(expression, i) || ownWrites && i == 0 && written(expression, emptySet()) != null)) continue
                    if (a is IrVararg && (callee.body != null || HeaderDeclarations.inHeader(callee) || callee.parentClassOrNull?.let(::ofProgram) == true)) {
                        for (el in a.elements) if (!(el is IrSpreadElement && isTracked(el.expression))) el.acceptVoid(this)
                        continue
                    }
                    a.acceptVoid(this)
                }
            }

            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in tracked) keeps = true }
        })
        return keeps
    }

    /** True when [c] is one of [files]' classes: a member without a body there is an abstract one. */
    private fun ofProgram(c: IrClass): Boolean = c.fileOrNull.let { it != null && it in fileSet }
    private val fileSet: Set<IrFile> by lazy(LazyThreadSafetyMode.NONE) { files.toHashSet() }

    /** True when the call [c] only reads the array it has as its argument [i], and gives no value that is or holds the array. */
    private fun onlyReads(c: IrCall, i: Int): Boolean {
        val callee = c.symbol.owner
        val kind = Builtins.classify(callee, c.arguments.size)
        if (kind is CalleeKind.ArrayOp) return i == 0 && kind.op != "set"
        // a function that changes its receiver gives Unit (`sort`, `fill`, `reverse`)
        return c.type.classFqName?.asString() != "kotlin.Unit" && !EmptyVarargs.changesPlace(c) && EmptyVarargs.harmlessArgument(c, callee, i)
    }

    companion object {
        /** The header role of a function or constructor whose body writes to its `vararg` parameter or keeps it: `writes=xs`. */
        const val ROLE = "writes"
        /** P-521: the header role of a function or constructor whose body runs nothing that may write an array of its `vararg`'s type: `quiet=xs`. */
        const val QUIET_ROLE = "quiet"
        private val MUTATORS = setOf("set", "sort", "sortDescending", "sortWith", "sortBy", "sortByDescending", "reverse", "shuffle", "fill", "copyInto")
        private val FRESH = setOf("arrayOfNulls", "copyOf", "copyOfRange", "sortedArray", "reversedArray", "plus")
        private val INERT = setOf("kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte", "kotlin.Float", "kotlin.Double", "kotlin.Boolean", "kotlin.Char", "kotlin.String", "kotlin.Unit", "kotlin.Nothing")
        private val COLLECTIONS = setOf("kotlin.collections.List", "kotlin.collections.Collection", "kotlin.collections.Set", "kotlin.collections.Map", "kotlin.Pair", "kotlin.ranges.IntRange", "kotlin.text.StringBuilder", "kotlin.collections.IntIterator")
        /** Stdlib functions that run no code of the program whatever their arguments are. */
        private val SILENT = setOf("EQEQEQ", "ieee754equals", "throwUninitializedPropertyAccessException", "noWhenBranchMatchedException", "CHECK_NOT_NULL")
    }
}
