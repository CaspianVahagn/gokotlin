package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.MapKeys
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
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
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNullableAny
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * The right side of `+` and `-` whose elements have another Go type than those of the result, or that Go cannot take as it is.
 *
 * P-857: `sequence + collection` where Go cannot take the collection as it is: it is the sequence of its own elements, `sequence + collection.asSequence()`, which code generation converts
 * lazily to the element type of the result (`IrToGo.sequenceAdapter`).
 *
 * - a set, an array or a list of another Go element type (`anys + setOf(1)`): the first two are never copied to a wider type, and the list need not be;
 * - a set of keys that Go does not compare (`rt.HashSet`), which is no Go map;
 * - a `MutableList`, whose `asSequence()` reads the list when it is walked: `val s = a + list; list.add(1); s.toList()` has the new element, as in Kotlin.
 *
 * P-873: `anys - listOf(1)`, `anys.removeAll(setOf(1))`: the stdlib asks the collection itself (`x !in elements`), and Go cannot ask a `[]int` for an `any`. The overload for an `Iterable`
 * reads the elements into a list of the wider type first; an array, and a `MutableList` that a sequence is without, go through their `asSequence()` to the one for a `Sequence`.
 *
 * It runs after the program's own inline functions are in place (their `T` is the type of the call then) and before the inliner of the stdlib, whose `asSequence` of a `MutableList` is inline.
 */
class CollectionOperandLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        for (file in module.files) file.transformChildrenVoid(Rewriter(ctx, file.fileEntry))
    }

    private class Rewriter(private val ctx: GoktContext, private val entry: IrFileEntry) : IrElementTransformerVoid() {
        /** `asSequence()` of the stdlib by the class of its receiver. Lookups only. */
        @OptIn(InternalSymbolFinderAPI::class)
        private val asSequence: Map<String, IrSimpleFunctionSymbol> by lazy {
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(PACKAGE, Name.identifier("asSequence")))
                .mapNotNull { s -> s.owner.parameters.singleOrNull()?.type?.fq()?.let { it to s } }.toMap() +
                overloads(PACKAGE, Name.identifier("setAsSequence")).map { "kotlin.collections.SetLike" to it }
        }

        /** `Sequence<T>.plus(elements: Sequence<T>)`. */
        @OptIn(InternalSymbolFinderAPI::class)
        private val plusSequence: IrSimpleFunctionSymbol? by lazy {
            ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(PACKAGE, Name.identifier("plus"))).firstOrNull { s -> s.owner.parameters.getOrNull(1)?.type?.let(TypeMapper::isSequence) == true }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            super.visitCall(expression)
            val callee = expression.symbol.owner
            val name = callee.name.asString()
            if (name in ASKING) return asking(expression, callee)
            if (name != "plus") return expression
            if ((callee.parent as? IrPackageFragment)?.packageFqName == KOTLIN) return arrays(expression, callee)
            if ((callee.parent as? IrPackageFragment)?.packageFqName != PACKAGE) return expression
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
                // the set of a data class has no `asSequence()` of Go: its elements are made of their keys (P-873)
                TypeMapper.isSet(own) -> if (MapKeys.keyedType(own) == null) "kotlin.collections.Set" else "kotlin.collections.SetLike"
                ProgramGenerics.arrayElement(own) != null -> "kotlin.ArraySource"
                TypeMapper.isArrayDeque(own) -> "kotlin.collections.Iterable"
                // a literal is written with the wider type instead: `anys + listOf(1, 2)` is `slices.Values([]any{1, 2})`
                TypeMapper.isSliceView(own) && !isLiteral(collection) -> own.fq()!!
                else -> return expression
            }
            val element = ProgramGenerics.argument(own, 0) ?: return expression
            val wide = expression.typeArguments[0] ?: return expression
            if (!TypeMapper.isMutableList(own) && !(TypeMapper.isHashed(own) && !TypeMapper.isLinked(own)) && MapKeys.keyedType(own) == null && !ProgramGenerics.argumentsDiffer(element, wide)) return expression
            val sequence = sequenceOf(collection, source, element) ?: return expression
            val concat = plusSequence ?: return expression
            return IrCallImpl.fromSymbolOwner(expression.startOffset, expression.endOffset, expression.type, concat).also {
                it.origin = expression.origin
                it.typeArguments[0] = wide
                it.arguments[0] = expression.arguments[0]
                it.arguments[1] = sequence
            }
        }

        /** P-873: `shapes + squares` of two arrays. */
        private fun arrays(expression: IrCall, callee: IrSimpleFunction): IrExpression {
            if (callee.typeParameters.size != 1 || callee.parameters.size != 2 || callee.parameters.any { ProgramGenerics.arrayElement(it.type) == null }) return expression
            val element = ProgramGenerics.arrayElement(given(expression.arguments[1] ?: return expression)) ?: return expression
            val wide = expression.typeArguments[0] ?: return expression
            if (!ProgramGenerics.argumentsDiffer(element, wide)) return expression
            val target = overloads(KOTLIN, Name.identifier("plusEach")).firstOrNull() ?: return expression
            return IrCallImpl.fromSymbolOwner(expression.startOffset, expression.endOffset, expression.type, target).also {
                it.origin = expression.origin
                it.typeArguments[0] = wide
                it.arguments[0] = expression.arguments[0]
                it.arguments[1] = expression.arguments[1]
            }
        }

        /** P-873: the call of `minus`, `removeAll`, `retainAll` or `-=` whose collection has another Go element type than the call. */
        private fun asking(expression: IrCall, callee: IrSimpleFunction): IrExpression {
            val pkg = (callee.parent as? IrPackageFragment)?.packageFqName
            if (pkg != PACKAGE && pkg != COLLECTIONS) return expression
            val receiver = callee.parameters.getOrNull(0)?.type?.classOrNull ?: return expression
            if (receiver.owner.kotlinFqName.asString() == "kotlin.collections.MapLike") return expression.also(::keysOfAnotherType)
            val declared = callee.parameters.getOrNull(1)?.type?.takeIf { callee.parameters.size == 2 }?.classOrNull ?: return expression
            val fq = callee.parameters[1].type.fq()
            if (fq !in ASKED && ProgramGenerics.arrayElement(callee.parameters[1].type) == null) return expression
            val collection = expression.arguments[1] ?: return expression
            val own = given(collection)
            if (own.isMarkedNullable()) return expression
            val array = ProgramGenerics.arrayElement(own)
            val element = array ?: ProgramGenerics.argument(own, 0) ?: return expression
            val wide = expression.typeArguments.getOrNull(0) ?: return expression
            if (!ProgramGenerics.argumentsDiffer(element, wide)) return expression
            val source = when {
                array != null -> "kotlin.ArraySource"
                TypeMapper.isMutableList(own) && pkg == PACKAGE -> "kotlin.collections.MutableList"
                else -> null
            }
            val taken = if (source == null) "kotlin.collections.Iterable" else "kotlin.sequences.Sequence"
            if (declared.owner.kotlinFqName.asString() == taken) return expression
            val target = overloads(pkg, callee.name).firstOrNull { f ->
                f.owner.parameters.size == 2 && f.owner.typeParameters.size == 1 && f.owner.parameters[0].type.classOrNull == receiver && f.owner.parameters[1].type.fq() == taken
            } ?: return expression
            val argument = if (source == null) collection else sequenceOf(collection, source, element) ?: return expression
            return IrCallImpl.fromSymbolOwner(expression.startOffset, expression.endOffset, expression.type, target).also {
                it.origin = expression.origin
                it.typeArguments[0] = wide
                it.arguments[0] = expression.arguments[0]
                it.arguments[1] = argument
            }
        }

        /**
         * `mapOf(listOf(1) to 2) - listOf(1)`: Kotlin takes the list for a collection of keys, which makes the key type `Any`, for which there is no Go map: one message at the call,
         * with the way out, for those of code generation about the type.
         */
        private fun keysOfAnotherType(expression: IrCall) {
            val keys = expression.typeArguments.getOrNull(0)?.takeIf { it.isAny() || it.isNullableAny() } ?: return
            val own = ProgramGenerics.argument(expression.arguments[0]?.type ?: return, 0) ?: return
            if (!ProgramGenerics.argumentsDiffer(own, keys)) return
            ctx.diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(expression.startOffset) + 1, entry.getColumnNumber(expression.startOffset) + 1,
                "unsupported: `-` of a map with something that is no key of its type (a collection on the right side is always a collection of keys, as in Kotlin, also where the keys are " +
                    "collections); to remove one key write `m.filterKeys { it != key }`"))
        }

        /** The functions of the stdlib by package and name. Lookups only. */
        private val byName = HashMap<Pair<FqName, Name>, List<IrSimpleFunctionSymbol>>()

        @OptIn(InternalSymbolFinderAPI::class)
        private fun overloads(pkg: FqName, name: Name): List<IrSimpleFunctionSymbol> =
            byName.getOrPut(pkg to name) { ctx.irBuiltIns.symbolFinder.findFunctions(CallableId(pkg, name)).toList() }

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
        val COLLECTIONS = FqName("kotlin.collections")
        val KOTLIN = FqName("kotlin")

        /** The functions that ask their collection for an element. */
        val ASKING = setOf("minus", "minusAssign", "removeAll", "retainAll")

        /** The types of a parameter that is asked as it is. */
        val ASKED = setOf("kotlin.collections.List", "kotlin.collections.MutableList", "kotlin.collections.Collection", "kotlin.collections.Set", "kotlin.collections.SetLike")
    }
}
