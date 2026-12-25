package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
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
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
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

/** A declaration of the stdlib (`kotlin.*`, `gokotlin.*`): its members and functions may have a Go form that is no call. */
internal fun inLibraryPackage(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): Boolean {
    var p: org.jetbrains.kotlin.ir.declarations.IrDeclarationParent? = d.parent
    while (p is org.jetbrains.kotlin.ir.declarations.IrDeclaration) p = p.parent
    val pkg = (p as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() ?: return true
    return pkg == "kotlin" || pkg.startsWith("kotlin.") || pkg == "gokotlin" || pkg.startsWith("gokotlin.")
}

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
 * P-473: the read of [p] is a call of the getter of a lazy companion (`ConfigMade()`): an initialiser of the companion runs code of the program or prints, or it has an `init` block
 * (the rule of `GoNames.isLazyCompanion`; the companion of a library header counts as one). Narrower than [companionMayInit], for which `mutableListOf()` is enough.
 */
internal fun isLazyCompanionRead(p: IrProperty): Boolean {
    val comp = (p.parent as? IrClass)?.takeIf { it.isCompanion } ?: return false
    if (!companionMayInit(p)) return false
    if (gokotlin.backend.HeaderDeclarations.inHeader(comp)) return true
    var runs = false
    val calls = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!runs) element.acceptChildren(this, null) }
        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            val f = expression.symbol.owner
            if (!inLibraryPackage(f) || f.kotlinFqName.asString().let { it == "kotlin.io.println" || it == "kotlin.io.print" }) runs = true else super.visitFunctionAccess(expression)
        }
    }
    return comp.declarations.any { d ->
        if (d is IrProperty && !d.isFakeOverride && !d.isConst) d.backingField?.initializer?.acceptChildren(calls, null)
        runs || (d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK) || d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
    }
}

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
    return comp.declarations.any { d ->
        (d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK) || d is org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer ||
            (d is IrProperty && !d.isConst && d.backingField?.initializer?.expression.let { it != null && it !is IrConst })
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

/** The operand of [c] whose address Go takes: of `ptr(x)`, or the receiver of a pointer-receiver method of a named non-struct Go type. Null for any other call. */
internal fun addressOperand(c: IrCall): IrExpression? = when {
    Effects.isPtr(c) -> c.arguments.firstOrNull()
    GoStub.ofFunction(c.symbol.owner)?.recv == "pointer" -> c.arguments.firstOrNull()?.takeIf { a -> a.type.classOrNull?.owner?.let { GoStub.isValue(it) } == true }
    else -> null
}

/**
 * P-476 (Q1172): marks the locals and parameters whose address the program takes ([addressTaken]), before [ReturnableBlocks] decides which argument of an inlined call its body may read in place.
 * `ptr` of an inline function's parameter is `ptr` of the caller's variable (P-309), so the variables that the parameter was bound from are marked with it.
 */
class AddressedValues : gokotlin.backend.GoktLowering {
    override fun lower(module: org.jetbrains.kotlin.ir.declarations.IrModuleFragment, ctx: gokotlin.backend.GoktContext) {
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                mark(addressOperand(expression))
                super.visitCall(expression)
            }
        }
        for (file in module.files) file.acceptChildren(visitor, null)
    }

    /** Ends: each step goes on only from a value that was not marked yet. */
    private fun mark(operand: IrExpression?) {
        var e = operand
        while (e != null) {
            e = when (e) {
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
 * P-473: what the evaluation of an expression or statement of one function depends on and does, as a set of bits; no bit: the value is the same wherever the
 * expression is evaluated, and evaluating it does nothing (a constant, a `val`, a parameter, a `val` field of one ([isStableField]), an operator that cannot fail on such values).
 * Anything unknown runs code.
 */
internal class Effects(root: IrElement) {
    /** Symbols that a lambda or local function of the function assigns, or whose address is taken (`ptr(x)`, a pointer-receiver method of a Go value): any call may change them. Lookups only. */
    private val shared = HashSet<IrValueSymbol>()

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
    }

    fun isAssigned(s: IrValueSymbol): Boolean = s in assigned

    /** Any call may change the value of [s]: a lambda or local function assigns it, or a pointer to it exists. */
    fun isShared(s: IrValueSymbol): Boolean = s in shared || s.owner.isAddressed

    /** True when a lambda or local function makes the list [s] another Go slice, so a call may (Q1173). */
    fun isChangedInside(s: IrValueSymbol): Boolean = s in changedInside

    /** The bits of [e]: of everything that is evaluated when [e] is, also of what may be evaluated (a branch). */
    fun of(e: IrStatement?): Int = when (e) {
        null, is IrConst, is IrGetEnumValue -> 0
        is IrGetValue -> value(e)
        is IrGetObjectValue -> if (TypeMapper.isUnit(e.type) || gokotlin.backend.codegen.objectHasConstInit(e.symbol.owner)) 0 else RUNS
        is IrFunctionExpression -> CLOSURE
        is IrFunctionReference -> CLOSURE or all(e.arguments)
        is IrGetField -> of(e.receiver) or if (e.symbol.owner.isFinal) 0 else SHARED
        is IrTypeOperatorCall -> of(e.argument) or when (e.operator) {
            IrTypeOperator.IMPLICIT_CAST -> if (readsBox(e)) SHARED else 0
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.SAFE_CAST, IrTypeOperator.SAM_CONVERSION -> 0
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> STATEMENT
            else -> FAILS
        }
        is IrStringConcatenation -> all(e.arguments) or text(e.arguments)
        is IrVararg -> e.elements.fold(0) { b, el -> b or if (el is IrSpreadElement) of(el.expression) or SHARED else of(el as IrExpression) }
        is IrCall -> call(e)
        is IrFunctionAccessExpression -> all(e.arguments) or RUNS
        is IrWhen -> e.branches.fold(if (isLogical(e)) 0 else STATEMENT) { b, br -> b or of(br.condition) or of(br.result) }
        is IrVariable -> STATEMENT or of(e.initializer)
        is IrSetValue -> STATEMENT or WRITES or of(e.value) or if (isShared(e.symbol)) RUNS else 0
        is IrContainerExpression -> e.statements.fold(STATEMENT) { b, st -> b or of(st) }
        else -> STATEMENT or RUNS or WRITES // a jump, a loop, a `try`, a write of a field, a local declaration
    }

    private fun all(args: List<IrExpression?>): Int = args.fold(0) { b, a -> b or of(a) }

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
            is CalleeKind.GoIntrinsic -> if (kind.spec.isStatement) STATEMENT or RUNS
                else if (kind.spec.isCallFree && e.arguments.none { a -> a != null && TypeMapper.isHashed(a.type) } && !TypeMapper.isHashed(e.type)) SHARED or FAILS else RUNS
            is CalleeKind.Operator -> if (isUserEquals(e)) RUNS else if (e.arguments.all { it != null && isScalar(it.type) }) 0 else SHARED
            is CalleeKind.Primitive -> if (kind.name in INFALLIBLE || ((kind.name == "div" || kind.name == "rem") && e.type.fq().let { it == "kotlin.Double" || it == "kotlin.Float" })) 0 else FAILS
            is CalleeKind.StringPlus -> e.arguments.getOrNull(1)?.let { text(listOf(it)) } ?: RUNS
            is CalleeKind.ArrayOp -> when (kind.op) { "size" -> 0; "get" -> SHARED or FAILS; else -> STATEMENT or RUNS }
            is CalleeKind.PropertyRead -> if (companionMayInit(kind.property)) RUNS else if (kind.property.isConst) 0 else SHARED or if (kind.property.isLateinit) FAILS else 0
            is CalleeKind.PropertyWrite -> STATEMENT or RUNS
            else -> when {
                Builtins.isElementRead(e) -> SHARED or FAILS
                isNullCheck(e) -> FAILS
                property != null && isFieldRead(f) -> SHARED or if (GoStub.ofFunction(f) != null || property.isLateinit || (if (f.isFakeOverride) f.resolveFakeOverride() else f)?.correspondingPropertySymbol?.owner?.isLateinit != false) FAILS else 0
                else -> RUNS
            }
        }
    }

    private fun isLogical(w: IrWhen) = w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR

    /** A value that `==` compares without looking at anything a call may change. */
    private fun isScalar(t: IrType): Boolean = !isGoBox(t) && (t.fq().let { it == "kotlin.String" || it == "kotlin.Nothing" || it in gokotlin.backend.codegen.Operators.OWNERS } ||
        t.classOrNull?.owner?.kind == org.jetbrains.kotlin.descriptors.ClassKind.ENUM_CLASS)

    private fun isNullCheck(c: IrCall): Boolean = c.symbol.owner.let { f -> f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir" }

    companion object {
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

        fun isPtr(c: IrCall): Boolean = c.symbol.owner.let { f ->
            f.name.asString() == "ptr" && c.arguments.size == 1 && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"
        }
    }
}
