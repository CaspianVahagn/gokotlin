package gokotlin.backend.lower

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrValueAccessExpression
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.AbstractTypeRemapper
import org.jetbrains.kotlin.ir.util.IrTypeParameterRemapper
import org.jetbrains.kotlin.ir.util.copyTypeParameters
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.types.Variance

/**
 * P-550: the type parameter of the declaration around an anonymous object that this one, a type parameter of the lifted class, stands for. Both have one Go name
 * ([gokotlin.backend.codegen.GoNaming.typeParam]), so the Go type of a captured value is the same text in the function and in the struct, and one form of `T?` (ADR-0021).
 */
internal var IrTypeParameter.capturedFrom: IrTypeParameter? by irAttribute(copyByDefault = false)

/**
 * P-550: the type parameters of the anonymous objects that [LocalObjectLowering] lifted to the declarations of [file]. The object in
 * `fun <T> of(xs: List<T>): P<T> = object : P<T> { override fun next(): T = xs.last() }` is a class of the file, so it has a type parameter of its own for `T`:
 * `type ofObj1[T any] struct { xs []T }`, made by `newOfObj1[T](xs)`.
 *
 * - **Which**: the type parameters in the types of the object's tree, in the types of the values and local functions that it captures, in the bounds of those, and those of the objects
 *   that it makes. A type parameter that is in scope and not used is not one of the class.
 * - **Types that name the object** (`val o = object { val x: T = v }`, the result of a `private fun <T> mk(x: T) = object { ... }` at a call): Kotlin's IR gives such a type an argument for
 *   every type parameter around the object, used or not, and the inliner substitutes them, so the arguments of the class are read off by comparing with the receiver type of the
 *   object ([bind]).
 */
internal class LocalObjectTypeParameters(private val file: IrFile, lifted: List<IrClass>) {
    /** The arguments that a type naming the object has where it is made. */
    private val receivers: Map<IrClass, IrSimpleType> = lifted.associateWith { it.thisReceiver!!.type as IrSimpleType } // insertion order

    private val used: Map<IrClass, LinkedHashSet<IrTypeParameter>> = lifted.associateWith { LinkedHashSet() }

