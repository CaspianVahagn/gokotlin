package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import org.jetbrains.kotlin.backend.common.lower.AbstractValueUsageTransformer
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-775: a value of a type parameter whose bound is a collection (`T : List<Int>`, `C : Collection<T>`) used as that collection. The Go type parameter is `any`, as Go has no constraint
 * that takes both `[]int` and the `*[]int` of a `MutableList`; the value is cast to its bound where a collection is expected (`x.size` is `len(rt.AsList[int](rt.Erase(x), ..))`), and
 * every later pass sees the collection. A `T` that is only kept, compared, printed or handed back stays a `T`.
 *
 * It runs after the inliners: an inlined body has the types of its call.
 *
 * The cast succeeds when the Go type of the type argument is the one of the bound, or the box of that slice. Kotlin takes more: a `List<Circle>` for a `T : List<Shape>`, a set for a
 * `C : Collection<T>`. A call that gives such a type argument to a declaration that casts is made with the bound as the type argument, or reported when a `T` comes back ([Arguments]).
 */
class CollectionBounds : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val files = module.files.filter(UserCode::isUser)
        val casts = Casts(ctx.irBuiltIns)
        for (f in files) f.transformChildrenVoid(casts)
        val arguments = Arguments(casts.cast, ctx)
        if (files.any(arguments::mentionsCollectionBound)) TypeMapper.withIdentityNames { for (f in files) arguments.check(f) }
        for (f in files) arguments.record(f)
    }

    private class Casts(builtIns: IrBuiltIns) : AbstractValueUsageTransformer(builtIns) {
        /** The type parameters whose values are cast; lookups only. */
        val cast = HashSet<IrTypeParameter>()

        override fun IrExpression.useAs(type: IrType): IrExpression {
            val target = boundFor(this.type, type) ?: return this
            cast += TypeMapper.typeParameter(this.type)!!
            return IrTypeOperatorCallImpl(startOffset, endOffset, target, IrTypeOperator.IMPLICIT_CAST, target, this)
        }

        /** The inliner casts the argument of an inlined function to the type of the parameter (`Iterable<Int>`): from the bound. */
        override fun IrExpression.useInTypeOperator(operator: IrTypeOperator, typeOperand: IrType): IrExpression =
            if (operator == IrTypeOperator.IMPLICIT_CAST) useAs(typeOperand) else this

        /** The type of the parameter at this call: `listOf<List<Int>>(t)` stores a list, `listOf(t)` a `T`. */
        override fun IrExpression.useAsValueArgument(expression: IrFunctionAccessExpression, parameter: IrValueParameter): IrExpression =
            if (TypeMapper.typeParameter(this.type) == null) this else useAs(parameter.type.substitute(substitution(expression)))
    }

    /** Replaces or reports the type arguments whose Go values the casts of the declaration do not take. */
    private class Arguments(private val cast: Set<IrTypeParameter>, private val ctx: GoktContext) {
        fun mentionsCollectionBound(file: IrFile): Boolean {
            var found = false
            file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                override fun visitTypeParameter(declaration: IrTypeParameter) { if (declaration.superTypes.any(::isCollection)) found = true }
                override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                    if (parametersOf(expression).any { tp -> tp.superTypes.any(::isCollection) }) found = true
                    visitElement(expression)
                }
            })
            return found
        }

        /** The declarations of [file] whose casts a program must know of that has only the header of this library ([GoktContext.boundCasts]). */
        fun record(file: IrFile) = file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitTypeParameter(declaration: IrTypeParameter) {
                if (collectionBounds(declaration).isNotEmpty() && casts(declaration)) ctx.boundCasts.getOrPut(recordedAt(declaration)) { ArrayList() } += declaration.name.asString()
            }
        })

        fun check(file: IrFile) = file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                val callee = (expression as? IrCall)?.symbol?.owner
                for ((i, tp) in parametersOf(expression).withIndex()) {
                    val argument = expression.typeArguments.getOrNull(i) ?: continue
                    val bound = refused(tp, argument, substitution(expression)) ?: continue
                    if (callee != null && TypeMapper.map(bound.makeNotNull()) != null && onlyTakes(callee, tp)) expression.typeArguments[i] = bound else report(tp, argument, bound, file, expression.startOffset)
                }
                visitElement(expression)
            }

            // the constructor call of a superclass has the type arguments, an interface has none
            override fun visitClass(declaration: IrClass) {
                for (s in declaration.superTypes) {
                    val c = s.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { it.kind == ClassKind.INTERFACE } ?: continue
                    val map = classArguments(s)
                    for (tp in c.typeParameters) {
                        val argument = map[tp.symbol] ?: continue
                        refused(tp, argument, map)?.let { report(tp, argument, it, file, declaration.startOffset) }
                    }
                }
                visitElement(declaration)
            }
        })

        /** The bound of [tp], for the type arguments [map], that the values of [argument] cannot be cast to although the declaration does; null when all is well. */
        private fun refused(tp: IrTypeParameter, argument: IrType, map: Map<IrTypeParameterSymbol, IrType>): IrType? {
            if (argument.isNothing() || argument.isNullableNothing()) return null
            return collectionBounds(tp).map { it.substitute(map) }.firstOrNull { !takes(it, argument) }?.takeIf { casts(tp) }
        }

        /**
         * True when [f] has `T` only as the type of parameters (`fun <T : List<Shape>> areas(x: T): Int`): called with the bound itself as the type argument, it converts the argument as
         * a parameter of that type does (`rt.WidenList[Shape](squares)`), and the caller cannot tell.
         */
        private fun onlyTakes(f: IrSimpleFunction, tp: IrTypeParameter): Boolean =
            !mentions(f.returnType, tp) && (f.parameters.map { it.type } + f.typeParameters.flatMap { it.superTypes }).all { TypeMapper.typeParameter(it) === tp || !mentions(it, tp) }

        private fun mentions(type: IrType, tp: IrTypeParameter): Boolean =
            TypeMapper.typeParameter(type) === tp || (type as? IrSimpleType)?.arguments.orEmpty().any { it is IrTypeProjection && mentions(it.type, tp) }

        private fun report(tp: IrTypeParameter, argument: IrType, bound: IrType, file: IrFile, offset: Int) {
            val fe = file.fileEntry
            val at = offset.coerceAtLeast(0)
            val owner = (tp.parent as? IrDeclarationWithName)?.name
            val (given, wanted) = TypeMapper.typeText(argument) to TypeMapper.typeText(bound)
            val why = if (TypeMapper.map(bound.makeNotNull()) == null) "which has no Go type; bound ${tp.name} by $given"
            else "and a $given is another Go type; declare it with the type ${wanted.substringBefore('<')}<...> instead of ${tp.name}, or give it a $wanted"
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at) + 1, fe.getColumnNumber(at) + 1,
                "unsupported: $given as the type argument ${tp.name} of $owner: its body uses a ${tp.name} as a $wanted, $why"))
        }

        /** The Go value of [argument] is one of [bound], or the box (`*[]int`) of that slice; of a type parameter, one of its bounds. */
        private fun takes(bound: IrType, argument: IrType): Boolean {
            TypeMapper.typeParameter(argument)?.let { p -> return collectionBounds(p).any { takes(bound, it) } }
            val b = TypeMapper.map(bound.makeNotNull()) ?: return false
            val a = TypeMapper.map(argument.makeNotNull())
            return a == b || TypeMapper.isSliceType(b) && a == GoType.Pointer(b)
        }

        private val known = HashMap<IrTypeParameter, Boolean>() // lookups only

        /** True when the declaration of [tp] casts a value of it to the bound, or gives it to one that does; the header of a library, which has no bodies, records it. */
        private fun casts(tp: IrTypeParameter): Boolean = known.getOrPut(tp) {
            known[tp] = false
            val owner = tp.parent as? IrTypeParametersContainer ?: return@getOrPut tp in cast
            if (HeaderDeclarations.inHeader(owner)) return@getOrPut HeaderDeclarations.recordedName(recordedAt(tp), CASTS_ROLE)?.split(',')?.contains(tp.name.asString()) == true
            tp in cast || handsOn(tp, owner)
        }

        /** The declaration with the Go names of the owner of [tp]: the property of an accessor. */
        private fun recordedAt(tp: IrTypeParameter): IrDeclaration = (tp.parent as? IrSimpleFunction)?.correspondingPropertySymbol?.owner ?: tp.parent as IrDeclaration

        private fun handsOn(tp: IrTypeParameter, owner: IrTypeParametersContainer): Boolean {
            var found = false
            fun given(parameters: List<IrTypeParameter>, arguments: List<IrType?>) {
                for ((i, p) in parameters.withIndex()) if (arguments.getOrNull(i)?.let(TypeMapper::typeParameter) === tp && p !== tp && collectionBounds(p).isNotEmpty() && casts(p)) found = true
            }
            owner.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                    given(parametersOf(expression), expression.typeArguments)
                    visitElement(expression)
                }
                override fun visitClass(declaration: IrClass) {
                    for (s in declaration.superTypes) s.classOrNull?.takeIf { it.isBound }?.owner?.let { c -> given(c.typeParameters, (s as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.type }) }
                    visitElement(declaration)
                }
            })
            return found
        }
    }

    companion object {
        /** P-775: `casts=T,C` in a library header: the type parameters of the declaration whose values its bodies cast to their collection bound. */
        const val CASTS_ROLE = "casts"

        /** A collection that is no interface in Go; `Iterable` is one ([gokotlin.backend.codegen.StdlibBounds]). */
        private val COLLECTIONS = listOf("Collection", "MutableCollection", "List", "MutableList", "ArrayDeque", "Set", "MutableSet", "Map", "MutableMap", "LinkedHashSet", "LinkedHashMap").map { "kotlin.collections.$it" }.toSet()

        private fun isCollection(t: IrType): Boolean = t.fq() in COLLECTIONS

        /** The collections that bound [tp], also those of a type parameter that is its bound (`S : List<Int>, T : S`). */
        private fun collectionBounds(tp: IrTypeParameter): List<IrType> {
            val out = ArrayList<IrType>()
            fun add(p: IrTypeParameter) { for (b in p.superTypes) TypeMapper.typeParameter(b)?.let(::add) ?: if (isCollection(b)) out += b else {} } // Kotlin rejects a cycle of bounds
            add(tp)
            return out
        }

        /** The collection bound of the type parameter that [type] is, where a value of the type [expected], a collection or an `Iterable`, is needed; null for any other use. */
        internal fun boundFor(type: IrType, expected: IrType): IrType? {
            val tp = TypeMapper.typeParameter(type) ?: return null
            val cls = expected.classOrNull?.takeIf { expected.fq()?.startsWith("kotlin.collections.") == true } ?: return null
            return collectionBounds(tp).firstOrNull { it.isSubtypeOfClass(cls) }?.let { if (expected.isMarkedNullable() && (it.isMarkedNullable() || type.isMarkedNullable())) it.makeNullable() else it.makeNotNull() }
        }

        private fun parametersOf(e: IrMemberAccessExpression<*>): List<IrTypeParameter> = when (val f = e.symbol.takeIf { it.isBound }?.owner) {
            is IrConstructor -> (f.parent as IrClass).typeParameters + f.typeParameters
            is IrFunction -> f.typeParameters
            else -> emptyList()
        }

        /** The type arguments of the call [e] and, for a member, those of its receiver. */
        private fun substitution(e: IrMemberAccessExpression<*>): Map<IrTypeParameterSymbol, IrType> {
            val map = HashMap<IrTypeParameterSymbol, IrType>()
            val f = e.symbol.takeIf { it.isBound }?.owner as? IrFunction
            if (f != null && f !is IrConstructor && f.dispatchReceiverParameter != null) e.arguments.firstOrNull()?.type?.let { map += classArguments(it) }
            for ((i, p) in parametersOf(e).withIndex()) e.typeArguments.getOrNull(i)?.let { map[p.symbol] = it }
            return map
        }

        /** The arguments of the class type [type] and of its supertypes (`xs.add(x)` of an `ArrayList<T>`: the `E` of `MutableList<E>`). */
        private fun classArguments(type: IrType): Map<IrTypeParameterSymbol, IrType> {
            val map = HashMap<IrTypeParameterSymbol, IrType>()
            fun add(t: IrType) {
                val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return
                for ((i, p) in c.typeParameters.withIndex()) ((t as IrSimpleType).arguments.getOrNull(i) as? IrTypeProjection)?.let { map[p.symbol] = it.type }
                for (s in c.superTypes) add(s.substitute(map))
            }
            add(type)
            return map
        }
    }
}
