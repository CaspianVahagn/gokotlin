package gokotlin.backend.codegen

import gokotlin.backend.ProgramGenerics
import gokotlin.backend.ProgramGenerics.argument
import gokotlin.backend.TypeMapper
import gokotlin.goast.GoType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/** P-781: the generic classes of the program that a file tests for or casts to with their type arguments (`x is Ok`, `rt.Is[*Ok[int]]`), and the types that are made with `Nothing` as an argument. */
internal class TestedClasses(files: List<IrFile>, /** True for a class whose tests may be in files that are not compiled here (a library, its header). */ val open: (IrClass) -> Boolean) {
    /** The tested types by class. Lookups only. */
    val tests = HashMap<IrClass, MutableSet<IrType>>()

    /** The classes of the results of generic calls with `Nothing` as a type argument (`Empty<Nothing>()`). */
    val ofNothing = LinkedHashSet<IrClass>()

    init {
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                val c = ProgramGenerics.instantiated(expression.typeOperand)
                if (c != null && expression.argument.type.classOrNull != c.symbol) tests.getOrPut(c) { LinkedHashSet() } += expression.typeOperand.makeNotNull()
                super.visitTypeOperator(expression)
            }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (expression.typeArguments.any { it?.isNothing() == true }) ProgramGenerics.instantiated(expression.type)?.let { ofNothing += it }
                super.visitFunctionAccess(expression)
            }
        }, null)
    }
}

/**
 * P-781: whether Go takes a value of an instantiated class or interface of the program where Kotlin's variance does. `*Box[*Sq]` is no `*Box[Shape]`. An interface (also that of an open class) is
 * structural: a `Res[*Sq]` is a `Res[Shape]` when no method of `Res` has the type parameter in its signature, and `object None : Opt<Nothing>` is an `Opt[Shape]`. The object keeps its own type
 * arguments then: an `*Ok[*Sq]` behind a `Res[Shape]` fails the test `is Ok`, which asks for an `*Ok[Shape]`, so it is refused where the program has such a test.
 */
