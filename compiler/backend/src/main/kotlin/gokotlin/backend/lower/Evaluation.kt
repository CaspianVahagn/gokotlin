package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/*
 * What evaluating an expression reads and does, shared by the passes that move or repeat one: [ExpressionToStatementLowering] (spills), [IntrinsicLowering] (operands
 * that a template writes more than once) and [SingleUseTemporaries].
 */

/**
 * P-450 (MQ-019): [e] is `p.topic`, the read of a `val` property that is a field of a class of the program ([isFieldRead]: no getter, not delegated, not of an open class or an
 * interface, whose read is a method), of an object that cannot be another one after any statement: a parameter, a local `val`, a top-level `val`, or such a field of one
 * (`p.head.id`). Nothing assigns the field once the object is constructed, so it is read where it is used: `NewMessage(p.Topic, _t1)`. A field of a Go struct is not one: Go writes it.
 * Of a class of the stdlib only what can never change: the size of an array, a property of a `String`, a `Char` or a number (`StringBuilder.length` and `Channel.isEmpty` are `val`s too).
 * The receiver is not null, by its type or by a check that has run; `p!!.topic` is no such read (it fails before what follows it).
 */
internal fun isStableField(e: IrExpression): Boolean {
    val c = e as? IrCall ?: return false
    val getter = c.symbol.owner
    val property = getter.correspondingPropertySymbol?.owner ?: return false
    if (property.isVar || c.superQualifierSymbol != null || c.arguments.size != 1 || !isFieldRead(getter) || GoStub.ofFunction(if (getter.isFakeOverride) getter.resolveFakeOverride() ?: return false else getter) != null) return false
    if (companionMayInit(property)) return false // Go reads it through a getter that runs the companion's initialisers once (`ConfigMade()`), not as a field
    fun stable(r: IrExpression): Boolean = when {
        r is IrTypeOperatorCall -> r.operator == IrTypeOperator.IMPLICIT_CAST && r.type.classOrNull == r.argument.type.classOrNull && stable(r.argument)
        r is IrGetValue -> r.symbol.owner.let { o -> (o !is IrVariable || !o.isVar) && !o.isAddressed }
        else -> stableTopLevelVal(r, null) != null || isStableField(r)
    }
    val receiver = c.arguments[0] ?: return false
    if (inLibraryPackage(property) && !TypeMapper.isPrimitive(receiver.type) &&
        !(property.name.asString() == "size" && receiver.type.classOrNull?.owner?.kotlinFqName?.asString()?.let { Builtins.isArrayClass(it) } == true)) return false
    return stable(receiver)
}

/** P-543: [a] and [b] are one object: the same variable, or the same `val` field of one ([isStableField], `g.board.shots++`). */
internal fun samePath(a: IrExpression?, b: IrExpression?): Boolean = when {
    a is IrGetValue -> b is IrGetValue && a.symbol == b.symbol
    a is IrCall && b is IrCall -> a.symbol == b.symbol && isStableField(a) && samePath(a.arguments.singleOrNull(), b.arguments.singleOrNull())
    else -> false
}

