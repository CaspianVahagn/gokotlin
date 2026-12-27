package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.types.Variance
import java.util.IdentityHashMap

/**
 * P-777: a collection that an inlined body makes, fills and gives as its value is made with the element types of the place that takes it.
 *
 * ```kotlin
 * val a: List<Shape> = xs.map { Sq(it) }   // a := []Shape{}; for .. { a = append(a, NewSq(it)) }, not a []*Sq that is copied (or, for a map, reported) afterwards
 * ```
 *
 * Kotlin's `List<out E>` and `Map<K, out V>` are covariant, Go's slices and maps are not (ADR-0021). For a collection that exists already the place converts it (a copy) or reports it; one
 * that only this value will ever be is what `xs.map<Int, Shape> { Sq(it) }` makes. It asks nothing about the names of the inlined functions: after [ReturnableBlocks] an inlined
 * call is a block with its locals and its value in the last place, `{ val result = mutableListOf<Sq>(); ..; result.add(x); ..; result }`, and a local of that block gets the wider type when
 *  - everything stored into it is *fresh*: a new collection of an intrinsic factory (`mutableListOf(..)`, `emptyList()`), null, or such a block again;
 *  - every read of it is the value of its block, of a branch or a component of a `Pair` in that place (its scope ends there, so nothing follows), or the receiver of an intrinsic
 *    whose signature needs no element back: a parameter `E` of `add`, `set` and the like is stored, a result `E` is dropped, any other mention of `E` is no;
 *  - none of its reads is in a lambda, a local function or an object;
 *  - the elements convert one by one as they are stored ([stores]; P-768 does it in the code generator), which is what `rt.WidenList` would do with them later.
 *
 * All of it or nothing ([Plan]): a value that does not fit stays as it is, and the place converts or reports it as any other value.
 *
 * It runs after [ReturnableBlocks] and before [SingleUseTemporaries], which asks for equal types. The element is converted right after it is computed instead of at the end; no conversion
 * that [stores] admits runs code of the program or can fail.
 */
