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
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/*
 * P-692: Kotlin makes the text of each part of a string template (and of `s + x`) before it evaluates the next part. Go makes it in the expression, after the statements that a later part needs
 * (`xs = append(xs, 2)` of `"$xs ${xs.add(2)}"`). [TextChange] says of which types the text can become another one, [Writes] whether statements may do that, [MemberEffects] (P-693) what a
 * `toString`, `equals`, `hashCode` or `compareTo` of the program does behind a type that does not show its class.
 */

/** What can happen to the text of a value while it waits: see [of]. */
internal enum class TextChange {
    /** The text is always the same: a `String`, a number, an enum entry, `Point(1, 2)` of `val`s. */
    NEVER,
    /** The text is made of what the object holds at that time (a list, a class with a `var`, a type whose class is not known here), or making it may fail. */
    BY_WRITES,
    /** A `toString` of the program that may run here writes or prints something itself (it counts its calls): its order matters to every read. */
    HAS_EFFECT;

    companion object {
        /** Library types whose text never changes, besides the primitives. */
        private val FIXED = setOf(
            "kotlin.String", "kotlin.CharSequence", "kotlin.Unit", "kotlin.Nothing", "kotlin.time.Duration", "kotlin.time.Instant", "kotlin.text.Regex",
            "kotlin.text.MatchResult", "kotlin.text.MatchGroup", "kotlin.reflect.KClass",
        )
        /** Library classes of `val`s only: their text changes as that of their parts. */
        private val VALUES = setOf("kotlin.Pair", "kotlin.Triple", "kotlin.collections.IndexedValue")
        val GENERATED = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER)

        /** The text of a value of type [t], whose `toString` may be one that [members] knows to write. */
        fun of(t: IrType, members: MemberEffects): TextChange = if (members.ofText(t) and Writes.WRITES != 0) HAS_EFFECT else of(t, emptySet(), members.answers)

        /** The text of [t] never changes, whatever its `toString` does while it is made. */
        fun isFixed(t: IrType, answers: CalleeAnswers): Boolean = of(t, emptySet(), answers) == NEVER