/** A declaration of the stdlib (`kotlin.*`, `gokotlin.*`): its members and functions may have a Go form that is no call. */
internal fun inLibraryPackage(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): Boolean {
    var p: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent? = d.parent
    while (p is org.jetbrains.kotlin.ir.declarations.IrDeclaration) p = p.parent
    val pkg = (p as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() ?: return true
    return isLibraryPackage(pkg)
}

internal fun isLibraryPackage(pkg: String): Boolean = pkg == "kotlin" || pkg.startsWith("kotlin.") || pkg == "gokotlin" || pkg.startsWith("gokotlin.")

/**
 * P-275: a `String`, a primitive or a collection or array of such values (nullable or not): Go prints and compares it without running code of the
 * program (`strconv.Itoa(n)`, `rt.ToString(xs)` of a `[]string`, `rt.Equals`). A class, an interface, a type parameter or `Any` may run its `toString` / `equals`.
 */
internal fun isPlainValue(t: IrType): Boolean {
    val type = t as? org.jetbrains.kotlin.ir.types.IrSimpleType ?: return false
    val fq = type.classOrNull?.owner?.kotlinFqName?.asString() ?: return false
    if (fq == "kotlin.String" || fq in gokotlin.backend.codegen.Operators.OWNERS || fq in gokotlin.backend.codegen.Operators.UNSIGNED) return true
    if (Builtins.isArrayClass(fq) && type.arguments.isEmpty()) return true // IntArray, ...
    if (fq !in PLAIN_CONTAINERS) return false
    return type.arguments.all { a -> (a as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type?.let { isPlainValue(it) } == true }
}

/** The collections whose text and equality Go computes from their elements alone ([isPlainValue]). */
private val PLAIN_CONTAINERS = setOf(
    "kotlin.Array", "kotlin.collections.List", "kotlin.collections.MutableList", "kotlin.collections.Set", "kotlin.collections.MutableSet",
    "kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.Collection", "kotlin.collections.ArrayList",
)

/** P-275: `a == b` (`EQEQ`) whose Go form may call the program's `equals`: neither operand is `null` and not both are a `String`, a primitive or an enum. */
internal fun isUserEquals(c: IrCall): Boolean {
    val f = c.symbol.owner
    if (f.name.asString() != "EQEQ" || (f.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() != "kotlin.internal.ir") return false
    val args = c.arguments.filterNotNull()
    if (args.any { it is IrConst && it.value == null }) return false
    return !args.all { isPlainValue(it.type) || it.type.classOrNull?.owner?.kind == org.jetbrains.kotlin.descriptors.ClassKind.ENUM_CLASS }
}

/**
 * P-645 (GG-004): [e] is `Vec3(0.0, 1.0)`, a constructor call that nobody can see run: of a class of the program whose constructors only store their parameters and
 * constants (no `init` block, no superclass), with arguments that are constants or such calls, and whose companion (if it has one other than [of]) initialises
 * nothing that can be seen. A companion [of] with such initialisers is eager, `var VecUp = NewVec(0.0, 1.0)`: no check at every read. [seen] ends a cycle of companions.
 */
internal fun isInertConstruction(e: IrExpression, of: IrClass, seen: MutableSet<IrClass> = HashSet()): Boolean {
    if (e !is IrConstructorCall) return false
    val c = e.symbol.owner.parent as? IrClass ?: return false
    if (c.kind != org.jetbrains.kotlin.descriptors.ClassKind.CLASS || c.isInner || inLibraryPackage(c) || gokotlin.backend.HeaderDeclarations.inHeader(c) || GoStub.isStubClass(c)) return false
    if (c.superTypes.any { it.classOrNull?.owner?.let { s -> s.kind == org.jetbrains.kotlin.descriptors.ClassKind.CLASS && s.kotlinFqName.asString() != "kotlin.Any" } == true }) return false
    if (!e.arguments.all { a -> a != null && (isInertValue(a) || isInertConstruction(a, of, seen)) }) return false
    if (!storesOnly(e.symbol.owner, c)) return false
    val companion = c.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass?
    return companion == null || companion == of || !seen.add(companion) || isInertCompanion(companion, seen)
}

private fun isInertValue(e: IrExpression): Boolean = e is IrConst ||
    // `-1.0` of a constant, which fir2ir leaves as a call
    e is IrCall && e.symbol.owner.name.asString() == "unaryMinus" && inLibraryPackage(e.symbol.owner) && e.arguments.singleOrNull() is IrConst

/** P-680: a read of the object [c] runs nothing: `Unit`, an object of the library, one whose constructor stores constants, a companion that is made of constants. */
internal fun isInertObject(c: IrClass): Boolean = inLibraryPackage(c) ||
    // P-654: the header of a library names the `rt.ClassInit` of a companion that runs code (role `clinit`)
    if (c.isCompanion) { if (gokotlin.backend.HeaderDeclarations.inHeader(c)) gokotlin.backend.HeaderDeclarations.recordedName(c, "clinit") == null else isInertCompanion(c, hashSetOf(c)) && startedSuperclass(c.parent as? IrClass) == null } else gokotlin.backend.codegen.objectHasConstInit(c) || storesConstants(c)

/** P-671: [objectHasConstInit] through the superclasses of the program: `object Dot : Shape()` of a `Shape` that does nothing when constructed. */
private fun storesConstants(c: IrClass): Boolean {
    if (gokotlin.backend.HeaderDeclarations.inHeader(c) || inLibraryPackage(c) || GoStub.isStubClass(c)) return false
    val companion = c.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass?
    if (companion != null && !isInertCompanion(companion, hashSetOf(companion))) return false
    return c.declarations.filterIsInstance<org.jetbrains.kotlin.ir.declarations.IrConstructor>().all { ctor ->
        (ctor.body as? org.jetbrains.kotlin.ir.expressions.IrBlockBody)?.statements?.all { s ->
            when (s) {
                is org.jetbrains.kotlin.ir.expressions.IrSetField -> s.value is IrConst || s.value is org.jetbrains.kotlin.ir.expressions.IrGetValue
                is org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall ->
                    s.arguments.all { it is IrConst } && (s.symbol.owner.parent as? IrClass)?.let { it.kotlinFqName.asString() == "kotlin.Any" || storesConstants(it) } == true
                // before ClassLowering the initialisers are still in the declarations: an `init` block, `val n = load()`, `by lazy { }`
                is org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall -> c.declarations.none { d ->
                    d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer ||
                        d is IrProperty && !d.isFakeOverride && !d.isConst && (d.isDelegated || d.backingField?.initializer?.expression.let { it != null && it !is IrConst })
                }
                else -> false
            }
        } ?: false
    }
}

private fun isInertCompanion(comp: IrClass, seen: MutableSet<IrClass>): Boolean = comp.declarations.all { d ->
    when {
        d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer || d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK -> false
        d is IrProperty && !d.isFakeOverride && !d.isConst -> d.backingField?.initializer?.expression.let { it == null || it is IrConst || isInertConstruction(it, comp, seen) }
        else -> true
    }
}

/** The body of [ctor] of [c] stores parameters and constants in the object and does nothing else, before [gokotlin.backend.lower.ClassLowering] and after it. */
private fun storesOnly(ctor: IrConstructor, c: IrClass): Boolean {
    fun stored(v: IrExpression?): Boolean = v != null && (v is IrConst || v is IrGetValue && v.symbol.owner.let { it is IrValueParameter && it.parent == ctor })
    val body = ctor.body as? IrBlockBody ?: return false
    if (!body.statements.all { s ->
            s is IrInstanceInitializerCall || s is IrDelegatingConstructorCall && s.symbol.owner.parent.let { it is IrClass && it.kotlinFqName.asString() == "kotlin.Any" } ||
                s is IrSetField && stored(s.value)
        }) return false
    return c.declarations.all { d ->
        when (d) {
            is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer -> false
            is IrProperty -> d.isFakeOverride || !d.isDelegated && d.backingField?.initializer?.expression.let { it == null || stored(it) }
            else -> true
        }
    }
}

/**
 * P-473: the read of [p] is a call of the getter of a lazy companion (`ConfigMade()`): an initialiser of the companion runs code of the program or prints, or it has an `init` block
 * ([companionRunsAtFirstUse]; the companion of a library header counts as one). Narrower than [companionMayInit], for which `mutableListOf()` is enough.
 */
internal fun isLazyCompanionRead(p: IrProperty): Boolean {
    val comp = (p.parent as? IrClass)?.takeIf { it.isCompanion } ?: return false
    if (!companionMayInit(p)) return false
    return gokotlin.backend.HeaderDeclarations.inHeader(comp) || companionRunsAtFirstUse(comp)
}

/**
 * Kotlin runs the initialisers of a companion at the first use of its class, Go those of package variables before `main`. True when the program can tell: an initialiser of [comp] calls
 * code of the program, prints, or may throw (P-875, [InitialiserFailures]), a `by lazy` reads itself (P-871, [readsItself]), there is an `init` block, or the use of [comp]
 * starts a superclass (P-880, [startedSuperclass]). The companion is then lazy (`GoNames`, `rt.ClassInit`); any other is made of
 * package variables, which are read without a check.
 */
internal fun companionRunsAtFirstUse(comp: IrClass): Boolean = comp.startsAtFirstUse ?: runsAtFirstUse(comp)

/** P-875: the answer of [companionRunsAtFirstUse], found by [CompanionStarts] once for all later passes and the names, which see other forms of the initialisers (a counting loop). */
internal var IrClass.startsAtFirstUse: Boolean? by irAttribute(copyByDefault = true)

/**
 * P-880: the companion of the nearest superclass of [c] that starts at the first use of its class: the JVM initialises the superclass before [c], so what starts [c] starts this one first. Those
 * further up are started by it in turn ([gokotlin.backend.codegen.ClassCodegen]). Null when no superclass has one: nothing can be seen then.
 */
internal fun startedSuperclass(c: IrClass?): IrClass? {
    val base = c?.superTypes?.firstNotNullOfOrNull { t -> t.classOrNull?.owner?.takeIf { it.kind == org.jetbrains.kotlin.descriptors.ClassKind.CLASS } } ?: return null
    return startedCompanion(base)
}

/** P-884: the companion that the first instance of [c] starts: its own when that one starts at the first use, else that of a superclass ([startedSuperclass]). */
internal fun startedCompanion(c: IrClass): IrClass? {
    if (inLibraryPackage(c) || GoStub.isStubClass(c)) return null
    val comp = c.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass?
    val starts = comp != null && if (gokotlin.backend.HeaderDeclarations.inHeader(comp)) gokotlin.backend.HeaderDeclarations.recordedName(comp, "clinit") != null else companionRunsAtFirstUse(comp)
    return if (starts) comp else startedSuperclass(c)
}

/** P-884: code of the class [inside] runs only after the start of [comp]: it is of that class, of its companion or of a subclass. An object of a class does not start the interfaces of the class. */
internal fun isStarted(comp: IrClass, inside: IrClass?): Boolean {
    if ((comp.parent as? IrClass)?.kind == ClassKind.INTERFACE) return inside === comp
    val c = (if (inside?.isCompanion == true) inside.parent as? IrClass else inside) ?: return false
    return c === comp.parent || c.getAllSuperclasses().any { it === comp.parent }
}

/** P-880: a use of [comp] that Kotlin compiles to one: a property that is no constant, a function, or the companion as a value of its interface. */
private fun isUsable(comp: IrClass): Boolean = comp.superTypes.any { !it.isAny() } || comp.declarations.any { d -> d is IrProperty && !d.isFakeOverride && !d.isConst || d is IrSimpleFunction && !d.isFakeOverride }

/** P-880: [runsAtFirstUse] is asking about this companion: an initialiser of a superclass may use a subclass, whose start is the superclass's again. */
private var IrClass.asksForStart: Boolean? by irAttribute(copyByDefault = false)

internal fun runsAtFirstUse(comp: IrClass): Boolean {
    if (comp.asksForStart == true) return true // not known to be harmless
    comp.asksForStart = true
    try {
        return initialisersRun(comp) || isUsable(comp) && startedSuperclass(comp.parent as? IrClass) != null
    } finally {
        comp.asksForStart = null
    }
}

private fun initialisersRun(comp: IrClass): Boolean {
    var runs = false
    var delegated = false
    val calls = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!runs) element.acceptChildren(this, null) }
        override fun visitCall(expression: IrCall) {
            if (delegated && visitLazyDelegate(expression, this)) return
            val f = expression.symbol.owner
            if (isProgramCode(f) || f.kotlinFqName.asString().let { it == "kotlin.io.println" || it == "kotlin.io.print" }) runs = true else super.visitCall(expression)
        }
        override fun visitConstructorCall(expression: IrConstructorCall) {
            // P-645 (GG-004): `val UP = Vec(0.0, 1.0)` is an eager package variable
            if (isInertConstruction(expression, comp)) return
            if (isProgramCode(expression.symbol.owner)) runs = true else super.visitConstructorCall(expression)
        }
    }
    val failures = InitialiserFailures(comp)
    return comp.declarations.any { d ->
        if (d is IrProperty && !d.isFakeOverride && !d.isConst) d.backingField?.initializer?.let {
            delegated = d.isDelegated
            it.acceptChildren(calls, null)
            runs = runs || failures.mayFail(it) || delegated && readsItself(d)
        }
        // an `init { }` block is code that runs with the class (P-21, Q192)
        runs || (d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK) || d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
    }
}

/** [f] is a function or constructor of the program or of a Kotlin library that it uses: not of the stdlib, of `kotlinx` or of a Go package. */
private fun isProgramCode(f: IrFunction): Boolean = !inLibraryPackage(f) && (f.fileOrNull ?: return false).let { file ->
    file.packageFqName.asString().let { !it.startsWith("kotlinx.") && !it.startsWith("go.") }
}

/**
 * P-871: the `lazy { .. }` of [p] names a function of the program that reads [p], `val table by lazy { mapOf("x" to ::parse) }` with a `parse` that looks into `table`. As the initialiser
 * of a package variable that is an "initialization cycle" for Go, also when the function never runs there; in the function that initialises a lazy companion it is none.
 */
