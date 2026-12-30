package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.symbols.IrVariableSymbol
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.isSubclassOf
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-150: after inlining, `args.drop(1)` still holds `if (n < 0) 0 else if (n < size) n else size` with `n` a temporary of the inlined block that
 * is initialised with the constant `1`. This pass decides the comparisons whose operands are constants that reached the expression through an
 * inlined parameter (`IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER`, followed through the argument temporaries to the literal), evaluates `!`, `&&`,
 * `||` over such results, and drops the `when` branches that are decided. A constant condition the user wrote (`if (true)`, `1 < 2`) never comes
 * through an inlined parameter and stays as written.
 *
 * 64-bit only (S0-09, `docs/research/s0-09-int-folding.md`): the operands are compared as [Long] (an `Int` literal is a `Long`-kind constant after
 * `IntConstRewriter`, or an `Int`-kind one in code the bridge did not rewrite), never truncated to 32 bits, and no arithmetic is folded.
 * P-448: `s == null` of an inlined parameter that was given a value of a type without null is decided too ([Folder.neverNull]).
 * Only reads of `val`s whose initialiser is a constant (or another such read) are followed, so a folded condition never had an effect and
 * dropping a branch never drops a call. Runs before the expression lowering: the `when` is still an expression.
 *
 * P-488: it runs a second time after [ReturnableBlocks] ([nulls]), where the value of an inlined call is its expression: what `nul(-1)` of `if (i < 0) return null` is,
 * the literal `null`. Go has no type for `nil` on both sides of `==`, nor as the argument that a type parameter is inferred from. This run decides what a literal `null`
 * decides (`== null`, `===`, `is`, and with them `when`, `?.`, `?:`, `while`), keeps what an operand does as statements before, and gives the operand of `!!`, which must
 * fail at run time, a variable of its type. It folds no other comparison.
 *
 * P-663: the first run decides `a is C`, `a !is C`, `a == b` and `a === b` of a type parameter that the inliner replaced, by the types of the values ([instance], [neverEqual]): the smart
 * casts of a branch that cannot run (`if (a is Double) a + 1.0` with an `Int`) have no Go. An operand that is more than a read is still evaluated.
 */
