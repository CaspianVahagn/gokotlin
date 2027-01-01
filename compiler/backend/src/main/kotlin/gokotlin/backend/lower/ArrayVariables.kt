package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.ProgramGenerics.argument
import gokotlin.backend.ProgramGenerics.argumentsDiffer
import gokotlin.backend.ProgramGenerics.arrayElement
import gokotlin.backend.ProgramGenerics.differ
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.UnitMembers
import gokotlin.backend.codegen.receiverAs
import gokotlin.backend.codegen.supertypeAs
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.types.Variance

/**
 * P-784: `val a: Array<out Shape> = squares` gives an array that exists a second name. The Go variable is `a := squares`, a `[]*Sq`, and a write through the one name is seen through the other, so
 * no copy may be made. Here the variable gets the type that it has in Go, an `Array<Sq>`, and what is read from it the type of the element; a place that needs a `[]Shape` then sees an `Array<Sq>`,
 * which IrToGo reports. A variable whose values are all made where they are assigned keeps its type: [WiderClassArguments] makes the arrays for it.
 *
 * It runs again after [ReturnableBlocks] ([inlined]), for the parameters of the inlined functions (`inline fun total(a: Array<out Shape>)` called with an `Array<Sq>`).
 *
 * Both runs give an `Array<() -> Unit>` that is a Go `[]func() struct{}` ([TypeMapper.unitResult], ADR-0003) its type: the parameter and result of an override of `fun all(vararg fs: () -> T)`
 * ([UnitMembers]), and what a declaration of an `Array<() -> T>` gives where `T` is `Unit` (`b.fs` of a `Box<Unit>`). What is read from it is then converted where a `func()` is needed, and [WiderClassArguments] makes the arrays that go there with such functions.
 *
 * P-789: the same for a list, a map, a `Lazy` and any other value that holds such functions ([ArrayVariableTypes.holdsUnits]): each member read from it has the type that its declaration says for
 * the type arguments of the receiver.
 *
 * The same for a top-level `val` or `var` with default accessors, a Go variable without a declared type, but not one of a library ([library]) that its users see, whose header says the type of the source.
 */
class ArrayVariables(/** The run after [ReturnableBlocks]. */ private val inlined: Boolean = false) : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) =
        TypeMapper.withIdentityNames { ArrayVariableTypes(WiderClassArguments.Calls(IrTypeSystemContextImpl(ctx.irBuiltIns)), ctx.library != null, inlined, ctx.unusedInterfaces).lower(module.files) }
}

/** The types of [ArrayVariables]. */
private class ArrayVariableTypes(private val calls: WiderClassArguments.Calls, private val library: Boolean, private val inlined: Boolean, private val unused: Set<IrClass>) : IrElementTransformerVoid() {
    /** The locals for an array with the values that they get: the initializer and what is assigned. Lookups only. */
    private val values = HashMap<IrValueSymbol, MutableList<IrExpression>>()

    /** The locals of [values] that get the value of the key: `b = a`. Lookups only. */
    private val readers = HashMap<IrValueSymbol, MutableList<IrValueSymbol>>()

    /** What is assigned to a top-level `var` ([topLevel]). Lookups only. */
    private val assigned = HashMap<IrProperty, MutableList<IrExpression>>()

    /** The locals that have a new type. Lookups only. */
    private val retyped = HashSet<IrValueSymbol>()
    private var changed = false

