package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import org.jetbrains.kotlin.backend.common.lower.AbstractValueUsageTransformer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBranchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhenImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-778: the smart cast that Kotlin gives a local `var` after an assignment (`var q: Pair<String, Int?> = v; q = v; q.second`: `q` is read as a `Pair<String, Int>`), where the Go types differ.
 * The variable has the Go type it is declared with, and Go has no assertion from `*rt.Pair[string, *int]` to `*rt.Pair[string, int]`. So the variable is read as what it is:
 * - where a value of the declared Go type is expected, in a comparison and in a text, a list also where an `Any` is expected, the variable itself;
 * - a member whose result is no type argument (`q.size`) of the variable itself; one whose result is a type argument (`q.second`, `xs[0]`, the call of a function value) too, and the result has
 *   the smart cast (`*q.Second`);
 * - a `Pair`, `Triple`, `Map.Entry` or `IndexedValue` (P-812) that goes anywhere else is built again from its components, each with its smart cast.
 *
 * A temporary of fir2ir (`q?.second`, `val (a, b) = q`) that is made of such a smart cast is declared as the variable is, and its reads have the smart cast.
 *
 * What is left (a list where one of the narrower elements is needed) IrToGo reports. The classes of the program are not this pass's; nor is an interface value, which Go asserts.
 * It runs before the inliners, on what the program wrote.
 */
