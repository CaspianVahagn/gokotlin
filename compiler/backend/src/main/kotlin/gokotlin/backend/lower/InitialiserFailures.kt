package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.IntrinsicSpec
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-875: may the evaluation of an initialiser throw, or run code that is not known here? Then it has to run when Kotlin runs it, at the first use of the class, where a `catch` of the
 * program sees it ([companionRunsAtFirstUse]). The answer is no only for what is known to be harmless: constants, arithmetic but a division by something else than a constant, collections,
 * strings and the objects of `rt` that are only made ([IntrinsicSpec.neverFails]). Making a function value runs nothing; a function that is given to a call is taken to run in it.
 *
 * Asked after the inliners: the body of `error("no")` or `xs.map { .. }` stands in the initialiser.
 *
 * [program] (P-887): the functions of the program are looked into, for the arguments of a call behind the start of [comp] ([ConstructorStarts]); one that is not known may fail. Without it the caller has asked
 * before whether any is called.
 */
internal class InitialiserFailures(private val comp: IrClass? = null, private val program: Boolean = false) {
    private var found = false
    /** Library functions with a body that are being looked at, and all of the program that were: a recursion adds nothing. Lookups only. */
    private val visiting = HashSet<IrFunction>()

    fun mayFail(initialiser: IrElement): Boolean {
        found = false
        initialiser.accept(walk, null)
        return found
    }

    private val walk = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
        override fun visitThrow(expression: IrThrow) { found = true }
        override fun visitFunctionExpression(expression: IrFunctionExpression) {} // runs where it is called
        override fun visitClass(declaration: IrClass) {}

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            if (expression.operator == IrTypeOperator.CAST && !TypeMapper.isAny(expression.typeOperand)) found = true else super.visitTypeOperator(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            for (a in expression.arguments) if (!hasPlainText(a.type)) { if (program) text(a.type) else found = true }
            if (!found) super.visitStringConcatenation(expression)
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue) { if (!isInertObject(expression.symbol.owner) && !(program && expression.symbol.owner === comp)) found = true }

