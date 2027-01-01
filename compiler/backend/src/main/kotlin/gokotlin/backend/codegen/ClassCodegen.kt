package gokotlin.backend.codegen

import gokotlin.backend.lower.CalleeAnswers
import gokotlin.backend.lower.Effects
import gokotlin.backend.lower.NestedClasses
import gokotlin.backend.lower.cannotComplete
import gokotlin.backend.lower.isDefault
import gokotlin.backend.lower.companionStartedIn
import gokotlin.backend.lower.noticedCompanion
import gokotlin.backend.lower.startIsSeen
import gokotlin.backend.lower.startedSuperclass
import gokotlin.goast.*
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.superTypes
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.types.makeNotNull

/** The arguments of a Go call: [ellipsis] marks a trailing `xs...`. */
class GoArgs(val args: List<GoExpr>, val ellipsis: Boolean)

/** What [ClassCodegen] needs from the generator of one file (IrToGo's `FileGen`): positions, diagnostics and the generation of bodies. */
interface ClassHost {
    fun pos(e: IrElement): SourcePos?

    /** The doc comment of [d] (its KDoc, P-247; for the getter of a property the property's), empty without one. */
    fun doc(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): List<String> = emptyList()
    fun unsupported(e: IrElement, what: String)

    /** P-879: a Go `init()` sets the package variable of [p] ([StartOrder]). */
    fun setsInInit(p: IrProperty): Boolean
    /** P-879: the variable [name] of such a property, and the `init()` that gives it the [value]. */
    fun setInInit(p: IrProperty, name: String, type: GoType, value: GoExpr, decls: MutableList<GoDecl>)

    /** P-704: `a.equals(b)` when it must reach an `equals` of the program for a null [b]; null (no diagnostic) for any other pair. */
    fun equalsWithNull(a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr?

    /** A diagnostic that is not about an unsupported construct (the message is as it is, at the position of [e]). */
    fun problem(e: IrElement, what: String)

    /** A warning at the position of [e]: the build goes on. */
    fun warn(e: IrElement, what: String)
    fun goType(e: IrElement, t: IrType): GoType?

    /** P-654: the function of another Go package that starts the lazy companion [comp] (`store.StartLCompanion`) for [at], which that package then has; null after a diagnostic. */
    fun companionStart(comp: IrClass, at: IrElement): String?

    /** P-348: the Go type of the declaration [d] (a field, parameter, local or the result of a function): `rt.Opt[X]` for a nullable struct value where it is one ([gokotlin.backend.TypeMapper.optField] ...), else [goType] of its type. */
    fun declType(e: IrElement, d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): GoType?

    /** P-308: [g] is a slice that the expression itself makes, which nobody else holds. */
    fun newSlice(g: GoExpr): Boolean

    /** P-380 (ADR-0056): true for the store of a fixed-size table's zero value (`trig = BooleanArray(256)`), which has no Go: the struct is allocated zeroed. */
    fun fixedZeroStore(s: IrSetField): Boolean = false

    /** P-348: [e] stored into the declaration [d] (a field, parameter, local or result): [exprAs] of its type, converted to `rt.Opt[X]` where [declType] is one. */
    fun exprInto(e: IrExpression, d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): GoExpr?

    /** P-481: the reads of the properties that the generated `equals` [f] of a data class compares; null for any other function. */
    fun equalsParts(f: IrFunction): List<GoExpr>? = null

    /** P-348: the function value [fn] of [target] as the Go func type of a Kotlin function type: an adapter where [target] has `rt.Opt[X]` in its signature ([declType]), else [fn]. */
    fun optAdapter(target: IrFunction, fn: GoExpr, at: IrElement, receiver: GoType? = null): GoExpr? = fn
    fun signature(f: IrFunction, results: List<Param>? = null): Signature

    /** P-696: true when the Go of [f], which has no result in Kotlin, has the result `struct{}` ([UnitMembers]). */
    fun givesUnit(f: IrFunction): Boolean

    /** P-784: the interfaces of the program that are never used as a type ([gokotlin.backend.lower.InterfaceUses]). */
    val unusedInterfaces: Set<IrClass> get() = emptySet()

    /** The number of Go results of the body of the `@Throws` function [callee] (without the wrapper's `error`): 0, 1, or the values of its pair results (P-363). */
    fun throwsResults(callee: IrSimpleFunction): Int

    /**
     * P-349: the Go results of [f] when it has pair results ([gokotlin.backend.PairResults]): one per component of [components] (default: those of its root as its
     * class sees them, [gokotlin.backend.PairResults.componentTypes]) and the trailing `bool` of the `ok` form; null for any other function (and after a diagnostic).
     */
    fun pairResultParams(f: IrFunction, components: List<IrType>? = null): List<Param>? = null

    /** P-374: the Go results `(X, bool)` of [f] when its `X?` result has them ([gokotlin.backend.OptResults]), [value] the `X` as its class sees it (default: its own); null for any other function. */
    fun optResultParams(f: IrFunction, value: IrType? = null): List<Param>? = null

    /** P-487: the read [field] of a property's field as the result of its getter [getter]: `rt.OptBox(field)` where the getter overrides a `T?` ([TypeMapper.optOverride]), else itself. */
    fun optOverrideOf(getter: IrFunction, field: GoExpr): GoExpr = field

    /** P-487: the parameter [v] of a setter, declared by [p], as the value of the field: `v.Ptr()` where the setter overrides that of a `T?`, else itself. */
    fun optOverrideValue(p: IrValueParameter, v: GoExpr): GoExpr = v

    /** P-349: the Go expression of the call [c] of a function with pair results as the Go call itself (its several values), not the pair that [expr] makes of it. */
    fun rawPairCall(c: IrCall): GoExpr? = null

    /**
     * P-246: [sig] (the [signature] of [f]) as the Go function that has [f]'s body declares it: with a named result when the body ends in a `try` whose
     * catch handler, deferred by the function itself, sets the result. Only the declaration of the body may use it ([functionBody] relies on it); an
     * interface method, a wrapper or a function type keep [sig].
     */
    fun bodySignature(f: IrFunction, sig: Signature): Signature = sig
    fun functionBody(f: IrFunction, body: IrBlockBody): Block

    /** P-325 (MK-17): the statement that makes the `vararg` parameter of [f] non-nil on entry (`if xs == nil { xs = []int{} }`) when its body needs it ([EmptyVarargs]) or [always]; else none. */
    fun varargEntry(f: IrFunction, always: Boolean = false): List<GoStmt>

    /** A property of a companion object as a package-level variable or constant (`const val` is a Go `const`), S3-03. */
    fun packageProperty(p: IrProperty, decls: MutableList<GoDecl>)

    /**
     * Runs [block] in the function context of [f] (return target, loop labels, reads), so that [statement] and [expr] can be used in it. [body] is the IR that [block]
     * prints, which the analyses of the function (the reads of its locals, their names) see: [f]'s body, or the copies made of parts of it (P-359: an enum table holds a
     * copy of an argument with the parameters replaced, whose locals are not those of [f]'s body).
     */
    fun <T> inFunction(f: IrFunction, body: IrElement, block: () -> T): T
    fun statement(e: IrElement, out: MutableList<GoStmt>)
    fun expr(e: IrExpression): GoExpr?
    fun exprAs(e: IrExpression, expected: IrType?): GoExpr?

    /** P-765: true when [g], the Go of [e] where the type [declared] is expected, has another Go type: Go would infer that one for a variable or a type argument. */
    fun hasOwnGoType(e: IrExpression, g: GoExpr, declared: IrType): Boolean

    /** The spread `*arr` [e] as a Go slice of the vararg element type [elem]: the array itself, or a copy of it where the Go element types differ (P-224); null after a diagnostic. */
    fun spreadAs(e: IrExpression, elem: IrType): GoExpr?

    /** The local qualifier of the Go package [path] in this file (the import is added). */
    /** The local qualifier of the Go package [path]; [packageName] is its package clause name when the import path does not suggest it (P-103). */
    fun importPkg(path: String, packageName: String? = null): String

    /** The Go expression of the call [c] of the Go binding method [stubFn] with the arguments of [c] (a Go method that a Kotlin type inherits without a Kotlin name, P-334). */
    fun stubCall(c: IrCall, stubFn: IrSimpleFunction): GoExpr?

    /**
     * P-287: the lambda [f] as the Go func literal of a Go func type whose `error` parameters ([params] `error`, else `""`) and single `error` result ([result] `error`, else `""`)
     * Kotlin has as `GoError?`: `func(path string, d fs.DirEntry, err error) error`. A read of such a parameter is `rt.WrapError(err)`, a `return v` is `return rt.ErrorOf(v)`, and an
     * exception that the body throws is the returned error (`defer rt.Caught(&result)`, only when the body can throw). P-314: [result] `thrown` is the Go results `(T, error)`
     * of a lambda that returns the `T`: `return v` is `return v, nil`, a thrown exception the error, a `GoError` its Go error (`defer rt.CaughtValue(&err)`, the value result `_`). Null after a diagnostic.
     */
    fun goFuncLit(f: IrSimpleFunction, params: List<String>, result: String): FuncLit?

    /** The Go expression that reads the local or parameter [d] at [at] in the function being generated (IrToGo's `local`). */
    fun valueRead(at: IrElement, d: IrValueDeclaration): GoExpr?

    /** P-246: the Go value that an error check set for the Go call [e] while its statement is generated, or null. */
    fun preset(e: IrExpression): GoExpr? = null

    /** P-304: the Go call whose func value the local [d] holds as Go's value (`GoCalls.goFuncLocalsOf`), or null for any other local. */
    fun goFuncLocal(d: IrValueDeclaration): IrCall? = null

    /** The Go variable of the local function [f] at [at] (a Go func value, S3-26). */
    fun localFunctionRead(at: IrElement, f: IrSimpleFunction): GoExpr?

    /** The Go arguments of a call of [callee] (positional, defaults already filled in by `DefaultArgsLowering`, a trailing `vararg` as a Go variadic, another one as a slice, P-428). */
    fun callArgs(c: IrFunctionAccessExpression, callee: IrFunction, p: SourcePos?): GoArgs?

    /**
     * The explicit Go type arguments of the call [c] of the generic [callee] (S3-13, ADR-0003): [tparams] are instantiated by the Kotlin types
     * [targs]. Empty when Go infers every one of them from the arguments [args] (and the receiver [receiver] of a lifted member, the first Go argument);
     * null after a diagnostic (a type argument that has no Go type, or one that a nullable `T` of the callee cannot take).
     */
    fun typeArguments(c: IrFunctionAccessExpression, callee: IrFunction, tparams: List<IrTypeParameter>, targs: List<IrType>, args: GoArgs, receiver: Pair<IrExpression, GoExpr>? = null): List<GoType>?

    /**
     * P-786: the explicit Go type arguments of the call of `init<Base>` that [c] is, whose first Go argument is the embedded base (`&c.CellBase`, a `*CellBase[any]`). Go infers every type
     * argument from it, so they are empty but where an argument of [args] contradicts it (`initCell[any](&c.CellBase, k)` of `class AnyCell(k: String) : Cell<Any>(k)`); null after a diagnostic.
     */
    fun baseTypeArguments(c: IrDelegatingConstructorCall, args: GoArgs): List<GoType>?
}

/**
 * Final classes (S3-01, spec 04-type-system.md#final-class-s3-01): a class is a Go struct, a reference to it is `*T` (D11, never copied).
 *
 * ```go
 * type Point struct { X int; Y int }
 * func NewPoint(x int, y int) *Point { return &Point{X: x, Y: y} }
 * func (p *Point) Len() int { return p.X + p.Y }
 * ```
 *
 * - every constructor is a function `NewX(...) *X` that allocates `&X{}` (the leading plain field stores are the literal) and runs the
 *   statements `ClassLowering` put there: property initialisers and `init` blocks in declaration order, then the constructor body;
 *   a secondary constructor that delegates with `this(...)` calls the other constructor function and goes on with its own body;
 * - a property is the field `X` (exported by D22), a property with a custom accessor keeps the field as the unexported `x_` and the accessors
 *   are the methods `X()` / `SetX(v)`; a default accessor is no method at all: reading is the selector, writing the assignment;
 * - members get no `String()` / `Equals` unless the class declares them (S3-12); what a class inherits from `Any` is not callable yet.
 *
 * Names come from [GoNaming] (case by visibility, escapes, overload mangling); the receiver is the first letter of the class, and no local of a
 * body is called like it ([GoNaming.receiver]).
 */
class ClassCodegen(private val host: ClassHost, private val names: GoNaming) {
    /** The inline functions that some call or `::f` still names (IrToGo): only those need a Go function. */
    var referencedInline: Set<org.jetbrains.kotlin.ir.symbols.IrSymbol> = emptySet()

    private val generics = Generics(host, names)

    /** P-419: the ByteArray fields that are a Go `[]byte` (a public property of a class with struct tags). */
    val taggedBytes = TaggedBytes(names)
    private val interfaces = GoInterfaces(host, ::selfRead)

    /** The methods that Go calls on the class being declared, for the members that implement a Go interface (S5-08): after the members, before the assertions. */
    private val wrappers = ArrayList<GoDecl>()

    /** The generic final classes whose star projection the program uses (Q113): each gets the erased interface `BoxAny` and the methods that implement it. */
    var erasedClasses: Set<IrClass> = emptySet()

    /** The data classes that are the key of a `Map` / `Set` somewhere in the program: each gets its key struct (P-18, ADR-0024). */
    var keyClasses: Set<IrClass> = emptySet()

    /** P-387 (Q888): the open classes whose private property the program reaches through another instance ([BaseReads.scan]): each gets the base accessor ([GoNaming.baseAccessor]). */
    var baseReadClasses: Set<IrClass> = emptySet()

    /** P-401 (ADR-0057): the closed world of a `--prod` compile, whose one-implementation classes get direct calls ([closedReceiver]); null in every other compile. */
    var closedWorld: gokotlin.backend.ClosedWorld? = null

    /** The calls `other.counterBase()` made by [selector] (identity, lookups only): a read of the struct of a value, no side effect, so `x.counterBase().n` is one target. */
    private val baseCalls: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** P-387: true for a call of the base accessor that [selector] made (`other.counterBase()`): it returns the same struct pointer every time it is evaluated. */
    fun isBaseCall(e: GoExpr): Boolean = e in baseCalls

    /** The anonymous object whose declaration is being generated (S3-17): its members read its captured values through its fields. */
    private var frame: IrClass? = null

    /** True when [c] is a class of the user's code, whose members this codegen emits and calls. */
    fun isUserClass(c: IrClass): Boolean = names.type(c) != null || isEntryClass(c)

    /** True for the class of an enum entry with a body (`ADD { override fun apply... }`): its members are package functions of the enum (P-09, Q13). */
    private fun isEntryClass(c: IrClass): Boolean = enumOfEntry(c)?.let { names.type(it) != null } == true

    /** The enum class that the entry class [c] belongs to; null for any other class. */
    private fun enumOfEntry(c: IrClass?): IrClass? = if (c?.kind == ClassKind.ENUM_ENTRY) (c.parent as? IrEnumEntry)?.parent as? IrClass ?: (c.parent as? IrClass) else null

    fun isMember(f: IrFunction): Boolean = (f.parent as? IrClass)?.let(::isUserClass) == true

    // ------------------------------------------------------------ declarations

    /** Appends the Go declarations of [c]; a class that cannot be generated is reported (and nothing is emitted for it). */
    fun declare(c: IrClass, decls: MutableList<GoDecl>) {
        val saved = frame
        frame = c.takeIf { names.anonymousObject(it) != null }
        try { declare0(c, decls) } finally { frame = saved }
    }