class InlinedConstantConditions(private val nulls: Boolean = false) : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        // Some passes declare a counter as a `val` and still assign it (the fusion's `index`): a variable that is ever set is no constant.
        val assigned: MutableSet<IrValueSymbol> = Collections.newSetFromMap(IdentityHashMap())
        module.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSetValue(expression: IrSetValue) {
                assigned += expression.symbol
                super.visitSetValue(expression)
            }
        })
        module.transformChildrenVoid(Folder(ctx, assigned, nulls))
    }

    private companion object {
        val TEMPORARIES = setOf(IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER)
        /** The types that a primitive is a value of too. */
        val WIDER = setOf("kotlin.Any", "kotlin.Number", "kotlin.Comparable", "kotlin.CharSequence")
        val COLLECTIONS = listOf("List", "EntrySet", "Set", "Map", "Collection", "MutableList", "MutableSet", "MutableMap", "MutableCollection").map { "kotlin.collections.$it" }.toSet()
        /** P-837: types of the library whose values are equal only to one of the same type (or, `StringBuilder` and `Unit`, to themselves). */
        val OWN_KIND = setOf("kotlin.Pair", "kotlin.Triple", "kotlin.collections.IndexedValue", "kotlin.collections.Map.Entry", "kotlin.text.StringBuilder", "kotlin.Unit")
        val NO_NULL = setOf("String", "Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Float", "Double", "Boolean", "Char").map { "kotlin.$it" }.toSet()

        /**
         * P-668: what a class of the standard library whose declaration here says less than Kotlin's is an instance of, as on the JVM (golden `inlined_type_tests_of_the_library`).
         * A type of [KNOWN] or of the program that is not listed is `false`; [UNKNOWN] stays with the diagnostic.
         */
        val SUPERTYPES: Map<String, Set<String>> = buildMap {
            fun row(type: String, vararg supertypes: String) = put("kotlin.$type", (supertypes.toList() + "Any" + type).map { "kotlin.$it" }.toSet())
            row("collections.ArrayDeque", "collections.Iterable", "collections.MutableIterable", "collections.Collection", "collections.MutableCollection", "collections.List")
            row("collections.LinkedHashMap", "collections.Map", "collections.MutableMap")
            row("collections.LinkedHashSet", "collections.Iterable", "collections.MutableIterable", "collections.Collection", "collections.MutableCollection", "collections.Set", "collections.MutableSet")
            row("text.StringBuilder", "CharSequence", "Comparable")
            for (of in listOf("Int", "Long", "Char", "UInt", "ULong")) {
                row("ranges.${of}Progression", "collections.Iterable")
                row("ranges.${of}Range", "ranges.${of}Progression", "collections.Iterable")
            }
        }

        /** `ArrayList` is a typealias of `MutableList` here, and an `ArrayDeque` is a `MutableList` but no `ArrayList`: the IR does not say which one was written. */
        val UNKNOWN = setOf("kotlin.collections.ArrayDeque" to "kotlin.collections.MutableList")

        val KNOWN = COLLECTIONS + NO_NULL + SUPERTYPES.keys + listOf("Any", "Number", "Comparable", "CharSequence", "collections.Iterable", "collections.MutableIterable").map { "kotlin.$it" }
    }

    private class Folder(private val ctx: GoktContext, private val assigned: Set<IrValueSymbol>, private val nulls: Boolean) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)

        /** The walk is in the body of an inlined function: a test the user wrote on a value of a known type stays, with its warning (`staticTypeTest` in `IrToGo`). */
        private var inInlinedBody = false

        override fun visitInlinedFunctionBlock(inlinedBlock: IrInlinedFunctionBlock): IrExpression {
            val outer = inInlinedBody
            inInlinedBody = true
            return super.visitInlinedFunctionBlock(inlinedBlock).also { inInlinedBody = outer }
        }

        /** The function or property initializer the walk is in: the parent of a variable this pass makes. */
        private var parent: IrDeclarationParent? = null

        override fun visitFile(declaration: IrFile): IrFile {
            parent = declaration
            return super.visitFile(declaration)
        }

        override fun visitDeclaration(declaration: IrDeclarationBase): IrStatement {
            val outer = parent
            if (declaration is IrDeclarationParent) parent = declaration
            val result = super.visitDeclaration(declaration)
            parent = outer
            return result
        }

        /** Constants this pass made (identity): a literal `true` in a branch that is not in the set is the user's, or fir2ir's `else`. */
        private val folded: MutableSet<IrExpression> = Collections.newSetFromMap(IdentityHashMap())

        /** The blocks that this run made of what a decided condition does and the result; [decidedAfter] looks whether that is a constant of [folded]. */
        private val evaluated: MutableSet<IrExpression> = Collections.newSetFromMap(IdentityHashMap())

        /** The results that replaced a decided `when` and never complete (`return`, `break`, `throw`, ...). */
        private val wrappers: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())
        /** The subset of [jumps] that never completes because it throws (enclosing code never runs): a `return` of an inlined block still completes the block's call. */
        private val throws: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())
        private val jumps: MutableSet<IrStatement> = Collections.newSetFromMap(IdentityHashMap())

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val args = expression.arguments
            val symbol = expression.symbol
            val b = ctx.irBuiltIns
            if (nulls) return nullCall(expression)
            if (symbol == b.booleanNotSymbol) {
                val a = args.singleOrNull() ?: return expression
                decided(a)?.let { return made(expression, !it) }
                val (before, value) = decidedAfter(a) ?: return expression
                return after(expression, before, made(expression, !decided(value)!!))
            }
            if (inInlinedBody && args.size == 2 && (symbol == b.eqeqSymbol || symbol == b.eqeqeqSymbol)) {
                val x = if (isNull(args[0])) args[1]!! else args[0]!!
                if ((isNull(args[0]) || isNull(args[1])) && isRead(x) && isNonNullCollection(x)) return made(expression, false)
            }
            if (inInlinedBody && symbol == b.eqeqeqSymbol && args.size == 2) {
                val (x, y) = args.map { it!! }
                if (!neverSame(x, y)) return expression
                if (valueType(x).isMarkedNullable() && valueType(y).isMarkedNullable()) return if (isRead(x) && isRead(y)) kit.and(isNullCall(x), isNullCall(y), expression) else expression
                return after(expression, listOf(x, y).filterNot(::isRead), made(expression, false))
            }
            val op = compareOp(expression) ?: return expression
            if (inInlinedBody && op == ConstCompare.Op.EQ && args.size == 2) {
                val (x, y) = args.map { it!! }
                neverEqual(x, y)?.let { return after(expression, it, made(expression, false)) }
                if (equalAsNulls(x, y)) return kit.and(isNullCall(x), isNullCall(y), expression)
            }
            if (op == ConstCompare.Op.EQ && args.size == 2 && ((isNull(args[0]) && neverNull(args[1])) || (isNull(args[1]) && neverNull(args[0])))) return made(expression, false)
            val l = args.getOrNull(0)?.let(::resolve) ?: return expression
            val r = args.getOrNull(1)?.let(::resolve) ?: return expression
            if (!l.viaParameter && !r.viaParameter) return expression
            val result = ConstCompare.compare(op, l.value, r.value) ?: return expression
            return made(expression, result)
        }

        override fun visitWhen(expression: IrWhen): IrExpression {
            expression.transformChildrenVoid(this)
            // P-496: `if (x == null) x else null` is `Nothing?`, though `x` is read as a `String?` (another Go type)
            if (TypeMapper.isNull(expression.type)) for (br in expression.branches) if (br.result.let { !TypeMapper.isNull(it.type) && !it.type.isNothing() }) {
                val r = br.result
                val none = IrConstImpl.constNull(r.startOffset, r.endOffset, ctx.irBuiltIns.nothingNType)
                br.result = if (isStable(r)) none else block(r, none.type, listOf(r, none))
            }
            return decideWhen(expression)
        }

        private fun decideWhen(expression: IrWhen): IrExpression {
            // P-488: the first condition is decided, and an operand of it does something first: that runs before the `when`
            expression.branches.firstOrNull()?.condition?.let(::decidedAfter)?.let { (before, value) ->
                expression.branches[0].condition = value
                return block(expression, expression.type, before + decideWhen(expression)).also { wrappers += it; evaluated += it }
            }
            when (expression.origin) {
                IrStatementOrigin.ANDAND -> return logical(expression, andand = true)
                IrStatementOrigin.OROR -> return logical(expression, andand = false)
            }
            val kept = ArrayList<IrBranch>()
            var dropped = false
            for (br in expression.branches) {
                val c = br.condition
                val d = decided(c)
                if (d == false) { dropped = true; continue }
                kept += br
                if (c is IrConst && c.value == true) break // nothing after it is reachable
                if (d == true) { // a decided `true` is the last branch that runs
                    br.condition = made(c, true)
                    break
                }
            }
            val first = kept.firstOrNull()
            if (first == null) return unitBlock(expression) // every branch decided false: a `when` statement with no else does nothing
            val fc = first.condition
            if (decided(fc) == true || (dropped && fc is IrConst && fc.value == true)) return asResult(expression, first.result)
            if (kept.size == expression.branches.size) return expression
            expression.branches.clear()
            expression.branches += kept
            return expression
        }

        /** A `while` over a condition that is decided to be false has no body that runs. */
        override fun visitWhileLoop(loop: IrWhileLoop): IrExpression {
            loop.transformChildrenVoid(this)
            if (decided(loop.condition) == false) return IrBlockImpl(loop.startOffset, loop.endOffset, loop.type, null)
            // the condition does something and is false: that runs once
            val (before, value) = decidedAfter(loop.condition) ?: return loop
            return if (decided(value) == false) block(loop, loop.type, before) else loop
        }

        /** `nul(-1) is Int`: `null` is an instance of the nullable types only. */
        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            // P-496: the smart cast of a value that a test found null (`if (x == null) println(x)`): `null`, no read of a Go pointer as an `any`
            if (expression.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isNull(expression.typeOperand) && isStable(expression.argument)) return IrConstImpl.constNull(expression.startOffset, expression.endOffset, ctx.irBuiltIns.nothingNType)
            if ((expression.operator != IrTypeOperator.INSTANCEOF && expression.operator != IrTypeOperator.NOT_INSTANCEOF) || TypeMapper.isTypeParam(expression.typeOperand)) return expression
            if (!nulls) {
                if (!inInlinedBody) return expression
                val holds = instance(valueType(expression.argument), expression.typeOperand) ?: return expression
                return after(expression, listOf(expression.argument).filterNot(::isRead), made(expression, holds == (expression.operator == IrTypeOperator.INSTANCEOF)))
            }
            val before = literalNull(expression.argument) ?: return expression
            return after(expression, before, made(expression, expression.typeOperand.isMarkedNullable() == (expression.operator == IrTypeOperator.INSTANCEOF)))
        }

        /** P-663: the type of the value that [e] reads: `Double` of the `a: Any` of an inlined body that was given `1.0`, else the type of [e]. */
        private fun valueType(e: IrExpression, depth: Int = 0): IrType {
            val source = when (e) {
                is IrGetValue -> temporaryValue(e)
                is IrTypeOperatorCall -> e.argument.takeIf { e.operator == IrTypeOperator.IMPLICIT_CAST }
                is IrReturnableBlock -> returned(e) // what an inlined lambda gives
                else -> null
            }
            if (source == null || depth > 16 || isPrimitive(e.type)) return e.type
            return valueType(source, depth + 1).takeIf { it.classFqName != null && it.classFqName?.asString() !in WIDER && !it.isNothing() && !TypeMapper.isNull(it) } ?: e.type
        }

        private fun isPrimitive(t: IrType): Boolean = !t.isMarkedNullable() && t.classFqName?.asString() in NO_NULL

        /** Whether a value of the type [value] is an instance of [tested], when the two types decide it (P-663); null when only the value does. */
        private fun instance(value: IrType, tested: IrType): Boolean? {
            val v = value.classFqName?.asString() ?: return null
            val t = tested.classFqName?.asString() ?: return null
            val nullable = value.isMarkedNullable()
            val holds = when {
                v == "kotlin.Array" && t == v -> arrayInstance(value, tested) ?: return null
                v in NO_NULL -> when (t) {
                    v, "kotlin.Any", "kotlin.Comparable" -> true
                    "kotlin.Number" -> v in TypeMapper.NUMBER_CLASSES
                    "kotlin.CharSequence" -> v == "kotlin.String"
                    else -> false
                }
                t in NO_NULL -> if (v in WIDER || isStub(value)) return null else false
                isStub(value) || isStub(tested) -> return null
                v in SUPERTYPES -> when {
                    v to t in UNKNOWN -> return null
                    t in SUPERTYPES.getValue(v) -> true
                    t in KNOWN || tested.classOrNull?.takeIf { it.isBound }?.owner?.let { !inLibraryPackage(it) } == true -> false
                    else -> return null
                }
                else -> {
                    val from = value.classOrNull?.takeIf { it.isBound }?.owner ?: return null
                    val to = tested.classOrNull?.takeIf { it.isBound }?.owner ?: return null
                    if (from.isSubclassOf(to)) true else if (isNever(from, v, to, t)) false else return null
                }
            }
            return if (!nullable) holds else if (!holds && !tested.isMarkedNullable()) false else null
        }

        /**
         * P-668: on the JVM an `Array<E>` is an `Array<F>` when the class of `E` is a subtype of that of `F`, whatever their nullability and their own type arguments are
         * (`Array<Int?>` is an `Array<Int>`). `false` only for a final `E`: of any other the array may be one of a subtype. `true` only where the Go type is the same.
         */
        private fun arrayInstance(value: IrType, tested: IrType): Boolean? {
            val wanted = (tested as? IrSimpleType)?.arguments?.singleOrNull() ?: return null
            if (wanted !is IrTypeProjection) return null
            val held = (value as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection ?: return null
            if (held.variance == Variance.IN_VARIANCE || wanted.variance == Variance.IN_VARIANCE) return null
            val e = held.type.makeNotNull()
            val from = e.classOrNull?.takeIf { it.isBound }?.owner ?: return null
            if (e.isNothing() || isStub(e) || isStub(wanted.type)) return null
            val holds = instance(e, wanted.type.makeNotNull()) ?: return null
            if (!holds) return if (from.modality == Modality.FINAL) false else null
            // the branch that runs reads the array as what it was tested for: only the same Go slice is that (`[]*int` of an `Array<Int?>` is no `[]int`)
            return if (TypeMapper.map(value.makeNotNull()) == TypeMapper.map(tested.makeNotNull())) true else null
        }

        /**
         * No value of the type [from] is a [to]. The classes of the standard library say less about their supertypes than Kotlin's (`ArrayDeque` is a `MutableList` there,
         * `StringBuilder` a `CharSequence`): of those only what holds in Kotlin too is answered.
         */
        private fun isNever(from: IrClass, v: String, to: IrClass, t: String): Boolean = when {
            // a list, a set and a map are three things
            v in COLLECTIONS && t in COLLECTIONS -> kindOf(v).intersect(kindOf(t)).isEmpty()
            // a class has one superclass
            from.kind != ClassKind.INTERFACE && to.kind != ClassKind.INTERFACE -> !to.isSubclassOf(from)
            // a class of the program implements no collection
            !inLibraryPackage(from) -> from.modality == Modality.FINAL || t in COLLECTIONS
            !inLibraryPackage(to) -> from.modality == Modality.FINAL || v in COLLECTIONS
            else -> t in COLLECTIONS && (v == "kotlin.Pair" || v == "kotlin.Triple" || from.isSubclassOf(ctx.irBuiltIns.throwableClass.owner))
        }

        private fun kindOf(collection: String): Set<String> = collection.substringAfterLast('.').removePrefix("Mutable").let { when (it) { "Collection" -> setOf("List", "Set"); "EntrySet" -> setOf("List"); else -> setOf(it) } }

        /** An enum or a value class: the program cannot give it an `equals`. */
        private fun hasFixedEquals(t: IrType): Boolean = t.classOrNull?.takeIf { it.isBound }?.owner?.let { (it.kind == ClassKind.ENUM_CLASS || it.isValue) && !GoStub.isStubClass(it) } == true

        /** A type of a Go package: `time.Duration` is a Go integer of its own. */
        private fun isStub(t: IrType): Boolean = t.classOrNull?.takeIf { it.isBound }?.owner?.let(GoStub::isStubClass) == true

        /**
         * P-663: `a == b` of two values that are never equal, because one is a primitive and the other a value of another type: what the operands do before the answer `false`.
         * Null when they may be equal, and when an `equals` of the program would run. Two nullable ones are equal when both are null.
         * P-837: also a `Pair` or an entry against a primitive, `if (it == 7)` of an inlined `f(a to b)`; [gokotlin.backend.IrToGo] compares the pairs of types that are left as `Any`s.
         */
        private fun neverEqual(l: IrExpression, r: IrExpression): List<IrStatement>? {
            val a = valueType(l)
            val b = valueType(r)
            val x = a.classFqName?.asString() ?: return null
            val y = b.classFqName?.asString() ?: return null
            if (x == y || a.isMarkedNullable() && b.isMarkedNullable() || isNull(l) || isNull(r) || a.isNothing() || b.isNothing()) return null
            val apart = neverSame(l, r) && comparesIdentityOrClass(a) || x in NO_NULL && (y in NO_NULL || y !in WIDER && y != "kotlin.Nothing" && !isStub(b)) ||
                y in NO_NULL && (x in COLLECTIONS || x in OWN_KIND || Builtins.isArrayClass(x) || hasFixedEquals(a))
            return if (apart) listOf(l, r).filterNot(::isRead) else null
        }

        /** A collection that the program declared as not null: a nil slice or map from Go is an empty one (ADR-0019), so `x == null` of an inlined `x: Any?` is false. */
        private fun isNonNullCollection(e: IrExpression): Boolean = valueType(e).let { !it.isMarkedNullable() && it.classFqName?.asString() in COLLECTIONS }

        /** P-663: `a === b` of two values that are never one object, or both null: `o === S` of an `inline fun f(o: Any)` that was given another object. Go has no `==` of two pointer types. */
        private fun neverSame(l: IrExpression, r: IrExpression): Boolean {
            if (isNull(l) || isNull(r)) return false
            val a = valueType(l).makeNotNull()
            val b = valueType(r).makeNotNull()
            return !a.isNothing() && !b.isNothing() && (instance(a, b) == false || instance(b, a) == false)
        }

        /** The `equals` of a value of the final class [t] is that of `Any` or of a data class: false for a value of another class, and nothing of the program runs. */
        private fun comparesIdentityOrClass(t: IrType): Boolean {
            val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
            if (c.modality != Modality.FINAL || inLibraryPackage(c) || GoStub.isStubClass(c)) return false
            val f = c.declarations.filterIsInstance<IrSimpleFunction>().singleOrNull { f -> f.name.asString() == "equals" && f.overriddenSymbols.isNotEmpty() && f.parameters.size == 2 } ?: return false
            val real = if (f.isFakeOverride) f.resolveFakeOverride() ?: return false else f
            return (real.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.Any" || real === f && f.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER
        }

        /** Two nullable primitives of different types (`Int?` and `Long?`), read from variables: equal when both are null. */
        private fun equalAsNulls(l: IrExpression, r: IrExpression): Boolean {
            val a = valueType(l)
            val b = valueType(r)
            return a.isMarkedNullable() && b.isMarkedNullable() && a.classFqName != b.classFqName && a.classFqName?.asString() in NO_NULL && b.classFqName?.asString() in NO_NULL && isRead(l) && isRead(r)
        }

        private fun isNullCall(e: IrExpression): IrExpression = IrCallImpl(e.startOffset, e.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.eqeqSymbol, 0, IrStatementOrigin.EQEQ, null).also {
            it.arguments[0] = e
            it.arguments[1] = IrConstImpl.constNull(e.startOffset, e.endOffset, ctx.irBuiltIns.nothingNType)
        }

        /** An expression that does nothing: a constant or the read of a variable (one of a `lateinit` may throw). */
        private fun isRead(e: IrExpression): Boolean = e is IrConst || isPlainRead(e) || e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isRead(e.argument)

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            expression.transformChildrenVoid(this)
            if (nulls) for ((i, a) in expression.arguments.withIndex()) {
                if (a is IrConst || a is IrGetValue) continue
                val before = literalNull(a) ?: continue
                expression.arguments[i] = if (before.isEmpty()) IrConstImpl.constNull(a.startOffset, a.endOffset, ctx.irBuiltIns.nothingNType) else typedNull(a, a.type, before) ?: continue
            }
            return expression
        }

        private fun nullCall(c: IrCall): IrExpression {
            val args = c.arguments
            val b = ctx.irBuiltIns
            if (c.symbol == b.booleanNotSymbol) {
                val a = args.singleOrNull() ?: return c
                decided(a)?.let { return made(c, !it) }
                val (before, value) = decidedAfter(a) ?: return c
                return after(c, before, made(c, !decided(value)!!))
            }
            if (c.symbol == b.checkNotNullSymbol) {
                // `nul(-1)!!` throws at run time: `rt.Deref` infers its type from the operand
                val a = args.singleOrNull() ?: return c
                if (a !is IrGetValue && !c.type.isNothing()) literalNull(a)?.let { before -> args[0] = typedNull(a, c.type.makeNullable(), before) ?: a }
                return c
            }
            if ((c.symbol != b.eqeqSymbol && c.symbol != b.eqeqeqSymbol) || args.size != 2) return c
            val l = args[0] ?: return c
            val r = args[1] ?: return c
            val ln = literalNull(l)
            val rn = literalNull(r)
            if (ln != null && rn != null) return after(c, ln + rn, made(c, true))
            val before = ln ?: rn ?: return c
            val other = if (ln != null) r else l
            return when {
                isValue(other) -> after(c, before, made(c, false))
                // a call of a type that has no `nil` in Go still runs, and is never null
                other is IrCall && !other.type.isMarkedNullable() && noNull(other.type) -> after(c, if (ln != null) before + other else listOf<IrStatement>(other) + before, made(c, false))
                else -> c
            }
        }

        /** A block that does something and then is a constant this pass made: what it does, and the constant. */
        private fun decidedAfter(e: IrExpression): Pair<List<IrStatement>, IrExpression>? {
            if (e !is IrContainerExpression || e is IrReturnableBlock || !nulls && e !in evaluated) return null
            val last = e.statements.lastOrNull() as? IrExpression ?: return null
            if (isFolded(last)) return e.statements.dropLast(1) to last
            val (before, value) = decidedAfter(last) ?: return null // `val o = make(); { S; false }`
            return e.statements.dropLast(1) + before to value
        }

        /** [value] after [before], what the operands it replaces do. */
        private fun after(at: IrExpression, before: List<IrStatement>, value: IrExpression): IrExpression = if (before.isEmpty()) value else block(at, value.type, before + value).also { evaluated += it }

        private fun block(at: IrExpression, type: IrType, statements: List<IrStatement>): IrExpression =
            IrBlockImpl(at.startOffset, at.endOffset, type, null).also { it.statements += flat(statements).let { all -> all.dropLast(1).forEach(::dropValue); withoutResults(all) } }

        /** A block that this pass made, as the last of [statements], is its statements. */
        private fun flat(statements: List<IrStatement>): List<IrStatement> {
            val last = statements.lastOrNull()
            return if (last is IrBlock && (last in evaluated || last in wrappers)) statements.dropLast(1) + flat(last.statements) else statements
        }

        private fun typedNull(at: IrExpression, type: IrType, before: List<IrStatement>): IrExpression? {
            val owner = parent ?: return null
            val v = buildVariable(owner, at.startOffset, at.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("tmp"), type)
            v.initializer = IrConstImpl.constNull(at.startOffset, at.endOffset, ctx.irBuiltIns.nothingNType)
            return block(at, type, before + v + IrGetValueImpl(at.startOffset, at.endOffset, type, v.symbol, null))
        }

        /**
         * P-488: [e] is the literal `null` (also through a cast, a temporary or an inlined parameter that holds it, or as the value of a block): what evaluating it does
         * before, else null. A variable of the program is not followed, Go has its type.
         */
        private fun literalNull(e: IrExpression, depth: Int = 0): List<IrStatement>? {
            if (depth > 16) return null
            return when (e) {
                is IrConst -> if (e.value == null) emptyList() else null
                is IrTypeOperatorCall -> when (e.operator) {
                    IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.SAFE_CAST -> literalNull(e.argument, depth + 1)
                    IrTypeOperator.CAST -> if (e.typeOperand.isMarkedNullable()) literalNull(e.argument, depth + 1) else null
                    else -> null
                }
                is IrGetValue -> temporaryValue(e)?.let { literalNull(it, depth + 1)?.takeIf { before -> before.isEmpty() } }
                is IrReturnableBlock -> returned(e)?.let { literalNull(it, depth + 1) }
                is IrContainerExpression -> {
                    val last = e.statements.lastOrNull() as? IrExpression ?: return null
                    literalNull(last, depth + 1)?.let { e.statements.dropLast(1).filterNot(::isEmptyBlock) + it }
                }
                else -> null
            } ?: if (TypeMapper.isNull(e.type)) listOf(uncast(e)).filterNot(::isPlainRead) else null // P-496: `xs.first() ?: "none"` of a `List<Nothing?>`
        }

        /** P-832: nothing reads the value of the block [s], which is a statement now, nor the variable that the block fills for it ([withoutResults]). */
        private fun dropValue(s: IrStatement) {
            if (s !is IrContainerExpression || s is IrReturnableBlock || s.statements.isEmpty()) return
            val last = s.statements.last() as? IrExpression
            val kept = if (last is IrGetValue && isPlainRead(last)) s.statements.dropLast(1) else { last?.let(::dropValue); s.statements.toList() }
            val without = withoutResults(kept)
            if (without === kept && kept.size == s.statements.size) return
            s.statements.clear()
            s.statements += without
            s.type = ctx.irBuiltIns.unitType
        }

        /**
         * P-832: [statements] without the variables that they only fill (`e.firstOrNull() ?: "none"` of a `List<Nothing>`, whose value is known to be null): Go refuses such a
         * variable. What was stored there is a statement.
         */
        private fun withoutResults(statements: List<IrStatement>): List<IrStatement> {
            val filled = statements.filterIsInstance<IrVariable>().filter { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && it.initializer == null }.mapTo(HashSet()) { it.symbol } // lookups only
            if (filled.isEmpty()) return statements
            for (s in statements) s.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitGetValue(expression: IrGetValue) { filled -= expression.symbol as? IrVariableSymbol ?: return }
            })
            if (filled.isEmpty()) return statements
            return statements.filterNot { it is IrVariable && it.symbol in filled }.map { s ->
                s.transform(object : IrElementTransformerVoid() {
                    override fun visitSetValue(expression: IrSetValue): IrExpression {
                        expression.transformChildrenVoid(this)
                        val x = expression.value
                        val unit = ctx.irBuiltIns.unitType
                        return when {
                            expression.symbol !in filled -> expression
                            x is IrConst || isPlainRead(x) -> IrBlockImpl(x.startOffset, x.endOffset, unit, null)
                            x.type.isNothing() || x.type.isUnit() -> x
                            else -> IrTypeOperatorCallImpl(x.startOffset, x.endOffset, unit, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, unit, x)
                        }
                    }
                }, null) as IrStatement
            }
        }

        /** A value that a smart cast can be of: a variable, or a property of one, whose read runs nothing the program could see. */
        private fun isStable(e: IrExpression): Boolean = when (e) {
            is IrGetValue -> isPlainRead(e)
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isStable(e.argument)
            is IrCall -> (e.symbol.owner.correspondingPropertySymbol?.owner?.isVar == false) && e.arguments.all { it != null && isStable(it) }
            else -> false
        }

        private fun uncast(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) uncast(e.argument) else e

        private fun temporaryValue(e: IrGetValue): IrExpression? {
            val v = e.symbol.owner as? IrVariable ?: return null
            return v.initializer?.takeIf { !v.isVar && !v.isLateinit && v.symbol !in assigned && v.origin in TEMPORARIES }
        }

        /**
         * The value of a returnable block that does nothing but return it. The initializer of a top-level property keeps its blocks ([ReturnableBlocks] lowers functions):
         * `val a = nul(-1) == null`.
         */
        private fun returned(b: IrReturnableBlock): IrExpression? {
            var statements: List<IrStatement> = b.statements
            while (true) {
                statements = statements.filterNot { isEmptyBlock(it) || (it is IrVariable && it.initializer.let { i -> i is IrConst || isPlainRead(i) }) }
                val only = statements.singleOrNull()
                if (only is IrContainerExpression && only !is IrReturnableBlock) statements = only.statements else return (only as? IrReturn)?.takeIf { it.returnTargetSymbol == b.symbol }?.value
            }
        }

        /** What the branches that were dropped leave: a block without a statement. */
        private fun isEmptyBlock(s: IrStatement): Boolean = s is IrContainerExpression && s !is IrReturnableBlock && s.statements.all(::isEmptyBlock)

        /** A value that is not null and that dropping loses nothing of. */
        private fun isValue(e: IrExpression, depth: Int = 0): Boolean = depth <= 16 && when (e) {
            is IrConst -> e.value != null
            is IrFunctionExpression -> true
            is IrReturnableBlock -> returned(e)?.let { isValue(it, depth + 1) } == true
            is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { isValue(it, depth + 1) } == true && e.statements.dropLast(1).all(::isEmptyBlock)
            is IrTypeOperatorCall -> e.operator == IrTypeOperator.IMPLICIT_CAST && isValue(e.argument, depth + 1)
            is IrGetValue -> temporaryValue(e)?.let { isValue(it, depth + 1) } == true || (!e.type.isMarkedNullable() && noNull(e.type) && isPlainRead(e)) ||
                (e.symbol.owner as? IrVariable)?.let { !it.isVar && it.initializer is IrFunctionExpression } == true
            else -> false
        }

        /** What follows a decided branch that never completes (`if (flag) return a`, `throw`) is unreachable: it is dropped, Go vet rejects it. */
        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.origin == IrStatementOrigin.WHEN || expression.origin == IrStatementOrigin.SAFE_CALL || expression.origin == IrStatementOrigin.ELVIS) dropUnreadSubject(expression.statements)
            val jump = cutAfterJumps(expression.statements)
            if (jump != null && !isReturnTarget(expression)) {
                jumps += expression
                if (jump in throws) throws += expression
            }
            return expression
        }

        /**
         * P-448: the temporary of a `when` subject, a safe call or an elvis (`{ val tmp = c; when { tmp == null -> .. } }`) that no condition reads any more, all of them being
         * decided: Go has no unused variable. A value that runs something is a statement in its place.
         */
        private fun dropUnreadSubject(statements: MutableList<IrStatement>) {
            val tmp = statements.firstOrNull() as? IrVariable ?: return
            if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.isVar || statements.size < 2) return
            val init = tmp.initializer ?: return
            var read = false
            for (s in statements.drop(1)) s.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!read) element.acceptChildrenVoid(this) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == tmp.symbol) read = true }
            })
            if (read) return
            if (init is IrConst || isPlainRead(init) || isValue(init) || (nulls && literalNull(init)?.isEmpty() == true)) statements.removeAt(0) else statements[0] = init.also(::dropValue)
        }

        /** A returnable block that something `return`s from completes, whatever its last statement does. */
        private fun isReturnTarget(c: IrContainerExpression): Boolean {
            if (c !is IrReturnableBlock) return false
            var found = false
            c.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                override fun visitReturn(expression: IrReturn) {
                    if (expression.returnTargetSymbol == c.symbol) found = true
                    super.visitReturn(expression)
                }
            })
            return found
        }

        override fun visitThrow(expression: IrThrow): IrExpression {
            expression.transformChildrenVoid(this)
            jumps += expression
            throws += expression
            return expression
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            body.transformChildrenVoid(this)
            cutAfterJumps(body.statements)
            return body
        }

        /**
         * Splices the wrapper blocks, turns a statement one of whose operands never completes (`println(<block that throws>)`) into that operand
         * (what ran before it is constants and reads only), and drops what follows the first statement that never completes. That statement, when there is one: a block that ends in a `return` is one too (P-488: what follows
         * it would read temporaries that nothing else reads, and the code is gone only after Go's last chance to drop them).
         */
        private fun cutAfterJumps(statements: MutableList<IrStatement>): IrStatement? {
            if (statements.any { it in wrappers }) {
                val spliced = statements.flatMap { st -> if (st in wrappers) (st as IrBlock).statements.toList() else listOf(st) }
                statements.clear()
                statements += spliced
            }
            for (k in statements.indices) {
                val st = statements[k]
                val jump = if (st in jumps || st is IrReturn || st is IrBreakContinue) st else operandThatThrows(st)?.also { statements[k] = it; jumps += it }
                if (jump != null) {
                    if (k < statements.lastIndex) statements.subList(k + 1, statements.size).clear()
                    return jump
                }
            }
            return null
        }

        private fun operandThatThrows(st: IrStatement): IrExpression? {
            val operands: List<IrExpression?> = when (st) {
                is IrCall -> st.arguments
                is IrReturn -> listOf(st.value)
                is IrVariable -> listOf(st.initializer)
                is IrSetValue -> listOf(st.value)
                is IrTypeOperatorCall -> listOf(st.argument)
                else -> return null
            }
            for (o in operands) {
                if (o == null) continue
                if (o in throws) return o
                if (o !is IrConst && !isPlainRead(o)) return null // something runs before the jump: keep the statement
            }
            return null
        }

        /** A condition of reads and comparisons: it does nothing and cannot fail (a division could). */
        private fun comparesReads(e: IrExpression): Boolean = isRead(e) || e is IrCall &&
            (e.symbol == ctx.irBuiltIns.booleanNotSymbol || e.symbol == ctx.irBuiltIns.eqeqeqSymbol || compareOp(e) != null) &&
            e.arguments.all { it != null && comparesReads(it) && (isPrimitive(it.type) || isNull(it) || e.arguments.any(::isNull)) }

        /** `a && c` is `when { a -> c; true -> false }`, `a || c` is `when { a -> true; true -> c }`. */
        private fun logical(w: IrWhen, andand: Boolean): IrExpression {
            val a = w.branches.firstOrNull()?.condition ?: return w
            decidedAfter(a)?.let { (before, value) ->
                w.branches[0].condition = value
                return block(w, w.type, before + logical(w, andand))
            }
            if (w.branches.size != 2) return w
            // the operand that is still undecided: `c` of `a && c` is the first branch's result, `c` of `a || c` the second's
            val c = (if (andand) w.branches[0] else w.branches[1]).result
            val aTrue = decided(a) ?: return when (decided(c)) { // P-663: `a && true` is `a`, `a || true` is `true` when `a` does nothing
                null -> w
                andand -> a
                else -> if (comparesReads(a)) made(w, !andand) else w
            }
            return if (aTrue == andand) c else made(w, !andand)
        }

        private fun made(at: IrExpression, v: Boolean): IrExpression {
            val c = irConst(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, IrConstKind.Boolean, v)
            folded += c
            if (!nulls) ctx.decidedInInlinedBody += c // for the second run: what an inlined function returns meets the condition of its caller after [ReturnableBlocks] only
            return c
        }

        private fun isFolded(e: IrExpression): Boolean = e in folded || nulls && e in ctx.decidedInInlinedBody

        /** The decided branch's result in place of the whole `when`, typed as the `when` was (a `Unit` `when` takes any statement). */
        private fun asResult(w: IrWhen, branch: IrExpression): IrExpression {
            // the braces of the branch: a block around one expression is that expression, one of statements joins the statements around the `when`
            val only = ((branch as? IrBlock)?.takeIf { it !is IrReturnableBlock && it.origin == null }?.statements?.singleOrNull() as? IrExpression)?.takeIf { it.type == branch.type }
            val result = notNull(only ?: branch, w.type)
            if (result is IrBlock && result !is IrReturnableBlock && result.origin == null) wrappers += result
            if (result.type.isNothing()) { jumps += result; if (result is IrThrow) throws += result }
            if (result.type == w.type) return result
            return IrBlockImpl(w.startOffset, w.endOffset, w.type, null).also {
                it.statements += result
                wrappers += it
                if (result.type.isNothing()) { jumps += it; if (result is IrThrow) throws += it }
            }
        }

        /**
         * P-833, P-842: [e], the `x` of a decided `x ?: y`, whose type [type] is not nullable although `x` is read as a `String?`: Go has a pointer for that, and nothing but the `when`
         * said that it is no null. The value that a compiler temporary got, where that is a constant or a `val` of a type without null (`"b".orEmpty()`), else a smart cast.
         */
        private fun notNull(e: IrExpression, type: IrType): IrExpression {
            if (type.isMarkedNullable() || !e.type.isMarkedNullable()) return e
            // a type parameter has no class: `T?` for `T` (P-842)
            if (e.type.makeNotNull() != type && (e.type.classFqName == null || e.type.classFqName != type.classFqName)) return e
            var source = e
            var steps = 0
            val inside = HashSet<IrValueSymbol>() // what the blocks on the way declare is not known outside of them
            fun follow() = source.type.isMarkedNullable() || (source as? IrGetValue)?.symbol?.let { it in inside } == true
            while (follow() && steps++ < 16) source = when (val at = source) {
                is IrGetValue -> temporaryValue(at)
                is IrReturnableBlock -> returned(at)?.also { at.acceptVoid(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                    override fun visitVariable(declaration: IrVariable) { inside += declaration.symbol; super.visitVariable(declaration) }
                }) }
                is IrTypeOperatorCall -> at.argument.takeIf { at.operator == IrTypeOperator.IMPLICIT_CAST }
                else -> null
            } ?: break
            if (!follow() && (source is IrConst || kit.isStable(source))) return source.deepCopyWithSymbols()
            return IrTypeOperatorCallImpl(e.startOffset, e.endOffset, type, IrTypeOperator.IMPLICIT_CAST, type, e)
        }

        private fun unitBlock(w: IrWhen): IrExpression = IrBlockImpl(w.startOffset, w.endOffset, w.type, null)

        /** The value of a condition this pass has decided: a constant it made, or a read of an inlined parameter that holds a constant. */
        private fun decided(c: IrExpression): Boolean? {
            if (c is IrConst) return if (isFolded(c)) c.value as? Boolean else null
            if (c is IrContainerExpression) return decidedBlock(c)
            if (c is IrReturn) return decided(c.value)
            val r = resolve(c) ?: return null
            return if (r.viaParameter) r.value as? Boolean else null
        }

        /**
         * An inlined predicate lambda is a block `{ val it = x; return@block <condition> }` around its condition. When all it declares are reads of constants
         * (nothing to run) and its value is decided, the block is decided, and dropping it drops no effect.
         */
        private fun decidedBlock(b: IrContainerExpression): Boolean? {
            val last = b.statements.lastOrNull() ?: return null
            for (st in b.statements.dropLast(1)) {
                if (st !is IrVariable || st.isVar) return null
                val init = st.initializer
                if (init != null && init !is IrConst && !isPlainRead(init)) return null
            }
            return when (last) {
                is IrExpression -> decided(last)
                else -> null
            }
        }

        private fun isNull(e: IrExpression?): Boolean = e is IrConst && e.value == null

        /**
         * P-448 (NG-010): [e] reads an inlined parameter of a nullable type (`s: String?`) that was given a value of a type that is never null and has no null in Go either
         * ([noNull]: `f()` with the default `s: String? = DEFAULT`, `f(name)`): `s == null` is decided. The read runs nothing, and what the argument itself does stays with the variable. A class is compared as it is (`x != nil`), a collection is decided by [isNonNullCollection].
         */
        private fun neverNull(e: IrExpression?): Boolean {
            var cur: IrExpression = e ?: return false
            var viaParam = false
            var steps = 0
            while (steps++ < 16) {
                val v = when (cur) {
                    is IrTypeOperatorCall -> if (cur.operator == IrTypeOperator.IMPLICIT_CAST) { cur = cur.argument; continue } else null
                    is IrGetValue -> (cur.symbol.owner as? IrVariable)?.takeIf { !it.isVar && !it.isLateinit && it.symbol !in assigned }
                    else -> null
                }
                if (viaParam && !cur.type.isMarkedNullable() && noNull(cur.type)) return true
                if (v == null) return false
                if (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) viaParam = true
                cur = v.initializer ?: return false
            }
            return false
        }

        /** A type whose Go form has no nil: a primitive, `String`, an enum or a value class of the program. P-691: and an array, whose nil slice is an empty array when the type is not nullable. */
        private fun noNull(t: IrType): Boolean = t.classFqName?.asString().let { it in NO_NULL || it != null && Builtins.isArrayClass(it) } ||
            t.classOrNull?.takeIf { it.isBound }?.owner?.let { c -> (c.kind == ClassKind.ENUM_CLASS || c.isValue) && !GoStub.isStubClass(c) } == true

        private class Const(val value: Any, val viaParameter: Boolean)

        /** The constant [e] is, following reads of `val`s initialised by a constant; [Const.viaParameter] when an inlined parameter was on the way. */
        private fun resolve(e: IrExpression): Const? {
            var cur: IrExpression = e
            var viaParam = false
            var steps = 0
            while (steps++ < 16) {
                when (cur) {
                    is IrConst -> {
                        val v = cur.value
                        val norm: Any = when (v) {
                            is Int, is Long, is Short, is Byte -> (v as Number).toLong()
                            is Char, is Boolean, is String -> v
                            null -> ConstCompare.NULL
                            else -> return null
                        }
                        return Const(norm, viaParam)
                    }
                    // `String?` parameter given a literal: the argument is wrapped in an implicit cast that changes no value
                    is IrTypeOperatorCall -> {
                        if (cur.operator != IrTypeOperator.IMPLICIT_CAST) return null
                        cur = cur.argument
                    }
                    is IrGetValue -> {
                        val v = cur.symbol.owner as? IrVariable ?: return null
                        if (v.isVar || v.isLateinit || v.symbol in assigned) return null
                        if (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) viaParam = true
                        cur = v.initializer ?: return null
                    }
                    else -> return null
                }
            }
            return null
        }

        private fun compareOp(c: IrCall): ConstCompare.Op? {
            val fn = c.symbol.owner
            if (c.symbol == ctx.irBuiltIns.eqeqSymbol) return ConstCompare.Op.EQ
            if (fn.parent.kotlinFqName.asString() != "kotlin.internal.ir") return null
            return when (fn.name.asString()) {
                "less" -> ConstCompare.Op.LT
                "lessOrEqual" -> ConstCompare.Op.LE
                "greater" -> ConstCompare.Op.GT
                "greaterOrEqual" -> ConstCompare.Op.GE
                else -> null
            }
        }
    }
}

/** The 64-bit comparison rule of [InlinedConstantConditions]: integers (any width) as [Long], [Char] as its code, [Boolean] only for equality; mixed kinds are not decided. */
internal object ConstCompare {
    enum class Op { EQ, LT, LE, GT, GE }

    /** The constant `null` (`==` only). */
    val NULL = Any()

    fun compare(op: Op, l: Any, r: Any): Boolean? {
        if (l === NULL || r === NULL) return if (op == Op.EQ) l === r else null
        if (l is String || r is String) return if (op == Op.EQ && l is String && r is String) l == r else null
        if (l is Boolean || r is Boolean) {
            if (l !is Boolean || r !is Boolean || op != Op.EQ) return null
            return l == r
        }
        val a = number(l) ?: return null
        val b = number(r) ?: return null
        if ((l is Char) != (r is Char)) return null
        return when (op) {
            Op.EQ -> a == b
            Op.LT -> a < b
            Op.LE -> a <= b
            Op.GT -> a > b
            Op.GE -> a >= b
        }
    }

    private fun number(v: Any): Long? = when (v) {
        is Char -> v.code.toLong()
        is Long -> v
        is Int -> v.toLong()
        is Short -> v.toLong()
        is Byte -> v.toLong()
        else -> null
    }
}