private fun readsItself(p: IrProperty): Boolean {
    val getter = p.getter ?: return false
    val seen = HashSet<IrElement>() // lookups only
    var found = false
    val walk = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) { named(expression.symbol.owner); super.visitFunctionAccess(expression) }
        override fun visitFunctionReference(expression: IrFunctionReference) { named(expression.symbol.owner); super.visitFunctionReference(expression) }
        private fun named(f: IrFunction) {
            if (f === getter) found = true
            if (found || !isProgramCode(f) || !seen.add(f)) return
            f.body?.accept(this, null)
            // a package variable that is read: Go sees what its initialiser names
            (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.let { if (seen.add(it)) it.backingField?.initializer?.accept(this, null) }
        }
    }
    p.backingField?.initializer?.accept(walk, null)
    return found
}

/**
 * P-871: true for the `lazy { .. }` [c] of a delegated property `val x by lazy { .. }`, after [v] has visited its arguments without the function that computes the value: that one runs with the
 * first read of the property and not when the Lazy is made.
 */
internal fun visitLazyDelegate(c: IrFunctionAccessExpression, v: IrVisitorVoid): Boolean {
    if (!TypeMapper.isLazy(c.type) || c.arguments.none { it is IrFunctionExpression } || !inLibraryPackage(c.symbol.owner)) return false
    for (a in c.arguments) if (a != null && a !is IrFunctionExpression) a.accept(v, null)
    return true
}

/** P-671, P-675: a read of a companion in front of which its first use has already run: no trigger stands at it. */
internal var org.jetbrains.kotlin.ir.expressions.IrGetObjectValue.startedBefore: Boolean? by irAttribute(copyByDefault = true)

/**
 * P-275: the read of [p], a property of a companion object, may run the companion's initialisers: IrToGo makes a companion lazy (`HolderSize()`
 * runs its `init` on the first use, P-09) when an initialiser calls code of the program or it has an `init` block. Here: any initialiser that is no
 * constant, or an `init` block (a temporary too many, never one too few). A `const val` is a Go constant.
 */
internal fun companionMayInit(p: IrProperty): Boolean {
    val comp = (p.parent as? IrClass)?.takeIf { it.isCompanion } ?: return false
    if (p.isConst) return false
    // P-198c: a companion of a library header has no initialisers left to look at: any non-const property may run its initialiser (conservative)
    if (gokotlin.backend.HeaderDeclarations.inHeader(comp)) return true
    return startedSuperclass(comp.parent as? IrClass) != null || comp.declarations.any { d ->
        (d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK) || d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer ||
            (d is IrProperty && !d.isConst && d.backingField?.initializer?.expression.let { it != null && it !is IrConst && !isInertConstruction(it, comp) })
    }
}
/**
 * P-473: a `val` (or a compiler temporary) that the elvis lowering made a variable: `x := a; if x == nil { x = rhs }`. It is assigned once more after its declaration, and before
 * any other statement reads it, so for its readers it is the `val` it was ([neverChanges]).
 */
internal var IrVariable.settledBeforeReads: Boolean? by irAttribute(copyByDefault = true)

/** P-505: a compiler temporary that is a component of `n, _t1 := f()`, the shape that [GoMultiResultLowering] reads after the lowerings: its initializer does not move to its one read. */
internal var IrVariable.isMultiResult: Boolean? by irAttribute(copyByDefault = true)

/** Every read of this variable gives the same value: a `val`, or one that is [settledBeforeReads]. Its initializer need not be that value. */
internal val IrVariable.neverChanges: Boolean get() = !isLateinit && (!isVar || settledBeforeReads == true)

/**
 * P-476 (Q1172): `ptr(x)` of this local or parameter, or a method of a named non-struct Go type with a pointer receiver on it (`level.unmarshalText(b)`), is somewhere in the program:
 * whoever holds the pointer may write it, so any call may change it, a `val` and a parameter too. Set by [AddressedValues].
 */
internal var org.jetbrains.kotlin.ir.declarations.IrValueDeclaration.addressTaken: Boolean? by irAttribute(copyByDefault = true)

internal val org.jetbrains.kotlin.ir.declarations.IrValueDeclaration.isAddressed: Boolean get() = addressTaken == true

/**
 * P-586: a member of an object expression (or an initialiser of it) assigns this local of the function around it. The object is lifted to the file ([LocalObjectLowering]), so the function
 * does not show the assignment any more, and whoever holds the object may call the member: any call may change the variable, as with [addressTaken]. Set by [AddressedValues].
 */
internal var org.jetbrains.kotlin.ir.declarations.IrValueDeclaration.assignedInObject: Boolean? by irAttribute(copyByDefault = true)

/** P-586: the same for a list that a member of an object makes another Go slice by a template (`xs = append(xs, x)`; [Effects.isChangedInside]). */
internal var org.jetbrains.kotlin.ir.declarations.IrValueDeclaration.changedInObject: Boolean? by irAttribute(copyByDefault = true)

/** P-586: a member of an object expression reads or writes this local of the function around it. For the member it is a variable of somebody else, which any call and any statement there may change. */
internal var org.jetbrains.kotlin.ir.declarations.IrValueDeclaration.capturedByObject: Boolean? by irAttribute(copyByDefault = true)

/** The operand of [c] whose address Go takes: of `ptr(x)`, or the receiver of a pointer-receiver method of a named non-struct Go type. Null for any other call. */
internal fun addressOperand(c: IrCall): IrExpression? = when {
    Effects.isPtr(c) -> c.arguments.firstOrNull()
    GoStub.ofFunction(c.symbol.owner)?.recv == "pointer" -> c.arguments.firstOrNull()?.takeIf { a -> a.type.classOrNull?.owner?.let { GoStub.isValue(it) } == true }
    else -> null
}

/**
 * P-476 (Q1172): marks the locals and parameters whose address the program takes ([addressTaken]), before [ReturnableBlocks] decides which argument of an inlined call its body may read in place.
 * `ptr` of an inline function's parameter is `ptr` of the caller's variable (P-309), so the variables that the parameter was bound from are marked with it.
 *
 * P-586: and the locals that an object expression captures ([assignedInObject], [changedInObject], [capturedByObject]), while the object still stands in the function that declares them.
 */
class AddressedValues : gokotlin.backend.GoktLowering {
    override fun lower(module: org.jetbrains.kotlin.ir.declarations.IrModuleFragment, ctx: gokotlin.backend.GoktContext) {
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                mark(addressOperand(expression))
                (expression.arguments.firstOrNull() as? IrGetValue)?.symbol?.owner?.let { if (outside(it) && Builtins.intrinsic(expression.symbol.owner)?.into == "\$0") it.changedInObject = true }
                super.visitCall(expression)
            }

            /** The class around the node being visited, and the one around the declaration of each value. Lookups only. */
            var inside: IrClass? = null
            val declaredIn = HashMap<IrValueSymbol, IrClass?>()
            fun outside(d: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration) = d.symbol in declaredIn && declaredIn[d.symbol] !== inside
            override fun visitClass(declaration: IrClass) {
                val outer = inside
                inside = declaration
                super.visitClass(declaration)
                inside = outer
            }
            override fun visitValueParameter(declaration: IrValueParameter) { declaredIn[declaration.symbol] = inside; super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: IrVariable) { declaredIn[declaration.symbol] = inside; super.visitVariable(declaration) }
            override fun visitGetValue(expression: IrGetValue) { expression.symbol.owner.let { if (outside(it)) it.capturedByObject = true } }
            override fun visitSetValue(expression: IrSetValue) {
                expression.symbol.owner.let { if (outside(it)) { it.capturedByObject = true; it.assignedInObject = true } }
                super.visitSetValue(expression)
            }
        }
        for (file in module.files) file.acceptChildren(visitor, null)
    }

    /** Ends: each step goes on only from a value that was not marked yet. */
    private fun mark(operand: IrExpression?) {
        var e = operand
        while (e != null) {
            e = when (e) {
                // P-816: the method changes what the box holds, not the variable `n`; a box that the inliner makes of a variable is the address of that one ([boxedInPlace])
                is IrTypeOperatorCall if boxRead(e) != null -> {
                    ((e.argument as? IrGetValue)?.symbol?.owner as? IrVariable)?.takeIf(::isTemporary)?.let { v -> leaves(v.initializer).forEach { if (!it.type.isMarkedNullable()) mark(it) } }
                    null
                }
                is IrTypeOperatorCall -> e.argument
                is IrBlock -> e.statements.singleOrNull() as? IrExpression
                is IrGetValue -> {
                    val o = e.symbol.owner
                    if (o.isAddressed) return
                    o.addressTaken = true
                    // a parameter of an inlined call, or the temporary that holds its argument: the variable behind it
                    (o as? IrVariable)?.takeIf { !it.isVar && it.origin != org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.DEFINED }?.initializer
                }
                else -> null
            }
        }
    }
}

/**
 * True for the read through a pointer that Go code may hold too (`Int?` as `Int` after a null test is `*x`, a `Duration?` as `Duration` likewise). The compiler never writes
 * a box, but a Go `*int` is an `Int?` as well, and Go may write that one: the variable of a `flag` holds another number after `parse()`. An enum or a value class of the
 * program has no such pointer in Go code.
 */