    private fun declare0(c: IrClass, decls: MutableList<GoDecl>) {
        if (c.kind == ClassKind.ANNOTATION_CLASS) return // an annotation (`@DslMarker`, S3-15) only informs the frontend: no Go form
        val typeName = names.type(c) ?: return
        wrappers.clear()
        names.anonymousObject(c)?.problem?.let { (at, what) -> host.unsupported(at, what); return }
        if (!supported(c)) return
        if (!memberTypesAgree(c)) return
        if (!implementsGoInterfaces(c)) return
        if (c.isValue) { declareValue(c, typeName, decls); return }
        if (c.kind == ClassKind.INTERFACE) { declareInterface(c, typeName, decls); return }
        if (c.kind == ClassKind.ENUM_CLASS) { declareEnum(c, typeName, decls); return }
        val virtual = TypeMapper.isOpenClass(c)
        val sup = superclass(c)
        val structName = if (virtual) names.baseType(c) ?: run { host.unsupported(c, "open class ${c.name} has no Go struct name"); return } else typeName
        val tps = if (c.typeParameters.isEmpty()) emptyList() else generics.typeParams(c, c) ?: return
        val self = GoType.Pointer(GoType.Named(null, structName, generics.selfArguments(c)))
        val recv = names.receiver(c)
        val fields = ArrayList<Field>()
        // the values an anonymous object captures are fields that its constructor sets (S3-17)
        for (d in names.anonymousObject(c)?.captures.orEmpty()) fields += Field(names.captureField(c, d) ?: return, captureType(c, d) ?: return)
        val ctors = ArrayList<GoDecl>()
        val members = ArrayList<GoDecl>()
        val vmethods = ArrayList<Method>() // the members of the interface of an open class (own, not inherited ones)
        var failed = false
        val classKeys = tagReader.classKeys(c) ?: run { failed = true; emptyList() }
        var tagged = 0
        // an open class is the pair of the struct (data, non-virtual part, `self`) and the interface of its virtual methods (ADR-0002)
        if (sup != null) fields += Field(null, QualifiedName.type(structName(sup) ?: run { host.unsupported(c, "superclass ${sup.name} has no Go struct name"); return }, superArguments(c, sup) ?: return))
        // a stdlib exception as the superclass: embed the struct of `rt` (ADR-0006)
        exceptionSuper(c)?.let { fields += Field(null, GoType.Named(host.importPkg(Templates.RT), TypeMapper.exceptionName(it)!! + "Base")) }
        if (virtual) fields += Field("self", GoType.Named(null, typeName, generics.selfArguments(c)))
        fun virtualMember(f: IrSimpleFunction) {
            if (!virtual || f.isFakeOverride) return
            val name = names.method(f) ?: return
            if (f.typeParameters.isEmpty()) vmethods += Method(name, host.signature(f), host.doc(f))
        }
        // an abstract generic member has no body that could report it (`method`): Go interface methods cannot be generic
        fun abstractMember(f: IrSimpleFunction) {
            if (f.typeParameters.isNotEmpty()) { host.unsupported(f, genericMember(f)); failed = true } else virtualMember(f)
        }
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                if (!d.isFakeOverride) {
                    if (d.isDelegated && d.backingField?.let { TypeMapper.isLazy(it.type) } != true) { host.unsupported(d, otherDelegate(d)); failed = true; continue }
                    if (names.isEmbedded(d)) {
                        embeddedField(c, d)?.let { fields += it } ?: run { failed = true }
                        continue
                    }
                    d.backingField?.let { f ->
                        val name = names.field(d)
                        val type = host.declType(d, f) // P-348: a `Segment?` property is an `rt.Opt[Segment]` field
                        // P-247: the KDoc of a property is on its field, or on its getter when it has accessor methods
                        if (name == null || type == null) failed = true else fields += Field(name, type, goTag(d, name, classKeys).also { if (it != null) tagged++; if (it != null) jsonNullWarning(d, f.type, type, classKeys) }, if (names.hasAccessorMethods(d)) emptyList() else host.doc(d))
                        names.lateinitFlag(d)?.let { fields += Field(it, GoType.Named(null, "bool")) }
                    }
                }
                for (a in listOfNotNull(d.getter, d.setter)) {
                    if (a.modality == Modality.ABSTRACT && !a.isFakeOverride) { abstractMember(a); continue } // abstract: only in the interface
                    val decl = when {
                        a.isFakeOverride -> forwarder(c, a, recv, self)
                        a.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR -> method(c, a, recv, self, tps)
                        names.hasAccessorMethods(d) -> accessor(d, a, recv, self)
                        else -> continue
                    }
                    virtualMember(a)
                    if (decl != null) members += decl else if (!a.isFakeOverride || defaultTarget(a) != null) failed = true
                }
            }
            is IrConstructor -> if (!constructor(c, d, typeName, recv, ctors, tps)) failed = true
            // the delegate of `I by b` is a field of its own (S3-16): the methods of I are forwarded to it by the IR bodies (DELEGATED_MEMBER)
            is IrField -> if (d.origin == IrDeclarationOrigin.DELEGATE) {
                val type = host.goType(d, d.type)
                if (type == null) failed = true else fields += Field(delegateField(d), type)
            }
            is IrSimpleFunction -> {
                if (d.modality == Modality.ABSTRACT && !d.isFakeOverride) { abstractMember(d); continue }
                if (inlineOnly(c, d)) continue
                val decl = if (d.isFakeOverride) forwarder(c, d, recv, self) else method(c, d, recv, self, tps)
                virtualMember(d)
                if (decl != null) members += decl else if (!d.isFakeOverride || defaultTarget(d) != null) failed = true
                // P-481: Kotlin's `Box<Int>` and `Box<Any>` are one class, whose equals compares the properties
                if (decl != null && tps.isNotEmpty()) host.equalsParts(d)?.let { parts ->
                    val at = host.pos(d)
                    val anys = GoType.Slice(GoType.Named(null, "any"))
                    members += FuncDecl(Receiver(recv, self), names.partsMethod(c), sig = Signature(emptyList(), listOf(Param(null, anys))), body = Block(listOf(Return(listOf(CompositeLit(anys, parts, at)), at)), at), pos = at)
                }
            }
            else -> {}
        }
        if (failed) return
        if (classKeys.isNotEmpty() && tagged == 0) host.warn(c, "@GoTags on class ${c.name} has no effect: it has no public property that is a field")
        // the erased interface of a star-projected class (Q113): its methods are on the struct, and on the interface of an open class, which is what a value of it holds
        val erasedDecls = ArrayList<GoDecl>()
        if (c in erasedClasses) {
            erasedInterface(c, typeName, recv, self, erasedDecls)
            // the marker is the interface's own already (below)
            if (virtual) for (d in erasedDecls) if (d is TypeDecl) (d.type as? GoType.Interface)?.let { vmethods += it.methods.filter { m -> m.name != names.marker(c) } }
        }
        if (virtual) {
            // a Go interface of the supertypes is embedded: a value of the open class is one (its `Write` is on the struct, P-46)
            val embeds = c.superTypes.mapNotNull { t -> (TypeMapper.userClass(t)?.takeIf { it.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(it) } ?: TypeMapper.exceptionClass(t) ?: TypeMapper.goClass(t)?.takeIf { GoStub.isInterface(it) })?.let { host.goType(c, t) ?: return } } +
                // P-209: `abstract class Shapes : Iterable<Shape>` that leaves `iterator()` to its subclasses: the interface has the method all the same
                (if (c.declarations.none { it is IrSimpleFunction && names.method(it) == null && StdlibMembers.inheritedIteratorName(it) != null }) emptyList()
                else c.superTypes.filter { TypeMapper.isIterable(it) || TypeMapper.isIterator(it) }.map { t -> host.goType(c, t) ?: return }) +
                rtSupertypes(c).map { t -> host.goType(c, t) ?: return }
            val marker = names.marker(c)
            // P-387 (Q888): `counterBase() *CounterBase`, the struct of a value of the interface, when a private property of the class is reached through another instance
            val base = if (c in baseReadClasses) Method(names.baseAccessor(c), Signature(emptyList(), listOf(Param(null, self)))) else null
            decls += TypeDecl(typeName, tparams = tps, type = GoType.Interface(listOfNotNull(Method(marker, Signature()), base) + vmethods, embeds), pos = host.pos(c), doc = host.doc(c))
            decls += TypeDecl(structName, tparams = tps, type = GoType.Struct(fields), pos = host.pos(c))
            decls += ctors
            decls += FuncDecl(Receiver(recv, self), marker, sig = Signature(), body = Block(emptyList(), host.pos(c)), pos = host.pos(c))
            if (base != null) decls += FuncDecl(Receiver(recv, self), base.name, sig = base.sig, body = Block(listOf(Return(listOf(Ident(recv, host.pos(c))), host.pos(c))), host.pos(c)), pos = host.pos(c))
            selfDecls(c, tps, recv, self, structName, typeName)?.let { decls += it }
        } else {
            // P-728: Go has one address for every value of size zero, so two instances of a class without fields would be one object (an `object` is one)
            if (c.kind == ClassKind.CLASS && fields.isEmpty()) fields += Field("_", GoType.Named(null, "byte"), doc = listOf("Gives every instance an address of its own."))
            // the name the user sees of an object is its value: the KDoc is there ([objectInstance])
            decls += TypeDecl(typeName, tparams = tps, type = GoType.Struct(fields), pos = host.pos(c), doc = if (c.kind == ClassKind.OBJECT) emptyList() else host.doc(c))
            decls += ctors
        }
        decls += members
        decls += wrappers.toList()
        wrappers.clear()
        decls += erasedDecls
        if (c in keyClasses) keyStruct(c, recv, self, decls)
        registerClassName(c, structName, decls)
        // `var _ io.Writer = (*Upper)(nil)`: Go checks that the method set is the interface's (S5-08)
        // for an open class, its subclasses and the implementers of a Kotlin interface that extends a Go one too (P-46); an abstract class has no complete method set
        if (c.modality != Modality.ABSTRACT) for (go in GoImplements.reachableTypes(c, viaSuperclass = true)) {
            val check = Conversion(self, Ident("nil", host.pos(c)), host.pos(c))
            val type = host.goType(c, go) ?: return
            // P-115: a package level variable cannot name a type parameter: the assertion of a generic class is a function that is never called, `func _[T any]() { var _ I[T] = (*C[T])(nil) }`
            decls += if (tps.isEmpty()) VarDecl("_", type, check, host.pos(c))
            else FuncDecl(null, "_", tparams = tps, body = Block(listOf(VarStmt("_", type, check, host.pos(c))), host.pos(c)), pos = host.pos(c))
        }
        if (isException(c)) decls += FuncDecl(Receiver(recv, self), "Kind", sig = Signature(emptyList(), listOf(Param(null, GoType.Named(null, "string")))),
            body = Block(listOf(Return(listOf(BasicLit.string(c.name.asString(), host.pos(c))), host.pos(c))), host.pos(c)), pos = host.pos(c))
        decls += interfaceMarkers(c, recv, self)
        if (c.kind == ClassKind.OBJECT) objectInstance(c, typeName, decls)
        for (comp in c.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) declareCompanion(c, comp, decls)
    }

    /**
     * The key struct of a data class that is a key of a `Map` / `Set` (P-18, ADR-0024): the fields of its primary constructor as a Go value struct, which
     * Go compares by value like the generated `equals`; `AsKey` and `AsValue` convert, and `String` / `HashCode` let `rt.ToString` and `rt.HashCode` print
     * and hash a key as the data class. A field that is a data class is its key struct in turn.
     *
     * ```go
     * type PKey struct { X int; Y int }
     * func (p *P) AsKey() PKey { return PKey{X: p.X, Y: p.Y} }
     * func (k PKey) AsValue() *P { return NewP(k.X, k.Y) }
     * func (k PKey) String() string { return k.AsValue().String() }
     * func (k PKey) HashCode() int { return k.AsValue().HashCode() }
     * ```
     */
    private fun keyStruct(c: IrClass, recv: String, self: GoType, decls: MutableList<GoDecl>) {
        val keyName = names.keyType(c) ?: return
        val at = host.pos(c)
        val ctor = c.primaryConstructor ?: return
        val newFn = names.constructor(ctor) ?: return
        val props = ctor.parameters.map { param -> c.declarations.filterIsInstance<IrProperty>().firstOrNull { it.name == param.name && it.backingField != null } ?: return }
        val keyType = GoType.Named(null, keyName)
        val fields = ArrayList<Field>()
        val toKey = ArrayList<GoExpr>()
        val fromKey = ArrayList<GoExpr>()
        val p = Ident(recv, at)
        val k = Ident(if (recv == "k") "k_" else "k", at)
        for (prop in props) {
            val name = names.field(prop) ?: return
            val nested = MapKeys.dataKey(prop.backingField!!.type)
            if (nested != null) {
                fields += Field(name, QualifiedName.type(names.keyType(nested) ?: return))
                toKey += Call(Selector(Selector(p, name, at), MapKeys.TO_KEY, at), pos = at)
                fromKey += Call(Selector(Selector(k, name, at), MapKeys.FROM_KEY, at), pos = at)
            } else {
                fields += Field(name, host.declType(prop, prop.backingField!!) ?: return)
                toKey += Selector(p, name, at)
                fromKey += Selector(k, name, at)
            }
        }
        val string = GoType.Named(null, "string")
        val int = GoType.Named(null, "int")
        fun method(name: String, result: GoType, value: GoExpr) =
            FuncDecl(Receiver(k.name, keyType), name, sig = Signature(emptyList(), listOf(Param(null, result))), body = Block(listOf(Return(listOf(value), at)), at), pos = at)
        decls += TypeDecl(keyName, type = GoType.Struct(fields), pos = at)
        decls += FuncDecl(Receiver(recv, self), MapKeys.TO_KEY, sig = Signature(emptyList(), listOf(Param(null, keyType))),
            body = Block(listOf(Return(listOf(CompositeLit(keyType, props.indices.map { KeyValue(Ident(fields[it].name!!, at), toKey[it], at, field = true) }, at)), at)), at), pos = at)
        decls += method(MapKeys.FROM_KEY, self, Call(QualifiedName.expr(newFn, at), fromKey, pos = at))
        decls += method("String", string, Call(Selector(Call(Selector(k, MapKeys.FROM_KEY, at), pos = at), "String", at), pos = at))
        decls += method("HashCode", int, Call(Selector(Call(Selector(k, MapKeys.FROM_KEY, at), pos = at), "HashCode", at), pos = at))
    }

    /**
     * `func init() { rt.RegisterClassName(new(AnimalBase), "Animal") }` (Q194): `rt.ToString` of an instance without `toString` prints `ClassName@hash`, and
     * the Go struct of an open class (`AnimalBase`), an object (`counter`) or a lifted nested class (`BoxItem`) is not named like the Kotlin class. Only a class
     * whose struct has another name is registered, so the common class costs nothing; a generic class or an anonymous object prints its Go name.
     */
    private fun registerClassName(c: IrClass, structName: String, decls: MutableList<GoDecl>) {
        if (c.typeParameters.isNotEmpty() || names.anonymousObject(c) != null || structName == c.name.asString() || (hasToString(c) && (isException(c) || !printsIdentity(c)))) return
        val at = host.pos(c)
        val register = Call(Selector(Ident(host.importPkg(Templates.RT)), "RegisterClassName"), listOf(Call(Ident("new"), listOf(Ident(structName)), pos = at), BasicLit.string(c.name.asString(), at)), pos = at)
        decls += FuncDecl(null, "init", sig = Signature(), body = Block(listOf(ExprStmt(register, at)), at), pos = at)
    }

    /**
     * The marker methods of the interfaces that [c] implements: `func (n *Num) isExpr() {}` of a sealed interface (S3-07), `func (d *Dog) IsNamed_() {}` of any
     * other (P-354, Q834: Go's type assertion is structural, the marker makes `x is Named` Kotlin's nominal test). Every interface of the program reached through
     * the supertypes of [c] gets one, except those that the superclass of [c] already provides (its struct has the method, and [c] embeds it).
     */
    private fun interfaceMarkers(c: IrClass, recv: String, self: GoType): List<GoDecl> {
        val inherited = superclass(c)?.let { names.markedInterfaces(it) }.orEmpty()
        val at = host.pos(c)
        return names.markedInterfaces(c).filter { it !in inherited }.map { s ->
            FuncDecl(Receiver(recv, self), names.marker(s), sig = Signature(), body = Block(emptyList(), at), pos = at)
        }
    }

    /** The Go field of the delegate of `I by b` (S3-16): the lower-case interface name with `_` (`base_` for `Base`, which keeps it unexported). */
    private val tagReader by lazy { GoTagReader(host) }

    /**
     * The anonymous Go field of the `@GoEmbedded` property [p] of [c] (P-153, ADR-0046), or null after a diagnostic: the type is a struct (a final class of the program or a Go struct of a binding),
     * the property is public with default accessors and no tag, and no Go name that the embedded struct promotes is also a name of [c] or of another embedded struct.
     */
    private fun embeddedField(c: IrClass, p: IrProperty): Field? {
        fun bad(why: String): Field? { host.problem(p, "@GoEmbedded on '${p.name}': $why"); return null }
        val f = p.backingField ?: return bad("it needs a property with a backing field")
        val cls = f.type.classOrNull?.takeIf { it.isBound }?.owner
        val user = TypeMapper.userClass(f.type)
        val struct = when {
            user != null -> user.kind == ClassKind.CLASS && !TypeMapper.isOpenClass(user) && !user.isValue
            cls != null && GoStub.isStubClass(cls) -> !GoStub.isInterface(cls) && !GoStub.isValue(cls)
            else -> false
        }
        if (!struct) return bad("the type must be a final class of the program or a Go struct, not ${if (user != null && TypeMapper.isOpenClass(user)) "an open, abstract or sealed class (it is two Go types)" else "an interface, enum, object, value class, collection or other type"}")
        if (p.visibility != DescriptorVisibilities.PUBLIC) return bad("the property must be public (an embedded field is exported with its type)")
        if (p.isDelegated || p.isLateinit || p.isFakeOverride || p.overriddenSymbols.isNotEmpty() || names.hasAccessorMethods(p) || p.getter?.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || (p.setter != null && p.setter!!.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR))
            return bad("the property must have the default accessors and implement no interface member (the Go field has no name of its own)")
        if (tagReader.hasOwn(p)) return bad("a struct tag on an embedded field stops the flattening (the field is no longer anonymous to encoding/json); drop the tag, the class-level @GoTags is not applied to it")
        val type = host.goType(p, f.type) ?: return null
        val own = names.embeddedField(p) ?: return bad("the Go name of the type is unknown")
        val taken = HashMap<String, String>() // a Go name of the struct of [c] -> what holds it
        for (d in c.declarations) when (d) {
            is IrProperty -> if (!d.isFakeOverride) {
                if (names.isEmbedded(d)) { if (d !== p) names.embeddedField(d)?.let { n -> if (n == own) return bad("another @GoEmbedded property ('${d.name}') has the same type: Go allows one embedded field per type") else taken.putIfAbsent(n, "the embedded field of '${d.name}'") } }
                else if (d.backingField != null) names.field(d)?.let { taken.putIfAbsent(it, "the property '${d.name}'") }
                for (a in listOfNotNull(d.getter, d.setter)) if (!(a.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !names.hasAccessorMethods(d))) names.method(a)?.let { taken.putIfAbsent(it, "the accessor of '${d.name}'") }
            }
            is IrSimpleFunction -> if (!d.isFakeOverride) names.method(d)?.let { taken.putIfAbsent(it, "the function '${d.name}'") }
            else -> {}
        }
        taken[own]?.let { return bad("the Go field name '$own' is also $it") }
        val promotes = promoted(f.type)
        for (n in promotes.keys.sorted()) taken[n]?.let { if (n != own && (it.startsWith("the property") || it.startsWith("the embedded"))) return bad("the embedded struct promotes '$n' ${promotes[n]}, which is also $it: the outer name would hide it (encoding/json drops one of them silently); rename one") }
        for (d in c.declarations) if (d is IrProperty && d !== p && names.isEmbedded(d) && !d.isFakeOverride) {
            val other = promoted(d.backingField?.type ?: continue)
            for (n in promotes.keys.sorted()) if (n in other) return bad("the embedded struct and the one of '${d.name}' both promote '$n' at the same depth: Go makes it ambiguous (encoding/json drops both)")
        }
        return Field(null, type)
    }

    /** The exported Go field names that embedding a value of [type] promotes, each with a description (its own fields, and those of what it embeds itself; a promoted method that an outer method shadows is legal Go and Kotlin does not see it); empty for a Go struct (its names are not checked). */
    private fun promoted(type: IrType): Map<String, String> {
        val c = TypeMapper.userClass(type) ?: return emptyMap()
        val out = HashMap<String, String>()
        for (d in c.declarations) when (d) {
            is IrProperty -> if (!d.isFakeOverride) {
                if (names.isEmbedded(d)) { names.embeddedField(d)?.let { out.putIfAbsent(it, "(the embedded field ${c.name}.${d.name})") }; d.backingField?.type?.let { t -> for ((k, v) in promoted(t)) out.putIfAbsent(k, v) } }
                else if (d.backingField != null) names.field(d)?.let { out.putIfAbsent(it, "(the property ${c.name}.${d.name})") }
            }
            else -> {}
        }
        out.keys.removeAll { !it.first().isUpperCase() }
        return out
    }

    /**
     * The struct tag of the field [field] of [p] (S5-09, P-20, ADR-0016): the tag annotations of the property over the class-level [classKeys].
     * A tag on a field that is not exported (not public: `encoding/json` ignores it, `go vet` rejects it) is a warning and is not written; the
     * class-level keys silently skip such a field.
     */
    private fun goTag(p: IrProperty, field: String, classKeys: List<KeySpec>): String? {
        if (!field.first().isUpperCase()) {
            if (tagReader.hasOwn(p)) host.warn(p, "@GoTag on '${p.name}' is ignored: the field '$field' is not exported (only a public property is), so the tag is not written")
            return null
        }
        return tagReader.tag(p, classKeys)
    }

    /**
     * P-319 (RW-09): a non-null property of a class of the program, in a class that is tagged for `json`, is a Go pointer; `encoding/json` sets it to nil for a
     * `null` in the input, and the first use is a nil dereference. Only a `var` warns (a decode target has `var` properties; a `val` is the mark of an encode-only class): `T?` or `val` silences it.
     */
    private fun jsonNullWarning(p: IrProperty, kotlinType: IrType, goType: GoType, classKeys: List<KeySpec>) {
        if (!p.isVar || classKeys.none { it.key == "json" && !it.skip } || goType !is GoType.Pointer) return
        if (kotlinType !is IrSimpleType || kotlinType.isMarkedNullable() || TypeMapper.userClass(kotlinType) == null) return
        host.warn(p, "property ${p.name} of a class tagged for json has the non-null type ${kotlinType.classFqName?.shortName()}, a Go pointer: a `null` in the JSON input makes it nil and the first use fails with a nil dereference; declare it `${kotlinType.classFqName?.shortName()}?` if the input may hold null, or a `val` if the class is only encoded")
    }

    private fun delegateField(f: IrField): String = (f.type.classOrNull?.owner?.name?.asString() ?: "delegate").lowercase() + "_"

    /** The stdlib exception class that [c] extends directly (`class AppEx : Exception()`, P-727: `object Err : Exception()`), or null. */
    private fun exceptionSuper(c: IrClass): IrClass? =
        if (c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT) null else c.superTypes.firstNotNullOfOrNull { TypeMapper.exceptionClass(it) }

    /** True when [c] is an exception class of the user's code: its chain of superclasses ends in a stdlib exception (S4-01, ADR-0006). */
    private fun isException(c: IrClass): Boolean = exceptionSuper(c) != null || superclass(c)?.let(::isException) == true

    /** The user class [c] extends, or null. */
    private fun superclass(c: IrClass): IrClass? = TypeMapper.superclass(c)?.takeIf(::isUserClass)

    /** The Go struct that holds the data of [c]: `ShapeBase` for an open class, the class itself otherwise. */
    private fun structName(c: IrClass): String? = if (TypeMapper.isOpenClass(c)) names.baseType(c) else names.type(c)

    /** The name of the field that embeds the struct of [c] in a subclass: `ShapeBase`, never package-qualified (the type of the field is, `shapes.ShapeBase`, P-41). */
    private fun embeddedField(c: IrClass): String? = structName(c)?.substringAfterLast('.')

    /**
     * The `self` of the open class [c] read through [recv]. An export build (several Go packages, or `--export-check`, P-41) reads it with the unexported method
     * `selfOrPanic()`, so that a Go type that embeds the base and never initialised it fails with a message naming the class instead of a nil dereference.
     */
    fun selfRead(c: IrClass, recv: GoExpr, p: SourcePos?): GoExpr =
        if (names.guardsSelf(c)) Call(Selector(recv, names.selfGuard, p), emptyList(), pos = p) else Selector(recv, "self", p)

    /**
     * What an export build adds to the struct of the open class [c] (P-41, ADR-0030 #8): `selfOrPanic()`, the read of `self` that names the class when a Go type
     * embedded the base and never initialised it, and, when the pieces are exported (several Go packages), the function `SetShapeSelf(s *ShapeBase, self Shape)`
     * that a class of another package calls to link the base to its most-derived value (`InitShape` is the constructor body).
     */
    private fun selfDecls(c: IrClass, tps: List<TypeParam>, recv: String, self: GoType, structName: String, typeName: String): List<GoDecl>? {
        if (!names.guardsSelf(c)) return null
        val p = host.pos(c)
        val selfType = GoType.Named(null, typeName, generics.selfArguments(c))
        val setter = names.selfSetter(c)
        val rt = Ident(host.importPkg(Templates.RT), p)
        val none = Ident("nil", p)
        val args = listOf(c.name.asString(), structName.substringAfterLast('.'), setter.orEmpty()).map { BasicLit.string(it, p) }
        val check = If(cond = Binary("==", Selector(Ident(recv, p), "self", p), none, p), then = Block(listOf(ExprStmt(Call(Ident("panic", p), listOf(Call(Selector(rt, "UninitializedBase", p), args, pos = p)), pos = p), p)), p), pos = p)
        val guard = FuncDecl(Receiver(recv, self), names.selfGuard, sig = Signature(emptyList(), listOf(Param(null, selfType))), body = Block(listOf(check, Return(listOf(Selector(Ident(recv, p), "self", p)), p)), p), pos = p)
        if (setter == null) return listOf(guard)
        val link = FuncDecl(null, setter, tparams = tps, sig = Signature(listOf(Param(recv, self), Param("self", selfType)), emptyList()), body = Block(listOf(Assign(listOf(Selector(Ident(recv, p), "self", p)), "=", listOf(Ident("self", p)), p)), p), pos = p)
        return listOf(guard, link)
    }

    /** The Go type arguments of the superclass [sup] of [c] as [c] names it (`class IntWrapper : Wrapper<Int>()` embeds `WrapperBase[int]`); null after a diagnostic. */
    private fun superArguments(c: IrClass, sup: IrClass): List<GoType>? =
        if (sup.typeParameters.isEmpty()) emptyList() else interfaceArguments(c.defaultType, sup, c)

    /** The classes with a `self` field in the chain of [c] (itself first when it is open, then the open superclasses), the most derived first. */
    private fun levels(c: IrClass): List<IrClass> {
        val out = ArrayList<IrClass>()
        var cur: IrClass? = c
        while (cur != null) { if (TypeMapper.isOpenClass(cur)) out += cur; cur = superclass(cur) }
        return out
    }

    // ------------------------------------------------------------ objects and companions (S3-03)

    /**
     * `object Counter { ... }` is a struct like a class (its members are its methods) and one value of it. With a constant initialiser
     * (nothing runs but stores) the value is the package variable `var Counter = newCounter()`. Otherwise the constructor must run on first
     * use (P-21, Q93, Q192): an unexported variable `counterValue`, a [ClassInit](rt) `counterClassInit` and the accessor `func Counter() *counter`
     * that runs the constructor once and returns the value. Every use of the object is [objectValue]. The constructor stores the new object in
     * `counterValue` before it runs the initialisers (see [plainConstructor]), so an initialiser that reads its own object gets the half-initialised
     * instance, as on the JVM, instead of waiting for itself; an initialiser that throws is `ExceptionInInitializerError`, then `NoClassDefFoundError`.
     *
     * ```go
     * var counterValue *counter
     * var counterClassInit = rt.ClassInit{Name: "Counter"}
     * func Counter() *counter { counterClassInit.Run(func() { newCounter() }); return counterValue }
     * ```
     */
    private fun objectInstance(c: IrClass, typeName: String, decls: MutableList<GoDecl>) {
        val at = host.pos(c)
        val global = names.objectGlobal(c) ?: return
        val ctor = c.declarations.filterIsInstance<IrConstructor>().singleOrNull() ?: run { host.unsupported(c, "object ${c.name} without one constructor"); return }
        val newFn = names.constructor(ctor) ?: run { host.unsupported(c, "constructor of object ${c.name} has no Go name"); return }
        if (objectHasConstInit(c)) {
            decls += VarDecl(global, init = Call(Ident(newFn), emptyList(), pos = at), pos = at, doc = host.doc(c))
            return
        }
        val ptr = GoType.Pointer(GoType.Named(null, typeName))
        val instance = names.objectInstance(c) ?: return
        val clinit = names.objectClassInit(c) ?: return
        decls += VarDecl(instance, type = ptr, pos = at)
        decls += VarDecl(clinit, init = classInitValue(c.name.asString(), at), pos = at)
        val runInit = ExprStmt(Call(Selector(Ident(clinit), "Run"), listOf(FuncLit(Signature(), Block(listOf(ExprStmt(Call(Ident(newFn), emptyList(), pos = at), at)), at), at)), pos = at), at)
        val body = Block(listOf(runInit, Return(listOf(Ident(instance)), at)), at)
        decls += FuncDecl(null, global, sig = Signature(emptyList(), listOf(Param(null, ptr))), body = body, pos = at, doc = host.doc(c))
    }

    /** `rt.ClassInit{Name: "Config"}`: the state of the initialisation of the class [name] (the name is in the message of `NoClassDefFoundError`). */
    private fun classInitValue(name: String, at: SourcePos?): GoExpr =
        CompositeLit(GoType.Named(host.importPkg(Templates.RT), "ClassInit"), listOf(KeyValue(Ident("Name"), BasicLit.string(name, at), at, field = true)), at)

    /** The Go value of a read of the object [e]: the package variable, or the accessor call of a lazy object. */
    fun objectValue(e: IrGetObjectValue): GoExpr? {
        val c = e.symbol.owner
        if (c.isCompanion) {
            val value = names.companionObject(c)
            if (value == null) { host.unsupported(e, "companion object of ${(c.parent as? IrClass)?.name} used as a value (only a companion that implements an interface is a value)"); return null }
            return QualifiedName.expr(value, host.pos(e))
        }
        // `NonCancellable` (ADR-0029, P-29) is the value `rt.NonCancellable`
        if (c.kotlinFqName.asString() == "kotlinx.coroutines.NonCancellable") return Selector(Ident(host.importPkg(Templates.RT)), "NonCancellable", host.pos(e))
        if (!isUserClass(c)) { host.unsupported(e, "object ${c.name} outside of the user's code or not generated"); return null }
        val p = host.pos(e)
        val global = names.objectGlobal(c) ?: run { host.unsupported(e, "object ${c.name} has no Go name"); return null }
        return if (names.objectInstance(c) == null) QualifiedName.expr(global, p) else Call(QualifiedName.expr(global, p), emptyList(), pos = p)
    }

    /** P-680: the object [e] as a statement, an unread argument or `Registry` on its own line: what its first use runs, or nothing. */
    fun objectStatement(e: IrGetObjectValue): GoStmt? {
        val c = e.symbol.owner
        val p = host.pos(e)
        // an object of the library (`Unit` first of all) has nothing to run
        if (!c.isCompanion && !isUserClass(c)) return null
        if (c.isCompanion) return companionTrigger(if (names.lazyCompanion(c)) c else startedSuperclass(c.parent as? IrClass) ?: return null, e)
        if (names.objectInstance(c) == null) return null
        return objectValue(e)?.let { if (it is Call) ExprStmt(it, p) else null }
    }

    /**
     * The members of a companion object are package-level declarations named `<Class><Member>` (`POrigin`, `PMax`): functions are
     * functions with their own bodies, a property with its backing field is a variable (a `const val` a Go `const`). The receiver of a call
     * of such a member is dropped by the caller (IrToGo sees the companion as a function's dispatch receiver, see `Builtins.classify`).
     */
    private fun declareCompanion(c: IrClass, comp: IrClass, decls: MutableList<GoDecl>) {
        // a companion can implement interfaces of the user's code (it is then a value of them, P-21, Q193), not extend a class
        if (comp.superTypes.any { it.classFqName?.asString() != "kotlin.Any" && it.classFqName?.asString() != "kotlin.Comparator" && userInterface(it) == null }) {
            host.unsupported(comp, "companion object of ${c.name} that extends a class or implements a supertype that is not an interface of the user's code (only interfaces of the program)"); return
        }
        val lazy = names.lazyCompanion(comp)
        val values = ArrayList<GoDecl>()
        val inits = ArrayList<GoStmt>()
        if (lazy) startedSuperclass(c)?.let { inits += companionTrigger(it, comp) ?: return } // P-880: the superclass starts first, once, on the slow path of this start
        val accessors = ArrayList<GoDecl>()
        for (d in comp.declarations) when (d) {
            is IrSimpleFunction -> if (d.origin == GoktOrigins.INIT_BLOCK) companionInitBlock(comp, d, inits)
                else if (!d.isFakeOverride && !inlineOnly(comp, d)) companionFunction(d, decls, if (lazy) classInitTrigger(comp, host.pos(d)) else null)
            is IrProperty -> if (!d.isFakeOverride) { if (lazy && !d.isConst) lazyCompanionProperty(comp, d, values, inits, accessors) else companionProperty(d, decls)
                // P-871: the getter of `val x by lazy { }` reads the Lazy
                if (d.isDelegated && isLazyDelegate(d)) d.getter?.let { companionFunction(it, if (lazy) accessors else decls, if (lazy) classInitTrigger(comp, host.pos(d)) else null) } }
            is IrClass -> host.unsupported(d, "nested class in the companion object of ${c.name}")
            else -> {}
        }
        if (lazy) {
            val at = host.pos(comp)
            decls += values
            decls += VarDecl(names.companionInitVar(comp) ?: return, init = classInitValue(c.name.asString(), at), pos = at)
            decls += FuncDecl(null, names.companionInitFunc(comp) ?: return, sig = Signature(), body = Block(inits, at), pos = at)
            decls += accessors
        }
        if (names.companionObject(comp) != null) companionValue(comp, decls)
    }

    /**
     * A companion object that implements interfaces is a value of them (`val s: Shape = P`): the members stay the package-level `<Class><Member>`, and the
     * value is the empty struct `pCompanionType` whose methods call them, plus the forwarders of the default members that the interfaces give it.
     *
     * ```go
     * type pCompanionType struct{}
     * func (c pCompanionType) Area() int { return PArea() }
     * func (c pCompanionType) Describe() string { return shape_describe(c) }
     * var PCompanion = pCompanionType{}
     * ```
     */
    private fun companionValue(comp: IrClass, decls: MutableList<GoDecl>) {
        val typeName = names.companionType(comp) ?: return
        val valueName = names.companionObject(comp) ?: return
        val at = host.pos(comp)
        val recv = names.receiver(comp)
        val self = GoType.Named(null, typeName)
        val methods = ArrayList<GoDecl>()
        fun overridden(f: IrSimpleFunction): String? = f.overriddenSymbols.firstNotNullOfOrNull { names.method(it.owner) ?: StdlibMembers.libraryComparatorName(it.owner) }
        fun forward(f: IrSimpleFunction, name: String, target: GoExpr?) {
            val sig = host.signature(f)
            val r = if (sig.params.any { it.name == recv }) recv + "_" else recv
            val body: GoStmt = if (target is Call) { if (sig.results.isEmpty()) ExprStmt(target, at) else Return(listOf(target), at) } else Return(listOf(target ?: return), at)
            methods += FuncDecl(Receiver(r, self), name, sig = sig, body = Block(listOf(body), at), pos = host.pos(f))
        }
        for (d in comp.declarations) when (d) {
            is IrSimpleFunction -> if (d.isFakeOverride) forwarder(comp, d, recv, self)?.let { methods += it } else if (d.correspondingPropertySymbol == null) {
                val name = overridden(d) ?: continue
                val fn = names.top(d) ?: continue
                val sig = host.signature(d)
                forward(d, name, Call(QualifiedName.expr(fn), sig.params.map { Ident(it.name!!) }, ellipsis = sig.variadic, pos = at))
            }
            is IrProperty -> {
                val getter = d.getter
                if (d.isFakeOverride) { for (a in listOfNotNull(getter, d.setter)) forwarder(comp, a, recv, self)?.let { methods += it }; continue }
                if (d.backingField == null || !companionPropertySupported(d)) continue
                if (getter != null) overridden(getter)?.let { name ->
                    val read = if (d.isDelegated) Call(QualifiedName.expr(names.top(getter) ?: return@let, at), emptyList(), pos = at) else lazyCompanionRead(d, d) ?: QualifiedName.expr(names.property(d) ?: return@let, at)
                    forward(getter, name, host.optOverrideOf(getter, read))
                }
                val setter = d.setter
                if (setter != null) overridden(setter)?.let { name ->
                    val v = Ident(if (recv == "v") "v_" else "v")
                    val value = host.optOverrideValue(setter.parameters.last(), v)
                    val write = lazyCompanionWrite(d, value, d) ?: Assign(listOf(QualifiedName.expr(names.property(d) ?: return@let, at)), "=", listOf(value), at)
                    val type = host.declType(d, setter.parameters.last()) ?: return@let
                    methods += FuncDecl(Receiver(recv, self), name, sig = Signature(listOf(Param(v.name, type))), body = Block(listOf(write), at), pos = host.pos(d))
                }
            }
            else -> {}
        }
        decls += TypeDecl(typeName, type = GoType.Struct(emptyList()), pos = at)
        decls += methods
        decls += interfaceMarkers(comp, recv, self) // P-354: the markers of the interfaces it implements
        decls += VarDecl(valueName, init = CompositeLit(self, emptyList(), at), pos = at)
    }

    /**
     * An `init { }` block of a companion object (P-21, Q192): its statements are in `initConfigCompanion`, between the property initialisers around it,
     * so they run on the first use of the class, in declaration order. A lazy companion has one ([GoNaming] decides that by the init blocks).
     */
    private fun companionInitBlock(comp: IrClass, block: IrSimpleFunction, inits: MutableList<GoStmt>) {
        val body = block.body as? IrBlockBody ?: return
        if (TryShapes.terminating(inits.lastOrNull())) return // P-875: what is before it always throws
        host.inFunction(block, body) {
            val statements = ArrayList<GoStmt>()
            for (s in body.statements) host.statement(s, statements)
            // the locals of one `init` block must not clash with those of another one
            if (body.statements.any { it is org.jetbrains.kotlin.ir.declarations.IrVariable }) inits += Block(statements, host.pos(block)) else inits += statements
        }
    }

    /** `configClassInit.Run(initConfigCompanion)`: what the first use of a class with a lazy companion runs (P-09, Q92), reentrant for the goroutine that initialises it. */
    private fun classInitTrigger(comp: IrClass, at: SourcePos?): GoStmt? {
        val v = names.companionInitVar(comp) ?: return null
        val fn = names.companionInitFunc(comp) ?: return null
        return ExprStmt(Call(Selector(Ident(v), "Run", at), listOf(Ident(fn)), pos = at), at)
    }

    /** The statement for [at] that starts the lazy companion [comp], of this Go package or of another one. */
    private fun companionTrigger(comp: IrClass, at: IrElement): GoStmt? {
        val p = host.pos(at)
        if (names.inCurrentPackage(comp)) return classInitTrigger(comp, p)
        // P-654: the variable is unexported in the package of the class: its `StartLCompanion()`
        return host.companionStart(comp, at)?.let { ExprStmt(Call(QualifiedName.expr(it, p), emptyList(), pos = p), p) }
    }

    /**
     * The statement that starts the constructor [ctor] of [c], or null when there is none: Kotlin initialises the class before its first instance (Q92). A class without a lazy companion
     * leaves the start of its superclass (P-880) to the constructor of that one, and `this(..)` to the constructor that it calls, unless the arguments [head], [call] can tell
     * ([startIsSeen], P-884): Kotlin evaluates them after it. But those of an object expression are evaluated where it stands, before.
     */
    private fun constructorTrigger(c: IrClass, ctor: IrConstructor, head: List<IrStatement>, call: IrDelegatingConstructorCall?): GoStmt? {
        val own = c.declarations.firstOrNull { it is IrClass && it.isCompanion && names.lazyCompanion(it) } as IrClass?
        if (own != null && call?.symbol?.owner?.parentAsClass != c) return classInitTrigger(own, host.pos(ctor))
        if (call == null || c.kind == ClassKind.ENUM_CLASS || names.anonymousObject(c) != null) return null
        val comp = own ?: startedSuperclass(c) ?: return null
        val answers = CalleeAnswers()
        return if (startIsSeen(comp, head + call.arguments.filterNotNull(), Effects(ctor, answers), answers)) companionTrigger(comp, ctor) else null
    }

    private fun companionFunction(f: IrSimpleFunction, decls: MutableList<GoDecl>, trigger: GoStmt?) {
        if (f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) { host.unsupported(f, "extension function ${f.name} in a companion object"); return }
        val tps = if (f.typeParameters.isEmpty()) emptyList() else generics.typeParams(f, f) ?: return
        val name = names.top(f) ?: run { host.unsupported(f, "companion function ${f.name} has no Go name"); return }
        val body = f.body as? IrBlockBody ?: run { host.unsupported(f, "companion function ${f.name} without a block body"); return }
        val sig = host.bodySignature(f, host.signature(f))
        val block = host.functionBody(f, body)
        decls += FuncDecl(null, name, tparams = tps, sig = sig, body = if (trigger == null) block else block.copy(stmts = listOf(trigger) + block.stmts), pos = host.pos(f), doc = host.doc(f))
    }

    private fun companionProperty(p: IrProperty, decls: MutableList<GoDecl>) {
        if (!companionPropertySupported(p)) return
        host.packageProperty(p, decls)
    }

    private fun otherDelegate(p: IrProperty): String =
        "delegated property ${p.name} by something other than lazy (only `by lazy`; observable, map and getValue/setValue delegates are not supported)"

    private fun isLazyDelegate(p: IrProperty): Boolean = p.backingField?.let { TypeMapper.isLazy(it.type) } == true

    private fun companionPropertySupported(p: IrProperty): Boolean {
        if (p.isDelegated) {
            if (isLazyDelegate(p)) return true
            host.unsupported(p, otherDelegate(p)); return false
        }
        if (listOfNotNull(p.getter, p.setter).any { it.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }) {
            host.unsupported(p, "custom accessor of companion property ${p.name}"); return false
        }
        return true
    }

    /**
     * A property of a companion whose initialiser has effects (P-09, Q92): the value is an unexported package variable that the one function
     * `initConfigCompanion` assigns in declaration order, and the property is its accessors, which run that function first (`rt.ClassInit`).
     *
     * ```go
     * var configDefaultValue string
     * var configClassInit rt.ClassInit
     * func initConfigCompanion() { configDefaultValue = makeDefault() }
     * func ConfigDefault() string { configClassInit.Run(initConfigCompanion); return configDefaultValue }
     * ```
     */
    private fun lazyCompanionProperty(comp: IrClass, p: IrProperty, values: MutableList<GoDecl>, inits: MutableList<GoStmt>, accessors: MutableList<GoDecl>) {
        if (!companionPropertySupported(p)) return
        val field = p.backingField ?: return
        val at = host.pos(p)
        val raw = (if (p.isDelegated) names.property(p) else names.companionValue(p)) ?: run { host.unsupported(p, "companion property ${p.name} has no Go variable"); return }
        val type: GoType
        // a property without an initialiser is set by an `init { }` block (P-21): the variable only, no statement of its own
        if (field.initializer == null && !p.isLateinit) {
            type = host.declType(p, field) ?: return
            values += VarDecl(raw, type, pos = at)
        } else if (p.isLateinit) { // P-701: the holder, whose accessors check and mark it
            type = host.goType(p, field.type) ?: return
            val tmp = ArrayList<GoDecl>()
            host.packageProperty(p, tmp)
            values += VarDecl(raw, (tmp.singleOrNull() as? VarDecl)?.type ?: return, pos = at)
        } else {
            val tmp = ArrayList<GoDecl>()
            host.packageProperty(p, tmp)
            val decl = tmp.singleOrNull() as? VarDecl ?: return // after a diagnostic
            type = decl.type ?: host.declType(p, field) ?: return // `rt.Opt[X]` of a nullable value class with several properties (P-865)
            values += VarDecl(raw, type, pos = at)
            val init = field.initializer!!.expression
            when {
                // P-875: an initialiser that always throws: its statements end `initConfigCompanion`, as in a constructor ([statements])
                TryShapes.terminating(inits.lastOrNull()) -> {}
                neverReturns(init) -> inits += ((decl.init as? Call)?.fn as? FuncLit)?.body?.stmts ?: return
                // P-703: as in a class, the JVM stores no default value: what an `init` block before it stored through a function stays
                !isDefault(field, init) -> inits += Assign(listOf(Ident(raw)), "=", listOf(decl.init ?: return), at)
            }
        }
        if (p.isDelegated) return // its getter is a function of its own ([declareCompanion])
        val getName = names.property(p) ?: return
        val trigger = classInitTrigger(comp, at)!!
        val value = if (p.isLateinit) Call(Selector(Ident(raw), "Get", at), listOf(BasicLit.string(p.name.asString(), at)), pos = at) else Ident(raw)
        accessors += FuncDecl(null, getName, sig = Signature(emptyList(), listOf(Param(null, type))), body = Block(listOf(trigger, Return(listOf(value), at)), at), pos = at, doc = host.doc(p))
        if (p.setter != null) {
            val setName = names.companionSetter(p) ?: return
            val v = "v"
            val set = if (p.isLateinit) ExprStmt(Call(Selector(Ident(raw), "Set", at), listOf(Ident(v)), pos = at), at) else Assign(listOf(Ident(raw)), "=", listOf(Ident(v)), at)
            accessors += FuncDecl(null, setName, sig = Signature(listOf(Param(v, type))), body = Block(listOf(trigger, set), at), pos = at)
        }
    }

    /** P-875: the initialiser [init] is a function ([GoktOrigins.INIT_FUNC]) that gives no value: it always throws. */
    private fun neverReturns(init: IrExpression): Boolean {
        val fn = (init as? org.jetbrains.kotlin.ir.expressions.IrBlock)?.takeIf { it.origin == GoktOrigins.INIT_FUNC }?.statements?.singleOrNull() as? IrSimpleFunction ?: return false
        var returns = false
        fn.body?.acceptChildren(object : org.jetbrains.kotlin.ir.visitors.IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!returns) element.acceptChildren(this, null) }
            override fun visitReturn(expression: org.jetbrains.kotlin.ir.expressions.IrReturn) { if (expression.returnTargetSymbol == fn.symbol && !cannotComplete(expression.value)) returns = true else super.visitReturn(expression) }
        }, null)
        return !returns
    }

    /** The read of the property [p] of a lazy companion, `ConfigDefault()`; null (no diagnostic) when [p] is another property. */
    fun lazyCompanionRead(p: IrProperty, at: IrElement): GoExpr? {
        if (!isLazyCompanionProperty(p)) return null
        return Call(QualifiedName.expr(names.property(p) ?: return null, host.pos(at)), emptyList(), pos = host.pos(at))
    }

    /** The write of the `var` [p] of a lazy companion, `SetConfigCount(v)`; null (no diagnostic) when [p] is another property. */
    fun lazyCompanionWrite(p: IrProperty, value: GoExpr, at: IrElement): GoStmt? {
        if (!isLazyCompanionProperty(p)) return null
        val pos = host.pos(at)
        return ExprStmt(Call(QualifiedName.expr(names.companionSetter(p) ?: return null, pos), listOf(value), pos = pos), pos)
    }

    private fun isLazyCompanionProperty(p: IrProperty): Boolean = (p.parent as? IrClass)?.let { it.isCompanion && names.lazyCompanion(it) } == true && !p.isConst && !p.isDelegated

    // ------------------------------------------------------------ interfaces (S3-05)

    /**
     * `interface Shape { fun area(): Double; fun describe() = ... }` is the Go interface of its members (all of them, abstract and default,
     * superinterfaces embedded) plus a package function per default body: `func shape_describe(self Shape) string`, which reaches the other
     * members through `self` (virtual). Each class that does not override a default member gets a forwarding method (see [forwarder]).
     * A `private` member with a body is only the package function (it is not part of the method set).
     */
    private fun declareInterface(c: IrClass, typeName: String, decls: MutableList<GoDecl>) {
        val self = names.receiver(c)
        val tps = if (c.typeParameters.isEmpty()) emptyList() else generics.typeParams(c, c) ?: return
        val selfType = GoType.Named(null, typeName, generics.selfArguments(c))
        // the marker method that only its direct and indirect subtypes implement: unexported for a sealed interface (S3-07, ADR-0002), and since P-354 (Q834)
        // for every other one (exported when the interface is, `IsNamed_`), so that a type with the same Go methods is no instance
        val methods = arrayListOf(Method(names.marker(c), Signature()))
        val funcs = ArrayList<GoDecl>()
        var failed = false
        fun member(f: IrSimpleFunction) {
            val name = names.method(f)
            if (name == null || f.typeParameters.isNotEmpty()) {
                host.unsupported(f, if (name == null) "member ${f.name} has no Go name" else genericMember(f)); failed = true; return
            }
            val sig = host.signature(f)
            if (f.visibility != DescriptorVisibilities.PRIVATE) methods += Method(name, sig, host.doc(f))
            val body = f.body ?: return
            val fn = names.defaultFunction(f) ?: run { host.unsupported(f, "default member ${f.name} has no Go name"); failed = true; return }
            val own = host.bodySignature(f, sig)
            val block = (body as? IrBlockBody)?.let { host.functionBody(f, it) } ?: run { host.unsupported(f, "default member ${f.name} without a block body"); failed = true; return }
            funcs += FuncDecl(null, fn, tparams = tps, sig = Signature(listOf(Param(self, selfType)) + own.params, own.results, own.variadic), body = block, pos = host.pos(f))
        }
        for (d in c.declarations) when (d) {
            is IrSimpleFunction -> if (inlineOnly(c, d)) continue else if (!d.isFakeOverride) member(d)
                // P-345: the Kotlin twin `Write_(p []int8) int` of a Go method that the interface inherits: every implementer has it, Kotlin calls through the interface use it
                else if (GoImplements.declaresTwin(d)) {
                    val name = names.method(d)
                    if (name == null) { host.unsupported(d, "member ${d.name} has no Go name"); failed = true } else methods += Method(name, host.signature(d))
                }
            is IrProperty -> if (!d.isFakeOverride) for (a in listOfNotNull(d.getter, d.setter)) member(a)
            else -> {}
        }
        if (failed) return
        // a Go interface among the supertypes is embedded: the implementers get its methods as wrappers (P-46)
        val embeds = c.superTypes.mapNotNull { t -> (userInterface(t) ?: TypeMapper.goClass(t)?.takeIf { GoStub.isInterface(it) })?.let { host.goType(c, t) ?: return } }
        // P-209: `interface Squares : Iterable<Sq>` embeds `rt.Iterable[*Sq]` (`Iterator<Sq>`: `rt.Iterator[*Sq]`), so a value of it is one and its implementers,
        // whose `iterator()` is the Go method `Iterator()` (S3-19), have the method; not when the interface declares the methods again (`override fun iterator()`)
        val own = methods.map { it.name }.toSet()
        val iterables = c.superTypes.filter { (TypeMapper.isIterable(it) && "Iterator" !in own) || (TypeMapper.isIterator(it) && !own.containsAll(listOf("HasNext", "Next"))) }
            .map { t -> host.goType(c, t) ?: return }
        val closers = rtSupertypes(c).map { t -> host.goType(c, t) ?: return }
        decls += TypeDecl(typeName, tparams = tps, type = GoType.Interface(methods, embeds + iterables + closers), pos = host.pos(c), doc = host.doc(c))
        decls += funcs
        samFuncDecls(c, tps)?.let { decls += it }
        // P-430: the companion object of an interface is a package-level singleton as for a class (`ModCompanion` when it implements the interface: a value of it)
        for (comp in c.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) declareCompanion(c, comp, decls)
    }

    /**
     * P-697: the `AutoCloseable`, `Closeable` and `Comparator` among the supertypes of [c] whose method [c] only inherits: the Go interface of [c] embeds the rt one,
     * so that `g.close()` of `interface G : AutoCloseable` has a method to call.
     */
    private fun rtSupertypes(c: IrClass): List<IrType> {
        val inherited = c.declarations.filterIsInstance<IrSimpleFunction>().filter { names.method(it) == null && GoImplements.stubMethod(it) == null }.mapNotNull(StdlibMembers::inheritedRtName)
        if (inherited.isEmpty()) return emptyList()
        return c.superTypes.filter { t -> TypeMapper.fqName(t).let { it == "kotlin.AutoCloseable" && "Close" in inherited || it == "kotlin.Closeable" && "Close" in inherited || it == "kotlin.Comparator" && "Compare" in inherited } }
    }

    /**
     * The single abstract method of the `fun interface` [c] when a lambda can stand for it, else null (P-09, Q87; P-21, Q193): the method may be declared in
     * [c] or inherited from a superinterface of the user's code, and [c] may have default members and superinterfaces with default members. It must not be
     * generic (Kotlin does not allow that in a `fun interface`; a generic default member is reported with the interface) and the interface has no abstract property.
     */
    fun samMethod(c: IrClass): IrSimpleFunction? {
        if (c.kind != ClassKind.INTERFACE || !c.isFun || names.samFunc(c) == null) return null
        if (c.superTypes.any { it.classFqName?.asString() != "kotlin.Any" && userInterface(it) == null }) return null
        val abstract = ArrayList<IrSimpleFunction>()
        for (d in c.declarations) when (d) {
            is IrSimpleFunction -> if (d.modality == Modality.ABSTRACT) abstract += d
            is IrProperty -> if (listOfNotNull(d.getter, d.setter).any { it.modality == Modality.ABSTRACT }) return null
            else -> {}
        }
        val m = abstract.singleOrNull() ?: return null
        return m.takeIf { it.typeParameters.isEmpty() && it.parameters.none { p -> p.kind == IrParameterKind.ExtensionReceiver } && names.method(it) != null }
    }

    /**
     * The func type of a `fun interface` and its methods: the abstract one calls the func value, every default member (own or inherited from a
     * superinterface) is a forwarder to the package function of its body, as in a class that implements the interface (see [forwarder]).
     * A lambda converted to the interface is `checkFunc(func ...)`.
     *
     * ```go
     * type checkFunc func(x int) bool
     * func (f checkFunc) Ok(x int) bool { return f(x) }
     * func (f checkFunc) Not(x int) bool { return check_not(f, x) }
     * ```
     * A last `vararg xs: T` is `xs []T` in the func type and `xs ...T` in the method, which passes the array on (P-509).
     */
    private fun samFuncDecls(c: IrClass, tps: List<TypeParam>): List<GoDecl>? {
        val m = samMethod(c) ?: return null
        val name = names.samFunc(c) ?: return null
        val method = names.method(m) ?: return null
        val at = host.pos(c)
        val sig = host.signature(m)
        // P-509: a lambda takes the array of a last `vararg` (`vFunc func(xs []string) int`), the method is the Go variadic of the interface; no argument is an empty array
        // (a nil slice would be Kotlin's null in the lambda, P-325)
        val last = sig.params.lastOrNull()?.takeIf { sig.variadic }
        val taken = if (last == null) sig.params else sig.params.dropLast(1) + last.copy(type = GoType.Slice(last.type))
        val entry = if (m.parameters.none { it.varargElementType != null }) emptyList() else host.varargEntry(m, always = true)
        val recv = if (sig.params.any { it.name == "f" }) "fn" else "f"
        val self = GoType.Named(null, name, generics.selfArguments(c))
        val call = Call(Ident(recv), sig.params.map { Ident(it.name!!) }, pos = at)
        val stmt: GoStmt = if (sig.results.isEmpty()) ExprStmt(call, at) else Return(listOf(call), at)
        val out = arrayListOf<GoDecl>(
            TypeDecl(name, tparams = tps, type = GoType.Func(Signature(taken, sig.results)), pos = at),
            FuncDecl(Receiver(recv, self), method, sig = sig, body = Block(entry + stmt, at), pos = at),
        )
        for (d in c.declarations) for (f in if (d is IrProperty) listOfNotNull(d.getter, d.setter) else listOfNotNull(d as? IrSimpleFunction)) {
            if (f === m || f.modality == Modality.ABSTRACT || f.visibility == DescriptorVisibilities.PRIVATE) continue
            forwarder(c, f, recv, self)?.let { out += it }
        }
        // P-354: the func type is a value of the interface and of its superinterfaces, so it has their markers
        out += interfaceMarkers(c, recv, self)
        return out
    }

    /**
     * `Check { it > 0 }`: the conversion of the func value [value] to the `fun interface` of [e] (P-09, Q87), `checkFunc(func(x int) bool {...})`.
     * Null after a diagnostic (the interface has other members than its one method, or a generic one).
     */
    fun samConversion(e: org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall, value: GoExpr): GoExpr? {
        // the stdlib `Comparator` (P-129) is the rt interface; its func type is `rt.ComparatorFunc`
        if (TypeMapper.isComparator(e.typeOperand)) {
            val targs = (host.goType(e, e.typeOperand) as? GoType.Named)?.targs.orEmpty()
            return Conversion(GoType.Named("rt", "ComparatorFunc", targs), value, host.pos(e))
        }
        val c = TypeMapper.userClass(e.typeOperand)
        val name = c?.let { names.samFunc(it) }
        if (c == null || name == null || samMethod(c) == null) {
            host.unsupported(e, "SAM conversion of a lambda to `${TypeMapper.typeText(e.typeOperand)}` (only a `fun interface` of the user's code with one non-generic abstract method, which may have default members and superinterfaces of the user's code)"); return null
        }
        if (samMethod(c)?.isSuspend == true) {
            host.unsupported(e, "SAM conversion of a lambda to the `fun interface` `${c.name}` with a suspend method (a SAM is a Go func type, which the suspend lambda's context would change; write an object: `object : ${c.name} { override suspend fun ... }`)"); return null
        }
        val targs = (host.goType(e, e.typeOperand) as? GoType.Named)?.targs.orEmpty()
        return Conversion(QualifiedName.type(name, targs), value, host.pos(e))
    }

    // ------------------------------------------------------------ value classes (S3-14)

    /**
     * What a value class cannot be (S3-14, P-347): a generic class, a `var`, a secondary constructor; with Kotlin's full value classes (ADR-0055) also an
     * `abstract` or `sealed value class` and a value class that extends one (Go has no struct inheritance: a Go struct value has no subtype).
     */
    private fun valueProblem(c: IrClass): String? = when {
        c.modality == Modality.ABSTRACT || c.modality == Modality.SEALED ->
            "${c.modality.name.lowercase()} value class ${c.name} (a Go struct value has no subtypes; declare the common members in an interface${if (c.modality == Modality.SEALED) ", a sealed interface for a closed set" else ""})"
        c.superTypes.any { t -> t.classOrNull?.owner?.let { it.kind == ClassKind.CLASS && it.kotlinFqName.asString() != "kotlin.Any" } == true } ->
            "value class ${c.name} with a superclass (a Go struct value has no supertype but interfaces; implement an interface instead)"
        c.typeParameters.isNotEmpty() -> "generic value class ${c.name}"
        TypeMapper.valueFields(c).isEmpty() -> "value class ${c.name} without a property"
        c.declarations.any { it is IrProperty && it.setter != null } -> "var property of value class ${c.name} (value classes have val properties only)"
        c.declarations.any { it is IrConstructor && !it.isPrimary } -> "secondary constructor of value class ${c.name}"
        else -> null
    }

    /** One Go field of a value class: the Kotlin backing field, its Go type and, in the struct form, its Go field name. */
    private class ValueField(val field: IrField, val type: GoType, val name: String?)

    /**
     * `value class UserId(val raw: String)` is the named Go type of its one property: `type UserId string`. The value is the Go value (no struct,
     * no pointer). Its methods have value receivers, so a value satisfies the interfaces it implements (`var l Labeled = NewTag("x")`).
     * The constructor `NewUserId(raw string) UserId` makes the receiver variable from the property (`u := UserId(raw)`) and runs the initialisers
     * and `init` blocks on it. A read of the property is the conversion `string(u)` ([selector]); the default getter is the method `Raw()`.
     * Generated `String()`, `HashCode()` and `Equals` come from the members of the class like any other members (S3-02 and S3-12).
     * P-327 (MK-26): a property whose Go type is a pointer or an interface ([TypeMapper.isStructValueClass]) cannot be the underlying type of a Go type with
     * methods; the class is then a struct of one field, `type Html struct { w_ BufWriter }`: the constructor makes `Html{w_: w}`, a read of the property is
     * `h.w_`, and everything else (value receivers, the box `*Html` of `Html?`, the generated members) is the same.
     * P-347 (ADR-0055): a value class with several properties ([TypeMapper.isMultiFieldValueClass]) is that struct with one field per property, named as in a
     * final class (`type Segment struct { Start int; Stop int }`, read `s.Start`, no getter; a property that implements an interface property is `x_` with its
     * method); the constructor is `return Segment{Start: start, Stop: stop}`, or makes the receiver variable from the literal when an `init` block follows.
     */
    private fun declareValue(c: IrClass, typeName: String, decls: MutableList<GoDecl>) {
        val recv = names.receiver(c)
        val self = GoType.Named(null, typeName)
        val at = host.pos(c)
        val struct = TypeMapper.isStructValueClass(c)
        val multi = TypeMapper.isMultiFieldValueClass(c)
        val fields = TypeMapper.valueFields(c).map { f ->
            // P-348: a `Segment?` field is an `rt.Opt[Segment]`, one of the class's own type the box ([TypeMapper.optField])
            val type = host.declType(c, f) ?: return
            val name = if (!struct) null else f.correspondingPropertySymbol?.owner?.let { names.field(it) } ?: run { host.unsupported(c, "property ${f.name} of value class ${c.name} has no Go field"); return }
            ValueField(f, type, name)
        }
        val members = ArrayList<GoDecl>()
        var failed = false
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                if (d.isDelegated) { host.unsupported(d, "delegated property ${d.name}"); failed = true; continue }
                val vf = fields.firstOrNull { it.field === d.backingField }
                for (a in listOfNotNull(d.getter)) {
                    val decl = when {
                        a.isFakeOverride -> forwarder(c, a, recv, self)
                        a.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR -> method(c, a, recv, self)
                        // P-347: a property of several is a field as in a final class: no getter, a read is the field
                        multi && !names.hasAccessorMethods(d) -> continue
                        vf == null -> { host.unsupported(d, "property ${d.name} of value class ${c.name} without a field"); null }
                        else -> valueGetter(d, a, recv, self, vf.type, vf.name)
                    }
                    if (decl != null) members += decl else if (!a.isFakeOverride || defaultTarget(a) != null) failed = true
                }
            }
            is IrSimpleFunction -> {
                if (inlineOnly(c, d)) continue
                val decl = if (d.isFakeOverride) forwarder(c, d, recv, self) else method(c, d, recv, self)
                if (decl != null) members += decl else if (!d.isFakeOverride || defaultTarget(d) != null) failed = true
            }
            else -> {}
        }
        val ctor = c.declarations.filterIsInstance<IrConstructor>().firstOrNull { it.isPrimary } ?: run { host.unsupported(c, "value class ${c.name} without a primary constructor"); return }
        val newFn = valueConstructor(c, ctor, recv, self, fields, struct) ?: return
        if (failed) return
        // P-347: the fields of several properties are those of a final class: the KDoc of a property without accessor methods, the struct tags (`@GoTags`, S5-09)
        val classKeys = if (multi) tagReader.classKeys(c) ?: return else emptyList()
        var tagged = 0
        val type = if (struct) GoType.Struct(fields.map { f ->
            val p = f.field.correspondingPropertySymbol?.owner?.takeIf { multi }
            val tag = p?.let { goTag(it, f.name!!, classKeys) }?.also { tagged++ }
            Field(f.name!!, f.type, tag, if (p != null && !names.hasAccessorMethods(p)) host.doc(p) else emptyList())
        }) else fields.single().type
        if (classKeys.isNotEmpty() && tagged == 0) host.warn(c, "@GoTags on class ${c.name} has no effect: it has no public property that is a field")
        decls += TypeDecl(typeName, type = type, pos = at, doc = host.doc(c))
        decls += newFn
        decls += members
        decls += interfaceMarkers(c, recv, self)
        // P-347: a companion object of a value class (`Segment.EMPTY`, `Segment.of(n)`) is the one of a final class
        for (comp in c.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) declareCompanion(c, comp, decls)
    }

    /** The default getter of a value class's property: `func (u UserId) Raw() string { return string(u) }`; of a struct form (P-327) `return h.w_`. */
    private fun valueGetter(p: IrProperty, a: IrSimpleFunction, recv: String, self: GoType, underlying: GoType, structField: String?): FuncDecl? {
        val name = names.method(a) ?: run { host.unsupported(p, "property ${p.name} has no Go accessor name"); return null }
        val at = host.pos(p)
        val value = if (structField != null) Selector(Ident(recv), structField, at) else Conversion(underlying, Ident(recv), at)
        return FuncDecl(Receiver(recv, self), name, sig = Signature(emptyList(), listOf(Param(null, underlying))),
            body = Block(listOf(Return(listOf(value), at)), at), pos = at, doc = host.doc(p))
    }

    /**
     * The constructor of a value class: `func NewUserId(raw string) UserId`. The statement that stores the property (the first one, from the
     * primary constructor) makes the receiver variable; the other statements of the constructor (initialisers, `init` blocks) run on it.
     * P-347: the struct form stores its fields with one composite literal, `Segment{Start: start, Stop: stop}`, when the constructor begins with the stores of
     * every field (what fir2ir makes of the properties of the primary constructor); the constructor of a value class whose constructor does nothing else is
     * `return Segment{...}`, of a one-field class `return UserId(raw)` (P-471: the shorter form stays within Go's inlining budget). Any other order assigns the fields of the variable one by one (`s.Start = start`), in the order of the statements.
     */
    private fun valueConstructor(c: IrClass, ctor: IrConstructor, recv: String, self: GoType, fields: List<ValueField>, struct: Boolean): FuncDecl? {
        val name = names.constructor(ctor) ?: run { host.unsupported(ctor, "constructor of ${c.name} has no Go name"); return null }
        val body = ctor.body as? IrBlockBody ?: run { host.unsupported(ctor, "constructor of ${c.name} without a body"); return null }
        val sig = host.signature(ctor, listOf(Param(null, self)))
        val p = host.pos(ctor)
        fun storeOf(s: IrStatement?): ValueField? = (s as? IrSetField)?.let { set -> fields.firstOrNull { it.field === set.symbol.owner } }
        val stmts = body.statements.filter { it !is IrDelegatingConstructorCall && it !is IrInstanceInitializerCall }
        // the leading stores of every field, each once: one literal (one field: the conversion or the literal of P-327, as before)
        val leading = stmts.takeWhile { storeOf(it) != null }.take(fields.size)
        val together = leading.size == fields.size && leading.mapTo(HashSet()) { storeOf(it)!!.field }.size == fields.size
        val single = fields.size == 1
        val block = host.inFunction(ctor, body) {
            val entry = host.varargEntry(ctor)
            val out = ArrayList<GoStmt>()
            companionStartedIn(ctor)?.let { comp -> classInitTrigger(comp, p)?.let { out += it } } // P-886
            out += entry
            if (!together) out += VarStmt(recv, self, null, p)
            var made = !together
            for (s in body.statements) {
                val vf = storeOf(s)
                if (vf == null) { if (statements(listOf(s), out)) continue else break }
                val set = s as IrSetField
                val at = host.pos(set)
                if (made) {
                    // a store after the value is made: one field of the variable (of a one-field form: the whole value, as before)
                    val value = host.exprInto(set.value, vf.field) ?: return@inFunction null
                    out += if (single) Assign(listOf(Ident(recv)), "=", listOf(if (vf.name != null) CompositeLit(self, listOf(KeyValue(Ident(vf.name, at), value, at, field = true)), at) else Conversion(self, value, at)), at)
                        else Assign(listOf(Selector(Ident(recv), vf.name!!, at)), "=", listOf(value), at)
                    continue
                }
                if (s !== leading.last()) continue // the literal is made at the last leading store, from all of them in order
                val elts = ArrayList<GoExpr>()
                for (l in leading) {
                    val lf = storeOf(l)!!
                    val ls = l as IrSetField
                    val value = host.exprInto(ls.value, lf.field) ?: return@inFunction null
                    elts += if (lf.name != null) KeyValue(Ident(lf.name, host.pos(ls)), value, host.pos(ls), field = true) else value
                }
                val make = if (struct) CompositeLit(self, elts, at) else Conversion(self, elts.single(), at)
                made = true
                // P-347, P-471: nothing else in the constructor: the literal or the conversion is the result
                if (body.statements.dropWhile { it !== s }.drop(1).none { it !is IrDelegatingConstructorCall && it !is IrInstanceInitializerCall }) {
                    out += Return(listOf(make), at)
                    return@inFunction Block(out, p)
                }
                out += Assign(listOf(Ident(recv)), ":=", listOf(make), at)
            }
            endConstructor(recv, out, p)
            Block(out, p)
        } ?: return null
        return FuncDecl(null, name, sig = sig, body = block, pos = p, doc = host.doc(ctor))
    }

    // ------------------------------------------------------------ enums (S3-04)

    /**
     * `enum class Color(val rgb: Int) { RED(1), GREEN(2) }` is `type Color int` with the constants `ColorRed` / `ColorGreen` (in a `const` group with
     * `iota`), `ColorEntries`, the table of entry names (`String()`), one table per property (`colorRgb`, a method `Rgb()` reads it) and
     * `ColorValueOf`. The tables are filled from the constructor calls of the entries: the constructor body must only store parameters and
     * expressions of them into properties (that is all an enum constructor does in practice); the entry values are substituted for the parameters.
     * Methods have value receivers (an enum value is an `int`), so an enum can implement an interface (`var s Shape = ColorRed`).
     */
    private fun declareEnum(c: IrClass, typeName: String, decls: MutableList<GoDecl>) {
        val recv = names.receiver(c)
        val self = GoType.Named(null, typeName)
        val at = host.pos(c)
        val entries = c.declarations.filterIsInstance<IrEnumEntry>()
        val entryNames = entries.map { names.enumEntry(it) ?: run { host.unsupported(it, "enum entry ${it.name} has no Go name"); return } }
        val entriesVar = names.enumEntriesVar(c)
        val namesVar = names.enumNames(c) ?: return
        val valueOf = names.enumValueOf(c)
        val string = GoType.Named(null, "string")
        if (!entries.map { entryBodySupported(c, it) }.all { it }) return
        // how each entry constructs: the constructors that run (primary, then the secondary ones that delegate to it) with the values of their parameters
        val runs = entries.map { entryRuns(c, it) ?: return }
        // what each entry stores into each table (P-359: impure initialisers of an enum that orders its effects are package variables of the entry)
        val elements = tableElements(c, entries, runs) ?: return
        // P-355, P-359: a variable may not read a table that holds it, nor a table itself (Go: "initialization cycle"): reads of an entry's value resolved, the rest reported
        for ((i, _) in entries.withIndex()) for (r in runs[i]) if (r.delegation != null) resolveEntryReads(c, r, elements)
        for (el in elements.all()) el.variable?.let { el.value = resolved(c, el.value, el.run.ctor, elements) }
        if (!initCycleFree(c, entries, runs, elements)) return

        val tables = ArrayList<GoDecl>()
        val methods = ArrayList<GoDecl>()
        var failed = false
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                if (d.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER || d.isFakeOverride) {
                    for (a in listOfNotNull(d.getter, d.setter)) if (a.isFakeOverride) (if (entries.any { overrideOf(it, a) != null }) dispatch(c, a, entries, entryNames, recv, self) else forwarder(c, a, recv, self))?.let { methods += it }
                    continue
                }
                if (d.isDelegated && !isLazyDelegate(d)) { host.unsupported(d, otherDelegate(d)); failed = true; continue }
                val field = d.backingField
                if (field != null) {
                    val table = names.field(d)
                    val elemType = host.goType(d, field.type)
                    if (table == null || elemType == null) { failed = true; continue }
                    val values = entries.map { e -> enumValue(c, e, elements, field, d) ?: run { failed = true; null } }
                    if (values.any { it == null }) continue
                    val literal = CompositeLit(GoType.Array(null, elemType), values.map { it!! }, host.pos(d))
                    // P-882: a `by lazy` that leads back to itself (`val label by lazy { if (this == A) "a" else A.label + "b" }`)
                    if (host.setsInInit(d)) host.setInInit(d, table, GoType.Array(BasicLit.int(entries.size.toLong()), elemType), literal, tables)
                    else tables += VarDecl(table, init = literal, pos = host.pos(d))
                }
                for (a in listOfNotNull(d.getter, d.setter)) {
                    val decl = when {
                        entries.any { overrideOf(it, a) != null } || (a.modality == Modality.ABSTRACT && !a.isFakeOverride) -> dispatch(c, a, entries, entryNames, recv, self)
                        a.isFakeOverride -> forwarder(c, a, recv, self)
                        a.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR -> method(c, a, recv, self)
                        else -> accessor(d, a, recv, self)
                    }
                    if (decl != null) methods += decl else if (!a.isFakeOverride || defaultTarget(a) != null) failed = true
                }
            }
            is IrSimpleFunction -> if (d.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && !inlineOnly(c, d)) {
                val decl = when {
                    entries.any { overrideOf(it, d) != null } || (d.modality == Modality.ABSTRACT && !d.isFakeOverride) -> dispatch(c, d, entries, entryNames, recv, self)
                    d.isFakeOverride -> forwarder(c, d, recv, self)
                    else -> method(c, d, recv, self)
                }
                if (decl != null) methods += decl else if (!d.isFakeOverride || defaultTarget(d) != null) failed = true
            }
            else -> {}
        }
        // the functions of the entry bodies: package functions with the entry value first (`opAddApply(o Op, a int, b int) int`), which the members call
        val entryFunctions = ArrayList<GoDecl>()
        for (e in entries) e.correspondingClass?.let { ec ->
            for (d in ec.declarations) when (d) {
                is IrSimpleFunction -> if (!d.isFakeOverride && d.origin != GoktOrigins.INIT_BLOCK && !inlineOnly(ec, d)) entryFunction(d, recv, self)?.let { entryFunctions += it } ?: run { failed = true }
                is IrProperty -> if (!d.isFakeOverride) for (a in listOfNotNull(d.getter, d.setter)) if (a.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) entryFunction(a, recv, self)?.let { entryFunctions += it } ?: run { failed = true }
                else -> {}
            }
        }
        // what the constructors do besides storing properties (an `init` block, a secondary constructor's body): run for each entry at program start (Q89)
        val initBody = ArrayList<GoStmt>()
        val entryVars = ArrayList<GoDecl>()
        // P-321, P-323, P-355: the arguments of an entry's call or of a `this(...)` that need statements or run code, evaluated once per entry into package variables, and
        // P-359: the entry's impure initialisers after them. They come before the tables: Go initialises the earliest declared variable that is ready, so they run entry
        // by entry, in Kotlin's order (the entry's own call first, then each `this(...)` it reaches, then the initialisers in declaration order)
        val argumentVars = ArrayList<GoDecl>()
        for ((i, e) in entries.withIndex()) {
            for (r in runs[i].asReversed()) if (r.delegation != null) entryArguments(e, r)?.let { argumentVars += it } ?: run { failed = true }
            for (el in elements.of(e)) if (el.variable != null) initialiserVariable(e, el)?.let { argumentVars += it } ?: run { failed = true }
        }
        for ((i, e) in entries.withIndex()) {
            val before = initBody.size
            if (!enumInitStatements(c, e, runs[i], initBody)) failed = true
            else if (!entryBodyInit(c, e, entries, runs, elements, entryVars, initBody, initBody.size > before)) failed = true
        }
        if (failed) return
        decls += TypeDecl(typeName, type = GoType.Named(null, "int"), pos = at, doc = host.doc(c))
        if (entries.isNotEmpty()) decls += ConstGroup(entries.mapIndexed { i, e -> ConstSpec(entryNames[i], if (i == 0) self else null, if (i == 0) Ident("iota") else null, host.doc(e)) }, at)
        if (entriesVar != null) decls += VarDecl(entriesVar, init = CompositeLit(GoType.Slice(self), entryNames.map { Ident(it) }, at), pos = at)
        decls += VarDecl(namesVar, init = CompositeLit(GoType.Array(null, string), entries.map { BasicLit.string(it.name.asString(), at) }, at), pos = at)
        decls += argumentVars
        decls += tables
        decls += entryVars
        if (initBody.isNotEmpty()) decls += FuncDecl(null, "init", sig = Signature(), body = Block(initBody, at), pos = at)
        // a toString override is the enum's String() (S3-20, Q109); `name` then reads the entry-name table directly (enumCall)
        if (!enumOverridesString(c)) decls += FuncDecl(Receiver(recv, self), "String",
            sig = Signature(emptyList(), listOf(Param(null, string))), body = Block(listOf(Return(listOf(Index(Ident(namesVar), listOf(Ident(recv)), at)), at)), at), pos = at)
        decls += methods
        decls += entryFunctions
        decls += interfaceNameMembers(c, recv, self, namesVar)
        decls += interfaceMarkers(c, recv, self)
        if (valueOf != null) {
            // Kotlin throws IllegalArgumentException("No enum constant Color.X"), which a `catch` sees (S4-02, Q90); P-470: the lookup is over the name table, in rt
            val lookup = Call(Selector(Ident(host.importPkg(Templates.RT)), "EnumOrdinal"),
                listOf(Slice(Ident(namesVar)), Ident("name"), BasicLit.string(enumName(c), at)), pos = at)
            decls += FuncDecl(null, valueOf, sig = Signature(listOf(Param("name", string)), listOf(Param(null, self))),
                body = Block(listOfNotNull(noticedCompanion(c)?.let { classInitTrigger(it, at) }, Return(listOf(Conversion(self, lookup, at)), at)), at), pos = at) // P-886: it starts the class, as an entry does
        }
        // P-430: the companion object of an enum class (`Preset.byId`) is a package-level singleton as for a class: `PresetByID`
        for (comp in c.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) declareCompanion(c, comp, decls)
    }

    /**
     * P-709: `name` and `ordinal` are no Go methods of an enum (a use reads the name table or converts the number); where an interface of the program declares one of
     * them, the enum has the method that the interface asks for.
     */
    private fun interfaceNameMembers(c: IrClass, recv: String, self: GoType, namesVar: String): List<GoDecl> {
        fun declarers(f: IrSimpleFunction): List<IrSimpleFunction> = f.overriddenSymbols.map { it.owner }.flatMap { o ->
            val owner = o.parent as? IrClass
            if (owner == null || !isUserClass(owner)) emptyList() else if (o.isFakeOverride) declarers(o) else listOf(o)
        }
        return c.declarations.filterIsInstance<IrProperty>().filter { it.isFakeOverride }.mapNotNull { p ->
            val getter = p.getter ?: return@mapNotNull null
            val ordinal = when (p.name.asString()) { "name" -> false; "ordinal" -> true; else -> return@mapNotNull null }
            val theirs = declarers(getter).ifEmpty { return@mapNotNull null }
            val want = if (ordinal) "Int" else "String"
            // Go has one signature: the type of the interface's property must be the one of the enum's (a type parameter is instantiated by it)
            theirs.firstOrNull { o ->
                val declared = TypeMapper.supertypeArguments(c, o.parent as IrClass)?.let { args -> o.returnType.substitute(args) } ?: o.returnType
                declared.isMarkedNullable() || declared.classFqName?.asString() != "kotlin.$want"
            }?.let { o ->
                host.unsupported(c, "enum ${c.name} implements ${(o.parent as? IrClass)?.name}, which declares `${p.name}` with another type than `$want`: a Go method has one signature " +
                    "(declare `val ${p.name}: $want` there, or give the property of the interface another name)")
                return@mapNotNull null
            }
            val name = names.method(getter) ?: run { host.unsupported(c, "member ${p.name} of enum ${c.name} has no Go name"); return@mapNotNull null }
            val at = host.pos(c)
            val value = if (ordinal) Conversion(GoType.Named(null, "int"), Ident(recv), at) else Index(Ident(namesVar), listOf(Ident(recv)), at)
            FuncDecl(Receiver(recv, self), name, sig = Signature(emptyList(), listOf(Param(null, GoType.Named(null, want.lowercase())))), body = Block(listOf(Return(listOf(value), at)), at), pos = at)
        }
    }

    /** The name of the enum [c] in the message of `valueOf`, as the JVM's canonical name (P-703, Q1151): `shapes.Outer.Inner`, also after the class was lifted to its file. */
    private fun enumName(c: IrClass): String =
        if (NestedClasses.isLifted(c)) (listOfNotNull(c.fileOrNull?.packageFqName?.asString()?.takeIf { it.isNotEmpty() }) + NestedClasses.path(c)).joinToString(".") else c.kotlinFqName.asString()

    // ------------------------------------------------------------ enum entries with a body (P-09, Q13)

    /**
     * What an enum entry body can be: functions and properties that override or add members, `init` blocks. A property with a backing field that is the
     * entry's own, or overrides a `var`, is a package variable of the entry (`opAddExtra`) that the Go `init()` sets with the other initialisers; the
     * members of the entry are not methods (an enum value is an `int`): see [dispatch], [entryFunction] and [entryBodyInit]. A delegated or `lateinit`
     * property and an inner class of the body are reported (Kotlin itself rejects a nested class).
     */
    private fun entryBodySupported(c: IrClass, e: IrEnumEntry): Boolean {
        val ec = e.correspondingClass ?: return true
        fun no(at: IrElement, what: String): Boolean { host.unsupported(at, "enum entry ${e.name} $what (an entry body can override or add functions and properties; an inner class, a delegated or lateinit property is not supported)"); return false }
        for (d in ec.declarations) when (d) {
            is IrSimpleFunction -> if (!d.isFakeOverride && d.body !is IrBlockBody) return no(d, "has function ${d.name} without a block body")
            is IrProperty -> if (!d.isFakeOverride) {
                if (d.isDelegated) return no(d, "has the delegated property ${d.name}" + if (isLazyDelegate(d)) ", which the enum class ${c.name} itself can have `by lazy`, with a `when` on `this` where the entries differ" else "")
                if (d.isLateinit) return no(d, "has the lateinit property ${d.name}")
            }
            is IrClass -> return no(d, "has the inner class ${d.name}")
            else -> {}
        }
        return true
    }

    /** The member of the body of [e] that overrides the member [f] of the enum (a function, or the getter of an overriding property); null when it does not. */
    private fun overrideOf(e: IrEnumEntry, f: IrSimpleFunction): IrSimpleFunction? {
        val ec = e.correspondingClass ?: return null
        // the member [f] of the enum may itself be a fake override of an interface member: the entry overrides it or what it stands for
        val targets = HashSet<IrSimpleFunction>()
        fun collect(x: IrSimpleFunction) { if (targets.add(x)) x.overriddenSymbols.forEach { collect(it.owner) } }
        collect(f)
        fun overrides(o: IrSimpleFunction) = o.overriddenSymbols.any { it.owner in targets }
        for (d in ec.declarations) when (d) {
            is IrSimpleFunction -> if (!d.isFakeOverride && overrides(d)) return d
            is IrProperty -> if (!d.isFakeOverride) listOfNotNull(d.getter, d.setter).firstOrNull { a -> overrides(a) }?.let { return it }
            else -> {}
        }
        return null
    }

    /**
     * A member of the enum that an entry body overrides (or an abstract one): the method switches on the entry and calls the entry's function, the
     * last case of an abstract member being the `default` (Kotlin has made sure that every entry overrides it). A member that has a body of its own
     * runs it for the entries that do not override it.
     *
     * ```go
     * func (o Op) Apply(a int, b int) int {
     *     switch o {
     *     case OpAdd:
     *         return opAddApply(o, a, b)
     *     default:
     *         return opSubApply(o, a, b)
     *     }
     * }
     * ```
     */
    private fun dispatch(c: IrClass, f: IrSimpleFunction, entries: List<IrEnumEntry>, entryNames: List<String>, recv: String, self: GoType): FuncDecl? {
        // P-705: the `toString` that the enum only inherits and an entry overrides is its `String()`, which answers with the name for the other entries
        val inheritedString = f.isFakeOverride && StdlibMembers.anyGoName(f) == "String"
        val name = if (inheritedString) "String" else names.method(f) ?: run { host.unsupported(positioned(f, c), "member ${f.name} has no Go name"); return null }
        val sig = host.bodySignature(f, host.signature(f))
        val at = if (inheritedString) host.pos(c) else host.pos(f)
        val own = (f.body as? IrBlockBody)
        val overrides = entries.mapIndexedNotNull { i, e -> overrideOf(e, f)?.let { Triple(entryNames[i], e, it) } }
        // what runs for the entries that do not override the member: its own body, the default of an interface (a forwarder), the table read of a default getter; nothing when abstract
        val property = f.correspondingPropertySymbol?.owner
        val fallback: List<GoStmt> = when {
            inheritedString && overrides.size == entries.size -> emptyList()
            inheritedString -> listOf(Return(listOf(nameRead(c, Ident(recv), at) ?: return null), at))
            f.isFakeOverride -> forwarder(c, f, recv, self)?.body?.stmts.orEmpty()
            own == null -> emptyList()
            f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && property != null -> accessor(property, f, recv, self)?.body?.stmts ?: return null
            else -> host.functionBody(f, own).stmts
        }
        val cases = ArrayList<CaseClause>()
        for ((k, t) in overrides.withIndex()) {
            val (constant, e, o) = t
            val stmt = entryResult(e, o, sig, recv) ?: return null
            // a member without a result falls out of the switch into the code of the entries that do not override it: the case must return
            val body = if (sig.results.isEmpty() && fallback.isNotEmpty()) listOf(stmt, Return(emptyList(), at)) else listOf(stmt)
            cases += CaseClause(if (fallback.isEmpty() && k == overrides.lastIndex) null else listOf(Ident(constant)), body)
        }
        val body = ArrayList<GoStmt>()
        if (cases.isNotEmpty()) body += Switch(tag = Ident(recv), cases = cases, pos = at)
        body += fallback
        return FuncDecl(Receiver(recv, self), name, sig = sig, body = Block(body, at), pos = at, doc = host.doc(f))
    }

    /** The statement of a case of [dispatch]: the call of the entry's function, or the value of an overriding property that is set by its initialiser. */
    private fun entryResult(e: IrEnumEntry, o: IrSimpleFunction, sig: Signature, recv: String): GoStmt? {
        val at = host.pos(o)
        val property = o.correspondingPropertySymbol?.owner
        // a package variable of the entry: the getter returns it, the setter stores the argument into it
        if (o.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && property != null && isEntryVariable(property)) {
            val variable = QualifiedName.expr(names.field(property) ?: run { host.unsupported(o, "property ${property.name} of enum entry ${e.name} has no Go variable"); return null }, at)
            return if (property.setter === o) Assign(listOf(variable), "=", listOf(host.optOverrideValue(o.parameters.last(), Ident(sig.params.single().name!!))), at) else Return(listOf(host.optOverrideOf(o, variable)), at)
        }
        if (o.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) {
            val field = o.correspondingPropertySymbol?.owner?.backingField
            val init = field?.initializer?.expression ?: run { host.unsupported(o, "enum entry ${e.name}: property ${o.correspondingPropertySymbol?.owner?.name} has no initialiser"); return null }
            val value = host.inFunction(o, o.body as IrBlockBody) { host.exprInto(init, o) } ?: return null
            return Return(listOf(value), at)
        }
        val fn = names.top(o) ?: run { host.unsupported(o, "member ${o.name} of enum entry ${e.name} has no Go name"); return null }
        val call = Call(Ident(fn), listOf<GoExpr>(Ident(recv)) + sig.params.map { Ident(it.name!!) }, ellipsis = sig.variadic, pos = at)
        return if (sig.results.isEmpty()) ExprStmt(call, at) else Return(listOf(call), at)
    }

    /** The package function of a member of an entry body: the entry value is its first parameter, named like the receiver of the enum's methods. */
    private fun entryFunction(f: IrSimpleFunction, recv: String, self: GoType): FuncDecl? {
        val name = names.top(f) ?: run { host.unsupported(f, "member ${f.name} of an enum entry has no Go name"); return null }
        val body = f.body as? IrBlockBody ?: run { host.unsupported(f, "member ${f.name} of an enum entry without a block body"); return null }
        val sig = host.bodySignature(f, host.signature(f))
        return FuncDecl(null, name, sig = Signature(listOf(Param(recv, self)) + sig.params, sig.results, sig.variadic), body = host.functionBody(f, body), pos = host.pos(f))
    }

    /** The call of a member that an enum entry body declares itself (`helper()` of `SUB { fun helper() = ... }`): the package function, the receiver first. */
    private fun entryCall(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
        val fn = names.top(callee) ?: run {
            // P-709: an accessor of a property that overrides a member of the enum is the enum's method, which switches on the entry
            if (callee.correspondingPropertySymbol != null && callee.overriddenSymbols.isNotEmpty()) {
                val args = host.callArgs(c, callee, p) ?: return null
                return entryMemberRead(callee, c.arguments[0], p, args.args)
            }
            host.unsupported(c, "call of ${callee.name}: a property of an enum entry body has no Go form"); return null
        }
        val recvArg = c.arguments[0] ?: run { host.unsupported(c, "member call without a receiver"); return null }
        val args = host.callArgs(c, callee, p) ?: return null
        return Call(Ident(fn), listOf(receiverExpr(recvArg) ?: return null) + args.args, args.ellipsis, pos = p)
    }

    private fun entryMemberRead(accessor: IrSimpleFunction, receiver: IrExpression?, p: SourcePos?, args: List<GoExpr> = emptyList()): GoExpr? {
        // the accessor of the entry is named as the enum's member that it overrides
        val name = accessor.overriddenSymbols.firstOrNull()?.owner?.let(names::method) ?: run { host.unsupported(accessor, "member ${accessor.name} of an enum entry has no Go name"); return null }
        return Call(Selector(receiverExpr(receiver ?: return null) ?: return null, name, p), args, pos = p)
    }

    // ------------------------------------------------------------ enum constructors (S3-04, Q89)

    /**
     * One constructor that runs for an entry, with the values its parameters have (as expressions of the entry's arguments). [statements] are those of its body that are
     * its own: all of them for the primary constructor, those after the `this(...)` for a secondary one. [head] are the statements in front of the `this(...)` [delegation]
     * that evaluate its arguments (P-317), which become the package variables of the entry ([entryArguments], P-321); empty when the arguments are plain expressions.
     * P-323: the entry's own call when its arguments are package variables ([entryArgumentsInVariables]) is a run too: [ctor] is then the function that evaluates them
     * ([EntryCall.host]: the argument function of an entry without a body, the constructor of an entry body), without [statements] of its own.
     */
    private class CtorRun(
        val ctor: IrFunction,
        val args: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>,
        val statements: List<IrStatement>,
        val head: List<IrStatement> = emptyList(),
        val delegation: IrFunctionAccessExpression? = null,
    )

    /** P-321: the synthetic variables that stand for the package variables of [entryArguments] in the substituted IR; a read of one is its Go variable ([capturedRead]). */
    private val entryArgumentVariables = java.util.IdentityHashMap<IrDeclaration, String>()

    /** True for the synthetic variable [d] of an enum entry ([entryArgumentVariables]). */
    fun isEntryValue(d: IrDeclaration): Boolean = d in entryArgumentVariables

    /** P-355: the func literal (entry, call) whose results the synthetic variable of [entryArgumentVariables] is; all variables of one call are initialised together. */
    private val entryArgumentGroups = java.util.IdentityHashMap<IrDeclaration, Pair<IrEnumEntry, IrFunctionAccessExpression>>()

    /** The backing field of the table of the property that [getter] (of the enum [c], possibly a fake override) reads; null for `name`, `ordinal` and members without a table. */
    private fun tableField(c: IrClass, getter: IrSimpleFunction): IrField? {
        var g = getter
        while (g.isFakeOverride) g = g.overriddenSymbols.firstOrNull()?.owner ?: return null
        val property = g.correspondingPropertySymbol?.owner ?: return null
        if (property.parent !== c || property.getter !== g) return null
        return property.backingField
    }

    /**
     * What one entry stores into the table of [property]: [value] is the store of the constructor [run] with the parameters replaced by the entry's values and `this` by
     * the entry ([substitute]). P-359: when [variable] is set (an impure initialiser, [enumInitialiserVariables]) the table holds that package variable of the entry,
     * and [value] is its initialiser.
     */
    private class TableElement(val run: CtorRun, val property: IrProperty, val field: IrField, var value: IrExpression, val fromArgument: Boolean) {
        var variable: org.jetbrains.kotlin.ir.declarations.IrVariable? = null
    }

    /** The [TableElement]s of an enum, per entry in the order of the properties. */
    private class TableElements(private val byEntry: Map<IrEnumEntry, Map<IrField, TableElement>>) {
        fun of(e: IrEnumEntry): Collection<TableElement> = byEntry[e]?.values.orEmpty()
        operator fun get(e: IrEnumEntry, f: IrField): TableElement? = byEntry[e]?.get(f)
        fun all(): List<TableElement> = byEntry.values.flatMap { it.values }

        /** The value the entry [x] gives [f] as it may be read elsewhere: the read of its package variable, or the stored expression itself (not a copy). */
        fun stored(x: IrEnumEntry, f: IrField): IrExpression? {
            val el = get(x, f) ?: return null
            val v = el.variable ?: return el.value
            return org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl(el.value.startOffset, el.value.endOffset, v.type, v.symbol, null)
        }
    }

    /**
     * The [TableElement]s of the enum [c]: for each entry and each property with a table, the store of the first constructor run that makes one (as [enumValue] reads
     * it). P-359: the elements that [enumInitialiserVariables] names get a synthetic variable that stands for their package variable ([capturedRead]). Null after a
     * diagnostic: an initialiser whose value needs statements of the constructor (a temporary of an `if`, the loop of an inlined `map`) has no Go form here.
     */
    private fun tableElements(c: IrClass, entries: List<IrEnumEntry>, runs: List<List<CtorRun>>): TableElements? {
        val fields = LinkedHashMap<IrField, IrProperty>()
        for (d in c.declarations) if (d is IrProperty && !d.isFakeOverride && (!d.isDelegated || isLazyDelegate(d)) && d.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER) d.backingField?.let { fields[it] = d }
        // in entry order (an entry is its own key: IR declarations compare by identity), so that [resolved] runs in a fixed order
        val byEntry = LinkedHashMap<IrEnumEntry, Map<IrField, TableElement>>()
        var ok = true
        val reported = HashSet<IrProperty>()
        for ((i, e) in entries.withIndex()) {
            val found = java.util.IdentityHashMap<IrField, TableElement>()
            for (run in runs[i]) for (store in run.statements) if (store is IrSetField && store.symbol.owner in fields && store.symbol.owner !in found) {
                val property = fields[store.symbol.owner]!!
                if (property.isDelegated && readsConstructorLocal(run, store.value)) { // P-882: `lazy(mode) { .. }` is an `if` over the mode
                    if (reported.add(property)) host.unsupported(property, "property ${property.name} of enum ${c.name}: `lazy` with a mode or a value that it computes first needs statements of the constructor, which a table " +
                        "of the enum cannot hold. Write `by lazy { .. }` without a mode, which computes the value once too")
                    ok = false
                    continue
                }
                if (readsConstructorLocal(run, store.value)) {
                    if (reported.add(property)) host.unsupported(property, "property ${property.name} of enum ${c.name}: its value needs statements of the constructor (an `if`, " +
                        "`when` or `try` as a value, an inlined collection call such as `map` or `sum`, a local of an `init` block), which a table of the enum cannot hold. " +
                        "Compute the value in a function and call that in the initialiser")
                    ok = false
                    continue
                }
                val fromArgument = (store.value as? IrGetValue)?.symbol?.owner.let { it is IrValueParameter && it in run.ctor.parameters }
                found[store.symbol.owner] = TableElement(run, property, store.symbol.owner, substitute(store.value, run.args, e, c, run.ctor), fromArgument)
            }
            // in the order of the properties
            byEntry[e] = fields.keys.mapNotNull { f -> found[f]?.let { f to it } }.toMap(LinkedHashMap())
        }
        if (!ok) return null
        val elements = TableElements(byEntry)
        for ((e, property) in enumInitialiserVariables(c)) {
            val el = elements[e, property.backingField ?: continue] ?: continue
            val name = names.entryInitialiser(e, property) ?: run { host.unsupported(property, "property ${property.name} of enum entry ${e.name} has no Go variable"); return null }
            val v = org.jetbrains.kotlin.ir.builders.declarations.buildVariable(el.run.ctor, property.startOffset, property.endOffset, IrDeclarationOrigin.DEFINED, property.name, el.field.type)
            entryArgumentVariables[v] = name
            el.variable = v
        }
        return elements
    }

    /** True when [value], a store of [run]'s constructor, reads a local that another statement of it declares (a temporary of the statement lowering). */
    private fun readsConstructorLocal(run: CtorRun, value: IrExpression): Boolean {
        val locals = HashSet<org.jetbrains.kotlin.ir.declarations.IrVariable>()
        for (s in run.statements) if (s !== value) s.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (element !== value) element.acceptChildren(this, null) }
            override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable) { locals += declaration; super.visitVariable(declaration) }
        })
        if (locals.isEmpty()) return false
        var found = false
        value.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner in locals) found = true }
        })
        return found
    }

    /**
     * P-355, P-359: [value] (emitted in [parent]) with each read of a property of an entry of the same enum (`A.s`) replaced, in place, by the entry's value for it when
     * that runs nothing (a constant, an operator of such values, a package variable of the entry: `"a"`, `refAS`), recursively; any other read stays (and [initCycleFree]
     * decides). A package variable that reads a table holding it, or a table that reads itself, is a Go initialization cycle; the entry's value is not.
     */
    private fun resolved(c: IrClass, value: IrExpression, parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent, elements: TableElements): IrExpression {
        val vars = entryArgumentVariables.keys.mapTo(HashSet()) { (it as org.jetbrains.kotlin.ir.declarations.IrValueDeclaration).symbol }
        fun resolver(path: Set<Pair<IrEnumEntry, IrField>>): IrElementTransformerVoid = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildren(this, null)
                val x = (expression.arguments.singleOrNull() as? IrGetEnumValue)?.symbol?.owner ?: return expression
                if (x.parent !== c || !stableEntryRead(expression)) return expression
                val field = tableField(c, expression.symbol.owner) ?: return expression
                if (x to field in path) return expression
                val stored = elements.stored(x, field) ?: return expression
                val copy = copied(stored, parent).transform(resolver(path + (x to field)), null)
                return if (entryArgumentPure(copy, vars)) copy else expression
            }
        }
        return value.transform(resolver(emptySet()), null)
    }

    /**
     * P-355: a package variable of an entry may not read a table that holds it (Go: "initialization cycle"). A read of a property of an entry of the same enum
     * (`B(tick("b") + A.s)`) in the statements and the variable arguments of [r] is replaced, in place, by the entry's value for it ([resolved]).
     */
    private fun resolveEntryReads(c: IrClass, r: CtorRun, elements: TableElements) {
        val call = r.delegation ?: return
        val transformer = object : IrElementTransformerVoid() {
            override fun visitExpression(expression: IrExpression): IrExpression = resolved(c, expression, r.ctor, elements)
        }
        for (s in r.head) s.transformChildren(transformer, null)
        val target = call.symbol.owner
        for (p in variableParameters(r.ctor, r.head, call)) {
            val i = target.parameters.indexOf(p)
            call.arguments[i] = call.arguments[i]?.let { resolved(c, it, r.ctor, elements) }
        }
    }

    /**
     * False (after a diagnostic) when the package variables and the tables of [c] depend on each other in a cycle, which Go rejects ("initialization cycle"). The
     * graph follows Go's rule: a table or variable depends on what its expressions read, also through the bodies of the functions they call and the initialisers of
     * the package variables they read. P-355: an argument in a package variable that reads a table holding it. P-359: an impure initialiser in a package variable of the
     * entry that does the same; a table that reads itself (`B(A.s + "!")`: the table `refS` holds `RefA.S() + "!"`, Q842), which first gets the reads of an entry's value
     * resolved ([resolved]: `"a" + "!"`) and is reported when that is not enough (a read through a function, or of a value that runs code).
     */
    private fun initCycleFree(c: IrClass, entries: List<IrEnumEntry>, runs: List<List<CtorRun>>, elements: TableElements): Boolean {
        val tables = LinkedHashSet<IrField>()
        for (d in c.declarations) if (d is IrProperty && !d.isFakeOverride && d.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && !host.setsInInit(d)) d.backingField?.let { tables += it }
        if (tables.isEmpty()) return true
        val groups = LinkedHashMap<Pair<IrEnumEntry, IrFunctionAccessExpression>, Pair<IrEnumEntry, CtorRun>>()
        for ((i, e) in entries.withIndex()) for (r in runs[i]) r.delegation?.let { groups[e to it] = e to r }
        // P-359: the package variables of impure initialisers, a node each
        val initVars = LinkedHashMap<org.jetbrains.kotlin.ir.declarations.IrVariable, Pair<IrEnumEntry, TableElement>>()
        for (e in entries) for (el in elements.of(e)) el.variable?.let { initVars[it] = e to el }
        val entryClasses = entries.mapNotNull { it.correspondingClass }
        // what [root] reads: tables (their fields), groups of variables and initialiser variables, through called functions and read package variables
        fun reads(root: IrElement): Set<Any> {
            val out = LinkedHashSet<Any>()
            val seen = HashSet<IrDeclaration>()
            val visitor = object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) {
                    val owner = expression.symbol.owner
                    entryArgumentGroups[owner]?.let { out += it }
                    if (owner in initVars) out += owner
                }
                override fun visitFieldAccess(expression: IrFieldAccessExpression) {
                    val f = expression.symbol.owner
                    if (f in tables) out += f
                    else if (f.isStatic && seen.add(f)) f.initializer?.acceptVoid(this)
                    super.visitFieldAccess(expression)
                }
                override fun visitMemberAccess(expression: org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression<*>) {
                    val callee = expression.symbol.owner
                    if (callee is IrSimpleFunction) tableField(c, callee)?.let { out += it }
                    if (callee is IrFunction) follow(callee)
                    super.visitMemberAccess(expression)
                }
                fun follow(f: IrFunction) {
                    if (!seen.add(f)) return
                    f.body?.acceptVoid(this)
                    if (f is IrSimpleFunction) {
                        var real: IrSimpleFunction = f
                        while (real.isFakeOverride) real = real.overriddenSymbols.firstOrNull()?.owner ?: break
                        if (real !== f) follow(real)
                        // a member of the enum dispatches to the overrides of the entry bodies
                        for (ec in entryClasses) for (d in ec.declarations) {
                            val members = when (d) { is IrSimpleFunction -> listOf(d); is IrProperty -> listOfNotNull(d.getter, d.setter); else -> emptyList() }
                            for (m in members) if (m.overriddenSymbols.any { it.owner === real || it.owner === f }) follow(m)
                        }
                    }
                }
            }
            root.acceptVoid(visitor)
            return out
        }
        // the statements, the variable arguments and the parameter values that a group's func literal reads
        val sources = LinkedHashMap<Pair<IrEnumEntry, IrFunctionAccessExpression>, List<IrElement>>()
        for ((key, v) in groups) {
            val r = v.second
            val call = r.delegation!!
            val target = call.symbol.owner
            val args = variableParameters(r.ctor, r.head, call).mapNotNull { call.arguments.getOrNull(target.parameters.indexOf(it)) }
            sources[key] = r.head + args + r.ctor.parameters.mapNotNull { r.args[it.symbol] }
        }
        val edges = LinkedHashMap<Any, Set<Any>>()
        fun tableElements(t: IrField): List<Pair<IrEnumEntry, TableElement>> = entries.mapNotNull { x -> elements[x, t]?.let { x to it } }
        // a table element reads its package variable (P-359) or its value
        fun elementReads(el: TableElement): Set<Any> = el.variable?.let { setOf<Any>(it) } ?: reads(el.value)
        fun buildEdges() {
            edges.clear()
            for (t in tables) edges[t] = tableElements(t).flatMapTo(LinkedHashSet()) { elementReads(it.second) }
            for ((key, src) in sources) edges[key] = src.flatMapTo(LinkedHashSet()) { reads(it) }
            for ((v, owner) in initVars) edges[v] = reads(owner.second.value)
        }
        fun reaches(from: Any, goal: Any, through: (Any) -> Boolean = { true }): Boolean {
            val seen = HashSet<Any>()
            val stack = ArrayDeque<Any>().apply { add(from) }
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                if (n === goal || n == goal) return true
                if (seen.add(n) && through(n)) edges[n]?.let { stack.addAll(it) }
            }
            return false
        }
        buildEdges()
        // P-359: a table element that reads what leads back to its own table reads the entry's value instead, where that runs nothing (`B(A.s + "!")`: `"a" + "!"`)
        var changed = false
        for (t in tables) for ((_, el) in tableElements(t)) if (el.variable == null && reads(el.value).any { reaches(it, t) }) {
            val before = el.value
            el.value = resolved(c, el.value, el.run.ctor, elements)
            if (el.value !== before) changed = true
        }
        if (changed) buildEdges()
        var ok = true
        for ((key, v) in groups) {
            val (e, _) = v
            val culprit = sources[key]!!.firstOrNull { src -> reads(src).any { t -> t is IrField && reaches(t, key) } } ?: continue
            val property = reads(culprit).first { t -> t is IrField && reaches(t, key) }.let { (it as IrField).correspondingPropertySymbol?.owner?.name }
            host.unsupported(culprit, "enum entry ${e.name}: an argument that runs code reads the property $property of ${c.name}, whose table holds this argument " +
                "(a Go initialization cycle). Compute the value in a top-level val and pass that, or pass the inputs of $property instead of reading it")
            ok = false
        }
        val initReported = HashSet<IrProperty>()
        for ((v, owner) in initVars) {
            val (e, el) = owner
            if (el.property in initReported) continue
            val read = reads(el.value).firstOrNull { t -> t is IrField && reaches(t, v) } as? IrField ?: continue
            initReported += el.property
            host.unsupported(el.value, "enum entry ${e.name}: the initialiser of ${el.property.name} reads the property ${read.correspondingPropertySymbol?.owner?.name} of ${c.name}, " +
                "whose table holds this value (a Go initialization cycle). Compute the value in a function that does not read ${el.property.name}, or pass it as an argument")
            ok = false
        }
        // a cycle of tables alone (the ones through a variable are reported above): once per cycle
        val reported = HashSet<IrField>()
        val tablesOnly: (Any) -> Boolean = { it is IrField }
        for (t in tables) if (t !in reported) {
            val (x, el) = tableElements(t).firstOrNull { (_, el) -> el.variable == null && reads(el.value).any { it is IrField && reaches(it, t, tablesOnly) } } ?: continue
            val read = reads(el.value).first { it is IrField && reaches(it, t, tablesOnly) } as IrField
            for (u in tables) if (reaches(t, u, tablesOnly) && reaches(u, t, tablesOnly)) reported += u
            val what = if (el.fromArgument) "the argument for ${el.property.name}" else "the initialiser of ${el.property.name}"
            host.unsupported(el.value, "enum entry ${x.name}: $what reads the property ${read.correspondingPropertySymbol?.owner?.name} of ${c.name}, " +
                "whose table holds this value (a Go initialization cycle). Read a value that runs no code (a constant, an argument of the entry), or compute it in a function " +
                "that does not read ${el.property.name}")
            ok = false
        }
        return ok
    }

    /**
     * The constructors that run for the entry [e], the first to run first: the primary one, then each secondary one that delegates to it. An entry with
     * a body constructs through its own class, which only calls the enum's constructor. Null after a diagnostic.
     */
    private fun entryRuns(c: IrClass, e: IrEnumEntry): List<CtorRun>? {
        // the constructor of an entry body calls the enum's constructor after the statements its arguments need; the rest is the initialisers of the body (entryBodyInit)
        val own = entryCall(c, e) ?: run { host.unsupported(e, "enum entry ${e.name}: its constructor does not call a constructor of ${c.name}"); return null }
        // P-323: arguments that need statements (or have effects, next to such entries) are evaluated once, into package variables of the entry
        if (entryArgumentsInVariables(c, e)) return viaVariables(c, e, own.host!!, emptyMap(), emptyList(), own.head, own.call)
        return runsOf(c, e, own.call, emptyMap())
    }

    private fun runsOf(c: IrClass, e: IrEnumEntry, call: IrFunctionAccessExpression, outer: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>): List<CtorRun>? {
        val ctor = call.symbol.owner as? IrConstructor ?: return null
        val args = HashMap<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>()
        for ((i, p) in ctor.parameters.withIndex()) {
            val a = call.arguments.getOrNull(i) ?: run { host.unsupported(e, "enum entry ${e.name} omits the argument for ${p.name}"); return null }
            args[p.symbol] = substitute(a, outer, e, c, ctor)
        }
        return runsWith(c, e, ctor, args)
    }

    /** [runsOf] of the constructor [ctor] whose parameters have the values [args]. */
    private fun runsWith(c: IrClass, e: IrEnumEntry, ctor: IrConstructor, args: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>): List<CtorRun>? {
        val body = ctor.body as? IrBlockBody ?: run { host.unsupported(e, "enum constructor without a body"); return null }
        val (head, delegation, rest) = enumDelegation(c, body)
        if (delegation == null) return listOf(CtorRun(ctor, args, body.statements))
        // a secondary constructor delegates to another constructor of the enum: that one runs first
        if (!delegationInVariables(ctor, head, delegation)) return (runsOf(c, e, delegation, args) ?: return null) + CtorRun(ctor, args, rest)
        // P-321, P-355: the arguments need statements (P-317) or run code: they are evaluated once, into package variables of the entry, which the delegated constructor reads
        return viaVariables(c, e, ctor, args, rest, head, delegation)
    }

    /**
     * The runs of the constructor that [delegation] calls, whose parameters read the package variables of the entry [e] that hold its arguments ([entryArguments]), and
     * last the run of [fn] that evaluates them: [head] and the call itself, with the values [args] of [fn]'s parameters, then [rest] (P-321, P-323).
     */
    private fun viaVariables(c: IrClass, e: IrEnumEntry, fn: IrFunction, args: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>, rest: List<IrStatement>,
                             head: List<IrStatement>, delegation: IrFunctionAccessExpression): List<CtorRun>? {
        val target = delegation.symbol.owner as? IrConstructor ?: run { host.unsupported(delegation, "enum entry ${e.name}: the call of no constructor of ${c.name}"); return null }
        val reads = HashMap<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>()
        val vars = variableParameters(fn, head, delegation)
        for ((i, p) in target.parameters.withIndex()) {
            // P-355: a pure argument stays in the tables, with the values of [fn]'s parameters
            if (p !in vars) {
                val a = delegation.arguments.getOrNull(i) ?: run { host.unsupported(e, "enum entry ${e.name} omits the argument for ${p.name}"); return null }
                reads[p.symbol] = substitute(a, args, e, c, target)
                continue
            }
            val name = names.entryArgument(e, p) ?: run { host.unsupported(delegation, "enum entry ${e.name}: the argument for ${p.name} has no Go variable"); return null }
            val v = org.jetbrains.kotlin.ir.builders.declarations.buildVariable(fn, p.startOffset, p.endOffset, IrDeclarationOrigin.DEFINED, p.name, p.type)
            entryArgumentVariables[v] = name
            entryArgumentGroups[v] = e to delegation
            reads[p.symbol] = org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl(delegation.startOffset, delegation.endOffset, p.type, v.symbol, null)
        }
        return (runsWith(c, e, target, reads) ?: return null) + CtorRun(fn, args, rest, head, delegation)
    }

    /**
     * P-321: `var tagALabel = func() string { ...; return result }()`, the package variables (one per parameter of the delegated constructor, `var a, b = func() (A, B)` for
     * several) that hold the arguments of the `this(...)` of [r] for the entry [e], evaluated once by the statements in front of the call (P-317) and the arguments
     * themselves, in Kotlin's order. The parameters of [r]'s constructor that they read are locals with the entry's values. Go initialises the variables before the
     * tables and the `init()` that read them (package initialisation follows the dependencies). Null after a diagnostic.
     */
    private fun entryArguments(e: IrEnumEntry, r: CtorRun): VarDecl? {
        val call = r.delegation ?: return null
        val target = call.symbol.owner as? IrConstructor ?: return null
        val at = host.pos(call)
        // P-355: without statements only the arguments that are not pure; the others stay in the tables (viaVariables)
        val params = variableParameters(r.ctor, r.head, call)
        val vars = params.map { names.entryArgument(e, it) ?: return null }
        val types = params.map { host.goType(it, it.type) ?: return null }
        val arguments = params.map { p -> call.arguments.getOrNull(target.parameters.indexOf(p)) }
        // the parameters of the secondary constructor that its argument code reads
        val read = HashSet<IrDeclaration>()
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { read += expression.symbol.owner }
        }
        r.head.forEach { it.acceptVoid(visitor) }
        arguments.forEach { it?.acceptVoid(visitor) }
        // what the func literal prints: the values of the parameters it reads (copies, P-359), the statements and the arguments
        val printed = r.ctor.parameters.filter { it in read }.mapNotNull { r.args[it.symbol] } + r.head + arguments.filterNotNull()
        val lit = host.inFunction(r.ctor, emitted(printed, call.type)) {
            val stmts = ArrayList<GoStmt>()
            for (p in r.ctor.parameters) if (p in read) {
                val local = host.valueRead(call, p) as? Ident ?: run { host.unsupported(call, "enum entry ${e.name}: parameter ${p.name} has no Go name"); return@inFunction null }
                val value = host.exprAs(r.args[p.symbol] ?: return@inFunction null, p.type) ?: return@inFunction null
                // an untyped constant keeps the parameter's type (`var n int64 = 1` for a `Long`, not `n := 1`)
                stmts += if (TypeMapper.fqName(p.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(value) && !host.hasOwnGoType(r.args[p.symbol]!!, value, p.type)) Assign(listOf(local), ":=", listOf(value), at)
                else VarStmt(local.name, host.goType(p, p.type) ?: return@inFunction null, value, at)
            }
            for (s in r.head) host.statement(s, stmts)
            val results = ArrayList<GoExpr>()
            for ((i, p) in params.withIndex()) {
                val arg = arguments[i] ?: run { host.unsupported(call, "enum entry ${e.name} omits the argument for ${p.name}"); return@inFunction null }
                if (arg.type.isNothing()) { host.unsupported(arg, "enum entry ${e.name}: an argument of type Nothing (it never has a value for ${p.name})"); return@inFunction null } // P-496
                results += host.exprAs(arg, p.type) ?: return@inFunction null
            }
            stmts += Return(results, at)
            FuncLit(Signature(emptyList(), types.map { Param(null, it) }), Block(stmts, at), at)
        } ?: return null
        return VarDecl(vars.first(), init = Call(lit, emptyList(), pos = at), pos = at, more = vars.drop(1))
    }

    /**
     * A copy of [expr] with the parameters in [args] replaced by their values and `this` of the enum by the entry [e] (so `val label = name` reads `ColorRed.String()`).
     * The declarations in it (a lambda's function, its locals) are those of [parent], the function in whose context the copy is printed (P-359: a copy without a parent
     * made a lambda with a `try` overflow the stack when the code generator asked for it).
     */
    private fun substitute(expr: IrExpression, args: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>, e: IrEnumEntry, c: IrClass,
                           parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent): IrExpression {
        val self = c.thisReceiver!!
        return copied(expr, parent).transform(object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                if (expression.symbol == self.symbol) return IrGetEnumValueImpl(e.startOffset, e.endOffset, self.type, e.symbol)
                return args[expression.symbol]?.let { copied(it, parent) } ?: expression
            }
        }, null)
    }

    /** A copy of [e] in [parent] whose locals have the Go names of those of [e] (P-851). */
    private fun copied(e: IrExpression, parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent): IrExpression = e.deepCopyWithSymbols(parent).also { names.nameCopy(e, it) }

    /**
     * P-359: the IR that [ClassHost.inFunction] analyses for code printed from copies ([substitute]): the copies themselves, whose locals (the `it` of an inlined `map` in
     * a lambda argument) are not those of the constructor's body, so their reads would be unknown to the code generator (`for range` without its variable).
     */
    private fun emitted(statements: List<IrStatement>, type: IrType): IrExpression {
        val holder = org.jetbrains.kotlin.ir.expressions.impl.IrCompositeImpl(org.jetbrains.kotlin.ir.UNDEFINED_OFFSET, org.jetbrains.kotlin.ir.UNDEFINED_OFFSET, type)
        holder.statements.addAll(statements)
        return holder
    }

    /**
     * The value that the entry [e] gives the property [p]: the value of the constructor's store into the field, with the constructor parameters
     * replaced by the entry's arguments and `this` by the entry itself.
     */
    private fun enumValue(c: IrClass, e: IrEnumEntry, elements: TableElements, field: IrField, p: IrProperty): GoExpr? {
        val el = elements[e, field] ?: run { host.unsupported(p, "property ${p.name} of enum ${c.name} is not set by the constructor of ${e.name}"); return null }
        // P-359: the package variable of the entry's impure initialiser
        el.variable?.let { return Ident(entryArgumentVariables[it]!!, host.pos(p)) }
        return host.inFunction(el.run.ctor, emitted(listOf(el.value), el.value.type)) { host.exprAs(el.value, field.type) }
    }

    /**
     * P-359: `var atBAt = Calls`, the package variable of the entry [e] that holds the value of an impure initialiser of the enum body ([enumInitialiserVariables]),
     * declared after the entry's argument variables: Go evaluates it right after them and before the next entry's (an initialiser that runs code or reads a `var` runs
     * per entry, as in Kotlin, not table by table after the arguments of all entries). Its type is written where Go would type the value otherwise (`var eAX int64 = 10 / 2`).
     */
    private fun initialiserVariable(e: IrEnumEntry, el: TableElement): VarDecl? {
        val v = el.variable ?: return null
        val name = entryArgumentVariables[v] ?: return null
        val at = host.pos(el.property)
        val value = host.inFunction(el.run.ctor, emitted(listOf(el.value), el.value.type)) { host.exprAs(el.value, el.field.type) } ?: return null
        val typed = TypeMapper.fqName(el.field.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(value) && !host.hasOwnGoType(el.value, value, el.field.type)
        return VarDecl(name, if (typed) null else host.goType(el.property, el.field.type) ?: return null, value, at)
    }

    /**
     * The statements of the enum's constructors that are not the store of a property (an `init { println(..) }` block, the body of a secondary
     * constructor), for the entry [e], appended to [out]. They run once per entry, in entry order, in the Go `init()` of the package (before `main`; a Kotlin enum
     * runs them when it is first used, Q89). False after a diagnostic.
     */
    private fun enumInitStatements(c: IrClass, e: IrEnumEntry, runs: List<CtorRun>, out: MutableList<GoStmt>): Boolean {
        for (run in runs) {
            val statements = run.statements.filter { s ->
                !(s is IrSetField && s.symbol.owner.correspondingPropertySymbol?.owner?.parent === c) && s !is IrEnumConstructorCall && s !is IrDelegatingConstructorCall && s !is org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
            }
            if (statements.isEmpty()) continue
            val copies = substituteStatements(statements, run.args, e, c, run.ctor)
            val ok = host.inFunction(run.ctor, emitted(copies, c.defaultType)) {
                val reported = ArrayList<GoStmt>()
                for (s in copies) host.statement(s, reported)
                // the locals of one entry's init block must not clash with those of the next entry
                if (statements.any { it is org.jetbrains.kotlin.ir.declarations.IrVariable }) out += Block(reported, host.pos(e)) else out += reported
                true
            }
            if (ok != true) return false
        }
        return true
    }

    /**
     * The state of the body of the entry [e] (P-21, Q193): a package variable for each property that is one ([isEntryVariable]), and the statements of the
     * property initialisers and `init { }` blocks, in declaration order, appended to [out] (after the enum's own constructor statements of the entry, as Kotlin
     * runs them). `this` of the body is the entry itself. False after a diagnostic.
     * P-703: a variable has its value in its declaration, so that a package variable of the program may read it; in the `init()` only when code of the constructor or of
     * the body runs before it for this entry, or when its initialiser leads back to it ([entryValueCycle]; Go: "initialization cycle"). A default value (`var n = 0`) behind
     * such code is not stored, as on the JVM ([isDefault]).
     */
    private fun entryBodyInit(c: IrClass, e: IrEnumEntry, entries: List<IrEnumEntry>, runs: List<List<CtorRun>>, elements: TableElements, vars: MutableList<GoDecl>, out: MutableList<GoStmt>, codeBefore: Boolean): Boolean {
        var first = !codeBefore
        val ec = e.correspondingClass ?: return true
        val ctor = ec.declarations.filterIsInstance<IrConstructor>().firstOrNull() ?: return true
        val ctorBody = ctor.body as? IrBlockBody ?: return true
        val reported = ArrayList<GoStmt>()
        var ok = true
        fun entryThis(s: IrStatement): IrStatement {
            val self = ec.thisReceiver!!
            // in place: the locals of the body keep their names (nothing else reads the body of an entry)
            return s.transform(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression =
                    if (expression.symbol == self.symbol) IrGetEnumValueImpl(e.startOffset, e.endOffset, c.defaultType, e.symbol) else expression
            }, null) as IrStatement
        }
        for (d in ec.declarations) when (d) {
            is IrProperty -> if (!d.isFakeOverride && isEntryVariable(d)) {
                val field = d.backingField ?: continue
                val name = names.field(d) ?: run { host.unsupported(d, "property ${d.name} of enum entry ${e.name} has no Go variable"); ok = false; continue }
                val type = host.goType(d, field.type) ?: run { ok = false; null } ?: continue
                val init = field.initializer?.expression
                if (init == null || isDefault(field, init)) { vars += VarDecl(name, type, pos = host.pos(d)); continue }
                if (first && !entryValueCycle(c, d, init, entries, runs, elements)) {
                    val value = host.inFunction(ctor, ctorBody) { host.exprAs(entryThis(init) as IrExpression, field.type) }
                    if (value == null) { ok = false; continue }
                    val typed = TypeMapper.fqName(field.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(value) && !host.hasOwnGoType(init, value, field.type)
                    vars += VarDecl(name, if (typed) null else type, value, host.pos(d))
                    continue
                }
                first = false
                entryInitFields += field
                vars += VarDecl(name, type, pos = host.pos(d))
                val value = host.inFunction(ctor, ctorBody) { host.exprAs(entryThis(init) as IrExpression, field.type) }
                if (value == null) { ok = false; continue }
                reported += Assign(listOf(Ident(name, host.pos(d))), "=", listOf(value), host.pos(d))
            }
            is IrSimpleFunction -> if (d.origin == GoktOrigins.INIT_BLOCK) {
                val block = d.body as? IrBlockBody ?: continue
                first = false
                val done = host.inFunction(d, block) {
                    val locals = ArrayList<GoStmt>()
                    for (s in block.statements) host.statement(entryThis(s), locals)
                    // the locals of one `init` block must not clash with those of the next one
                    if (block.statements.any { it is org.jetbrains.kotlin.ir.declarations.IrVariable }) reported += Block(locals, host.pos(d)) else reported += locals
                    true
                }
                if (done != true) ok = false
            }
            else -> {}
        }
        out += reported
        return ok
    }

    /** P-703: the properties of entry bodies whose package variables the Go `init()` sets. */
    private val entryInitFields = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrField, Boolean>())

    /**
     * P-703: true when [init], the initialiser of the property [d] of an entry body of the enum [c], leads back to [d] by Go's rule for package variables: through the bodies
     * of the functions it calls, the package variables it reads and the tables of the enum; also when it reads a variable that only the Go `init()` sets ([entryInitFields]).
     */
    private fun entryValueCycle(c: IrClass, d: IrProperty, init: IrExpression, entries: List<IrEnumEntry>, runs: List<List<CtorRun>>, elements: TableElements): Boolean {
        val seen = HashSet<IrDeclaration>()
        var found = false
        init.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFieldAccess(expression: IrFieldAccessExpression) { field(expression.symbol.owner); super.visitFieldAccess(expression) }
            override fun visitMemberAccess(expression: org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression<*>) {
                (expression.symbol.owner as? IrFunction)?.let(::follow)
                super.visitMemberAccess(expression)
            }
            fun field(f: IrField) {
                if (f === d.backingField || f in entryInitFields) found = true
                if (!seen.add(f)) return
                f.initializer?.acceptVoid(this)
                if (f.correspondingPropertySymbol?.owner?.parent !== c) return
                for (x in entries) elements[x, f]?.value?.acceptVoid(this)
                for (r in runs.flatten()) if (r.delegation != null) { r.head.forEach { it.acceptVoid(this) }; r.delegation.acceptVoid(this) }
            }
            fun follow(f: IrFunction) {
                if (found || !seen.add(f)) return
                f.body?.acceptVoid(this)
                if (f !is IrSimpleFunction) return
                var real: IrSimpleFunction = f
                while (real.isFakeOverride) real = real.overriddenSymbols.firstOrNull()?.owner ?: break
                if (real !== f) follow(real)
                f.correspondingPropertySymbol?.owner?.takeIf { f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }?.backingField?.let(::field)
                if ((f.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS) for (x in (f.parent as IrClass).declarations) if (x is IrEnumEntry) overrideOf(x, f)?.let(::follow)
            }
        })
        return found
    }

    /** Copies of [list] as [substitute] makes one of an expression, all at once: a local that one statement declares is read by the next (P-851). */
    private fun substituteStatements(list: List<IrStatement>, args: Map<org.jetbrains.kotlin.ir.symbols.IrValueSymbol, IrExpression>, e: IrEnumEntry, c: IrClass,
                                     parent: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent): List<IrStatement> =
        (substitute(emitted(list, c.defaultType), args, e, c, parent) as IrContainerExpression).statements

    private fun userInterface(t: IrType): IrClass? = TypeMapper.userClass(t)?.takeIf { it.kind == ClassKind.INTERFACE }

    /** The superclass that [t] names when it is an open class of the user's code (a class cannot extend a final one). */
    private fun userSuperclass(t: IrType): IrClass? = TypeMapper.userClass(t)?.takeIf { it.kind == ClassKind.CLASS && TypeMapper.isOpenClass(it) }

    /** The default body (in an interface) that the member [f], possibly a fake override, runs; null when it has none. */
    private fun defaultTarget(f: IrSimpleFunction): IrSimpleFunction? {
        if (!f.isFakeOverride) return f.takeIf { it.body != null && (it.parent as? IrClass)?.let { p -> p.kind == ClassKind.INTERFACE && isUserClass(p) } == true }
        // inherited from a superclass: the Go method set of the embedded struct has it (or its forwarder does)
        if (f.overriddenSymbols.any { o -> (o.owner.parent as? IrClass)?.kind == ClassKind.CLASS }) return null
        return f.overriddenSymbols.firstNotNullOfOrNull { defaultTarget(it.owner) }
    }

    /**
     * What a class inherits from an interface default is a method of its own that calls the package function:
     * `func (c *Circle) Describe() string { return shape_describe(c) }` (Go has no inherited bodies). null for anything else (what a
     * class inherits from `Any`, abstract members).
     */
    private fun forwarder(c: IrClass, f: IrSimpleFunction, recv: String, self: GoType): FuncDecl? {
        val target = defaultTarget(f) ?: return null
        val name = names.method(f) ?: return null
        val fn = names.defaultFunction(target) ?: return null
        // the default body of a generic interface is a generic function: the forwarder names the type arguments of the interface as this class sees them,
        // and has the signature of the fake override, whose types are those arguments substituted (Source<Int> gives `Next() int`)
        val iface = target.parent as? IrClass
        val generic = iface != null && iface.typeParameters.isNotEmpty()
        val targs = if (generic) interfaceArguments(c.defaultType, iface, c) ?: return null else emptyList()
        val sig = host.signature(if (generic) f else target)
        // the parameter names of the interface method, unless one of them is the receiver's name
        val params = sig.params.map { if (it.name == recv) Param(recv + "_", it.type) else it }
        // an open class passes its most-derived value: the default body calls members that a subclass may implement
        val self0: GoExpr = if (TypeMapper.isOpenClass(c)) selfRead(c, Ident(recv), null) else Ident(recv)
        val call = Call(QualifiedName.expr(fn), listOf(self0) + params.map { Ident(it.name!!) }, ellipsis = sig.variadic, targs = targs)
        val at = host.pos(c)
        val stmt: GoStmt = if (sig.results.isEmpty()) ExprStmt(call.copy(pos = at), at) else Return(listOf(call.copy(pos = at)), at)
        return FuncDecl(Receiver(recv, self), name, sig = Signature(params, sig.results, sig.variadic), body = Block(listOf(stmt), at), pos = at)
    }

    /** The Go type arguments of [iface] as the type [t] sees it (`Box<Int>` implements `Source<Int>`: `int`); null after a diagnostic. */
    private fun interfaceArguments(t: IrType, iface: IrClass, at: IrElement): List<GoType>? {
        val sup = generics.supertypeOf(t, iface) as? IrSimpleType ?: run { host.unsupported(at, "${iface.name} is not a supertype of ${TypeMapper.typeText(t)}"); return null }
        return sup.arguments.map { a -> TypeMapper.typeArgument((a as? IrTypeProjection)?.type ?: run { host.unsupported(at, "star projection as a type argument of ${iface.name}"); return null }) ?: run { host.unsupported(at, "type argument of ${iface.name} has no Go type"); return null } }
    }

    private fun genericMember(f: IrSimpleFunction): String =
        "generic member ${f.name} of ${(f.parent as? IrClass)?.name}: a Go method and a Go interface method cannot have type parameters, and a lifted package function cannot dispatch " +
            "virtually, so a generic member must be a final member of a final class"

    /** The default accessor of a property that is part of a method set: `func (c *C) X() T { return c.x_ }`, `func (c *C) SetX(v T) { c.x_ = v }`. */
    private fun accessor(p: IrProperty, a: IrSimpleFunction, recv: String, self: GoType): FuncDecl? {
        val name = names.method(a) ?: run { host.unsupported(p, "property ${p.name} has no Go accessor name"); return null }
        val fieldName = names.field(p) ?: return null
        if (p.isLateinit) return lateinitAccessor(p, a, name, fieldName, recv, self)
        // an enum property is a table indexed by the entry
        val field: GoExpr = if ((p.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS) Index(Ident(fieldName), listOf(Ident(recv))) else Selector(Ident(recv), fieldName)
        if (p.setter === a) {
            val type = host.declType(p, a.parameters.last()) ?: return null
            val v = if (recv == "v") "v_" else "v"
            return FuncDecl(Receiver(recv, self), name, sig = Signature(listOf(Param(v, type))), body = Block(listOf(Assign(listOf(field), "=", listOf(host.optOverrideValue(a.parameters.last(), Ident(v))), host.pos(p))), host.pos(p)), pos = host.pos(p))
        }
        val type = host.declType(p, a) ?: return null
        return FuncDecl(Receiver(recv, self), name, sig = Signature(emptyList(), listOf(Param(null, type))), body = Block(listOf(Return(listOf(host.optOverrideOf(a, field)), host.pos(p))), host.pos(p)), pos = host.pos(p), doc = host.doc(p))
    }

    /**
     * The accessors of a `lateinit` property (P-09, Q85): the getter throws `UninitializedPropertyAccessException` while the property is unset, the setter
     * marks it set. Unset is `x_ == nil` for a pointer, else the flag field `xSet` (a string or a slice has no value that means unset).
     *
     * ```go
     * func (h *Holder) Name() string { if !h.nameSet { rt.LateinitFailed("name") }; return h.name_ }
     * func (h *Holder) SetName(v string) { h.name_ = v; h.nameSet = true }
     * ```
     */
    private fun lateinitAccessor(p: IrProperty, a: IrSimpleFunction, name: String, fieldName: String, recv: String, self: GoType): FuncDecl? {
        val at = host.pos(p)
        val field = Selector(Ident(recv), fieldName)
        val flag = names.lateinitFlag(p)?.let { Selector(Ident(recv), it) }
        if (p.setter === a) {
            val type = host.goType(p, a.parameters.last().type) ?: return null
            val v = if (recv == "v") "v_" else "v"
            val body = mutableListOf<GoStmt>(Assign(listOf(field), "=", listOf(Ident(v)), at))
            if (flag != null) body += Assign(listOf(flag), "=", listOf(Ident("true")), at)
            return FuncDecl(Receiver(recv, self), name, sig = Signature(listOf(Param(v, type))), body = Block(body, at), pos = at)
        }
        val type = host.goType(p, a.returnType) ?: return null
        val unset: GoExpr = if (flag != null) Unary("!", flag, at) else Binary("==", field, Ident("nil"), at)
        val fail = ExprStmt(Call(Selector(Ident(host.importPkg(Templates.RT)), "LateinitFailed"), listOf(BasicLit.string(p.name.asString(), at)), pos = at), at)
        return FuncDecl(Receiver(recv, self), name, sig = Signature(emptyList(), listOf(Param(null, type))),
            body = Block(listOf(If(cond = unset, then = Block(listOf(fail), at), pos = at), Return(listOf(field), at)), at), pos = at, doc = host.doc(p))
    }

    /**
     * `::x.isInitialized` (P-09, Q85): the test of a `lateinit` property of a class of the user's code, the flag field or the nil comparison of its field.
     * Null (without a diagnostic) when [c] is another call; null after a diagnostic when the reference is not of that form.
     */
    fun isInitializedCall(c: IrCall): GoExpr? {
        val callee = c.symbol.owner
        if (callee.correspondingPropertySymbol?.owner?.name?.asString() != "isInitialized" || (callee.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() != "kotlin") return null
        val ref = c.arguments.filterNotNull().firstOrNull { it is org.jetbrains.kotlin.ir.expressions.IrPropertyReference } as? org.jetbrains.kotlin.ir.expressions.IrPropertyReference
        val prop = ref?.symbol?.owner
        // a top-level `lateinit var`, or that of a companion, is the holder `rt.Lateinit[T]` (P-21, Q193, P-701)
        if (prop != null && TypeMapper.isPackageLateinit(prop)) {
            // Kotlin allows the test only in the companion itself, which has started then: the holder of a lazy one is a variable beside it
            val holder = QualifiedName.expr((if (isLazyCompanionProperty(prop)) names.companionValue(prop) else names.property(prop)) ?: run { host.unsupported(c, "property ${prop.name} has no Go name"); return null }, host.pos(c))
            return Call(Selector(holder, "IsSet", host.pos(c)), emptyList(), pos = host.pos(c))
        }
        if (prop == null || !prop.isLateinit || !isUserClass(prop.parent as? IrClass ?: return run { host.unsupported(c, "isInitialized of a lateinit property that is not a member of a class or a package"); null })) {
            host.unsupported(c, "isInitialized of a property that is not a lateinit member of a class of the user's code, or a top-level lateinit"); return null
        }
        val recv = ref.arguments.firstNotNullOfOrNull { it } ?: run { host.unsupported(c, "isInitialized of a property reference without a receiver"); return null }
        val field = Selector(receiverExpr(recv) ?: return null, names.field(prop) ?: return null, host.pos(c))
        return names.lateinitFlag(prop)?.let { Selector(receiverExpr(recv) ?: return null, it, host.pos(c)) } ?: Binary("!=", field, Ident("nil"), host.pos(c))
    }

    /**
     * Every method of a Go interface that [c] names has a member of [c] that implements it (S5-08). The frontend does not ask for it: the members of an `external`
     * interface are not abstract, so a class that forgets one would reach `go vet` as "missing method"; this is the message at the class instead.
     */
    private fun implementsGoInterfaces(c: IrClass): Boolean {
        if (c.kind == ClassKind.INTERFACE) return true // the implementers are checked: an interface only passes the Go interface on
        val own = c.declarations.filterIsInstance<IrSimpleFunction>()
        val implemented = own.filter { !it.isFakeOverride }.mapNotNull { GoImplements.stubMethod(it)?.name }.toSet()
        // a member that the class inherits from a Kotlin superclass satisfies the Kotlin compiler, but Go sees no method of the class (Q165): the member of the superclass
        // has the exported Go name `Write` with its Kotlin signature, which the wrapper of the Go signature cannot share, so the class has to declare the member itself
        val inherited = own.filter { f -> f.isFakeOverride && f.overriddenSymbols.any { o -> (o.owner.parent as? IrClass)?.let { !GoStub.isStubClass(it) } == true } }.mapNotNull { f -> GoImplements.stubMethod(f)?.name?.let { it to f } }.toMap()
        // a Go method that a Kotlin superclass already implements (its struct has it, and the class embeds the struct)
        val fromSuper = generateSequence(superclass(c)) { superclass(it) }.flatMap { k -> k.declarations.filterIsInstance<IrSimpleFunction>().filter { !it.isFakeOverride }.mapNotNull { GoImplements.stubMethod(it)?.name } }.toSet()
        // two Go interfaces that both have a method of this name but with another signature: one Go method cannot be both (reported alone, the rest is noise)
        val seen = LinkedHashMap<String, Pair<String, List<Any?>>>()
        for (iface in GoImplements.reachable(c)) {
            val ifaceName = "${GoStub.of(iface)?.pkg}.${GoStub.of(iface)?.name}"
            for (m in iface.declarations.filterIsInstance<IrSimpleFunction>()) {
                val stub = GoStub.of(m)?.takeIf { it.recv == "interface" } ?: continue
                val sig = host.signature(m)
                val shape = listOf(stub.params, stub.returns, stub.error, stub.results, sig.params.map { it.type }, sig.results.map { it.type })
                val prior = seen.putIfAbsent(stub.name, ifaceName to shape)
                if (prior != null && prior.first != ifaceName && prior.second != shape) {
                    host.unsupported(c, "class ${c.name} implements the Go interfaces ${prior.first} and $ifaceName, whose methods ${stub.name} have different signatures: one Go method cannot satisfy both")
                    return false
                }
            }
        }
        var ok = true
        for (iface in GoImplements.reachable(c)) {
            val ifaceName = "${GoStub.of(iface)?.pkg}.${GoStub.of(iface)?.name}"
            for (m in iface.declarations.filterIsInstance<IrSimpleFunction>()) {
                val stub = GoStub.of(m)?.takeIf { it.recv == "interface" } ?: continue
                if (stub.name in implemented || stub.name in fromSuper) continue
                val from = inherited[stub.name]
                host.unsupported(c, if (from != null) "class ${c.name} gets ${stub.name} of the Go interface $ifaceName only from a superclass (member `${m.name}` is inherited): declare it in ${c.name} itself"
                    else "class ${c.name} does not implement ${stub.name} of the Go interface $ifaceName (member `${m.name}` is missing)")
                ok = false
            }
        }
        return ok
    }

    /**
     * P-120 (Q474): a generic class whose Go interface comes only from a superclass that is not generic (`class TuiApp<S> : TuiModel()`, `TuiModel : tea.Model`): the wrappers sit on
     * the base struct, which the generic struct embeds, and its `self` dispatch reaches the generic class through the interface. The class must not implement a Go method itself
     * (that wrapper would need the generic receiver): the Go method set then does not depend on the type parameters.
     */
    private fun genericOnlyInherits(c: IrClass): Boolean {
        if (GoImplements.reachable(c).isNotEmpty()) return false
        val supers = c.superTypes.mapNotNull { userSuperclass(it) }
        if (supers.isEmpty() || supers.any { it.typeParameters.isNotEmpty() }) return false
        return c.declarations.filterIsInstance<IrSimpleFunction>().none { !it.isFakeOverride && GoImplements.stubMethod(it) != null }
    }

    /** P-115: [c] is final, has no Kotlin superclass of the Go interface, and every method of the Go interfaces that it reaches is [GoImplements.isDirect] (no wrapper is needed). */
    private fun genericImplementsDirectly(c: IrClass): Boolean {
        if (c.modality != Modality.FINAL || TypeMapper.isOpenClass(c)) return false
        val reached = GoImplements.reachable(c, viaSuperclass = true)
        if (reached != GoImplements.reachable(c)) return false
        return reached.all { iface -> iface.declarations.filterIsInstance<IrSimpleFunction>().mapNotNull { GoStub.of(it)?.takeIf { s -> s.recv == "interface" } }.all { GoImplements.isDirect(it) } && iface.declarations.filterIsInstance<IrSimpleFunction>().none { GoImplements.hasNamedType(it) } }
    }

    private fun supported(c: IrClass): Boolean {
        fun no(what: String): Boolean { host.unsupported(c, what); return false }
        if (c.isValue) valueProblem(c)?.let { return no(it) }
        // P-755: the type arguments of a supertype are no call, which checks them: `class Seen : Base<Any>()` of a `Base<T>` with a set of `T`
        c.superTypes.firstNotNullOfOrNull(TypeMapper::supertypeKeyProblem)?.let { return no(it) }
        return when {
            c.kind == ClassKind.ANNOTATION_CLASS -> true
            c.kind != ClassKind.CLASS && c.kind != ClassKind.INTERFACE && c.kind != ClassKind.ENUM_CLASS && c.kind != ClassKind.OBJECT -> no("${c.kind.name.lowercase().replace('_', ' ')} ${c.name}")
            c.isInner -> no("inner class ${c.name} (it needs an outer reference)")
            c.kind == ClassKind.CLASS && c.modality != Modality.FINAL && !TypeMapper.isOpenClass(c) -> no("${c.modality.name.lowercase()} class ${c.name}")
            c.typeParameters.isNotEmpty() && c.kind != ClassKind.CLASS && c.kind != ClassKind.INTERFACE -> no("generic ${c.kind.name.lowercase().replace('_', ' ')} ${c.name}")
            c.declarations.any { it is IrClass && !it.isCompanion } -> c.declarations.filterIsInstance<IrClass>().first { !it.isCompanion }.let { host.unsupported(it, "inner class ${it.name} (it needs an outer reference)"); false }
            c.kind == ClassKind.INTERFACE && c.declarations.any { it is IrProperty && it.backingField != null } -> no("interface ${c.name} with a property that has a backing field")
            // a Go interface of a binding stub (S5-08, P-46): an open class has the wrappers on its base struct, which call through `self`; a generic class has none
            // P-115: a final generic class whose members have the Go signatures themselves (`class Answer<T> : Accessor<T>`, `Get() T`) needs no wrapper, which is what the generic receiver lacks
            c.kind == ClassKind.CLASS && c.typeParameters.isNotEmpty() && GoImplements.reachable(c, viaSuperclass = true).isNotEmpty() && !genericImplementsDirectly(c) && !genericOnlyInherits(c) ->
                no("generic class ${c.name} that implements a Go interface (only a final generic class whose members have the Go signatures of the interface's methods does, `class Answer<T> : Accessor<T>`)")
            // an `object` is a final class with one instance (P-19, Q164): its pointer is the value that Go sees
            c.kind != ClassKind.CLASS && c.kind != ClassKind.OBJECT && c.kind != ClassKind.INTERFACE && GoImplements.interfaces(c).isNotEmpty() -> no("${c.kind.name.lowercase().replace('_', ' ')} ${c.name} that implements a Go interface (only a class, an object or an interface does)")
            c.superTypes.any { it.classFqName?.asString() !in LIBRARY_SUPERTYPES && !TypeMapper.isException(it) && !(c.kind == ClassKind.ENUM_CLASS && it.classFqName?.asString() == "kotlin.Enum") && userInterface(it) == null && userSuperclass(it) == null && TypeMapper.goClass(it)?.let { g -> GoStub.isInterface(g) } != true } ->
                no("${c.name} with a supertype that is not a class or interface of the user's code, or an exception of the standard library")
            else -> true
        }
    }

    /**
     * P-770, P-871: true, after a report at the property, for the generated `equals` / `hashCode` [f] of a data class, or of a value class over a function, with a property that Kotlin compares by identity and that has
     * no `equals` / `hashCode` in Go: a function, a `Comparator`, an `AutoCloseable` / `Closeable`.
     */
    private fun comparesByIdentity(c: IrClass, f: IrSimpleFunction): Boolean {
        if (!isGeneratedMember(f, "equals") && !isGeneratedMember(f, "hashCode")) return false
        val parameters = c.declarations.filterIsInstance<IrConstructor>().firstOrNull { it.isPrimary }?.parameters.orEmpty().associateBy { it.name }
        var found = false
        for (p in c.declarations.filterIsInstance<IrProperty>()) {
            val type = parameters[p.name]?.type ?: continue
            if (!FuncTypes.isFunctionType(type) && (c.isValue || !TypeMapper.isComparator(type) && TypeMapper.fqName(type.makeNotNull()) !in IDENTITY_INTERFACES)) continue
            found = true
            val kind = if (c.isValue) "value" else "data"
            // P-871: a value class has one property as a rule, so the way out that Kotlin has too is a class
            val wayOut = if (c.isValue) "Declare ${c.name} without `value`, or write both in ${c.name}" else "Write both in ${c.name} for the other properties, or declare ${c.name} without `data`"
            if (reportedIdentity.add(p)) host.unsupported(p, "property `${p.name}` of the $kind class ${c.name} has the type `${TypeMapper.typeText(type)}`, whose values Kotlin compares by identity, " +
                "which the `equals` and `hashCode` of a $kind class cannot do in Go. $wayOut")
        }
        return found
    }

    /** The properties that [comparesByIdentity] has reported: one report for `equals` and `hashCode`; lookups only. */
    private val reportedIdentity = HashSet<IrProperty>()

    private fun method(c: IrClass, f: IrSimpleFunction, recv: String, self: GoType, classTps: List<TypeParam> = emptyList()): FuncDecl? {
        if (f.typeParameters.isNotEmpty()) return liftedMember(c, f, recv, self, classTps)
        if (comparesByIdentity(c, f)) return null
        val name = names.method(f) ?: run { host.unsupported(f, "member ${f.name} has no Go name"); return null }
        // a member that implements a method of a Go interface (S5-08) is a foreign override that the codegen knows
        val goMethod = GoImplements.stubMethod(f)
        val foreign = f.overriddenSymbols.any { o -> !(o.owner.parent as? IrClass).let { it != null && isUserClass(it) } }
        if (foreign && goMethod == null && !StdlibMembers.overridesKnown(f)) {
            host.unsupported(f, "override of ${f.name} that is not a member of a class of the user's code (only toString / hashCode / equals of Any, and compareTo of Comparable)"); return null
        }
        // P-349: a member with pair results follows its roots: the same form, and the components of its own result type are the Go results
        pairProblem(f)?.let { host.unsupported(f, it); return null }
        // Go has no covariant results: an override must have the Go signature of the member it overrides (the library ones have fixed Go signatures)
        val sig = host.signature(f)
        for (o in f.overriddenSymbols.filter { o -> (o.owner.parent as? IrClass)?.let(::isUserClass) == true }) {
            if (!agrees(c, o.owner, sig)) {
                host.unsupported(positioned(f, c), mismatch(c, f, f.correspondingPropertySymbol?.owner)); return null
            }
        }
        val body = f.body as? IrBlockBody ?: run { host.unsupported(f, "member function ${f.name} without a block body"); return null }
        // the method that Go calls, next to the member (S5-08): written after the members of the class
        // the member of the Kotlin supertype has its exported Go name (`Write`, its own signature), which the wrapper of the Go interface would have to share
        if (goMethod != null && !GoImplements.isDirect(f, goMethod) && !GoImplements.directMulti(f, goMethod) && f.overriddenSymbols.any { o -> (o.owner.parent as? IrClass)?.let(::isUserClass) == true && GoImplements.stubMethod(o.owner) == null }) {
            host.unsupported(f, "member ${f.name} overrides a member of a Kotlin supertype and the Go method ${goMethod.name}, which needs a wrapper of the Go signature: the Go name ${goMethod.name} cannot have both signatures (let the supertype implement the Go interface)"); return null
        }
        // an override of a member whose class has the wrapper needs none: the wrapper calls through `self` (P-46)
        if (goMethod != null && (if (GoImplements.isDirect(f, goMethod)) names.needsGoWrapper(f, goMethod) else !GoImplements.directMulti(f, goMethod)) && !wrapperInherited(f)) {
            val open = TypeMapper.isOpenClass(f.parent as IrClass)
            wrappers += interfaces.wrapper(f, goMethod, recv, self, name, viaSelf = c.takeIf { open }, delegate = if (open) null else goDelegate(f)) ?: return null
        }
        // `@Throws` (P-39): this method is the unexported panicking body, the exported name is the `(T, error)` wrapper written after the members
        names.throwsBody(f)?.let { bodyName ->
            val at = host.pos(f)
            wrappers += FuncDecl(Receiver(recv, self), name, sig = GoThrows.signature(sig), body = GoThrows.wrapperBody(host.importPkg(Templates.RT), Selector(Ident(recv, at), bodyName, at), sig, at, f.isSuspend), pos = at, doc = host.doc(f))
            return FuncDecl(Receiver(recv, self), bodyName, sig = host.bodySignature(f, sig), body = host.functionBody(f, body), pos = at)
        }
        // P-113: the member is the Go method with several results
        if (goMethod != null && GoImplements.directMulti(f, goMethod)) {
            val direct = interfaces.directSignature(f, goMethod) ?: return null
            return FuncDecl(Receiver(recv, self), name, sig = direct, body = host.functionBody(f, body), pos = host.pos(f), doc = host.doc(f))
        }
        return FuncDecl(Receiver(recv, self), name, sig = host.bodySignature(f, sig), body = host.functionBody(f, body), pos = host.pos(f), doc = host.doc(f))
    }

    /** P-584: the value that the member [f], generated for a delegation (`Reader by r`), forwards to (`t.R`); null for a member that the program writes. */
    private fun goDelegate(f: IrSimpleFunction): GoExpr? {
        if (f.origin != IrDeclarationOrigin.DELEGATED_MEMBER) return null
        val statement = (f.body as? IrBlockBody)?.statements?.singleOrNull()
        val call = ((statement as? IrReturn)?.value ?: statement) as? IrCall ?: return null
        return (call.arguments.firstOrNull() as? IrGetField)?.let(::fieldTarget)
    }

    /**
     * P-349: why the member [f] cannot have the pair results that its roots give it ([gokotlin.backend.PairResults]), or null. The roots disagree (one has pair
     * results, another one value, or another null form); a component of its own result type is narrower
     * in Go than the root's (`Pair<Paragraph, State>` of `Pair<Node, State>`: the Go method returns `Node`, a call through the class would need `Paragraph`).
     */
    fun pairProblem(f: IrSimpleFunction): String? {
        if (gokotlin.backend.PairResults.conflict(f)) return "member ${f.name} overrides members whose Pair / Triple results have different Go forms (one has the Go results of its components, another the pair, or another null form): one Go method cannot have both; declare the same result type in the supertypes"
        gokotlin.backend.PairResults.of(f) ?: return null
        val own = (f.returnType as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null } ?: return null
        val root = gokotlin.backend.PairResults.componentTypes(f) ?: return null
        val narrowed = own.indices.firstOrNull { i -> TypeMapper.typeArgument(own[i]) != TypeMapper.typeArgument(root[i]) } ?: return null
        return "override ${f.name} narrows component ${narrowed + 1} of its Pair / Triple result to ${TypeMapper.typeText(own[narrowed])} where the member it overrides has ${TypeMapper.typeText(root[narrowed])}: the Go method has the results of that member and Go has no covariant results; declare the member's component types"
    }

    /**
     * P-480 (Q1182): the Go methods of [c] have the types of the members they stand for, or the first one that does not is reported: Go has no covariant results. A function
     * with a body is checked by [method]; here are the accessors of the properties, the members of an interface, the abstract ones, and a member that is inherited from two
     * supertypes with different types (`class C : Base(), Named`, where `Base` has `p: String?` and `Named` `p: Any?`).
     */
    private fun memberTypesAgree(c: IrClass): Boolean {
        var ok = true
        val reported = HashSet<IrProperty>() // lookups only
        fun check(f: IrSimpleFunction, p: IrProperty?) {
            if (f.typeParameters.isNotEmpty() || f.visibility == DescriptorVisibilities.PRIVATE) return
            if (!f.isFakeOverride && c.kind != ClassKind.INTERFACE && f.body != null && f.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) return
            val overridden = f.overriddenSymbols.map { it.owner }.filter { o -> (o.parent as? IrClass)?.let(::isUserClass) == true }
            if (overridden.isEmpty() || f.isFakeOverride && overridden.size < 2) return
            val own = if (f.isFakeOverride) overridden.firstNotNullOfOrNull { overriddenSignature(c, it) } ?: return else host.signature(f)
            if (overridden.all { agrees(c, it, own) }) return
            ok = false
            if (p != null && !reported.add(p)) return // the getter said it
            if (!f.isFakeOverride) host.unsupported(positioned(p ?: f, c), mismatch(c, f, p))
            else host.unsupported(c, "${p?.let { "property ${it.name}" } ?: f.name.asString()}, which ${c.name} inherits from several supertypes with different Go types (Go has no covariance: declare it with the same type in all of them)")
        }
        for (d in c.declarations) when (d) {
            is IrSimpleFunction -> check(d, null)
            is IrProperty -> for (a in listOfNotNull(d.getter, d.setter)) check(a, d)
            else -> {}
        }
        return ok
    }

    /** [e], or the class [c] when [e] has no position of its own (an accessor that the compiler makes for `Source<Int> by s`). */
    private fun positioned(e: IrElement, c: IrClass): IrElement = if ((host.pos(e)?.line ?: 0) > 0) e else c

    /**
     * Why the override [f] (an accessor of [p]) in the class [c] has other Go types than the members it overrides: a covariant type, supertypes that disagree about a `T?`
     * (`Source<Int>` with `T?`, an `rt.Opt[int]`, next to an interface with `Int?`, a `*int`), or a type argument whose `T?` has no Go type (P-480, P-487).
     */
    private fun mismatch(c: IrClass, f: IrSimpleFunction, p: IrProperty?): String {
        val overridden = f.overriddenSymbols.map { it.owner }.filter { o -> (o.parent as? IrClass)?.let(::isUserClass) == true }
        fun opt(t: IrType, override: IrType?) = TypeMapper.isOpt(t) || override != null
        val opt = overridden.any { o -> opt(o.returnType, TypeMapper.optOverride(o)) || o.parameters.any { it.kind == IrParameterKind.Regular && opt(it.type, TypeMapper.optOverride(it)) } }
        val what = if (p != null) "property ${p.name}" else f.name.asString()
        val root = if (p != null) "property" else "member"
        fun lastVararg(g: IrSimpleFunction) = g.parameters.lastOrNull()?.varargElementType != null
        // P-706: `message` and `cause` of an exception have the type of Throwable's property in Go, so an interface that declares a narrower one cannot be implemented
        if (p != null && StdlibMembers.overridesThrowable(f)) overridden.firstOrNull { !StdlibMembers.overridesThrowable(it) }?.let { o ->
            return "override of $what, which Throwable declares with another type than ${(o.parent as? IrClass)?.name} does: the Go method of an exception has the type of Throwable's property " +
                "(declare `${p.name}` in ${(o.parent as? IrClass)?.name} as `${if (p.name.asString() == "cause") "Throwable?" else "String?"}`)"
        }
        // P-492: Kotlin lets a `vararg` override an `Array` parameter and the other way round
        if (overridden.any { lastVararg(it) != lastVararg(f) }) return "override of $what, which has a `vararg` where the member it overrides has an `Array` parameter or the other way round: a Go variadic and a slice are two signatures " +
            "(declare the parameter the same way in both)"
        if (opt) {
            val theirs = overridden.mapNotNull { o -> overriddenSignature(c, o)?.let { s -> s.params.map { it.type } to s.results.map { it.type } } }
            if (theirs.distinct().size > 1) return "override of $what, which the supertypes of ${c.name} declare with different Go types (a `T?` is an rt.Opt[T] of the type argument, any other nullable type is not), " +
                "and a Go method has one signature (declare the $root the same way in all of them)"
            // the Kotlin types are the same: a `T?` without a Go type (`Unit?`)
            val same = overridden.any { o -> TypeMapper.supertypeArguments(c, o.parent as IrClass)?.let { args -> o.returnType.substitute(args) == f.returnType } == true }
            if (same) return "override of $what, which the generic supertype declares with a `T?`: that is an rt.Opt[T] in Go, which this type argument does not have (declare the $root with `T`)"
        }
        return if (p != null) "override of $what with another Go type than the property it overrides (a covariant type; Go has no covariance)"
            else "override of $what with another Go signature than the member it overrides (a covariant result type; Go has no covariance)"
    }

    /** True when a member [f] overrides one of an open class that implements the same Go method: that class has the wrapper and its `self` dispatch reaches [f] (P-46). */
    private fun wrapperInherited(f: IrSimpleFunction): Boolean = f.overriddenSymbols.any { o ->
        val owner = o.owner
        val k = owner.parent as? IrClass
        k != null && k.kind == ClassKind.CLASS && !GoStub.isStubClass(k) && owner.modality != Modality.ABSTRACT && TypeMapper.isOpenClass(k) && GoImplements.stubMethod(owner).let { m -> m != null && (!GoImplements.isDirect(owner, m) || names.needsGoWrapper(owner, m)) }
    }

    private fun declaration(f: IrSimpleFunction): IrSimpleFunction = if (f.isFakeOverride) f.overriddenSymbols.singleOrNull()?.owner?.let(::declaration) ?: f else f

    /**
     * True when a member of [c] with the Go signature [own] can override [o]. P-784: for an interface that is never used as a type it may keep Kotlin's types for the functions inside its types, and
     * has the interface's where it overrides a member of a used one too.
     */
    private fun agrees(c: IrClass, o: IrSimpleFunction, own: Signature): Boolean {
        fun types(s: Signature) = Triple(s.params.map { it.type }, s.results.map { it.type }, s.variadic)
        val theirs = overriddenSignature(c, o) ?: return true
        return types(theirs) == types(own) || declaration(o).parent in host.unusedInterfaces && overriddenSignature(c, declaration(o), inside = true)?.let(::types) == types(own)
    }

    /**
     * The Go signature of the member [o] that a member of [c] overrides: a generic supertype's own signature mentions its type parameters, so the types are
     * those of `Source<Int>` as [c] sees it (`T` is `int`), with [inside] as in [TypeMapper.instantiate]. Null when that cannot be told (the Go compiler then checks the method set).
     */
    private fun overriddenSignature(c: IrClass, o: IrSimpleFunction, inside: Boolean = c.kind == ClassKind.INTERFACE || o.parent !in host.unusedInterfaces): Signature? {
        // P-784: `interface E : Hooks<Unit>` has the member of the interface that is never used as a type
        if (o.isFakeOverride && c.kind != ClassKind.INTERFACE) o.overriddenSymbols.singleOrNull()?.owner?.takeIf { declaration(it).parent in host.unusedInterfaces }?.let { return overriddenSignature(c, declaration(it)) }
        val owner = o.parent as IrClass
        if (owner.typeParameters.isEmpty()) return host.signature(o)
        val sup = generics.supertypeOf(c.defaultType, owner) as? IrSimpleType ?: return null
        val map = HashMap<org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol, IrType>()
        for ((i, p) in owner.typeParameters.withIndex()) map[p.symbol] = (sup.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return null
        // P-480: the `T?` of the member is the `rt.Opt[T]` of its own declaration, whatever the type argument is (`Source<Int>`: `rt.Opt[int]`, not `*int`)
        fun through(t: IrType): GoType? = if (TypeMapper.isOpt(t)) TypeMapper.typeArgument(TypeMapper.optBase(t).substitute(map))?.let { GoType.Named("rt", "Opt", listOf(it)) } else TypeMapper.map(TypeMapper.instantiate(t, map, inside))
        // P-348: a `Segment?` of the member itself (no type parameter in it) is its `rt.Opt[Segment]`
        // P-487: a member that itself overrides a `T?` for a type argument has the `rt.Opt` of that argument
        fun overriding(u: IrType?): GoType? = u?.let { TypeMapper.optOf(it.substitute(map)) }
        val declared = o.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }
        // P-492: a `vararg` that is the last parameter is a Go variadic of its element type, as [ClassHost.signature] has it
        val variadic = declared.lastOrNull()?.varargElementType != null
        val params = declared.map { prm ->
            val elem = prm.varargElementType?.takeIf { prm === declared.last() }
            Param(null, overriding(TypeMapper.optOverride(prm)) ?: (if (TypeMapper.optParam(prm)) host.declType(prm, prm) else if (elem != null && !inside && FuncTypes.isFunctionType(elem)) TypeMapper.map(elem.substitute(map)) else through(elem ?: prm.type)) ?: return null)
        }
        // P-349: the pair results of the member, seen through the supertype
        val pairs = gokotlin.backend.PairResults.of(o)?.let { gokotlin.backend.PairResults.componentTypes(o)?.map { t -> t.substitute(map) } ?: return null }?.let { host.pairResultParams(o, it) ?: return null }
        // P-374: the results `(X, bool)` of an `X?`, seen through the supertype
        val opts = if (gokotlin.backend.OptResults.of(o)) host.optResultParams(o, o.returnType.substitute(map).makeNotNull()) ?: return null else null
        val results = if (host.givesUnit(o)) listOf(Param(null, GoType.Struct())) else if (TypeMapper.isUnit(o.returnType)) emptyList() else pairs ?: opts ?: listOf(Param(null, overriding(TypeMapper.optOverride(o)) ?: (if (TypeMapper.optReturn(o)) host.declType(o, o) else through(o.returnType)) ?: return null))
        return Signature(if (o.isSuspend) listOf(Param(null, TypeMapper.contextType())) + params else params, results, variadic)
    }

    /**
     * P-448 (MQ-007): a generic `inline` member that has no Go function next to its class. Every call of it is inlined (it cannot be referenced or overridden), so the
     * function would only be there for Go callers, and it is left out where Go cannot have it: its body needs the type argument itself (`T::class`, which only a call
     * knows), or the class is one whose generic members are no package functions (an object, an enum, an interface, an open class; [liftedMember]).
     * P-543: a `private inline fun` whose calls are all inlined has no Go function either, as a top-level one (S2-01): nothing in Go could call it.
     */
    fun inlineOnly(c: IrClass, f: IrSimpleFunction): Boolean {
        if (!f.isInline || f.isFakeOverride) return false
        if (f.visibility == DescriptorVisibilities.PRIVATE && f.symbol !in referencedInline) return true
        if (f.typeParameters.isEmpty()) return false
        if (!c.isCompanion && (c.kind != ClassKind.CLASS || TypeMapper.isOpenClass(c))) return true
        val own = f.typeParameters.map { it.symbol }.toSet()
        var needed = false
        f.body?.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!needed) element.acceptChildren(this, null) }
            override fun visitClassReference(expression: IrClassReference) { if (expression.classType.classifierOrNull in own) needed = true }
        }, null)
        return needed
    }

    /**
     * A generic member of a final class is the package function `Box_map[T, R any](b *Box[T], f func(T) R) *Box[R]`: Go methods cannot have type
     * parameters (ADR-0003). The receiver is its first parameter and the type parameters of the class come before those of the function. A generic
     * member that overrides, is open or abstract, or is in an interface or an open class would have to dispatch virtually, which a package function
     * cannot: it is reported.
     */
    private fun liftedMember(c: IrClass, f: IrSimpleFunction, recv: String, self: GoType, classTps: List<TypeParam>): FuncDecl? {
        if (c.kind != ClassKind.CLASS || TypeMapper.isOpenClass(c) || f.overriddenSymbols.isNotEmpty() || f.modality != Modality.FINAL) {
            host.unsupported(f, genericMember(f)); return null
        }
        val name = names.lifted(f) ?: run { host.unsupported(f, "generic member ${f.name} has no Go function name"); return null }
        val body = f.body as? IrBlockBody ?: run { host.unsupported(f, "member function ${f.name} without a block body"); return null }
        val own = generics.typeParams(f, f) ?: return null
        val sig = host.bodySignature(f, host.signature(f))
        return FuncDecl(null, name, tparams = classTps + own, sig = Signature(listOf(Param(recv, self)) + sig.params, sig.results, sig.variadic), body = host.functionBody(f, body), pos = host.pos(f), doc = host.doc(f))
    }

    /** A captured value of an anonymous object as a constructor parameter [param], which the constructor stores in the struct field [field] (S3-17). */
    private class CapturedParam(val field: String, val param: Param)

    private fun captureParams(c: IrClass): List<CapturedParam>? = names.anonymousObject(c)?.captures.orEmpty().map { d ->
        CapturedParam(names.captureField(c, d) ?: return null, Param(names.captureParam(c, d) ?: return null, captureType(c, d) ?: return null))
    }

    /**
     * The Go type of the field of a captured declaration: its own type for a parameter or `val`, a pointer to it for a `var` (shared with the
     * enclosing function), and the func type of a local function.
     */
    private fun captureType(c: IrClass, d: IrDeclaration): GoType? = when {
        d is IrSimpleFunction -> GoType.Func(host.signature(d))
        // `this` of an enclosing open class: the struct pointer (field reads); its virtual calls and `this` as a value go through `self` (S3-29)
        d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver && receiverClass(d)?.let(TypeMapper::isOpenClass) == true ->
            names.baseType(receiverClass(d)!!)?.let { GoType.Pointer(QualifiedName.type(it)) }
        // P-858: a `lateinit` local is the holder `rt.Lateinit[T]`
        d is IrVariable && d.isLateinit -> GoType.Pointer(GoType.Named(host.importPkg(Templates.RT), "Lateinit", listOf(host.declType(c, d) ?: return null)))
        d is IrValueDeclaration -> (host.declType(c, d) ?: return null).let { if (AnonymousObjects.isShared(d)) GoType.Pointer(it) else it }
        else -> null
    }

    /** Appends the Go constructor function(s) of [ctor] to [out]; false after a diagnostic. */
    private fun constructor(c: IrClass, ctor: IrConstructor, typeName: String, recv: String, out: MutableList<GoDecl>, tps: List<TypeParam>): Boolean {
        if (!TypeMapper.isOpenClass(c) && superclass(c) == null && exceptionSuper(c) == null) { out += plainConstructor(c, ctor, typeName, recv, tps) ?: return false; return true }
        return inheritedConstructor(c, ctor, typeName, recv, out, tps)
    }

    /**
     * A constructor of a class that has a superclass or is open (ADR-0002). The struct is allocated by the constructor of the most-derived class,
     * which first sets the `self` field of every open level (so a virtual call from a base initialiser reaches the override), then runs the
     * constructors from the base class down:
     *
     * ```go
     * func NewCircle(r float64) *Circle {            // final: allocate, selves, base init, own initialisers
     *     c := &Circle{}
     *     c.ShapeBase.self = c
     *     initShape(&c.ShapeBase, "circle")
     *     c.R = r
     *     return c
     * }
     * func NewSquare(side float64) Square {          // open: the same split in two functions, so a subclass can reuse the second
     *     s := &SquareBase{}
     *     s.self = s
     *     s.ShapeBase.self = s
     *     initSquare(s, side)
     *     return s
     * }
     * func initSquare(s *SquareBase, side float64) { initShape(&s.ShapeBase, "square"); s.Side = side }
     * ```
     * An abstract class has only the `init` function. A secondary constructor of a final class that delegates with `this(...)` calls the other
     * `New` function, as in a class without a superclass; an open class delegates `init` to `init`.
     */
    private fun inheritedConstructor(c: IrClass, ctor: IrConstructor, typeName: String, recv: String, out: MutableList<GoDecl>, tps: List<TypeParam>): Boolean {
        val virtual = TypeMapper.isOpenClass(c)
        val newName = names.constructor(ctor) ?: run { host.unsupported(ctor, "constructor of ${c.name} has no Go name"); return false }
        val initName = if (virtual) names.initFunction(ctor) ?: run { host.unsupported(ctor, "constructor of ${c.name} has no init function name"); return false } else null
        val body = ctor.body as? IrBlockBody ?: run { host.unsupported(ctor, "constructor of ${c.name} without a body"); return false }
        val structName = structName(c) ?: return false
        val selfArgs = generics.selfArguments(c)
        val structType = GoType.Named(null, structName, selfArgs)
        val p = host.pos(ctor)
        val plainSig = host.signature(ctor, emptyList())
        // the captured values of an anonymous object that extends a class come last and are stored in the struct literal (S3-26)
        val captureParams = captureParams(c) ?: return false
        val sig = Signature(plainSig.params + captureParams.map { it.param }, plainSig.results, plainSig.variadic)
        val (pre, first, tail) = delegationHead(body)
        val toSameClass = first != null && first.symbol.owner.parentAsClass == c
        // the statements after the delegation, on the allocated value `recv`
        val stmts: List<GoStmt> = host.inFunction(ctor, body) {
            val list = ArrayList<GoStmt>(host.varargEntry(ctor))
            constructorTrigger(c, ctor, pre, first)?.let { list += it } // the class is initialised before its first instance (Q92)
            for (s in pre) host.statement(s, list)
            if (first != null) {
                val target = first.symbol.owner
                val args = host.callArgs(first, target, host.pos(first)) ?: return@inFunction null
                val at = host.pos(first)
                if (toSameClass && !virtual) {
                    val delegate = names.constructor(target) ?: run { host.unsupported(first, "constructor without a Go name"); return@inFunction null }
                    list += Assign(listOf(Ident(recv)), ":=", listOf(Call(Ident(delegate), args.args, args.ellipsis, selfArgs, pos = at)), at)
                } else if (toSameClass) {
                    val delegate = names.initFunction(target) ?: run { host.unsupported(first, "constructor without a Go name"); return@inFunction null }
                    list += ExprStmt(Call(Ident(delegate), listOf<GoExpr>(Ident(recv)) + args.args, args.ellipsis, pos = at), at)
                } else if (TypeMapper.exceptionName(target.parentAsClass) != null) {
                    list += throwableInit(first, target, args, recv, virtual) ?: return@inFunction null
                } else {
                    val sup = target.parentAsClass
                    val delegate = names.initFunction(target) ?: run { host.unsupported(first, "constructor of ${sup.name} without an init function (a class of the user's code that is open)"); return@inFunction null }
                    val base = Selector(Ident(recv), embeddedField(sup) ?: return@inFunction null)
                    val targs = host.baseTypeArguments(first, args) ?: return@inFunction null
                    list += ExprStmt(Call(QualifiedName.expr(delegate), listOf<GoExpr>(Unary("&", base, at)) + args.args, args.ellipsis, targs, pos = at), at)
                }
            }
            statements(tail, list)
            list
        } ?: return false
        val params = sig.params
        val callParams = params.map { Ident(it.name!!) as GoExpr }
        if (virtual) {
            out += FuncDecl(null, initName!!, tparams = tps, sig = Signature(listOf(Param(recv, GoType.Pointer(structType))) + params, emptyList(), sig.variadic), body = Block(stmts, p), pos = p)
            if (c.modality == Modality.ABSTRACT || c.modality == Modality.SEALED) return true // a sealed class is abstract for its construction (S3-07)
            val alloc = ArrayList<GoStmt>()
            alloc += Assign(listOf(Ident(recv)), ":=", listOf(Unary("&", CompositeLit(structType, emptyList(), p), p)), p)
            alloc += selves(c, recv, p)
            alloc += ExprStmt(Call(Ident(initName), listOf<GoExpr>(Ident(recv)) + callParams, sig.variadic, pos = p), p)
            alloc += Return(listOf(Ident(recv)), p)
            out += FuncDecl(null, newName, tparams = tps, sig = Signature(params, listOf(Param(null, GoType.Named(null, typeName, selfArgs))), sig.variadic), body = Block(alloc, p), pos = p, doc = host.doc(ctor))
            return true
        }
        val full = ArrayList<GoStmt>()
        if (toSameClass) {
            full += stmts // `recv := NewOther(...)` and the rest
        } else {
            val stores = captureParams.map { KeyValue(Ident(it.field), Ident(it.param.name!!), p, field = true) }
            full += Assign(listOf(Ident(recv)), ":=", listOf(Unary("&", CompositeLit(structType, stores, p), p)), p)
            full += selves(c, recv, p)
            if (c.kind == ClassKind.OBJECT) names.objectInstance(c)?.let { full += Assign(listOf(Ident(it)), "=", listOf(Ident(recv)), p) } // visible to its own initialisers (Q93)
            full += stmts
        }
        endConstructor(recv, full, p)
        out += FuncDecl(null, newName, tparams = tps, sig = Signature(params, listOf(Param(null, GoType.Pointer(structType))), sig.variadic), body = Block(full, p), pos = p, doc = host.doc(ctor))
        return true
    }

    /**
     * P-862: the initialisers and the body of a constructor, up to one that never completes (`val q: Int = throw ..`): what follows it in Kotlin never runs, and Go's `vet` rejects a
     * statement after a `panic`. False when there was one.
     */
    private fun statements(from: List<IrStatement>, out: MutableList<GoStmt>): Boolean {
        for (s in from) {
            host.statement(s, out)
            if (s is IrExpression && cannotComplete(s) && TryShapes.terminating(out.lastOrNull())) return false
        }
        return true
    }

    /** `return recv` at the end of a constructor, unless its last statement leaves it ([statements]). */
    private fun endConstructor(recv: String, out: MutableList<GoStmt>, p: SourcePos?) {
        if (!TryShapes.terminating(out.lastOrNull())) out += Return(listOf(Ident(recv)), p)
    }

    /**
     * The delegation of a user exception class to the constructor [target] of a stdlib exception (ADR-0006): `rt.InitThrowable(&e.ThrowableBase, self, message, cause)`
     * where `self` is the most-derived object (`e.self` of an open class, `e` itself of a final one). `Exception(cause)` is `rt.InitThrowableCause`.
     */
    private fun throwableInit(at: IrElement, target: IrConstructor, args: GoArgs, recv: String, virtual: Boolean): GoStmt? {
        val p = host.pos(at)
        val rt = Ident(host.importPkg(Templates.RT))
        val params = target.parameters.filter { it.kind == IrParameterKind.Regular }
        val base = Unary("&", Selector(Ident(recv), "ThrowableBase"), p)
        val self: GoExpr = if (virtual) Selector(Ident(recv), "self") else Ident(recv)
        val nil = Ident("nil")
        val single = params.singleOrNull()
        return when {
            params.isEmpty() -> ExprStmt(Call(Selector(rt, "InitThrowable"), listOf(base, self, nil, nil), pos = p), p)
            single != null && TypeMapper.isException(single.type) -> ExprStmt(Call(Selector(rt, "InitThrowableCause"), listOf(base, self) + args.args, pos = p), p)
            params.size == 1 -> ExprStmt(Call(Selector(rt, "InitThrowable"), listOf(base, self) + args.args + nil, pos = p), p)
            else -> ExprStmt(Call(Selector(rt, "InitThrowable"), listOf(base, self) + args.args, pos = p), p)
        }
    }

    /** `x.self = x` for every open level of [c], the level itself as `x.self`, an open superclass as `x.ShapeBase.self`. */
    private fun selves(c: IrClass, x: String, p: SourcePos?): List<GoStmt> = levels(c).map { level ->
        // the `self` of a base of another Go package is not reachable from here: its exported setter stores it (`shapes.SetAnimalSelf(&x.AnimalBase, x)`, P-41)
        val setter = if (level !== c && !names.inCurrentPackage(level)) names.selfSetter(level) else null
        if (setter != null) return@map ExprStmt(Call(QualifiedName.expr(setter), listOf(Unary("&", Selector(Ident(x), embeddedField(level)!!), p), Ident(x)), pos = p), p) as GoStmt
        val target: GoExpr = if (level === c) Selector(Ident(x), "self") else Selector(Selector(Ident(x), embeddedField(level)!!), "self")
        Assign(listOf(target), "=", listOf(Ident(x)), p)
    }

    /** What a `return` inside the constructor [ctor] returns: nothing in an `init` function, the new object in a `New` function. */
    fun constructorResult(ctor: IrConstructor): List<GoExpr> {
        val c = ctor.parentAsClass
        return if (TypeMapper.isOpenClass(c)) emptyList() else listOf(Ident(names.receiver(c)))
    }

    /**
     * `func NewX(params) *X`: the leading stores of constants and parameters into fields are the struct literal (`return &X{A: a}` when the
     * body has nothing else), the rest runs on the allocated value, which has the receiver's name. A `this(...)` delegation is a call of
     * the other constructor function.
     */
    private fun plainConstructor(c: IrClass, ctor: IrConstructor, typeName: String, recv: String, tps: List<TypeParam>): FuncDecl? {
        val name = names.constructor(ctor) ?: run { host.unsupported(ctor, "constructor of ${c.name} has no Go name"); return null }
        val body = ctor.body as? IrBlockBody ?: run { host.unsupported(ctor, "constructor of ${c.name} without a body"); return null }
        val selfArgs = generics.selfArguments(c)
        val named = GoType.Named(null, typeName, selfArgs)
        val plain = host.signature(ctor, listOf(Param(null, GoType.Pointer(named))))
        val p = host.pos(ctor)
        // the captured values of an anonymous object come last, and the struct literal (or the first statements) stores them (S3-17)
        val captureParams = captureParams(c) ?: return null
        val sig = Signature(plain.params + captureParams.map { it.param }, plain.results, plain.variadic)
        val stores = captureParams.map { KeyValue(Ident(it.field), Ident(it.param.name!!), p, field = true) }
        val block = host.inFunction(ctor, body) {
            val out = ArrayList<GoStmt>(host.varargEntry(ctor))
            val (pre, delegation, tail) = delegationHead(body)
            var rest: List<IrStatement> = if (delegation != null) tail else body.statements
            val first: IrStatement? = delegation ?: rest.firstOrNull()
            constructorTrigger(c, ctor, pre, first as? IrDelegatingConstructorCall)?.let { out += it } // the class is initialised before its first instance (Q92)
            for (s in pre) host.statement(s, out)
            var literal: GoExpr? = null
            if (first is IrDelegatingConstructorCall) {
                val target = first.symbol.owner
                if (target.parentAsClass != c) { host.unsupported(first, "constructor delegation to another class"); return@inFunction null }
                val args = host.callArgs(first, target, host.pos(first)) ?: return@inFunction null
                val delegate = names.constructor(target) ?: run { host.unsupported(first, "constructor without a Go name"); return@inFunction null }
                out += Assign(listOf(Ident(recv)), ":=", listOf(Call(Ident(delegate), args.args, args.ellipsis, selfArgs, pos = host.pos(first))), host.pos(first))
                for (cp in captureParams) out += Assign(listOf(Selector(Ident(recv), cp.field)), "=", listOf(Ident(cp.param.name!!)), p)
            } else {
                val elts = ArrayList<GoExpr>(stores)
                // P-550: `val here = x` of an object that captures `x`: the literal reads the constructor's parameter, there is no receiver yet
                literalCaptures = names.anonymousObject(c)?.captures.orEmpty().filter { it is IrValueParameter && it.kind == IrParameterKind.Regular }.associateWith { names.captureParam(c, it) ?: return@inFunction null }
                // P-542 (PH-024): also a constant behind an initialiser that runs code, where nothing before it can see the field
                val early = literalStores(c, rest)
                for (s in early) {
                    if (host.fixedZeroStore(s)) continue // P-380: no Go, the literal is zeroed
                    val field = names.field(s.symbol.owner.correspondingPropertySymbol!!.owner)!!
                    val value = host.exprInto(s.value, s.symbol.owner) ?: return@inFunction null
                    if (s.value !is IrConst || !isZeroLiteral(value)) elts += KeyValue(Ident(field), value, host.pos(s), field = true)
                }
                literalCaptures = emptyMap()
                rest = rest.filter { it !in early }
                literal = Unary("&", CompositeLit(named, elts, p), p)
            }
            // a lazy object sets its instance variable (P-380: also when only the dropped stores of fixed-size tables were left)
            if (literal != null && rest.isEmpty() && (c.kind != ClassKind.OBJECT || names.objectInstance(c) == null)) {
                out += Return(listOf(literal), p)
            } else {
                if (literal != null) out += Assign(listOf(Ident(recv)), ":=", listOf(literal), p)
                // a lazy object is visible to its own initialisers as soon as it is allocated (Q93: the JVM's `INSTANCE` is set before they run)
                if (c.kind == ClassKind.OBJECT) names.objectInstance(c)?.let { out += Assign(listOf(Ident(it)), "=", listOf(Ident(recv)), p) }
                statements(rest, out)
                endConstructor(recv, out, p)
            }
            Block(out, p)
        } ?: return null
        return FuncDecl(null, name, tparams = tps, sig = sig, body = block, pos = p, doc = host.doc(ctor))
    }

    /**
     * The stores of [body], the statements of a constructor of [c], that the struct literal makes: a constant or a parameter, whose evaluation has no effect, into a field
     * that no statement before it reads or writes. A statement that hands `this` on (a call of a member, a lambda that keeps the object) could see any field, so nothing
     * behind it moves; the same for the statements of a lazy object, which its own initialisers can reach by its name (Q93).
     */
    private fun literalStores(c: IrClass, body: List<IrStatement>): Set<IrSetField> {
        val self = c.thisReceiver?.symbol
        val out = LinkedHashSet<IrSetField>()
        val touched = HashSet<IrField>()
        var escaped = false
        for (s in body) {
            if (escaped) break
            val set = s as? IrSetField
            val own = set != null && (set.receiver as? IrGetValue)?.symbol == self
            if (own && set.symbol.owner !in touched && set.symbol.owner.correspondingPropertySymbol?.owner?.let(names::field) != null &&
                (host.fixedZeroStore(set) || isLiteralValue(set.value))) {
                out += set
                touched += set.symbol.owner
                continue
            }
            if (c.kind == ClassKind.OBJECT) break
            s.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == self) escaped = true }
                override fun visitFieldAccess(expression: IrFieldAccessExpression) {
                    if ((expression.receiver as? IrGetValue)?.symbol != self) return super.visitFieldAccess(expression)
                    touched += expression.symbol.owner
                    (expression as? IrSetField)?.value?.accept(this, null)
                }
                override fun visitCall(expression: IrCall) {
                    val field = if ((expression.arguments.singleOrNull() as? IrGetValue)?.symbol == self) fieldRead(expression) else null
                    if (field != null) touched += field else super.visitCall(expression)
                }
            }, null)
        }
        return out
    }

    private fun isLiteralValue(e: IrExpression): Boolean = e is IrConst || gokotlin.backend.lower.isConstRead(e) ||
        ((e as? IrGetValue)?.symbol?.owner as? IrValueParameter)?.kind == IrParameterKind.Regular

    /** Go's zero value as it is written for a constant: `0`, `0.0`, `""`, `false`, `nil`. A field of a new struct has it already. */
    private fun isZeroLiteral(e: GoExpr): Boolean = when (e) {
        is BasicLit -> when (e.kind) { LitKind.INT -> e.intValue == 0L; LitKind.FLOAT -> e.value.toDoubleOrNull() == 0.0; LitKind.STRING -> e.value == "\"\""; else -> false }
        is Ident -> e.name == "nil" || e.name == "false"
        else -> false
    }

    // ------------------------------------------------------------ uses

    /** The class a `<this>` parameter belongs to (the dispatch receiver of a member or the `this` of a class), when it is a user class. */
    fun receiverClass(p: IrValueParameter): IrClass? {
        if (p.kind != IrParameterKind.DispatchReceiver) return null
        val owner = p.parent
        val c = (owner as? IrClass) ?: ((owner as? IrFunction)?.parent as? IrClass) ?: return null
        return c.takeIf(::isUserClass)
    }

    fun receiverIdent(p: IrValueParameter, at: IrElement): GoExpr? = receiverClass(p)?.let { Ident(names.receiver(it), host.pos(at)) }

    /**
     * `this` as a value: inside an open class the receiver is a pointer to the struct of that level, and the value of Kotlin's `this` is the
     * most-derived object, `recv.self` (it is what implements the class's interface). `receiverIdent` is the struct pointer itself.
     */
    fun thisValue(p: IrValueParameter, at: IrElement): GoExpr? {
        val c = receiverClass(p) ?: return null
        val r = Ident(names.receiver(c), host.pos(at))
        return if (TypeMapper.isOpenClass(c)) selfRead(c, r, host.pos(at)) else r
    }

    /** The user class of the `this` that [e] reads when it is a plain read of a receiver, else null. */
    private fun thisClassOf(e: IrExpression?): IrClass? = ((e as? IrGetValue)?.symbol?.owner as? IrValueParameter)?.let(::receiverClass)

    /** The struct pointer of a member access: `this` of an open class is its receiver variable (the struct of that level), anything else is the expression. */
    private fun receiverExpr(e: IrExpression): GoExpr? {
        val owner = (e as? IrGetValue)?.symbol?.owner as? IrValueParameter
        return if (owner != null && thisClassOf(e) != null) capturedField(e, owner) ?: receiverIdent(owner, e) else host.expr(e)
    }

    /** `recv.Field` of a property stored in a field. */
    fun selector(receiver: IrExpression?, property: IrProperty, at: IrElement): GoExpr? {
        if (receiver == null) { host.unsupported(at, "field ${property.name} without a receiver"); return null }
        // the value of a value class is its one property: reading it is the conversion of the value (S3-14), of the struct form the field (P-327)
        if ((property.parent as? IrClass)?.isValue == true) {
            val t = host.goType(at, property.backingField?.type ?: run { host.unsupported(at, "property ${property.name} of a value class without a field"); return null }) ?: return null
            if (TypeMapper.isStructValueClass(property.parent as IrClass)) {
                val f = names.field(property) ?: run { host.unsupported(at, "property ${property.name} has no Go field"); return null }
                return Selector(receiverExpr(receiver) ?: return null, f, host.pos(at))
            }
            return Conversion(t, receiverExpr(receiver) ?: return null, host.pos(at))
        }
        // the state of an enum entry body is a package variable of the entry (P-21, Q193)
        if ((property.parent as? IrClass)?.kind == ClassKind.ENUM_ENTRY) {
            // P-709: a `val` with a constant that overrides a member is no variable: the entry reads it as everyone does, through the enum's method
            if (!isEntryVariable(property)) property.getter?.takeIf { it.overriddenSymbols.isNotEmpty() }?.let { g -> return entryMemberRead(g, receiver, host.pos(at)) }
            if (!isEntryVariable(property)) { host.unsupported(at, "property ${property.name} of an enum entry body is a value of its dispatching member, not a variable (read it through the enum value)"); return null }
            return QualifiedName.expr(names.field(property) ?: run { host.unsupported(at, "property ${property.name} has no Go variable"); return null }, host.pos(at))
        }
        val field = names.field(property) ?: run { host.unsupported(at, "property ${property.name} has no Go field"); return null }
        // P-387 (Q888): a private property of an open class on another instance (a value of the interface): the field of its struct, `other.counterBase().n`
        if (BaseReads.viaBase(property, receiver)) {
            val own = property.parent as IrClass
            if (own !in baseReadClasses) { host.unsupported(at, "private property ${property.name} of open class ${own.name} read through another instance that the program scan did not see"); return null }
            val base = Call(Selector(receiverExpr(receiver) ?: return null, names.baseAccessor(own), host.pos(at)), emptyList(), pos = host.pos(at))
            baseCalls += base
            return Selector(base, field, host.pos(at))
        }
        // P-882: the field behind a getter of an enum (`by lazy`, `val n = 1; get() = field + 1`) is a table indexed by the entry
        if ((property.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS) return Index(Ident(field, host.pos(at)), listOf(receiverExpr(receiver) ?: return null), host.pos(at))
        return Selector(receiverExpr(receiver) ?: return null, field, host.pos(at))
    }

    /**
     * True when the accessors of [property] are called as methods at a use whose receiver is [receiver]. In its own class a final property with
     * default accessors is read and written as the field, as in a final class.
     */
    private fun accessorMethods(property: IrProperty, receiver: IrExpression?): Boolean {
        if (isEntryVariable(property)) return false // a package variable of an enum entry (P-21)
        if (!names.hasAccessorMethods(property)) return false
        return !BaseReads.isOwnField(property, thisClassOf(receiver))
    }

    /** P-487: the field that the call [c] of a property's getter reads directly (the package variable of a companion's property too), null when it is the call of a Go method. */
    fun fieldRead(c: IrCall): IrField? {
        val getter = c.symbol.owner
        val property = getter.correspondingPropertySymbol?.owner ?: return null
        if (getter.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || c.arguments.getOrNull(0)?.type?.let(TypeMapper::isErased) == true) return null
        if ((property.parent as? IrClass)?.kind == ClassKind.ENUM_ENTRY && !isEntryVariable(property)) return null // read through the method of the enum ([selector], P-709)
        return property.backingField?.takeIf { (property.parent as? IrClass)?.isCompanion == true || c.arguments.getOrNull(0)?.let { r -> !accessorMethods(property, r) } == true }
    }

    /** `x.f` for a get or set of the backing field (inside accessors, constructors and initialisers). */
    fun fieldTarget(e: IrFieldAccessExpression): GoExpr? {
        // the delegate of `I by b` is a field without a property (S3-16): `c.base_`
        if (e.symbol.owner.origin == IrDeclarationOrigin.DELEGATE) return Selector(receiverExpr(e.receiver ?: run { host.unsupported(e, "delegate field without a receiver"); return null }) ?: return null, delegateField(e.symbol.owner), host.pos(e))
        val property = e.symbol.owner.correspondingPropertySymbol?.owner ?: run { host.unsupported(e, "field ${e.symbol.owner.name} without a property"); return null }
        return selector(e.receiver, property, e)
    }

    /**
     * `P.describe()` where `describe` is a default member that the companion of `P` gets from an interface it implements (P-21, Q193): a method call on the
     * value of the companion. Null (without a diagnostic) for any other call: the members the companion declares itself are package-level functions.
     */
    fun companionMemberCall(c: IrCall): GoExpr? {
        val callee = c.symbol.owner
        val comp = callee.parent as? IrClass ?: return null
        if (!comp.isCompanion || !callee.isFakeOverride) return null
        val value = names.companionObject(comp) ?: return null
        val name = names.method(callee) ?: return null
        val p = host.pos(c)
        val args = host.callArgs(c, callee, p) ?: return null
        return Call(Selector(QualifiedName.expr(value, p), name, p), args.args, args.ellipsis, pos = p)
    }

    /**
     * P-345 (MK-34): a call that names the Go interface method of a binding stub itself (`io.Writer.write`) on a receiver whose static type is a Kotlin type with the method's
     * Kotlin twin (GoImplements.twin): the frontend does so on a type parameter bounded by a Kotlin interface that extends the Go interface (`fun <T : BufWriter> f(t: T) =
     * t.write(p)`). [twinTarget] is that member, null for every other call (a Go interface, a Go type: the Go call); [twinCall] is the call of the twin, `t.Write_(p)`,
     * as through the interface itself.
     */
    fun twinTarget(c: IrCall): IrSimpleFunction? {
        if (c.superQualifierSymbol != null) return null
        val callee = c.symbol.owner
        val parent = callee.parent as? IrClass ?: return null
        if (!GoStub.isStubClass(parent) || !GoStub.isInterface(parent)) return null
        val stub = GoStub.of(callee)?.takeIf { it.recv == "interface" } ?: return null
        val recv = c.arguments.getOrNull(callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }) ?: return null
        return twinMember(recv.type, callee, GoImplements.twinName(stub), HashSet())
    }

    /** See [twinTarget]; null after a diagnostic. */
    fun twinCall(c: IrCall, member: IrSimpleFunction): GoExpr? {
        val callee = c.symbol.owner
        val recv = c.arguments[callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }] ?: run { host.unsupported(c, "member call without a receiver"); return null }
        val p = host.pos(c)
        val args = host.callArgs(c, member, p) ?: return null
        return Call(Selector(host.expr(recv) ?: return null, names.method(member) ?: run { host.unsupported(c, "call of ${callee.name}: no Go method"); return null }, p), args.args, args.ellipsis, pos = p)
    }

    /** The member of the Kotlin type [t] (a class or interface of the program, or the bounds of a type parameter) that overrides [stubFn] and is its twin [twin]. */
    private fun twinMember(t: IrType, stubFn: IrSimpleFunction, twin: String, seen: MutableSet<IrTypeParameter>): IrSimpleFunction? {
        when (val owner = (t as? IrSimpleType)?.classifier?.owner) {
            is IrTypeParameter -> { if (!seen.add(owner)) return null; return owner.superTypes.firstNotNullOfOrNull { twinMember(it, stubFn, twin, seen) } }
            is IrClass -> {
                if (!isUserClass(owner)) return null
                fun overrides(f: IrSimpleFunction): Boolean = f.overriddenSymbols.any { it.owner === stubFn || overrides(it.owner) }
                return owner.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { overrides(it) }?.takeIf { names.method(it) == twin }
            }
            else -> return null
        }
    }

    /** A call of a member function or accessor of a user class: a method call, or the field itself for a default getter. */
    fun call(c: IrCall): GoExpr? {
        val callee = c.symbol.owner
        val p = host.pos(c)
        val property = callee.correspondingPropertySymbol?.owner
        // `Box<*>` is `any`: nothing of the class can be reached through it (ADR-0003)
        c.arguments.getOrNull(0)?.type?.takeIf { TypeMapper.isErased(it) }?.let { t ->
            if (TypeMapper.hasErasedInterface(t)) return erasedCall(c, callee, t, p)
            host.unsupported(c, "member ${callee.name} of ${TypeMapper.typeText(t, variance = true)}: a use-site variant `Box<in X>` of a generic class is erased to `any`, cast it to a concrete instantiation first"); return null
        }
        if (callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && property != null && !accessorMethods(property, c.arguments[0])) {
            if (property.setter === callee) { host.unsupported(c, "assignment to ${property.name} used as a value"); return null }
            val read = selector(c.arguments[0], property, c) ?: return null
            // P-419: the `[]byte` field of a ByteArray property of a tagged class is read as the `[]int8` view
            return taggedBytes.read(property, read) { host.importPkg(Templates.RT) }
        }
        if (isEnumBuiltin(callee)) return enumCall(c, callee)
        if (!callee.isFakeOverride && (callee.parent as? IrClass)?.let(::isEntryClass) == true) return entryCall(c, callee, p)
        if (callee.typeParameters.isNotEmpty()) return liftedCall(c, callee, p)
        // P-345: a member that implements a Go interface method through a wrapper is its exported Kotlin twin (`Update_` next to `Update`), which Kotlin code of every package
        // calls directly (P-120 called the Go method from another package while the member was unexported)
        val name = names.method(callee)
        if (name == null) {
            if (StdlibMembers.overridesAny(callee)) return anyMemberCall(c, callee)
            // P-209: `squares.iterator()` of an interface of the program that extends `Iterable` (its Go interface embeds `rt.Iterable`): the method of the rt interface
            StdlibMembers.inheritedIteratorName(callee)?.let { n ->
                val recv = c.arguments[0] ?: run { host.unsupported(c, "member call without a receiver"); return null }
                return Call(Selector(host.expr(recv) ?: return null, n, p), emptyList(), pos = p)
            }
            // P-697: `g.close()` of `interface G : AutoCloseable`, whose Go interface embeds `rt.AutoCloseable`
            StdlibMembers.inheritedRtName(callee)?.let { n ->
                val recv = c.arguments[0] ?: run { host.unsupported(c, "member call without a receiver"); return null }
                val args = c.arguments.drop(1).mapIndexed { i, a -> host.exprAs(a ?: return null, callee.parameters[i + 1].type) ?: return null }
                return Call(Selector(host.expr(recv) ?: return null, n, p), args, pos = p)
            }
            // P-334 (MK-08): a Go method that a Kotlin interface inherits without a Kotlin name is the Go call, as through a `val w: Writer`. Since P-345 a method that needs
            // a wrapper has the twin `Write_` (named above), so this is a method with the Go signature (`s.String()` of `interface S : fmt.Stringer`), called as it is
            if (c.superQualifierSymbol == null) GoImplements.stubFunction(callee)?.let { return host.stubCall(c, it) }
            host.unsupported(c, "call of ${callee.name}: no Go method")
            return null
        }
        val recvArg = c.arguments[0] ?: run { host.unsupported(c, "member call without a receiver"); return null }
        val args = host.callArgs(c, callee, p) ?: return null
        val superOf = c.superQualifierSymbol?.owner
        // super<I>.f() of an interface: the package function of the default body, called with the receiver (no dynamic dispatch)
        if (superOf != null && superOf.kind == ClassKind.INTERFACE) {
            val target = defaultTarget(callee)
            val fn = target?.let { names.defaultFunction(it) } ?: run { host.unsupported(c, "super<${superOf.name}>.${callee.name}() has no default body"); return null }
            return Call(QualifiedName.expr(fn), listOf(host.expr(recvArg) ?: return null) + args.args, args.ellipsis, interfaceArguments(recvArg.type, superOf, c) ?: return null, pos = p)
        }
        // an enum is a Go `int`: the body of its member is a part of the method that switches on the entry, not a function that an entry could call
        if (superOf != null && superOf.kind == ClassKind.ENUM_CLASS) { host.unsupported(c, "super call of ${callee.correspondingPropertySymbol?.owner?.name ?: callee.name} of enum ${superOf.name} in an entry (move the code of the enum's member to another function and call that)"); return null }
        // super.f() of a class: a static call on the embedded base struct, never `self` (that would be the override itself)
        if (superOf != null) {
            val embedded = structName(superOf) ?: run { host.unsupported(c, "super call of ${callee.name} on a class without a Go struct"); return null }
            return Call(Selector(Selector(receiverExpr(recvArg) ?: return null, embedded.substringAfterLast('.'), p), name, p), args.args, args.ellipsis, pos = p)
        }
        // a private member of an interface is not in its method set: the package function that holds its body
        if (callee.visibility == DescriptorVisibilities.PRIVATE && (callee.parent as? IrClass)?.kind == ClassKind.INTERFACE) {
            val fn = names.defaultFunction(callee) ?: run { host.unsupported(c, "call of ${callee.name} has no Go function"); return null }
            val targs = (callee.parent as? IrClass)?.takeIf { it.typeParameters.isNotEmpty() }?.let { interfaceArguments(recvArg.type, it, c) ?: return null } ?: emptyList()
            return Call(QualifiedName.expr(fn), listOf(host.expr(recvArg) ?: return null) + args.args, args.ellipsis, targs, pos = p)
        }
        // inside an open class a virtual member is called on `self`, so that the override of a subclass runs (ADR-0002); anything else is static
        val ownThis = thisClassOf(recvArg)
        val receiver = if (ownThis != null && TypeMapper.isOpenClass(ownThis) && callee.modality != Modality.FINAL) host.expr(recvArg) else receiverExpr(recvArg)
        // a `@Throws` method (P-39): the body in the Go package of the class, the wrapper from another package, whose error is thrown again
        names.throwsBody(callee)?.let { bodyName ->
            if (names.inCurrentPackage(callee)) return Call(Selector(receiver ?: return null, bodyName, p), args.args, args.ellipsis, pos = p)
            return GoThrows.rethrow(host.importPkg(Templates.RT), Call(Selector(receiver ?: return null, name, p), args.args, args.ellipsis, pos = p), host.throwsResults(callee), p, if (callee.isSuspend) host.signature(callee) else null)
        }
        // P-401: on a receiver whose class has one implementation in the closed world of a `--prod` build, the call of that implementation's method (`x.(*K).M()`)
        val direct = if (ownThis == null && receiver != null) closedReceiver(c, recvArg, callee, args.args, receiver, p) else null
        val goCall = Call(Selector(direct ?: receiver ?: return null, name, p), args.args, args.ellipsis, pos = p)
        // P-113: the member has the several results of the Go method; Kotlin code gets the `Pair` / `Triple` back
        GoImplements.stubMethod(callee)?.takeIf { GoImplements.directMulti(callee, it) }?.let {
            val values = (callee.returnType as? IrSimpleType)?.arguments?.map { a -> host.goType(c, (a as? IrTypeProjection)?.type ?: return null) ?: return null } ?: return null
            return Call(Selector(Ident(host.importPkg(Templates.RT), p), if (values.size == 2) "MakePair" else "MakeTriple", p), listOf(goCall), targs = values, pos = p)
        }
        return goCall
    }

    /**
     * P-401 (ADR-0057 kind (b)): the receiver `x.(*K)` of a call on [recvArg] whose static class has the one implementation `K` in the [closedWorld], so that Go
     * calls `K`'s method directly (and may inline it); null keeps the interface call. The plain assertion is one compare of the itab word against a constant
     * (a generic `rt` helper cost a conversion to `any`, a nil test and a dictionary compare per call, which ate the gain, P-401 review). On a nil interface
     * it panics with Go's `TypeAssertionError` "... is nil, not *K", which `rt` maps to the NullPointerException of the interface call, with its message (Q991);
     * a typed nil `*K` is the receiver as before.
     * - `K` must be nameable without a new import edge: in the package of the call, or in the package of the class (which the call reaches already, it holds a
     *   value of its type); an unexported `K` of the class's package is named by its exported alias (`text.BlockReaderImpl_`, declared after generation).
     * - The arguments must be inert ([gokotlin.backend.ClosedWorld.inert]): the interface call checks a nil receiver after evaluating them, and Go leaves the
     *   order of a type assertion against the calls of the arguments open.
     * Every Go type, signature and name stays the same as without the closed world; only this expression changes, at the same position.
     */
    private fun closedReceiver(c: IrCall, recvArg: IrExpression, callee: IrSimpleFunction, args: List<GoExpr>, receiver: GoExpr, p: SourcePos?): GoExpr? {
        val world = closedWorld ?: return null
        val cls = (recvArg.type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        val k = world.implementation(cls) ?: return null
        if (GoImplements.stubMethod(callee) != null) { world.stats.skip(c, gokotlin.backend.ClosedWorld.Skip.GO_METHOD); return null }
        if (!args.all(gokotlin.backend.ClosedWorld::inert)) { world.stats.skip(c, gokotlin.backend.ClosedWorld.Skip.ARGUMENTS); return null }
        val type: GoType = when {
            names.inCurrentPackage(k) -> host.goType(c, k.defaultType) ?: return null
            !names.samePackage(k, cls) -> { world.stats.skip(c, gokotlin.backend.ClosedWorld.Skip.IMPORT_EDGE); return null }
            else -> {
                val qualified = names.type(k) ?: return null
                val simple = qualified.substringAfterLast('.')
                if (simple.firstOrNull()?.isUpperCase() == true) host.goType(c, k.defaultType) ?: return null
                else {
                    val alias = world.alias(k)
                    if (alias == null || world.selection) { world.stats.skip(c, gokotlin.backend.ClosedWorld.Skip.GROUP_SELECTION); return null }
                    world.usedAliases += k
                    GoType.Pointer(QualifiedName.type(QualifiedName.of(qualified.substringBeforeLast('.'), alias)))
                }
            }
        }
        world.stats.direct(c)
        return TypeAssert(receiver, type, p)
    }

    /**
     * P-116 (Q467): a callable reference to a member function of a class of the program. A bound one (`this::f`, `::f` inside the class, `obj::f`) is the Go method value `obj.F` (the
     * receiver is evaluated once, when the reference is made, as in Kotlin); an unbound one (`Box::f`, the receiver is the first parameter) is the method expression `(*Box).F`.
     * A value class is a Go struct or a named type: the method value `v.Dot` copies it, as Kotlin does, and the method expression is `V.Dot` (P-644).
     * Null after a diagnostic: a member extension, a generic member, and a member that is the Go method with several results ([GoImplements.directMulti]:
     * its Go method returns the values, not the Kotlin `Pair` that the function type has).
     */
    fun memberReference(e: org.jetbrains.kotlin.ir.expressions.IrFunctionReference, target: IrSimpleFunction): GoExpr? {
        val p = host.pos(e)
        fun no(why: String): GoExpr? { host.unsupported(e, "callable reference to the member ${target.name}: $why"); return null }
        val owner = target.parent as? IrClass ?: return no("not a member of a class")
        if (target.typeParameters.isNotEmpty()) return no("a generic member (call it in a lambda, `{ x -> obj.${target.name}(x) }`)")
        if (target.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) return no("a member extension (call it in a lambda)")
        GoImplements.stubMethod(target)?.takeIf { GoImplements.directMulti(target, it) }?.let { return no("it is the Go method with several results, which returns the values and not the `Pair` of the function type (call it in a lambda, `{ m -> obj.${target.name}(m) }`)") }
        val name = names.throwsBody(target)?.also { if (!names.inCurrentPackage(target)) return no("a @Throws member of another package (its Go method returns an error: call it in a lambda)") } ?: names.method(target) ?: return no("it has no Go name")
        val dispatch = target.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
        if (dispatch < 0) return no("it has no receiver")
        if (e.arguments.withIndex().any { (i, a) -> a != null && i != dispatch }) return no("a bound extension receiver")
        val bound = e.arguments.getOrNull(dispatch)
        if (bound != null) {
            // as a call: inside an open class a virtual member is reached through `self`, so that the override of a subclass runs (ADR-0002)
            val ownThis = thisClassOf(bound)
            val receiver = (if (ownThis != null && TypeMapper.isOpenClass(ownThis) && target.modality != Modality.FINAL) host.expr(bound) else receiverExpr(bound)) ?: return null
            // P-348: a member with `rt.Opt[X]` in its signature gets an adapter to the boxes of the function type (the method value is made once, as the receiver is read once)
            return host.optAdapter(target, Selector(receiver, name, p), e)
        }
        val receiverType = ((e.type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return no("the type of the receiver is not known")
        val go = host.goType(e, receiverType) ?: return null
        return host.optAdapter(target, Selector(if (go is GoType.Pointer) Paren(TypeExpr(go, p), p) else TypeExpr(go, p), name, p), e, go)
    }

    // ------------------------------------------------------------ star projection (Q113, ADR-0021)

    /** True when [t] mentions a type parameter of [c] (`T`, `List<T>`, `(T) -> R`). */
    private fun mentions(t: IrType, c: IrClass): Boolean =
        TypeMapper.typeParameter(t)?.let { it in c.typeParameters } == true || (t as? IrSimpleType)?.arguments?.any { (it as? IrTypeProjection)?.type?.let { a -> mentions(a, c) } == true } == true

    private fun isOwnParameter(t: IrType, c: IrClass): Boolean = TypeMapper.typeParameter(t)?.let { it in c.typeParameters } == true

    /** The result type that [c] shows through its erased interface: `any` for its own `T` / `T?`, the type itself when it does not mention a type parameter, else null (not reachable through `Box<*>`). */
    private fun erasedResult(c: IrClass, t: IrType): GoType? = when {
        isOwnParameter(t, c) -> GoType.Named(null, "any")
        !mentions(t, c) -> host.goType(c, t)
        else -> null
    }

    /** One member of the erased interface of [c]: the declaration it stands for, its method name (`GetAny`) and the Go expression pieces to call it. */
    private class ErasedMember(val decl: IrDeclaration, val name: String, val function: IrSimpleFunction, val property: IrProperty?)

    private fun erasedMembers(c: IrClass): List<ErasedMember> {
        val out = ArrayList<ErasedMember>()
        for (d in c.declarations) when (d) {
            is IrProperty -> {
                val getter = d.getter ?: continue
                if (d.isFakeOverride || d.visibility == DescriptorVisibilities.PRIVATE || d.isDelegated || d.backingField == null && d.getter?.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) continue
                if (erasedResult(c, getter.returnType) == null) continue
                val base = if (getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !names.hasAccessorMethods(d)) names.field(d) else names.method(getter)
                if (base != null) out += ErasedMember(d, base + TypeMapper.ERASED_SUFFIX, getter, d)
            }
            is IrSimpleFunction -> {
                if (d.isFakeOverride || d.visibility == DescriptorVisibilities.PRIVATE || d.typeParameters.isNotEmpty() || d.correspondingPropertySymbol != null || d.isSuspend) continue
                if (StdlibMembers.overridesKnown(d) || d.parameters.any { it.kind == IrParameterKind.ExtensionReceiver || it.varargElementType != null }) continue
                if (d.parameters.any { it.kind == IrParameterKind.Regular && mentions(it.type, c) }) continue
                if (!TypeMapper.isUnit(d.returnType) && erasedResult(c, d.returnType) == null) continue
                val base = names.method(d) ?: continue
                out += ErasedMember(d, base + TypeMapper.ERASED_SUFFIX, d, null)
            }
            else -> {}
        }
        return out
    }

    /**
     * The non-generic interface of a generic final class that the program star-projects, and the methods of the struct that implement it:
     * `type BoxAny interface { GetAny() any }`, `func (b *Box[T]) GetAny() any { return rt.Erase(b.Get()) }`. A member that Kotlin lets
     * through `Box<*>` is in it: no type parameter in a parameter, a result that is `T` (as `any`) or does not mention it. (Q113, ADR-0021)
     * P-361 (Q844): its first method is the marker of the class (`isBox()`), so that `x is Box<*>` is nominal: Go's assertion is structural, and another type
     * with the same erased members (or any value, for a class with none) satisfied it. An open class's struct has the marker already, a final class gets it here.
     */
    private fun erasedInterface(c: IrClass, typeName: String, recv: String, self: GoType, decls: MutableList<GoDecl>) {
        val p = host.pos(c)
        val marker = names.marker(c)
        val methods = arrayListOf(Method(marker, Signature()))
        val impls = ArrayList<GoDecl>()
        if (!TypeMapper.isOpenClass(c)) impls += FuncDecl(Receiver(recv, self), marker, sig = Signature(), body = Block(emptyList(), p), pos = p)
        for (m in erasedMembers(c)) {
            val ret = m.function.returnType
            // P-348: a `Segment?` parameter or result of the member is its `rt.Opt[Segment]` here too
            // P-374: the results `(X, bool)` of an `X?` result too, passed on as they are
            val opts = if (gokotlin.backend.OptResults.of(m.function)) host.optResultParams(m.function) ?: continue else null
            val result = if (TypeMapper.isUnit(ret)) null else if (TypeMapper.optReturn(m.function) || TypeMapper.optOverride(m.function) != null) host.declType(m.function, m.function) ?: continue else erasedResult(c, ret) ?: continue
            val params = m.function.parameters.filter { it.kind == IrParameterKind.Regular }.mapIndexed { i, prm -> Param("p$i", host.declType(prm, prm) ?: return) }
            val sig = Signature(params, opts ?: listOfNotNull(result?.let { Param(null, it) }))
            methods += Method(m.name, sig)
            val target = names.method(m.function)
            // an open class calls its members on `self`, so that an override runs (ADR-0002)
            val self0: GoExpr = if (TypeMapper.isOpenClass(c)) selfRead(c, Ident(recv, p), p) else Ident(recv, p)
            val read: GoExpr = when {
                m.property != null && (names.field(m.property) != null) && !(m.function.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || names.hasAccessorMethods(m.property)) ->
                    taggedBytes.read(m.property, Selector(Ident(recv, p), names.field(m.property)!!, p)) { host.importPkg(Templates.RT) } // P-419: the view of a `[]byte` field
                target != null -> Call(Selector(self0, target, p), params.map { Ident(it.name!!, p) }, pos = p)
                else -> continue
            }
            val body = when {
                result == null -> ExprStmt(read, p)
                isOwnParameter(ret, c) -> Return(listOf(Call(Selector(Ident(host.importPkg(Templates.RT), p), "Erase", p), listOf(read), pos = p)), p)
                else -> Return(listOf(read), p)
            }
            impls += FuncDecl(Receiver(recv, self), m.name, sig = sig, body = Block(listOf(body), p), pos = p)
        }
        decls += TypeDecl(typeName + TypeMapper.ERASED_SUFFIX, type = GoType.Interface(methods), pos = p)
        decls += impls
    }

    /** `b.GetAny()`: a call of a member through `Box<*>`; what the interface does not have is reported (Kotlin does not let an `in` position through either). */
    private fun erasedCall(c: IrCall, callee: IrSimpleFunction, t: IrType, p: SourcePos?): GoExpr? {
        val cls = TypeMapper.userClass(t)!!
        if (StdlibMembers.isAnyMember(callee) || StdlibMembers.overridesAny(callee)) return anyMemberCall(c, callee)
        val member = erasedMembers(cls).firstOrNull { it.function === callee || it.function.overriddenSymbols.any { o -> o.owner === callee } }
            ?: run { host.unsupported(c, "member ${callee.name} of ${TypeMapper.typeText(t)}: only members whose parameters do not mention the type parameter can be reached through a star projection"); return null }
        val recvArg = c.arguments[0] ?: return null
        val args = host.callArgs(c, callee, p) ?: return null
        val call = Call(Selector(host.expr(recvArg) ?: return null, member.name, p), args.args, args.ellipsis, pos = p)
        // `Box<out Shape>`: the member returns `any`, Kotlin knows the type (the projection): `rt.Widen[Shape](x)` (nil stays nil)
        if (!TypeMapper.isUnit(c.type) && isOwnParameter(callee.returnType, cls) && !TypeMapper.isAny(c.type)) {
            if (TypeMapper.isBoxed(c.type) || TypeMapper.isValueOpt(c.type)) { host.unsupported(c, "member ${callee.name} of ${TypeMapper.typeText(t)} returns a nullable value type (`Int?`); cast the box to a concrete instantiation first"); return null }
            val goType = host.goType(c, c.type) ?: return null
            return Call(Selector(Ident(host.importPkg(Templates.RT), p), "Widen", p), listOf(call), targs = listOf(goType), pos = p)
        }
        return call
    }

    /** `Box_map(b, f)`: the call of a generic member, which is a package function with the receiver first (see [liftedMember]). */
    private fun liftedCall(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
        val cls = callee.parent as? IrClass
        val fn = names.lifted(callee)
        if (cls == null || fn == null) { host.unsupported(c, "call of generic member ${callee.name} (${genericMember(callee)})"); return null }
        val recvArg = c.arguments[0] ?: run { host.unsupported(c, "member call without a receiver"); return null }
        val args = host.callArgs(c, callee, p) ?: return null
        val recv = receiverExpr(recvArg) ?: return null
        val sup = generics.supertypeOf(recvArg.type, cls) as? IrSimpleType ?: run { host.unsupported(c, "receiver of ${callee.name} is not a ${cls.name}"); return null }
        val classArgs = sup.arguments.map { (it as? IrTypeProjection)?.type ?: run { host.unsupported(c, "star projection as the receiver type of ${callee.name}"); return null } }
        val ownArgs = c.typeArguments.map { it ?: run { host.unsupported(c, "call of ${callee.name} without all its type arguments"); return null } }
        val targs = host.typeArguments(c, callee, cls.typeParameters + callee.typeParameters, classArgs + ownArgs, args, recvArg to recv) ?: return null
        return Call(QualifiedName.expr(fn, p), listOf(recv) + args.args, args.ellipsis, targs, pos = p)
    }

    /**
     * P-726: `super.toString()`, `super.equals(x)`, `super.hashCode()`, `super.message` and `super.cause` where no class of the program above has the member, so
     * Kotlin's is the one of `Throwable`, `Enum` or `Any`; null (not mine) for every other call. It is what the class of `this` has, whatever `super<..>` names:
     * an exception reads its `rt` base (`b.ExceptionBase.String()`, the text of `Throwable.toString`, never the override that calls it), an enum gives the entry
     * name, `==` and the hash of the entry, any other class `ClassName@hash`, the identity and the identity hash (rt.IdentityString, rt.IdentityHashCode).
     */
    fun inheritedSuperMember(c: IrCall): Pair<Unit, GoExpr?>? {
        if (c.superQualifierSymbol == null) return null
        val callee = c.symbol.owner
        val name = callee.name.asString()
        val ofThrowable = (name == "<get-message>" || name == "<get-cause>") &&
            (StdlibMembers.overridesThrowable(callee) || (callee.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.Throwable")
        if (!ofThrowable && !StdlibMembers.overridesAny(callee) && !StdlibMembers.isAnyMember(callee)) return null
        val real = if (callee.isFakeOverride) callee.resolveFakeOverride() else callee
        if (real != null && isMember(real)) return null // the body of a class of the program: a static call on its struct
        val recvArg = c.arguments[0] ?: return null
        // in a default argument, which the call site evaluates, `this` is the variable that holds the receiver
        val written = thisClassOf(recvArg)
        val own = (written ?: (recvArg as? IrGetValue)?.let { (it.type as? IrSimpleType)?.classOrNull?.owner }?.takeIf(::isUserClass))?.takeUnless { it.isValue } ?: return null
        val p = host.pos(c)
        fun done(e: GoExpr?): Pair<Unit, GoExpr?> = Unit to e
        fun rt(member: String): Selector = Selector(Ident(host.importPkg(Templates.RT), p), member, p)
        val enum = enumOfEntry(own) ?: own.takeIf { it.kind == ClassKind.ENUM_CLASS }
        if (enum == null && isException(own) && name != "hashCode" && name != "equals") {
            if (written == null && TypeMapper.isOpenClass(own)) return null // the variable holds the interface value, not the struct
            val embedded = superclass(own)?.let(::embeddedField) ?: exceptionSuper(own)?.let { TypeMapper.exceptionName(it) + "Base" } ?: return null
            val method = when (name) { "<get-message>" -> "Message"; "<get-cause>" -> "Cause"; else -> "String" }
            return done(Call(Selector(Selector(receiverExpr(recvArg) ?: return done(null), embedded, p), method, p), emptyList(), pos = p))
        }
        val self = host.expr(recvArg) ?: return done(null)
        return done(when (name) {
            "toString" -> if (enum != null) nameRead(enum, self, p, c) else Call(rt("IdentityString"), listOf(self), pos = p)
            "hashCode" -> Call(rt(if (enum != null) "HashCode" else "IdentityHashCode"), listOf(self), pos = p)
            "equals" -> {
                val other = c.arguments[1] ?: return done(null)
                val value = host.exprAs(other, callee.parameters[1].type) ?: return done(null)
                Binary("==", self, if (TypeMapper.isAny(other.type) || (other as? IrConst)?.value == null && other is IrConst) value else Conversion(GoType.Any(), value, p), p)
            }
            else -> { host.unsupported(c, "super call `super.$name()` of ${own.name}"); null }
        })
    }

    /** True when [c] or a class above it calls `super.toString()` of `Any` (P-726): `ClassName@hash` is printed although the class has a `toString`. */
    private fun printsIdentity(c: IrClass): Boolean {
        var found = false
        for (cls in generateSequence(c, ::superclass)) cls.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrCall && element.superQualifierSymbol != null && element.symbol.owner.let { it.name.asString() == "toString" && it.resolveFakeOverride()?.let(::isMember) != true }) found = true
                if (!found) element.acceptChildrenVoid(this)
            }
        })
        return found
    }

    /**
     * `x.equals(y)`, `x.toString()`, `x.hashCode()` of a class or interface of the user's code that does not override the member itself (S3-12).
     * A class without an override compares by identity (equals), prints `ClassName@hash` (toString) and hashes its identity (hashCode), all through
     * `rt` (`rt.Equals`, `rt.ToString`, `rt.HashCode`, S3-20, P-09): the value decides at run time, which also covers an interface receiver.
     */
    private fun anyMemberCall(c: IrCall, callee: IrSimpleFunction): GoExpr? {
        val p = host.pos(c)
        if (callee.name.asString() == "equals") host.equalsWithNull(c.arguments[0] ?: return null, c.arguments[1] ?: return null, p)?.let { return it }
        val recv = host.expr(c.arguments[0] ?: return null) ?: return null
        fun rt(): Ident = Ident(host.importPkg(Templates.RT))
        val owner = callee.parent as? IrClass
        return when (callee.name.asString()) {
            "equals" -> Call(Selector(rt(), "Equals"), listOf(recv, host.expr(c.arguments[1] ?: return null) ?: return null), pos = p)
            // without an override the value decides at run time: `ClassName@<hex identity hash>` and the identity hash (P-09, Q107)
            "toString" -> Call(Selector(rt(), "ToString"), listOf(recv), pos = p)
            "hashCode" -> Call(Selector(rt(), "HashCode"), listOf(recv), pos = p)
            else -> { host.unsupported(c, "call of ${callee.name} on ${owner?.name}"); null }
        }
    }

    /** True when [c] or a superclass overrides `equals` (S3-12): the references of its class then compare with `rt.Equals`. */
    fun hasEquals(c: IrClass): Boolean = overrides(c, "equals")

    /** True when [c] or a superclass overrides `hashCode`: its Go type has the method `HashCode()` (P-472). */
    fun hasHashCode(c: IrClass): Boolean = overrides(c, "hashCode")

    /** True when [c] or a superclass overrides `toString` (S3-12): its text is the Go method `String()`. */
    fun hasToString(c: IrClass): Boolean = overrides(c, "toString")

    private fun overrides(c: IrClass, member: String): Boolean =
        (member == "toString" && exceptionSuper(c) != null) || // an exception has the String() of rt.ThrowableBase
        c.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && it.name.asString() == member && StdlibMembers.overridesAny(it) } ||
            superclass(c)?.let { overrides(it, member) } == true

    /** True when the enum (S3-20) or one of its entries (P-705) declares a `toString`: the Go method `String()` is then that override, not the entry-name table. */
    private fun enumOverridesString(c: IrClass): Boolean = declaresString(c) || c.declarations.any { it is IrEnumEntry && it.correspondingClass?.let(::declaresString) == true }

    private fun declaresString(c: IrClass): Boolean = c.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && StdlibMembers.anyGoName(it) == "String" }

    /** The members every enum class has without declaring them: `valueOf`, `values`, `entries`, `name`, `ordinal`, `compareTo`, `toString`. */
    private fun isEnumBuiltin(f: IrSimpleFunction): Boolean {
        val owner = (f.parent as? IrClass)?.let { enumOfEntry(it) ?: it } ?: return false
        if (owner.kind != ClassKind.ENUM_CLASS || !isUserClass(owner)) return false
        return f.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER || (f.isFakeOverride && f.name.asString() in setOf("<get-name>", "<get-ordinal>", "compareTo", "toString"))
    }

    /** `colorNames[c]`: the entry name, for an enum whose `String()` is an override. */
    private fun nameRead(c: IrClass, value: GoExpr, p: SourcePos?, at: IrElement = c): GoExpr? {
        val table = names.enumNames(c) ?: run { host.unsupported(at, "enum ${c.name} has no name table"); return null }
        // the table of an enum of another Go package is not exported: the names are written here
        if (names.inCurrentPackage(c)) return Index(QualifiedName.expr(table, p), listOf(value), p)
        val entryNames = c.declarations.filterIsInstance<IrEnumEntry>().map { BasicLit.string(it.name.asString(), p) }
        return Index(CompositeLit(GoType.Array(null, GoType.Named(null, "string")), entryNames, p), listOf(value), p)
    }

    private fun enumCall(c: IrCall, callee: IrSimpleFunction): GoExpr? {
        val owner = (callee.parent as IrClass).let { enumOfEntry(it) ?: it }
        val p = host.pos(c)
        val int = GoType.Named(null, "int")
        fun receiver(i: Int = 0): GoExpr? = host.expr(c.arguments[i] ?: run { host.unsupported(c, "call of ${callee.name} without a receiver"); return null })
        return when (callee.name.asString()) {
            "valueOf" -> {
                val fn = names.enumValueOf(owner) ?: run { host.unsupported(c, "enum ${owner.name} has no valueOf"); return null }
                Call(QualifiedName.expr(fn), host.callArgs(c, callee, p)?.args ?: return null, pos = p)
            }
            "values", "<get-entries>" -> {
                val entries = names.enumEntriesVar(owner) ?: run { host.unsupported(c, "enum ${owner.name} has no entries (kotlin.enums.EnumEntries is missing from the stdlib)"); return null }
                if (callee.name.asString() == "values") Call(Selector(Ident(host.importPkg("slices")), "Clone"), listOf(QualifiedName.expr(entries, p)), pos = p) else QualifiedName.expr(entries, p)
            }
            // `name` is the entry-name table; when the enum overrides toString, String() is the override, so the table is read directly (S3-20)
            "<get-name>" -> if (!enumOverridesString(owner)) Call(Selector(receiver() ?: return null, "String", p), emptyList(), pos = p)
                else nameRead(owner, receiver() ?: return null, p, c)
            // P-705: `super.toString()` in the `toString` of an entry of an enum without one is the name
            "toString" -> if (c.superQualifierSymbol != null) nameRead(owner, receiver() ?: return null, p, c)
                else Call(Selector(receiver() ?: return null, "String", p), emptyList(), pos = p)
            "<get-ordinal>" -> Conversion(int, receiver() ?: return null, p)
            "compareTo" -> Binary("-", Conversion(int, receiver() ?: return null, p), Conversion(int, receiver(1) ?: return null, p), p)
            else -> { host.unsupported(c, "call of ${callee.name} on an enum"); null }
        }
    }

    /** The Go constant of an enum entry that is read (`Color.RED`). */
    fun enumValue(e: IrGetEnumValue): GoExpr? =
        names.enumEntry(e.symbol.owner)?.let { QualifiedName.expr(it, host.pos(e)) } ?: run { host.unsupported(e, "enum entry ${e.symbol.owner.name} has no Go name"); null }

    /** `recv.X = v` for a call of the default setter of a member property; null when [c] is something else. */
    fun defaultSetter(c: IrCall): Pair<IrProperty, GoExpr>? {
        val callee = c.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner ?: return null
        if (callee.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || property.setter !== callee || !isMember(callee) || accessorMethods(property, c.arguments[0])) return null
        return property to (selector(c.arguments[0], property, c) ?: return null)
    }

    /** True when [e] reads the property that setter call [setter] writes, on the same stable receiver (the `x.p` of `x.p = x.p + 1`). */
    fun readsSame(e: IrExpression?, setter: IrCall): Boolean {
        val get = e as? IrCall ?: return false
        val prop = setter.symbol.owner.correspondingPropertySymbol?.owner ?: return false
        if (get.symbol.owner.correspondingPropertySymbol?.owner !== prop || get.symbol.owner === setter.symbol.owner) return false
        return gokotlin.backend.lower.samePath(get.arguments[0], setter.arguments[0])
    }

    /** `NewX(args)` for the call of a constructor of a user class; null (without a diagnostic) when [c] constructs something else. */
    fun constructorCall(c: IrConstructorCall): GoExpr? {
        val ctor = c.symbol.owner
        val cls = ctor.parentAsClass
        if (!isUserClass(cls)) return null
        val name = names.constructor(ctor) ?: run { host.unsupported(c, "constructor of ${cls.name} has no Go name"); return null }
        val args = host.callArgs(c, ctor, host.pos(c)) ?: return null
        val classArgs = c.typeArguments.take(cls.typeParameters.size).map { it ?: run { host.unsupported(c, "constructor call of ${cls.name} without all its type arguments"); return null } }
        if (cls.typeParameters.isNotEmpty() && TypeMapper.isErased(c.type)) { host.unsupported(c, "constructor call of ${cls.name} with a star projection or a use-site variance"); return null }
        val targs = host.typeArguments(c, ctor, cls.typeParameters, classArgs, args) ?: return null
        // an anonymous object takes its captured values as the last arguments, read where the object is made (S3-17)
        // (P-580, P-581: the arguments of the call have the ones that are constructor parameters)
        val captured = names.captured(c).filter { !AnonymousObjects.isPassed(it, cls) }.map { d -> readValue(c, d) ?: return null }
        return Call(QualifiedName.expr(name), args.args + captured, args.ellipsis, targs, pos = host.pos(c))
    }

    /** P-550: the captured parameters while the struct literal of an anonymous object is written, with the constructor's parameters that hold them; a lookup table. */
    private var literalCaptures: Map<IrDeclaration, String> = emptyMap()

    /**
     * The field of the captured value [d] inside the anonymous object being generated, or null when [d] is no captured value of it: the value
     * of a `val` or a parameter is read from the object's receiver, never from the Go variable of the enclosing function, which a closure
     * does not reach from a method of a package-level struct.
     */
    fun capturedRead(at: IrElement, d: IrDeclaration): GoExpr? {
        literalCaptures[d]?.let { return Ident(it, host.pos(at)) }
        entryArgumentVariables[d]?.let { return Ident(it, host.pos(at)) }
        val field = capturedField(at, d) ?: return null
        // `this` of an enclosing open class is the interface value of its struct (`self`), as in the class itself (S3-29)
        if (d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver) receiverClass(d)?.takeIf(TypeMapper::isOpenClass)?.let { return selfRead(it, field, host.pos(at)) }
        return if (AnonymousObjects.isShared(d)) Star(field, host.pos(at)) else field
    }

    /** The struct field of the captured [d] in the object being generated (for a `var`: the pointer itself), or null. */
    private fun capturedField(at: IrElement, d: IrDeclaration): GoExpr? {
        val c = frame ?: return null
        return Selector(Ident(names.receiver(c), host.pos(at)), names.captureField(c, d) ?: return null, host.pos(at))
    }

    /**
     * What the constructor of an anonymous object is given for the captured [d] where the object is made: a `var` as the pointer to the variable
     * (the field itself inside another anonymous object that captured it), `this` of the enclosing class as its receiver, a local function as its
     * func value, a parameter or `val` as its value.
     */
    private fun readValue(at: IrElement, d: IrDeclaration): GoExpr? {
        capturedField(at, d)?.let { return it }
        if (!names.isDeclared(d)) {
            // P-851: the object would get whatever else has the name
            host.unsupported(at, "anonymous object that shares `${(d as org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName).name}` with code that runs in several places; make the object in a function that declares `${d.name}`")
            return null
        }
        // `this` of an enclosing class is its receiver (the struct pointer of an open class, S3-29): the value it captures
        if (d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver) return receiverIdent(d, at) ?: run { host.unsupported(at, "this of a class that is not generated"); null }
        val read = if (d is IrValueDeclaration) host.valueRead(at, d) else host.localFunctionRead(at, d as IrSimpleFunction)
        return if (read != null && AnonymousObjects.isShared(d)) Unary("&", read, host.pos(at)) else read
    }

    /** True for a constructor call this codegen handles (so the caller knows `null` is a failure and not "not mine"). */
    fun handlesConstructor(c: IrConstructorCall): Boolean = isUserClass(c.symbol.owner.parentAsClass)
}