    fun lower(files: List<IrFile>) {
        var widened = false // no program without such a variable is walked twice
        UnitMembers.apply(files, unused, ::holdsUnits).parameters.forEach {
            it.type = ofElements(it.type)
            retyped += it.symbol
            widened = true
        }
        for (f in files) f.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitVariable(declaration: IrVariable) {
                if (arrayElement(declaration.type) != null || holdsFunction(declaration.type)) {
                    if (arrayElement(declaration.type) != null) widened = true
                    declaration.initializer?.let { put(declaration, it) }
                }
                super.visitVariable(declaration)
            }
            private fun put(v: IrVariable, value: IrExpression) {
                values.getOrPut(v.symbol) { ArrayList() } += value
                for (l in leaves(value)) if (l is IrGetValue) readers.getOrPut(l.symbol) { ArrayList() } += v.symbol
            }
            override fun visitProperty(declaration: IrProperty) {
                if (topLevel(declaration)) widened = true
                super.visitProperty(declaration)
            }
            override fun visitSetValue(expression: IrSetValue) {
                (expression.symbol.owner as? IrVariable)?.takeIf { arrayElement(it.type) != null || holdsFunction(it.type) }?.let { put(it, expression.value) }
                super.visitSetValue(expression)
            }
            override fun visitCall(expression: IrCall) {
                expression.symbol.owner.correspondingPropertySymbol?.owner?.takeIf { it.setter === expression.symbol.owner && topLevel(it) }?.let { p ->
                    assigned.getOrPut(p) { ArrayList() } += expression.arguments.last() ?: return@let
                }
                if (!widened && unitArray(expression) != null) widened = true
                super.visitCall(expression)
            }
            // the default setter assigns its parameter
            override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (declaration.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) super.visitSimpleFunction(declaration) }
            override fun visitSetField(expression: IrSetField) {
                expression.symbol.owner.correspondingPropertySymbol?.owner?.takeIf(::topLevel)?.let { assigned.getOrPut(it) { ArrayList() } += expression.value }
                super.visitSetField(expression)
            }
        })
        if (!widened) return
        // a variable gets a new type once, so this ends
        do {
            changed = false
            for (f in files) f.transformChildrenVoid(this)
        } while (changed)
    }

    override fun visitVariable(declaration: IrVariable): IrStatement {
        super.visitVariable(declaration)
        val init = declaration.initializer
        if (declaration.origin == IrDeclarationOrigin.FOR_LOOP_ITERATOR) {
            val source = init as? IrCall
            val element = source?.dispatchReceiver?.type?.let(::elementOf) ?: source?.type?.takeIf(::holdsUnits)?.let { argument(it, 0) }
            if (source != null && element != null && argument(declaration.type, 0)?.let { argumentsDiffer(it, element) } == true) {
                retypeIterator(declaration, source, element)
                retyped += declaration.symbol
            }
            return declaration
        }
        if (declaration.symbol in retyped) return declaration
        declaration.type = (if (inlined) listOfArray(declaration) else null) ?: heldType(declaration.type, values[declaration.symbol].orEmpty()) ?: heldTogether(declaration) ?: heldFunction(declaration) ?: heldUnits(declaration.type, values[declaration.symbol].orEmpty()) ?: return declaration
        retyped += declaration.symbol
        changed = true
        return declaration
    }

    /** The type of a `val f = fs[0]` of an array of `func() struct{}`: the variable holds one, and it is converted where a `func()` is needed. */
    private fun heldFunction(v: IrVariable): IrType? {
        val init = v.initializer
        if (v.isVar || init == null || !FuncTypes.isFunctionType(v.type)) return null
        val leaves = leaves(init).filter { !it.type.isNothing() && !(it is IrConst && it.value == null) }
        val held = leaves.firstOrNull()?.type?.makeNotNull()?.takeIf(TypeMapper::givesUnitValue) ?: return null
        if (leaves.any { it.type.makeNotNull() != held }) return null
        return (if (v.type.isMarkedNullable()) held.makeNullable() else held).also { retype(init, it) }
    }

    /** True for a list, a map, a `Lazy` or another value that holds functions with the result `struct{}`: what is read from it is one. A function type and a sequence are converted where they are used. */
    private fun holdsUnits(t: IrType): Boolean = TypeMapper.hasUnitResult(t) && !FuncTypes.isFunctionType(t) && t.fq() != "kotlin.sequences.Sequence"

    /** True when [t] has a function type inside. */
    private fun holdsFunction(t: IrType): Boolean = (t as? IrSimpleType)?.arguments?.any { a -> (a as? IrTypeProjection)?.type?.let { FuncTypes.isFunctionType(it) || holdsFunction(it) } == true } == true

    /** P-789: the type of a list, a map or another value of the type [declared] that [holdsUnits], when each of its [values] has that type or is made with it; null when it keeps its type. */
    private fun heldUnits(declared: IrType, values: List<IrExpression>): IrType? {
        if (!holdsFunction(declared) || TypeMapper.hasUnitResult(declared) || arrayElement(declared) != null) return null
        val leaves = values.flatMap(::leaves).filter { !it.type.isNothing() && !(it is IrConst && it.value == null) }
        val c = declared.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        val held = leaves.mapNotNull { e -> supertypeAs(e.type.makeNotNull(), c)?.takeIf(::holdsUnits) }.distinct().singleOrNull() ?: return null
        // [WiderClassArguments] makes the others after the first run
        if (leaves.any { e -> !holdsUnits(e.type) && (inlined || !calls.makes(e, held)) }) return null
        return (if (declared.isMarkedNullable()) held.makeNullable() else held).also { t -> values.forEach { retype(it, t) } }
    }

    /** `for (f in fs ?: return)`: the value of the branches. */
    override fun visitWhen(expression: IrWhen): IrExpression {
        super.visitWhen(expression)
        heldUnits(expression.type, listOf(expression))
        return expression
    }

    override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
        super.visitContainerExpression(expression)
        heldUnits(expression.type, listOf(expression))
        return expression
    }

    /** The type of the call `a.asList()` with the elements that the array has ([narrowed]), with which a body of the stdlib begins (`a.map { }` is `asList().map { }`), for its variable [v]. */
    private fun listOfArray(v: IrVariable): IrType? {
        val init = v.initializer as? IrCall ?: return null
        if (v.isVar || init.symbol.owner.name.asString() != "asList" || !calls.isLibrary(init.symbol.owner)) return null
        val (wide, element) = (IterableSources.elementType(v.type) ?: return null) to (IterableSources.elementType(init.type) ?: return null)
        return init.type.takeIf { argumentsDiffer(wide, element) }
    }

    /** The element type of an array or a list, also a `MutableList` (P-870: the `result` of an inlined `filter { }` read as a `List<Int?>`). */
    private fun elementOf(t: IrType): IrType? = arrayElement(t) ?: if (t.fq() == "kotlin.collections.List" || t.fq() == "kotlin.collections.MutableList") IterableSources.elementType(t) else null

    private fun topLevel(p: IrProperty): Boolean = p.parent is IrFile && !p.isLateinit && !p.isDelegated && !p.isConst && p.backingField?.let { arrayElement(it.type) } != null &&
        listOf(p.getter, p.setter).all { it == null || it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR } && (!library || DescriptorVisibilities.isPrivate(p.visibility))

    override fun visitProperty(declaration: IrProperty): IrStatement {
        super.visitProperty(declaration)
        val field = declaration.backingField
        val value = field?.initializer?.expression
        if (value == null || !topLevel(declaration)) return declaration
        val type = heldType(field.type, listOf(value) + assigned[declaration].orEmpty()) ?: return declaration
        field.type = type
        declaration.getter?.returnType = type
        declaration.setter?.parameters?.last()?.type = type
        changed = true
        return declaration
    }

    /** The type of the array that a variable of the type [declared] is another name of, when its [values] are all arrays of that one Go type or are made as one; null when it keeps its type. */
    private fun heldType(declared: IrType, values: List<IrExpression>): IrType? {
        if (arrayElement(declared) == null) return null
        val leaves = values.flatMap(::leaves).filter { !it.type.isNothing() && !(it is IrConst && it.value == null) }
        val held = leaves.firstOrNull { !calls.makes(it, declared) }?.type?.makeNotNull() ?: return null
        if (arrayElement(held) == null || sameInGo(held, declared) || leaves.any { e -> !(sameInGo(e.type, held) || calls.makes(e, held)) }) return null
        val type = if (declared.isMarkedNullable()) held.makeNullable() else held
        values.forEach { retype(it, type) }
        return type
    }

    /** [heldType] of all the locals that [v] gets its value from or gives it to (`t = a; a = b; b = t`), when all their arrays are of one Go type or are made as one; else null. */
    private fun heldTogether(v: IrVariable): IrType? {
        val group = linkedSetOf<IrValueSymbol>(v.symbol)
        val todo = ArrayDeque<IrValueSymbol>(group)
        val made = ArrayList<Pair<IrExpression, IrType>>() // an array and the type of the variable
        while (todo.isNotEmpty()) {
            val s = todo.removeFirst()
            val near = ArrayList<IrValueSymbol>(readers[s].orEmpty())
            for (l in values[s].orEmpty().flatMap(::leaves)) if (l is IrGetValue && l.symbol in values) near += l.symbol else made += l to s.owner.type
            for (n in near) if (group.add(n)) todo += n
        }
        if (group.size == 1) return null
        made.removeAll { (e, _) -> e.type.isNothing() || e is IrConst && e.value == null }
        val held = made.firstOrNull { (e, declared) -> !calls.makes(e, declared) }?.first?.type?.makeNotNull() ?: return null
        if (arrayElement(held) == null || sameInGo(held, v.type) || made.any { (e, _) -> !(sameInGo(e.type, held) || calls.makes(e, held)) }) return null
        val type = if (v.type.isMarkedNullable()) held.makeNullable() else held
        values[v.symbol].orEmpty().forEach { retype(it, type) }
        return type
    }

    private fun sameInGo(a: IrType, b: IrType): Boolean = !argumentsDiffer(arrayElement(a) ?: return false, arrayElement(b) ?: return false)

    /** The expressions that can be the value of [e]. */
    private fun leaves(e: IrExpression): List<IrExpression> = when (e) {
        is IrWhen -> e.branches.flatMap { leaves(it.result) }
        is IrTry -> leaves(e.tryResult) + e.catches.flatMap { leaves(it.result) }
        is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::leaves) ?: listOf(e)
        // the smart cast after an assignment: the array is what the variable holds
        is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_CAST && arrayElement(e.argument.type) != null) leaves(e.argument) else listOf(e)
        else -> listOf(e)
    }

    /** Gives the branches and blocks around the [leaves] of [e] the type of the variable. */
    private fun retype(e: IrExpression, type: IrType) {
        if (e.type.isNothing()) return
        when (e) {
            is IrWhen -> e.branches.forEach { retype(it.result, type) }
            is IrTry -> { retype(e.tryResult, type); e.catches.forEach { retype(it.result, type) } }
            is IrContainerExpression -> retype(e.statements.lastOrNull() as? IrExpression ?: return, type)
            else -> return
        }
        e.type = if (e.type.isMarkedNullable()) type else type.makeNotNull()
    }

    override fun visitGetValue(expression: IrGetValue): IrExpression {
        val v = expression.symbol.owner
        if (expression.symbol in retyped || v is IrValueParameter && holdsUnits(v.type)) expression.type = v.type
        return expression
    }

    override fun visitGetField(expression: IrGetField): IrExpression {
        super.visitGetField(expression)
        if (expression.symbol.owner.correspondingPropertySymbol?.owner?.let(::topLevel) == true) expression.type = expression.symbol.owner.type
        else expression.symbol.owner.let { f -> unitArray(f.type, f.parent, expression.receiver) }?.let { expression.type = it }
        return expression
    }

    /** `if (a != null)` reads a nullable `a` as an `Array<out Shape>`. */
    override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
        super.visitTypeOperator(expression)
        val from = expression.argument.type
        if (expression.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.givesUnitValue(from) && FuncTypes.isFunctionType(expression.typeOperand)) {
            expression.typeOperand = if (expression.typeOperand.isMarkedNullable()) from else from.makeNotNull()
            expression.type = expression.typeOperand
            return expression
        }
        // P-789: `if (fs != null)` of a list of them
        if (expression.operator == IrTypeOperator.IMPLICIT_CAST && arrayElement(from) == null && holdsUnits(from)) expression.typeOperand.classOrNull?.takeIf { it.isBound }?.let { supertypeAs(from.makeNotNull(), it.owner) }?.let {
            expression.typeOperand = if (expression.typeOperand.isMarkedNullable()) it.makeNullable() else it
            expression.type = expression.typeOperand
            return expression
        }
        if (expression.operator != IrTypeOperator.IMPLICIT_CAST || arrayElement(from) == null || arrayElement(expression.typeOperand) == null) return expression
        // a cast that narrows the elements is one after an assignment
        if (!differ(from, expression.typeOperand) || !TypeMapper.hasUnitResult(from) && !calls.isSubtype(from.makeNotNull(), expression.typeOperand.makeNotNull())) return expression
        expression.typeOperand = if (expression.typeOperand.isMarkedNullable()) from else from.makeNotNull()
        expression.type = expression.typeOperand
        return expression
    }

    override fun visitCall(expression: IrCall): IrExpression {
        super.visitCall(expression)
        val f = expression.symbol.owner
        if (f.correspondingPropertySymbol?.owner?.let { it.getter === f && topLevel(it) } == true) return expression.also { it.type = f.returnType }
        val receiver = expression.dispatchReceiver
        when {
            receiver == null -> {}
            expression.origin == IrStatementOrigin.FOR_LOOP_NEXT -> if ((receiver as? IrGetValue)?.symbol in retyped) argument(receiver.type, 0)?.let { expression.type = it }
            f.name.asString() == "get" -> elementOf(receiver.type)?.let { if (argumentsDiffer(expression.type, it)) expression.type = it }
            // an iterator of a program: one of the elements of the array, converted to those of the call
            f.name.asString() == "iterator" && arrayElement(receiver.type) != null && expression.origin != IrStatementOrigin.FOR_LOOP_ITERATOR -> {
                val element = arrayElement(receiver.type)?.takeIf { argumentsDiffer(argument(expression.type, 0) ?: return expression, it) } ?: return expression
                val wide = expression.type
                expression.type = wide.classOrNull!!.typeWith(element)
                return converted(expression, wide)
            }
        }
        unitArray(expression)?.let { expression.type = it }
        // `f!!` of an element
        if (f.kotlinFqName.asString() == "kotlin.internal.ir.CHECK_NOT_NULL") expression.arguments[0]?.type?.makeNotNull()?.takeIf(TypeMapper::givesUnitValue)?.let {
            expression.typeArguments[0] = it
            expression.type = it
        }
        return narrowed(expression, f)
    }

    /** The type of the array that [call] gives when its functions have the result `struct{}` in Go: the declaration says `Array<() -> T>`, and `T` is `Unit` here. */
    private fun unitArray(call: IrCall): IrType? {
        var f = call.symbol.owner
        while (f.isFakeOverride) f = f.overriddenSymbols.firstOrNull()?.owner ?: return null
        return unitArray(f.returnType, f.parent, call.dispatchReceiver, f.typeParameters.withIndex().mapNotNull { (i, p) -> call.typeArguments.getOrNull(i)?.let { p.symbol to it } })
    }

    /** The same for a member of the class [parent] with the type [declared], read from [receiver]. */
    private fun unitArray(declared: IrType, parent: IrDeclarationParent, receiver: IrExpression?, own: List<Pair<IrTypeParameterSymbol, IrType>> = emptyList()): IrType? {
        if (holdsUnits(declared)) return ofElements(declared)
        val held = receiver != null && holdsUnits(receiver.type) || own.any { TypeMapper.hasUnitResult(it.second) }
        if (!held && (FuncTypes.isFunctionType(declared) || !TypeMapper.hasFunctionOfTypeParam(declared))) return null
        val arguments = own.toMap(LinkedHashMap())
        val given = (parent as? IrClass)?.let { c -> receiver?.type?.let { receiverAs(it, c) } }
        if (given != null) parent.typeParameters.forEachIndexed { i, p -> argument(given, i)?.let { arguments[p.symbol] = it } }
        return TypeMapper.instantiate(declared, arguments).takeIf(TypeMapper::hasUnitResult)?.let(::ofElements)
    }

    /** The `Array<out E>` [t] as an `Array<E>`: the value has one element type in Go, and a call `fs.toList()` takes it for its `T`. */
    private fun ofElements(t: IrType): IrType = arrayElement(t)?.let { e -> t.classOrNull!!.typeWith(e).let { if (t.isMarkedNullable()) it.makeNullable() else it } } ?: t

    /**
     * `count(a)` of a `fun <T> count(xs: Array<out T>)`: Kotlin infers `T = Shape` from the type `Array<out Shape>` of the variable, Go `*Sq` from the slice. The call gets the type arguments of the
     * array where all its arguments fit. An inline function takes any array: its parameter becomes the argument. A sequence of the array is one of its elements, converted lazily to those of [call].
     */
    private fun narrowed(call: IrCall, f: IrSimpleFunction): IrExpression {
        if (f.typeParameters.isEmpty() || f.isInline) return call
        val old = calls.substitution(call) ?: return call
        val own = f.typeParameters.map { it.symbol }.toSet()
        val found = LinkedHashMap<IrTypeParameterSymbol, IrType>()
        for ((i, p) in f.parameters.withIndex()) {
            val a = call.arguments.getOrNull(i) ?: continue
            if (p.kind == IrParameterKind.DispatchReceiver || !(holdsUnits(a.type) && !TypeMapper.hasUnitResult(p.type.substitute(old))) && (arrayElement(a.type) == null || !otherElements(a.type, p.type.substitute(old)))) continue
            // the array as the supertype of all arrays that a function of the stdlib takes
            val given = p.type.classOrNull?.takeIf { it.isBound }?.owner?.let { supertypeAs(a.type.makeNotNull(), it) } ?: a.type
            if (!calls.unify(p.type, given, own, found)) return call
        }
        found.entries.removeAll { (p, t) -> !argumentsDiffer(old.getValue(p), t) }
        // the lambda of a function in Go (`sortStableInPlace { a, b -> .. }`) takes the elements of the list; for any other function value the receiver is reported
        val lambdas = ArrayList<Pair<IrFunctionExpression, List<IrType?>>>()
        for ((i, p) in f.parameters.withIndex()) {
            val takes = (p.type as? IrSimpleType)?.takeIf(FuncTypes::isFunctionType)?.arguments?.dropLast(1)?.map { a -> found[(a as? IrTypeProjection)?.type?.classifierOrNull]?.takeIf(TypeMapper::givesUnitValue) } ?: continue
            if (takes.any { it != null }) lambdas += (call.arguments[i] as? IrFunctionExpression ?: if (calls.isLibrary(f)) return call else continue) to takes
        }
        if (found.isEmpty() || !calls.admits(call, old, found)) return call
        val wide = call.type
        calls.apply(call, found)
        for ((e, takes) in lambdas) {
            e.function.parameters.zip(takes).forEach { (p, t) -> if (t != null) { p.type = t; retyped += p.symbol } }
            val own = e.type as IrSimpleType
            e.type = IrSimpleTypeImpl(own.classifier, own.nullability, own.arguments.mapIndexed { i, a -> takes.getOrNull(i)?.let { makeTypeProjection(it, Variance.INVARIANT) } ?: a }, own.annotations)
            changed = true
        }
        return if (wide.fq() == "kotlin.sequences.Sequence") converted(call, wide) else call
    }

    private fun converted(e: IrExpression, to: IrType): IrExpression = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, to, IrTypeOperator.CAST, to, e)

    /** True when the array type [from] has other elements in Go than [to], the type of a parameter: an array, or the supertype of all arrays of the stdlib. */
    private fun otherElements(from: IrType, to: IrType): Boolean =
        argumentsDiffer(arrayElement(from) ?: return false, (if (to.fq() == "kotlin.ArraySource") argument(to, 0) else arrayElement(to)) ?: return false)
}

/** The iterator variable [v] of a `for` over an array, made by the call [source], for the elements of the type [element]. */
internal fun retypeIterator(v: IrVariable, source: IrCall, element: IrType) {
    val type = v.type.classOrNull?.typeWith(element) ?: return
    source.type = type
    v.type = type
}
