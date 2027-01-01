package gokotlin.backend

import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.lower.capturedFrom
import gokotlin.backend.codegen.MapKeys
import gokotlin.backend.codegen.QualifiedName
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.lower.SequenceScopeLowering
import gokotlin.goast.ChanDir
import gokotlin.goast.GoType
import gokotlin.goast.ImportRegistry
import gokotlin.goast.Param
import gokotlin.goast.Signature
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.impl.IrExternalPackageFragmentImpl
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrExternalPackageFragmentSymbolImpl
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.util.IrErrorModuleFragment
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.SimpleTypeNullability
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.util.superTypes

/** Kotlin -> Go type mapping for the primitives of dialect rules D1-D9; everything else is unsupported for now. */
object TypeMapper {
    private val PRIMITIVES: Map<String, String> = linkedMapOf(
        "kotlin.Int" to "int",
        "kotlin.Long" to "int64",
        "kotlin.Short" to "int16",
        "kotlin.Byte" to "int8",
        "kotlin.Double" to "float64",
        "kotlin.Float" to "float32",
        "kotlin.Char" to "rune",
        // unsigned types (D4): declared for when the stdlib gets them, nothing produces them yet
        "kotlin.UInt" to "uint",
        "kotlin.ULong" to "uint64",
        "kotlin.UShort" to "uint16",
        "kotlin.UByte" to "uint8",
        "kotlin.Boolean" to "bool",
        "kotlin.String" to "string",
    )

    /** Go types that an untyped constant of the same Kotlin type defaults to (so `x := 0` keeps the Kotlin type). */
    val CONST_DEFAULTS: Set<String> = linkedSetOf("kotlin.Int", "kotlin.Double", "kotlin.Boolean", "kotlin.String", "kotlin.Char")

    fun fqName(type: IrType): String? = if (type is IrSimpleType && !type.isMarkedNullable()) type.classFqName?.asString()?.let { if (it == RANDOM_DEFAULT) RANDOM else it } else null

    private const val RANDOM = "kotlin.random.Random"

    /**
     * P-885: the type of the object `Random`, also in `listOf(Random)`. The object is an `rt.Random` as any other, so its type is that of `Random` for Go; a type test for it is the
     * comparison with the object ([gokotlin.backend.lower.RandomDefaultLowering]).
     */
    const val RANDOM_DEFAULT = "$RANDOM.Default"

    fun isUnit(type: IrType): Boolean = type is IrSimpleType && !type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.Unit"

    /** `Nothing` (not nullable): the function never returns, so it has no Go result either (Q257). */
    fun isNothing(type: IrType): Boolean = type is IrSimpleType && !type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.Nothing"