/**
 * The first statement of a constructor body split into the statements before the delegating call, the call, and the statements after it. The statements before are
 * the evaluation of the call's arguments: the temporaries that default arguments need (an `ARGUMENTS_REORDERING_FOR_CALL` block, P-81) and whatever the statement
 * lowering made of an argument that is no Go expression (P-317: `Exception(errors.joinToString("; "))` is a loop and a local in front of the call). Kotlin allows no
 * statement before the delegating call, so every top-level statement in front of it is part of its arguments, evaluated before the superclass's constructor runs, as on
 * the JVM. The call is null when the body has none at its top level.
 */
internal fun delegationHead(body: org.jetbrains.kotlin.ir.expressions.IrBlockBody): Triple<List<IrStatement>, IrDelegatingConstructorCall?, List<IrStatement>> {
    val statements = body.statements
    val direct = statements.indexOfFirst { it is IrDelegatingConstructorCall }
    if (direct >= 0) return Triple(statements.take(direct), statements[direct] as IrDelegatingConstructorCall, statements.drop(direct + 1))
    // the temporaries of the defaults come as the block or, after the statement lowering, as plain statements in front of the call
    val at = statements.indexOfFirst { it !is org.jetbrains.kotlin.ir.declarations.IrVariable || it.origin != org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
    val first = statements.getOrNull(at)
    val block = first as? org.jetbrains.kotlin.ir.expressions.IrBlock
    val call = block?.statements?.lastOrNull() as? IrDelegatingConstructorCall
    if (at == 0 && block != null && call != null && block.origin == org.jetbrains.kotlin.ir.expressions.IrStatementOrigin.ARGUMENTS_REORDERING_FOR_CALL) return Triple(block.statements.dropLast(1), call, statements.drop(1))
    return Triple(emptyList(), null, statements)
}

/**
 * P-321: the body of the enum constructor [body] (of the enum [c]) split like [delegationHead]: the statements that evaluate the arguments of its `this(...)`, the call (null
 * when it delegates to no constructor of [c]: the primary one, which calls `Enum`'s) and the statements after it.
 */
internal fun enumDelegation(c: IrClass, body: IrBlockBody): Triple<List<IrStatement>, IrFunctionAccessExpression?, List<IrStatement>> {
    val first = body.statements.firstOrNull()
    if (first is IrEnumConstructorCall && first.symbol.owner.parentAsClass === c) return Triple(emptyList(), first, body.statements.drop(1))
    val (head, call, rest) = delegationHead(body)
    if (call != null && call.symbol.owner.parentAsClass === c) return Triple(head, call, rest)
    return Triple(emptyList(), null, body.statements)
}

/**
 * P-323: how the entry [e] of the enum [c] calls a constructor of [c]: [host] is the function whose body evaluates the arguments (the argument function `<entry-A>` of an
 * entry without a body, [GoktOrigins.ENTRY_ARGS]; the constructor of the class of an entry body), null for the plain call of an entry without a body; [head] are the
 * statements in front of the call that its arguments need (empty when the arguments are expressions). Null when the entry has no such call.
 */
internal class EntryCall(val host: IrFunction?, val head: List<IrStatement>, val call: IrFunctionAccessExpression)

internal fun entryCall(c: IrClass, e: IrEnumEntry): EntryCall? {
    val init = e.initializerExpression?.expression ?: return null
    if (init is org.jetbrains.kotlin.ir.expressions.IrBlock && init.origin == GoktOrigins.ENTRY_ARGS) {
        val fn = init.statements.singleOrNull() as? IrSimpleFunction ?: return null
        val statements = (fn.body as? IrBlockBody)?.statements ?: return null
        val call = (statements.lastOrNull() as? org.jetbrains.kotlin.ir.expressions.IrReturn)?.value as? IrFunctionAccessExpression ?: return null
        return EntryCall(fn, statements.dropLast(1), call)
    }
    val call = init as? IrFunctionAccessExpression ?: return null
    val ctor = call.symbol.owner as? IrConstructor ?: return null
    if (ctor.parentAsClass === c) return EntryCall(null, emptyList(), call)
    // an entry with a body: its class's constructor calls the enum's, after the statements its arguments need (the expression lowering puts them in front of the call)
    val statements = (ctor.body as? IrBlockBody)?.statements ?: return null
    val at = statements.indexOfFirst { it is IrEnumConstructorCall && it.symbol.owner.parentAsClass === c }
    if (at < 0) return null
    return EntryCall(ctor, statements.take(at), statements[at] as IrEnumConstructorCall)
}

/**
 * P-323: true when the argument [e] of an enum entry is a value that runs no code and reads no state that code may change: a constant, an enum entry, operators, string
 * templates and collection literals of such values, a lambda or the reference to a function (P-355: making the function value runs nothing). Such arguments stay in the
 * tables, where they are substituted for each read of their parameter; any other argument of an entry is evaluated into a package variable, once ([enumArgumentHeads]).
 * [params] are values that are pure as well: the parameters of a secondary constructor in the arguments of its `this(...)` ([delegationInVariables]). [functions]
 * false counts a function value as not pure: the statement lowering lowers the body of a lambda only inside the argument function `<entry-A>` (P-323).
 */
internal fun entryArgumentPure(e: IrExpression, params: Set<org.jetbrains.kotlin.ir.symbols.IrValueSymbol> = emptySet(), functions: Boolean = true): Boolean = when (e) {
    is IrConst -> true
    is IrGetEnumValue -> true
    is IrGetValue -> e.symbol in params
    is org.jetbrains.kotlin.ir.expressions.IrFunctionExpression -> functions
    is org.jetbrains.kotlin.ir.expressions.IrFunctionReference -> functions && e.arguments.all { it == null }
    is org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference -> functions && e.boundValues.isEmpty()
    is org.jetbrains.kotlin.ir.expressions.IrStringConcatenation -> e.arguments.all { plainValue(it.type) && entryArgumentPure(it, params, functions) }
    is org.jetbrains.kotlin.ir.expressions.IrVararg -> e.elements.all { it is IrExpression && entryArgumentPure(it, params, functions) }
    is org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall -> (e.operator == org.jetbrains.kotlin.ir.expressions.IrTypeOperator.IMPLICIT_CAST ||
        e.operator == org.jetbrains.kotlin.ir.expressions.IrTypeOperator.IMPLICIT_INTEGER_COERCION) && entryArgumentPure(e.argument, params, functions)
    is IrCall -> if (stableEntryRead(e, params) || gokotlin.backend.lower.isConstRead(e)) true else {
        val callee = e.symbol.owner
        val args = e.arguments.all { it == null || entryArgumentPure(it, params, functions) }
        // a division may throw: it keeps its place among the effects
        args && callee.name.asString() !in setOf("div", "rem", "mod", "floorDiv") && when (val kind = gokotlin.backend.Builtins.classify(callee, e.arguments.size)) {
            is gokotlin.backend.CalleeKind.Operator, is gokotlin.backend.CalleeKind.Primitive, is gokotlin.backend.CalleeKind.ArrayFactory -> true
            is gokotlin.backend.CalleeKind.StringPlus -> e.arguments.all { it == null || plainValue(it.type) }
            is gokotlin.backend.CalleeKind.GoIntrinsic -> kind.spec.isCallFree && e.arguments.none { a -> a?.type?.let { TypeMapper.isHashed(it) } == true } && !TypeMapper.isHashed(e.type)
            else -> false
        }
    }
    else -> false
}

/**
 * P-470: true when the argument [i] of the constructor call [call] of an enum stays in the tables: [entryArgumentPure] (with [params], [functions]), and, when it names
 * a `const val`, only when Go sees in each table the constant expression as written: it reads no parameter, and the constructor stores the parameter as it is. Otherwise
 * (`val half = 100 / p`, `val byte = p.toByte()`) Go would evaluate the constructor's expression on constants and could reject what Kotlin computes when the program runs.
 */
internal fun entryArgumentInTable(call: IrFunctionAccessExpression, i: Int, params: Set<org.jetbrains.kotlin.ir.symbols.IrValueSymbol> = emptySet(), functions: Boolean = true): Boolean {
    val a = call.arguments.getOrNull(i) ?: return true
    if (!entryArgumentPure(a, params, functions)) return false
    var constant = false
    var parameter = false
    a.acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            if (element is IrExpression && gokotlin.backend.lower.isConstRead(element)) constant = true
            if (element is IrGetValue && element.symbol in params) parameter = true
            element.acceptChildren(this, null)
        }
    })
    return !constant || (!parameter && storedAsIs(call.symbol.owner, i, HashSet()))
}