internal fun readsBox(e: IrExpression): Boolean =
    e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isGoBox(e.argument.type) && !e.type.isMarkedNullable()

/** True for a nullable type that is a Go pointer to the value of its non-null form, and that Go code may have made ([readsBox]). */
private fun isGoBox(t: IrType): Boolean {
    if (!t.isMarkedNullable() || t.fq() == "kotlin.Nothing") return false
    val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return true // a type parameter may stand for one
    if (GoStub.isStubClass(c)) return GoStub.isValue(c) && !GoStub.isFuncType(c) // a stub struct is held by its pointer, with or without `?`
    if (!inLibraryPackage(c)) return false
    return TypeMapper.map(t) != TypeMapper.map(t.makeNotNull())
}

/**
 * The operands of [e] when it is a Go operator or conversion of a primitive that cannot fail, or a string made of strings and numbers: its value depends on nothing but
 * theirs, and evaluating it does nothing else. Null for any other expression.
 */
internal fun operandsOfStable(e: IrExpression): List<IrExpression>? {
    fun plain(a: IrExpression) = !readsBox(a) && !a.type.isMarkedNullable() && a.type.fq().let { it == "kotlin.String" || it in gokotlin.backend.codegen.Operators.OWNERS }
    return when (e) {
        is IrStringConcatenation -> e.arguments.toList().takeIf { it.all(::plain) }
        is IrCall -> {
            val kind = Builtins.classify(e.symbol.owner, e.arguments.size)
            val args = e.arguments.filterNotNull()
            args.takeIf { args.size == e.arguments.size && args.all(::plain) && ((kind is CalleeKind.Primitive && kind.name in Effects.INFALLIBLE) || kind is CalleeKind.Operator || kind is CalleeKind.StringPlus) }
        }
        else -> null
    }
}

/**
 * What [CalleeEffects] found for the functions and constructors it was asked about. Every pass has its own: an answer reads the body as it is at that time (`code in 0..2` is a call of
 * the stdlib in one pass and two comparisons in a later one), so one that is kept for the passes after it depends on who asked first. P-809: that was a test, for a function of the
 * main code, whose callers then got a temporary that `gokt build` does not write. Lookups only.
 */
internal class CalleeAnswers(
    /** P-884: what the `toString` and the like of the program do, when that is known: the start of a companion is then looked at more closely ([CalleeEffects.ofStart]). */
    private val effects: Lazy<MemberEffects>? = null,
    /** P-884: the companions whose start is being looked at: a use of them in it runs nothing. The answers are then good for that one question only. */
    val starting: Set<IrClass> = emptySet(),
) : HashMap<IrFunction, Int>() {
    val members: MemberEffects? get() = effects?.value

    /** The same for the question what the start of [comp] does. */
    fun within(comp: IrClass): CalleeAnswers = CalleeAnswers(effects, starting + comp)

    /** P-884: what the start of a companion does ([CalleeEffects.ofStart]). */
    val starts = HashMap<IrClass, Int>()
    private val started = HashMap<IrClass, java.util.Optional<IrClass>>()
    private val writing = HashMap<IrClass, Boolean>()

    /** P-884: the start of [comp] may write what the code around it can read; output alone is nothing that it reads. */
    fun startWrites(comp: IrClass): Boolean = writing.getOrPut(comp) {
        // asked with a second bit: the answers for [Writes.WRITES] alone are kept on the functions, and a later pass sees another form of them
        Writes(unknown = true, members ?: return@getOrPut true, Writes.WRITES or Writes.ASSIGNS).ofStart(comp) and Writes.WRITES != 0
    }

    /** [startedCompanion] of [c] for its constructors; P-886: a value class starts only where that can be noticed. */
    fun startedBy(c: IrClass): IrClass? = started.getOrPut(c) {
        java.util.Optional.ofNullable(if (c.isValue) noticedCompanion(c) else if (c.kind == ClassKind.CLASS) startedCompanion(c) else null)
    }.orElse(null)

    /**
     * P-887: the companion that a call of its own member [f] starts: a function, or the accessor of a property, whose Go function runs the initialisers first. Null when nothing runs at the first use of
     * the class, and for a companion of an enum class or a value class whose start nobody can tell (P-886).
     */
    fun startedByMember(f: IrFunction): IrClass? {
        val comp = (f.parent as? IrClass)?.takeIf { it.isCompanion } ?: return null
        if (f is IrConstructor || f is IrSimpleFunction && f.isFakeOverride) return null
        return lazily(comp)
    }

    /** P-887: [comp] when its initialisers run at the first use of its class and the program can tell. */
    fun lazily(comp: IrClass): IrClass? = atFirstUse.getOrPut(comp) {
        val c = comp.parent as? IrClass
        java.util.Optional.ofNullable((if (c == null) null else if (c.kind == ClassKind.ENUM_CLASS || c.isValue) noticedCompanion(c) else startedCompanion(c))?.takeIf { it === comp })
    }.orElse(null)
    private val atFirstUse = HashMap<IrClass, java.util.Optional<IrClass>>()

    /** P-887: [startWrites] that knows the loops of inlined library functions. */
    fun startAssigns(comp: IrClass): Boolean = assigning.getOrPut(comp) {
        Writes(unknown = true, members ?: return@getOrPut true, Writes.WRITES or Writes.ASSIGNS, inlined = true).ofStart(comp) and Writes.WRITES != 0
    }
    private val assigning = HashMap<IrClass, Boolean>()

    /** P-887: the start of [comp] writes, prints or may fail, so an argument that fails before it is another program; one that fills a table (`val table = IntArray(256) { .. }`) does nothing of it. */
    fun startShows(comp: IrClass): Boolean = showing.getOrPut(comp) {
        Writes(unknown = true, members ?: return@getOrPut true, prints = true, inlined = true).ofStart(comp) != 0 ||
            generateSequence(comp) { startedSuperclass(it.parent as? IrClass) }.any { c -> c.declarations.any { d -> startCode(d).any { InitialiserFailures(c, program = true).mayFail(it) } } }
    }
    private val showing = HashMap<IrClass, Boolean>()
}

/** What the declaration [d] of a companion runs when the class starts. */
private fun startCode(d: IrDeclaration): List<IrStatement> = when {
    d is IrProperty && !d.isConst -> listOfNotNull(d.backingField?.initializer?.expression)
    d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer -> d.body.statements
    d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK -> (d.body as? IrBlockBody)?.statements.orEmpty()
    else -> emptyList()
}

/**
 * P-543: what a call of a function or constructor of the program does besides evaluating its arguments, as bits of [Effects]: no bit for `fun dot(o: V) = x * o.x + y * o.y` of `val`s and
 * for a constructor that only stores its parameters, [Effects.SHARED] for one that reads what may change, [Effects.FAILS] for one that may throw or panic, [Effects.RUNS] for anything
 * that is not known to do no more than that: a write of anything but its own locals, a loop (it may not end), a `try`, a recursion, a call that is not known itself, a function without a
 * body here (abstract, of a Go binding, of a library header).
 *
 * Asked for the function that runs, so an open or abstract member is one that is not known: the class of the receiver may override it.
 */
internal object CalleeEffects {
    fun of(call: IrFunctionAccessExpression, answers: CalleeAnswers, inside: IrClass? = null): Int {
        val callee = call.symbol.takeIf { it.isBound }?.owner ?: return Effects.RUNS
        if (call is IrCall && call.superQualifierSymbol != null) return Effects.RUNS
        val own = ofExact(target(callee) ?: return Effects.RUNS, answers)
        // P-884: the first instance starts the class; a `super(..)` runs when that has happened
        val comp = if (call is IrConstructorCall) (callee.parent as? IrClass)?.let(answers::startedBy) else if (call is IrCall) companionStartedIn(callee) else null // P-886: `E.valueOf("A")`
        return if (comp == null || isStarted(comp, inside)) own else own or ofStart(comp, answers)
    }

