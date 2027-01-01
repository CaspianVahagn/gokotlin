package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-513: a lookup with a wider or nullable element than the collection holds (`x in ids` of an `Int?` [x]), which Kotlin resolves to an extension with
 * `@OnlyInputTypes` beside the member. It becomes a test of the element and the call with the collection's own type, so that Go compares typed values:
 *
 *     x in xs          ->  x != null && xs.contains(x)          x != nil && slices.Contains(xs, *x)
 *     xs.indexOf(a)    ->  if (a is E) xs.indexOf(a) else -1
 *     m[k]             ->  if (k != null) m[k] else null
 *
 * The extensions marked `@WiderElement` exist for this only and their call is always replaced; `contains` / `indexOf` of an array or a sequence and `containsValue`
 * are real functions, replaced only when the element is wider than the collection's. The receiver and the element are evaluated once, in that order.
 */
class WiderElementLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val rewriter = Rewriter(ctx)
        for (file in module.files) {
            rewriter.enter(file)
            file.transformChildrenVoid(rewriter)
        }
    }

    private class Rewriter(private val ctx: GoktContext) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private val typeSystem = IrTypeSystemContextImpl(ctx.irBuiltIns)
        private var fn: IrFunction? = null
        private lateinit var file: IrFile

        /** The file whose declarations are visited next (a diagnostic is at a place of it). */
        fun enter(declaration: IrFile) {
            file = declaration
        }

        private fun unsupported(at: IrElement, message: String) {
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, "unsupported: $message"))
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            // `ms.remove(x)` as a statement: the Boolean of a set's `remove` has no Go form (Q63), so no value is built from it
            val call = expression.argument as? IrCall
            if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT && call != null) rewrite(call, discarded = true)?.let { return it }
            return super.visitTypeOperator(expression)
        }

        override fun visitCall(expression: IrCall): IrExpression = rewrite(expression, discarded = false) ?: super.visitCall(expression)

        /** Null when [call] stays as it is (then its children are not yet visited). */
        private fun rewrite(call: IrCall, discarded: Boolean): IrExpression? {
            val owner = fn ?: return null
            val callee = call.symbol.owner
            val pkg = (callee.parent as? IrPackageFragment)?.packageFqName?.asString() ?: return null
            val name = callee.name.asString()
            if (name !in NAMES || pkg !in PACKAGES || call.arguments.size != 2) return null
            val marked = callee.hasAnnotation(WIDER)
            val params = callee.parameters
            if (params.size != 2 || params[0].kind != IrParameterKind.ExtensionReceiver || params[1].kind != IrParameterKind.Regular) return null
            val typeParameter = params[1].type.classifierOrNull ?: return null
            val index = (params[0].type as? IrSimpleType)?.arguments?.indexOfFirst { (it as? IrTypeProjection)?.type?.classifierOrNull == typeParameter } ?: return null
            if (index < 0) return null
            var receiver = call.arguments[0] ?: return null
            // the upcast of a `List<Int>` to the `List<Int?>` that the type argument asks for is no value of its own in Go
            while (receiver is IrTypeOperatorCall && receiver.operator == IrTypeOperator.IMPLICIT_CAST) receiver = receiver.argument
            val argument = call.arguments[1] ?: return null
            val element = ((receiver.type as? IrSimpleType)?.arguments?.getOrNull(index) as? IrTypeProjection)?.type
            if (element == null) {
                if (marked) unsupported(call, "$name with a wider element type on this collection (only a List, Set, Map or their Mutable forms)")
                return null
            }
            val fits = argument.type.isSubtypeOf(element, typeSystem)
            // P-885: the walk of an `Iterable<Nothing>` may have an effect, and [NothingElements] makes it one of the type of the call
            if (!marked && (fits || element.isNothing())) return null

            val r = receiver.transform(this, null)
            val a = argument.transform(this, null)
            val temps = ArrayList<IrStatement>()
            fun once(e: IrExpression): IrExpression {
                if (kit.isStable(e)) return e
                val t = kit.temp(owner, e)
                temps += t
                return kit.read(t, e)
            }
            // a mutable list is read in place: a temporary would share it
            val stableReceiver = if (r is IrGetValue && kit.isStable(a)) r else once(r)
            // P-712: an element whose `equals` may do something for null is asked for every element of a list, an array, a sequence or the values of a map, whatever their type
            // P-885: no value is a `Nothing`, and a collection of it is empty: nothing is found and no `equals` runs. That of `Nothing?` can hold null only
            val none = element.isNothing()
            val onlyNull = element.isNullableNothing()
            val asked = !fits && !none && name in WALKS && !isHashed(receiver.type, name) && NullEqualsLowering.mayBeCalled(argument.type, ctx.nullEquals)
            val x = if (fits) a else once(a)

            val target = if (marked) target(stableReceiver.type, name, call) ?: return null else call.symbol
            val replaced = IrCallImpl(call.startOffset, call.endOffset, if (marked && name == "remove" && discarded) target.owner.returnType else call.type, target,
                target.owner.typeParameters.size, call.origin, null)
            if (target.owner.typeParameters.isNotEmpty()) for (i in replaced.typeArguments.indices) replaced.typeArguments[i] = if (i == index || !marked && i == typeArgumentOf(callee, typeParameter)) { if (asked) argument.type else element } else call.typeArguments[i]
            replaced.arguments[0] = stableReceiver
            val never = none || onlyNull && !asked && !argument.type.isMarkedNullable() && !fits || x is IrConst && x.value == null && !element.isMarkedNullable()
            val plain = element.makeNotNull()
            // the element of a collection of nullables may be null itself: `a == null || a is String`, and `a as? String` is the element
            val orNull = !fits && element.isMarkedNullable() && argument.type.isMarkedNullable()
            val test: IrExpression? = when {
                fits || never || asked -> null
                onlyNull -> isNull(x, call, IrStatementOrigin.EQEQ)
                !element.isMarkedNullable() && argument.type.isMarkedNullable() && argument.type.makeNotNull().isSubtypeOf(element, typeSystem) -> notNull(x, call)
                orNull -> kit.or(isNull(x, call, IrStatementOrigin.EQEQ), instanceOf(x, plain, call), call)
                else -> instanceOf(x, plain, call)
            }
            replaced.arguments[1] = when {
                fits || asked -> x
                onlyNull -> IrConstImpl.constNull(call.startOffset, call.endOffset, element)
                orNull -> IrTypeOperatorCallImpl(call.startOffset, call.endOffset, element, IrTypeOperator.SAFE_CAST, plain, copy(x))
                else -> {
                    val target2 = if (element.isMarkedNullable()) plain else element
                    IrTypeOperatorCallImpl(call.startOffset, call.endOffset, target2, IrTypeOperator.IMPLICIT_CAST, target2, if (test == null) x else copy(x))
                }
            }

            val unit = discarded
            val type = if (unit) ctx.irBuiltIns.unitType else call.type
            val value: IrExpression? = when {
                never -> if (unit) null else absent(name, call)
                test == null -> if (unit) coerceToUnit(replaced) else replaced
                !unit && type == ctx.irBuiltIns.booleanType -> kit.and(test, replaced, call)
                else -> IrWhenImpl(call.startOffset, call.endOffset, type, IrStatementOrigin.IF).also { w ->
                    w.branches += IrBranchImpl(call.startOffset, call.endOffset, test, if (unit) coerceToUnit(replaced) else replaced)
                    if (!unit) w.branches += IrElseBranchImpl(call.startOffset, call.endOffset, kit.bool(true, call), absent(name, call))
                }
            }
            if (temps.isEmpty() && value != null) return value
            return IrBlockImpl(call.startOffset, call.endOffset, type, null, temps + listOfNotNull(value))
        }

        /** True for a lookup by hash: a Set, or a Map but for `containsValue`. */
        private fun isHashed(receiver: IrType, name: String): Boolean =
            receiver.classOrNull?.owner?.name?.asString()?.let { it.endsWith("Set") || it.endsWith("Map") && name != "containsValue" } == true

        /** The index of the type parameter [classifier] among those of [callee]. */
        private fun typeArgumentOf(callee: IrSimpleFunction, classifier: org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol): Int = callee.typeParameters.indexOfFirst { it.symbol == classifier }

        @OptIn(InternalSymbolFinderAPI::class)
        /** The member `name(element)` of the receiver's class; `remove` of a `MutableList` is the stdlib's extension. */
        private fun target(receiver: IrType, name: String, call: IrCall): IrSimpleFunctionSymbol? {
            val cls = receiver.classOrNull?.owner ?: return null
            val member = cls.functions.firstOrNull { f ->
                f.name.asString() == (if (name == "contains" && cls.name.asString().endsWith("Map")) "containsKey" else name) &&
                    f.parameters.count { it.kind == IrParameterKind.Regular } == 1
            }
            if (member != null) return member.symbol
            return ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(FqName("kotlin.collections"), Name.identifier(name))).firstOrNull { s ->
                !s.owner.hasAnnotation(WIDER) && s.owner.parameters.firstOrNull()?.type?.classOrNull == cls.symbol && s.owner.parameters.size == 2
            } ?: run {
                unsupported(call, "$name with a wider element type on ${cls.name}")
                null
            }
        }

        private fun instanceOf(e: IrExpression, type: IrType, at: IrElement): IrExpression =
            IrTypeOperatorCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, IrTypeOperator.INSTANCEOF, type, copy(e))

        private fun isNull(e: IrExpression, at: IrElement, origin: IrStatementOrigin): IrExpression {
            val eq = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.eqeqSymbol, 0, origin, null)
            eq.arguments[0] = copy(e)
            eq.arguments[1] = IrConstImpl.constNull(at.startOffset, at.endOffset, ctx.irBuiltIns.nothingNType)
            return eq
        }

        private fun notNull(e: IrExpression, at: IrElement): IrExpression {
            val not = IrCallImpl(at.startOffset, at.endOffset, ctx.irBuiltIns.booleanType, ctx.irBuiltIns.booleanNotSymbol, 0, IrStatementOrigin.EXCLEQ, null)
            not.arguments[0] = isNull(e, at, IrStatementOrigin.EXCLEQ)
            return not
        }

        private fun coerceToUnit(e: IrExpression): IrExpression =
            IrTypeOperatorCallImpl(e.startOffset, e.endOffset, ctx.irBuiltIns.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, ctx.irBuiltIns.unitType, e)

        /** What the lookup answers when the element cannot be in the collection. */
        private fun absent(name: String, call: IrCall): IrExpression = when (name) {
            "indexOf", "lastIndexOf" -> IrConstImpl.int(call.startOffset, call.endOffset, ctx.irBuiltIns.intType, -1)
            "contains", "containsKey", "containsValue" -> kit.bool(false, call)
            "remove" -> if (call.type == ctx.irBuiltIns.booleanType) kit.bool(false, call) else IrConstImpl.constNull(call.startOffset, call.endOffset, call.type)
            else -> IrConstImpl.constNull(call.startOffset, call.endOffset, call.type)
        }

        /** A second occurrence of a constant or a read of a value. */
        private fun copy(e: IrExpression): IrExpression = when (e) {
            is IrConst -> irConst(e.startOffset, e.endOffset, e.type, e.kind, e.value)
            is IrGetValue -> IrGetValueImpl(e.startOffset, e.endOffset, e.type, e.symbol, null)
            is IrGetEnumValue -> IrGetEnumValueImpl(e.startOffset, e.endOffset, e.type, e.symbol)
            is IrCall -> e.deepCopyWithSymbols() // the name of a `const val`, an operator over constants and reads
            else -> error("only constants and reads are duplicated: $e")
        }
    }

    private companion object {
        val WIDER = FqName("gokotlin.internal.WiderElement")
        val PACKAGES = setOf("kotlin", "kotlin.collections", "kotlin.sequences")
        /** The lookups that compare one element after the other. */
        val WALKS = setOf("contains", "indexOf", "lastIndexOf", "remove", "containsValue")
        val NAMES = setOf("contains", "indexOf", "lastIndexOf", "remove", "containsKey", "containsValue", "get")
    }
}