/** P-470: true when each read of the parameter [i] of the enum constructor [ctor] is the whole value stored into a field of its type, or an argument of a `this(...)` of which the same holds. */
private fun storedAsIs(ctor: IrFunction, i: Int, seen: MutableSet<IrFunction>): Boolean {
    if (!seen.add(ctor)) return false
    val parameter = ctor.parameters.getOrNull(i) ?: return false
    val body = ctor.body ?: return false
    var reads = 0
    var asIs = 0
    fun isIt(e: IrExpression?) = (e as? IrGetValue)?.symbol == parameter.symbol
    body.acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            if (element is IrGetValue && element.symbol == parameter.symbol) reads++
            if (element is IrSetField && isIt(element.value) && element.symbol.owner.type == parameter.type) asIs++
            if (element is IrDelegatingConstructorCall || element is IrEnumConstructorCall) {
                element.arguments.forEachIndexed { k, a -> if (isIt(a) && storedAsIs(element.symbol.owner, k, seen.toHashSet())) asIs++ }
            }
            element.acceptChildren(this, null)
        }
    })
    return reads == asIs
}

/**
 * P-355: `A.label`, `A.name`, `A.ordinal` of an enum entry `A`: a `val` that an entry cannot override and whose value does not change once Go has initialised its table
 * (which Go does before it evaluates a table or a variable that reads it). Read in a table, as before; as a package variable of an entry it would make the tables
 * that hold the variable depend on themselves (`B(3, A.a)` feeding `b`: `var eA = [...]int{1, eBA}` would wait for `eBA`, which reads `eA`).
 */