    /**
     * P-884: what the start of the companion [comp] does, as the bits of a call: its initialisers and `init` blocks, and those of the superclasses that start first. A start that only makes values
     * ([Effects.of] has no bit for it) is as good as none.
     */
    fun ofStart(comp: IrClass, answers: CalleeAnswers): Int {
        if (comp in answers.starting) return 0
        answers.starts[comp]?.let { return it }
        if (gokotlin.backend.HeaderDeclarations.inHeader(comp) || answers.starting.size >= MAX_STARTS) return Effects.RUNS
        val own = answers.within(comp)
        var bits = startedSuperclass(comp.parent as? IrClass)?.let { ofStart(it, own) } ?: 0
        for (d in comp.declarations) {
            val code = startCode(d).ifEmpty { continue }
            val effects = Effects(d, own, body = true)
            for (s in code) {
                if (bits and Effects.RUNS != 0) break
                bits = bits or effects.of(s)
            }
        }
        bits = bits and (Effects.RUNS or Effects.FAILS or Effects.SHARED)
        // a loop (`(0 until 9).map { it * 2 }`) is one that runs anything for [Effects]
        val members = if (bits and Effects.RUNS != 0) answers.members else null
        if (members != null) {
            val does = Writes(unknown = true, members, Writes.WRITES or Writes.FAILS, prints = true).ofStart(comp)
            if (does and Writes.WRITES == 0) bits = Effects.SHARED or Effects.FAILS
        }
        answers.starts[comp] = bits
        return bits
    }

    /** Companions that start each other: behind this many a start counts as one that may do anything. */
    private const val MAX_STARTS = 4

    /** [of] for a call that is certain to run [f] itself. */
    fun ofExact(f: IrFunction, answers: CalleeAnswers): Int {
        answers[f]?.let { return it }
        answers[f] = Effects.RUNS // of a recursion
        return compute(f, answers).also { answers[f] = it }
    }

    /** The function that a call of [f] runs, when that is certain. */
    fun target(f: IrFunction): IrFunction? {
        if (f !is IrSimpleFunction) return f.takeIf { (f.parent as? IrClass)?.kind != ClassKind.ENUM_CLASS }
        val owner = f.parent as? IrClass ?: return f.takeIf { f.parent is IrPackageFragment }
        val exact = f.modality == Modality.FINAL || owner.kind == ClassKind.OBJECT || owner.modality == Modality.FINAL && owner.kind == ClassKind.CLASS
        if (!exact) return null
        return if (f.isFakeOverride) f.resolveFakeOverride() else f
    }

    private fun compute(f: IrFunction, answers: CalleeAnswers): Int {
        if (f.isExternal || f.isExpect || f is IrSimpleFunction && (f.isSuspend || f.isInline) || Builtins.intrinsic(f) != null || (f is IrSimpleFunction && GoStub.ofFunction(f) != null)) return Effects.RUNS
        val body = f.body ?: return Effects.RUNS
        // an exception keeps the stack of the place that made it
        if (f is IrConstructor && f.parentAsClass.let { it.isSubclassOfThrowable() }) return Effects.RUNS
        val statements = (body as? IrBlockBody)?.statements ?: listOfNotNull((body as? IrExpressionBody)?.expression)
        val effects = Effects(f, answers, body = true)
        var bits = 0
        for (s in statements) {
            bits = bits or effects.of(s)
            if (bits and Effects.RUNS != 0) return Effects.RUNS
        }
        return bits and (Effects.FAILS or Effects.SHARED)
    }

    private fun IrClass.isSubclassOfThrowable(): Boolean = getAllSuperclasses().any { it.kotlinFqName.asString() == "kotlin.Throwable" }
}

/**
 * P-473: what the evaluation of an expression or statement of one function depends on and does, as a set of bits; no bit: the value is the same wherever the
 * expression is evaluated, and evaluating it does nothing (a constant, a `val`, a parameter, a `val` field of one ([isStableField]), an operator that cannot fail on such values).
 * Anything unknown runs code. What a call of a function of the program does is [CalleeEffects].
 *
 * [body]: [root] is a function whose statements are asked for as a whole, for its callers: a `return` and a `throw` are then the end of it. [answers]: those of the pass that asks.
 */
internal class Effects(private val root: IrElement, private val answers: CalleeAnswers, private val body: Boolean = false) {
    /** Symbols that a lambda or local function of the function assigns, or whose address is taken (`ptr(x)`, a pointer-receiver method of a Go value): any call may change them. Lookups only. */
    private val shared = HashSet<IrValueSymbol>()

    /** The values that [root] declares: any other local is one that an object expression captured (P-586). Lookups only. */
    private val declared = HashSet<IrValueSymbol>()

    /** Every symbol the function assigns (a parameter that a lowering or the dialect writes is a variable). Lookups only. */
    private val assigned = HashSet<IrValueSymbol>()

    /** The lists that a lambda or local function of the function assigns by a template (`xs = append(xs, x)`). Lookups only. */
    private val changedInside = HashSet<IrValueSymbol>()

