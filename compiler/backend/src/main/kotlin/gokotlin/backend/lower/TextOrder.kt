package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktOrigins
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/*
 * P-692: Kotlin makes the text of each part of a string template (and of `s + x`) before it evaluates the next part. Go makes it in the expression, after the statements that a later part needs
 * (`xs = append(xs, 2)` of `"$xs ${xs.add(2)}"`). [TextChange] says of which types the text can become another one, [Writes] whether statements may do that.
 */

/** What can happen to the text of a value while it waits: see [of]. */
internal enum class TextChange {
    /** The text is always the same: a `String`, a number, an enum entry, `Point(1, 2)` of `val`s. */
    NEVER,
    /** The text is made of what the object holds at that time (a list, a class with a `var`, a type whose class is not known here), or making it may fail. */
    BY_WRITES,
    /** The `toString` of the program writes something itself (it counts its calls): its order matters to every read. */
    HAS_EFFECT;

    companion object {
        /** Library types whose text never changes, besides the primitives. */
        private val FIXED = setOf(
            "kotlin.String", "kotlin.CharSequence", "kotlin.Unit", "kotlin.Nothing", "kotlin.time.Duration", "kotlin.time.Instant", "kotlin.text.Regex",
            "kotlin.text.MatchResult", "kotlin.text.MatchGroup", "kotlin.reflect.KClass",
        )
        /** Library classes of `val`s only: their text changes as that of their parts. */
        private val VALUES = setOf("kotlin.Pair", "kotlin.Triple", "kotlin.collections.IndexedValue")
        private val GENERATED = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER)

        fun of(t: IrType): TextChange = of(t, emptySet())

        private fun of(t: IrType, seen: Set<IrClass>): TextChange {
            val c = t.classOrNull?.owner ?: return BY_WRITES // a type parameter
            val fq = c.kotlinFqName.asString()
            if (fq in FIXED || fq in gokotlin.backend.codegen.Operators.OWNERS || fq in gokotlin.backend.codegen.Operators.UNSIGNED) return NEVER
            if (inLibraryPackage(c)) {
                val parts = (t as? IrSimpleType)?.arguments.orEmpty().map { a -> (a as? IrTypeProjection)?.type?.let { of(it, seen) } ?: BY_WRITES }
                return maxOf(parts.maxOrNull() ?: NEVER, if (fq in VALUES) NEVER else BY_WRITES)
            }
            if (c in seen) return BY_WRITES
            val declared = c.functions.firstOrNull { it.name.asString() == "toString" && it.parameters.size == 1 } ?: return BY_WRITES
            val f = if (declared.isFakeOverride) declared.resolveFakeOverride() ?: return BY_WRITES else declared
            val exact = c.kind == ClassKind.OBJECT || c.kind == ClassKind.ENUM_CLASS || c.kind == ClassKind.ENUM_ENTRY || c.kind == ClassKind.CLASS && c.modality == Modality.FINAL
            val own = when {
                f.origin in GENERATED -> c.primaryConstructor?.parameters.orEmpty().maxOfOrNull { p ->
                    val property = c.declarations.firstOrNull { it is IrProperty && it.name == p.name } as? IrProperty
                    maxOf(of(p.type, seen + c), if (property?.isVar == false) NEVER else BY_WRITES)
                } ?: NEVER
                inLibraryPackage(f) -> if ((f.parent as? IrClass)?.kind == ClassKind.CLASS && f.name.asString() == "toString" && (f.parent as? IrClass)?.kotlinFqName?.asString().let { it == "kotlin.Any" || it == "kotlin.Enum" }) NEVER else BY_WRITES
                Writes(unknown = false).inFunction(f) -> HAS_EFFECT
                else -> if (CalleeEffects.ofExact(f) and (Effects.RUNS or Effects.SHARED or Effects.FAILS) == 0) NEVER else BY_WRITES
            }
            return if (exact) own else maxOf(own, BY_WRITES)
        }
    }
}

/** [Writes] of this function with unknown callees counted as writing: found true, or false when nothing was left open. Null: not asked yet. */
private var IrFunction.mayWrite: Boolean? by irAttribute(copyByDefault = false)

/**
 * P-692: do statements write something that an object made before them may hold: a property, an element, a list. A write of an object that the same statements made (the `result` of an inlined
 * `map`) is none, nor is a new value of a local variable (the object it held is as it was). A function that is not known (of an interface, a function value, of a Go package) counts as
 * [unknown]. `equals`, `hashCode` and a `toString` behind an interface are taken not to write.
 */
internal class Writes(private val unknown: Boolean) {
    private val visiting = HashSet<IrFunction>()
    private val starting = HashSet<IrClass>()