class FreshCollectionTypes : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        TypeMapper.withIdentityNames { for (f in module.files) if (UserCode.isUser(f)) f.acceptChildrenVoid(places) }
    }

    /** Every place that has a type of its own and the value that goes there. The place first: its value's parts see the types that it gave them. */
    private val places = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitVariable(declaration: IrVariable) {
            declaration.initializer?.let { place(it, declaration.type) }
            super.visitVariable(declaration)
        }

        override fun visitValueParameter(declaration: IrValueParameter) {
            declaration.defaultValue?.let { place(it.expression, declaration.type) }
            super.visitValueParameter(declaration)
        }

        override fun visitField(declaration: IrField) {
            declaration.initializer?.let { place(it.expression, declaration.type) }
            super.visitField(declaration)
        }

        override fun visitReturn(expression: IrReturn) {
            (expression.returnTargetSymbol.owner as? IrFunction)?.let { place(expression.value, it.returnType) }
            super.visitReturn(expression)
        }

        override fun visitSetValue(expression: IrSetValue) {
            place(expression.value, expression.symbol.owner.type)
            super.visitSetValue(expression)
        }

        override fun visitSetField(expression: IrSetField) {
            place(expression.value, expression.symbol.owner.type)
            super.visitSetField(expression)
        }

        override fun visitVararg(expression: IrVararg) {
            for (e in expression.elements) if (e is IrExpression) place(e, expression.varargElementType)
            super.visitVararg(expression)
        }

        override fun visitCall(expression: IrCall) { arguments(expression); super.visitCall(expression) }
        override fun visitConstructorCall(expression: IrConstructorCall) { arguments(expression); super.visitConstructorCall(expression) }
        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { arguments(expression); super.visitDelegatingConstructorCall(expression) }
        override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { arguments(expression); super.visitEnumConstructorCall(expression) }
    }

    private fun arguments(call: IrFunctionAccessExpression) {
        if (call.arguments.none { it != null && (isShape(it) || tupleParts(it) != null) }) return
        val f = call.symbol.owner
        val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
        val own = if (f is IrConstructor) f.parentAsClass.typeParameters + f.typeParameters else f.typeParameters
        own.forEachIndexed { i, p -> call.typeArguments.getOrNull(i)?.let { map[p.symbol] = it } }
        val cls = f.parent as? IrClass
        if (f is IrSimpleFunction && cls != null && cls.typeParameters.isNotEmpty()) {
            val receiver = call.arguments.getOrNull(0)?.type?.let { supertypeOf(it, cls) } as? IrSimpleType ?: return
            cls.typeParameters.forEachIndexed { i, p -> (receiver.arguments.getOrNull(i) as? IrTypeProjection)?.type?.let { map[p.symbol] = it } }
        }
        val unknown = (if (f is IrSimpleFunction) cls?.typeParameters.orEmpty() else emptyList()).plus(own).map { it.symbol }.filter { it !in map }
        f.parameters.forEachIndexed { i, p ->
            val a = call.arguments.getOrNull(i)
            if (a != null && a !is IrVararg && !mentions(p.type, unknown)) place(a, if (map.isEmpty()) p.type else p.type.substitute(map))
        }
    }

    /** An expression whose value is that of a part of it, where a local of an inlined body can be the value. */
    private fun isShape(e: IrExpression): Boolean = e is IrContainerExpression || e is IrWhen || e is IrTry || e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isShape(e.argument)

    /** The value [e] goes where a [to] is expected. [scopes]: the blocks around it whose value it is. True when its type is now that of [to]. */
    private fun place(e: IrExpression, to: IrType, scopes: List<IrContainerExpression> = emptyList()): Boolean {
        tupleParts(e)?.let { parts ->
            val types = (to as? IrSimpleType)?.arguments?.takeIf { TypeMapper.isTuple(to) && it.size == parts.size }?.map { (it as? IrTypeProjection)?.type ?: return false } ?: return false
            if (parts.indices.count { i -> parts[i]?.let { place(it, types[i], scopes) } == true } == 0) return false
            tupleOf(e as IrFunctionAccessExpression, types)
            return true
        }
        if (!isShape(e) && !(e is IrGetValue && scopes.isNotEmpty()) || to !is IrSimpleType || to.arguments.isEmpty()) return false
        val plan = Plan()
        if (plan.fits(e, to, scopes) && plan.isWider) { plan.apply(); return true }
        // a block or branch of the expected type whose own value has another one: `{ ..; if (c) return .. ; result }`, `if (c) xs.map { } else other`
        if (!sameGo(e.type, to)) return false
        when (e) {
            is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { place(it, to, scopes + e) }
            is IrWhen -> for (b in e.branches) place(b.result, to, scopes)
            is IrTry -> { place(e.tryResult, to, scopes); for (c in e.catches) place(c.result, to, scopes) }
            else -> {}
        }
        return false
    }

    /** `Pair(a, b)` or `a to b` made of components of the types [parts]. */
    private fun tupleOf(e: IrFunctionAccessExpression, parts: List<IrType>) {
        parts.forEachIndexed { i, p -> e.typeArguments[i] = p }
        e.type = e.type.classOrNull!!.typeWith(parts)
    }

    /** What has to change for a value to be of the wider type; nothing is changed before all of it is known to fit. */
    private inner class Plan {
        private val variables = IdentityHashMap<IrVariable, IrType>()
        /** The reads that are the value of the block, and all the others that are no stores; the latter have to be among the former. */
        private val values: MutableSet<IrGetValue> = java.util.Collections.newSetFromMap(IdentityHashMap())
        private val others = ArrayList<IrGetValue>()
        private val changes = ArrayList<() -> Unit>()

        /** True when some Go type changes. */
        var isWider = false
            private set

        fun apply() { for (c in changes) c() }

        fun fits(e: IrExpression, to: IrType, scopes: List<IrContainerExpression>): Boolean = value(e, to, scopes) && others.all { it in values }

        private fun value(e: IrExpression, to: IrType, scopes: List<IrContainerExpression>): Boolean = when {
            e.type.isNothing() || isNull(e) -> true
            e is IrGetValue -> read(e, to, scopes)
            e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { value(it, to, scopes + e) } == true && retype(e, to) { e.type = it }
            e is IrWhen -> e.branches.all { value(it.result, to, scopes) } && retype(e, to) { e.type = it }
            e is IrTry -> value(e.tryResult, to, scopes) && e.catches.all { value(it.result, to, scopes) } && retype(e, to) { e.type = it }
            e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST -> value(e.argument, to, scopes) && retype(e, to) { e.type = it; e.typeOperand = it }
            e is IrCall && isFactory(e) -> factory(e, to)
            tupleParts(e) != null -> tuple(e as IrFunctionAccessExpression, to, scopes)
            else -> sameGo(e.type, to)
        }

        private fun retype(e: IrExpression, to: IrType, set: (IrType) -> Unit): Boolean {
            if (TypeMapper.isTuple(e.type)) {
                if (!TypeMapper.isTuple(to)) return false
                changes += { set(if (e.type.isMarkedNullable()) to.makeNullable() else to.makeNotNull()) }
                return true
            }
            val t = widened(e.type, to) ?: return sameGo(e.type, to)
            changes += { set(t) }
            return true
        }

        /** `Pair(matching, rest)`, `a to b`: the code generator makes the literal of the expected type, component by component. */
        private fun tuple(e: IrFunctionAccessExpression, to: IrType, scopes: List<IrContainerExpression>): Boolean {
            val parts = (to as? IrSimpleType)?.takeIf { TypeMapper.isTuple(it) }?.arguments?.map { (it as? IrTypeProjection)?.type ?: return false } ?: return false
            if (parts.size != e.arguments.size) return false
            if (!parts.indices.all { i -> e.arguments[i]?.let { a -> stores(a.type, parts[i]) || value(a, parts[i], scopes) } == true }) return false
            changes += { tupleOf(e, parts) }
            return true
        }

        /** `mutableListOf(a, b)`, `emptyMap()`: made with the wider type arguments, its elements converted. */
        private fun factory(e: IrCall, to: IrType): Boolean {
            val t = widened(e.type, to) as? IrSimpleType ?: return sameGo(e.type, to)
            val args = t.arguments.map { (it as IrTypeProjection).type }
            val vararg = e.arguments.singleOrNull()
            if (vararg != null) {
                if (vararg !is IrVararg) return false
                val element = e.symbol.owner.parameters.single().varargElementType?.substitute(e.symbol.owner.typeParameters.map { it.symbol }.zip(args).toMap()) ?: return false
                if (!vararg.elements.all { it is IrExpression && store(it, element) }) return false
                changes += { vararg.varargElementType = element; vararg.type = vararg.type.classOrNull!!.typeWith(element) }
            }
            if (!sameGo(e.type, t)) isWider = true
            changes += { args.forEachIndexed { i, a -> e.typeArguments[i] = a }; e.type = t }
            return true
        }

        private fun read(e: IrGetValue, to: IrType, scopes: List<IrContainerExpression>): Boolean {
            val v = e.symbol.owner as? IrVariable
            val scope = if (v == null) null else scopes.firstOrNull { s -> s.statements.any { it === v } }
            if (v == null || scope == null || v.isLateinit || v.isMultiResult == true || v.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE || v.origin == IrDeclarationOrigin.FOR_LOOP_ITERATOR) return sameGo(e.type, to)
            val t = (if (TypeMapper.isTuple(v.type)) to.takeIf { TypeMapper.isTuple(it) }?.let { if (v.type.isMarkedNullable()) it.makeNullable() else it.makeNotNull() } else widened(v.type, to)) ?: return sameGo(e.type, to)
            values += e
            changes += { e.type = t }
            variables[v]?.let { return it == t }
            variables[v] = t
            changes += { v.type = t }
            if (!sameGo(v.type, t)) isWider = true
            return v.initializer.let { it == null || value(it, t, emptyList()) } && Uses(v, t).run(scope)
        }

        /** The uses of the local [v] in its block, for the type [t]. */
        private inner class Uses(private val v: IrVariable, private val t: IrType) : IrVisitorVoid() {
            private var ok = true
            private val path = ArrayList<IrElement>()
            private var functions = 0

            fun run(scope: IrContainerExpression): Boolean { scope.accept(this, null); return ok }

            override fun visitElement(element: IrElement) {
                if (!ok) return
                val inner = element is IrFunction || element is IrClass
                if (inner) functions++
                path += element
                element.acceptChildren(this, null)
                path.removeLast()
                if (inner) functions--
            }

            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol === v.symbol && (functions > 0 || !value(expression.value, t, emptyList()))) ok = false
                visitElement(expression)
            }

            override fun visitGetValue(expression: IrGetValue) {
                if (expression.symbol !== v.symbol) return
                val call = path.lastOrNull() as? IrCall
                when {
                    functions > 0 -> ok = false
                    call == null -> others += expression
                    !store(call, expression) -> ok = false
                }
            }

            /** The value of [call] is not used: a statement, or one that Kotlin coerces to `Unit`. */
            private fun isDropped(call: IrCall): Boolean = when (val p = path.getOrNull(path.size - 2)) {
                is IrTypeOperatorCall -> p.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT
                is IrBlockBody -> true
                is IrContainerExpression -> p.statements.last() !== call
                else -> false
            }

            /** [read] is the receiver of [call], an intrinsic that stores elements in the collection, or that has nothing to do with them (`size`, `ensureCapacity`). */
            private fun store(call: IrCall, read: IrGetValue): Boolean {
                val f = call.symbol.owner
                // `tmp == null` of a safe call or an elvis
                if (f.name.asString() == "EQEQ" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir" && call.arguments.any { it != null && isNull(it) }) {
                    changes += { read.type = t }
                    return true
                }
                val receiver = f.parameters.firstOrNull()?.takeIf { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver } ?: return false
                if (call.arguments.firstOrNull() !== read || Builtins.intrinsic(f) == null) return false
                val args = ((t as? IrSimpleType)?.arguments ?: return false).map { (it as? IrTypeProjection)?.type ?: return false }
                val own = receiver.kind == IrParameterKind.ExtensionReceiver
                val parameters: List<IrTypeParameter> =
                    if (own) ((receiver.type as? IrSimpleType)?.arguments ?: return false).map { a -> (a as? IrTypeProjection)?.type?.let(TypeMapper::typeParameter)?.takeIf { it.parent === f } ?: return false }
                    else (f.parent as? IrClass)?.typeParameters ?: return false
                if (parameters.size != args.size) return false
                val wide = parameters.map { it.symbol }.zip(args).toMap()
                for ((i, p) in f.parameters.withIndex()) {
                    val a = call.arguments.getOrNull(i)
                    if (i == 0 || a == null || !mentions(p.type, wide.keys)) continue
                    if (f.name.asString() !in STORES || p.varargElementType != null) return false
                    val element = wide[p.type.classifierOrNull]
                    if (if (element != null) p.type.isMarkedNullable() || !store(a, element) else !elements(a, p.type.substitute(wide))) return false
                }
                if (mentions(f.returnType, wide.keys)) {
                    if (!isDropped(call)) return false
                    changes += { call.type = f.returnType.substitute(wide) }
                }
                changes += { read.type = t }
                if (own) changes += { for (p in parameters) call.typeArguments[p.index] = wide.getValue(p.symbol) }
                return true
            }
        }

        /** [e] is stored as an element of the type [to]: it converts there, or is a new collection that is made as one. */
        private fun store(e: IrExpression, to: IrType): Boolean = isNull(e) || stores(e.type, to) || makes(e) && value(e, to, emptyList())

        /** `result.addAll(e)`: only a new collection of the wider type; one that exists would be copied for each call instead of once at the end. */
        private fun elements(e: IrExpression, to: IrType): Boolean = widened(e.type, to)?.let { sameGo(e.type, it) } == true || makes(e) && value(e, to, emptyList())

        private fun makes(e: IrExpression): Boolean = isShape(e) || tupleParts(e) != null || e is IrCall && isFactory(e)
    }

    private fun isNull(e: IrExpression): Boolean = e is IrConst && e.value == null || e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isNull(e.argument)

    /** The arguments of a `Pair(a, b)`, `Triple(a, b, c)` or `a to b` of Kotlin, null for anything else. */
    private fun tupleParts(e: IrExpression): List<IrExpression?>? {
        val f = (e as? IrFunctionAccessExpression)?.symbol?.owner ?: return null
        val maker = if (f is IrConstructor) f.parentAsClass.kotlinFqName.asString().let { it == "kotlin.Pair" || it == "kotlin.Triple" } else f.kotlinFqName.asString() == "kotlin.to"
        return if (maker) e.arguments else null
    }

    /** `mutableListOf(..)`, `emptyMap()`: a function of `kotlin.collections` without a receiver whose Go is a literal of the collection, of the elements it is given and no others. */
    private fun isFactory(c: IrCall): Boolean {
        val f = c.symbol.owner
        if (f.parent !is IrFile || f.kotlinFqName.parent().asString() != "kotlin.collections" || f.parameters.size > 1 || f.parameters.any { it.varargElementType == null }) return false
        val returned = f.returnType as? IrSimpleType ?: return false
        if (returned.arguments.map { (it as? IrTypeProjection)?.type?.let(TypeMapper::typeParameter) } != f.typeParameters) return false
        return Builtins.intrinsic(f)?.target?.let { it.startsWith("\$R{") || it.startsWith("&[]\$T0{") } == true
    }

    /** The collection type [own] with the type arguments of the collection type [to] that takes it; null when they are no such pair, or [to] has no Go type with these arguments. */
    private fun widened(own: IrType, to: IrType): IrType? {
        val a = collectionKind(own) ?: return null
        if (a != collectionKind(to)) return null
        val args = (to as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.takeIf { p -> p.variance != Variance.IN_VARIANCE }?.type ?: return null }
        val t = own.classOrNull!!.typeWith(args).let { if (own.isMarkedNullable()) it.makeNullable() else it }
        return t.takeIf { TypeMapper.map(it) != null }
    }

    private fun collectionKind(t: IrType): String? = when (t.classFqName?.asString()?.removePrefix("kotlin.collections.")) {
        "List", "MutableList", "Collection", "Iterable" -> "list"
        "Set", "MutableSet" -> "set"
        "Map", "MutableMap" -> "map"
        else -> null
    }

    private fun sameGo(a: IrType, b: IrType): Boolean = a == b || TypeMapper.map(a).let { it != null && it == TypeMapper.map(b) }

    /**
     * True when a value of the type [from] that is stored as an element of the type [to] is converted there without a diagnostic, and the result is the same whether that is done at once
     * or after the last element: a value that goes into a box, an interface or an `any`, a tuple of such values, a function (an adapter). Not a list, map or set of other elements: it
     * would be a copy, and Kotlin's is a view of a collection that may still change.
     */
    private fun stores(from: IrType, to: IrType): Boolean {
        if (sameGo(from, to)) return true
        if (TypeMapper.map(from) == null || TypeMapper.map(to) == null || mentionsTypeParameter(to)) return false
        if (TypeMapper.isGoAny(to)) return true
        val (a, b) = from.makeNotNull() to to.makeNotNull()
        if (TypeMapper.isBoxed(to) && !from.isMarkedNullable()) return sameGo(a, b)
        if (mentionsTypeParameter(from) && (!TypeMapper.isTypeParam(from) || from.isMarkedNullable())) return false
        if (TypeMapper.isTuple(from) && TypeMapper.isTuple(to)) return parts(a, b)?.all { (x, y) -> stores(x, y) } == true
        if (FuncTypes.isFunctionType(from) && FuncTypes.isFunctionType(to) && !FuncTypes.isSuspendType(from) && !FuncTypes.isSuspendType(to)) {
            val p = parts(a, b) ?: return false
            return p.dropLast(1).all { (x, y) -> stores(y, x) } && p.last().let { (x, y) -> stores(x, y) }
        }
        if (!TypeMapper.isInterface(to) || TypeMapper.isIterable(to) || collectionKind(from) != null) return false
        if ((to as IrSimpleType).arguments.isEmpty()) return true
        return supertypeOf(a, to.classOrNull?.owner ?: return false)?.let { sameGo(it, b) } == true
    }

    private fun parts(a: IrType, b: IrType): List<Pair<IrType, IrType>>? {
        val x = (a as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        val y = (b as IrSimpleType).arguments.map { (it as? IrTypeProjection)?.type ?: return null }
        return if (x.size == y.size) x.zip(y) else null
    }

    private fun mentions(type: IrType, of: Collection<IrTypeParameterSymbol>): Boolean =
        type is IrSimpleType && (type.classifier in of || type.arguments.any { a -> (a as? IrTypeProjection)?.type?.let { mentions(it, of) } == true })

    private fun mentionsTypeParameter(t: IrType): Boolean = TypeMapper.isTypeParam(t) || t is IrSimpleType && t.arguments.any { a -> (a as? IrTypeProjection)?.type?.let(::mentionsTypeParameter) == true }

    private companion object {
        /** The functions of `MutableList`, `MutableSet` and `MutableMap` that keep an `E` they are given (`remove`, `contains` and `indexOf` compare it). */
        val STORES = setOf("add", "addAll", "set", "put", "putAll", "plusAssign")
    }
}
