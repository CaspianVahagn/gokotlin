package gokotlin.backend

import gokotlin.backend.codegen.GoImplements
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.substitute

/**
 * P-349 (ADR-0055 phase 3, MK-22): a function, member or interface method whose **root declaration** declares the result `Pair<A, B>`, `Triple<A, B, C>` or a
 * nullable one has the Go results `(A, B)` / `(A, B, C)` instead of `*rt.Pair[A, B]`. The rule reads the root declaration only (the members that a member
 * overrides, followed up to the ones that override nothing): every implementation of an interface method has the same Go signature, in every compilation, also
 * when the root is in another package or a gokotlin library (ADR-0045).
 *
 * A nullable result has a null form. The **niche** is the first component whose Kotlin type is a non-null class or interface of the program (Go `nil` is never
 * its value): null is that component `nil` (`return nil, NoChildren`), a value has it non-nil. Without such a component the results get a trailing `ok bool`
 * (`return 0, "", false` is null). A component of the niche is a class (final: `*T`, open / abstract / sealed: the Go interface), an object or an interface
 * declared in Kotlin code (the program or a gokotlin library), not a value class, enum, `fun interface`, a class of the standard library or of a Go package.
 *
 * Roots that qualify: a top-level function or a member of a class, object or interface of the program (`DEFINED`), not `inline` (P-331 replaces those pairs),
 * not an accessor (a property of type `Pair` is a field), not an `operator` (the conventions call it in shapes of their own), not a local function or lambda
 * (Go func values of a Kotlin function type keep the pair), not a member of a `fun interface` (a Go func type), not a stub of a Go package, an intrinsic or
 * `external`, nothing of the standard library. A `@Throws` function (P-363) has them too: its unexported body returns `(A, B)`, the exported wrapper `(A, B, error)`. A generic `T` result is no `Pair` and does not qualify, also when `T` is instantiated with one.
 * P-375 (Q868): the one stub root that qualifies is a method of a Go interface with two or three values (and an optional `error`): the members that implement it are
 * its Kotlin twin (P-345, `ReadRune_() (rune, int)`), whose Go method passes the results on. The Go interface method itself stays Go's call ([GoStub.ofFunction]),
 * and a member that is the Go method with several results (P-113, [GoImplements.directMulti]) has that method's form.
 *
 * The expression form of a call stays the pair ("box canonical"): `rt.MakePair(f())` (the codegen), so that every use of a pair keeps working; the uses that
 * do not need it read the results directly (`a, b := f()`, `return f()`). Stateless: [gokotlin.backend.Phases] and the codegen share it across compilations.
 */
object PairResults {
    /**
     * The Go result form of a function: [arity] values (2 for `Pair`, 3 for `Triple`); [nullable]: the root's result is nullable, then [niche] is the 0-based
     * component whose `nil` is null, or -1 for the trailing `ok bool`. [root] is the declaration that decided (one of them, they agree).
     */
    class Shape(val arity: Int, val nullable: Boolean, val niche: Int, val root: IrSimpleFunction) {
        /** True for the trailing `ok bool` result. */
        val ok: Boolean get() = nullable && niche < 0

        /** The number of Go results: the values and the flag. */
        val results: Int get() = arity + if (ok) 1 else 0

        fun sameForm(o: Shape): Boolean = arity == o.arity && nullable == o.nullable && niche == o.niche
    }

    /**
     * P-366: the Go form of a pair value of the Kotlin type [type] that is not the result of a function, as [rootShape] would decide it for a root declaring [type]:
     * [arity] values; a nullable type has the niche [niche] (the first component that [isNiche]) or, at -1, the trailing `ok` flag. Destructuring an `if` / `when`
     * whose branches are calls and tuple literals assigns the branches' values to the components in this form (`var k string; var v int; var _t1 bool`).
     */
    class Form(val arity: Int, val nullable: Boolean, val niche: Int) {
        val ok: Boolean get() = nullable && niche < 0