    fun inStatements(statements: List<IrStatement>): Boolean = Walk(null).also { w -> statements.forEach { it.accept(w, null) } }.found

    fun inFunction(f: IrFunction): Boolean {
        val body = f.body ?: return unknown
        if (unknown) f.mayWrite?.let { return it }
        if (!visiting.add(f)) return false // what a recursion writes, the function around it writes
        val found = Walk(f).also { body.accept(it, null) }.found
        // "no" is certain only when no function around this one is still open
        if (unknown && (found || visiting.size == 1 && starting.isEmpty())) f.mayWrite = found
        visiting -= f
        return found
    }

    /** The first use of the object or companion [c]: its initialisers and `init` blocks. */
    private fun starts(c: IrClass): Boolean {
        if (HeaderDeclarations.inHeader(c)) return unknown
        if (!starting.add(c)) return false
        val found = c.declarations.any { d ->
            when (d) {
                is IrConstructor -> inFunction(d)
                is IrProperty -> d.backingField?.initializer?.let { init -> Walk(null).also { init.accept(it, null) }.found } == true
                is IrAnonymousInitializer -> Walk(null).also { d.body.accept(it, null) }.found
                is IrSimpleFunction -> d.origin == GoktOrigins.INIT_BLOCK && inFunction(d)
                else -> false
            }
        }
        starting -= c
        return found
    }

