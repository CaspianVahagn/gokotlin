package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-720: which stdlib interfaces that are a bound of a type parameter are its Go constraint: `AutoCloseable`, `Closeable`, `Iterator`, `Comparator`, `Iterable`, `Throwable`
 * and the stdlib exceptions, where the declaration needs it. It does where it calls a member of the bound on a `T` or gives a `T` to something that takes the bound; a
 * declaration that only keeps and hands back its `T` stays `[T any]`, the Go that it always had. An exception needs it only for members and intrinsics: a `T` given to a
 * `Throwable` is `rt.Widen[rt.Throwable](t)` (P-222). A list, a set or a range is an `Iterable` in Kotlin and has no `Iterator()` in Go, so `[T any]` also takes them; a
 * call that gives a list to a `T` that is used as an `Iterable` is reported ([BoundArguments]).
 */
object StdlibBounds {
    fun isConstraint(tp: IrTypeParameter, bound: IrType): Boolean = isStdlib(bound) && needs(tp, bound, HashSet())

    private fun isStdlib(bound: IrType): Boolean {
        if ((bound as? IrSimpleType)?.arguments?.any { it is IrStarProjection } == true) return false // `rt.Iterator[*]` has no Go form
        return isIterable(bound) || TypeMapper.isIterator(bound) || TypeMapper.isComparator(bound) || TypeMapper.isException(bound) ||
            bound.classFqName?.asString().let { it == "kotlin.AutoCloseable" || it == "kotlin.Closeable" }
    }

    /** True when [type] is a type parameter whose Go constraint is the class of [expected] or one below it. */
    fun isBoundOf(type: IrType, expected: IrType): Boolean {
        val tp = TypeMapper.typeParameter(type) ?: return false
        val cls = expected.classOrNull ?: return false
        return tp.superTypes.any { it.isSubtypeOfClass(cls) && isConstraint(tp, it) }
    }

    /** The bound of [tp], not nullable, that is its only Go constraint and can stand as its type argument: an interface of the program or of `rt`; null for any other. */
    fun constraintType(tp: IrTypeParameter): IrType? = tp.superTypes.singleOrNull()?.takeIf { TypeMapper.userClass(it) != null && TypeMapper.isInterface(it) || isConstraint(tp, it) }?.makeNotNull()

    fun isIterable(type: IrType): Boolean = type.classFqName?.asString() == "kotlin.collections.Iterable"

    private fun needs(tp: IrTypeParameter, bound: IrType, seen: MutableSet<IrTypeParameter>): Boolean {
        if (!seen.add(tp)) return false
        var used = false
        val exception = TypeMapper.isException(bound)
        val returns = HashMap<IrReturnTargetSymbol, IrType>() // lookups only
        fun plain(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) plain(e.argument) else e
        fun isValue(e: IrExpression?) = e != null && TypeMapper.typeParameter(plain(e).type) === tp
        /** A type of the standard library that the bound is: what a `T` is given to as its bound. */
        fun isBound(type: IrType): Boolean {
            val name = type.classFqName?.asString() ?: return false
            return name.startsWith("kotlin.") && name != "kotlin.Any" && name != "kotlin.Comparable" && type.classOrNull?.let { bound.isSubtypeOfClass(it) } == true
        }
        /** [type] has `T` where a class that needs its constraint has the type parameter: `Box<T>` of a `class Box<T : AutoCloseable>` that closes its `T`. */
        fun handsOn(type: IrType): Boolean {
            val t = type as? IrSimpleType ?: return false
            val cls = t.classOrNull?.takeIf { it.isBound }?.owner
            return t.arguments.withIndex().any { (i, a) ->
                val argument = (a as? IrTypeProjection)?.type ?: return@any false
                val other = cls?.typeParameters?.getOrNull(i)
                (TypeMapper.typeParameter(argument) === tp && other != null && other !== tp && other.superTypes.any { isStdlib(it) && needs(other, it, seen) }) || handsOn(argument)
            }
        }
        fun takes(type: IrType): Boolean {
            val other = TypeMapper.typeParameter(type) ?: return false
            return other !== tp && other.superTypes.any { isStdlib(it) && needs(other, it, seen) }
        }
        val owner = tp.parent as IrElement
        if (owner is IrClass && owner.superTypes.any(::handsOn)) used = true
        owner.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (!used) element.acceptChildrenVoid(this)
            }
            override fun visitFunction(declaration: IrFunction) {
                returns[declaration.symbol] = declaration.returnType
                if (handsOn(declaration.returnType) || declaration.parameters.any { it.kind != IrParameterKind.DispatchReceiver && handsOn(it.type) }) used = true
                visitElement(declaration)
            }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                val callee = expression.symbol.owner
                for ((i, a) in expression.arguments.withIndex()) {
                    if (!isValue(a)) continue
                    val parameter = callee.parameters.getOrNull(i) ?: continue
                    val declaring = (callee.parent as? IrClass)?.takeIf { parameter.kind == IrParameterKind.DispatchReceiver }
                    if (declaring != null) {
                        // a member of the bound, not one of `Any`, which `[T any]` has too
                        if (callee.name.asString() !in ANY_MEMBERS && isBound(declaring.defaultType)) used = true
                    } else if (isBound(parameter.type) && (!exception || callee.hasAnnotation(INTRINSIC)) || takes(parameter.type)) used = true
                }
                visitElement(expression)
            }
            override fun visitVariable(declaration: IrVariable) {
                if (!exception && isValue(declaration.initializer) && isBound(declaration.type) || handsOn(declaration.type)) used = true
                visitElement(declaration)
            }
            override fun visitField(declaration: IrField) {
                if (handsOn(declaration.type)) used = true
                visitElement(declaration)
            }
            override fun visitReturn(expression: IrReturn) {
                if (!exception && isValue(expression.value) && returns[expression.returnTargetSymbol]?.let(::isBound) == true) used = true
                visitElement(expression)
            }
        })
        return used
    }

    private val ANY_MEMBERS = setOf("toString", "hashCode", "equals")
    private val INTRINSIC = FqName("gokotlin.internal.GoIntrinsic")
}