private fun stableEntryRead(e: IrCall, params: Set<org.jetbrains.kotlin.ir.symbols.IrValueSymbol> = emptySet()): Boolean {
    if (e.arguments.size != 1) return false
    // P-359: `this` of the enum among [params] is an entry too (an initialiser before the substitution, [enumInitialiserVariables])
    val receiver = e.arguments[0]
    if (receiver !is IrGetEnumValue && !(receiver is IrGetValue && receiver.symbol in params && (receiver.symbol.owner as? IrValueParameter)?.kind == IrParameterKind.DispatchReceiver)) return false
    var getter = e.symbol.owner
    while (getter.isFakeOverride) getter = getter.overriddenSymbols.firstOrNull()?.owner ?: return false
    val property = getter.correspondingPropertySymbol?.owner ?: return false
    if (property.isVar || property.getter !== getter) return false
    val owner = property.parent as? IrClass ?: return false
    if (owner.kotlinFqName.asString() == "kotlin.Enum") return property.name.asString() == "name" || property.name.asString() == "ordinal"
    return owner.kind == ClassKind.ENUM_CLASS && getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && getter.modality == Modality.FINAL &&
        property.backingField != null && !property.isDelegated
}

/** A non-null primitive or `String`: converting it to a string runs no code of the program. */
private fun plainValue(t: IrType): Boolean = !t.isMarkedNullable() && t.classFqName?.asString().let { it == "kotlin.String" || it in Operators.OWNERS }