    /** [statements] may write the list or map that the local [v] alone holds ([OwnLocals]): each read of [v] that is not known to leave it as it is counts, a copy into a temporary too. */
    fun of(v: IrValueSymbol, statements: List<IrStatement>): Boolean {
        val calls = Walk(null)
        var found = false
        val reads = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v) found = true }
            override fun visitStringConcatenation(expression: IrStringConcatenation) = expression.arguments.forEach { if ((it as? IrGetValue)?.symbol != v) it.accept(this, null) }
            override fun visitCall(expression: IrCall) {
                val reads = (expression.arguments.firstOrNull() as? IrGetValue)?.symbol == v && !calls.writes(expression)
                expression.arguments.forEachIndexed { i, a -> if (i > 0 || !reads) a?.accept(this, null) }
            }
        }
        statements.forEach { it.accept(reads, null) }
        return found
    }

    private inner class Walk(private val fn: IrFunction?) : IrVisitorVoid() {
        var found = false
        /** Locals that hold an object made here. Lookups only. */
        private val fresh = HashSet<IrValueSymbol>()

        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        // making a function or a class runs nothing
        override fun visitFunction(declaration: IrFunction) {}
        override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        override fun visitClass(declaration: IrClass) {}
        // but the function that an initializer was made into, `func() T { ... }()`, runs where it stands
        override fun visitBlock(expression: IrBlock) {
            super.visitBlock(expression)
            if (expression.origin == GoktOrigins.INIT_FUNC || expression.origin == GoktOrigins.ENTRY_ARGS || expression.origin == GoktOrigins.SELECT_ARGS)
                expression.statements.forEach { if (it is IrFunction) it.body?.accept(this, null) }
        }

        override fun visitVariable(declaration: IrVariable) {
            super.visitVariable(declaration)
            if (!declaration.isVar && isFresh(declaration.initializer)) fresh += declaration.symbol
        }

        override fun visitSetField(expression: IrSetField) {
            if (!isOwn(expression.receiver)) found = true else super.visitSetField(expression)
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue) {
            val c = expression.symbol.owner
            if (!inLibraryPackage(c) && !isInertObject(c) && starts(c)) found = true
        }

        override fun visitConstructorCall(expression: IrConstructorCall) { super.visitConstructorCall(expression); constructor(expression) }
        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { super.visitDelegatingConstructorCall(expression); constructor(expression) }
        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { super.visitEnumConstructorCall(expression); constructor(expression) }

        private fun constructor(e: IrFunctionAccessExpression) {
            val f = e.symbol.owner as? IrConstructor ?: return
            if (found) return
            if (if (inLibraryPackage(f)) lambdas(e) else inFunction(f)) found = true
        }

        override fun visitCall(expression: IrCall) {
            super.visitCall(expression)
            if (!found && writes(expression)) found = true
        }

        /** The call [c] itself; its arguments are visited. */
        fun writes(c: IrCall): Boolean {
            val f = c.symbol.owner
            if (GoSlices.marker(f) != null || Effects.isPtr(c)) return false
            val receiver = c.arguments.firstOrNull()
            when (val kind = Builtins.classify(f, c.arguments.size)) {
                is CalleeKind.Operator, is CalleeKind.Primitive, is CalleeKind.ArrayMember, CalleeKind.StringPlus -> return false
                CalleeKind.ArrayFactory -> return lambdas(c)
                is CalleeKind.ArrayOp -> return kind.op == "set" && !isOwn(receiver)
                is CalleeKind.PropertyRead -> return companionMayInit(kind.property) && (kind.property.parent as? IrClass)?.let(::starts) != false
                is CalleeKind.PropertyWrite -> return true
                CalleeKind.Invoke -> return unknown
                CalleeKind.LocalFunction -> return inFunction(f)
                is CalleeKind.GoIntrinsic -> return if (kind.spec.isTotal || kind.spec.isCallFree) false else if (!kind.spec.isStatement) library(c) else !isOwn(receiver) || lambdas(c)
                else -> {}
            }
            if (isFieldRead(f)) return false
            f.correspondingPropertySymbol?.owner?.let { p -> if (p.setter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && isOwn(receiver)) return false }
            if (inLibraryPackage(f)) return if (f.body != null && f.parent is IrPackageFragment) inFunction(f) else library(c)
            if (GoStub.ofFunction(f) != null || c.superQualifierSymbol != null) return unknown
            if (f.name.asString().let { it == "toString" || it == "equals" || it == "hashCode" }) return false
            return inFunction(exact(f) ?: return unknown)
        }

        /** A function of the stdlib writes what its declaration says that it may: a `MutableList`, a `StringBuilder`, an array when it gives nothing back (`sort`, `fill`). */
        private fun library(c: IrCall): Boolean {
            val f = c.symbol.owner
            for ((i, p) in f.parameters.withIndex()) {
                val a = c.arguments.getOrNull(i) ?: continue
                if (isOwn(a) || a is IrVararg || gokotlin.backend.codegen.FuncTypes.isFunctionType(a.type)) continue
                val fq = p.type.classOrNull?.owner?.kotlinFqName?.asString()
                if (fq != null && Builtins.isArrayClass(fq)) { if (f.returnType.isUnit()) return true }
                else if (fq in READ_ONLY || TextChange.of(p.type) == TextChange.NEVER || (fq == "kotlin.Any" && f.name.asString() != "synchronized")) continue
                else if (fq == null && TextChange.of(a.type) == TextChange.NEVER) continue // a value of a type parameter
                else return unknown || fq != null
            }
            return lambdas(c)
        }

        /** The function arguments of a call that runs them write something. */
        private fun lambdas(e: IrFunctionAccessExpression): Boolean =
            e.arguments.any { a -> if (a is IrFunctionExpression) inFunction(a.function) else a != null && unknown && gokotlin.backend.codegen.FuncTypes.isFunctionType(a.type) }

        /** The function that a call of [f] runs, when that is certain. */
        private fun exact(f: IrSimpleFunction): IrFunction? {
            val owner = f.parent as? IrClass ?: return f
            if (f.modality != Modality.FINAL && owner.kind != ClassKind.OBJECT && (owner.kind != ClassKind.CLASS || owner.modality != Modality.FINAL)) return null
            return if (f.isFakeOverride) f.resolveFakeOverride() else f
        }

        /** [e] is an object that these statements made, or, in a constructor or an `init` block, the one being made. */
        private fun isOwn(e: IrExpression?): Boolean = when (e) {
            is IrGetValue -> e.symbol in fresh || isBeingMade(e.symbol.owner)
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isOwn(e.argument)
            else -> isFresh(e)
        }

        private fun isBeingMade(d: IrValueDeclaration): Boolean = when {
            fn is IrConstructor -> d.origin == IrDeclarationOrigin.INSTANCE_RECEIVER
            fn == null || fn.origin != GoktOrigins.INIT_BLOCK -> false
            else -> d === fn.parameters.firstOrNull()
        }

        private fun isFresh(e: IrExpression?): Boolean = isNewObject(e, fresh)
    }

    private companion object {
        val READ_ONLY = setOf(
            "kotlin.collections.List", "kotlin.collections.Set", "kotlin.collections.Map", "kotlin.collections.Collection", "kotlin.collections.Iterable", "kotlin.collections.Map.Entry",
            "kotlin.Comparable", "kotlin.Comparator", "kotlin.Pair", "kotlin.Triple", "kotlin.collections.IndexedValue", "kotlin.Throwable", "kotlin.Number", "kotlin.enums.EnumEntries",
        )
    }
}

/** The library functions, besides `toList` and the other `to...`, whose result is a copy. */
private val COPIES = setOf("cloneForSort", "copyOf", "copyOfRange", "sliceArray", "sortedArray", "sorted", "sortedDescending", "sortedBy", "sortedByDescending", "sortedWith")

