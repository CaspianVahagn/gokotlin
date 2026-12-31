package gokotlin.backend

import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.supertypeAs
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.makeNotNull

/**
 * P-781: the instantiations of a generic class or interface of the program. Kotlin's `Box<out T>` is covariant (`Sink<in T>` contravariant), Go's `*Box[*Sq]` and `*Box[Shape]`
 * are two types. Every value of the static type `Box<Shape>` is made with that type argument ([gokotlin.backend.lower.WiderClassArguments]); one that exists with another is reported.
 */
internal object ProgramGenerics {
    /** The type argument [i] of [t], or null for a star projection. */
    fun argument(t: IrType, i: Int): IrType? = ((t as? IrSimpleType)?.arguments?.getOrNull(i) as? IrTypeProjection)?.type

    /** True when the type arguments [a] and [b] have two different Go types. */
    fun argumentsDiffer(a: IrType, b: IrType): Boolean {
        val x = TypeMapper.typeArgument(a) ?: return false
        val y = TypeMapper.typeArgument(b) ?: return false
        return x != y
    }

    /** The class of the program that [t] instantiates with type arguments that its Go type has (no star projection, no use-site variance), or null. */
    fun instantiated(t: IrType): IrClass? = TypeMapper.userClass(t)?.takeIf { it.typeParameters.isNotEmpty() && !TypeMapper.isErased(t) }

    /** P-784: the element type of [t], an `Array<E>` (nullable or not, also `Array<out E>`); null for any other type and for `Array<*>`. */
    fun arrayElement(t: IrType): IrType? = if ((t as? IrSimpleType)?.classFqName?.asString() == "kotlin.Array") argument(t, 0) else null

    /** The class of [t] when each of its instantiations is a Go type of its own and a value is not copied from the one to the other: [instantiated], or `Array` (P-784), a Go slice of its element type. */
    fun invariantInGo(t: IrType): IrClass? = instantiated(t) ?: if (arrayElement(t) != null) t.classOrNull?.takeIf { it.isBound }?.owner else null

    /** The indexes of the type arguments of [to], an instantiated class of the program or an array, whose Go type is another one in [from], a subtype of it. */
    fun differingArguments(from: IrType, to: IrType): List<Int> {
        val c = invariantInGo(to) ?: return emptyList()
        val own = supertypeAs(from.makeNotNull(), c) ?: return emptyList()
        if (TypeMapper.isErased(own)) return emptyList()
        return c.typeParameters.indices.filter { i -> argumentsDiffer(argument(own, i) ?: return@filter false, argument(to, i) ?: return@filter false) }
    }

    /**
     * True when a value of the Kotlin type [from] is used as a [to] and a class of the program, or an array, in it has another type argument there: `Box<Sq>` as `Box<Shape>`, `List<Box<Sq>>` as
     * `Iterable<Box<Shape>>`, `Ok<Sq>` as `Res<Shape>`, `Array<Sq>` as `Array<out Shape>`, `Lazy<Sq>` as `Lazy<Shape>`. Not for a [to] that is erased (`Box<*>`, `Any`).
     */
    fun differ(from: IrType, to: IrType): Boolean {
        if (from == to || TypeMapper.isTypeParam(from) || TypeMapper.isTypeParam(to)) return false
        val target = to as? IrSimpleType ?: return false
        if (target.arguments.isEmpty()) return false
        // P-789: a list, a map or a `Lazy` of `func()` where one of `func() struct{}` is expected
        if (TypeMapper.hasUnitResult(to) && !FuncTypes.isFunctionType(to) && !TypeMapper.hasUnitResult(from)) return true
        if (TypeMapper.userClass(to) != null || arrayElement(to) != null) return differingArguments(from, to).isNotEmpty()
        // P-859: the `Lazy<R>` that a property has of a `lazy { object : R { .. } }`
        if (TypeMapper.isLazy(to) && TypeMapper.isLazy(from)) return argumentsDiffer(argument(from, 0) ?: return false, argument(to, 0) ?: return false)
        val c = target.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        val own = supertypeAs(from.makeNotNull(), c) ?: return false
        return target.arguments.indices.any { i -> differ(argument(own, i) ?: return@any false, argument(to, i) ?: return@any false) }
    }
}
