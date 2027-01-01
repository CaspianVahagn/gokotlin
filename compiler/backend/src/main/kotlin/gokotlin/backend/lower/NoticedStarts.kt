package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktOrigins
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrThrow
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/*
 * P-886: an entry of an enum is a number and a value class is its value, so nothing of them can start their class by itself, and a check at every use would be a price for every enum with a lookup
 * table (`val byCode = entries.associateBy { it.code }`, a lazy companion by [companionRunsAtFirstUse]). So one more question is asked of their companions: can the program tell *when* it starts?
 * Only then an entry that is read ([EntryStarts]), `valueOf` and the constructor of the value class start it. Any other one starts where it is used, as before.
 */

/** P-886: the answer of [NoticedStarts] for the companion of an enum class or a value class; null for any other class. */
internal var IrClass.startIsNoticed: Boolean? by irAttribute(copyByDefault = true)

/** P-886: the role in the header of a library of a companion that starts at its first use, which nobody can tell ([startIsNoticed] is false). Headers of older compilers have none. */
internal const val QUIET_START_ROLE = "quiet"

/** P-886: the companion that the first entry or instance of the enum class or value class [c] starts, when the program can tell. */
internal fun noticedCompanion(c: IrClass): IrClass? {
    if (c.kind != ClassKind.ENUM_CLASS && !c.isValue || inLibraryPackage(c) || GoStub.isStubClass(c)) return null
    val comp = c.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass? ?: return null
    return comp.takeIf { if (HeaderDeclarations.inHeader(it)) HeaderDeclarations.recordedName(it, "clinit") != null && HeaderDeclarations.recordedName(it, QUIET_START_ROLE) == null else it.startIsNoticed == true }
}

/** P-886: the companion that a call of [f] starts after the arguments, in [f] itself: `valueOf` of an enum class and the constructor of a value class. */
internal fun companionStartedIn(f: IrFunction): IrClass? {
    val c = f.parent as? IrClass ?: return null
    val starts = if (f is IrConstructor) c.isValue else c.kind == ClassKind.ENUM_CLASS && f.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && f.name.asString() == "valueOf"
    return if (starts) noticedCompanion(c) else null
}

/**
 * P-886: can the program tell when the companion of a class starts? It prints, writes something that is not its own, may fail, or reads what may change until then. Not known counts as yes: that costs a
 * check at the uses of the class. Asked before every lowering, on what the program wrote: the functions of the library that are inlined later are looked into, with the lambdas that they get.
 */
internal class NoticedStarts {
    private val known = HashMap<IrClass, Boolean>()
    private val asked = LinkedHashSet<IrClass>()

    fun of(comp: IrClass): Boolean {
        known[comp]?.let { return it }
        if (HeaderDeclarations.inHeader(comp)) return HeaderDeclarations.recordedName(comp, "clinit") != null && HeaderDeclarations.recordedName(comp, QUIET_START_ROLE) == null
        if (!asked.add(comp)) return false // it has started already when its own code asks
        try {
            // what a superclass does is not looked at: an enum class and a value class have none
            val found = (comp.parent as? IrClass)?.let(::extendsClass) == true || comp.declarations.any { d ->
                when {
                    d is IrProperty && !d.isConst && !d.isFakeOverride -> d.backingField?.initializer?.let { Walk(comp).finds(it) } == true
                    d is IrAnonymousInitializer -> Walk(comp).finds(d.body)
                    d is IrSimpleFunction && d.origin == GoktOrigins.INIT_BLOCK -> d.body?.let { Walk(comp).finds(it) } == true
                    else -> false
                }
            }
            // of companions that start each other a "no" is only certain for the one that was asked first
            if (found || asked.size == 1) known[comp] = found
            return found
        } finally {
            asked -= comp
        }
    }

    private fun extendsClass(c: IrClass): Boolean = c.kind != ClassKind.ENUM_CLASS && c.superTypes.any { t -> t.classOrNull?.owner?.let { it.kind == ClassKind.CLASS && it.kotlinFqName.asString() != "kotlin.Any" } == true }