/** [e] makes an object that nobody else holds; [fresh]: the locals that hold such a one. */
private fun isNewObject(e: IrExpression?, fresh: Set<IrValueSymbol>): Boolean = when (e) {
    is IrConstructorCall -> true
    is IrGetValue -> e.symbol in fresh
    is IrCall -> isNewCollection(e)
    is IrContainerExpression -> isNewObject(e.statements.lastOrNull() as? IrExpression, fresh)
    is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isNewObject(e.argument, fresh)
    else -> false
}

/** `mutableListOf(1, 2)`, `arrayOf(x)`, `s.split(",")`: a library function that is given values only; `xs.toMutableList()`: one that copies what it is given. */
private fun isNewCollection(c: IrCall): Boolean {
    val f = c.symbol.owner
    if (Builtins.classify(f, c.arguments.size) is CalleeKind.ArrayFactory) return true
    if (!inLibraryPackage(f) || !(TypeMapper.isCollection(c.type) || c.type.fq()?.let(Builtins::isArrayClass) == true)) return false
    if (f.correspondingPropertySymbol != null && c.arguments.isEmpty()) return false // nothing says whose it is
    return c.arguments.all { it == null || it is IrVararg || TextChange.of(it.type) == TextChange.NEVER } ||
        f.parent is IrPackageFragment && f.name.asString().let { it in COPIES || it.startsWith("to") && it != "toCollection" }
}

/** `List<Int>`, `Map<String, Point>`: its text changes only when it is written itself, not through an element. */
private fun elementsStay(t: IrType): Boolean {
    val c = t.classOrNull?.owner ?: return false
    return inLibraryPackage(c) && (t as? IrSimpleType)?.arguments.orEmpty().all { a -> (a as? IrTypeProjection)?.type?.let { TextChange.of(it) } == TextChange.NEVER }
}

/** [e] is a new list, map or array of values that never change, which nobody else holds: its text can wait. */
internal fun isOwnValue(e: IrExpression): Boolean = (e is IrCall || e is IrTypeOperatorCall) && isNewObject(e, emptySet()) && elementsStay(e.type)

/**
 * P-692: the locals of [fn] that alone hold the list, map or array they were given (`val out = mutableListOf<String>()`, the `result` of an inlined `map`): a call elsewhere cannot change it.
 * To be made before a statement of [fn] moves. A local that is stored, passed on, returned or read in a lambda is none.
 */
internal class OwnLocals(fn: IrFunction) : IrVisitorVoid() {
    /** With the function that declares it. */
    private val held = HashMap<IrValueSymbol, IrFunction>()
    private val shared = HashSet<IrValueSymbol>()
    private var current = fn

    init { fn.body?.accept(this, null) }

    operator fun contains(v: IrValueSymbol): Boolean = v in held && v !in shared

    override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

    override fun visitFunction(declaration: IrFunction) {
        val outer = current
        current = declaration
        super.visitFunction(declaration)
        current = outer
    }

    override fun visitVariable(declaration: IrVariable) {
        if (!declaration.isVar && isNewObject(declaration.initializer, emptySet()) && elementsStay(declaration.type)) held[declaration.symbol] = current
        super.visitVariable(declaration)
    }

    // whatever reads it in a place that is not looked at below may keep it
    override fun visitGetValue(expression: IrGetValue) { shared += expression.symbol }

    override fun visitCall(expression: IrCall) {
        // a library function that gives back a value or a copy keeps nothing of its receiver
        val reads = inLibraryPackage(expression.symbol.owner) && (expression.type.isUnit() || TextChange.of(expression.type) == TextChange.NEVER || isNewCollection(expression))
        expression.arguments.forEachIndexed { i, a -> if (i == 0 && reads) read(a) else a?.accept(this, null) }
    }

    override fun visitStringConcatenation(expression: IrStringConcatenation) = expression.arguments.forEach(::read)

    /** [e] is read here and not kept: a local of the function that is being looked at stays its own, also as the value of an inlined body (`return@sortedBy result`). */
    private fun read(e: IrExpression?) {
        when {
            e is IrGetValue && held[e.symbol] === current -> {}
            e is IrContainerExpression -> {
                e.statements.dropLast(1).forEach { it.accept(this, null) }
                val last = e.statements.lastOrNull()
                if (last is IrReturn && e is IrReturnableBlock && last.returnTargetSymbol == e.symbol) read(last.value) else if (last is IrExpression) read(last) else last?.accept(this, null)
            }
            else -> e?.accept(this, null)
        }
    }
}
