package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.MapKeys
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * P-857: `sequence + collection` where Go cannot take the collection as it is: it is the sequence of its own elements, `sequence + collection.asSequence()`, which code generation converts
 * lazily to the element type of the result (`IrToGo.sequenceAdapter`).
 *
 * - a set, an array or a list of another Go element type (`anys + setOf(1)`): the first two are never copied to a wider type, and the list need not be;
 * - a set of keys that Go does not compare (`rt.HashSet`), which is no Go map;
 * - a `MutableList`, whose `asSequence()` reads the list when it is walked: `val s = a + list; list.add(1); s.toList()` has the new element, as in Kotlin.
 *
 * It runs after the program's own inline functions are in place (their `T` is the type of the call then) and before the inliner of the stdlib, whose `asSequence` of a `MutableList` is inline.
 */
class SequencePlusLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        val rewriter = Rewriter(ctx)
        for (file in module.files) file.transformChildrenVoid(rewriter)
    }

    private class Rewriter(ctx: GoktContext) : IrElementTransformerVoid() {
        /** `asSequence()` of the stdlib by the class of its receiver. Lookups only. */
        @OptIn(InternalSymbolFinderAPI::class)
        private val asSequence: Map<String, IrSimpleFunctionSymbol> by lazy {
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(PACKAGE, Name.identifier("asSequence")))
                .mapNotNull { s -> s.owner.parameters.singleOrNull()?.type?.fq()?.let { it to s } }.toMap()
        }

        /** `Sequence<T>.plus(elements: Sequence<T>)`. */
        @OptIn(InternalSymbolFinderAPI::class)
        private val plusSequence: IrSimpleFunctionSymbol? by lazy {
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(PACKAGE, Name.identifier("plus"))).firstOrNull { s -> s.owner.parameters.getOrNull(1)?.type?.let(TypeMapper::isSequence) == true }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            super.visitCall(expression)
            val callee = expression.symbol.owner
            if (callee.name.asString() != "plus" || (callee.parent as? IrPackageFragment)?.packageFqName != PACKAGE) return expression
            val declared = callee.parameters.getOrNull(1)?.type ?: return expression
            // `+ element` and `+ sequence` have the parameters `T` and `Sequence<T>`
            if (declared.classOrNull == null || TypeMapper.isSequence(declared)) return expression
            val collection = expression.arguments[1] ?: return expression
            val given = given(collection)
            // neither is converted on its way into a parameter of an inlined function; the variable is typed as the parameter, but holds what was given
            val own = if (TypeMapper.isSet(given) || ProgramGenerics.arrayElement(given) != null) given else collection.type
            if (own.isMarkedNullable()) return expression
            val source = when {
                TypeMapper.isMutableList(own) -> "kotlin.collections.MutableList"
                // the set of a data class has no `asSequence()`: code generation says so, for the `+` that the program has
                TypeMapper.isSet(own) && MapKeys.keyedType(own) == null -> "kotlin.collections.Set"
                ProgramGenerics.arrayElement(own) != null -> "kotlin.ArraySource"
                TypeMapper.isArrayDeque(own) -> "kotlin.collections.Iterable"
                // a literal is written with the wider type instead: `anys + listOf(1, 2)` is `slices.Values([]any{1, 2})`
                TypeMapper.isSliceView(own) && !isLiteral(collection) -> own.fq()!!
                else -> return expression
            }
            val element = ProgramGenerics.argument(own, 0) ?: return expression
            val wide = expression.typeArguments[0] ?: return expression
            if (!TypeMapper.isMutableList(own) && !(TypeMapper.isHashed(own) && !TypeMapper.isLinked(own)) && !ProgramGenerics.argumentsDiffer(element, wide)) return expression
            val sequence = sequenceOf(collection, source, element) ?: return expression
            val concat = plusSequence ?: return expression
            return IrCallImpl.fromSymbolOwner(expression.startOffset, expression.endOffset, expression.type, concat).also {
                it.origin = expression.origin
                it.typeArguments[0] = wide
                it.arguments[0] = expression.arguments[0]
                it.arguments[1] = sequence
            }
        }

        /** The type of the value that [e] is: that of the argument, for a parameter of an inlined function. */
        private fun given(e: IrExpression): IrType {
            if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && !e.argument.type.isMarkedNullable()) return given(e.argument)
            val v = (e as? IrGetValue)?.symbol?.owner as? IrVariable
            return v?.takeIf { !it.isVar && it.origin != IrDeclarationOrigin.DEFINED }?.initializer?.let(::given) ?: e.type
        }

        /** `listOf(1, 2)`. */
        private fun isLiteral(e: IrExpression): Boolean = e is IrCall && e.symbol.owner.kotlinFqName.asString() == "kotlin.collections.listOf" && (e.arguments.singleOrNull() as? IrVararg)?.elements?.none { it is IrSpreadElement } == true

        private fun sequenceOf(collection: IrExpression, receiver: String, element: IrType): IrExpression? {
            val f = asSequence[receiver] ?: return null
            val type = f.owner.returnType.substitute(f.owner.typeParameters, listOf(element))
            return IrCallImpl.fromSymbolOwner(collection.startOffset, collection.endOffset, type, f).also {
                it.typeArguments[0] = element
                it.arguments[0] = collection
            }
        }
    }

    private companion object {
        val PACKAGE = FqName("kotlin.sequences")
    }
}