    private inner class Walk(private val comp: IrClass) : IrVisitorVoid() {
        private var found = false
        private val failures = InitialiserFailures(comp)
        private val visiting = HashSet<IrFunction>()
        /** Locals and parameters that hold an object made by this code. Lookups only. */
        private val fresh = HashSet<IrValueSymbol>()
        private val answers = CalleeAnswers()

        fun finds(e: IrElement): Boolean { e.accept(this, null); return found }

        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        override fun visitFunction(declaration: IrFunction) {} // runs where it is called
        override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        override fun visitClass(declaration: IrClass) {}
        override fun visitThrow(expression: IrThrow) { found = true }

        override fun visitVariable(declaration: IrVariable) {
            super.visitVariable(declaration)
            if (!declaration.isVar && isOwn(declaration.initializer)) fresh += declaration.symbol
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            if (expression.operator == IrTypeOperator.CAST && !TypeMapper.isAny(expression.typeOperand)) found = true else super.visitTypeOperator(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) { if (expression.arguments.all { failures.hasPlainText(it.type) }) super.visitStringConcatenation(expression) else found = true }

        override fun visitSetField(expression: IrSetField) { if (isOwn(expression.receiver) || expression.symbol.owner.parent === comp) super.visitSetField(expression) else found = true }

        override fun visitGetEnumValue(expression: IrGetEnumValue) = starts(expression.symbol.owner.parent as? IrClass)

        override fun visitGetObjectValue(expression: IrGetObjectValue) {
            val c = expression.symbol.owner
            if (c === comp || inLibraryPackage(c)) return
            if (c.isCompanion) { if (of(c)) found = true } else if (!isInertObject(c)) found = true
        }

        private fun starts(c: IrClass?) {
            val other = c?.declarations?.firstOrNull { it is IrClass && it.isCompanion } as IrClass? ?: return
            if (other !== comp && of(other)) found = true
        }

        override fun visitConstructorCall(expression: IrConstructorCall) {
            val c = expression.symbol.owner.parent as? IrClass
            if (c == null || isInertConstruction(expression, comp)) return
            if (inLibraryPackage(c)) {
                if (Builtins.isArrayClass(c.kotlinFqName.asString()) && !failures.isSize(expression.arguments.firstOrNull())) found = true else arguments(expression)
                return
            }
            // of the program: one that stores what it gets
            if (c !== comp.parent || !c.isValue) starts(c)
            if (!expression.symbol.owner.isPrimary || c.declarations.any { it is IrAnonymousInitializer } || extendsClass(c)) { found = true; return }
            for (d in c.declarations) if (d is IrProperty && !d.isFakeOverride) d.backingField?.initializer?.accept(this, null)
            arguments(expression)
        }

        override fun visitCall(expression: IrCall) {
            if (found || GoConstants.of(expression) != null) return
            val f = expression.symbol.owner
            val property = f.correspondingPropertySymbol?.owner
            val owner = f.parent as? IrClass
            val kind = Builtins.classify(f, expression.arguments.size)
            when {
                isEnumMember(f) -> if (owner?.kind == ClassKind.ENUM_CLASS) { if (f.name.asString() == "valueOf") found = true else if (f.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER) starts(owner) }
                GoStub.ofFunction(f) != null -> found = true
                expression.superQualifierSymbol != null -> found = true
                !inLibraryPackage(f) && property != null && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR -> property(property, f)
                !inLibraryPackage(f) -> body(CalleeEffects.target(f), expression)
                f.kotlinFqName.asString().let { it == "kotlin.io.println" || it == "kotlin.io.print" || it.startsWith("kotlin.random.") || it.startsWith("kotlin.time.TimeSource") || it.startsWith("kotlin.time.Clock") || it.startsWith("kotlinx.") } -> found = true
                isOwnInvoke(expression) -> {} // the lambda was looked at where it is given
                isLoopOverEntries(expression) -> {}
                f.parent !is IrClass && f.name.asString() in SCOPES && f.kotlinFqName.parent().asString() == "kotlin" -> return scoped(expression, isOwn(expression.arguments.firstOrNull()))
                f.parent !is IrClass && f.name.asString() in BUILDERS && f.parameters.size == 1 -> return scoped(expression, own = true)
                isHarmless(f, expression) -> {}
                kind !is CalleeKind.GoIntrinsic && f.body != null -> body(f, expression)
                failures.fails(expression) -> found = true
                ((kind as? CalleeKind.GoIntrinsic)?.spec?.isStatement == true || (kind as? CalleeKind.ArrayOp)?.op == "set") && !isOwn(expression.arguments.firstOrNull()) -> found = true
            }
            if (!found) arguments(expression)
        }

        /** The arguments of [e], and the functions among them when the call may run them. */
        private fun arguments(e: IrFunctionAccessExpression) {
            val keeps = TypeMapper.isLazy(e.type) || TypeMapper.isSequence(e.type) || FuncTypes.isFunctionType(e.type)
            for (a in e.arguments) when {
                a == null -> {}
                !FuncTypes.isFunctionType(a.type) -> a.accept(this, null)
                keeps -> {}
                a is IrFunctionExpression -> a.function.body?.accept(this, null)
                a is IrFunctionReference && a.arguments.all { it == null } -> reference(a.symbol.owner)
                a is IrPropertyReference && a.arguments.all { it == null } -> a.getter?.owner?.let(::reference) ?: run { found = true }
                !isGiven(a) -> found = true
            }
        }

        /** `x.apply { .. }`, `buildMap { .. }`: the lambda gets the receiver, which this code made when [own]. */
        private fun scoped(c: IrCall, own: Boolean) {
            val lambda = c.arguments.lastOrNull() as? IrFunctionExpression
            if (own) lambda?.function?.parameters?.firstOrNull()?.let { fresh += it.symbol }
            arguments(c)
        }

        /** `for (e in entries)`; a loop over a collection is known to [InitialiserFailures]. */
        private fun isLoopOverEntries(c: IrCall): Boolean = c.symbol.owner.name.asString() == "iterator" && c.arguments.singleOrNull()?.type?.classFqName?.asString() == "kotlin.enums.EnumEntries"

        /** Functions of the library that only an argument could make fail: the text or the order of the elements, a size, no element at all. */
        private fun isHarmless(f: IrSimpleFunction, c: IrCall): Boolean {
            if (f.parent is IrClass) return false
            val element = ((c.arguments.firstOrNull()?.type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type
            return when (f.kotlinFqName.asString()) {
                "kotlin.collections.joinToString" -> c.arguments.lastOrNull() is IrFunctionExpression || element != null && failures.hasPlainText(element)
                "kotlin.collections.sortedBy", "kotlin.collections.sortedByDescending" -> c.typeArguments.lastOrNull()?.let(::isPlainValue) == true
                "kotlin.collections.List", "kotlin.collections.MutableList", "kotlin.Array" -> failures.isSize(c.arguments.firstOrNull())
                "kotlin.collections.maxOf", "kotlin.collections.minOf", "kotlin.collections.maxBy", "kotlin.collections.minBy" -> c.typeArguments.lastOrNull()?.let(::isPlainValue) == true && isOwnEntries(c.arguments.firstOrNull())
                "kotlin.collections.first", "kotlin.collections.last" -> c.arguments.size == 1 && isOwnEntries(c.arguments.single())
                else -> false
            }
        }

        /** `entries` of the enum of this companion, which has one. */
        private fun isOwnEntries(e: IrExpression?): Boolean = e is IrCall && e.symbol.owner.let { it.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && it.parent === comp.parent && it.name.asString() != "valueOf" } &&
            (comp.parent as IrClass).declarations.any { it is IrEnumEntry }

        /** `associateBy(E::code)`: the function runs in the call. */
        private fun reference(f: IrFunction) {
            val property = (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner
            when {
                f is IrSimpleFunction && isEnumMember(f) && f.name.asString().let { it == "<get-name>" || it == "<get-ordinal>" } -> {}
                property != null && !inLibraryPackage(f) && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR -> property(property, f)
                else -> found = true
            }
        }

        private fun property(p: IrProperty, f: IrSimpleFunction) {
            val owner = p.parent as? IrClass
            when {
                p.isConst || owner === comp -> {}
                p.setter === f || p.isVar || p.isLateinit || p.isDelegated -> found = true
                owner == null -> if (!TextChange.isFixed(p.getter!!.returnType, answers)) found = true
                owner.isCompanion -> if (of(owner) || !TextChange.isFixed(p.getter!!.returnType, answers)) found = true
                owner.kind == ClassKind.OBJECT || owner.kind == ClassKind.INTERFACE || f.modality != Modality.FINAL && owner.modality != Modality.FINAL -> found = true
            }
        }

        private fun body(f: IrFunction?, call: IrFunctionAccessExpression) {
            val body = f?.body
            if (body == null || f is IrSimpleFunction && f.isSuspend) { found = true; return }
            f.parameters.forEachIndexed { i, p -> if (isOwn(call.arguments.getOrNull(i) ?: p.defaultValue?.expression)) fresh += p.symbol }
            if (!visiting.add(f)) return
            f.parameters.forEachIndexed { i, p -> if (call.arguments.getOrNull(i) == null) p.defaultValue?.accept(this, null) }
            body.accept(this, null)
        }

        /** `predicate(it)` in a function with a body that got `predicate`. */
        private fun isOwnInvoke(e: IrCall): Boolean = e.symbol.owner.name.asString() == "invoke" && FuncTypes.isFunctionType(e.arguments.firstOrNull()?.type ?: return false) && isGiven(e.arguments.first()!!)

        private fun isGiven(a: IrExpression): Boolean = (a as? IrGetValue)?.symbol?.owner.let { it is IrValueParameter && it.parent in visiting }

        private fun isOwn(e: IrExpression?): Boolean = when (e) {
            is IrGetValue -> e.symbol in fresh
            // the table of the companion itself, which its `init` block fills
            is IrCall if e.symbol.owner.let { it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && it.parent === comp } -> isNewObject(e.symbol.owner.correspondingPropertySymbol?.owner?.backingField?.initializer?.expression, emptySet(), answers)
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isOwn(e.argument)
            else -> isNewObject(e, fresh, answers)
        }

        private fun isEnumMember(f: IrSimpleFunction): Boolean = f.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER ||
            f.isFakeOverride && (f.parent as? IrClass)?.kind.let { it == ClassKind.ENUM_CLASS || it == ClassKind.ENUM_ENTRY } && f.name.asString() in setOf("<get-name>", "<get-ordinal>", "compareTo")
    }

    private companion object {
        val SCOPES = setOf("apply", "also", "let", "run", "with")
        val BUILDERS = setOf("buildMap", "buildList", "buildSet", "buildString")
    }
}