/**
 * The constructors that the entry [e] runs whose `this(...)` holds its arguments in package variables of the entry ([delegationInVariables]), each with that call, the
 * entry's own constructor call first.
 */
private fun delegationHeads(c: IrClass, start: IrConstructor): List<EntryArguments> {
    var ctor = start
    val out = ArrayList<EntryArguments>()
    val seen = HashSet<IrConstructor>()
    while (seen.add(ctor)) {
        val body = ctor.body as? IrBlockBody ?: break
        val (head, next, _) = enumDelegation(c, body)
        if (next == null) break
        val vars = variableParameters(ctor, head, next)
        if (vars.isNotEmpty()) out += EntryArguments(ctor, next, vars)
        ctor = next.symbol.owner as? IrConstructor ?: break
    }
    return out
}

/**
 * The parameters of the constructor that [call] calls (in the body of [fn], after the statements [head]) whose arguments are package variables of each entry that makes the
 * call: all of them when the arguments need statements (P-321, P-317: `this(parts.joinToString("+"))` is a loop and a local in front of the call; P-323), otherwise
 * those whose argument is not [entryArgumentPure], [fn]'s parameters counting as values (P-355: `A(tick())`, `this(tick(s))` would run once per read of the parameter
 * it gives a value). A pure argument stays in the tables.
 */