        private fun of(t: IrType, seen: Set<IrClass>, answers: CalleeAnswers): TextChange {
            val c = t.classOrNull?.owner ?: return BY_WRITES // a type parameter
            val fq = c.kotlinFqName.asString()
            if (fq in FIXED || fq in gokotlin.backend.codegen.Operators.OWNERS || fq in gokotlin.backend.codegen.Operators.UNSIGNED) return NEVER
            if (inLibraryPackage(c)) {
                val parts = (t as? IrSimpleType)?.arguments.orEmpty().map { a -> (a as? IrTypeProjection)?.type?.let { of(it, seen, answers) } ?: BY_WRITES }
                return maxOf(parts.maxOrNull() ?: NEVER, if (fq in VALUES) NEVER else BY_WRITES)
            }
            // the text of a Go value is what its `String()` or `fmt` reads of it; a defined number or string is the value itself
            if (GoStub.isStubClass(c)) return if (GoStub.isValue(c) && !GoStub.isContainer(c)) NEVER else BY_WRITES
            if (c in seen || MemberEffects.goText(c) != null) return BY_WRITES
            val declared = c.functions.firstOrNull { it.name.asString() == "toString" && it.parameters.size == 1 } ?: return BY_WRITES
            val f = if (declared.isFakeOverride) declared.resolveFakeOverride() ?: return BY_WRITES else declared
            val exact = c.kind == ClassKind.OBJECT || c.kind == ClassKind.ENUM_CLASS || c.kind == ClassKind.ENUM_ENTRY || c.kind == ClassKind.CLASS && c.modality == Modality.FINAL
            val own = when {
                f.origin in GENERATED -> c.primaryConstructor?.parameters.orEmpty().maxOfOrNull { p ->
                    val property = c.declarations.firstOrNull { it is IrProperty && it.name == p.name } as? IrProperty
                    maxOf(of(p.type, seen + c, answers), if (property?.isVar == false) NEVER else BY_WRITES)
                } ?: NEVER
                inLibraryPackage(f) -> if ((f.parent as? IrClass)?.kind == ClassKind.CLASS && f.name.asString() == "toString" && (f.parent as? IrClass)?.kotlinFqName?.asString().let { it == "kotlin.Any" || it == "kotlin.Enum" }) NEVER else BY_WRITES
                else -> if (CalleeEffects.ofExact(f, answers) and (Effects.RUNS or Effects.SHARED or Effects.FAILS) == 0) NEVER else BY_WRITES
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
 * [unknown]. What `equals`, `hashCode`, `compareTo` and a `toString` do is asked of [members], also where the library calls them (`a in xs`, `"$x"`, `xs.sorted()`).
 *
 * P-693: [wanted] may ask for more: [WRITES] with [prints] also for output, [FAILS] for what may throw, or leave the statements (`return`), [LOCALS] for what a `toString` reads of the variables of
 * the function around its object, [ASSIGNS] for statements that assign one. [callees] knows the bodies behind an open member and a function value; without it they are unknown.
 *
 * P-887: [inlined] knows what the inliners leave until [ReturnableBlocks] and [ForLoopsLowering]: the `return` of an inlined function, and a `for` over a library value (`xs.map { it + 1 }`).
 */
internal class Writes(
    private val unknown: Boolean, private val members: MemberEffects, private val wanted: Int = WRITES, private val prints: Boolean = false, private val callees: MemberEffects.Callees? = null,
    private val inlined: Boolean = false,
) {
    private val visiting = HashSet<Pair<IrFunction, Set<Int>>>()
    private val starting = HashSet<IrClass>()
    /** The answers for [WRITES] alone are kept on the functions; any other question walks each function once and adds up what it finds. */
    private val kept = unknown && wanted == WRITES && !prints
    /** The locals that the walked code declares. Lookups only. */
    private val declared = HashSet<IrValueSymbol>()
    /** The locals and parameters that hold an object which the walked code made, for a question that is not [kept] ([Walk.fresh]). Lookups only. */
    private val made = HashSet<IrValueSymbol>()

    fun inStatements(statements: List<IrStatement>): Boolean = bitsOf(statements) != 0

    /** What [statements] do, of what is [wanted]. */
    fun bitsOf(statements: List<IrStatement>): Int = Walk(null).also { w -> statements.forEach { it.accept(w, null) } }.found

    /** [own]: the parameters, by index, that the call gives an object which the walked code made (`render(sb)` with the `StringBuilder` of a `toString`). */
    fun inFunction(f: IrFunction, own: Set<Int> = emptySet()): Int {
        val body = f.body ?: return if (unknown) wanted else 0
        if (kept) f.mayWrite?.let { return if (it) WRITES else 0 }
        val visit = f to own
        if (!visiting.add(visit)) return 0 // what a recursion writes, the function around it writes
        // a recursion may come with other arguments
        val outer = f.parameters.filter { it.symbol in made }
        f.parameters.forEachIndexed { i, p -> if (i in own) made += p.symbol else made -= p.symbol }
        val found = Walk(f).also { body.accept(it, null) }.found
        f.parameters.forEach { made -= it.symbol }
        outer.forEach { made += it.symbol }
        if (kept) {
            // "no" is certain only when no function around this one is still open
            if (found != 0 || visiting.size == 1 && starting.isEmpty()) f.mayWrite = found != 0
            visiting -= visit
        }
        return found
    }

    /** P-884: what the start of the companion [c] does, of what is [wanted]. */
    fun ofStart(c: IrClass): Int = starts(c)

    /** The first use of the object or companion [c]: its initialisers and `init` blocks. */
    private fun starts(c: IrClass): Int {
        if (HeaderDeclarations.inHeader(c)) return if (unknown) wanted else 0
        if (!starting.add(c)) return 0
        var found = (if (c.isCompanion) startedSuperclass(c.parent as? IrClass) else null)?.let(::starts) ?: 0 // P-880
        for (d in c.declarations) found = found or when (d) {
            is IrConstructor -> inFunction(d)
            is IrProperty -> d.backingField?.initializer?.let { init -> Walk(null).also { init.accept(it, null) }.found } ?: 0
            is IrAnonymousInitializer -> Walk(null).also { d.body.accept(it, null) }.found
            is IrSimpleFunction -> if (d.origin == GoktOrigins.INIT_BLOCK) inFunction(d) else 0
            else -> 0
        }
        if (kept) starting -= c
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
                val reads = (expression.arguments.firstOrNull() as? IrGetValue)?.symbol == v && calls.writes(expression) == 0
                expression.arguments.forEachIndexed { i, a -> if (i > 0 || !reads) a?.accept(this, null) }
            }
        }
        statements.forEach { it.accept(reads, null) }
        return found
    }

    private inner class Walk(private val fn: IrFunction?) : IrVisitorVoid() {
        /** The bits of [wanted] seen so far. */
        var found = 0
            private set
        /** Locals that hold an object made here. Lookups only. */
        private val fresh = if (kept) HashSet() else made
        /** The loops of these statements: a `break` of another one leaves them ([FAILS]). Lookups only. */
        private val loops = HashSet<IrLoop>()
        /** The inlined functions among these statements, whose `return` stays in them ([inlined]). Lookups only. */
        private val blocks = HashSet<IrReturnTargetSymbol>()
        /** More than 0 in a function, whose `return` stays in it. */
        private var inside = if (fn == null) 0 else 1

        private fun add(bits: Int) { found = found or (bits and wanted) }
        private fun wants(bit: Int): Boolean = wanted and bit != 0

        override fun visitElement(element: IrElement) { if (found != wanted) element.acceptChildren(this, null) }
        // making a function or a class runs nothing
        override fun visitFunction(declaration: IrFunction) {}
        override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        override fun visitClass(declaration: IrClass) {}
        // but the function that an initializer was made into, `func() T { ... }()`, runs where it stands
        override fun visitBlock(expression: IrBlock) {
            super.visitBlock(expression)
            if (expression.origin == GoktOrigins.INIT_FUNC || expression.origin == GoktOrigins.ENTRY_ARGS || expression.origin == GoktOrigins.SELECT_ARGS)
                expression.statements.forEach { if (it is IrFunction) { inside++; it.body?.accept(this, null); inside-- } }
        }

        override fun visitVariable(declaration: IrVariable) {
            declared += declaration.symbol
            super.visitVariable(declaration)
            if (!declaration.isVar && isFresh(declaration.initializer)) fresh += declaration.symbol
        }

        override fun visitGetValue(expression: IrGetValue) {
            val v = expression.symbol.owner
            if (fn != null && wants(LOCALS) && v is IrVariable && v.isVar && v.capturedByObject == true && v.symbol !in declared) add(LOCALS)
        }

        override fun visitSetValue(expression: IrSetValue) {
            super.visitSetValue(expression)
            if (expression.symbol in declared) return
            // the variable of an object expression's function, which its `toString` reads or writes; for the statements that a failure may skip, any variable that lives on
            if (expression.symbol.owner.capturedByObject == true || wants(FAILS) && expression.symbol.owner is IrVariable) add(WRITES)
            add(ASSIGNS)
        }

        override fun visitSetField(expression: IrSetField) {
            if (!isOwn(expression.receiver)) add(WRITES)
            super.visitSetField(expression)
        }

        override fun visitThrow(expression: IrThrow) { super.visitThrow(expression); add(FAILS) }
        override fun visitReturn(expression: IrReturn) { super.visitReturn(expression); if (inside == 0 && expression.returnTargetSymbol !in blocks) add(FAILS) }
        override fun visitReturnableBlock(expression: IrReturnableBlock) { if (inlined) blocks += expression.symbol; super.visitReturnableBlock(expression) }
        override fun visitLoop(loop: IrLoop) { loops += loop; super.visitLoop(loop) }
        override fun visitBreakContinue(jump: IrBreakContinue) { if (inside == 0 && jump.loop !in loops) add(FAILS) }
        override fun visitTry(aTry: IrTry) {
            // what a `catch` of every exception catches does not leave the `try`; a function called there may fail elsewhere
            if (wants(FAILS) && aTry.catches.any { c -> c.catchParameter.type.fq().let { it == "kotlin.Throwable" || it == "kotlin.Exception" } }) {
                val failed = found and FAILS
                val before = HashSet(visiting)
                aTry.tryResult.accept(this, null)
                found = found and FAILS.inv() or failed
                visiting.retainAll(before)
            } else aTry.tryResult.accept(this, null)
            aTry.catches.forEach { it.accept(this, null) }
            aTry.finallyExpression?.accept(this, null)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            super.visitTypeOperator(expression)
            if (expression.operator == IrTypeOperator.CAST) add(FAILS)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            super.visitStringConcatenation(expression)
            expression.arguments.forEach { add(members.ofText(it.type)) }
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue) {
            val c = expression.symbol.owner
            if (!inLibraryPackage(c) && !isInertObject(c)) add(starts(c))
        }

        override fun visitConstructorCall(expression: IrConstructorCall) {
            super.visitConstructorCall(expression)
            constructor(expression)
            // P-884: the first instance starts the class
            (expression.symbol.owner.parent as? IrClass)?.let(members.answers::startedBy)?.let { add(starts(it)) }
        }
        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { super.visitDelegatingConstructorCall(expression); constructor(expression) }
        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { super.visitEnumConstructorCall(expression); constructor(expression) }

        private fun constructor(e: IrFunctionAccessExpression) {
            val f = e.symbol.owner as? IrConstructor ?: return
            if (found == wanted) return
            add(if (inLibraryPackage(f)) lambdas(e) or membersOf(e) else inFunction(f, given(e)))
        }

        /** P-887: [c] is part of a `for` over a list, a set, a map, an array, a text or a range, which runs no code of the program ([inlined]). */
        private fun isPlainStep(c: IrCall): Boolean = inlined && when (c.origin) {
            IrStatementOrigin.FOR_LOOP_ITERATOR -> isWalked(c.arguments.firstOrNull())
            IrStatementOrigin.FOR_LOOP_HAS_NEXT, IrStatementOrigin.FOR_LOOP_NEXT ->
                (((c.arguments.firstOrNull() as? IrGetValue)?.symbol?.owner as? IrVariable)?.initializer as? IrCall)?.let { it.origin == IrStatementOrigin.FOR_LOOP_ITERATOR && isWalked(it.arguments.firstOrNull()) } == true
            else -> false
        }

        /** The value behind the temporaries of an inlined function: its parameter may have a wider type, such as `Iterable`, that a class of the program implements too. */
        private fun isWalked(e: IrExpression?): Boolean = when (e) {
            null -> false
            is IrTypeOperatorCall if e.operator == IrTypeOperator.IMPLICIT_CAST -> isWalked(e.argument)
            is IrGetValue if e.symbol.owner.let { it is IrVariable && !it.isVar && it.initializer != null } -> isWalked((e.symbol.owner as IrVariable).initializer)
            else -> e.type.fq().let { it != null && (it in WALKED || it.startsWith("kotlin.ranges.") || Builtins.isArrayClass(it)) }
        }

        override fun visitCall(expression: IrCall) {
            super.visitCall(expression)
            if (found == wanted || isPlainStep(expression)) return
            if (wants(FAILS) && mayFail(expression)) add(FAILS)
            companionStartedIn(expression.symbol.owner)?.let { add(starts(it)) } // P-886: `E.valueOf("A")`
            add(writes(expression))
        }

        /** The arguments of [e] that are objects made here. */
        private fun given(e: IrFunctionAccessExpression): Set<Int> = if (kept) emptySet() else e.arguments.indices.filterTo(HashSet()) { i -> e.arguments[i]?.let(::isOwn) == true }

        /** What the call [c] itself does, of what is [wanted]; its arguments are visited. */
        fun writes(c: IrCall): Int = effects(c) and wanted

        private fun effects(c: IrCall): Int {
            val f = c.symbol.owner
            if (GoSlices.marker(f) != null || Effects.isPtr(c)) return 0
            val receiver = c.arguments.firstOrNull()
            when (val kind = Builtins.classify(f, c.arguments.size)) {
                is CalleeKind.Operator -> return if (isUserEquals(c)) c.arguments.fold(0) { b, a -> b or members.ofComparison(a!!.type) } else 0
                CalleeKind.StringPlus -> return members.ofText(c.arguments[1]?.type ?: return 0)
                is CalleeKind.Primitive, is CalleeKind.ArrayMember -> return 0
                CalleeKind.ArrayFactory -> return lambdas(c)
                is CalleeKind.ArrayOp -> return if (kind.op == "set" && !isOwn(receiver)) WRITES else 0
                is CalleeKind.PropertyRead -> return if (companionMayInit(kind.property)) (kind.property.parent as? IrClass)?.let(::starts) ?: wanted else 0
                is CalleeKind.PropertyWrite -> return WRITES
                CalleeKind.Invoke -> return if (unknown) wanted else LOCALS or values(c.arguments.size - 1, c.type)
                CalleeKind.LocalFunction -> return inFunction(f, given(c))
                is CalleeKind.GoIntrinsic -> return when {
                    kind.spec.isCallFree -> 0
                    kind.spec.isTotal -> membersOf(c)
                    !kind.spec.isStatement -> library(c)
                    else -> (if (!isOwn(receiver)) WRITES else lambdas(c)) or membersOf(c)
                }
                else -> {}
            }
            if (isFieldRead(f)) return 0
            f.correspondingPropertySymbol?.owner?.let { p -> if (p.setter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && isOwn(receiver)) return 0 }
            if (inLibraryPackage(f)) return if (f.body != null && f.parent is IrPackageFragment) inFunction(f, given(c)) or membersOf(c) else library(c)
            GoStub.ofFunction(f)?.let { return if (unknown) wanted else goFunction(f, it, receiver) }
            if (c.superQualifierSymbol != null) return if (unknown) wanted else (if (f.isFakeOverride) f.resolveFakeOverride() else f)?.let { inFunction(it, given(c)) } ?: 0
            if (f.name.asString() == "toString") return members.ofText(receiver?.type ?: return 0)
            if (f.name.asString().let { it == "equals" || it == "hashCode" }) return members.ofComparison(receiver?.type ?: return 0)
            exact(f)?.let { return inFunction(it, given(c)) }
            if (unknown) return wanted
            // P-693: every body of the program that the call may run
            var bits = 0
            for (g in callees?.of(f).orEmpty()) bits = bits or inFunction(g, given(c))
            return if ((f.parent as? IrClass)?.isFun == true) bits or LOCALS or values(f.parameters.size - 1, f.returnType) else bits
        }

        /** The function values of the program that a call with [arity] arguments and the result [type] may run. */
        private fun values(arity: Int, type: IrType): Int = callees?.values(arity, type).orEmpty().fold(0) { b, g -> b or inFunction(g) }

        /**
         * What a function of a Go package does as far as its declaration tells: one that gives nothing back is there for its effect (but a lock), and so is `fmt.Println`; a method of a pointer that is
         * given something may write what it points to (`buf.writeString(s)`).
         */
        private fun goFunction(f: IrSimpleFunction, stub: GoStub, receiver: IrExpression?): Int {
            val pkg = GoStub.packageOf(f)
            val writes = when {
                pkg == "sync" && stub.name in LOCKS -> false
                pkg == "fmt" && (stub.name.startsWith("Print") || stub.name.startsWith("Fprint")) -> true
                stub.recv == "pointer" || stub.recv == "interface" -> (f.returnType.isUnit() || f.parameters.size > 1) && !isOwn(receiver)
                else -> f.returnType.isUnit()
            }
            return (if (writes) WRITES else 0) or if (stub.error) FAILS else 0
        }

        /** A function of the stdlib writes what its declaration says that it may: a `MutableList`, a `StringBuilder`, an array when it gives nothing back (`sort`, `fill`). */
        private fun library(c: IrCall): Int {
            val f = c.symbol.owner
            if (prints && f.kotlinFqName.asString().let { it == "kotlin.io.println" || it == "kotlin.io.print" }) return WRITES or membersOf(c)
            for ((i, p) in f.parameters.withIndex()) {
                val a = c.arguments.getOrNull(i) ?: continue
                if (isOwn(a) || a is IrVararg || gokotlin.backend.codegen.FuncTypes.isFunctionType(a.type)) continue
                val fq = p.type.classOrNull?.owner?.kotlinFqName?.asString()
                if (fq != null && Builtins.isArrayClass(fq)) { if (f.returnType.isUnit()) return WRITES or membersOf(c) }
                else if (fq in READ_ONLY || TextChange.isFixed(p.type, members.answers) || (fq == "kotlin.Any" && f.name.asString() != "synchronized")) continue
                else if (fq == null && TextChange.isFixed(a.type, members.answers)) continue // a value of a type parameter
                else if (unknown || fq != null) return WRITES or membersOf(c)
                else return membersOf(c)
            }
            return lambdas(c) or membersOf(c)
        }

        /** P-693: the `toString`, `equals`, ... of the program that a function of the library may call on what it is given (`xs.sorted()`, `a in xs`, `xs.joinToString()`); a property calls none. */
        private fun membersOf(e: IrFunctionAccessExpression): Int {
            if (members.isEmpty || (e.symbol.owner as? IrSimpleFunction)?.correspondingPropertySymbol != null) return 0
            return e.arguments.fold(0) { b, a -> if (a == null || gokotlin.backend.codegen.FuncTypes.isFunctionType(a.type)) b else b or members.ofText(a.type) or members.ofComparison(a.type) }
        }

        /** The function arguments of a call that runs them write something. */
        private fun lambdas(e: IrFunctionAccessExpression): Int = e.arguments.fold(0) { b, a ->
            b or when {
                a is IrFunctionExpression -> inFunction(a.function)
                a == null || !gokotlin.backend.codegen.FuncTypes.isFunctionType(a.type) -> 0
                unknown -> wanted
                else -> LOCALS or ((a.type as? IrSimpleType)?.arguments?.let { args -> (args.lastOrNull() as? IrTypeProjection)?.type?.let { values(args.size - 1, it) } } ?: 0)
            }
        }

        /** The call [c] itself may throw, as far as its form shows: `x!!`, `xs[i]`, `a / b`, `error("...")`, a `lateinit` read. */
        private fun mayFail(c: IrCall): Boolean {
            val f = c.symbol.owner
            if (c.type.isNothing() || Builtins.isElementRead(c) || f.correspondingPropertySymbol?.owner?.isLateinit == true) return true
            if (f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir") return true
            return when (val kind = Builtins.classify(f, c.arguments.size)) {
                is CalleeKind.ArrayOp -> kind.op != "size"
                is CalleeKind.Primitive -> (kind.name == "div" || kind.name == "rem") && c.type.fq().let { it != "kotlin.Double" && it != "kotlin.Float" } &&
                    gokotlin.backend.GoConstants.of(c.arguments.getOrNull(1)).let { it == null || it.isZero }
                else -> false
            }
        }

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

        private fun isFresh(e: IrExpression?): Boolean = isNewObject(e, fresh, members.answers)
    }

    companion object {
        /** Writes something that an object may hold (or prints, when asked for). */
        const val WRITES = 1
        /** May throw; for statements also: may leave them by a jump. */
        const val FAILS = 2
        /** Of a `toString`: what it gives may depend on a `var` of the function around an object, or around a lambda that it calls. */
        const val LOCALS = 4
        /** Of statements: they assign a local that they do not declare. */
        const val ASSIGNS = 8

        private val LOCKS = setOf("Lock", "Unlock", "RLock", "RUnlock", "TryLock", "TryRLock")
        private val WALKED = setOf("kotlin.String", "kotlin.collections.List", "kotlin.collections.MutableList", "kotlin.collections.Set", "kotlin.collections.MutableSet", "kotlin.collections.Map", "kotlin.collections.MutableMap")
        private val READ_ONLY = setOf(
            "kotlin.collections.List", "kotlin.collections.Set", "kotlin.collections.Map", "kotlin.collections.Collection", "kotlin.collections.Iterable", "kotlin.collections.Map.Entry", "kotlin.collections.EntrySet",
            "kotlin.Comparable", "kotlin.Comparator", "kotlin.Pair", "kotlin.Triple", "kotlin.collections.IndexedValue", "kotlin.Throwable", "kotlin.Number", "kotlin.enums.EnumEntries",
            "kotlinx.coroutines.channels.ChannelResult", // P-825: has a text of its own, and nothing writes to it
        )
    }
}

/** The library functions, besides `toList` and the other `to...`, whose result is a copy. */
private val COPIES = setOf("cloneForSort", "copyOf", "copyOfRange", "sliceArray", "sortedArray", "sorted", "sortedDescending", "sortedBy", "sortedByDescending", "sortedWith")

/** [e] makes an object that nobody else holds; [fresh]: the locals that hold such a one. */
internal fun isNewObject(e: IrExpression?, fresh: Set<IrValueSymbol>, answers: CalleeAnswers): Boolean = when (e) {
    is IrConstructorCall -> true
    is IrGetValue -> e.symbol in fresh
    is IrCall -> isNewCollection(e, answers)
    is IrContainerExpression -> isNewObject(e.statements.lastOrNull() as? IrExpression, fresh, answers)
    is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isNewObject(e.argument, fresh, answers)
    else -> false
}

/** `mutableListOf(1, 2)`, `arrayOf(x)`, `s.split(",")`: a library function that is given values only; `xs.toMutableList()`: one that copies what it is given. */
private fun isNewCollection(c: IrCall, answers: CalleeAnswers): Boolean {
    val f = c.symbol.owner
    if (Builtins.classify(f, c.arguments.size) is CalleeKind.ArrayFactory) return true
    if (!inLibraryPackage(f) || !(TypeMapper.isCollection(c.type) || c.type.fq()?.let(Builtins::isArrayClass) == true)) return false
    if (f.correspondingPropertySymbol != null && c.arguments.isEmpty()) return false // nothing says whose it is
    return c.arguments.all { it == null || it is IrVararg || TextChange.isFixed(it.type, answers) } ||
        f.parent is IrPackageFragment && f.name.asString().let { it in COPIES || it.startsWith("to") && it != "toCollection" }
}

/** `List<Int>`, `Map<String, Point>`: its text changes only when it is written itself, not through an element. */
private fun elementsStay(t: IrType, answers: CalleeAnswers): Boolean {
    val c = t.classOrNull?.owner ?: return false
    return inLibraryPackage(c) && (t as? IrSimpleType)?.arguments.orEmpty().all { a -> (a as? IrTypeProjection)?.type?.let { TextChange.isFixed(it, answers) } == true }
}

/** [e] is a new list, map or array of values that never change, which nobody else holds: its text can wait. */
internal fun isOwnValue(e: IrExpression, answers: CalleeAnswers): Boolean = (e is IrCall || e is IrTypeOperatorCall) && isNewObject(e, emptySet(), answers) && elementsStay(e.type, answers)

/**
 * P-692: the locals of [fn] that alone hold the list, map or array they were given (`val out = mutableListOf<String>()`, the `result` of an inlined `map`): a call elsewhere cannot change it.
 * To be made before a statement of [fn] moves. A local that is stored, passed on, returned or read in a lambda is none.
 */
internal class OwnLocals(fn: IrFunction, private val answers: CalleeAnswers) : IrVisitorVoid() {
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
        if (!declaration.isVar && isNewObject(declaration.initializer, emptySet(), answers) && elementsStay(declaration.type, answers)) held[declaration.symbol] = current
        super.visitVariable(declaration)
    }

    // whatever reads it in a place that is not looked at below may keep it
    override fun visitGetValue(expression: IrGetValue) { shared += expression.symbol }

    override fun visitCall(expression: IrCall) {
        // a library function that gives back a value or a copy keeps nothing of its receiver
        val reads = inLibraryPackage(expression.symbol.owner) && (expression.type.isUnit() || TextChange.isFixed(expression.type, answers) || isNewCollection(expression, answers))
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