        override fun visitConstructorCall(expression: IrConstructorCall) {
            val c = expression.symbol.owner.parent as? IrClass
            if (comp != null && isInertConstruction(expression, comp)) return
            val sized = c != null && Builtins.isArrayClass(c.kotlinFqName.asString()) // `IntArray(n)`, `Array(n) { .. }`
            if (sized && !isKnownSize(expression.arguments.firstOrNull())) { found = true; return }
            functions(expression)
            super.visitConstructorCall(expression)
            if (program && c != null && !inLibraryPackage(c)) body(expression)
        }

        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) {
            super.visitDelegatingConstructorCall(expression)
            if (program && !inLibraryPackage(expression.symbol.owner)) body(expression)
        }

        override fun visitCall(expression: IrCall) {
            if (GoConstants.of(expression) != null) return
            val f = expression.symbol.owner
            if (program && !inLibraryPackage(f) && GoStub.ofFunction(f) == null && Builtins.intrinsic(f) == null) {
                if (isFieldRead(f)) { if ((if (f.isFakeOverride) f.resolveFakeOverride() else f)?.correspondingPropertySymbol?.owner?.isLateinit != false) found = true }
                else if (expression.superQualifierSymbol != null) found = true
                else body(expression)
                super.visitCall(expression)
                return
            }
            if (fails(expression)) { found = true; return }
            functions(expression)
            super.visitCall(expression)
        }

        /** The function of the program that [e] runs, with the defaults of what it is not given. */
        private fun body(e: IrFunctionAccessExpression) {
            val f = CalleeEffects.target(e.symbol.owner)
            val body = f?.body
            if (body == null || f is IrSimpleFunction && f.isSuspend) { found = true; return }
            e.arguments.forEachIndexed { i, a -> if (a == null) e.symbol.owner.parameters.getOrNull(i)?.defaultValue?.accept(this, null) }
            if (!found && visiting.add(f)) body.accept(this, null)
        }

        /** The text of a value of a class of the program: its `toString`, when that is certain. */
        private fun text(t: IrType) {
            val c = t.classOrNull?.owner
            if (c == null || inLibraryPackage(c) || c.modality != Modality.FINAL || GoStub.isStubClass(c)) { found = true; return }
            val f = c.declarations.firstNotNullOfOrNull { d -> (d as? IrSimpleFunction)?.takeIf { it.name.asString() == "toString" && it.parameters.size == 1 } }
            val own = (if (f?.isFakeOverride == true) f.resolveFakeOverride() else f)?.takeIf { (it.parent as? IrClass)?.kotlinFqName?.asString() != "kotlin.Any" } ?: return
            val body = own.body
            if (body == null) found = true else if (visiting.add(own)) body.accept(this, null)
        }

        /** The functions that [e] is given may run in it: a literal is looked at, any other is not known. */
        private fun functions(e: IrFunctionAccessExpression) {
            val stores = TypeMapper.isLazy(e.type) || TypeMapper.isSequence(e.type) || FuncTypes.isFunctionType(e.type)
            if (!stores) for (a in e.arguments) when {
                a == null || !FuncTypes.isFunctionType(a.type) -> {}
                a is IrFunctionExpression -> a.function.body?.accept(this, null)
                else -> found = true
            }
        }
    }

    fun fails(c: IrCall): Boolean {
        val f = c.symbol.owner
        if (GoSlices.marker(f) != null) return false
        if (f.name.asString() in LOOP_MARKERS) return false
        when (c.origin) {
            IrStatementOrigin.FOR_LOOP_ITERATOR -> return !walksLibraryValue(c.arguments.firstOrNull()?.type)
            IrStatementOrigin.FOR_LOOP_HAS_NEXT, IrStatementOrigin.FOR_LOOP_NEXT -> return false
            else -> if (isRange(c.type) && f.name.asString().removeSurrounding("<get-", ">") in RANGE_FUNCTIONS) return false
        }
        return when (val kind = Builtins.classify(f, c.arguments.size)) {
            is CalleeKind.GoIntrinsic -> intrinsicFails(c, f.name.asString(), kind.spec)
            is CalleeKind.Operator -> isUserEquals(c)
            is CalleeKind.Primitive -> (kind.name == "div" || kind.name == "rem") && !isFloat(c.type) && (c.arguments.getOrNull(1) as? IrConst)?.value.let { it !is Number || it.toLong() == 0L }
            CalleeKind.StringPlus -> c.arguments.getOrNull(1)?.let { !hasPlainText(it.type) } != false
            is CalleeKind.ArrayOp -> kind.op != "size" && !isInside(c.arguments.getOrNull(1), c.arguments.firstOrNull())
            CalleeKind.ArrayFactory, CalleeKind.LocalFunction -> false // a local function is looked at where it is declared
            CalleeKind.Invoke -> true
            is CalleeKind.Unsupported -> !(f.name.asString() == "compareTo" && c.arguments.all { it != null && isPlainValue(it.type) }) && !isSteps(c)
            else -> {
                val stub = GoStub.ofFunction(f)
                when {
                    stub != null -> stub.error
                    !inLibraryPackage(f) -> false // of the program: [companionRunsAtFirstUse] asks
                    f.body != null -> visiting.add(f) && InitialiserFailures(comp, program).also { it.visiting += visiting }.mayFail(f.body!!)
                    else -> f.correspondingPropertySymbol?.owner?.name?.asString() !in ENUM_PROPERTIES
                }
            }
        }
    }

    private fun intrinsicFails(c: IrCall, name: String, spec: IntrinsicSpec): Boolean = when {
        name.startsWith("regexConstant") -> !isPattern(c.arguments.firstOrNull())
        // the elements are compared with the `compareTo` of their class
        name.startsWith("sorted") && spec.neverFails -> elementOf(c.type)?.let { isPlainValue(it) } != true
        spec.neverFails -> false
        spec.neverFailsOnMap && c.arguments.firstOrNull()?.type?.let { TypeMapper.isMap(it) || TypeMapper.isSet(it) } == true -> false
        else -> !(spec.neverFailsOfSize && c.arguments.all { it == null || isSize(it) || !isInt(it.type) })
    }

    private fun elementOf(t: IrType): IrType? = ((t as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type

    /** `0 until n step 2`, whose step has to be positive. */
    private fun isSteps(c: IrCall): Boolean = isRange(c.type) && c.symbol.owner.name.asString() == "step" && (values(c.arguments.getOrNull(1))?.first ?: 0) > 0

    /** A `for` loop over a value of type [t] runs no code of the program: a range, an array, a text, a collection of the stdlib. A sequence does. */
    private fun walksLibraryValue(t: IrType?): Boolean = t != null && (isRange(t) || TypeMapper.fqName(t).let { it == "kotlin.String" || it?.startsWith("kotlin.collections.") == true || it != null && Builtins.isArrayClass(it) })

    private fun isRange(t: IrType): Boolean = TypeMapper.fqName(t)?.startsWith("kotlin.ranges.") == true

    /** `table[c.code] = true` of a table with a constant size that is filled where it is made: [index] is one of [array] in each round. */
    private fun isInside(index: IrExpression?, array: IrExpression?): Boolean {
        val (at, size) = (values(index) ?: return false) to (arraySize(array) ?: return false)
        return at.first >= 0 && at.last < size
    }

    private fun arraySize(e: IrExpression?): Long? = when (e) {
        is IrGetValue -> fixed(e)?.let { arraySize(it) }
        is IrContainerExpression -> arraySize(e.statements.lastOrNull() as? IrExpression)
        is IrConstructorCall -> if (isKnownSize(e.arguments.firstOrNull())) values(e.arguments.first())?.first else null
        is IrCall -> when {
            Builtins.classify(e.symbol.owner, e.arguments.size) == CalleeKind.ArrayFactory -> (e.arguments.singleOrNull() as? IrVararg)?.elements?.takeIf { v -> v.none { it is IrSpreadElement } }?.size?.toLong()
            e.symbol.owner.kotlinFqName.asString() in MADE_ARRAYS && isKnownSize(e.arguments.firstOrNull()) -> values(e.arguments.first())?.first
            else -> null
        }
        else -> null
    }

    /** The smallest and the largest value that the number or `Char` [e] can have; null when that is not known. */
    private fun values(e: IrExpression?): LongRange? {
        GoConstants.of(e)?.int?.let { v -> return if (v.bitLength() < 32) v.toLong()..v.toLong() else null }
        if (e is IrGetValue) return fixed(e)?.let { values(it) }
        if (e !is IrCall) return null
        val a = e.arguments.getOrNull(0)
        // the variable of a loop: `<iterator>.next()`
        if (e.origin == IrStatementOrigin.FOR_LOOP_NEXT) return ((a as? IrGetValue)?.let { fixed(it) } as? IrCall)?.takeIf { it.origin == IrStatementOrigin.FOR_LOOP_ITERATOR }?.let { elements(it.arguments.firstOrNull()) }
        val name = e.symbol.owner.name.asString()
        if (name == "<get-code>" || name == "toInt") return values(a)?.takeIf { it.first >= Int.MIN_VALUE && it.last <= Int.MAX_VALUE }
        if (e.arguments.size != 2 || (Builtins.classify(e.symbol.owner, 2) as? CalleeKind.Primitive)?.owner.let { it == null || it == "Double" || it == "Float" }) return null
        val (x, y) = (values(a) ?: return null) to (values(e.arguments[1]) ?: return null)
        return when (name) {
            "plus" -> x.first + y.first..x.last + y.last
            "minus" -> x.first - y.last..x.last - y.first
            else -> null
        }?.takeIf { it.first >= Int.MIN_VALUE && it.last <= Int.MAX_VALUE }
    }

    /** The values of a range that a loop walks. */
    private fun elements(range: IrExpression?): LongRange? {
        val c = range as? IrCall ?: return null
        val (a, b) = c.arguments.getOrNull(0) to c.arguments.getOrNull(1)
        fun between(from: IrExpression?, to: IrExpression?, last: Int): LongRange? = (values(from) ?: return null).first..(values(to) ?: return null).last + last
        return when (c.symbol.owner.name.asString()) {
            "rangeTo" -> between(a, b, 0)
            "until", "rangeUntil" -> between(a, b, -1)
            "downTo" -> between(b, a, 0)
            "step" -> elements(a)?.takeIf { isSteps(c) }
            "<get-indices>" -> arraySize(a)?.let { 0 until it }
            else -> null
        }
    }

    /** What the `val` that [e] reads was made with. */
    private fun fixed(e: IrGetValue): IrExpression? = (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar }?.initializer

    private fun isInt(t: IrType): Boolean = TypeMapper.fqName(t) == "kotlin.Int"
    private fun isFloat(t: IrType): Boolean = TypeMapper.fqName(t).let { it == "kotlin.Double" || it == "kotlin.Float" }

    /** A constant that is a valid size. */
    fun isSize(e: IrExpression?): Boolean = GoConstants.of(e)?.int?.let { it.signum() >= 0 && it.bitLength() < 32 } == true

    /** [isSize], with [program] also through the temporary of an inlined `IntArray(256) { .. }`. */
    private fun isKnownSize(e: IrExpression?): Boolean = isSize(e) || program && values(e)?.let { it.first == it.last && it.first >= 0 } == true

    /** A constant pattern that compiles ([RegexLowering] has checked it for what Go does not have). */
    private fun isPattern(e: IrExpression?): Boolean = (e?.let { GoConstants.of(it) }?.value as? String)?.let { runCatching { java.util.regex.Pattern.compile(it) }.isSuccess } == true

    /** Making the text of a value of type [t] runs no `toString` of the program. */
    fun hasPlainText(t: IrType): Boolean = isPlainValue(t) || t.classOrNull?.owner.let { c -> c != null && c.kind == ClassKind.ENUM_CLASS && MemberEffects.goText(c) == null }

    private companion object {
        val ENUM_PROPERTIES = setOf("name", "ordinal")
        /** What the stdlib says to the passes about a loop: the characters of a text, how many elements a range has. */
        val LOOP_MARKERS = setOf("walkChars", "sizeHint")
        /** `Array(n) { .. }` is a `newArray` that a loop fills. */
        val MADE_ARRAYS = setOf("kotlin.newArray", "kotlin.arrayOfNulls")
        /** What makes a range and cannot fail, unlike `step`. */
        val RANGE_FUNCTIONS = setOf("rangeTo", "rangeUntil", "until", "downTo", "indices", "reversed")
    }
}

/** P-875: decides for each companion of the program when it starts, after the inliners and before the first pass that asks for it. */
class CompanionStarts : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = module.acceptChildrenVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
        override fun visitClass(declaration: IrClass) {
            if (declaration.isCompanion && !HeaderDeclarations.inHeader(declaration)) declaration.startsAtFirstUse = runsAtFirstUse(declaration)
            super.visitClass(declaration)
        }
    })
}