internal fun variableParameters(fn: IrFunction, head: List<IrStatement>, call: IrFunctionAccessExpression): List<org.jetbrains.kotlin.ir.declarations.IrValueParameter> {
    val target = call.symbol.owner
    if (head.isNotEmpty()) return target.parameters
    val params = fn.parameters.mapTo(HashSet()) { it.symbol }
    return target.parameters.filterIndexed { i, _ -> !entryArgumentInTable(call, i, params) }
}

/** True when the `this(...)` [call] of the enum constructor [ctor] (after the statements [head]) has arguments in package variables ([variableParameters]). */
internal fun delegationInVariables(ctor: IrConstructor, head: List<IrStatement>, call: IrFunctionAccessExpression): Boolean = variableParameters(ctor, head, call).isNotEmpty()

/**
 * P-323, P-355: true when the entry's own constructor call ([entryCall]) holds its arguments in package variables of the entry: when they need statements or one of them
 * is not [entryArgumentPure]. Such an argument is evaluated once, entries in declaration order and arguments left to right: in a table it would run once per read of its
 * parameter (`val a = x; val b = x`) and table by table, and Go initialises a table only after the variables it reads.
 */
internal fun entryArgumentsInVariables(c: IrClass, e: IrEnumEntry): Boolean {
    val own = entryCall(c, e) ?: return false
    return own.host != null && variableParameters(own.host, own.head, own.call).isNotEmpty()
}