    init {
        val declaredIn = HashMap<IrValueSymbol, IrFunction?>() // lookups only
        val stack = ArrayList<IrFunction?>().apply { add(null) }
        root.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) {
                stack += declaration
                super.visitFunction(declaration)
                stack.removeAt(stack.size - 1)
            }
            override fun visitValueParameter(declaration: IrValueParameter) { declaredIn[declaration.symbol] = stack.last(); super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: IrVariable) { declaredIn[declaration.symbol] = stack.last(); super.visitVariable(declaration) }
            override fun visitSetValue(expression: IrSetValue) {
                assigned += expression.symbol
                if (declaredIn[expression.symbol] !== stack.last()) shared += expression.symbol
                super.visitSetValue(expression)
            }
            override fun visitCall(expression: IrCall) {
                (addressOperand(expression) as? IrGetValue)?.let { shared += it.symbol; assigned += it.symbol }
                (expression.arguments.firstOrNull() as? IrGetValue)?.symbol?.let { if (declaredIn[it] !== stack.last() && Builtins.intrinsic(expression.symbol.owner)?.into == "\$0") changedInside += it }
                super.visitCall(expression)
            }
        }, null)
        declared += declaredIn.keys
    }

    fun isAssigned(s: IrValueSymbol): Boolean = s in assigned

    /** Any call may change the value of [s]: a lambda, a local function or an object assigns it, or a pointer to it exists. In a member of an object also every `var` that the object captured (P-586). */
    fun isShared(s: IrValueSymbol): Boolean = s in shared || s.owner.let { it.isAddressed || it.assignedInObject == true || (it is IrVariable && it.isVar && it.capturedByObject == true && s !in declared) }

    /** True when a lambda, a local function or an object makes the list [s] another Go slice, so a call may (Q1173). */
    fun isChangedInside(s: IrValueSymbol): Boolean = s in changedInside || s.owner.changedInObject == true

    /**
     * True when [v] is read in [stmts] (not in a literal) after something that may change the local [x]: an assignment of it, or, when any call may change it ([isShared]), something that may run
     * code of the program. A branch that does not complete (`tmp ?: throw e()`) changes nothing for what follows it.
     */
    fun readAfterChange(v: IrValueSymbol, x: IrValueSymbol, stmts: List<IrStatement>): Boolean {
        val shared = isShared(x)
        if (!shared && !isAssigned(x)) return false
        var changed = false
        var found = false
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (changed && expression.symbol == v) found = true }
            override fun visitSetValue(expression: IrSetValue) { super.visitSetValue(expression); if (expression.symbol == x) changed = true }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitWhen(expression: IrWhen) {
                var after = false
                for (b in expression.branches) {
                    b.condition.accept(this, null)
                    val before = changed
                    b.result.accept(this, null)
                    if (!cannotComplete(b.result)) after = after || changed
                    changed = before
                }
                changed = changed || after
            }
            // a read in the loop may be one of a later round
            override fun visitLoop(loop: IrLoop) { if (assigns(loop, x) || runs(loop)) changed = true; super.visitLoop(loop) }
            // a failure or a `return@label` in a branch goes on after the `try` or the inlined block
            override fun visitTry(aTry: IrTry) { if (assigns(aTry, x) || runs(aTry)) changed = true; super.visitTry(aTry) }
            override fun visitContainerExpression(expression: IrContainerExpression) { super.visitContainerExpression(expression); if (expression is IrReturnableBlock && (assigns(expression, x) || runs(expression))) changed = true }
            override fun visitGetObjectValue(expression: IrGetObjectValue) { if (runs(expression)) changed = true }
            override fun visitStringConcatenation(expression: IrStringConcatenation) { super.visitStringConcatenation(expression); if (runs(expression)) changed = true }
            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                super.visitMemberAccess(expression)
                if (shared && if (expression is IrCall) !isPlainMapAccess(expression) && callRuns(expression) else runsCode(expression)) changed = true
            }
            private fun runs(e: IrExpression) = shared && runsCode(e)
        }
        for (st in stmts) st.accept(visitor, null)
        return found
    }

    /** [e] assigns the local [x], outside of the literals in it. */
    private fun assigns(e: IrElement, x: IrValueSymbol): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == x) found = true else super.visitSetValue(expression) }
        }, null)
        return found
    }

    /** The bits of [e]: of everything that is evaluated when [e] is, also of what may be evaluated (a branch). */
    fun of(e: IrStatement?): Int = when (e) {
        null, is IrConst, is IrGetEnumValue -> 0
        is IrGetValue -> value(e)
        is IrGetObjectValue -> e.symbol.owner.let { c ->
            // P-884: a companion with nothing but an `init` block, or in a library header, which has none of its initialisers, has no constructor that tells
            if (TypeMapper.isUnit(e.type) || c in answers.starting || c.isCompanion && e.startedBefore == true /* what its first use runs stands in front */ || gokotlin.backend.codegen.objectHasConstInit(c) && (!c.isCompanion || isInertObject(c))) 0 else RUNS
        }
        is IrFunctionExpression -> CLOSURE
        is IrFunctionReference -> CLOSURE or all(e.arguments)
        is IrGetField -> of(e.receiver) or (if (e.symbol.owner.isFinal && !constructing) 0 else SHARED) or if (e.symbol.owner.correspondingPropertySymbol?.owner?.isLateinit == true) FAILS else 0
        is IrTypeOperatorCall -> of(e.argument) or when (e.operator) {
            IrTypeOperator.IMPLICIT_CAST -> if (readsBox(e)) SHARED else 0
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.SAFE_CAST, IrTypeOperator.SAM_CONVERSION -> 0
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> STATEMENT
            else -> FAILS
        }
        is IrStringConcatenation -> all(e.arguments) or text(e.arguments)
        is IrVararg -> e.elements.fold(0) { b, el -> b or if (el is IrSpreadElement) of(el.expression) or SHARED else of(el as IrExpression) }
        is IrCall -> call(e)
        is IrConstructorCall -> all(e.arguments) or constructed(e)
        is IrFunctionAccessExpression -> all(e.arguments) or if (body && e is IrDelegatingConstructorCall && root is IrConstructor) called(e) else RUNS
        // what follows a jump is not evaluated, as after a failure
        is IrReturn -> STATEMENT or of(e.value) or if (body) 0 else FAILS
        is IrThrow -> STATEMENT or FAILS or thrown(e.value)
        is IrBreakContinue -> if (body) RUNS else STATEMENT or FAILS
        // the constructor stores a field of the object that nobody else has yet
        is IrSetField -> if (body && root is IrConstructor && (e.receiver as? IrGetValue)?.symbol == (root.parent as? IrClass)?.thisReceiver?.symbol) of(e.value) else STATEMENT or RUNS or WRITES
        is IrWhen -> e.branches.fold(if (isLogical(e)) 0 else STATEMENT) { b, br -> b or of(br.condition) or of(br.result) }
        is IrVariable -> STATEMENT or of(e.initializer)
        is IrSetValue -> STATEMENT or WRITES or of(e.value) or if (isShared(e.symbol)) RUNS else 0
        is IrContainerExpression -> e.statements.fold(STATEMENT) { b, st -> b or of(st) }
        else -> STATEMENT or RUNS or WRITES // a jump, a loop, a `try`, a write of a field, a local declaration
    }

    private fun all(args: List<IrExpression?>): Int = args.fold(0) { b, a -> b or of(a) }

    /**
     * What the callee of [e] does ([CalleeEffects]). While an object is constructed its `val`s are still written (`init { a = 1 }` between two calls of a member that
     * reads `a`), so there a call reads something that may change.
     */
    private fun called(e: IrFunctionAccessExpression): Int {
        // a default that is still to be filled in; an empty `vararg` is nothing
        if (e.arguments.indices.any { i -> e.arguments[i] == null && e.symbol.owner.parameters.getOrNull(i)?.varargElementType == null }) return RUNS
        // P-887: `E.g()` starts the class
        val start = if (e is IrCall) answers.startedByMember(e.symbol.owner)?.takeIf { !isStarted(it, home) }?.let { CalleeEffects.ofStart(it, answers) } ?: 0 else 0
        val bits = CalleeEffects.of(e, answers, home) or start
        return if (bits == 0 && e is IrCall && constructing) SHARED else bits
    }

    /** P-884: the class around [root], whose own code runs only after its start. */
    private val home: IrClass? = generateSequence(root as? IrDeclaration) { it.parent as? IrDeclaration }.firstOrNull { it is IrClass } as IrClass?

    private val constructing: Boolean = root is IrConstructor || (root as? IrFunction)?.origin == GoktOrigins.INIT_BLOCK

    /**
     * A new object of a class of the program: what its constructor does. Of a class of the stdlib: nothing that anybody can see, unless it is handed something that has code of the
     * program (`Array(n) { f(it) }`, a set of the program's classes that hashes them).
     */
    private fun constructed(e: IrConstructorCall): Int {
        val cls = e.symbol.owner.parent as? IrClass ?: return RUNS
        return if (!inLibraryPackage(cls)) called(e) else if (e.arguments.all { it == null || isPlainValue(it.type) }) FAILS else RUNS
    }

    /**
     * The Go form of the intrinsic [e] ([spec]): it does nothing but make a value of its operands when it calls nothing, or only functions of Go and `rt` that are known to do no more
     * ([gokotlin.backend.codegen.IntrinsicSpec.isTotal]: `strings.TrimSpace(s)`, `strutil.LastChar(s)`), on strings and numbers. A list or a map may be read, so a call may change that value.
     */
    private fun intrinsic(e: IrCall, spec: gokotlin.backend.codegen.IntrinsicSpec): Int {
        if (spec.isStatement) return STATEMENT or RUNS
        if (e.arguments.any { it != null && TypeMapper.isHashed(it.type) } || TypeMapper.isHashed(e.type)) return RUNS
        if (!spec.isTotal) return if (spec.isCallFree) SHARED or FAILS else RUNS
        return if (e.arguments.all { it == null || isScalar(it.type) || it is IrVararg && it.elements.none { el -> el is IrSpreadElement } }) 0 else SHARED
    }

    /** The exception of a `throw`: making one of the stdlib is part of failing. */
    private fun thrown(e: IrExpression): Int = if (e is IrConstructorCall && (e.symbol.owner.parent as? IrClass)?.let(::inLibraryPackage) == true) all(e.arguments) else of(e)

    private fun value(e: IrGetValue): Int {
        val o = e.symbol.owner
        return when {
            o is IrVariable && o.isLateinit -> SHARED or FAILS
            isShared(e.symbol) -> SHARED
            (o is IrVariable && o.isVar) || e.symbol in assigned -> VARIABLE
            else -> 0
        }
    }

    /** The text of [args] in a string: of a `String` or a primitive their value, of a collection of such what it holds now, of anything else the program's `toString`. */
    private fun text(args: List<IrExpression>): Int = args.fold(0) { b, a ->
        b or if (!isPlainValue(a.type)) RUNS else if (!a.type.isMarkedNullable() && a.type.fq().let { it == "kotlin.String" || it in gokotlin.backend.codegen.Operators.OWNERS }) 0 else SHARED
    }

    private fun call(e: IrCall): Int {
        val f = e.symbol.owner
        if (isPtr(e) || GoSlices.marker(f) != null || GoSlices.isPlace(e)) return STATEMENT or RUNS
        if (stableTopLevelVal(e, null) != null) return 0
        val args = all(e.arguments)
        if (isStableField(e)) return args
        val property = f.correspondingPropertySymbol?.owner
        return args or when (val kind = Builtins.classify(f, e.arguments.size)) {
            is CalleeKind.GoIntrinsic -> intrinsic(e, kind.spec)
            is CalleeKind.Operator -> if (isUserEquals(e)) RUNS else if (e.arguments.all { it != null && isScalar(it.type) }) 0 else SHARED
            is CalleeKind.Primitive -> if (kind.name in INFALLIBLE || ((kind.name == "div" || kind.name == "rem") && e.type.fq().let { it == "kotlin.Double" || it == "kotlin.Float" })) 0 else FAILS
            is CalleeKind.StringPlus -> e.arguments.getOrNull(1)?.let { text(listOf(it)) } ?: RUNS
            is CalleeKind.ArrayOp -> when (kind.op) { "size" -> 0; "get" -> SHARED or FAILS; else -> STATEMENT or RUNS }
            is CalleeKind.PropertyRead -> if (companionMayInit(kind.property) && kind.property.parent !in answers.starting) RUNS else if (kind.property.isConst) 0 else SHARED or if (kind.property.isLateinit) FAILS else 0
            is CalleeKind.PropertyWrite -> STATEMENT or RUNS
            else -> when {
                Builtins.isElementRead(e) -> SHARED or FAILS
                isNullCheck(e) -> FAILS
                property != null && isFieldRead(f) -> SHARED or if (GoStub.ofFunction(f) != null || property.isLateinit || (if (f.isFakeOverride) f.resolveFakeOverride() else f)?.correspondingPropertySymbol?.owner?.isLateinit != false) FAILS else 0
                else -> called(e)
            }
        }
    }

    // ------------------------------------------------------------ what Go orders

    /*
     * Go runs the calls of an expression in their order, but leaves open when it reads a variable, a field or an element next to them (gc reads after the calls). So of an operand two things
     * are asked: what its calls do ([calls]) and what it reads outside of any call ([readsBeforeCall]); [overtaken] says when the two disagree with Kotlin's order.
     */

    /** True when the evaluation of [s] runs code of the program that may do anything ([RUNS]). */
    fun runsCode(s: IrStatement): Boolean = calls(s) and RUNS != 0

    /**
     * What the Go calls in the operand [e] do: [RUNS] when one may do anything, [FAILS] when one may only fail, no bit for calls that nobody notices (`m.Dot(n)`, `NewVec(1, 2)`). [stringified]:
     * [e] is an operand of a string template or of `String.plus`, and a value that is no `String` or primitive becomes text by a call that may run the user's `toString` (P-275).
     */
    fun calls(e: IrStatement, stringified: Boolean = false): Int {
        if (stringified && e is IrExpression && !isPlainValue(e.type)) return RUNS
        var bits = 0
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (bits and RUNS == 0) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) { bits = bits or callOf(expression); super.visitCall(expression) }
            // P-275: a constructor runs the code of the class (`init`, property initialisers), and so does the first read of an object that is not a constant (S3-03)
            override fun visitConstructorCall(expression: IrConstructorCall) { bits = bits or (constructed(expression) and (RUNS or FAILS)); super.visitConstructorCall(expression) }
            override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { bits = RUNS }
            override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { bits = RUNS }
            override fun visitGetObjectValue(expression: IrGetObjectValue) {
                val c = expression.symbol.owner
                if (!c.isCompanion && !inLibraryPackage(c) && !gokotlin.backend.codegen.objectHasConstInit(c)) bits = RUNS
            }
            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (expression.arguments.any { !isPlainValue(it.type) }) bits = RUNS else super.visitStringConcatenation(expression)
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {} // creating a closure runs nothing
            // P-886: `{ E; E.A }`, the start of a companion in front of a value
            override fun visitContainerExpression(expression: IrContainerExpression) { if (expression.statements.any { isStart(it) }) bits = RUNS else super.visitContainerExpression(expression) }
        }, null)
        return bits
    }

    /** A companion on a line of its own: the trigger of [EntryStarts] and of [ConstructorStarts]. */
    private fun isStart(s: IrStatement): Boolean = s is IrGetObjectValue && s.symbol.owner.let { c -> c.isCompanion && c !in answers.starting && answers.lazily(c) != null }

    /** [runsCode] of the call [c] itself, not of what its arguments run. */
    fun callRuns(c: IrCall): Boolean = callOf(c) and RUNS != 0

    /** [calls] of the call [c] itself: [RUNS], [FAILS] or nothing. An operator, an index, a field or a literal in Go is no call. */
    private fun callOf(c: IrCall): Int {
        val callee = c.symbol.owner
        // P-443: the conversion of an element of a Go slice (`*o`, `rt.DerefAll(xs)`) runs no code of the program
        if (GoSlices.marker(callee) != null) return 0
        val kind = Builtins.classify(callee, c.arguments.size)
        // P-275: these run code of the program although their IR is an operator or a property read: `a == b` of values that are no `String` or
        // primitive (Go's `a.Equals(b)`, `rt.Equals`), `s + x` of such an `x` (`x.String()`), a property of a companion that initialises lazily
        // (`HolderSize()` runs the companion's `init`, P-09)
        if (isUserEquals(c) || (kind is CalleeKind.StringPlus && c.arguments.getOrNull(1)?.let { !isPlainValue(it.type) } == true) ||
            (kind is CalleeKind.PropertyRead && companionMayInit(kind.property))) return RUNS
        // P-275: a list element `xs[i]` is Go's slice index, as an array element is, and so is a map entry Go reads as `m[k]`: they run no code
        if (kind is CalleeKind.Operator || kind is CalleeKind.Primitive || kind is CalleeKind.StringPlus || kind is CalleeKind.ArrayOp || kind is CalleeKind.ArrayFactory || kind is CalleeKind.PropertyRead ||
            isFieldRead(callee) || Builtins.isElementRead(c) || mapIndexForm(c) == true) return 0
        if (kind is CalleeKind.GoIntrinsic) return if (kind.spec.isCallFree && intrinsic(c, kind.spec) and RUNS == 0) 0 else intrinsic(c, kind.spec) and (RUNS or FAILS)
        if (isNullCheck(c)) return FAILS
        return called(c) and (RUNS or FAILS)
    }

    /**
     * P-275: Go writes a template operand of type [t] as a call that receives it: `strconv.Itoa(n)`, `strconv.FormatBool(b)`, `rt.FormatDouble(d)`,
     * `rt.Str(p)` of a nullable box (`Int?`, `String?`; IrToGo's `templateParts`, `Templates`). Go evaluates that call's argument before the call and the
     * calls of the expression in order, so a read there needs no temporary before a later call ([readsClosureVar]). Not a `String` (no call) nor a `Char`
     * (the conversion `string(c)`).
     */
    private fun textIsCall(t: IrType): Boolean {
        if (TypeMapper.isBoxed(t)) return true
        if (t.isMarkedNullable()) return false
        val fq = TypeMapper.fqName(t) ?: return false
        return (fq in gokotlin.backend.codegen.Operators.OWNERS || fq in gokotlin.backend.codegen.Operators.UNSIGNED) && fq != "kotlin.Char"
    }

    /**
     * What [e] reads that a call elsewhere may change ([SHARED]), or does that may fail ([FAILS]), outside of any Go call: a `var` that a closure assigns (Q41), a `var` top-level property
     * (S1-09, Q48), an array element, or a `var` field (P-274: a `var` member property with a default getter, a field of a Go struct or a Go
     * package variable of a binding stub, a non-final backing field), the element of a `List` / `MutableList` (P-275: Go's slice index `xs[i]`), an entry of a map that Go may read as the
     * index `m[k]` ([mapIndexForm]), an integer division ([mayDivideByZero]). Go leaves the order of such a read and a later call unspecified.
     *
     * P-275 (Q675): a read inside a Go call ([isGoCall]: its function value, receiver or arguments) is not counted. Go evaluates them before the call runs,
     * and runs the calls of an expression in their lexical order, so the read already happens before every call that comes after the call that holds it.
     */
    fun readsBeforeCall(e: IrExpression, stringified: Boolean = false): Int {
        if (stringified && textIsCall(e.type)) return 0
        var bits = 0
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (isShared(expression.symbol)) bits = bits or SHARED }
            override fun visitGetField(expression: IrGetField) { if (!expression.symbol.owner.isFinal) bits = bits or SHARED; super.visitGetField(expression) }
            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                expression.arguments.forEach { a -> if (!textIsCall(a.type)) a.accept(this, null) }
            }
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                // P-443: `s.names` as a `MutableList` is the address of the Go field, which no call changes; the pointer in front of it may be read ([expression]'s arguments)
                if (GoSlices.isPlace(expression)) { super.visitCall(expression); return }
                if (isPtr(expression) && expression.arguments[0] is IrGetValue) return // P-476: so is `ptr(x)`
                val kind = Builtins.classify(callee, expression.arguments.size)
                if (kind is CalleeKind.StringPlus) { // `s + n`: the text of `n` is a call that reads it ([textIsCall])
                    expression.arguments.forEachIndexed { i, a -> if (a != null && (i == 0 || !textIsCall(a.type))) a.accept(this, null) }
                    return
                }
                if (kind is CalleeKind.PropertyRead && callee.correspondingPropertySymbol?.owner?.isVar == true) bits = bits or SHARED
                else if (isFieldRead(callee) && callee.correspondingPropertySymbol?.owner?.isVar == true) bits = bits or SHARED or if (GoStub.ofFunction(callee) != null) FAILS else 0
                else if ((isMapGet(expression) || isGetOrZero(expression)) && mapIndexForm(expression) != false) bits = bits or SHARED
                else if (kind is CalleeKind.ArrayOp && kind.op == "get" || Builtins.isElementRead(expression)) bits = bits or SHARED or FAILS
                else if (mayDivideByZero(expression)) bits = bits or FAILS
                if (!isGoCall(expression, kind) && !isNullCheckCall(expression)) super.visitCall(expression)
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        }, null)
        return bits
    }

    /**
     * P-482 (Q1191): an integer `/` or `%` whose divisor is no constant other than zero. It can fail, and Go runs the calls of an expression before an
     * operator of it, so it counts as a read a call may change: before a later call it is evaluated in a statement of its own.
     */
    private fun mayDivideByZero(c: IrCall): Boolean {
        val kind = Builtins.classify(c.symbol.owner, c.arguments.size) as? CalleeKind.Primitive ?: return false
        if (kind.name != "div" && kind.name != "rem" || TypeMapper.fqName(c.type).let { it == "kotlin.Double" || it == "kotlin.Float" }) return false
        val divisor = gokotlin.backend.GoConstants.of(c.arguments.getOrNull(1))
        return divisor == null || divisor.isZero
    }

    /**
     * P-275: how Go reads the entry of a Kotlin `Map` that [c] reads: true when it is the index `m[k]`, which runs no code, false when it is a call, null
     * when that is not known here (and for any other call). `Map.get` of a Go map is the index when its result is a nullable class reference, an interface or
     * a box the map holds itself (the intrinsic's `refTarget`, IrToGo's `ownBox`), else the call `rt.Lookup(m, k)`; the stdlib's `getOrZero` (`getOrPut`)
     * is the index; a map of an `rt.HashMap` is read through its methods. A class of the program has no Go type before IrToGo, so whether a result that is
     * no box is nilable is not known for it: null. A read counts as one a call may change unless false ([readsBeforeCall]), and as no call only when true
     * ([callOf]): a temporary too many, never one too few.
     */
    fun mapIndexForm(c: IrCall): Boolean? {
        val getOrZero = isGetOrZero(c)
        if (!getOrZero && !isMapGet(c)) return null
        val map = c.arguments.getOrNull(0)?.type ?: return null
        if (TypeMapper.isHashed(map)) return false
        if (getOrZero) return true
        if (!TypeMapper.isBoxed(c.type)) return if (TypeMapper.isNilable(c.type)) true else null
        // a box: the index when the map holds that box itself (`Map<K, Int?>`), else `rt.Lookup`
        val v = ((map as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.takeIf { TypeMapper.fqName(it).let { fq -> fq == "kotlin.collections.Map" || fq == "kotlin.collections.MutableMap" } }
            ?.arguments?.getOrNull(1) as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null
        val held = TypeMapper.map(v) ?: return null
        return v.isMarkedNullable() && held == TypeMapper.map(c.type)
    }

    /** `m[k]`: `Map.get` (also through `MutableMap`); P-316: and `m[k]` of a defined Go map type (`jwt.MapClaims`), the same Go index or `rt.Lookup`. */
    private fun isMapGet(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "get" && c.arguments.size == 2 && (f.parent as? IrClass)?.kotlinFqName?.asString().let { it == "kotlin.collections.Map" || it == "kotlin.collections.MutableMap" }
    } || GoStub.indexRead(c) == GoStub.RangeKind.MAP

    /** The stdlib's `getOrZero` (`m[k]` of `getOrPut`). */
    private fun isGetOrZero(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "getOrZero" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "gokotlin.internal"
    }

    /** `k in m`, `m[k]`, `m[k] = v` of a Go map: a key that is a `String` or a primitive runs no code of the program. What the arguments run is theirs. */
    fun isPlainMapAccess(c: IrCall): Boolean = c.symbol.owner.name.asString() in PLAIN_MAP_ACCESS && inLibraryPackage(c.symbol.owner) && Builtins.intrinsic(c.symbol.owner) != null &&
        c.arguments.size >= 2 && c.arguments[0]?.type?.let { t -> TypeMapper.fqName(t).let { it == "kotlin.collections.Map" || it == "kotlin.collections.MutableMap" } && !TypeMapper.isHashed(t) } == true &&
        c.arguments[1]?.type?.let(::isPlainValue) == true

    /**
     * P-275 (Q675): [c] is a Go call of a function the program declares: a top-level function, a local function, a function value (`f(x)`) or a method
     * written in a class of the program. Go evaluates its function value, receiver and arguments before the call, and the call before every later call of the
     * same expression. Everything else may be an operator, an index, a field, a conversion or a composite literal in Go (an intrinsic, a property accessor,
     * a member of the stdlib or of a Go binding, a generated member of a data class or an enum), which Go does not order: false.
     */
    private fun isGoCall(c: IrCall, kind: CalleeKind): Boolean {
        val callee = c.symbol.owner
        if (c.superQualifierSymbol != null || callee.isInline || callee.correspondingPropertySymbol != null || Builtins.intrinsic(callee) != null) return false
        // a function or method of a Go binding: a Go call, but for a conversion, an operator, a copy or a zero value (GoCalls)
        GoStub.ofFunction(callee)?.let { stub -> return stub.name.isNotEmpty() && stub.recv in GO_CALL_RECEIVERS }
        return when (kind) {
            CalleeKind.LocalFunction, CalleeKind.Invoke -> true
            // P-198c: a function of a library header is a Go function of the library's package (its body is not in the header)
            CalleeKind.UserFunction -> (callee.body != null || gokotlin.backend.HeaderDeclarations.inHeader(callee)) && !inLibraryPackage(callee)
            else -> {
                val f = if (callee.isFakeOverride) callee.resolveFakeOverride() ?: return false else callee
                val owner = f.parent as? IrClass ?: return false
                f.origin == IrDeclarationOrigin.DEFINED && f.correspondingPropertySymbol == null && !f.isInline && Builtins.intrinsic(f) == null &&
                    GoStub.ofFunction(f) == null && owner.kind != org.jetbrains.kotlin.descriptors.ClassKind.ENUM_ENTRY && !inLibraryPackage(owner) &&
                    f.name.asString().let { it != "toString" && it != "equals" && it != "hashCode" } // the members of `Any` may be rt's structural helpers
            }
        }
    }

    /**
     * P-275: `x!!` of a nullable `x`: Go's `rt.NotNil(x)`, `rt.Deref(x)` or `x.Get()`, a call that reads `x` before it runs ([readsBeforeCall]). IrToGo
     * leaves out the call only for a `val`, a parameter or a final field a test proved non-null (`knownNonNull`), which are no reads a call may change.
     */
    private fun isNullCheckCall(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir"
    } && c.arguments.singleOrNull()?.type?.isMarkedNullable() == true

    /** The `recv` of a Go binding's function or method whose Go form is a call (`""`: a package function; `call`: a value of a Go function type). */
    private val GO_CALL_RECEIVERS = setOf("", "value", "pointer", "interface", "call")

    private fun isLogical(w: IrWhen) = w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR

    /** A value that `==` compares without looking at anything a call may change. */
    private fun isScalar(t: IrType): Boolean = !isGoBox(t) && (t.fq().let { it == "kotlin.String" || it == "kotlin.Nothing" || it in gokotlin.backend.codegen.Operators.OWNERS } ||
        t.classOrNull?.owner?.kind == org.jetbrains.kotlin.descriptors.ClassKind.ENUM_CLASS)

    private fun isNullCheck(c: IrCall): Boolean = c.symbol.owner.let { f -> f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir" }

    companion object {
        private val PLAIN_MAP_ACCESS = setOf("get", "getOrZero", "containsKey", "put", "set")

        /** Runs code that this pass does not see into: it may do anything, also fail. */
        const val RUNS = 1
        /** May throw or panic. */
        const val FAILS = 2
        /** Reads something that a call may change: a field, an element, a `var` that a lambda assigns. */
        const val SHARED = 4
        /** Reads a local `var` that only the statements of the function itself assign. */
        const val VARIABLE = 8
        /** Assigns a local variable. */
        const val WRITES = 16
        /** Is no plain Go expression: a statement, a block, a branching value, a statement template. */
        const val STATEMENT = 32
        /** Makes a function value: that runs nothing, and what the function reads is read when it is called. */
        const val CLOSURE = 64

        /** The members of the primitives that are a Go operator or conversion that cannot fail. */
        val INFALLIBLE = setOf(
            "plus", "minus", "times", "unaryMinus", "unaryPlus", "inc", "dec", "and", "or", "xor", "inv", "not",
            "toByte", "toShort", "toInt", "toLong", "toFloat", "toDouble", "toChar", "<get-code>",
        )

        /** True when an operand with the effects [a] gives another value, has another effect or fails otherwise when it is evaluated after one with the effects [b] instead of before it. */
        fun mustPrecede(a: Int, b: Int): Boolean = when {
            a and RUNS != 0 -> b and (RUNS or FAILS or SHARED) != 0
            a and FAILS != 0 -> b and (RUNS or FAILS) != 0
            a and SHARED != 0 -> b and RUNS != 0
            else -> false
        }

        /**
         * An operand reads (or fails at) [read] outside of a call, and the calls of the operands behind it do [calls] ([readsBeforeCall], [Effects.calls]): Go may run those calls first, which gives another
         * value or another failure than Kotlin's order.
         */
        fun overtaken(read: Int, calls: Int): Boolean = (read and SHARED != 0 && calls and RUNS != 0) || (read and FAILS != 0 && calls and (RUNS or FAILS) != 0)

        fun isPtr(c: IrCall): Boolean = c.symbol.owner.let { f ->
            f.name.asString() == "ptr" && c.arguments.size == 1 && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"
        }
    }
}
