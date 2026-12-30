package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import gokotlin.goast.TypeParam
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.superTypes
import org.jetbrains.kotlin.ir.util.substitute

/**
 * The declaration side of generics (S3-13, ADR-0003): the Go type parameter lists of classes, interfaces and functions, and the questions about
 * type arguments that the call sites ask.
 *
 * A Kotlin type parameter is a Go type parameter of the same (escaped) name. Its constraint is the Go interface of the bound when the bound is an
 * interface or an open class of the program, an interface of a Go package or a stdlib interface that is an interface of `rt` (P-720: `T : AutoCloseable` is `[T rt.AutoCloseable]`;
 * also `Closeable`, `Iterator`, `Comparator`, `Throwable` and the stdlib exceptions, and `Iterable` where the declaration uses a `T` as one, [StdlibBounds]) (`T : Shape` is `[T Shape]`, several bounds are one embedding
 * interface), and `any` for everything else: no bound, `Any`, `Comparable<T>` (the order is `rt.Compare`, a Go constraint cannot admit both `int` and a class with a method) and
 * the other library types, whose members have no Go method on a type parameter anyway. A bound that is a final class of the program has no Go constraint
 * and is reported.
 */
class Generics(private val host: ClassHost, private val names: GoNaming) {
    /** The Go type parameter list of [owner]; null after a diagnostic. */
    fun typeParams(owner: IrTypeParametersContainer, at: org.jetbrains.kotlin.ir.IrElement): List<TypeParam>? =
        owner.typeParameters.mapIndexed { i, tp -> TypeParam(names.typeParam(tp), constraint(tp, at, i in TypeMapper.keyUses(owner)) ?: return null) }

    /** The type parameters of [owner] as Go types, the arguments of its own instantiation (`Box[T]` inside `Box`). */
    fun selfArguments(owner: IrTypeParametersContainer): List<GoType> = owner.typeParameters.map { GoType.Named(null, names.typeParam(it)) }

    private fun constraint(tp: IrTypeParameter, at: org.jetbrains.kotlin.ir.IrElement, key: Boolean = false): GoType? {
        val mapped = ArrayList<GoType>()
        for (b in bounds(tp)) {
            val fq = b.classFqName?.asString()
            if (fq == "kotlin.Any" || fq == "kotlin.Comparable") continue
            val go = TypeMapper.goClass(b)
            if (go != null) {
                // P-570: a Go interface is its own constraint (`T : go.io.Reader` is `[T io.Reader]`): the type arguments are what Kotlin holds, the pointer of a struct, the value of a defined type
                if (!GoStub.isInterface(go)) {
                    host.unsupported(tp, "bound ${TypeMapper.typeText(b)} of type parameter ${tp.name}: only a Go interface is a constraint, ${GoStub.of(go)!!.let { "${it.pkg}.${it.name}" }} is a Go type (write the type itself instead of the type parameter)")
                    return null
                }
                mapped += host.goType(tp, b) ?: return null
                continue
            }
            val user = TypeMapper.userClass(b)
            if (user == null) {
                // another library bound is `any`, the body reports what it cannot translate
                if (StdlibBounds.isConstraint(tp, b)) mapped += host.goType(tp, b) ?: return null
                continue
            }
            if (!TypeMapper.isInterface(b) || TypeMapper.isErased(b)) {
                host.unsupported(tp, "bound ${TypeMapper.typeText(b)} of type parameter ${tp.name}: a bound must be an interface or an open class of the user's code, a final class has no Go constraint")
                return null
            }
            mapped += host.goType(tp, b) ?: return null
        }
        // a type parameter that is a map key or set element must be comparable (P-129, Q219)
        if (key) mapped += GoType.Named(null, "comparable")
        return when (mapped.size) {
            0 -> GoType.Any()
            1 -> mapped[0]
            else -> GoType.Interface(embeds = mapped)
        }
    }

    /** The bounds of [tp], those of another type parameter that is its bound (`<R : Reader, T : R>`) in its place: Go has no constraint for that one, the methods come from its bounds. */
    private fun bounds(tp: IrTypeParameter): List<IrType> {
        val out = LinkedHashSet<IrType>()
        fun add(p: IrTypeParameter) { for (b in p.superTypes) TypeMapper.typeParameter(b)?.let(::add) ?: out.add(b) } // Kotlin rejects a cycle of bounds
        add(tp)
        return out.toList()
    }

    /** The supertype of [t] that is an instance of [target], with the type arguments of [t] substituted along the way (`Box<Int>` -> `Source<Int>`), or null. */
    fun supertypeOf(t: IrType, target: IrClass): IrType? = supertypeAs(t, target)

    /** P-811: [mentions] outside of a `Comparable<T>`, which is Go's `any`: Go cannot infer `T` from a value of a type that names it only there. */
    fun mentionsInGo(type: IrType, p: IrTypeParameter): Boolean {
        val st = type as? IrSimpleType ?: return false
        if (st.classFqName?.asString() == "kotlin.Comparable") return false
        if (st.classifier == p.symbol) return true
        return st.arguments.any { a -> (a as? IrTypeProjection)?.type?.let { mentionsInGo(it, p) } == true }
    }

    /** True when [type] is, or has inside it, the type parameter [p]. */
    fun mentions(type: IrType, p: IrTypeParameter): Boolean {
        val st = type as? IrSimpleType ?: return false
        if (st.classifier == p.symbol) return true
        return st.arguments.any { a -> (a as? IrTypeProjection)?.type?.let { mentions(it, p) } == true }
    }

    /** True when [p] is the result or a parameter of a function type somewhere in [type]. */
    fun mentionsInFunctionType(type: IrType, p: IrTypeParameter): Boolean {
        val st = type as? IrSimpleType ?: return false
        if (FuncTypes.isFunctionClass(st.classFqName?.asString()) && mentions(type, p)) return true
        return st.arguments.any { a -> (a as? IrTypeProjection)?.type?.let { mentionsInFunctionType(it, p) } == true }
    }
}

/** The supertype of [t] that is an instance of [target], with the type arguments of [t] substituted along the way (`Box<Int>` -> `Source<Int>`), or null. */
internal fun supertypeAs(t: IrType, target: IrClass): IrType? {
    val st = t as? IrSimpleType ?: return null
    val c = st.classOrNull?.takeIf { it.isBound }?.owner ?: return null
    if (c === target) return t
    val args = st.arguments.map { (it as? IrTypeProjection)?.type }
    val map = HashMap<IrTypeParameterSymbol, IrType>()
    for ((i, p) in c.typeParameters.withIndex()) map[p.symbol] = args.getOrNull(i) ?: return null
    for (s in c.superTypes) supertypeAs(s.substitute(map), target)?.let { return it }
    return null
}

/** The type [t] of a receiver as the class [c] that declares the member (P-789): a value of a type parameter `H : B<Unit>` is one of its bound. */
internal fun receiverAs(t: IrType, c: IrClass): IrType? =
    supertypeAs(t.makeNotNull(), c) ?: (t.classifierOrNull?.owner as? IrTypeParameter)?.superTypes?.firstNotNullOfOrNull { receiverAs(it, c) }
