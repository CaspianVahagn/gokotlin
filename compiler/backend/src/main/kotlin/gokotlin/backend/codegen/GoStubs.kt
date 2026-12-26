package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.isEffectivelyExternal
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * What the Go binding stubs (S5-04, `stdlib/src/gokotlin/GoName.kt`) say about a declaration: the `@gokotlin.GoName` of a function, method, property, constructor
 * or class, read from the IR. The call codegen ([GoCalls]) and the mapping of the stub classes to Go types ([gokotlin.backend.TypeMapper]) start here.
 */
class GoStub(
    /** The Go name (`ReadFile`); empty for the synthesised members (`recv = "copy"`). */
    val name: String,
    /** The import path of the Go package (`os`), empty for a member (it is the package of its class). */
    val pkg: String,
    /** `value`, `pointer`, `interface`, `zero`, `copy`, `call` for a member; `value` for the class of a named non-struct Go type; empty for the rest. */
    val recv: String,
    val error: Boolean,
    val asResult: Boolean,
    val results: Int,
    val via: String,
    /** One conversion per Go parameter, `""` when none is needed (see `GoName.params`). */
    val params: List<String>,
    val returns: List<String>,
    /** One token per Go type parameter (see `GoName.typeParams`), empty when all are plain. */
    val typeParams: List<String> = emptyList(),
    /** The package clause name of [pkg] when it is not what the import path suggests (`tea` for `charm.land/bubbletea/v2`, P-103); empty otherwise. */
    val pkgName: String = "",
    /** P-160 (ADR-0048): the value results (0-based) that the stub declares non-null although Go may return `nil` there: the call checks them (`rt.NonNil`). */
    val nonNull: List<Int> = emptyList(),
    /** P-472: the underlying type of the class of a defined Go number, string or bool (`int64` of `time.Duration`); empty for the rest. */
    val underlying: String = "",
    /** P-540: the value of a constant of a defined Go integer, string or bool type as Go writes it (`1` of `time.January`); empty for the rest, a variable too. */
    val value: String = "",
) {
    /** A defined Go type that a stub names (`@GoNamedType`): import path, name, package clause name (empty when the path suggests it). */
    class NamedType(val pkg: String, val name: String, val pkgName: String)

    companion object {
        private const val GO_NAME = "gokotlin.GoName"

        /**
         * The stub annotation of [d], or null when [d] is not a declaration of a Go binding stub. A `@GoName("ParseUser")` that user code writes (P-37, ADR-0030 #4) is not a stub:
         * stubs are `external` (a member of an external class counts), the code of the program is not.
         */
        fun of(d: IrDeclaration): GoStub? {
            val ann = annotation(d) ?: return null
            if (!d.isEffectivelyExternal()) return null
            return from(ann)
        }

        /** The `@gokotlin.GoName` annotation written on [d], stub or user code. */
        fun annotation(d: IrDeclaration): IrConstructorCall? = d.annotations.firstOrNull { it.type.classFqName?.asString() == GO_NAME }

        /** The value of the argument [name] of the `@GoName` call [ann]: null when it is left to its default. */
        fun argument(ann: IrConstructorCall, name: String): Any? {
            val callee = ann.symbol.owner
            return callee.parameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 }?.let { (ann.arguments.getOrNull(it) as? IrConst)?.value }
        }

        private fun from(ann: IrConstructorCall): GoStub {
            fun arg(name: String): Any? = argument(ann, name)
            fun str(name: String) = arg(name) as? String ?: ""
            fun list(name: String) = str(name).let { if (it.isEmpty()) emptyList() else it.split(',') }
            return GoStub(
                str("name"), str("pkg"), str("recv"), arg("error") == true, arg("asResult") == true, (arg("results") as? Int) ?: 0, str("via"), list("params"), list("returns"), list("typeParams"), str("pkgName"),
                list("nonNull").mapNotNull { it.trim().toIntOrNull() }, str("underlying"), str("value"),
            )
        }

        /** The stub of a function, or of the property that a default accessor belongs to. */
        fun ofFunction(f: IrFunction): GoStub? {
            (f as? IrSimpleFunction)?.let { GoSlices.marker(it) }?.let { return it } // P-443
            of(f)?.let { return it }
            val property = (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner ?: return null
            return of(property)
        }

        /** The import path of the stub class [c] or, for a member, of its class: the package of the Go declaration. */
        /** The package clause name of the Go package of [f] (see [packageOf]) when it differs from the import path's suggestion, else null: what `ImportRegistry.use` takes. */
        fun packageNameOf(f: IrFunction): String? = (ofFunction(f)?.takeIf { it.pkg.isNotEmpty() } ?: (f.parent as? IrClass)?.let { of(it) })?.pkgName?.takeIf { it.isNotEmpty() }

        fun packageOf(f: IrFunction): String? = ofFunction(f)?.pkg?.takeIf { it.isNotEmpty() } ?: (f.parent as? IrClass)?.let { of(it)?.pkg }?.takeIf { it.isNotEmpty() }

        /** True when [c] is a class of a Go binding stub (`external`, annotated with its Go package). */
        fun isStubClass(c: IrClass): Boolean = c.isExternal && of(c)?.pkg?.isNotEmpty() == true

        /** True for a stub struct class, which Kotlin holds as a pointer: it has the zero-value constructor. */
        fun isStruct(c: IrClass): Boolean = c.constructors.any { of(it)?.recv == "zero" }

        /** Why the stubs have no members for the Go type [qualified] (`<import path>.<Name>`), with the [advice] that binds its package; a type of an internal package cannot be bound (P-660). */
        fun whyUnbound(qualified: String, advice: String): String =
            if ("internal" in qualified.substringBeforeLast('.').split('/')) "its package is internal, and no bound package exports an alias of it"
            else if (!qualified.substringAfterLast('.').first().isUpperCase()) "it is not exported, and no bound package exports an alias of it"
            else "its package is not bound ($advice)"

        /** True for a stub interface. */
        fun isInterface(c: IrClass): Boolean = c.kind == ClassKind.INTERFACE

        /** True for the class of a named Go type that is not a struct: its Kotlin value is the Go value itself. */
        fun isValue(c: IrClass): Boolean = of(c)?.recv == "value"

        /**
         * P-322 review: true for the class of a defined Go func type (`type Hook func(*state) error`, a class since P-304 when its signature names an unexported
         * type): the stub gives it the call operator `invoke` with `@GoName(recv = "call")`. Its nil is the null of `Hook?` (the stub writes `Hook?` for a Go `Hook`,
         * P-154), so it is no box ([gokotlin.backend.TypeMapper.isGoValueClass]).
         */
        fun isFuncType(c: IrClass): Boolean =
            isValue(c) && c.declarations.any { it is IrSimpleFunction && it.name.asString() == "invoke" && of(it)?.recv == "call" }

        /**
         * P-444: true for the stub class of a defined Go map, slice or func type, whose values Go's `==` does not compare: a map or slice type is made by a `make` /
         * `empty` constructor, a func type has `invoke`. Every other defined type (number, string, bool, array, channel) and every struct is comparable.
         */
        fun isContainer(c: IrClass): Boolean = isFuncType(c) || isValue(c) && c.constructors.any { of(it)?.recv.let { r -> r == "make" || r == "empty" } }

        /**
         * P-316: how a `for` loop walks a value of the stub class [c] of a defined map or slice type (`jwt.MapClaims`, `sort.StringSlice`): [RangeKind.MAP] (`for ((k, v) in x)`,
         * Go's `for k, v := range x`) or [RangeKind.SLICE] (`for (e in x)`, `for _, e := range x`); null for any other class. The stub says it by its `iterator()`, which carries
         * `@GoName(recv = "range")` and returns the `Iterator` of `Map.Entry` for a map.
         */
        fun rangeKind(c: IrClass): RangeKind? {
            if (!isStubClass(c) || !isValue(c)) return null
            for (d in c.declarations) {
                val f = d as? IrSimpleFunction ?: continue
                if (f.name.asString() != "iterator" || of(f)?.recv != "range") continue
                val element = ((f.returnType as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type
                return if (element?.classFqName?.asString() == "kotlin.collections.Map.Entry") RangeKind.MAP else RangeKind.SLICE
            }
            return null
        }

        /**
         * P-316: the kind of the defined Go map / slice type whose index read `x[k]` the call [c] is (the stub's `get`, the `@GoIntrinsic` `x[k]` / `rt.Lookup(x, k)`), null for any
         * other call (`Header.get` is Go's method `Get`, which carries its `@GoName`).
         */
        fun indexRead(c: org.jetbrains.kotlin.ir.expressions.IrCall): RangeKind? {
            val f = c.symbol.owner
            if (f.name.asString() != "get" || c.arguments.size != 2 || ofFunction(f) != null) return null
            return rangeKind(f.parent as? IrClass ?: return null)
        }
    }

    /** P-316: see [rangeKind]. */
    enum class RangeKind { MAP, SLICE }
}

/**
 * A Kotlin member that implements a method of a Go interface (S5-08): Go calls the method by its Go name and signature (`Write(p []byte) (int, error)`), so the Go
 * method set of the class must have it, whatever the Kotlin member looks like.
 */
object GoImplements {
    /** The stub of the Go interface method that [f] overrides, directly or through a Kotlin interface; null when it overrides none. */
    fun stubMethod(f: IrSimpleFunction): GoStub? {
        for (o in f.overriddenSymbols) {
            val owner = o.owner
            val parent = owner.parent as? IrClass
            if (parent != null && GoStub.isStubClass(parent) && GoStub.isInterface(parent)) GoStub.of(owner)?.takeIf { it.recv == "interface" }?.let { return it }
            stubMethod(owner)?.let { return it }
        }
        return null
    }

    /**
     * True when the Kotlin member already has the Go signature: no `error` to return, no conversion, at most one result. Its Go name is the Go name then and
     * no wrapper is written (`Len() int` of `sort.Interface`).
     */
    /**
     * The interface method of a binding stub that [f] overrides (or [f] itself when it is one), with its Kotlin types: they carry `@GoNamedType` where the Go method
     * names a defined func / map / slice type (`tea.Cmd`, P-104); null when [f] overrides no Go interface method.
     */
    fun stubFunction(f: IrSimpleFunction): IrSimpleFunction? {
        val parent = f.parent as? IrClass
        if (parent != null && GoStub.isStubClass(parent) && GoStub.isInterface(parent) && GoStub.of(f)?.recv == "interface") return f
        for (o in f.overriddenSymbols) stubFunction(o.owner)?.let { return it }
        return null
    }

    /** True when the member [f] implements a Go interface method through a wrapper (its own Go name is the twin [twin], the Go method is the wrapper). */
    fun isWrapped(f: IrSimpleFunction): Boolean = stubMethod(f)?.let { !isDirect(f, it) && !directMulti(f, it) } == true

    /**
     * P-345 (MK-34): the Go name of [f] when it is the Kotlin twin of a Go interface method, else null. A member that implements a Go method through a wrapper ([isWrapped]) is
     * the method `Write_` (the Go name and `_`, exported: an implementer in another Go package has it too) next to the wrapper `Write`, and so is the fake override of the
     * Go method in a Kotlin interface (`interface BufWriter : io.Writer`): its Go interface declares `Write_`, which every implementer has, so a Kotlin call through it is
     * the plain interface call `w.Write_(p)`, not the bridge `rt.Must(w.Write(rt.Bytes(p)))` and the wrapper's `rt.TryImpl`. A Go value never is a value of a Kotlin
     * interface (it has no `Write_`). The fake override in a class has no twin of its own: it inherits the name of what it overrides.
     */
    fun twin(f: IrSimpleFunction): String? {
        val stub = stubMethod(f) ?: return null
        if (isDirect(f, stub)) return null
        if (f.isFakeOverride) return if ((f.parent as? IrClass)?.kind == ClassKind.INTERFACE) twinName(stub) else null
        return if (directMulti(f, stub)) null else twinName(stub)
    }

    /** The Go name of the Kotlin twin of the Go method [stub] (P-345): `Write_` of `Write`. */
    fun twinName(stub: GoStub): String = stub.name + "_"

    /** True when the fake override [f] of a Kotlin interface declares the twin [twin] in the Go interface: it overrides the Go method itself, not a twin of a Kotlin superinterface. */
    fun declaresTwin(f: IrSimpleFunction): Boolean = f.isFakeOverride && twin(f) != null && f.overriddenSymbols.all { o -> (o.owner.parent as? IrClass)?.let { GoStub.isStubClass(it) } == true }

    /** The Go type that the type annotation `@GoNamedType` of [t] names (`tea.Cmd` for the alias `Cmd`), or null. */
    fun namedType(t: org.jetbrains.kotlin.ir.types.IrType): GoStub.NamedType? {
        val ann = t.annotations.firstOrNull { it.type.classFqName?.asString() == "gokotlin.GoNamedType" } ?: return null
        fun str(name: String) = (GoStub.argument(ann, name) as? String).orEmpty()
        return GoStub.NamedType(str("pkg"), str("name"), str("pkgName")).takeIf { it.pkg.isNotEmpty() && it.name.isNotEmpty() }
    }

    /** The types of the values of the Go method [m] (one result, or the arguments of the `Pair` / `Triple` of several), as Kotlin's types. */
    fun resultTypes(m: IrSimpleFunction, stub: GoStub): List<org.jetbrains.kotlin.ir.types.IrType> = when (stub.results) {
        0 -> emptyList()
        1 -> listOf(m.returnType)
        else -> (m.returnType as? IrSimpleType)?.arguments?.mapNotNull { (it as? IrTypeProjection)?.type }.orEmpty()
    }

    /** True when a parameter or a value of the Go interface method [f] is a defined Go func / map / slice type: the Go method then has that type in its signature (P-104). */
    fun hasNamedType(f: IrSimpleFunction): Boolean {
        val m = stubFunction(f) ?: return false
        val stub = GoStub.of(m) ?: return false
        return m.parameters.any { it.kind == IrParameterKind.Regular && namedType(it.type) != null } || resultTypes(m, stub).any { namedType(it) != null }
    }

    /** [isDirect] of the stub, and no defined Go type in the signature of the interface method that [f] is or overrides: such a member has a wrapper that writes the type (P-104). */
    fun isDirect(f: IrSimpleFunction, stub: GoStub): Boolean = isDirect(stub) && !hasNamedType(f)

    /**
     * P-113 (Q452): a member of a final class that implements a Go method with two or three results and no `error` (`Update(msg) (Model, Cmd)`) and returns the `Pair` / `Triple` is the
     * Go method itself, with the results of Go: no `rt.Pair`, no wrapper (`return Pair(a, b)` is `return a, b`). Needs no conversion of the values, no `try` in the body (a `return` in
     * its closure could not return several values), no `@Throws`, no suspend, nothing that overrides a member of the user's code. Kotlin callers get the `Pair` back (`rt.MakePair`).
     */
    fun directMulti(f: IrSimpleFunction, stub: GoStub): Boolean {
        if (stub.results !in 2..3 || stub.error || stub.params.any { it.isNotEmpty() } || stub.returns.any { it.isNotEmpty() }) return false
        val c = f.parent as? IrClass ?: return false
        if ((c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT) || TypeMapper.isOpenClass(c) || c.typeParameters.isNotEmpty() || f.typeParameters.isNotEmpty() || f.isSuspend || f.isFakeOverride) return false
        if (f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver || it.varargElementType != null }) return false
        if (f.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" }) return false
        if (f.overriddenSymbols.any { o -> (o.owner.parent as? IrClass)?.let { !GoStub.isStubClass(it) } == true }) return false
        val body = f.body as? org.jetbrains.kotlin.ir.expressions.IrBlockBody ?: return false
        var tries = false
        body.acceptVoid(object : org.jetbrains.kotlin.ir.visitors.IrVisitorVoid() {
            override fun visitElement(element: org.jetbrains.kotlin.ir.IrElement) { if (!tries) element.acceptChildrenVoid(this) }
            override fun visitTry(aTry: org.jetbrains.kotlin.ir.expressions.IrTry) { tries = true }
        })
        return !tries
    }

    fun isDirect(stub: GoStub): Boolean = !stub.error && stub.results <= 1 && stub.params.all { it.isEmpty() } && stub.returns.all { it.isEmpty() }

    /** The Go interfaces (stub interfaces) among the direct supertypes of [c]. */
    fun interfaces(c: IrClass): List<IrClass> = c.superTypes.mapNotNull { t -> TypeMapper.goClass(t)?.takeIf { GoStub.isInterface(it) } }

    /**
     * The Go interfaces that [c] has to satisfy by itself (P-46): the direct ones and those reached through Kotlin interfaces, which have no methods of their own
     * struct. With [viaSuperclass] the ones of its superclasses count too: those are what the assertion `var _ io.Writer = (*Loud)(nil)` names.
     */
    fun reachable(c: IrClass, viaSuperclass: Boolean = false): List<IrClass> = reachableTypes(c, viaSuperclass).mapNotNull { TypeMapper.goClass(it) }.distinct()

    /** [reachable] as the supertypes that name them, with their type arguments (`Accessor<String>`, P-108), in order and without duplicates. */
    fun reachableTypes(c: IrClass, viaSuperclass: Boolean = false): List<org.jetbrains.kotlin.ir.types.IrType> {
        val out = ArrayList<org.jetbrains.kotlin.ir.types.IrType>()
        fun walk(k: IrClass) {
            for (t in k.superTypes) {
                val go = TypeMapper.goClass(t)
                if (go != null) { if (GoStub.isInterface(go) && out.none { it == t }) out += t; continue }
                val u = TypeMapper.userClass(t) ?: continue
                if (u.kind == ClassKind.INTERFACE || viaSuperclass) walk(u)
            }
        }
        walk(c)
        return out
    }
}