        /**
         * True when a call of a function of the form [s] can give its values to a destructuring of this form: the same number of values and, when both can be
         * null, the same null test. A call whose root is not nullable never is null; one whose root is but this form is not (the covariant override of
         * `Pair<Node, State>?` called through its class) is not null either: its `ok` flag is dropped.
         */
        fun accepts(s: Shape): Boolean = s.arity == arity && (!s.nullable || !nullable || s.niche == niche)
    }

    /** The [Form] of a `Pair` / `Triple` type (nullable or not), or null for any other type and for a projection among its arguments. */
    fun formOf(type: IrType): Form? {
        if (type !is IrSimpleType || !TypeMapper.isTuple(type)) return null
        val components = type.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        if (components.size !in 2..3) return null
        val nullable = type.isMarkedNullable()
        return Form(components.size, nullable, if (nullable) components.indexOfFirst(::isNiche) else -1)
    }

    /** The Go result form of [f] (an override follows its roots), or null when [f] returns one value as before. Null too when the roots disagree ([conflict]). */
    fun of(f: IrFunction): Shape? {
        if (f !is IrSimpleFunction || !TypeMapper.isTuple(f.returnType)) return null
        // P-375: the Go interface method itself is Go's call (GoCalls), and a member that is the Go method with several results (P-113) has the Go method's own form
        if (GoStub.ofFunction(f) != null || isDirectMulti(f)) return null
        val shapes = roots(f).map { rootShape(it) }
        val first = shapes.firstOrNull() ?: return null // also a root that does not qualify
        if (shapes.any { it == null || !it.sameForm(first) }) return null
        return first
    }

    /** True when [f] overrides several members whose Go results differ (one of them a pair result, another not, or two forms): one Go method cannot have both. */
    fun conflict(f: IrSimpleFunction): Boolean {
        if (!TypeMapper.isTuple(f.returnType) || GoStub.ofFunction(f) != null || isDirectMulti(f)) return false
        val shapes = roots(f).map { rootShape(it) }
        if (shapes.isEmpty()) return false
        val first = shapes[0]
        return shapes.any { s -> if (first == null) s != null else s == null || !s.sameForm(first) }
    }

    /**
     * The Kotlin types of the Go results of [f] ([of] holds): the component types that its root declares, seen from [f]'s class (`Parser<T>.open(): Pair<T, State>`
     * overridden in `class P : Parser<Para>` is `(Para, State)`). The `ok` flag is not in the list. Null when a substitution is not known.
     */
    fun componentTypes(f: IrSimpleFunction): List<IrType>? {
        val shape = of(f) ?: return null
        val type = rootResultType(f, shape.root) ?: return null
        return (type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }
    }