class SmartCastReads : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val files = module.files.filter(UserCode::isUser)
        val mapEntry = module.files.asSequence().filter { it.packageFqName.asString() == "kotlin.collections" }.flatMap { it.declarations.asSequence() }
            .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "mapEntry" }?.symbol
        val narrowing = Narrowing(ctx)
        TypeMapper.withIdentityNames {
            for (f in files) f.transformChildrenVoid(Reads(ctx, narrowing))
            for (f in files) f.transformChildrenVoid(Rebuild(ctx, narrowing, mapEntry))
        }
    }

    private class Narrowing(ctx: GoktContext) {
        private val typeSystem = IrTypeSystemContextImpl(ctx.irBuiltIns)

        fun sameGo(a: IrType, b: IrType): Boolean = TypeMapper.map(a).let { it != null && it == TypeMapper.map(b) }

        /** True when a value of the type [from] is read as the narrower [to] and both are a function, a comparator or a class of `kotlin` with covariant type arguments, of two Go types. */
        fun narrows(from: IrType, to: IrType): Boolean {
            val (a, b) = from.makeNotNull() to to.makeNotNull()
            if (FuncTypes.isFunctionType(a) && FuncTypes.isFunctionType(b)) return a.classFqName == b.classFqName && !sameGo(a, b) && b.isSubtypeOf(a, typeSystem)
            if (TypeMapper.isComparator(a) && TypeMapper.isComparator(b)) return !sameGo(a, b) && b.isSubtypeOf(a, typeSystem)
            if (a.classFqName?.asString() !in COVARIANT || b.classFqName?.asString() !in COVARIANT) return false
            return TypeMapper.map(a) != null && TypeMapper.map(b) != null && !sameGo(a, b) && b.isSubtypeOf(a, typeSystem)
        }

        fun of(e: IrExpression?): IrTypeOperatorCall? =
            (e as? IrTypeOperatorCall)?.takeIf { it.operator == IrTypeOperator.IMPLICIT_CAST && isRead(it.argument) && narrows(it.argument.type, it.typeOperand) }

        /** A read of a variable, or of a component of one: Kotlin smart-casts nothing else, and it may be written twice. */
        fun isRead(e: IrExpression): Boolean = e is IrGetValue || e is IrCall && component(e.symbol.owner) != null && e.arguments[0]?.let { isRead((it as? IrTypeOperatorCall)?.argument ?: it) } == true
    }

    private class Reads(private val ctx: GoktContext, private val narrowing: Narrowing) : AbstractValueUsageTransformer(ctx.irBuiltIns) {
        /** The temporaries that got the type of the variable, with the type that Kotlin reads them at; lookups only. */
        private val retyped = java.util.IdentityHashMap<IrVariable, IrType>()

        override fun visitVariable(declaration: IrVariable): IrVariable {
            val v = super.visitVariable(declaration)
            val cast = narrowing.of(v.initializer)
            if (cast != null && !v.isVar && v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && v.type == cast.typeOperand) {
                retyped[v] = v.type
                v.type = cast.argument.type
                v.initializer = cast.argument
            }
            return v
        }

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            val narrow = retyped[expression.symbol.owner as? IrVariable ?: return expression] ?: return expression
            // a second smart cast, of the null check
            expression.type = expression.symbol.owner.type
            return cast(expression, narrow)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            super.visitTypeOperator(expression)
            // `tmp` of `q?.second` is a smart cast of its own behind the null check: one cast, from the variable
            val inner = expression.argument as? IrTypeOperatorCall
            if (expression.operator == IrTypeOperator.IMPLICIT_CAST && narrowing.of(inner) != null) expression.argument = inner!!.argument
            return expression
        }

        override fun IrExpression.useAs(type: IrType): IrExpression {
            val c = narrowing.of(this) ?: return this
            // a list that is printed or compared as an `Any` is not copied; a tuple is, as `x as Pair<String, Int>` of the `Any` would fail
            val asAny = TypeMapper.isAny(type) && !TypeMapper.isTuple(c.typeOperand) && c.typeOperand.makeNotNull().let { !TypeMapper.isEntry(it) && !TypeMapper.isIndexedValue(it) }
            return if (asAny || narrowing.sameGo(c.argument.type, type)) c.argument else this
        }

        override fun IrExpression.useAsValueArgument(expression: IrFunctionAccessExpression, parameter: IrValueParameter): IrExpression {
            if (narrowing.of(this) == null) return this
            val f = expression.symbol.owner
            if (f is IrSimpleFunction && f.kotlinFqName.asString().let { it == "kotlin.internal.ir.EQEQ" || it == "kotlin.internal.ir.EQEQEQ" }) return (this as IrTypeOperatorCall).argument
            val own = (f.typeParameters.ifEmpty { (f.parent as? IrClass)?.takeIf { f !is IrSimpleFunction }?.typeParameters.orEmpty() })
            val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
            for ((i, p) in own.withIndex()) expression.typeArguments.getOrNull(i)?.let { map[p.symbol] = it }
            return useAs(parameter.type.substitute(map))
        }

        override fun useAsVarargElement(element: IrExpression, expression: org.jetbrains.kotlin.ir.expressions.IrVararg): IrExpression = element.useAs(expression.varargElementType)

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            super.visitStringConcatenation(expression)
            for ((i, a) in expression.arguments.withIndex()) narrowing.of(a)?.let { expression.arguments[i] = it.argument }
            return expression
        }

        override fun visitCall(expression: IrCall): IrExpression {
            super.visitCall(expression)
            val f = expression.symbol.owner
            if (f.parameters.firstOrNull()?.kind != IrParameterKind.DispatchReceiver) return expression
            val receiver = narrowing.of(expression.arguments[0]) ?: return expression
            val owner = supertypeOf(receiver.argument.type.makeNotNull(), f.parentAsClass) as? IrSimpleType ?: return expression
            val r = f.returnType
            if (TypeMapper.isComparator(owner)) return expression
            // a function that takes more than the declared one cannot be called through it
            if (FuncTypes.isFunctionType(owner)) {
                val (a, b) = owner.arguments to (receiver.typeOperand as IrSimpleType).arguments
                if (a.size != b.size || (0 until a.size - 1).any { !narrowing.sameGo((a[it] as? IrTypeProjection)?.type ?: return expression, (b[it] as? IrTypeProjection)?.type ?: return expression) }) return expression
            }
            if (!mentions(r, f.parentAsClass)) {
                expression.arguments[0] = smartCast(receiver.argument)
                return expression
            }
            val k = f.parentAsClass.typeParameters.indexOfFirst { it.symbol == r.classifierOrNull }
            val wide = (owner.arguments.getOrNull(k) as? IrTypeProjection)?.type?.let { if (r.isMarkedNullable()) it.makeNullable() else it } ?: return expression
            val narrow = expression.type
            expression.arguments[0] = smartCast(receiver.argument)
            expression.type = wide
            return if (narrowing.sameGo(wide, narrow)) expression.also { it.type = narrow } else cast(expression, narrow)
        }

        /** [read], a variable that may be declared nullable, where Kotlin knows that it is not null. */
        private fun smartCast(read: IrExpression): IrExpression = if (read.type.isMarkedNullable()) cast(read, read.type.makeNotNull()) else read

        private fun mentions(t: IrType, c: IrClass): Boolean =
            c.typeParameters.any { it.symbol == t.classifierOrNull } || (t as? IrSimpleType)?.arguments.orEmpty().any { it is IrTypeProjection && mentions(it.type, c) }
    }

    /** The smart casts of a `Pair`, a `Triple`, a `Map.Entry` or an `IndexedValue` that [Reads] leaves: the value is built again. */
    private class Rebuild(private val ctx: GoktContext, private val narrowing: Narrowing, private val mapEntry: IrSimpleFunctionSymbol?) : IrElementTransformerVoid() {
        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            val c = narrowing.of(expression) ?: return expression
            return rebuilt(c.argument, c.typeOperand) ?: expression
        }

        /** [read] as a value of the narrower type [to], null when it cannot be built. [read] has no effect and is copied. */
        private fun rebuilt(read: IrExpression, to: IrType): IrExpression? {
            val from = read.type
            if (!narrowing.narrows(from, to) || from.classFqName != to.classFqName) return null
            val c = to.classOrNull?.owner ?: return null
            val names = when (c.kotlinFqName.asString()) {
                "kotlin.Pair" -> listOf("first", "second")
                "kotlin.Triple" -> listOf("first", "second", "third")
                "kotlin.collections.Map.Entry" -> listOf("key", "value")
                INDEXED -> listOf("index", "value")
                else -> return null
            }
            // the index has the type `Int`, which is no type argument
            val fixed = if (c.kotlinFqName.asString() == INDEXED) listOf(ctx.irBuiltIns.intType) else emptyList()
            val wide = fixed + (args(from) ?: return null)
            val narrow = fixed + (args(to) ?: return null)
            val (start, end) = read.startOffset to read.endOffset
            val parts = names.mapIndexed { i, n ->
                val get = c.declarations.filterIsInstance<org.jetbrains.kotlin.ir.declarations.IrProperty>().firstOrNull { it.name.asString() == n }?.getter ?: return null
                val g = IrCallImpl.fromSymbolOwner(start, end, wide[i], get.symbol).apply {
                    origin = IrStatementOrigin.GET_PROPERTY
                    arguments[0] = copy(read).let { if (from.isMarkedNullable()) cast(it, from.makeNotNull()) else it }
                }
                if (narrowing.sameGo(wide[i], narrow[i])) g.also { it.type = narrow[i] } else rebuilt(g, narrow[i]) ?: cast(g, narrow[i])
            }
            val made: IrFunctionAccessExpression = if (c.kotlinFqName.asString() == "kotlin.collections.Map.Entry") IrCallImpl.fromSymbolOwner(start, end, to.makeNotNull(), mapEntry ?: return null)
                else IrConstructorCallImpl.fromSymbolOwner(start, end, to.makeNotNull(), c.constructors.first().symbol)
            narrow.drop(fixed.size).forEachIndexed { i, t -> made.typeArguments[i] = t }
            parts.forEachIndexed { i, p -> made.arguments[i] = p }
            if (!from.isMarkedNullable() || !to.isMarkedNullable()) return made
            val b = ctx.irBuiltIns
            val isNull = IrCallImpl.fromSymbolOwner(start, end, b.booleanType, b.eqeqSymbol).apply {
                origin = IrStatementOrigin.EQEQ
                arguments[0] = copy(read)
                arguments[1] = IrConstImpl.constNull(start, end, b.nothingNType)
            }
            return IrWhenImpl(start, end, to, IrStatementOrigin.IF).apply {
                branches += IrBranchImpl(start, end, isNull, IrConstImpl.constNull(start, end, b.nothingNType))
                branches += org.jetbrains.kotlin.ir.expressions.impl.IrElseBranchImpl(start, end, IrConstImpl.boolean(start, end, b.booleanType, true), made)
            }
        }

        private fun args(t: IrType): List<IrType>? = (t as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }

        private fun copy(e: IrExpression): IrExpression = when (e) {
            is IrGetValue -> IrGetValueImpl(e.startOffset, e.endOffset, e.type, e.symbol, e.origin)
            is IrTypeOperatorCall -> cast(copy(e.argument), e.typeOperand)
            else -> { e as IrCall; IrCallImpl.fromSymbolOwner(e.startOffset, e.endOffset, e.type, e.symbol).apply { origin = e.origin; arguments[0] = copy(e.arguments[0]!!) } }
        }
    }

    companion object {
        private const val INDEXED = "kotlin.collections.IndexedValue"

        private val COVARIANT = setOf(
            "kotlin.Pair", "kotlin.Triple", "kotlin.collections.Map.Entry", INDEXED, "kotlin.collections.List", "kotlin.collections.Collection", "kotlin.collections.Set", "kotlin.collections.Map",
            "kotlin.sequences.Sequence",
        )

        private fun cast(e: IrExpression, to: IrType): IrTypeOperatorCallImpl = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, to, IrTypeOperator.IMPLICIT_CAST, to, e)

        /** The number of the component of a tuple, an entry or an `IndexedValue` that [f] reads (`first`, `component1()`, `key`), null for any other function. It is also the number of the type argument, but for an `IndexedValue`, whose value is 1. */
        internal fun component(f: IrSimpleFunction): Int? {
            val c = f.parent as? IrClass ?: return null
            if (c.kotlinFqName.asString().let { it != "kotlin.Pair" && it != "kotlin.Triple" && it != "kotlin.collections.Map.Entry" && it != INDEXED }) return null
            return COMPONENTS[f.name.asString()]
        }

        private val COMPONENTS = mapOf("<get-index>" to 0, "<get-first>" to 0, "component1" to 0, "<get-key>" to 0, "<get-second>" to 1, "component2" to 1, "<get-value>" to 1, "<get-third>" to 2, "component3" to 2)
    }
}