/**
 * P-359: the stores of the constructors that the entry [e] of [c] runs, by field: the first one of the primary constructor first, then of the secondary ones on the way
 * to the entry's call (as ClassCodegen's runs read them), each with the constructor whose parameters it reads.
 */
private fun entryStores(c: IrClass, e: IrEnumEntry): Map<IrField, Pair<IrConstructor, IrExpression>> {
    val own = entryCall(c, e) ?: return emptyMap()
    val chain = ArrayList<Pair<IrConstructor, List<IrStatement>>>()
    var ctor = own.call.symbol.owner as? IrConstructor ?: return emptyMap()
    val seen = HashSet<IrConstructor>()
    while (seen.add(ctor)) {
        val body = ctor.body as? IrBlockBody ?: break
        val (_, next, rest) = enumDelegation(c, body)
        chain += ctor to (if (next == null) body.statements else rest)
        ctor = next?.symbol?.owner as? IrConstructor ?: break
    }
    val out = LinkedHashMap<IrField, Pair<IrConstructor, IrExpression>>()
    for ((k, statements) in chain.asReversed()) for (s in statements) if (s is IrSetField && s.symbol.owner !in out) out[s.symbol.owner] = k to s.value
    return out
}

/**
 * P-359 (Q848): the entries and properties of the enum [c] whose table elements are package variables of the entry: the initialisers of the enum body that are not
 * [entryArgumentPure] (they run code, read a `var` or divide: `val at = calls`, `val id = next()`), in an enum whose construction has more than one source of effects to
 * order (an entry argument in a package variable, [enumArgumentHeads], or a second such initialiser). Kotlin runs an entry's initialisers right after its arguments and
 * before the next entry's; a table runs for all entries at once (after all arguments, and table by table). With a single such initialiser and no argument variable the
 * table's order (entry by entry) is Kotlin's, and it stays a table. Listed entry by entry, the properties in declaration order (the order of the variables).
 */
internal fun enumInitialiserVariables(c: IrClass): List<Pair<IrEnumEntry, IrProperty>> {
    val entries = c.declarations.filterIsInstance<IrEnumEntry>()
    val tables = c.declarations.filterIsInstance<IrProperty>().filter { !it.isFakeOverride && !it.isDelegated && it.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && it.backingField != null }
    if (tables.isEmpty() || entries.isEmpty()) return emptyList()
    val self = c.thisReceiver?.symbol
    val impure = entries.map { e ->
        val stores = entryStores(c, e)
        tables.filter { p ->
            val (ctor, value) = stores[p.backingField] ?: return@filter false
            !entryArgumentPure(value, ctor.parameters.mapTo(HashSet()) { it.symbol } + listOfNotNull(self))
        }
    }
    val ordered = impure.flatten().toSet().size >= 2 || entries.any { enumArgumentHeads(c, it).isNotEmpty() }
    if (!ordered) return emptyList()
    return entries.flatMapIndexed { i, e -> impure[i].map { e to it } }
}

/** A call of an enum entry ([call], made in the body of [fn]) whose arguments for [vars] are package variables of the entry ([variableParameters]). */
internal class EntryArguments(val fn: IrFunction, val call: IrFunctionAccessExpression, val vars: List<org.jetbrains.kotlin.ir.declarations.IrValueParameter>)

/**
 * The calls of the entry [e] whose arguments are package variables of the entry: the entry's own call when [entryArgumentsInVariables] (P-323, P-355), then the
 * `this(...)` of each constructor it runs whose arguments need statements or run code (P-321, P-355).
 */
internal fun enumArgumentHeads(c: IrClass, e: IrEnumEntry): List<EntryArguments> {
    val own = entryCall(c, e) ?: return emptyList()
    val out = ArrayList<EntryArguments>()
    if (entryArgumentsInVariables(c, e)) out += EntryArguments(own.host!!, own.call, variableParameters(own.host, own.head, own.call))
    (own.call.symbol.owner as? IrConstructor)?.let { out += delegationHeads(c, it) }
    return out
}

/** Library supertypes a class of the user's code may name: no Go interface, the methods they ask for are the overrides of [StdlibMembers]. */
private val IDENTITY_INTERFACES = setOf("kotlin.AutoCloseable", "kotlin.Closeable")

private val LIBRARY_SUPERTYPES = setOf("kotlin.Any", "kotlin.Comparable", "kotlin.collections.Iterator", "kotlin.collections.Iterable", "kotlin.AutoCloseable", "kotlin.Closeable", "kotlin.Comparator")

/**
 * True when the initialisers of [c] are constants only: after `ClassLowering` they are the stores at the start of its constructors, and
 * nothing else runs (a constant object needs no `sync.Once`, S3-03). An object of a library header (P-198c) has no initialisers to look at: the library's compile
 * decided, and its header records the lazy value (`instance`) only for an object that is not constant.
 */
fun objectHasConstInit(c: IrClass): Boolean = if (gokotlin.backend.HeaderDeclarations.inHeader(c)) gokotlin.backend.HeaderDeclarations.recordedName(c, "instance") == null else c.declarations.filterIsInstance<IrConstructor>().all { ctor ->
    (ctor.body as? IrBlockBody)?.statements?.all { s -> s is IrSetField && s.value is IrConst } ?: true
}