    /** The result type of [root] as the class of [f] sees it (the type arguments of the supertype substituted); [f]'s own when it is the root. */
    fun rootResultType(f: IrSimpleFunction, root: IrSimpleFunction): IrType? {
        if (f === root) return f.returnType
        val rootClass = root.parent as? IrClass ?: return root.returnType
        if (rootClass.typeParameters.isEmpty()) return root.returnType
        val own = f.parent as? IrClass ?: return null
        val sup = supertypeOf(own.defaultType, rootClass) as? IrSimpleType ?: return null
        val map = HashMap<IrTypeParameterSymbol, IrType>()
        for ((i, p) in rootClass.typeParameters.withIndex()) map[p.symbol] = (sup.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return null
        return root.returnType.substitute(map)
    }

    /** The declarations that [f] overrides and that override nothing themselves (fake overrides followed), [f] itself when it overrides nothing; in a stable order, without duplicates. */
    fun roots(f: IrSimpleFunction): List<IrSimpleFunction> {
        val out = ArrayList<IrSimpleFunction>()
        fun walk(g: IrSimpleFunction) {
            if (g.overriddenSymbols.isEmpty()) { if (out.none { it === g }) out += g; return }
            for (o in g.overriddenSymbols) walk(o.owner)
        }
        walk(f)
        return out
    }

    /** The form that the root [r] declares, or null when it does not qualify (see the class comment). */
    private fun rootShape(r: IrSimpleFunction): Shape? {
        val type = r.returnType as? IrSimpleType ?: return null
        if (!TypeMapper.isTuple(type)) return null
        twinShape(r, type)?.let { return it }
        if (r.isInline || r.isExternal || r.isOperator || r.correspondingPropertySymbol != null || r.origin != IrDeclarationOrigin.DEFINED) return null
        if (Builtins.intrinsic(r) != null || GoStub.of(r) != null) return null
        when (val parent = r.parent) {
            is IrFile -> if (isStdlib(parent.packageFqName.asString())) return null
            is IrClass -> if (parent.isFun || GoStub.isStubClass(parent) || parent.kind == ClassKind.ANNOTATION_CLASS || isStdlib(parent)) return null
            else -> return null // a local function: a Go func value
        }
        val components = type.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        if (components.size !in 2..3) return null
        val nullable = type.isMarkedNullable()
        val niche = if (nullable) components.indexOfFirst(::isNiche) else -1
        return Shape(components.size, nullable, niche, r)
    }

    /**
     * P-375 (Q868): the form of a root [r] that is a method of a Go interface with two or three values (and an optional `error`, P-345): the Kotlin members that
     * implement it are its Kotlin twin (`ReadRune_() (rune, int)` next to the Go method `ReadRune() (rune, int, error)`), Kotlin's own method, whose form the stub
     * alone decides. Go's values are never null as a pair: the root's result is a non-null `Pair` / `Triple`. Null for any other root.
     */
    private fun twinShape(r: IrSimpleFunction, type: IrSimpleType): Shape? {
        val parent = r.parent as? IrClass ?: return null
        if (!GoStub.isStubClass(parent) || !GoStub.isInterface(parent)) return null
        val stub = GoStub.of(r)?.takeIf { it.recv == "interface" } ?: return null
        if (stub.results !in 2..3 || stub.asResult || type.isMarkedNullable() || type.arguments.size != stub.results) return null
        if (type.arguments.any { it !is IrTypeProjection }) return null
        return Shape(stub.results, false, -1, r)
    }

    /** P-113: [f] is the Go method with several results itself ([GoImplements.directMulti]): no twin, the Go method's results. */
    private fun isDirectMulti(f: IrSimpleFunction): Boolean = GoImplements.stubMethod(f)?.let { GoImplements.directMulti(f, it) } == true

    /** True when Go `nil` is never a value of the Kotlin type [t]: a non-null class, object or interface of the program (see the class comment). */
    fun isNiche(t: IrType): Boolean {
        if (t !is IrSimpleType || t.isMarkedNullable()) return false
        val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (GoStub.isStubClass(c) || isStdlib(c) || c.isValue || c.isInner) return false
        return when (c.kind) {
            ClassKind.CLASS -> true
            ClassKind.INTERFACE -> !c.isFun
            ClassKind.OBJECT -> !c.isCompanion
            else -> false
        }
    }

    private fun isStdlib(c: IrClass): Boolean = c.fileOrNull?.packageFqName?.asString()?.let(::isStdlib) ?: true

    private fun isStdlib(pkg: String): Boolean = pkg == "kotlin" || pkg.startsWith("kotlin.") || pkg == "kotlinx" || pkg.startsWith("kotlinx.") || pkg == "gokotlin" || pkg.startsWith("gokotlin.")

    /** The supertype of [t] that is an instance of [target], with the type arguments substituted along the way, or null. */
    private fun supertypeOf(t: IrType, target: IrClass): IrType? {
        val st = t as? IrSimpleType ?: return null
        val c = st.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        if (c === target) return t
        val map = HashMap<IrTypeParameterSymbol, IrType>()
        for ((i, p) in c.typeParameters.withIndex()) map[p.symbol] = (st.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return null
        for (s in c.superTypes) supertypeOf(s.substitute(map), target)?.let { return it }
        return null
    }

}