    /** True for `Nothing?`, the type of `null`: its one value is null (P-496). */
    fun isNull(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.Nothing"

    /** The result types that are no Go result at all: `Unit` (D9) and `Nothing`. */
    fun isNoResult(type: IrType): Boolean = isUnit(type) || isNothing(type)

    /** Null when [type] has no Go mapping yet; the caller reports "unsupported: type ...". */
    fun map(type: IrType): GoType? = goEmptyInterface(type) ?: fqName(type)?.let(::mapFq) ?: FuncTypes.map(type, ::map) ?: arrayType(type) ?: nullableArrayType(type) ?: collectionType(type) ?: nullableCollectionType(type) ?: nullablePointerType(type) ?: exceptionType(type) ?: goErrorValueType(type) ?: lazyType(type) ?: deferredType(type) ?: jobType(type) ?: pointerType(type) ?: chanType(type) ?: channelHelperType(type) ?: flowType(type) ?: iteratorType(type) ?: iterableType(type) ?: sequenceType(type) ?: sequenceScopeType(type) ?: closeableType(type) ?: comparatorType(type) ?: tupleType(type) ?: resultType(type) ?: entryType(type) ?: indexedValueType(type) ?: groupingType(type) ?: arrayDequeType(type) ?: linkedType(type) ?: rtEnumType(type) ?: classType(type) ?: goClassType(type) ?: boxedType(type) ?: anyType(type) ?: typeParameterType(type)

    /**
     * P-105 (Q447): a named empty interface of a stub (`type Event any`) is `Any?` in Kotlin and keeps its Go type where the type annotation `@GoNamedType` survives: a func type
     * `() -> Msg` is `func() uv.Event`, which `tea.Cmd` needs (Go does not convert `func() any` to it). Null for any other type.
     */
    fun isGoEmptyInterface(type: IrType): Boolean = goEmptyInterface(type) != null

    private fun goEmptyInterface(type: IrType): GoType? {
        if (type.classFqName?.asString() != "kotlin.Any") return null
        val ann = type.annotations.firstOrNull { it.type.classFqName?.asString() == "gokotlin.GoNamedType" } ?: return null
        val qualifier = goQualifier.get() ?: return null
        fun str(name: String) = (GoStub.argument(ann, name) as? String).orEmpty()
        val pkg = str("pkg")
        return if (pkg.isEmpty() || str("name").isEmpty()) null else GoType.Named(qualifier(pkg, str("pkgName").ifEmpty { null }), str("name"))
    }

    // ------------------------------------------------------------ `Unit` as the result of a `() -> T` (P-662, ADR-0003)

    /**
     * P-662: the result `struct{}` of a Go func type, `func() struct{}`, which a `() -> T` with `T = Unit` is, where a `() -> Unit` is a `func()`. Code generation alone puts it into the
     * instance of a declared type ([instantiate]), so that the two function types differ as their Go types do and a value of the one gets an adapter where the other is expected.
     * A type of its own, no `Unit`: whoever asks for `Unit` asks whether Go has no result.
     */
    val unitResult: IrType by lazy {
        val unit = IrFactoryImpl.buildClass { name = Name.identifier("Unit") }
        unit.parent = IrExternalPackageFragmentImpl(IrExternalPackageFragmentSymbolImpl(), FqName(UNIT_RESULT.substringBeforeLast('.')), IrErrorModuleFragment) // a type of no module
        unit.symbol.typeWith()
    }

    private const val UNIT_RESULT = "gokotlin.result.Unit"

    /** True when [type] is a function type whose Go result is the value `Unit` ([unitResult]). */
    fun givesUnitValue(type: IrType): Boolean =
        FuncTypes.isFunctionType(type) && ((type as IrSimpleType).arguments.lastOrNull() as? IrTypeProjection)?.type?.classFqName?.asString() == UNIT_RESULT

    /** True when [type] is or holds a function type of [givesUnitValue]. */
    fun hasUnitResult(type: IrType): Boolean =
        givesUnitValue(type) || (type as? IrSimpleType)?.arguments?.any { a -> (a as? IrTypeProjection)?.type?.let(::hasUnitResult) == true } == true

    /** The declared type [declared] with [subst] for its type parameters; a `() -> T` in it with `T = Unit` (or `Nothing`, which has no Go result either) is a `() -> [unitResult]`. Not [inside]: only [declared] itself, not a function in it ([gokotlin.backend.codegen.UnitMembers]). */
    fun instantiate(declared: IrType, subst: Map<IrTypeParameterSymbol, IrType>, inside: Boolean = true): IrType {
        if (subst.isEmpty()) return declared
        if (subst.values.none(::isNoResult) || !hasFunctionOfTypeParam(declared)) return declared.substitute(subst)
        fun walk(t: IrType): IrType {
            if (t !is IrSimpleType || t.arguments.isEmpty()) return t.substitute(subst)
            val result = if (FuncTypes.isFunctionType(t)) t.arguments.lastIndex else -1
            val args = t.arguments.mapIndexed { i, a ->
                val p = a as? IrTypeProjection ?: return@mapIndexed a
                val unit = i == result && !p.type.isMarkedNullable() && subst[(p.type as? IrSimpleType)?.classifier]?.let(::isNoResult) == true
                makeTypeProjection(if (unit) unitResult else if (inside) walk(p.type) else p.type.substitute(subst), p.variance)
            }
            return IrSimpleTypeImpl(t.classifier, t.nullability, args, t.annotations)
        }
        return walk(declared)
    }

    /** True when [type] is or holds a function type whose result is a type parameter or such a type itself: the only types that [instantiate] treats in its own way. */
    fun hasFunctionOfTypeParam(type: IrType): Boolean {
        val t = type as? IrSimpleType ?: return false
        if (FuncTypes.isFunctionType(t) && (t.arguments.lastOrNull() as? IrTypeProjection)?.type?.let(::isTypeParam) == true) return true
        return t.arguments.any { a -> (a as? IrTypeProjection)?.type?.let(::hasFunctionOfTypeParam) == true }
    }

    // ------------------------------------------------------------ generics (S3-13, ADR-0003)

    private val typeParamNames = ThreadLocal<((IrTypeParameter) -> String)?>()

    /** Per run: which type parameters of a declaration are used as `T?` inside another type (see [nullableUses]); a lookup table, never iterated. */
    private val nullableCache = ThreadLocal<HashMap<IrTypeParametersContainer, Map<Int, String>>?>()
    private val nullableFactsCache = ThreadLocal<HashMap<IrTypeParametersContainer, NullableFacts>?>()
    private val keyUseCache = ThreadLocal<HashMap<IrTypeParametersContainer, Set<Int>>?>()

    /** The type parameter that [type] is (`T`, `T?`, `T & Any`), or null. */
    fun typeParameter(type: IrType): IrTypeParameter? = ((type as? IrSimpleType)?.classifier as? IrTypeParameterSymbol)?.takeIf { it.isBound }?.owner

    /** A `lateinit var` that is a variable of the Go package, at top level or in a companion (P-701): the holder `rt.Lateinit[T]`. One of a class or a named object is a field. */
    fun isPackageLateinit(p: IrProperty): Boolean = p.isLateinit && (p.parent is IrFile || (p.parent as? IrClass)?.isCompanion == true)

    fun isTypeParam(type: IrType): Boolean = typeParameter(type) != null

    /**
     * True when [type] is a type parameter, `Boolean` (P-496: false < true in Kotlin, a Go bool has no `<`), `Double` or `Float` (P-664: NaN is the greatest and -0.0 less than 0.0, `slices.Sort` has NaN first), `Nothing` (P-860: a `struct{}`) or a class of the program, a value class included (not an enum, whose
     * Go type is an integer): no Go order that is Kotlin's, the order is `rt.Compare` (S3-23).
     */
    fun hasNoGoOrder(type: IrType): Boolean = isTypeParam(type) || fqName(type).let { it == "kotlin.Boolean" || it == "kotlin.Double" || it == "kotlin.Float" || it == "kotlin.Nothing" } || userClass(type)?.let { it.kind != ClassKind.ENUM_CLASS } == true

    /** A type parameter is the Go type parameter of the same name, nullable or not: `T?` of a nullable instantiation is the same Go type (ADR-0003). */
    private fun typeParameterType(type: IrType): GoType? = typeParameter(type)?.let { tp ->
        typeParamNames.get()?.let { names ->
            val self = GoType.Named(null, names(tp))
            if (isOpt(type)) GoType.Named("rt", "Opt", listOf(self)) else self // `T?` of a generic declaration is `rt.Opt[T]` (Q112, ADR-0021)
        }
    }

    /** True for `T?` where `T` is a type parameter: inside a generic declaration it is `rt.Opt[T]`, a value and a present flag (Q112, ADR-0021). */
    fun isOpt(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && typeParameter(type)?.let { !legacyNullable(it) } == true

    /**
     * True for a type parameter whose declaration also uses it as `T?` inside another type (`List<T?>`, [nullableUses]): there a `T?` stays the Go type `T`, which has a nil
     * only for a nullable type argument (the rule of ADR-0003). Mixing the two forms in one declaration would convert at every collection access, so the declaration chooses one.
     */
    fun legacyNullable(tp: IrTypeParameter): Boolean = (tp.parent as? IrTypeParametersContainer)?.let { owner -> owner.typeParameters.indexOf(tp) in nullableUses(owner) } == true

    /** P-582: true for a type parameter whose type argument may be a nullable type: each of its bounds is nullable (`T`, `T : Shape?`; not `T : Any`, not `T & Any`). */
    fun takesNullable(type: IrType): Boolean {
        fun takes(tp: IrTypeParameter, seen: MutableSet<IrTypeParameter>): Boolean =
            seen.add(tp) && tp.superTypes.all { b -> b.isMarkedNullable() || typeParameter(b)?.let { takes(it, seen) } == true }
        return (type as? IrSimpleType)?.nullability != SimpleTypeNullability.DEFINITELY_NOT_NULL && typeParameter(type)?.let { takes(it, HashSet()) } == true
    }

    /** The type parameter `T` of a `T?` (not its `T & Any`, which would lose a nullable type argument when substituted). */
    fun optBase(type: IrType): IrType = typeParameter(type)!!.symbol.typeWith()

    /**
     * True when the Go type of the non-null type [u] has a nil (a class, interface, `Any`, a nullable type, a collection, an array): its `u?` is the same Go type; otherwise `u?` is the box `*T`.
     * P-414 (Q589): an array (`ByteArray`, `Array<T>`) is a Go slice whose nil is `null` ([isNullableArray]), so a `T?` of an array argument reads `.Value()`, not the box `*[]int8`.
     * P-491: a function type is a Go func whose nil is `null`; a type parameter whose own `T?` is the Go type `T` ([legacyNullable]: every instantiation has a nil, ADR-0021)
     * holds its null itself too.
     */
    fun hasNil(u: IrType): Boolean = isNilable(u) || fqName(u) in NIL_POINTER_STDLIB || isCollection(u) || (!u.isMarkedNullable() && arrayType(u) != null) || FuncTypes.isFunctionType(u) || typeParameter(u)?.let(::legacyNullable) == true

    /**
     * The Go type argument for a Kotlin type argument [type] of a Go generic whose `typeParams` token is [token] (P-26): a class is its pointer `*Config` (what Kotlin holds, right where the Go
     * signature uses the parameter bare), the struct `Config` for `*` (the parameter is used only as `*T`), null for `!` (both uses).
     */
    fun goTypeArgument(type: IrType, token: String): GoType? {
        val go = typeArgument(type) ?: return null
        if (token == "*" && isInterface(type)) return null
        if (go is GoType.Pointer && classOf(type) != null) return when (token) { "*" -> go.elem; else -> go }
        return go
    }

    /** `Unit` as a type argument is `struct{}` (D9), `Nothing` too (P-135, Q279: a `Deferred<Nothing>` never produces its value); anything else as the plain mapping. */
    fun typeArgument(type: IrType): GoType? = if (isUnit(type) || isNothing(type)) GoType.Struct() else map(type)

    /**
     * The Go type of an element of a list: as [map], and `struct{}` for `Unit` (P-648), of which `xs.map { println(it) }` makes a list, and for `Nothing` (P-832: the
     * list of `xs.mapNotNull { null }`, always empty), as [typeArgument] has it. Not of a value of a map: `map[K]struct{}` is a set.
     */
    private fun element(type: IrType): GoType? = if (isUnit(type) || isNothing(type)) GoType.Struct() else map(type)

    /**
     * True for a use of a generic class of the user's code that has no Go instantiation: a star projection (`Box<*>`) or a use-site variance that the class
     * does not declare (`Box<out Shape>` of an invariant `Box<T>`). It is erased to `any` (ADR-0003): it can be passed around and cast back, not read.
     */
    fun isErased(type: IrType): Boolean {
        val c = userClass(type) ?: return false
        if (c.typeParameters.isEmpty() || type !is IrSimpleType) return false
        return type.arguments.withIndex().any { (i, a) ->
            a is IrStarProjection || (a is IrTypeProjection && a.variance != Variance.INVARIANT && a.variance != c.typeParameters.getOrNull(i)?.variance)
        }
    }

    /** The suffix of the erased interface of a generic class (`BoxAny`, Q113, ADR-0021). */
    const val ERASED_SUFFIX = "Any"

    /** True for a generic final, open, abstract or sealed class: its star projection (`Box<*>`) is the generated non-generic interface `BoxAny`; any other generic class stays erased to `any` (Q113). */
    fun isErasable(c: IrClass): Boolean = c.typeParameters.isNotEmpty() && c.kind == ClassKind.CLASS && (c.modality == Modality.FINAL || isOpenClass(c)) && !c.isInner && !c.isValue

    /** True for a star projection of a generic final class, every argument a `*` or `out X` (Kotlin infers `out Any?` for a mix of instantiations): the Go type is its erased interface (Q113). `Box<out X>` stays `any`. */
    fun hasErasedInterface(type: IrType): Boolean =
        isErased(type) && userClass(type)?.let(::isErasable) == true && (type as? IrSimpleType)?.arguments?.all { it is IrStarProjection || (it is IrTypeProjection && it.variance == Variance.OUT_VARIANCE) } == true

    /**
     * The indexes of the type parameters of [owner] that its declaration uses as `T?` inside another type. A nullable `T` is the Go type `T` then, which holds `nil` only when
     * it is instantiated by a nilable type (a class, an interface, `Any?`, `Int?`): a use with another type argument would have the wrong Go type.
     * P-510: the type arguments of a supertype count (`class Z<A> : P<A?>`), and a parameter that is handed on to such a declaration (`class Y<B> : Z<B>`, `Z(xs)` in a
     * `fun <B>`) is used in the same way.
     */
    fun nullableUses(owner: IrTypeParametersContainer): Set<Int> = nullableTexts(owner).keys

    /** [nullableUses] with the first such use of each, for the message: `` (`List<T?>`)``, `` (`P<A?>` in `Z`, which gets the `B`)`` for a parameter that is only handed on, empty when a header does not say. */
    private fun nullableTexts(owner: IrTypeParametersContainer): Map<Int, String> {
        if (owner.typeParameters.isEmpty()) return emptyMap()
        val cache = nullableCache.get()
        cache?.get(owner)?.let { return it }
        val found = LinkedHashMap<Int, String>()
        for (i in owner.typeParameters.indices) {
            // the declarations that the parameter is handed on to may do so in a circle (a recursive function): each parameter is looked at once
            val seen = LinkedHashSet<IrTypeParameter>().also { it += owner.typeParameters[i] }
            val open = ArrayDeque(seen)
            while (open.isNotEmpty()) {
                val tp = open.removeFirst()
                val o = tp.parent as? IrTypeParametersContainer ?: continue
                val k = o.typeParameters.indexOf(tp)
                val facts = nullableFacts(o)
                val direct = facts.direct[k]
                if (direct != null) {
                    val at = if (direct.isEmpty()) "" else "`$direct`"
                    val place = if (o === owner) "" else if (o is IrClass && AnonymousObjects.isAnonymous(o)) "in an anonymous object" else "in `${ownerName(o)}`, which gets the `${owner.typeParameters[i].name}`"
                    found[i] = listOf(at, place).filter { it.isNotEmpty() }.joinToString(" ").let { if (it.isEmpty()) "" else " ($it)" }
                    break
                }
                for (next in facts.handedOn[k].orEmpty()) if (seen.add(next)) open.addLast(next)
            }
        }
        cache?.put(owner, found)
        return found
    }

    /** The role of a library header (`@GoHeaderNames`) that lists the type parameters of a declaration in [nullableUses], by name: `nullable=A,B`. */
    const val NULLABLE_ROLE = "nullable"

    /** The generic classes and functions of [files] with a type parameter in [nullableUses], and the names of these, for the library header (P-510). A lookup table, never iterated. */
    fun nullableParameters(files: List<IrFile>): Map<IrDeclaration, List<String>> = parameterNames(files, ::nullableUses)

    private fun parameterNames(files: List<IrFile>, usesOf: (IrTypeParametersContainer) -> Set<Int>): Map<IrDeclaration, List<String>> {
        val out = java.util.IdentityHashMap<IrDeclaration, List<String>>()
        fun add(d: IrDeclaration) {
            val owner = d as? IrTypeParametersContainer ?: return
            usesOf(owner).takeIf { it.isNotEmpty() }?.let { uses -> out[d] = uses.sorted().map { owner.typeParameters[it].name.asString() } }
        }
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) { add(declaration); super.visitClass(declaration) }
            // a header has no local function: the bodies need no visit
            override fun visitFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrFunction) { add(declaration) }
        }, null)
        return out
    }

    /** What a declaration does with its type parameters, by their index: a use as `T?` inside another type, and the parameters of other declarations that get it as their argument. */
    private class NullableFacts(val direct: Map<Int, String>, val handedOn: Map<Int, Set<IrTypeParameter>>)

    private fun nullableFacts(owner: IrTypeParametersContainer): NullableFacts {
        val cache = nullableFactsCache.get()
        cache?.get(owner)?.let { return it }
        val direct = LinkedHashMap<Int, String>()
        val handedOn = LinkedHashMap<Int, LinkedHashSet<IrTypeParameter>>()
        fun handOn(arg: IrType?, to: IrTypeParameter?) {
            if (arg == null || to == null || arg.isMarkedNullable()) return
            val i = typeParameter(arg)?.let { owner.typeParameters.indexOf(it) }?.takeIf { it >= 0 } ?: return
            handedOn.getOrPut(i) { LinkedHashSet() } += to
        }
        // only a `T?` inside another type (`List<T?>`, `(T?) -> R`) counts: a plain `T?` is `rt.Opt[T]` and takes any argument (Q112)
        fun scan(t: IrType?, inside: IrType? = null) {
            if (t !is IrSimpleType) return
            val tp = typeParameter(t)
            if (inside != null && tp != null && t.isMarkedNullable()) owner.typeParameters.indexOf(tp).takeIf { it >= 0 && it !in direct }?.let { direct[it] = typeText(inside) }
            val c = userClass(t)
            for ((i, a) in t.arguments.withIndex()) if (a is IrTypeProjection) { scan(a.type, t); handOn(a.type, c?.typeParameters?.getOrNull(i)) }
        }
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) { declaration.superTypes.forEach { scan(it) }; super.visitClass(declaration) }
            override fun visitTypeParameter(declaration: IrTypeParameter) { declaration.superTypes.forEach { scan(it) }; super.visitTypeParameter(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { scan(declaration.type); super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: IrVariable) { scan(declaration.type); super.visitVariable(declaration) }
            override fun visitField(declaration: IrField) { scan(declaration.type); super.visitField(declaration) }
            override fun visitFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrFunction) { scan(declaration.returnType); super.visitFunction(declaration) }
            override fun visitExpression(expression: IrExpression) { scan(expression.type); super.visitExpression(expression) }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) { scan(expression.typeOperand); super.visitTypeOperator(expression) }
            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                val callee = (expression.symbol.takeIf { it.isBound }?.owner as? IrTypeParametersContainer)?.typeParameters.orEmpty()
                for ((i, a) in expression.typeArguments.withIndex()) handOn(a, callee.getOrNull(i))
                super.visitMemberAccess(expression)
            }
        }
        if (owner is IrClass) owner.superTypes.forEach { scan(it) }
        if (owner is IrFunction) { scan(owner.returnType); owner.parameters.forEach { scan(it.type) } }
        (owner as IrElement).acceptChildren(visitor, null)
        // a library's header has no bodies: it names the parameters that they use so
        if (HeaderDeclarations.inHeader(owner)) HeaderDeclarations.recordedName(owner, NULLABLE_ROLE)?.split(',')?.forEach { name ->
            owner.typeParameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 && it !in direct }?.let { direct[it] = "" }
        }
        // P-550: the type parameter of an anonymous object and the one that it stands for have one form of `T?`: a captured `x: T?` is the same Go value on both sides
        for ((i, tp) in owner.typeParameters.withIndex()) tp.capturedFrom?.let { handedOn.getOrPut(i) { LinkedHashSet() } += it }
        return NullableFacts(direct, handedOn).also { cache?.put(owner, it) }
    }

    /**
     * The indexes of the type parameters of [owner] that its declaration uses as a `Map` key or `Set` element (P-129, Q219): the Go type parameter then has the
     * constraint `comparable`, and an argument that is a data class or Pair key (stored as a key struct, so not the same Go type as a plain `T`) is reported at the call.
     * P-550: a parameter that is handed on to such a declaration of the program (`fun <T> seen() = Seen<T>()`, an anonymous object with a `mutableSetOf<T>()`) needs the constraint too.
     */
    fun keyUses(owner: IrTypeParametersContainer): Set<Int> {
        val direct = directKeyUses(owner)
        if (direct.size == owner.typeParameters.size) return direct
        val found = LinkedHashSet(direct)
        for (i in owner.typeParameters.indices) if (i !in direct) {
            val seen = LinkedHashSet<IrTypeParameter>().also { it += owner.typeParameters[i] }
            val open = ArrayDeque(seen)
            while (open.isNotEmpty()) {
                val tp = open.removeFirst()
                val o = tp.parent as? IrTypeParametersContainer ?: continue
                if (o !== owner && (o as? IrDeclaration)?.fileOrNull?.let { gokotlin.backend.lower.UserCode.isUser(it) } != true) continue
                val k = o.typeParameters.indexOf(tp)
                if (k in directKeyUses(o)) { found += i; break }
                for (next in nullableFacts(o).handedOn[k].orEmpty()) if (seen.add(next)) open.addLast(next)
            }
        }
        return found
    }

    /** True when what [owner] shows its users (parameters, results, members that are not private) has a `Set` or `Map` keyed by [tp]. */
    private fun keysInSignature(owner: IrTypeParametersContainer, tp: IrTypeParameter): Boolean {
        fun keyed(t: IrType): Boolean {
            if (t !is IrSimpleType) return false
            val fq = t.classFqName?.asString()
            if (fq != null && fq.startsWith(COLLECTIONS) && fq.removePrefix(COLLECTIONS).let { it in MAP_TYPES || it in SET_TYPES || it in LINKED } &&
                ((t.arguments.firstOrNull() as? IrTypeProjection)?.type as? IrSimpleType)?.classifier?.owner === tp) return true
            return t.arguments.any { it is IrTypeProjection && keyed(it.type) }
        }
        fun shows(f: IrSimpleFunction) = keyed(f.returnType) || f.parameters.any { keyed(it.type) }
        return when (owner) {
            is IrSimpleFunction -> shows(owner)
            is IrClass -> owner.declarations.any { d ->
                when (d) {
                    is IrSimpleFunction -> !DescriptorVisibilities.isPrivate(d.visibility) && shows(d)
                    is IrProperty -> !DescriptorVisibilities.isPrivate(d.visibility) && (d.getter?.returnType ?: d.backingField?.type)?.let(::keyed) == true
                    is IrConstructor -> d.parameters.any { keyed(it.type) }
                    else -> false
                }
            }
            else -> true
        }
    }

    /** [keyUses] of the declaration itself. */
    private fun directKeyUses(owner: IrTypeParametersContainer): Set<Int> {
        if (owner.typeParameters.isEmpty()) return emptySet()
        val cache = keyUseCache.get()
        cache?.get(owner)?.let { return it }
        val found = LinkedHashSet<Int>()
        fun scan(t: IrType?) {
            if (t !is IrSimpleType) return
            val fq = t.classFqName?.asString()
            if (fq != null && fq.startsWith(COLLECTIONS)) {
                val name = fq.removePrefix(COLLECTIONS)
                if (name in MAP_TYPES || name in SET_TYPES || name in LINKED) {
                    val key = (t.arguments.firstOrNull() as? IrTypeProjection)?.type
                    val tp = (key?.let { (it as? IrSimpleType)?.classifier } as? IrTypeParameterSymbol)?.takeIf { it.isBound }?.owner
                    if (tp != null && !key.isMarkedNullable()) owner.typeParameters.indexOf(tp).takeIf { it >= 0 }?.let { found += it }
                }
            }
            for (a in t.arguments) if (a is IrTypeProjection) scan(a.type)
        }
        // a library's header has no bodies: it names the parameters that they use as keys (P-755)
        if (HeaderDeclarations.inHeader(owner)) HeaderDeclarations.recordedName(owner, KEYS_ROLE)?.split(',')?.forEach { name ->
            owner.typeParameters.indexOfFirst { it.name.asString() == name }.takeIf { it >= 0 }?.let { found += it }
        }
        (owner as IrElement).acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitValueParameter(declaration: IrValueParameter) { scan(declaration.type); super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: IrVariable) { scan(declaration.type); super.visitVariable(declaration) }
            override fun visitField(declaration: IrField) { scan(declaration.type); super.visitField(declaration) }
            override fun visitFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrFunction) { scan(declaration.returnType); super.visitFunction(declaration) }
            override fun visitExpression(expression: IrExpression) { scan(expression.type); super.visitExpression(expression) }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) { scan(expression.typeOperand); super.visitTypeOperator(expression) }
            // `xs.contains(x)` / `xs.indexOf(x)` of a list of a type parameter need no comparable element: they are `rt.ListContains` / `rt.ListIndexOf`, the equality of `==` (P-176)
        }, null)
        if (owner is IrFunction) { scan(owner.returnType); owner.parameters.forEach { scan(it.type) } }
        cache?.put(owner, found)
        return found
    }

    /** The role of a library header (`@GoHeaderNames`) that lists the type parameters of a declaration in [keyUses], by name: `keys=A,B`. */
    const val KEYS_ROLE = "keys"

    /** The generic classes and functions of [files] with a type parameter in [keyUses], and the names of these, for the library header. A lookup table, never iterated. */
    fun keyParameters(files: List<IrFile>): Map<IrDeclaration, List<String>> = parameterNames(files, ::keyUses)

    /** True when a value of [type] can be `null` as a Go `nil` once its type parameters are instantiated: a class reference, an interface, `Any`, a box. */
    private fun nilableArgument(type: IrType): Boolean = isTypeParam(type) || isNilable(type) || isBoxed(type)

    /** The part of [argumentProblem] for a [tp] that is used as a key ([keyUses]): also what a supertype argument is checked for (`class Seen : Base<Any>()`). */
    fun keyArgumentProblem(tp: IrTypeParameter, arg: IrType): String? {
        val owner = tp.parent as? IrTypeParametersContainer ?: return null
        keyedByEquals(owner, tp, arg)?.let { return it }
        if (owner.typeParameters.indexOf(tp) !in keyUses(owner)) return null
        val type = typeText(arg)
        val differs = "${keyUse(owner, tp, type)}: a key of a type parameter cannot be compared the way `equals` compares values of type `$type`"
        val itself = "Write the declaration for `$type` itself, without `${tp.name}`"
        return when {
            // a nullable key is a Go pointer, which a Go map compares by address (P-506); the concrete `Set<Int?>` is no way out, it is reported as well
            arg.isMarkedNullable() -> "$differs. Leave the `null` out first (`xs.filterNotNull()`), or $KEEP_IN_LIST"
            // stored in an rt.HashMap / rt.HashSet, which a plain T, a Go map, is not (P-25, ADR-0043)
            // P-729: a declaration that keeps its `Set<T>` to itself has a Go map for a stdlib exception too, keyed by identity
            isHashKey(arg) && (!isException(arg) || keysInSignature(owner, tp)) -> "$differs. $itself, or $KEEP_IN_LIST"
            // a key struct in a Set / Map, a pointer as a plain T (P-129, ADR-0024)
            MapKeys.dataKey(arg) != null || MapKeys.tupleKey(arg) != null ->
                "$differs. $itself, or use a key that is an `Int`, `String`, `Char`, `Boolean`, an enum or a value class over one of them"
            else -> null
        }
    }

    /** The start of each message about a [tp] of [owner] that is a key: `` `T` of `count` is `List<Int>` here, and `count` uses a `T` as a map key or set element``. */
    private fun keyUse(owner: IrTypeParametersContainer, tp: IrTypeParameter, type: String): String =
        ownerName(owner).let { "`${tp.name}` of `$it` is `$type` here, and `$it` uses a `${tp.name}` as a map key or set element" }

    /** The name of a generic declaration in the source, that of the property for its accessor. */
    private fun ownerName(owner: IrTypeParametersContainer): String =
        ((owner as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.name ?: (owner as? IrConstructor)?.parentAsClass?.name ?: (owner as? IrDeclarationWithName)?.name)?.asString() ?: "the declaration"

    private const val KEEP_IN_LIST = "keep the values in a list and search it with `in` (`if (x !in seen) seen.add(x)`), which calls `equals`"

    /** [keyArgumentProblem] of the type arguments that [supertype] gives a generic class or interface of the program, or null. */
    fun supertypeKeyProblem(supertype: IrType): String? {
        val c = userClass(supertype) ?: return null
        val args = (supertype as IrSimpleType).arguments
        return c.typeParameters.indices.firstNotNullOfOrNull { i -> (args.getOrNull(i) as? IrTypeProjection)?.type?.let { keyArgumentProblem(c.typeParameters[i], it) } }
    }

    /**
     * Why the type argument [arg] cannot instantiate the type parameter [tp], or null. A declaration that uses [tp] as `T?` ([nullableUses]) needs a
     * nullable argument: `Box<Int>` has no Go type, `Box<Int?>` is `Box[*int]`.
     */
    fun argumentProblem(tp: IrTypeParameter, arg: IrType): String? {
        val owner = tp.parent as? IrTypeParametersContainer ?: return null
        keyArgumentProblem(tp, arg)?.let { return it }
        // P-480 (Q571): the `U?` of a generic declaration is an `rt.Opt[U]`, which has no members, so it is no Go type argument of a `T` with a bound
        if (isOpt(arg) && tp.superTypes.any { it.classFqName?.asString().let { fq -> fq != null && fq != "kotlin.Any" && fq != "kotlin.Number" } }) {
            val name = ownerName(owner)
            return "`${tp.name}` of `$name` is `${typeText(arg)}` here, and its bound is `${typeText(tp.superTypes.first())}`: a value of `${typeText(arg)}` that may be null does not have the members of the bound. " +
                "Test it for null first (`if (x != null) $name(x)`)"
        }
        val use = nullableTexts(owner)[owner.typeParameters.indexOf(tp)] ?: return null
        if (nilableArgument(arg)) return null
        val name = ownerName(owner)
        val type = typeText(arg)
        // a `T?` inside another type is a Go nil, which only the Go type of a nullable (or class) argument has (ADR-0021); `Unit?` has no Go type
        if (isUnit(arg)) return "`${tp.name}` of `$name` is `Unit` here, and `$name` uses a `${tp.name}?` inside another type$use: a `Unit?` there is not supported. " +
            "Write a nullable type with a value for `${tp.name}`, such as `Boolean?` (a lambda can end in `true`)"
        return "`${tp.name}` of `$name` is `$type` here, but it has to be a nullable type, because `$name` uses a `${tp.name}?` inside another type$use. Write `$type?` for `${tp.name}`"
    }

    /**
     * P-741 / P-755 / P-756: why [arg] cannot be a `T` that [owner] uses as a key, or null: the Go map would not compare it as Kotlin's `equals` does. That is a type whose Go
     * type is `any` (the values in it are compared by their Go type: a data class by address, a list not at all), a stdlib exception type when an exception class below it
     * has an `equals` / `hashCode` of its own, and a type of [uncomparedKey].
     */
    private fun keyedByEquals(owner: IrTypeParametersContainer, tp: IrTypeParameter, arg: IrType): String? {
        val open = isAny(arg) || isComparable(arg) || isNumber(arg)
        val other = if (open) null else uncomparedKey(arg)
        if (!open && other == null && (!isException(arg) || arg.isMarkedNullable())) return null
        if (owner.typeParameters.indexOf(tp) !in keyUses(owner)) return null
        val type = if (other == null && isComparable(arg)) "Comparable<*>" + (if (arg.isMarkedNullable()) "?" else "") else typeText(arg)
        val uses = keyUse(owner, tp, type)
        val list = KEEP_IN_LIST
        val any = if (arg.isMarkedNullable()) "Any?" else "Any"
        val differs = "a value of type `$type` cannot be compared as a key the way `equals` compares it"
        if (open) return "$uses: $differs. Write the declaration without `${tp.name}`, with `linkedSetOf<$any>()` or `linkedMapOf<$any, V>()`, or $list"
        if (other != null) return "$uses: " + when (other) {
            UncomparedKey.MUTABLE_LIST -> "$differs. Write the declaration for `$type` itself, without `${tp.name}`, with `toList()` as the key (`xs.map { it.toList() }.toSet()`), or $list"
            UncomparedKey.BY_VALUE -> "$differs. K${list.drop(1)}"
            UncomparedKey.ARRAY -> "an array is equal to itself only, which a key cannot tell. Put it into a class (`class Key(val value: $type)`) and use that for `${tp.name}`: " +
                "its instances are keys by identity. To compare the contents write the declaration for `$type` itself, without `${tp.name}`, with `toList()` as the key"
            UncomparedKey.BY_IDENTITY -> "a value of type `$type` is equal to itself only, which a key cannot tell. Put it into a class (`class Key(val value: $type)`) and use that for " +
                "`${tp.name}`: its instances are keys by identity; or $list"
        }
        val own = ownEqualsBelow(arg) ?: return null
        return "$uses: the exception class $own has its own `equals` / `hashCode` (a data class has them), which would not be called. " +
            "Write the declaration for `$type` itself, without `${tp.name}` (`List<$type>`, `Set<$type>`), or $list"
    }

    /** P-756: how Kotlin compares a type of [uncomparedKey], which decides the way out that the message names. */
    private enum class UncomparedKey { MUTABLE_LIST, BY_VALUE, ARRAY, BY_IDENTITY }

    /**
     * P-756: a type whose Go type is a pointer that Kotlin does not compare by identity (a `MutableList`, a linked or hashed collection, an `ArrayDeque`), or one that
     * Go cannot compare at all (a `Set`, a `Map`, an array, a function, the slice behind an `Iterable`, a `Map.Entry` of a list). Null for any other type, among them
     * the ones that [keyArgumentProblem] reports by itself (a nullable type, [isHashKey]).
     */
    private fun uncomparedKey(arg: IrType): UncomparedKey? {
        if (arg.isMarkedNullable() || isTypeParam(arg) || isHashKey(arg)) return null
        return when {
            isMutableList(arg) -> UncomparedKey.MUTABLE_LIST
            arrayType(arg) != null -> UncomparedKey.ARRAY
            isMap(arg) || isSet(arg) || isLinked(arg) || isLinkedView(arg) || isArrayDeque(arg) || isIterable(arg) -> UncomparedKey.BY_VALUE
            // Go compares the fields of the struct with ==, so each has to be a key of a Go map by itself
            isEntry(arg) || isIndexedValue(arg) -> UncomparedKey.BY_VALUE.takeIf { (arg as IrSimpleType).arguments.any { a -> (a as? IrTypeProjection)?.type?.let(::isLinkedKey) != true } }
            isSequence(arg) || isComparator(arg) || FuncTypes.isFunctionType(arg) || map(arg) is GoType.Func -> UncomparedKey.BY_IDENTITY
            // a value class whose value Go cannot compare (`value class Ids(val xs: Set<Int>)`)
            userClass(arg)?.let { it.isValue && !isValueKey(it) } == true -> UncomparedKey.BY_VALUE
            // a defined Go map, slice, func or float of a binding (P-540: the direct form is reported by [goKeyProblem])
            goClass(arg)?.let { GoStub.isContainer(it) || GoStub.isValue(it) && gokotlin.backend.codegen.GoScalar.of(arg) != null && !isGoScalarKey(arg) } == true -> UncomparedKey.BY_VALUE
            else -> null
        }
    }

    /** [t] as Kotlin writes it, with its type arguments: `Set<Sq>`, `List<Int?>?`, `(Int) -> String`; `in` / `out` of the arguments only with [variance], but always those of an array, whose class has none. */
    fun typeText(t: IrType, variance: Boolean = false, /** The name of [unitResult]. */ unit: String = "Unit"): String {
        val s = t as? IrSimpleType ?: return describe(t)
        val cls = s.classOrNull?.takeIf { it.isBound }?.owner ?: return describe(t)
        if (s == unitResult) return unit
        // a nested class as the program has to name it, `Outer.Inner`
        val name = if (isEntry(s)) "Map.Entry" else generateSequence(cls) { it.parent as? IrClass }.toList().asReversed().joinToString(".") { it.name.asString() }
        val written = variance || s.classFqName?.asString() == "kotlin.Array"
        val args = s.arguments.map { a -> (a as? IrTypeProjection)?.let { (if (!written || it.variance == Variance.INVARIANT) "" else "${it.variance.label} ") + typeText(it.type, variance, unit) } ?: "*" }
        if (FuncTypes.isFunctionType(s) && args.isNotEmpty()) {
            val f = (if (FuncTypes.isSuspendType(s)) "suspend " else "") + args.dropLast(1).joinToString(", ", "(", ")") + " -> " + args.last()
            return if (s.isMarkedNullable()) "($f)?" else f
        }
        return name + (if (args.isEmpty()) "" else args.joinToString(", ", "<", ">")) + if (s.isMarkedNullable()) "?" else ""
    }

    /** An exception class with an `equals` / `hashCode` of its own ([name] for a message) and the full names of the classes it is below. */
    class OwnEquals(val name: String, val above: Set<String>) {
        /** The string of a library header (`@file:GoHeaderEffects`): `ownEquals=Name:a.B,c.D`. */
        fun record(): String = OWN_EQUALS_RECORD + name + ":" + above.joinToString(",")
    }

    private const val OWN_EQUALS_RECORD = "ownEquals="

    /** The classes of [files] that are [OwnEquals], in the order of the sources, local and anonymous ones included (a header has no bodies: it records them). */
    fun ownEqualsClasses(files: List<IrFile>): List<OwnEquals> {
        val out = ArrayList<OwnEquals>()
        for (file in files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {
                ownEquals(declaration)?.let { out += it }
                super.visitClass(declaration)
            }
        }, null)
        return out
    }

    /** What the header [file] of a library records of its [OwnEquals] classes; empty for any other file. */
    fun recordedOwnEquals(file: IrFile): List<OwnEquals> = HeaderDeclarations.effects(file).filter { it.startsWith(OWN_EQUALS_RECORD) }.map { r ->
        val text = r.removePrefix(OWN_EQUALS_RECORD)
        OwnEquals(text.substringBefore(':'), text.substringAfter(':').split(',').toSet())
    }

    /** [c] as [OwnEquals] when it is an exception class that declares `equals` / `hashCode` (a data class does) or inherits one from a class below the stdlib's. */
    private fun ownEquals(c: IrClass): OwnEquals? {
        if (exceptionName(c) != null) return null
        val chain = generateSequence(c) { superclass(it) }.toList()
        val stdlib = chain.indexOfFirst { exceptionName(it) != null }
        if (stdlib < 0 || chain.take(stdlib).none { k -> k.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && (it.name.asString() == "equals" || it.name.asString() == "hashCode") } }) return null
        val name = if (AnonymousObjects.isAnonymous(c)) "of an anonymous object" else "`${c.name}`"
        return OwnEquals(name, chain.drop(stdlib).mapTo(LinkedHashSet()) { it.kotlinFqName.asString() })
    }

    /** The [OwnEquals] classes of the compile and its libraries: found when first asked for. */
    private val ownEqualsExceptions = ThreadLocal<Lazy<List<OwnEquals>>?>()

    private fun ownEqualsBelow(arg: IrType): String? {
        val above = exceptionClass(arg)?.kotlinFqName?.asString() ?: return null
        return ownEqualsExceptions.get()?.value?.firstOrNull { above in it.above }?.name
    }

    /** P-885: the members of a companion object are package-level in Go, so the object itself is a value only as one of its interfaces (P-21). `Random` has its Go type ([fqName]). */
    private fun companionProblem(type: IrType): String? {
        val c = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { it.isCompanion && fqName(type.makeNotNull()) != RANDOM } ?: return null
        val name = (c.parent as? IrClass)?.let { typeText(it.symbol.typeWith()) } ?: return null
        if (c.kotlinFqName.asString().let { it.startsWith("kotlin.") || it.startsWith("kotlinx.") }) return "the companion object of `$name` as a value; call its members by name"
        val shape = c.superTypes.firstOrNull { it.classOrNull?.owner?.kind == ClassKind.INTERFACE }?.let(::typeText)
        return "the companion object of `$name` as a value of its own type; " +
            if (shape != null) "give it the type of its interface: `val x: $shape = $name`, `listOf<$shape>($name)`" else "call its members by name, or make it an `object` beside the class, which is a value"
    }

    /** Why a use of a generic class, or a type with one as an argument, has no Go type, or null (the reason of [keyProblem] is tried by the caller first). */
    fun genericProblem(type: IrType): String? {
        for (a in (type as? IrSimpleType)?.arguments.orEmpty()) (a as? IrTypeProjection)?.type?.let { t -> genericProblem(t)?.let { return it } }
        if (isCollection(type) || isNullableCollection(type)) for (a in (type as IrSimpleType).arguments) (a as? IrTypeProjection)?.type?.let { t ->
            // P-648: `xs.associateWith { error("") }`; a list of them is a `[]struct{}` ([element]), a set has the problem of its key
            if (isNothing(t) && isMap(type.makeNotNull())) return "a map with `Nothing` values, which no code ever makes (use `forEach` for a lambda without a value, or give the type: `associateWith<Int, String> { }`)"
            if (isUnit(t) && isMap(type)) return "a map with `Unit` values (its Go type `map[K]struct{}` is the one of a set: use a `Set`)"
            if (isUnit(t) && isSet(type)) return "a set of `Unit`"
            if (isUnit(t.makeNotNull())) return "a collection of `Unit?` (`Unit?` has no Go type; use `forEach` for a lambda without a value)"
        }
        companionProblem(type)?.let { return it }
        val c = userClass(type) ?: return null
        if (c.typeParameters.isEmpty() || isErased(type)) return null
        val args = (type as IrSimpleType).arguments
        for (i in c.typeParameters.indices) (args.getOrNull(i) as? IrTypeProjection)?.type?.let { a -> argumentProblem(c.typeParameters[i], a)?.let { return it } }
        return null
    }

    /** `Any` / `Any?` is the Go empty interface `any` (S3-08): a value of any Go type, `nil` for `Any?` (null). */
    /**
     * `Any` is `any`. So is `Comparable<*>`: the supertype Kotlin infers for a mixed `mapOf("a" to "x", "n" to 1)` / `listOf("a", 1)` (an intersection
     * `Comparable<*> & Serializable`, of which the stdlib has the first); the elements are boxed values, tested and cast back like an `Any`'s (P-14).
     * So is `Nothing?` ([isNull], P-496), the element type of `listOf(null, null)`: an `any` that is always nil.
     */
    private fun anyType(type: IrType): GoType? = if (isAny(type) || isComparable(type) || isNumber(type) || isNull(type)) GoType.Named(null, "any") else null

    /**
     * P-352: true for `kotlin.Number`, nullable or not. A `Number` is Go's `any` ([anyType]) holding the value of one of [NUMBER_CLASSES] (`int8`, `int16`, `int`,
     * `int64`, `float32`, `float64`; never a `rune`, an unsigned integer or a value class, which are no `Number` in Kotlin; the program has no other subclass,
     * ClassCodegen rejects one). `is Number` is a type switch case listing them or `rt.IsNumber`, its members (`toInt()`, ...) the rt helpers of `Number.kt`.
     */
    fun isNumber(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Number"

    /** P-352: the subclasses of `kotlin.Number`, in the order of their declarations: the Go types that an `any` holding a `Number` can have. */
    val NUMBER_CLASSES: List<String> = listOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long", "kotlin.Float", "kotlin.Double")

    /** P-352: the Go types of [NUMBER_CLASSES]: the case of a type switch branch `is Number`. */
    fun numberGoTypes(): List<GoType> = NUMBER_CLASSES.map { GoType.Named(null, PRIMITIVES.getValue(it)) }

    /** True for `kotlin.Comparable<..>`, which is Go's `any` (see [anyType]). */
    private fun isComparable(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Comparable"

    /** True for `kotlin.Any`, nullable or not. */
    fun isAny(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Any"

    /**
     * P-203: true when Go's type of [type] is the empty interface, whatever Kotlin type it stands for: `Any` (also a named empty interface of a stub), `Comparable<*>`
     * ([anyType]), a use-site variant generic class erased to `any`. A box (`Double?`, a `*float64`) that goes there is its value or nil (`rt.AnyOrNil`, Q103), and a
     * nil pointer a nil interface (`rt.IfaceOrNil`), or a type test of the `any` would see the box / the typed nil.
     */
    fun isGoAny(type: IrType): Boolean = isAny(type) || map(type) == GoType.Named(null, "any")

    /** True for a non-null primitive of the table above (`Int`, `Long`, `String`, ...): the Go types a type test of an `Any` can name (S3-08). */
    fun isPrimitive(type: IrType): Boolean = fqName(type)?.let { PRIMITIVES.containsKey(it) } == true

    // ------------------------------------------------------------ nullable value types (S3-09)

    /**
     * The Go type of the value inside a nullable value type: `Int?` -> `int`, `String?` -> `string`, `Color?` -> `Color`; null for anything else
     * (including a nullable class or interface, whose Go type already has `nil`). A nullable value is a pointer to a box that is never written after
     * it was made, so copying the pointer is copying the value.
     *
     * P-322: the class of a named non-struct Go type ([isGoValueClass]: `jwt.MapClaims`, `fstest.MapFS`, `time.Duration`) is the Go value itself, so its nullable form
     * is the box as well, `MapClaims?` -> `*jwt.MapClaims`: the type of `x as? MapClaims`, and the Go type that a binding stub already writes `T?` for (a pointer
     * `*time.Duration` is `Duration?`, a map lookup `rt.Lookup` gives `*V`). A nil map or slice stays a value, not null. Not a defined func type: the stub writes
     * `Hook?` for the Go value `Hook` itself, whose nil is null (P-154, P-304), so a box would turn a by-value parameter into a pointer one.
     */
    fun boxedElem(type: IrType): GoType? {
        if (type !is IrSimpleType || !type.isMarkedNullable()) return null
        val inner = type.makeNotNull()
        val fq = fqName(inner)
        if (fq != null && fq != "kotlin.text.StringBuilder") PRIMITIVES[fq]?.let { return GoType.Named(null, it) }
        if (isGoValueClass(inner)) return goClassType(inner)
        // P-497: `Map.Entry?`, `IndexedValue?` (`m.maxByOrNull { it.value }`): the box of the Go struct
        entryType(inner)?.let { return it }
        indexedValueType(inner)?.let { return it }
        return if (isEnum(inner) || isValueClass(inner)) classType(inner) else null
    }

    /**
     * P-322: true for the stub class of a named non-struct Go type (`@GoName(recv = "value")`: a defined map, slice, array, chan or basic type), nullable or not,
     * whose `T?` is the box `*T`. A defined func type is not one ([GoStub.isFuncType]: `Hook?` is the Go `Hook`, nil is null).
     */
    fun isGoValueClass(type: IrType): Boolean = goClass(type)?.let { GoStub.isValue(it) && !GoStub.isFuncType(it) } == true

    /** P-360 (Q840): true for a nullable stub struct class (`PathError?`), the Go pointer `*fs.PathError` whose nil is `null` (fmt prints `<nil>`). */
    fun isNullableGoStruct(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && goClass(type)?.let { GoStub.isStruct(it) } == true

    /** P-360 (Q-P360-1): true for a nullable stub interface (`FS?`, `io.Reader?`) whose nil is `null` (fmt prints `<nil>`). */
    fun isNullableGoInterface(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && goClass(type)?.let { GoStub.isInterface(it) } == true

    /** True for a (non-null) value class of the user's code (S3-14): the Go named type of its property. */
    fun isValueClass(type: IrType): Boolean = userClass(type)?.isValue == true

    /** The backing field of the one property of the value class [c] (S3-14), or null. A value class with several properties ([isMultiFieldValueClass]) has [valueFields]. */
    fun valueField(c: IrClass): IrField? = c.declarations.filterIsInstance<IrProperty>().firstNotNullOfOrNull { it.backingField }

    /** P-347: the backing fields of the properties of the value class [c] in declaration order: the fields of its Go struct ([isMultiFieldValueClass]). */
    fun valueFields(c: IrClass): List<IrField> = c.declarations.mapNotNull { (it as? IrProperty)?.backingField }

    /**
     * P-347 (ADR-0055, MK-04): a value class with several properties (Kotlin's full value class, `FullValueClasses`) is a Go struct value, one field per
     * property named as in a final class (`type Segment struct { Start, Stop int }`), value receivers, `NewSegment(...) Segment`; `Segment?` is the box
     * `*Segment` (D12). The struct form of P-327 ([isStructValueClass]) generalised to N fields.
     */
    fun isMultiFieldValueClass(c: IrClass): Boolean = c.isValue && valueFields(c).size > 1

    /**
     * P-347: true when the value class [c] declares its own `equals` (Kotlin allows it in a full value class): `==` calls it and a key is hashed (ADR-0043), never
     * Go's `==`, which would compare the fields.
     */
    fun declaresEquals(c: IrClass): Boolean = c.isValue && c.declarations.any {
        it is IrSimpleFunction && !it.isFakeOverride && it.name.asString() == "equals" && it.origin != IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER &&
            it.origin != IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER
    }

    /**
     * P-347: true when Go's `==` on a field of type [t] is Kotlin's `equals` of the field (the key-struct rule of ADR-0024): a non-null integer, `Char`,
     * `Boolean`, `String`, an enum, a value class whose own `==` is Go's ([valueEqualsByMethod] false). Not a `Float` / `Double` (NaN, -0.0), a nullable type
     * (a box compares by address), a class (identity or its `equals`), an interface or `Any` (Go panics on an uncomparable dynamic type), a collection, a
     * Go type of a binding (a named Go map or slice cannot be compared).
     */
    internal fun goEqualsIsEquals(t: IrType): Boolean {
        if (t.isMarkedNullable()) return false
        if (isKeyPrimitive(t)) return true
        // the class itself, not [userClass]: the answer must not depend on the naming context (MapKeys asks it before the names exist), as [MapKeys.problem]
        val c = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (GoStub.isStubClass(c)) return false
        if (c.kind == ClassKind.ENUM_CLASS) return true
        return c.isValue && !valueEqualsByMethod(c)
    }

    /**
     * P-327 (MK-26): true for a value class of the program whose property has a Go type that Go does not allow under a type with methods ("invalid receiver
     * type": a pointer or an interface). Such a value class is a struct of one field, `type Html struct { w_ BufWriter }`, with the same value receivers; every
     * other value class is the named Go type of its property (`type UserId string`). The test is an allow-list of what may be the underlying type of a Go type
     * with methods (a Go scalar, a slice, a map, an array, a function, a channel, an enum, a value class, a named non-pointer Go type), so a type not listed is a
     * struct (correct, if one field more) rather than Go that does not compile: a class (`*Tag`), an interface or open class of the program, a Go interface or
     * struct pointer, `Any`, an exception, a `StringBuilder`, a nullable type that is a box (`Int?` is a `*int`).
     */
    fun isStructValueClass(c: IrClass): Boolean {
        if (!c.isValue) return false
        if (isMultiFieldValueClass(c)) return true
        val t = valueField(c)?.type ?: return false
        // no Go type: reported where the class is declared; the old form keeps that one diagnostic
        val g = map(t) ?: return false
        return when (g) {
            is GoType.Slice, is GoType.Map, is GoType.Array, is GoType.Func, is GoType.Chan -> false
            is GoType.Named -> !(
                isSliceType(g) ||
                (g.pkg == null && g.name != "any" && g.name in PRIMITIVES.values) ||
                    (!t.isMarkedNullable() && (userClass(t)?.let { it.kind == ClassKind.ENUM_CLASS || it.isValue } == true || goClass(t)?.let { GoStub.isValue(it) } == true || isRtEnum(t)))
                )
            else -> true
        }
    }

    /**
     * P-327: true for a value class whose Go values `==` does not compare as Kotlin's `equals` does (Kotlin compares the property with `equals`): a struct form
     * ([isStructValueClass], whose interface field `==` compares by identity and panics on a value Go cannot compare), and a named slice, map or function type,
     * which Go cannot compare at all. `a == b` of such values calls the generated `Equals`.
     */
    fun valueEqualsByMethod(c: IrClass): Boolean {
        if (!c.isValue) return false
        // P-347: its own equals; several properties: Go's `==` only when every field compares as Kotlin's equals (ADR-0024's key-struct rule)
        if (declaresEquals(c)) return true
        if (isMultiFieldValueClass(c)) return !valueFields(c).all { goEqualsIsEquals(it.type) }
        if (isStructValueClass(c)) return true
        val t = valueField(c)?.type ?: return false
        userClass(t)?.takeIf { it.isValue && !t.isMarkedNullable() }?.let { return valueEqualsByMethod(it) }
        // P-347: Kotlin's equals of a Double / Float property is `equals` (NaN equals NaN, 0.0 is not -0.0), Go's `==` is IEEE
        if (fqName(t).let { it == "kotlin.Double" || it == "kotlin.Float" }) return true
        return when (val g = map(t)) {
            is GoType.Slice, is GoType.Map, is GoType.Func -> true
            else -> g != null && isSliceType(g)
        }
    }

    // ------------------------------------------------------------ nullable struct values as rt.Opt (P-348, ADR-0055 phase 2)

    /**
     * P-348 (ADR-0055 phase 2): true for `X?` of a value class with several properties ([isMultiFieldValueClass]). As the whole type of a declaration that
     * [optParam], [optReturn], [optField] or [optVariable] accepts, it is `rt.Opt[X]` (the value and a present flag, no allocation for a value); everywhere
     * else, and as the Go type of an expression, it stays the box `*X` of D12 ([map]). The generated code converts where the two meet: a read of such a
     * declaration is the box `o.Ptr()` unless the use takes the Opt itself (a null test, a smart cast, `!!`, `==`, a template), a value stored into one is
     * `rt.Some(v)` / `rt.None[X]()` / `rt.OptBox(p)`.
     */
    fun isValueOpt(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && userClass(type)?.let { isMultiFieldValueClass(it) } == true

    /** P-348: `rt.Opt[X]` of the [isValueOpt] type [type]; null when `X` has no Go type. */
    fun optType(type: IrType): GoType? = classType(type.makeNotNull())?.let { GoType.Named("rt", "Opt", listOf(it)) }

    /**
     * P-348: true when the function [f] has `rt.Opt[X]` for its parameters and result of a type [isValueOpt]: a top-level function, a member or a constructor.
     * Not a lambda, an anonymous or local function (a Go func value of a Kotlin function type, which keeps the box), a member of a `fun interface` (a Go func
     * type that a lambda converts to) or the constructor of an enum class (its arguments fill the property tables).
     */
    private fun optFunction(f: IrFunction): Boolean {
        val parent = f.parent
        if (parent is IrClass) return !parent.isFun && !(f is org.jetbrains.kotlin.ir.declarations.IrConstructor && (parent.kind == ClassKind.ENUM_CLASS || parent.kind == ClassKind.ENUM_ENTRY))
        return parent is org.jetbrains.kotlin.ir.declarations.IrFile
    }

    /**
     * P-348: true when the parameter [p] is `rt.Opt[X]` ([isValueOpt]): a parameter or extension receiver of an [optFunction] that is not a `vararg`, the
     * parameter of a default setter of a property whose field is one ([optField]), and of an override only when every member it overrides has the Opt there
     * as well (a Go method has the signature of the method it implements: `override fun put(t: Segment?)` of `fun put(t: T)` keeps the box). A parameter of
     * a primary constructor that declares a property has the form of its field: `class Chain(val next: Chain?)` takes the box it keeps (no `next.Ptr()`).
     */
    fun optParam(p: IrValueParameter): Boolean {
        if (p.kind != org.jetbrains.kotlin.ir.declarations.IrParameterKind.Regular && p.kind != org.jetbrains.kotlin.ir.declarations.IrParameterKind.ExtensionReceiver) return false
        if (p.varargElementType != null || !isValueOpt(p.type)) return false
        val f = p.parent as? IrFunction ?: return false
        if (!optFunction(f)) return false
        if (f is org.jetbrains.kotlin.ir.declarations.IrConstructor && f.isPrimary) fieldOf(f, p)?.let { return optField(it) }
        if (f is IrSimpleFunction) {
            val property = f.correspondingPropertySymbol?.owner
            if (property != null && property.setter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) property.backingField?.let { if (!optField(it) && !overridesFromEnum(f)) return false }
            val i = f.parameters.indexOf(p)
            if (!f.overriddenSymbols.all { o -> o.owner.parameters.getOrNull(i)?.let(::optParam) == true }) return false
        }
        return true
    }

    /**
     * P-865: true for the default accessor [f] of an enum or of the body of an entry that overrides another one. The enum keeps the box ([optField]), the accessor has the Go
     * type of the one it overrides (`val p: Segment?` of an interface, an abstract `val p` of the enum) and converts ([gokotlin.backend.codegen.ClassHost.optOverrideOf]).
     */
    private fun overridesFromEnum(f: IrSimpleFunction): Boolean =
        f.overriddenSymbols.isNotEmpty() && (f.parent as? IrClass)?.kind.let { it == ClassKind.ENUM_CLASS || it == ClassKind.ENUM_ENTRY }

    /** P-348: the field that the primary constructor [c] initializes with its parameter [p] alone (a property declared in the constructor), or null. */
    private fun fieldOf(c: org.jetbrains.kotlin.ir.declarations.IrConstructor, p: IrValueParameter): IrField? {
        fun of(e: org.jetbrains.kotlin.ir.expressions.IrExpression?) = (e as? org.jetbrains.kotlin.ir.expressions.IrGetValue)?.symbol == p.symbol
        val cls = c.parent as? IrClass ?: return null
        for (d in cls.declarations) {
            val field = (d as? IrProperty)?.backingField ?: continue
            if (of(field.initializer?.expression)) return field
        }
        fun search(statements: List<org.jetbrains.kotlin.ir.IrStatement>): IrField? {
            for (st in statements) {
                if (st is org.jetbrains.kotlin.ir.expressions.IrSetField && of(st.value)) return st.symbol.owner
                if (st is org.jetbrains.kotlin.ir.expressions.IrContainerExpression) search(st.statements)?.let { return it }
            }
            return null
        }
        return (c.body as? org.jetbrains.kotlin.ir.expressions.IrBlockBody)?.let { search(it.statements) }
    }

    /** P-348: true when the result of [f] is `rt.Opt[X]` ([isValueOpt]), by the rule of [optParam]; a default getter has the form of its field ([optField]). */
    fun optReturn(f: IrFunction): Boolean {
        if (!isValueOpt(f.returnType) || !optFunction(f)) return false
        if (f is IrSimpleFunction) {
            val property = f.correspondingPropertySymbol?.owner
            if (property != null && property.getter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) property.backingField?.let { if (!optField(it) && !overridesFromEnum(f)) return false }
            if (!f.overriddenSymbols.all { optReturn(it.owner) }) return false
        }
        return true
    }

    /**
     * P-487 (Q1222): the `U` of the Go type `rt.Opt[U]` that the result of the member [f] has because a member of a generic supertype that it overrides declares it as a `T?`:
     * `Int` for `override fun next(): Int?` of a `Source<Int>` with `fun next(): T?`. A Go method has one signature, the one of the interface method it implements. Null for
     * any other function: one that overrides nothing, one whose own result is a `T?` of its own class (an `rt.Opt` by its type, [isOpt]), and one that cannot have that Go
     * type (a covariant result, supertypes that disagree), which ClassCodegen reports. `U` is the type argument as the class of [f] sees it, so `Source<Int?>` gives `Int?`
     * and the Go type `rt.Opt[*int]`. A member that is only inherited (a fake override) has the answer of the member it stands for.
     */
    fun optOverride(f: IrFunction): IrType? = (f as? IrSimpleFunction)?.let { samOpts.get()?.get(it) ?: optOverride(it, RESULT) }

    /** P-487: as [optOverride] of a function, for its parameter [p] (`override fun put(x: Int?)` of `fun put(x: T?)`, a setter). */
    fun optOverride(p: IrValueParameter): IrType? {
        samOpts.get()?.get(p)?.let { return it }
        if (!p.type.isMarkedNullable() || p.varargElementType != null) return null
        val f = p.parent as? IrSimpleFunction ?: return null
        return if (f.overriddenSymbols.isEmpty()) null else optOverride(f, f.parameters.indexOf(p))
    }

    private const val RESULT = -1

    /** P-491: the `U` of the `rt.Opt[U]` that a parameter or the result (key: the function) of a lambda has because it stands for the method of a `fun interface` ([samOpt]). A lookup only. */
    private val samOpts = ThreadLocal<java.util.IdentityHashMap<Any, IrType>?>()

    /** P-491: the lambda [d] (its result) or its parameter [d] has the Go type `rt.Opt[u]` of the `T?` in the method of the `fun interface` it is converted to: [optOverride] answers [u] from here on. */
    fun samOpt(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration, u: IrType) { samOpts.get()?.put(d, u) }

    private fun optOverride(f: IrSimpleFunction, at: Int): IrType? {
        fun typeOf(g: IrSimpleFunction): IrType? = if (at == RESULT) g.returnType else g.parameters.getOrNull(at)?.type
        if (f.overriddenSymbols.isEmpty()) return null
        val own = typeOf(f) ?: return null
        if (!own.isMarkedNullable() || isOpt(own)) return null
        val c = f.parent as? IrClass ?: return null
        var found: IrType? = null
        for (o in f.overriddenSymbols) {
            val g = o.owner
            val owner = (g.parent as? IrClass)?.takeIf { classNames.get()?.invoke(it) != null } ?: return null
            val t = typeOf(g) ?: return null
            val declared = if (isOpt(t)) optBase(t) else optOverride(g, at) ?: return null
            val u = if (owner.typeParameters.isEmpty()) declared else declared.substitute(supertypeArguments(c, owner) ?: return null)
            if (found == null) found = u else if (typeArgument(found) != typeArgument(u)) return null
        }
        return found?.takeIf { u -> optValueType(u).let { it != null && it == map(own) } }
    }

    /** P-487: the Go type of a `u?` outside of a generic declaration, which an `rt.Opt[u]` is read as: `Value()` where `u` has a nil ([hasNil]), else the box `Ptr()`. */
    fun optValueType(u: IrType): GoType? = if (hasNil(u)) map(u.makeNullable()) else typeArgument(u)?.let { GoType.Pointer(it) }

    /** The type arguments of the supertype [target] of the class [c] as [c] sees them (`T` is `Int` for `class Ints : Source<Int>`), or null. */
    fun supertypeArguments(c: IrClass, target: IrClass): Map<IrTypeParameterSymbol, IrType>? {
        fun find(k: IrClass, map: Map<IrTypeParameterSymbol, IrType>): Map<IrTypeParameterSymbol, IrType>? {
            if (k === target) return map
            for (s in k.superTypes) {
                val st = s as? IrSimpleType ?: continue
                val next = st.classOrNull?.takeIf { it.isBound }?.owner ?: continue
                val args = HashMap<IrTypeParameterSymbol, IrType>()
                for ((i, p) in next.typeParameters.withIndex()) (st.arguments.getOrNull(i) as? IrTypeProjection)?.type?.let { args[p.symbol] = if (map.isEmpty()) it else it.substitute(map) }
                find(next, args)?.let { return it }
            }
            return null
        }
        return find(c, emptyMap())
    }

    /** P-487: the Go type `rt.Opt[u]`; null when [u] has no Go type. */
    fun optOf(u: IrType): GoType? = typeArgument(u)?.let { GoType.Named("rt", "Opt", listOf(it)) }

    /**
     * P-348: true when the field [f] is `rt.Opt[X]` ([isValueOpt]): a field of a class, object or value class with several properties, or a package variable.
     * Not a property of an enum (its tables), of a value class with one property (the named Go type of P-327, unchanged), and not a property of a value class
     * whose `X` holds that class by value (`val next: Chain?` in `value class Chain`, also through other value classes): a Go struct cannot contain itself, so
     * that field keeps the box.
     */
    fun optField(f: IrField): Boolean {
        if (!isValueOpt(f.type)) return false
        val owner = f.parent as? IrClass ?: return true
        if (owner.kind == ClassKind.ENUM_CLASS || owner.kind == ClassKind.ENUM_ENTRY) return false
        if (!owner.isValue) return true
        if (!isMultiFieldValueClass(owner)) return false
        val held = (f.type as? IrSimpleType)?.classOrNull?.owner ?: return false
        return !holdsByValue(held, owner, HashSet())
    }

    /** True when the value class [from] is [target] or holds it by value: a field whose type (nullable or not) is a value class that does (cycles end at [seen]). */
    private fun holdsByValue(from: IrClass, target: IrClass, seen: MutableSet<IrClass>): Boolean {
        if (from === target) return true
        if (!from.isValue || !seen.add(from)) return false
        return valueFields(from).any { f -> (f.type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.let { holdsByValue(it, target, seen) } == true }
    }

    /** P-348: true when the local [v] is `rt.Opt[X]` ([isValueOpt]); a loop variable that a Go `range` binds keeps the box of the elements. */
    fun optVariable(v: IrVariable): Boolean =
        isValueOpt(v.type) && !v.isLateinit && v.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && v.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR

    private fun boxedType(type: IrType): GoType? = boxedElem(type)?.let { GoType.Pointer(it) }

    /** True for a nullable type that is a pointer to a box: `Int?`, `String?`, `Color?` (S3-09). */
    fun isBoxed(type: IrType): Boolean = boxedElem(type) != null

    /** The non-null Kotlin type behind a boxed nullable type: `Int?` -> `Int`. */
    fun unboxedFq(type: IrType): String? = (type as? IrSimpleType)?.takeIf { it.isMarkedNullable() }?.makeNotNull()?.let { fqName(it) }

    // ------------------------------------------------------------ user classes (S3-01)

    /** The Go name of a user class, set by [withClassNames] while a module is generated; null for any class that is not one. */
    private val classNames = ThreadLocal<((IrClass) -> String?)?>()

    /**
     * Runs [body] with [names] telling the Go type name of every user class. The mapping of a class type needs the final Go name (`GoNaming`),
     * which no `IrType` carries; this keeps the many `TypeMapper.map` callers free of a naming parameter.
     */
    fun <T> withClassNames(names: (IrClass) -> String?, typeParams: (IrTypeParameter) -> String = { it.name.asString() }, keys: (IrClass) -> String? = { null },
            ownEquals: Lazy<List<OwnEquals>>? = null, body: () -> T): T {
        val saved = classNames.get()
        val savedParams = typeParamNames.get()
        val savedCache = nullableCache.get()
        val savedFacts = nullableFactsCache.get()
        val savedKeyUses = keyUseCache.get()
        val savedKeys = keyNames.get()
        val savedSams = samOpts.get()
        val savedOwnEquals = ownEqualsExceptions.get()
        ownEqualsExceptions.set(ownEquals)
        samOpts.set(java.util.IdentityHashMap())
        classNames.set(names)
        typeParamNames.set(typeParams)
        keyNames.set(keys)
        nullableCache.set(HashMap())
        nullableFactsCache.set(HashMap())
        keyUseCache.set(HashMap())
        try { return body() } finally { classNames.set(saved); typeParamNames.set(savedParams); nullableCache.set(savedCache); nullableFactsCache.set(savedFacts); keyUseCache.set(savedKeyUses); keyNames.set(savedKeys); samOpts.set(savedSams); ownEqualsExceptions.set(savedOwnEquals) }
    }

    /**
     * P-771: runs [body], which only asks whether two Go types are the same, before the Go names exist: every class of the program, type parameter and Go package has a
     * name of its own that stands for it.
     */
    fun <T> withIdentityNames(body: () -> T): T {
        val numbers = HashMap<Any, Int>() // lookups only; IR elements compare by identity
        fun name(prefix: String, of: Any): String = prefix + numbers.getOrPut(of) { numbers.size }
        fun inProgram(c: IrClass): Boolean = !GoStub.isStubClass(c) && c.kotlinFqName.asString().let { !it.startsWith("kotlin.") && !it.startsWith("gokotlin.") && !it.startsWith("go.") }
        return withClassNames({ c -> if (inProgram(c)) name("C", c) else null }, { name("T", it) }, { name("K", it) }) { withGoQualifier({ path, _ -> name("p", path) }, body) }
    }

    /** The Go name of the key struct of a data class that is a map or set key (P-18, ADR-0024), set by [withClassNames]. */
    private val keyNames = ThreadLocal<((IrClass) -> String?)?>()

    /** The user class a type is an instance of (nullable or not), or null. */
    fun userClass(type: IrType): IrClass? {
        val c = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        return c.takeIf { classNames.get()?.invoke(it) != null }
    }

    /**
     * A final class is `*T` and a nullable one the same pointer with `nil` as null (D11); an interface is the Go interface value of the
     * same name, nullable or not (`nil` is null, S3-05). Other kinds of class (enum, open ...) have their own ticket and no mapping before it.
     */
    private fun classType(type: IrType): GoType? {
        val c = userClass(type) ?: return null
        val name = classNames.get()!!.invoke(c)!!
        // a generic class is the Go generic type of the same name instantiated by the mapped arguments; `Box<*>` is erased (ADR-0003)
        // the erased interface lives in the class's Go package: of another package it is `lib.BoxAny`, the qualifier [name] carries (P-391, Q913)
        if (isErased(type)) return if (hasErasedInterface(type)) QualifiedName.type(name + ERASED_SUFFIX) else GoType.Named(null, "any")
        val targs = if (c.typeParameters.isEmpty()) emptyList() else (type as IrSimpleType).arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        if (c.typeParameters.isNotEmpty() && genericProblem(type) != null) return null
        return when {
            // a value class is the named Go type of its one property (S3-14): the value itself, a nullable one a box like `Int?`
            c.kind == ClassKind.CLASS && c.isValue -> if (type.isMarkedNullable()) GoType.Pointer(QualifiedName.type(name, targs)) else QualifiedName.type(name, targs)
            c.kind == ClassKind.CLASS && c.modality == Modality.FINAL && !c.isInner -> GoType.Pointer(QualifiedName.type(name, targs))
            c.kind == ClassKind.INTERFACE -> QualifiedName.type(name, targs)
            // an open or abstract class is the Go interface of its virtual methods, nil is null (S3-06, ADR-0002)
            isOpenClass(c) && !c.isValue && !c.isInner -> QualifiedName.type(name, targs)
            // an enum is its ordinal; a nullable enum would be `*Color` (S3-09) and has no mapping yet
            c.kind == ClassKind.ENUM_CLASS && !type.isMarkedNullable() -> QualifiedName.type(name)
            // an object is the pointer to its struct, the value of its variable (S3-03); a type test of it is the case `*Nil` (S3-07); `Dot?` is that pointer with nil as null, as for
            // every class (P-447, MQ-006)
            c.kind == ClassKind.OBJECT && !c.isCompanion -> GoType.Pointer(QualifiedName.type(name))
            else -> null
        }
    }

    // ------------------------------------------------------------ the classes of the Go binding stubs (S5-07, ADR-0009)

    /** `context.Context`, the first parameter of every suspend function and function value (ADR-0029, P-27). */
    fun contextType(): GoType = goPackageType("context", "Context")

    /**
     * The name of the Go package [path] in the file that is generated, for a type of it. Asking registers the import (P-713: a field or a result may be the only mention of the package); one
     * that nothing written uses is dropped.
     */
    private fun goPackage(path: String): String = goQualifier.get()?.invoke(path, null) ?: ImportRegistry.defaultName(path)

    private fun goPackageType(path: String, name: String): GoType = GoType.Named(goPackage(path), name)

    /** The local qualifier of a Go package (its import is added to the file being generated), set by the generator of a file; null outside of one. */
    private val goQualifier = ThreadLocal<((String, String?) -> String)?>()

    /** Runs [body] with [qualifier] naming the Go packages of the stub classes that are mapped meanwhile. */
    fun <T> withGoQualifier(qualifier: (String, String?) -> String, body: () -> T): T {
        val saved = goQualifier.get()
        goQualifier.set(qualifier)
        try { return body() } finally { goQualifier.set(saved) }
    }

    /** The stub class of a Go type that [type] is an instance of (nullable or not), or null. */
    fun goClass(type: IrType): IrClass? = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { GoStub.isStubClass(it) }

    /**
     * A stub class is the Go type it stands for: an interface the Go interface, a struct (or a type that no stub declares) a pointer `*T` as every class of ours
     * (`nil` is null), a named non-struct type (`time.Duration`, `http.Header`) its own value; the last has no nullable form.
     */
    private fun goClassType(type: IrType): GoType? {
        val c = goClass(type) ?: return null
        val stub = GoStub.of(c) ?: return null
        val qualifier = goQualifier.get() ?: return null
        // P-26 (Q159): a class argument is the struct where the Go type uses the parameter only as `*T` (`atomic.Pointer[Config]`), the pointer where it uses it bare; a mixed use has no form
        val targs = if (c.typeParameters.isEmpty()) emptyList() else (type as IrSimpleType).arguments.mapIndexed { i, a -> goTypeArgument((a as? IrTypeProjection)?.type ?: return null, stub.typeParams.getOrNull(i).orEmpty()) ?: return null }
        val named = GoType.Named(qualifier(stub.pkg, stub.pkgName.ifEmpty { null }), stub.name, targs)
        return when {
            GoStub.isInterface(c) -> named
            GoStub.isValue(c) -> if (type.isMarkedNullable()) null else named
            else -> GoType.Pointer(named)
        }
    }

    // ------------------------------------------------------------ the exception classes of the stdlib (S4-01, ADR-0006)

    /** The stdlib exception classes (`stdlib/src/kotlin/Throwable.kt`, `Exceptions.kt`), each the Go interface of the same name in `rt`; keep in step with `rt/throwable.go`. */
    val EXCEPTIONS: Set<String> = linkedSetOf(
        "Throwable", "Exception", "Error", "RuntimeException", "IllegalArgumentException", "NumberFormatException", "IllegalStateException", "NullPointerException",
        "IndexOutOfBoundsException", "ArithmeticException", "ClassCastException", "UnsupportedOperationException", "NoSuchElementException", "ConcurrentModificationException",
        "NotImplementedError", "AssertionError", "UninitializedPropertyAccessException", "NoWhenBranchMatchedException", "GoError", "LinkageError", "ExceptionInInitializerError", "NoClassDefFoundError",
    )

    private val COROUTINE_CONTEXTS: Set<String> = linkedSetOf("kotlinx.coroutines.CoroutineContext", "kotlinx.coroutines.CoroutineDispatcher", "kotlinx.coroutines.NonCancellable")

    /** The exception classes of `kotlinx.coroutines` (stdlib/src/kotlinx/coroutines/Coroutines.kt, ADR-0029), each the Go interface of the same name in `rt`. */
    private val COROUTINE_EXCEPTIONS: Set<String> = linkedSetOf(
        "kotlinx.coroutines.CancellationException", "kotlinx.coroutines.TimeoutCancellationException",
        "kotlinx.coroutines.channels.ClosedReceiveChannelException", "kotlinx.coroutines.channels.ClosedSendChannelException",
    )

    /** The name of the `rt` type of a stdlib exception class, or null for any other class. */
    fun exceptionName(c: IrClass): String? {
        val fq = c.kotlinFqName.asString()
        if (fq in COROUTINE_EXCEPTIONS) return fq.substringAfterLast('.')
        return fq.removePrefix("kotlin.").takeIf { fq.startsWith("kotlin.") && "." !in it && it in EXCEPTIONS }
    }

    /** The stdlib exception class a type is an instance of (nullable or not), or null. */
    fun exceptionClass(type: IrType): IrClass? = ((type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner)?.takeIf { exceptionName(it) != null }

    /** An exception is the Go interface `rt.X`: `nil` is null, nullable or not. */
    private fun exceptionType(type: IrType): GoType? = exceptionClass(type)?.let { GoType.Named("rt", exceptionName(it)!!) }

    /** P-868: `GoErrorValue` (nullable or not), what a Go parameter of the type `error` takes: a `GoError` or a value of a Go type that implements `error`. */
    fun isGoErrorValue(type: IrType): Boolean = type.classFqName?.asString() == "kotlin.GoErrorValue"

    /** P-868: Go's `error`. A `GoError` in it is the exception itself, not the Go error that it wraps; a Go function gets that one ([gokotlin.backend.codegen.GoCalls]). */
    private fun goErrorValueType(type: IrType): GoType? = if (isGoErrorValue(type)) GoType.Named(null, "error") else null

    /** `Ptr<T>` (S5-05, stdlib/src/gokotlin/Interop.kt) is the Go pointer `*T`: `ptr(x)` and `deref(p)` are `&x` and `*p`. */
    private fun pointerType(type: IrType): GoType? {
        if (fqName(type) != "kotlin.Ptr" || type !is IrSimpleType) return null
        val arg = (type.arguments.firstOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(typeArgument(arg) ?: return null)
    }

    private val CHANS = linkedMapOf(
        "kotlin.Chan" to ChanDir.BOTH, "kotlin.RecvChan" to ChanDir.RECV, "kotlin.RecvValChan" to ChanDir.RECV, "kotlin.SendChan" to ChanDir.SEND,
        // P-30: the channels of kotlinx.coroutines.channels are the same Go channel types (stdlib/src/kotlinx/coroutines/channels/Channels.kt)
        "kotlinx.coroutines.channels.Channel" to ChanDir.BOTH, "kotlinx.coroutines.channels.ReceiveChannel" to ChanDir.RECV, "kotlinx.coroutines.channels.SendChannel" to ChanDir.SEND,
    )

    /** `Chan<T>` / `RecvChan<T>` / `SendChan<T>` (S5-06, stdlib/src/gokotlin/Chan.kt) are the Go `chan T` / `<-chan T` / `chan<- T`; `nil` is a null channel. */
    private fun chanType(type: IrType): GoType? {
        val dir = CHANS[(type as? IrSimpleType)?.classFqName?.asString()] ?: return null
        val arg = ((type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return null
        val elem = typeArgument(arg) ?: return null
        // P-137: `RecvValChan<Time>` is `<-chan time.Time`, the struct by value that Kotlin holds as a pointer
        if (type.classFqName?.asString() == "kotlin.RecvValChan") return GoType.Chan(dir, (elem as? GoType.Pointer)?.elem ?: return null)
        return GoType.Chan(dir, elem)
    }

    /** True for `RecvValChan<T>` (P-137): a Go channel of a struct by value. */
    fun isValChan(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.RecvValChan"

    /** P-30: `ChannelResult<T>`, `ChannelIterator<T>` and `ProducerScope<T>` are the Go pointers to the structs of rt/channel.go. */
    private fun channelHelperType(type: IrType): GoType? {
        val name = RT_CHANNEL_TYPES[(type as? IrSimpleType)?.classFqName?.asString()] ?: return null
        val arg = ((type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(GoType.Named("rt", name, listOf(typeArgument(arg) ?: return null)))
    }

    private val RT_CHANNEL_TYPES = linkedMapOf(
        "kotlinx.coroutines.channels.ChannelResult" to "ChannelResult", "kotlinx.coroutines.channels.ChannelIterator" to "ChannelIterator",
        "kotlinx.coroutines.channels.ProducerScope" to "ProducerScope",
    )

    /** P-33: `Flow<T>` is the Go function type `rt.Flow[T]`, a `FlowCollector<T>` the `emit` function `func(context.Context, T)` (stdlib/src/kotlinx/coroutines/flow/Flow.kt). */
    private fun flowType(type: IrType): GoType? {
        val fq = (type as? IrSimpleType)?.classFqName?.asString()
        if (fq != "kotlinx.coroutines.flow.Flow" && fq != "kotlinx.coroutines.flow.FlowCollector") return null
        val arg = typeArgument((type.arguments.singleOrNull() as? IrTypeProjection)?.type ?: return null) ?: return null
        if (fq == "kotlinx.coroutines.flow.Flow") return GoType.Named("rt", "Flow", listOf(arg))
        return GoType.Func(Signature(listOf(Param(null, contextType()), Param(null, arg)), emptyList()))
    }

    /** True for `ChannelResult<T>`, nullable or not. */
    fun isChannelResult(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlinx.coroutines.channels.ChannelResult"

    /** True for `ProducerScope<T>` (P-30), the `this` of the block of `produce`. */
    fun isProducerScope(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlinx.coroutines.channels.ProducerScope"

    /** True for `CoroutineScope` (the Go `*rt.Scope`). */
    fun isCoroutineScope(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlinx.coroutines.CoroutineScope"

    /** True for `kotlin.Chan`, `RecvChan` and `SendChan`, nullable or not. */
    fun isChan(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() in CHANS

    /** `Job` (P-28) is the Go interface `rt.Job` (a `Deferred` is one too): `nil` is null. */
    private fun jobType(type: IrType): GoType? =
        if ((type as? IrSimpleType)?.classFqName?.asString() == "kotlinx.coroutines.Job") GoType.Named("rt", "Job") else null

    /** `Deferred<T>` (P-28) is the Go pointer to `rt.Deferred[T]`, the Job with a result of rt/job.go; `Deferred<Unit>` is `*rt.Deferred[struct{}]`. */
    private fun deferredType(type: IrType): GoType? {
        if ((type as? IrSimpleType)?.classFqName?.asString() != "kotlinx.coroutines.Deferred") return null
        val arg = (type.arguments.firstOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(GoType.Named("rt", "Deferred", listOf(typeArgument(arg) ?: return null)))
    }

    /** `Lazy<T>` (S3-16) is the Go pointer to `rt.Lazy[T]`, the box of rt/lazy.go; the reads of its value are `Get()` (stdlib/src/kotlin/Lazy.kt). `nil` is a null one (P-874). */
    private fun lazyType(type: IrType): GoType? {
        if (!isLazy(type) || type !is IrSimpleType) return null
        val arg = (type.arguments.firstOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(GoType.Named("rt", "Lazy", listOf(typeArgument(arg) ?: return null)))
    }

    /**
     * `Iterator<T>` of the stdlib (S3-19) is the Go interface `rt.Iterator[T]` (rt/iterator.go): a class of the user's code that implements it has the
     * methods, and nil is null. `Iterable<T>` stays the slice view of ADR-0004 (its user implementations are used through their class).
     */
    private fun iteratorType(type: IrType): GoType? {
        if (!isIterator(type)) return null
        val arg = ((type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return null
        val name = type.classFqName!!.shortName().asString()
        return GoType.Named("rt", name, listOf(typeArgument(arg) ?: return null))
    }

    /**
     * `Iterable<T>` of the stdlib is the Go interface `rt.Iterable[T]` (rt/iterator.go, Q124, ADR-0021): a class of the user's code that implements it has the
     * method `Iterator()`, a list given to an Iterable is wrapped in `rt.SliceIterable` (a `MutableList` is the view `rt.PtrIterable`, P-215), and nil is null.
     */
    private fun iterableType(type: IrType): GoType? {
        if (!isIterable(type)) return null
        val arg = ((type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Named("rt", "Iterable", listOf(typeArgument(arg) ?: return null))
    }

    /**
     * `Sequence<T>` (P-06, ADR-0023) is Go's `iter.Seq[T]` (`func(yield func(T) bool)`, range-over-func): `for x in seq` is `for x := range seq`, an operator is a function
     * that returns a new iterator, and nothing runs until a terminal operation (or the loop) calls it. `nil` is a null sequence.
     */
    private fun sequenceType(type: IrType): GoType? {
        if (!isSequence(type)) return null
        val arg = ((type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return null
        val qualifier = goQualifier.get() ?: return null
        return GoType.Named(qualifier("iter", null), "Seq", listOf(typeArgument(arg) ?: return null))
    }

    /** True for `kotlin.sequences.Sequence`, nullable or not: Go's `iter.Seq`. */
    fun isSequence(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.sequences.Sequence"

    /** P-505: `SequenceScope<T>`, the receiver of the block of `sequence { }`, is Go's `yield`, `func(T) bool`. */
    private fun sequenceScopeType(type: IrType): GoType? {
        if ((type as? IrSimpleType)?.classFqName?.asString() != SequenceScopeLowering.SCOPE) return null
        val arg = (type.arguments.singleOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Func(Signature(listOf(Param(null, typeArgument(arg) ?: return null)), listOf(Param(null, GoType.Named(null, "bool")))))
    }

    /** True for `kotlin.collections.Iterable`, nullable or not: the Go interface `rt.Iterable` (Q124). */
    fun isIterable(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.collections.Iterable"

    /** `AutoCloseable` / `Closeable` of the stdlib (S4-04) are the Go interfaces `rt.AutoCloseable` / `rt.Closeable` (rt/closeable.go); nil is null. */
    private fun closeableType(type: IrType): GoType? = when ((type as? IrSimpleType)?.classFqName?.asString()) {
        "kotlin.AutoCloseable" -> GoType.Named("rt", "AutoCloseable")
        "kotlin.Closeable" -> GoType.Named("rt", "Closeable")
        else -> null
    }

    /** `Comparator<T>` of the stdlib (P-129) is the Go interface `rt.Comparator[T]` (rt/comparator.go); nil is null. */
    private fun comparatorType(type: IrType): GoType? {
        if (!isComparator(type) || type !is IrSimpleType) return null
        val targs = type.arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        return GoType.Named("rt", "Comparator", targs)
    }

    /** True for `kotlin.Comparator`, nullable or not. */
    fun isComparator(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Comparator"

    /** True for `kotlin.collections.Iterator` (S3-19), nullable or not: the Go interface `rt.Iterator`. */
    fun isIterator(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() in ITERATORS 

    // ------------------------------------------------------------ stdlib enums in rt (S3-28)

    /** The stdlib enum classes with a Go type in rt (rt/lazy.go): the Go named int of the same name, its entries the rt constants `TypeEntry` (`LazyThreadSafetyModeNone`). */
    private val RT_ENUMS: Set<String> = linkedSetOf("kotlin.LazyThreadSafetyMode", "kotlin.text.RegexOption")

    /** True for a (non-null) stdlib enum with a Go type in rt, e.g. `LazyThreadSafetyMode`. */
    fun isRtEnum(type: IrType): Boolean = fqName(type) in RT_ENUMS

    /** The Go name of an entry of a stdlib enum in rt: `LazyThreadSafetyModeNone` (the naming of a user enum's entries, S3-04). */
    fun rtEnumEntryName(type: IrType, entry: String): String = rtEnumName(type) + entry.split('_').joinToString("") { it.lowercase().replaceFirstChar(Char::uppercaseChar) }

    /** The Go name of the rt type of a stdlib enum: `LazyThreadSafetyMode`. */
    fun rtEnumName(type: IrType): String = fqName(type)!!.substringAfterLast('.')

    private fun rtEnumType(type: IrType): GoType? = if (isRtEnum(type)) GoType.Named(rtEnumQualifier(type), rtEnumName(type)) else null

    /** The package of rt that holds the enum: `RegexOption` is in rt/regex (P-515). */
    fun rtEnumQualifier(type: IrType): String = if (fqName(type) == "kotlin.text.RegexOption") regexQualifier() else "rt"

    // ------------------------------------------------------------ Result (S4-05)

    /** `Result<T>` of the stdlib is the Go pointer to `rt.Result[T]` (rt/result.go), used like a class (`Pair`, ADR-0007); `nil` is a null result. */
    private fun resultType(type: IrType): GoType? {
        if (!isResult(type) || type !is IrSimpleType) return null
        val arg = (type.arguments.singleOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(GoType.Named("rt", "Result", listOf(typeArgument(arg) ?: return null)))
    }

    /** True for `kotlin.Result`, nullable or not. */
    fun isResult(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Result"

    /**
     * P-489 / P-494: true for a value of a stdlib type whose Go type is a channel, a pointer or interface of rt or an `iter.Seq` (`Chan`, `Iterator`, `Sequence`,
     * `Result`, `Job`, `Comparator`, `ByteBuilder`, ...), nullable or not: nil is `null`. Not a type parameter and not a value struct of rt.
     */
    fun isStdlibReference(type: IrType): Boolean {
        val t = if (type.isMarkedNullable()) type.makeNotNull() else type
        if (isSequence(t)) return true
        if (isTypeParam(t) || classOf(t) != null) return false
        if (fqName(t) in REGEX_TYPES) return true
        return when (val go = map(t)) {
            is GoType.Chan -> true
            is GoType.Pointer -> (go.elem as? GoType.Named)?.pkg == "rt"
            is GoType.Named -> go.pkg == "rt" && go.name in RT_INTERFACES
            else -> false
        }
    }

    /** The interfaces and func types of rt that are the Go type of a stdlib type. */
    private val RT_INTERFACES: Set<String> = linkedSetOf("Iterator", "ListIterator", "MutableIterator", "MutableListIterator", "Job", "AutoCloseable", "Closeable", "Comparator", "Flow")

    /** P-765: true when the Go type of [type] is an interface: one of the program or of a Go package, `any`, an exception type or another interface of rt (`rt.Comparator[int]`). */
    fun isGoInterface(type: IrType): Boolean = isInterface(type) || isGoAny(type) ||
        (map(type) as? GoType.Named)?.let { it.pkg == "rt" && (it.name in RT_INTERFACES && it.name != "Flow" || it.name == "LinkedView") } == true

    // ------------------------------------------------------------ Pair, Triple and Map.Entry (S2-08, ADR-0007)

    private val TUPLES = linkedMapOf("kotlin.Pair" to "Pair", "kotlin.Triple" to "Triple")

    /** `Pair<A, B>` / `Triple<A, B, C>` is the Go pointer to `rt.Pair[A, B]` / `rt.Triple[A, B, C]` (rt/tuples.go); `nil` is a null tuple. */
    private fun tupleType(type: IrType): GoType? {
        if (type !is IrSimpleType) return null
        val name = TUPLES[type.classFqName?.asString()] ?: return null
        val targs = type.arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        return GoType.Pointer(GoType.Named("rt", name, targs))
    }

    /** True for `kotlin.Pair` and `kotlin.Triple`, nullable or not. */
    fun isTuple(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() in TUPLES

    /** `Map.Entry<K, V>` is the Go struct value `rt.Entry[K, V]`, which the lambdas of `Map.filter` and `mapValues` receive; a nullable entry is the box `*rt.Entry[K, V]` ([boxedElem], P-497). */
    private fun entryType(type: IrType): GoType? {
        if (!isEntry(type) || type !is IrSimpleType || type.isMarkedNullable()) return null
        val targs = type.arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        return GoType.Named("rt", "Entry", targs)
    }

    fun isIndexedValue(type: IrType): Boolean = type is IrSimpleType && !type.isMarkedNullable() && type.classFqName?.asString() == "kotlin.collections.IndexedValue"

    /** `IndexedValue<T>` is the Go struct value `rt.IndexedValue[T]` (P-129, Q435): what `xs.withIndex()` of a list yields; a nullable one is the box ([boxedElem], P-497). */
    private fun indexedValueType(type: IrType): GoType? {
        if (!isIndexedValue(type) || type !is IrSimpleType) return null
        val targs = type.arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        return GoType.Named("rt", "IndexedValue", targs)
    }

    /** `Grouping<T, K>` of `groupingBy` is the Go struct value `rt.Grouping[T, K]` (P-498). */
    private fun groupingType(type: IrType): GoType? {
        if (type !is IrSimpleType || type.isMarkedNullable() || type.classFqName?.asString() != "kotlin.collections.Grouping") return null
        val targs = type.arguments.map { a -> typeArgument((a as? IrTypeProjection)?.type ?: return null) ?: return null }
        return GoType.Named("rt", "Grouping", targs)
    }

    /** `ArrayDeque<E>` (P-499, ADR-0060) is the ring buffer `*rt.ArrayDeque[E]`; nil is null. */
    private fun arrayDequeType(type: IrType): GoType? {
        if (!isArrayDeque(type) || type !is IrSimpleType) return null
        val element = (type.arguments.singleOrNull() as? IrTypeProjection)?.type ?: return null
        return GoType.Pointer(GoType.Named("rt", "ArrayDeque", listOf(typeArgument(element) ?: return null)))
    }

    /**
     * P-506 (ADR-0060): `LinkedHashMap<K, V>` / `LinkedHashSet<E>` is `*rt.LinkedMap[K, V]` / `*rt.LinkedSet[E]`, whose index is a Go map, for a key that Go compares as Kotlin does
     * ([isLinkedKey]), else `*rt.HashMap[K, V]` / `*rt.HashSet[E]`, which keep insertion order too and have the same methods. A key is stored as it is, a data class as its pointer
     * (no key struct). `m.keys`, `m.values` and `m.entries` are the interface `rt.LinkedView`. nil is null.
     */
    private fun linkedType(type: IrType): GoType? {
        if (type !is IrSimpleType) return null
        val name = type.classFqName?.asString()?.takeIf { it.startsWith(COLLECTIONS) }?.removePrefix(COLLECTIONS) ?: return null
        if (name !in LINKED && name !in LINKED_VIEWS) return null
        val args = type.arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        val key = args.firstOrNull() ?: return null
        val targs = args.map { typeArgument(it) ?: return null }
        if (name in LINKED_VIEWS) return GoType.Named("rt", "LinkedView", targs)
        if (linkedKeyProblem(key) != null) return null
        return GoType.Pointer(GoType.Named("rt", (if (isLinkedKey(key)) "Linked" else "Hash") + if (name == LINKED_SET) "Set" else "Map", targs))
    }

    /** True for a `LinkedHashMap` or a `LinkedHashSet`, nullable or not. */
    fun isLinked(type: IrType): Boolean = linkedName(type) in LINKED

    /** True for a `LinkedHashSet`, nullable or not. */
    fun isLinkedSet(type: IrType): Boolean = linkedName(type) == LINKED_SET

    /** True for `keys`, `values` or `entries` of a `LinkedHashMap`, nullable or not. */
    fun isLinkedView(type: IrType): Boolean = linkedName(type) in LINKED_VIEWS

    private fun linkedName(type: IrType): String? = (type as? IrSimpleType)?.classFqName?.asString()?.takeIf { it.startsWith(COLLECTIONS) }?.removePrefix(COLLECTIONS)

    /** True when the Go `==` of [key] is Kotlin's `equals`, so that a Go map can be the index of a `LinkedHashMap`. */
    fun isLinkedKey(key: IrType): Boolean = !key.isMarkedNullable() &&
        (isKeyPrimitive(key) || isTypeParam(key) || isEnum(key) || identityKey(key) || userClass(key)?.let { isValueKey(it) } == true)

    /** Why [key] is no key of a `LinkedHashMap`, or null: what `rt.HashCode` and `rt.Equals` cannot compare. */
    private fun linkedKeyProblem(key: IrType): String? = when {
        isOpt(key) -> "a nullable value of a type parameter is an rt.Opt in Go"
        isLinkedKey(key) || isHashKey(if (key.isMarkedNullable()) key.makeNotNull() else key) -> null
        else -> {
            val k = if (key.isMarkedNullable()) key.makeNotNull() else key
            if (isKeyPrimitive(k) || isEnum(k) || identityKey(k) || MapKeys.dataKey(k) != null || MapKeys.tupleKey(k) != null || isString(k) || userClass(k) != null || isAny(k)) null
            else "it has no hashCode and equals that Go can call"
        }
    }

    private fun isString(type: IrType): Boolean = fqName(type) == "kotlin.String"

    fun isArrayDeque(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.collections.ArrayDeque"

    /** True for `kotlin.collections.Map.Entry`, nullable or not. */
    fun isEntry(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.collections.Map.Entry"

    /** True for a Go slice type: `[]T`, and the `rt.EntrySet[K, V]` that is one by its declaration. */
    fun isSliceType(t: GoType?): Boolean = t is GoType.Slice || isEntrySetType(t)

    /** P-767: true for `rt.EntrySet[K, V]`, a slice of the entries that Go assigns to a `[]rt.Entry[K, V]` and back. */
    fun isEntrySetType(t: GoType?): Boolean = t is GoType.Named && t.pkg == "rt" && t.name == ENTRY_SET

    /** True when [t] mentions a type of the package `rt`: the file then imports it. */
    fun usesRt(t: GoType): Boolean = when (t) {
        is GoType.Named -> t.pkg == "rt" || t.targs.any(::usesRt)
        is GoType.Pointer -> usesRt(t.elem)
        is GoType.Slice -> usesRt(t.elem)
        is GoType.Map -> usesRt(t.key) || usesRt(t.value)
        is GoType.Chan -> usesRt(t.elem)
        else -> false
    }

    /** True for `kotlin.Lazy`, nullable or not (the Go `rt.Lazy` of S3-16). */
    fun isLazy(type: IrType): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == "kotlin.Lazy"

    /** True when [type] is a stdlib exception class (`Throwable`, `Exception`, ...). */
    fun isException(type: IrType): Boolean = exceptionClass(type) != null

    /** True when [type] is an enum class (nullable or not), whether or not it has a Go name yet: for lowerings, which run before naming. */
    fun isEnumClass(type: IrType): Boolean = (type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.kind == ClassKind.ENUM_CLASS

    /** True for a (non-null) enum type: the Go `type Color int`. */
    fun isEnum(type: IrType): Boolean = userClass(type)?.kind == ClassKind.ENUM_CLASS && classType(type) != null

    /** True for a class that can have subclasses (`open`, `abstract`, `sealed` S3-07): it has the `self` field and the virtual-method interface (S3-06, ADR-0002). */
    fun isOpenClass(c: IrClass): Boolean = c.kind == ClassKind.CLASS && (c.modality == Modality.OPEN || c.modality == Modality.ABSTRACT || c.modality == Modality.SEALED)

    /** The direct superclass of a plain class (not `Any`, not an interface), or null. */
    fun superclass(c: IrClass): IrClass? {
        if (c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT) return null
        return c.superTypes.mapNotNull { (it as? IrSimpleType)?.classOrNull?.takeIf { s -> s.isBound }?.owner }
            .firstOrNull { it.kind == ClassKind.CLASS && it.kotlinFqName.asString() != "kotlin.Any" }
    }

    /** True when a value of [type] can be `null` in Go as `nil`: a class reference or an interface value (nullable or not). */
    fun isNilable(type: IrType): Boolean = (type.isMarkedNullable() && FuncTypes.isFunctionType(type)) || isException(type) || isGoErrorValue(type) || isChan(type) || isTuple(type) || isIterator(type) || isIterable(type) || isArrayDeque(type) || isLinked(type) || isLinkedView(type) || isSequence(type) || isResult(type) || isLazy(type) || closeableType(type) != null || isComparator(type) || (classType(type) ?: goClassType(type)).let { it is GoType.Pointer || (it is GoType.Named && (isInterface(type) || isErased(type))) } || isBoxed(type) || isNilablePointerStdlib(type) || isAny(type) || isComparable(type) || isNumber(type) || isNull(type) || isNullableCollection(type) || isNullableArray(type)

    /** True when [type] is a Go interface of a user interface or open class (an assignment of a nullable class reference to it needs a nil check, S3-05). */
    fun isInterface(type: IrType): Boolean = isException(type) || isGoErrorValue(type) || isIterable(type) || hasErasedInterface(type) || userClass(type)?.let { it.kind == ClassKind.INTERFACE || isOpenClass(it) } == true && classType(type) != null || goClass(type)?.let { GoStub.isInterface(it) } == true

    /** The class of a type for the question "is it the same class": a class of the user's code or a stub class. */
    fun classOf(type: IrType): IrClass? = userClass(type) ?: goClass(type)

    private const val COLLECTIONS = "kotlin.collections."
    /** `Iterator` and the cursors of a list (P-498, P-499): interfaces of rt of the same names. */
    private val ITERATORS = setOf("Iterator", "ListIterator", "MutableIterator", "MutableListIterator").map { COLLECTIONS + it }.toSet()
    private const val ENUM_ENTRIES = "kotlin.enums.EnumEntries"
    private const val ENTRY_SET = "EntrySet"
    private val SLICE_TYPES = setOf("List", "Collection", ENTRY_SET)
    private val MAP_TYPES = setOf("Map", "MutableMap")
    private val SET_TYPES = setOf("Set", "MutableSet")
    private const val LINKED_SET = "LinkedHashSet"
    private val LINKED = setOf("LinkedHashMap", LINKED_SET)
    /** What the bodies of the stdlib are declared for (`MapLike`), which has no Go type; Kotlin infers it for `if (c) mutableMapOf() else linkedMapOf()`. */
    private val LIKE = setOf("MapLike", "MutableMapLike", "SetLike", "MutableSetLike")
    private val LINKED_VIEWS = setOf("LinkedKeys", "LinkedValues", "LinkedEntries")

    /** The key types of a Go `map` that keep Kotlin's `equals` (Q11): primitives that compare by value, and `String`. `Float`/`Double` differ for NaN and `-0.0`. */
    private val KEY_TYPES: Set<String> = linkedSetOf(
        "kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Char", "kotlin.Boolean", "kotlin.String",
        "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte",
        // P-515: an int of rt/regex
        "kotlin.text.RegexOption",
    )

    /** True for `MutableList<E>`: the one collection that is a pointer to a slice (ADR-0004). */
    fun isMutableList(type: IrType): Boolean = fqName(type) == COLLECTIONS + "MutableList"

    /** True for a read-only view that is a Go slice: `List`, `Collection`, `Iterable`. */
    fun isSliceView(type: IrType): Boolean = fqName(type)?.let { (it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS) in SLICE_TYPES) || it == ENUM_ENTRIES } == true

    /**
     * True for a non-null `List` / `MutableList` / `Collection` / `Iterable` / `Set` / `MutableSet` / `Map` / `MutableMap`: the types whose text, equality and hash are structural (P-10, Q169; `rt.ToString`, `rt.Equals`, `rt.HashCode`).
     * P-256 (Q608): `EnumEntries<E>` (`Color.entries`) is a `List<E>`, the slice of the entries: it prints `[RED, GREEN]` as a list does, not as Go's `fmt` prints a slice.
     */
    fun isCollection(type: IrType): Boolean =
        !type.isMarkedNullable() && fqName(type)?.let { (it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS).let { n -> n in SLICE_TYPES || n in MAP_TYPES || n in SET_TYPES || n == "MutableList" }) || it == ENUM_ENTRIES } == true

    /** The names (below `kotlin.collections.`) of the collection types whose nullable form is the Go slice, map or `*[]T` itself, `nil` being `null` (ADR-0019). */
    private fun isCollectionName(name: String): Boolean = name in SLICE_TYPES || name in MAP_TYPES || name in SET_TYPES || name == "MutableList"

    /** True for `List<E>?`, `Set<E>?`, `Map<K, V>?`, `MutableList<E>?` ...: the Go type of the non-null collection, in which `nil` is `null` (ADR-0019). */
    fun isNullableCollection(type: IrType): Boolean =
        type is IrSimpleType && type.isMarkedNullable() && fqName(type.makeNotNull())?.let { it.startsWith(COLLECTIONS) && isCollectionName(it.removePrefix(COLLECTIONS)) } == true

    private fun nullableCollectionType(type: IrType): GoType? = if (isNullableCollection(type)) collectionType(type.makeNotNull()) else null

    /**
     * P-365 (MK-36): the stdlib classes whose Go type is a pointer that already has a nil, so their nullable form is the same pointer, nil being null (the
     * `StringBuilder?` rule of [boxedElem], not a box). `ByteBuilder?` is `*rt.ByteBuilder`: `var buf: ByteBuilder? = null`, `buf == null`, a smart cast.
     * `StringBuilder?` is the `*strings.Builder` (P-718); its text of null is `rt.ToString`'s "null", never its `String()` method.
     */
    private val REGEX_TYPES: Map<String, String> = linkedMapOf(
        "kotlin.text.Regex" to "Regex", "kotlin.text.MatchResult" to "MatchResult", "kotlin.text.MatchGroup" to "MatchGroup",
        "kotlin.text.MatchGroupCollection" to "MatchResult", "kotlin.text.MatchResult.Destructured" to "MatchResult",
    )

    private fun regexQualifier(): String = goPackage("github.com/CaspianVahagn/gokotlin/rt/regex")

    private val NIL_POINTER_STDLIB: Set<String> get() = REGEX_TYPES.keys + "kotlin.text.ByteBuilder" + "kotlin.text.StringBuilder" + RANDOM

    /** True for a nullable [NIL_POINTER_STDLIB] class, whose Go type is nil-able ([isNilable]). */
    fun isNilablePointerStdlib(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && fqName(type.makeNotNull()) in NIL_POINTER_STDLIB

    /**
     * P-719: the classes of the stdlib that have no `equals` in Kotlin and are one Go pointer: `equals`, `hashCode`, a set element or map key and a type test
     * of them go by identity, as for a plain class of the program.
     */
    private val IDENTITY_STDLIB: Set<String> = linkedSetOf("kotlin.text.StringBuilder", "kotlin.text.ByteBuilder", "kotlin.text.Regex", RANDOM)

    /** True for a non-null [IDENTITY_STDLIB] class. */
    fun isIdentityStdlib(type: IrType): Boolean = !type.isMarkedNullable() && fqName(type) in IDENTITY_STDLIB

    /** True for a `StringBuilder`, nullable or not: the `*strings.Builder` (P-718). */
    fun isStringBuilder(type: IrType): Boolean = fqName(if (type.isMarkedNullable()) type.makeNotNull() else type) == "kotlin.text.StringBuilder"

    private fun nullablePointerType(type: IrType): GoType? = if (isNilablePointerStdlib(type)) mapFq(fqName(type.makeNotNull())!!) else null

    /** True for a collection that is a Go slice view (`List`, `Collection`, `Iterable`), nullable or not. */
    fun isSliceViewOrNullable(type: IrType): Boolean = isSliceView(if (type.isMarkedNullable()) type.makeNotNull() else type)

    /** True for `MutableList<E>` or `MutableList<E>?`. */
    fun isMutableListOrNullable(type: IrType): Boolean = isMutableList(if (type.isMarkedNullable()) type.makeNotNull() else type)

    fun isMap(type: IrType): Boolean = fqName(type)?.let { it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS) in MAP_TYPES } == true

    fun isSet(type: IrType): Boolean = fqName(type)?.let { it.startsWith(COLLECTIONS) && it.removePrefix(COLLECTIONS) in SET_TYPES } == true

    /**
     * Collections (D13, D14, ADR-0004): `List<E>` / `Collection<E>` / `Iterable<E>` are `[]E`, `MutableList<E>` is `*[]E`,
     * `Map` / `MutableMap` are `map[K]V`, `Set` / `MutableSet` are `map[E]struct{}`. Null when an element type has no Go type or a key type
     * is not [KEY_TYPES]; [keyProblem] tells the reason.
     */
    private fun collectionType(type: IrType): GoType? {
        val fq = fqName(type) ?: return null
        // `Color.entries` is a read-only list: the slice of the entries
        if (fq == ENUM_ENTRIES) return ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type?.let(::map)?.let { GoType.Slice(it) }
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        val args = (type as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.type }
        if (keyProblem(type) != null) return null
        return when {
            // P-767: `m.entries` is the `rt.EntrySet[K, V]` whose equality is that of a set, and so is a `Collection` of entries, the type that Kotlin has for both
            (name == ENTRY_SET || name == "Collection") && args.size == 1 && args[0]?.let { isEntry(it) && !it.isMarkedNullable() } == true ->
                args[0]?.let(::entryType)?.let { GoType.Named("rt", ENTRY_SET, (it as GoType.Named).targs) }
            name in SLICE_TYPES && args.size == 1 -> args[0]?.let(::element)?.let { GoType.Slice(it) }
            name == "MutableList" && args.size == 1 -> args[0]?.let(::element)?.let { GoType.Pointer(GoType.Slice(it)) }
            // a key that a Go map cannot compare is stored by hash code and equals (P-25, ADR-0043)
            name in SET_TYPES && args.size == 1 && args[0]?.let(::isHashKey) == true -> args[0]?.let(::map)?.let { GoType.Pointer(GoType.Named("rt", "HashSet", listOf(it))) }
            name in MAP_TYPES && args.size == 2 && args[0]?.let(::isHashKey) == true -> {
                val k = args[0]?.let(::map) ?: return null
                val v = args[1]?.let(::map) ?: return null
                GoType.Pointer(GoType.Named("rt", "HashMap", listOf(k, v)))
            }
            name in SET_TYPES && args.size == 1 -> args[0]?.let(::keyGoType)?.let { GoType.Map(it, GoType.Struct()) }
            name in MAP_TYPES && args.size == 2 -> {
                val k = args[0]?.let(::keyGoType) ?: return null
                val v = args[1]?.let(::map) ?: return null
                GoType.Map(k, v)
            }
            else -> null
        }
    }

    /** True for a non-null primitive that keeps Kotlin's `equals` as a Go map key (see [KEY_TYPES]), or a defined Go type over one ([isGoScalarKey]). */
    fun isKeyPrimitive(type: IrType): Boolean = fqName(type)?.let { it in KEY_TYPES } == true || isGoScalarKey(type)

    /**
     * P-540: true for a non-null defined Go integer, string or bool of a binding (`time.Month`, `reflect.Kind`, `fs.FileMode`): the Go type is the key (`map[time.Month]string`), its
     * `==` is the one of the underlying value. Not a defined float (NaN, `-0.0`) and not a type with an `Equals` method of its own, which `rt.Equals` asks.
     */
    fun isGoScalarKey(type: IrType): Boolean =
        !type.isMarkedNullable() && goClass(type) != null && gokotlin.backend.codegen.GoScalar.of(type)?.let { !it.isFloat && !it.hasMethod("Equals") } == true

    /**
     * The Go type of the key (or set element) [key]: the key struct of a data class (P-18, ADR-0024), else the type of the key itself. A data class that
     * can be a key but has no key struct name has no type (the scan before the naming missed it).
     */
    private fun keyGoType(key: IrType): GoType? {
        MapKeys.tupleKey(key)?.let { t ->
            val targs = t.arguments.map { a -> map((a as IrTypeProjection).type) ?: return null }
            return GoType.Named("rt", if (t.classFqName?.asString() == "kotlin.Pair") "PairKey" else "TripleKey", targs)
        }
        if (isNothing(key)) return GoType.Struct() // P-849: a set, a map with this key is refused ([keyProblem])
        if (MapKeys.dataKey(key) == null) return map(key)
        val c = (key as IrSimpleType).classOrNull!!.owner
        return keyNames.get()?.invoke(c)?.let { QualifiedName.type(it) }
    }

    /**
     * True when [key], a key of a `Map` / `Set` that is no plain Go key, no data class key struct and no identity class, is stored by `HashCode` / `Equals` in
     * an `rt.HashMap` / `rt.HashSet` (P-25, ADR-0043): a `List` (compared by its elements), a `Float` / `Double` (compared by bits), a `Pair` / `Triple` with
     * any component, a stdlib exception type, a class of the program (own `equals`, a data class with a List / Double / nullable field, an open class or interface). A nullable key, an
     * array and a `Set` / `Map` stay reported.
     */
    fun isHashKey(key: IrType): Boolean {
        if (key.isMarkedNullable() || isTypeParam(key)) return false
        val fq = fqName(key)
        if (isKeyPrimitive(key)) return false
        if (isEnum(key) || MapKeys.dataKey(key) != null || MapKeys.tupleKey(key) != null || identityKey(key)) return false
        if (fq == "kotlin.Float" || fq == "kotlin.Double") return true
        if (fq != null && fq.startsWith(COLLECTIONS) && fq.removePrefix(COLLECTIONS) in SLICE_TYPES) return true
        if (isTuple(key) || isResult(key) || isChannelResult(key)) return true // a Result is compared by what it holds (P-715, P-861)
        // P-729: a stdlib exception is the Go interface rt.X: a class below it may have an equals of its own, which a Go map would not call
        if (isException(key)) return true
        val c = userClass(key) ?: return false
        // P-347: a value class with its own equals, or with several properties of which one is no Go key (a Double, a class, a list), is hashed by its members;
        // P-871: so is one over a type that is no Go key (a nullable value, a set, a map, a class)
        if (c.isValue) return !isValueKey(c)
        return true
    }

    /**
     * True when the value class [c] is a plain Go map key or set element, its Go `==` being Kotlin's `equals`: one property of a key type (S3-14: Int, String,
     * Char, Boolean, ...), or (P-347) several properties that all compare as Kotlin's equals ([valueEqualsByMethod] false); never with its own `equals`.
     */
    fun isValueKey(c: IrClass): Boolean = c.isValue && !declaresEquals(c) &&
        (if (isMultiFieldValueClass(c)) !valueEqualsByMethod(c) else c.declarations.filterIsInstance<IrProperty>().any { p -> p.backingField?.type?.let { isKeyPrimitive(it) } == true })

    /** True for a `Set` / `Map` (nullable or not) that is an `rt.HashSet` / `rt.HashMap` (P-25), and for a `LinkedHashMap` / `LinkedHashSet`: a pointer with methods, no Go map. */
    fun isHashed(type: IrType): Boolean = isLinked(type) || hashedKey(type) != null

    /** The key type of a `Set` / `Map` (nullable or not) that is stored in an `rt.HashSet` / `rt.HashMap` (P-25), else null. */
    fun hashedKey(type: IrType): IrType? {
        val t = if (type.isMarkedNullable()) type.makeNotNull() else type
        val fq = fqName(t) ?: return null
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        if (name !in MAP_TYPES && name !in SET_TYPES) return null
        return ((t as IrSimpleType).arguments.firstOrNull() as? IrTypeProjection)?.type?.takeIf(::isHashKey)
    }

    /** True when [key] is a data class that is stored as its key struct in a `Map` / `Set` (P-18). */
    fun isDataKey(key: IrType): Boolean = MapKeys.dataKey(key) != null

    /**
     * True for a plain class of the user's code whose `equals` is Kotlin's default, identity (P-18): a final class or object that is no data class, no value
     * class, and has no `equals` / `hashCode` of its own or inherited. Its Go type is a pointer, which Go compares by identity as well.
     */
    private fun identityKey(key: IrType): Boolean {
        if (key.isMarkedNullable()) return false
        if (isIdentityStdlib(key)) return true // P-719
        val c = userClass(key) ?: return false
        if (c.isData || c.isValue || c.isInner || c.modality != Modality.FINAL || (c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT)) return false
        var cur: IrClass? = c
        while (cur != null) {
            if (cur.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && (it.name.asString() == "equals" || it.name.asString() == "hashCode") }) return false
            cur = superclass(cur)
        }
        return classType(key) is GoType.Pointer
    }

    /** Why a `Map` / `Set` type, or a type that has one as an argument, has no Go type because of its key (Q11, P-18), or null. */
    fun keyProblem(type: IrType): String? {
        if (isNullableCollection(type)) return keyProblem(type.makeNotNull())
        for (a in (type as? IrSimpleType)?.arguments.orEmpty()) (a as? IrTypeProjection)?.type?.let { t -> keyProblem(t)?.let { return it } }
        val fq = fqName(type) ?: return null
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        if (name in LIKE) return "${typeText(type)}: a ${name.removePrefix("Mutable").removeSuffix("Like")} and a LinkedHash${name.removePrefix("Mutable").removeSuffix("Like")} have no common Go type: " +
            "copy one of them, with `${if (name.endsWith("MapLike")) "toMutableMap()` or `LinkedHashMap(m)" else "toMutableSet()` or `LinkedHashSet(s)"}`"
        if (name == "LinkedCollection") return "${typeText(type)}: it is only the receiver of functions of the stdlib: write the type itself, or an Iterable"
        if (name in LINKED) return ((type as IrSimpleType).arguments.firstOrNull() as? IrTypeProjection)?.type?.let { k ->
            linkedKeyProblem(k)?.let { "${if (name == LINKED_SET) "set element" else "map key"} type ${typeText(k)}: $it" }
        }
        if (name !in MAP_TYPES && name !in SET_TYPES) return null
        val key = ((type as IrSimpleType).arguments.firstOrNull() as? IrTypeProjection)?.type ?: return null
        val kfq = fqName(key)
        if (isNothing(key) && name in SET_TYPES) return null // P-849: always empty, a `map[struct{}]struct{}`
        if (isKeyPrimitive(key)) return null
        if (isEnum(key)) return null // an enum is an int: equality is identity, as in Kotlin
        // a type parameter is a `comparable` Go type parameter (P-129, Q219, [keyUses]); a call whose argument is a key struct is reported there
        if (isTypeParam(key) && !key.isMarkedNullable()) return null
        // a value class over a key type is that Go type named (S3-14): its Go equality is Kotlin's
        // P-347: several properties: a Go key when every field compares as Kotlin's equals
        userClass(key)?.takeIf { isValueKey(it) }?.let { return null }
        // a data class of comparable fields is stored as its key struct (P-18, ADR-0024)
        if (MapKeys.dataKey(key) != null || MapKeys.tupleKey(key) != null) return null
        if (identityKey(key)) return null
        if (isHashKey(key)) return null // stored by hashCode / equals (P-25)
        val what = if (name in SET_TYPES) "set element" else "map key"
        val goKey = goClass(key) != null && !key.isMarkedNullable()
        val alternatives = if (goKey) "use a defined Go integer, string or bool type, or a value that names the key (its text, a number, a data class of them)" else "use an Int, String, Char, Boolean, enum or value class key, a data class of such fields (a key struct), or a field of the class as the key"
        val c = (key as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner
        val why = when {
            key.isMarkedNullable() -> "a nullable key is a Go pointer, which Go compares by address"
            c != null && c.isData -> "the data class ${c.name} cannot be a key: ${MapKeys.problem(c) ?: "it is not a user class"}"
            c != null && userClass(key) != null && c.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && (it.name.asString() == "equals" || it.name.asString() == "hashCode") } -> "the class ${c.name} declares its own equals / hashCode, which a Go map cannot call"
            c != null && userClass(key) != null -> "the class ${c.name} is open, abstract, sealed or an interface, so a subclass may define equals"
            isTuple(key) -> "a Pair or Triple key needs components that are Int, String, Char, Boolean, enums or value classes (no Float / Double, nullable or class component)"
            kfq == "kotlin.Float" || kfq == "kotlin.Double" -> "Go's == and Kotlin's equals differ for NaN and -0.0"
            c != null && goClass(key) != null -> goKeyProblem(c, key)
            isMutableList(key) || isSliceView(key) || isSet(key) || isCollection(key) -> "a collection compares by structure in Kotlin, by identity or not at all in Go"
            else -> "only primitive integers, Char, Boolean, String, enums, value classes, data classes of such fields and plain classes (identity) keep Kotlin's equals as a Go map key"
        }
        return "$what type ${typeText(key)}: $why; $alternatives"
    }

    /** P-540: why the Go class [c], the type [key], is no key of a Go map in Kotlin. */
    private fun goKeyProblem(c: IrClass, key: IrType): String {
        val scalar = gokotlin.backend.codegen.GoScalar.of(key)
        return when {
            scalar != null && scalar.isFloat -> "it is a Go float, whose == differs from Kotlin's equals for NaN and -0.0"
            scalar != null -> "it has an Equals method of its own, which a Go map does not call"
            GoStub.isContainer(c) -> "Go does not compare maps, slices and functions"
            GoStub.isInterface(c) -> "a Go interface may hold a value that Go cannot compare"
            GoStub.isValue(c) -> "only a defined Go integer, string or bool is a key yet"
            else -> "Kotlin holds a Go struct as a pointer, which Go compares by address"
        }
    }

    /**
     * P-166: `ByteArray?` (a `Result<ByteArray>.getOrNull()`, the nullable `[]byte` of an append-style Go function) and the other nullable arrays are the Go slice of the
     * array, `nil` being `null`, as a nullable collection (ADR-0019): every array the program makes is non-nil (`make`, a literal, `slices.Clone` of a non-nil slice).
     */
    fun isNullableArray(type: IrType): Boolean = type is IrSimpleType && type.isMarkedNullable() && arrayType(type.makeNotNull()) != null

    private fun nullableArrayType(type: IrType): GoType? = if (type is IrSimpleType && type.isMarkedNullable()) arrayType(type.makeNotNull()) else null

    /**
     * P-346 (Q809): the `rt.Nulls` of [type], the depths at which a nil slice or map is `null` in a value of this type: bit 0 when [type] itself is a nullable
     * collection or array, bit 1 when its elements (the elements of a list, set or `Array<T>`, the values of a map) are, and so on down the element types
     * (`List<List<Int>?>` is `0b10`, `Map<String, List<Int>?>?` is `0b11`). A star projection, `Any` or any other element type ends the walk (rt sees its
     * values as they are). P-405 (Q822): a type parameter that may be instantiated by a collection ([mayBeCollection]) sets its depth and every depth
     * below it (a negative mask, `List<T>` is `-2`): a nil slice or map inside a value of type `T` is `null`, as `x == null` of a `T` reads it (`rt.IsNil`),
     * since every collection a program creates is non-nil and only `null` is nil. A type parameter bound to no collection (`T : Comparable<T>`) ends the
     * walk like `Any`. Zero where no depth is nullable.
     */
    fun nulls(type: IrType): Long {
        var mask = 0L
        var t: IrType? = type
        var depth = 0
        while (t is IrSimpleType && depth < 64) {
            typeParameter(t)?.let { tp -> if (mayBeCollection(tp, HashSet())) mask = mask or (-1L shl depth); return mask }
            if (isNullableCollection(t) || isNullableArray(t)) mask = mask or (1L shl depth)
            val nonNull = if (t.isMarkedNullable()) t.makeNotNull() else t
            val element = when {
                isMap(nonNull) -> 1
                isSliceView(nonNull) || isSet(nonNull) || isMutableList(nonNull) || fqName(nonNull) == "kotlin.Array" -> 0
                else -> break
            }
            t = ((nonNull as IrSimpleType).arguments.getOrNull(element) as? IrTypeProjection)?.type
            depth++
        }
        return mask
    }

    /**
     * P-416 (Q1020, Q1021): the `rt.Nulls` of the text of a value of [type], a collection, an array or a type parameter (`rt.ToStringNulls`): bit `d` set
     * where a nil slice or map at depth `d` prints `null`, clear where it prints as the empty collection. Unlike [nulls] (whose clear bits are the plain
     * equality, where a nil compares as the empty collection) the depths below the last that [type] describes are all set, the text of `rt.ToString`
     * (a nil element of an `Any` or below a star projection is `null`): a non-null collection at depth `d` clears bit `d` (a nil `[]string` in the
     * `[][]string` of a `List<List<String>>` that Go made prints `[]`), a nullable one sets it, a type parameter that may be a collection
     * ([mayBeCollection], as [nulls]) sets its depth and all below. `List<List<Int>?>` is `-2` (`rt.ToString`), `List<Int>?` and `T` are `-1`
     * (`rt.ToStringNull`), `List<List<String>>` is `-4`.
     */
    fun textNulls(type: IrType): Long {
        var mask = 0L
        var t: IrType? = type
        var depth = 0
        while (t is IrSimpleType && depth < 63) {
            typeParameter(t)?.let { tp -> return mask or (-1L shl (if (mayBeCollection(tp, HashSet())) depth else depth + 1)) }
            val nullable = t.isMarkedNullable()
            val nonNull = if (nullable) t.makeNotNull() else t
            val element = when {
                isMap(nonNull) -> 1
                isSliceView(nonNull) || isSet(nonNull) || isMutableList(nonNull) || fqName(nonNull) == "kotlin.Array" -> 0
                arrayType(nonNull) != null -> -1 // `IntArray`: its elements are no collections
                // `Any`, a class: rt's own text from here on (at the top, that of `rt.ToString`)
                else -> return if (depth == 0) -2L else mask or (-1L shl depth)
            }
            if (nullable) mask = mask or (1L shl depth)
            if (element < 0) return mask or (-1L shl (depth + 1))
            t = ((nonNull as IrSimpleType).arguments.getOrNull(element) as? IrTypeProjection)?.type
            depth++
        }
        return mask or (-1L shl depth)
    }

    /**
     * P-405: true when [tp] may be instantiated by a collection or an array (whose `null` is a nil slice or map, ADR-0019): every upper bound is `Any` /
     * `Any?`, a type of `kotlin.collections` or a type parameter that may be one ([seen] stops a cycle of bounds). `T : Comparable<T>`, `T : Shape` or
     * `T : CharSequence` cannot be a collection, so their equality stays `rt.Equals`.
     */
    private fun mayBeCollection(tp: IrTypeParameter, seen: MutableSet<IrTypeParameter>): Boolean {
        if (!seen.add(tp)) return true
        return tp.superTypes.all { b ->
            typeParameter(b)?.let { mayBeCollection(it, seen) }
                ?: fqName(if (b.isMarkedNullable()) b.makeNotNull() else b).let { fq -> fq == null || fq == "kotlin.Any" || fq.startsWith(COLLECTIONS) }
        }
    }

    /**
     * P-481: [nulls] for an equality or a hash: where the walk ends in a type that does not tell what it holds (`Any`, `Comparable<*>`, a star projection), a nil slice or
     * map below is `null`, as below a type parameter and as `rt.Equals` and `rt.HashCode` read it (`List<Any?>` is `-2`, as `List<T>`). The top of such a value is
     * no null by a nil slice: the null of an `Any?` is the nil interface.
     */
    fun equalityNulls(type: IrType): Long {
        val mask = nulls(type)
        if (mask < 0) return mask
        val end = walk(type) { _, _ -> }
        return if (end.first == null || isGoAny(end.first!!) && !isNull(type)) mask or (-1L shl maxOf(end.second, 1)) else mask
    }

    /**
     * P-481: true when a collection inside [type] is of a non-null type (`List<List<P>>`, `Map<String, List<P>>`): a nil one there is a Go value that Kotlin reads as the
     * empty collection, which `rt.Equals` and `rt.HashCode` would read as null. The generated code then names the depths (`rt.EqualsNulls(xs, ys, 0, 0)`).
     */
    fun hasNonNullInside(type: IrType): Boolean {
        var found = false
        walk(type) { t, depth -> if (depth > 0 && isCollection(t)) found = true }
        return found
    }

    /** Calls [visit] with every collection or array type in [type] and its depth, as [nulls] walks; the type that ends the walk (null for a star projection) and its depth. */
    private fun walk(type: IrType, visit: (IrType, Int) -> Unit): Pair<IrType?, Int> {
        var t: IrType? = type
        var depth = 0
        while (t is IrSimpleType && depth < 63) {
            val nonNull = if (t.isMarkedNullable()) t.makeNotNull() else t
            val element = when {
                isMap(nonNull) -> 1
                isSliceView(nonNull) || isSet(nonNull) || isMutableList(nonNull) || fqName(nonNull) == "kotlin.Array" -> 0
                else -> break
            }
            visit(t, depth)
            t = ((nonNull as IrSimpleType).arguments.getOrNull(element) as? IrTypeProjection)?.type
            depth++
        }
        return t to depth
    }

    /** Arrays are Go slices (S1-06): `Array<T>` is `[]T` (`out T` of a `vararg` too), `IntArray` is `[]int`. */
    private fun arrayType(type: IrType): GoType? {
        val fq = fqName(type) ?: return null
        // P-503: the common supertype of the arrays (kotlin.ArraySource) is what an `if` of two different array types has; as `Any`
        if (fq == "kotlin.ArraySource") return GoType.Named(null, "any")
        if (!Builtins.isArrayClass(fq)) return null
        val elem: GoType? = if (fq == "kotlin.Array") ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type?.let(::element)
        else mapFq(fq.removeSuffix("Array"))
        return elem?.let { GoType.Slice(it) }
    }

    fun mapFq(fq: String): GoType? = PRIMITIVES[fq]?.let { GoType.Named(null, it) } ?: when {
        fq == UNIT_RESULT -> GoType.Struct()
        // S2-07: the text buffer is a `*strings.Builder`
        fq == "kotlin.text.StringBuilder" -> GoType.Pointer(goPackageType("strings", "Builder"))
        // P-333: the byte buffer is the Go `*rt.ByteBuilder` (rt/bytebuilder.go)
        fq == "kotlin.text.ByteBuilder" -> GoType.Pointer(GoType.Named("rt", "ByteBuilder"))
        // P-503: `Random` is the Go `*rt.Random` (rt/random.go)
        fq == RANDOM -> GoType.Pointer(GoType.Named("rt", "Random"))
        // P-515 (ADR-0062): `Regex` and what it gives are types of rt/regex; the groups and `destructured` of a match are the match
        fq in REGEX_TYPES -> GoType.Pointer(GoType.Named(regexQualifier(), REGEX_TYPES.getValue(fq)))
        // S5-05: `gokotlin.sync.WaitGroup` is the Go `*sync.WaitGroup`
        fq == "gokotlin.sync.WaitGroup" -> GoType.Pointer(goPackageType("sync", "WaitGroup"))
        // P-27: a `CoroutineScope` is the Go `*rt.Scope` (stdlib/src/kotlinx/coroutines/Coroutines.kt)
        fq == "kotlinx.coroutines.CoroutineScope" -> GoType.Pointer(GoType.Named("rt", "Scope"))
        // P-29: a `CoroutineContext` (a dispatcher, `NonCancellable` too) is the Go `context.Context`
        fq in COROUTINE_CONTEXTS -> contextType()
        // P-32: a `Mutex` is the Go `*sync.Mutex` (stdlib/src/kotlinx/coroutines/sync/Mutex.kt)
        fq == "kotlinx.coroutines.sync.Mutex" -> GoType.Pointer(goPackageType("sync", "Mutex"))
        else -> null
    }

    fun describe(type: IrType): String = (type as? IrSimpleType)?.let { t -> t.classFqName?.asString()?.plus(if (t.isMarkedNullable()) "?" else "") } ?: typeParameter(type)?.let { it.name.asString() + if (type.isMarkedNullable()) "?" else "" } ?: type.toString()
}