    fun add() {
        // an object may name another one that names it (an inner object that reads the outer one), so until nothing is new
        do { var grown = false; for (c in used.keys) if (collect(c)) grown = true } while (grown)
        if (used.values.all { it.isEmpty() }) return
        val parameters = used.mapValues { (_, tps) -> tps.sortedWith(compareBy({ depth(it) }, { it.index })) }
        val constructed = ArrayList<IrConstructorCall>()
        file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitConstructorCall(expression: IrConstructorCall) { if (expression.symbol.owner.parent in parameters) constructed += expression; super.visitConstructorCall(expression) }
        }, null)
        for (call in constructed) {
            val c = call.symbol.owner.parent as IrClass
            val arguments = bind(c, call.type as IrSimpleType)
            call.typeArguments.clear()
            for (tp in parameters.getValue(c)) call.typeArguments += arguments[tp] ?: tp.symbol.typeWith()
        }
        file.remapTypes(object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if (type !is IrSimpleType) return null
                val c = type.classOrNull?.owner?.takeIf { it in parameters }
                if (c == null) return remapTypeArguments(type.arguments)?.let { IrSimpleTypeImpl(type.classifier, type.nullability, it, type.annotations) }
                val arguments = bind(c, type)
                val own = parameters.getValue(c).map { tp -> makeTypeProjection(remapType(arguments[tp] ?: tp.symbol.typeWith()), Variance.INVARIANT) }
                return IrSimpleTypeImpl(type.classifier, type.nullability, own, type.annotations)
            }
        })
        for ((c, tps) in parameters) {
            if (tps.isEmpty()) continue
            val copies = tps.zip(c.copyTypeParameters(tps)).toMap()
            for ((tp, copy) in copies) { copy.capturedFrom = tp; copy.isReified = false }
            c.remapTypes(IrTypeParameterRemapper(copies))
        }
    }

    /** Adds what [c] uses to [used]; true when there was something new. */
    private fun collect(c: IrClass): Boolean {
        val uses = used.getValue(c)
        val before = uses.size
        val declared = HashSet<IrElement>()
        c.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrTypeParameter || element is IrValueDeclaration || element is IrFunction) declared += element
                element.acceptChildren(this, null)
            }
        }, null)
        val types = object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? { mentioned(type, c) { if (it !in declared) use(it, uses, declared) }; return null }
        }
        c.remapTypes(types)
        fun signature(f: IrFunction) {
            if (f in declared || f.parent !is IrFunction) return // a local function of the enclosing declaration is a captured func value
            declared += f.typeParameters
            types.remapType(f.returnType)
            f.parameters.forEach { types.remapType(it.type) }
        }
        c.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitValueAccess(expression: IrValueAccessExpression) { expression.symbol.owner.let { if (it !in declared) types.remapType(it.type) }; super.visitValueAccess(expression) }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) { signature(expression.symbol.owner); super.visitFunctionAccess(expression) }
            override fun visitFunctionReference(expression: IrFunctionReference) { signature(expression.symbol.owner); super.visitFunctionReference(expression) }
        }, null)
        return uses.size > before
    }

    private fun use(tp: IrTypeParameter, uses: MutableSet<IrTypeParameter>, declared: Set<IrElement>) {
        if (tp !in declared && uses.add(tp)) for (bound in tp.superTypes) mentioned(bound, null) { use(it, uses, declared) }
    }

    /** Calls [found] for each type parameter in [type]; in a type that names a lifted object only for the arguments of the type parameters that it uses. */
    private fun mentioned(type: IrType, self: IrClass?, found: (IrTypeParameter) -> Unit) {
        if (type !is IrSimpleType) return
        (type.classifier as? IrTypeParameterSymbol)?.let { found(it.owner) }
        val c = type.classOrNull?.owner
        val uses = used[c]
        if (uses == null) { for (a in type.arguments) if (a is IrTypeProjection) mentioned(a.type, self, found) }
        else if (c !== self) { val arguments = bind(c!!, type); for (tp in uses.toList()) arguments[tp]?.let { mentioned(it, self, found) } ?: found(tp) }
    }

    /** What the type parameters around the object [c] are in [type], a type that names it. */
    private fun bind(c: IrClass, type: IrSimpleType): Map<IrTypeParameter, IrType> = bindTypeParameters(receivers.getValue(c), type)

    /** How many declarations with type parameters or members are around the declaration of [tp]: those of a class come before those of its member. */
    private fun depth(tp: IrTypeParameter): Int = generateSequence(tp.parent as? IrDeclaration) { it.parent as? IrDeclaration }.count()
}

/** What the type parameters around an anonymous object are in [type], a type that names it, by comparing with the type [receiver] that it has where it is made. */
internal fun bindTypeParameters(receiver: IrSimpleType, type: IrSimpleType): Map<IrTypeParameter, IrType> {
    val out = HashMap<IrTypeParameter, IrType>() // lookups only
    fun match(pattern: IrType, t: IrType) {
        if (pattern !is IrSimpleType || t !is IrSimpleType) return
        val tp = (pattern.classifier as? IrTypeParameterSymbol)?.owner
        if (tp != null) { val _ = out.getOrPut(tp) { if (pattern.isMarkedNullable()) t.makeNotNull() else t }; return }
        if (pattern.classifier == t.classifier) for ((a, b) in pattern.arguments.zip(t.arguments)) if (a is IrTypeProjection && b is IrTypeProjection) match(a.type, b.type)
    }
    for ((a, b) in receiver.arguments.zip(type.arguments)) if (a is IrTypeProjection && b is IrTypeProjection) match(a.type, b.type)
    return out
}