internal class WidenedClasses(
    private val tested: TestedClasses,
    private val goName: (IrSimpleFunction) -> String?,
    private val typeParamName: (IrTypeParameter) -> String,
    private val inlineOnly: (IrClass, IrSimpleFunction) -> Boolean,
    private val hasBaseAccessor: (IrClass) -> Boolean,
) {
    private val mentioned = HashMap<Pair<IrClass, Int>, Boolean>() // lookups only

    /** True when a value of the type [from] is no Go value of the class type [to], or one that fails a test it should pass ([hidden]). */
    fun refused(from: IrType, to: IrType): Boolean {
        val differing = ProgramGenerics.differingArguments(from, to)
        if (differing.isEmpty()) return false
        val c = ProgramGenerics.instantiated(to) ?: return false
        return differing.any { i -> inSignatures(c, i) || hidden(from, to, i) != null }
    }

    /** True when a Go value of the class or interface [c] with another type argument [i] is one of another type: [c] is a struct, or its Go interface has the parameter in a method. */
    fun inSignatures(c: IrClass, i: Int): Boolean {
        if (c.kind != ClassKind.INTERFACE && !TypeMapper.isOpenClass(c)) return true
        return mentioned.getOrPut(c to i) { hasBaseAccessor(c) || members(c).any { f -> signature(f).any { mentions(it, c.typeParameters[i]) } } || c.superTypes.any { inSupertype(it, c.typeParameters[i]) } }
    }

    /** The functions that are methods of the Go interface of [c] itself. */
    private fun members(c: IrClass): List<IrSimpleFunction> = c.declarations.flatMap { d ->
        when (d) {
            is IrSimpleFunction -> listOf(d)
            is IrProperty -> listOfNotNull(d.getter, d.setter)
            else -> emptyList()
        }
    }.filter { f -> !f.isFakeOverride && f.typeParameters.isEmpty() && goName(f) != null && !inlineOnly(c, f) && !(c.kind == ClassKind.INTERFACE && f.visibility == DescriptorVisibilities.PRIVATE) }

    private fun signature(f: IrSimpleFunction): List<IrType> = f.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }.map { it.type } + f.returnType

    /** True when the Go type of [t] has the Go type parameter of [p] in it. */
    private fun mentions(t: IrType, p: IrTypeParameter): Boolean {
        if (!mentionsParameter(t, p)) return false
        return inGo(TypeMapper.typeArgument(t) ?: return true, typeParamName(p))
    }

    private fun inGo(t: GoType, name: String): Boolean = when (t) {
        is GoType.Named -> t.pkg == null && t.name == name || t.targs.any { inGo(it, name) }
        is GoType.Pointer -> inGo(t.elem, name)
        is GoType.Slice -> inGo(t.elem, name)
        is GoType.Array -> inGo(t.elem, name)
        is GoType.Map -> inGo(t.key, name) || inGo(t.value, name)
        is GoType.Chan -> inGo(t.elem, name)
        is GoType.Func -> (t.sig.params + t.sig.results).any { inGo(it.type, name) }
        is GoType.Struct -> t.fields.any { inGo(it.type, name) }
        is GoType.Interface -> t.embeds.any { inGo(it, name) } || t.methods.any { m -> (m.sig.params + m.sig.results).any { inGo(it.type, name) } }
        is GoType.Union, is GoType.Any -> false
    }

    /** True when the Go interface of the supertype [t], which the one of the class embeds, has the type parameter [p] of the class in a method. */
    private fun inSupertype(t: IrType, p: IrTypeParameter): Boolean {
        if (!mentionsParameter(t, p)) return false
        val c = ProgramGenerics.instantiated(t) ?: return TypeMapper.userClass(t) == null
        return c.typeParameters.indices.any { i -> argument(t, i)?.let { mentionsParameter(it, p) } == true && inSignatures(c, i) }
    }

    /**
     * The type that a test of the program asks for and that an object behind the value of the type [from] does not have, though it is one: the `Ok<Shape>` of an `is Ok` for a `Res<Sq>` as a
     * `Res<Shape>`; [i] is the type argument that differs. Null when nothing asks. A `Res<Nothing>` holds only what can be made without a value of the type.
     */
    fun hidden(from: IrType, to: IrType, i: Int): IrType? {
        val c = ProgramGenerics.instantiated(to) ?: return null
        val held = from.makeNotNull().classOrNull?.owner ?: return null
        val own = argument(supertypeAs(from.makeNotNull(), c) ?: return null, i) ?: return null
        val wanted = argument(to, i) ?: return null
        fun candidate(e: IrClass): Boolean {
            if (!isSubclass(e, held)) return false
            val flows = supertypeAs(e.defaultType, c)?.let { argument(it, i) } ?: return false
            val parameters = e.typeParameters.filter { mentionsParameter(flows, it) }
            if (parameters.isEmpty()) return false
            return !own.isNothing() || parameters.any { madeOfNothing(e, it) } && (tested.open(e) || tested.ofNothing.any { isSubclass(e, it) || isSubclass(it, e) })
        }
        for ((e, types) in tested.tests) if (candidate(e)) types.firstOrNull { t ->
            val asked = supertypeAs(t, c)?.let { argument(it, i) } ?: return@firstOrNull false
            namesTypeParameter(asked) || !ProgramGenerics.argumentsDiffer(asked, wanted)
        }?.let { return it }
        // tests in files that are not here: those for the class of the value itself
        return if (tested.open(held) && candidate(held)) to else null
    }

    /** True when [e] can be made with `Nothing` for its type parameter [p]: a constructor takes no value of it. */
    private fun madeOfNothing(e: IrClass, p: IrTypeParameter): Boolean =
        e.modality != Modality.FINAL || e.declarations.filterIsInstance<IrConstructor>().any { k -> k.parameters.none { it.type.classifierOrNull == p.symbol && !it.type.isMarkedNullable() } }

    private fun namesTypeParameter(t: IrType): Boolean = TypeMapper.isTypeParam(t) || (t as? IrSimpleType)?.arguments?.any { a -> (a as? IrTypeProjection)?.type?.let(::namesTypeParameter) == true } == true

    private fun mentionsParameter(t: IrType, p: IrTypeParameter): Boolean {
        val s = t as? IrSimpleType ?: return false
        return s.classifier == p.symbol || s.arguments.any { a -> (a as? IrTypeProjection)?.type?.let { mentionsParameter(it, p) } == true }
    }

    private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean =
        c === ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }

    companion object {
        /**
         * The class type that a program names to get a [to] from the class of [from]: `Sub<Shape>` for a `Sub<Sq>` where a `Box<Shape>` is expected (`class Sub<T> : Box<T>`), [to] itself for an
         * interface or the class of [to]. Null where the class fixes the argument (`object None : Opt<Nothing>`).
         */
        fun counterpart(from: IrType, to: IrType): IrType? {
            val c = ProgramGenerics.instantiated(to) ?: return null
            val d = from.makeNotNull() as? IrSimpleType ?: return null
            val k = d.classOrNull?.owner ?: return null
            if (k === c) return to.makeNotNull()
            val own = supertypeAs(k.defaultType, c) ?: return null
            val arguments = k.typeParameters.indices.mapTo(ArrayList()) { argument(d, it) ?: return null }
            for (i in ProgramGenerics.differingArguments(from, to)) {
                val p = k.typeParameters.indexOfFirst { it.symbol == argument(own, i)?.classifierOrNull }
                if (p < 0) return null
                arguments[p] = argument(to, i) ?: return null
            }
            return k.symbol.typeWith(arguments)
        }

        /** The public properties that the primary constructor of the class [c] sets, one for each of its parameters: with them a program can make another object of the same parts. Null when there is no such copy, as of a class with a `var`. */
        fun parts(c: IrClass): List<IrProperty>? {
            if (c.kind != ClassKind.CLASS || c.modality == Modality.ABSTRACT || c.modality == Modality.SEALED || c.isInner) return null
            // what is assigned later is not in the constructor
            if (c.declarations.any { it is IrProperty && it.isVar && it.backingField != null }) return null
            val k = c.primaryConstructor?.takeIf { it.visibility == DescriptorVisibilities.PUBLIC || it.visibility == DescriptorVisibilities.INTERNAL } ?: return null
            return k.parameters.map { p ->
                c.declarations.filterIsInstance<IrProperty>().firstOrNull { it.name == p.name && it.backingField != null && (it.visibility == DescriptorVisibilities.PUBLIC || it.visibility == DescriptorVisibilities.INTERNAL) } ?: return null
            }
        }
    }
}
