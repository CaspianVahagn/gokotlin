package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktOrigins
import gokotlin.backend.ProgramGenerics
import gokotlin.backend.ProgramGenerics.argument
import gokotlin.backend.ProgramGenerics.differ
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.receiverAs
import gokotlin.backend.codegen.supertypeAs
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.types.Variance

/**
 * P-781: Kotlin infers `Box(Sq(2))` as a `Box<Sq>` also where a `Box<Shape>` is expected, and its `class Box<out T>` makes the one a subtype of the other. Go's generic types
 * have no variance, so the object is made as what the place expects:
 *
 *     val b: Box<Shape> = Box(Sq(2))     ->  Box<Shape>(Sq(2))
 *
 * The JVM erases type arguments, so nobody can tell the two apart. The places are the ones that give a value a type of their own (an argument, a variable, a property, a result, a
 * default value, a branch), the makers the constructors and generic functions whose type parameters decide the type of the result ([plan]), through the branches of an `if` / `when` / `try`,
 * the last expression of a block, the body of a lambda and the conversion of a lambda to a `fun interface`. A value that exists already keeps its type: IrToGo reports it.
 *
 * So every value of the static type `Box<Shape>` is a Go `*Box[Shape]`. Kotlin narrows a variable after an assignment (`b = Box(Circle(1))` makes `b` a `Box<Circle>`): that smart cast
 * has the type arguments of the variable, and what is read from it has the smart cast (`(b.v as Circle)`), [SmartCasts].
 *
 * P-784: an array is the same: `arrayOf(Sq(2))` where an `Array<out Shape>` is expected is an `arrayOf<Shape>(Sq(2))`, a `[]Shape`; [ArrayVariables], the pass before, gives a local that is another name
 * of an array with a narrower element type the type of that array.
 *
 * It runs before the inliners, so that their copies have the types.
 */
class WiderClassArguments : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) = TypeMapper.withIdentityNames {
        val calls = Calls(IrTypeSystemContextImpl(ctx.irBuiltIns))
        val smartCasts = SmartCasts(calls)
        val places = Places(calls)
        for (file in module.files) {
            file.transformChildrenVoid(smartCasts)
            reportSmartCasts(file, smartCasts.left, ctx)
            file.acceptVoid(places)
        }
    }

    /** Reports the smart casts to other type arguments that [SmartCasts] left in place ([left]): Go has no value for them. */
    private fun reportSmartCasts(file: IrFile, left: Set<IrExpression>, ctx: GoktContext) = file.acceptChildrenVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            super.visitTypeOperator(expression)
            val from = expression.argument.type
            if (expression !in left) return
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(expression.startOffset) + 1, fe.getColumnNumber(expression.startOffset) + 1, "unsupported: " + smartCastProblem(from, expression.typeOperand)))
        }
    })

    companion object {
        /** Makes [e], a value that is new in the program after this pass, as the [type] of its place. */
        fun make(e: IrExpression, type: IrType, ctx: GoktContext) = TypeMapper.withIdentityNames { Places(Calls(IrTypeSystemContextImpl(ctx.irBuiltIns))).make(e, type) }

        /**
         * P-875: `val m = mutableListOf(object : R { .. })` of a class: the call is a `MutableList<$object>`, a type that no other declaration can name, so the public property is a
         * `MutableList<out R>`. Nobody else holds the list yet: it is made as a list of `R`.
         */
        internal fun holdsObject(from: IrType, to: IrType): Boolean {
            if (from !is IrSimpleType || to !is IrSimpleType || from.classifier != to.classifier) return false
            return from.arguments.indices.any { i ->
                val (a, b) = (argument(from, i) ?: return@any false) to (argument(to, i) ?: return@any false)
                val c = a.classOrNull?.takeIf { it.isBound }?.owner
                c != null && (c.name.isSpecial || c.origin == GoktOrigins.ANONYMOUS_OBJECT) && b.classOrNull != c.symbol || holdsObject(a, b)
            }
        }

        /** The diagnostic of the smart cast of a [from] to the narrower [to] that an assignment gives a variable. */
        fun smartCastProblem(from: IrType, to: IrType): String {
            val (wide, narrow) = TypeMapper.typeText(from) to TypeMapper.typeText(to)
            return "the smart cast of a variable of the type $wide to $narrow after an assignment (Go has no variance: what is in it has the type $wide; " +
                "read what needs the type $narrow from a `val` of its own, or give the variable to a function with a parameter of the type `$wide`)"
        }
    }

    /** What the calls of generic declarations say about their type arguments. */
    internal class Calls(private val typeSystem: IrTypeSystemContextImpl) {
        /** The type parameters that [call] has arguments for, in the order of its `typeArguments`. */
        fun parameters(call: IrFunctionAccessExpression): List<IrTypeParameter> {
            val f = call.symbol.owner
            return if (f is IrConstructor) f.parentAsClass.typeParameters + f.typeParameters else f.typeParameters
        }

        /** The type arguments of [call], those of the class of its receiver included; null when one is not known. */
        fun substitution(call: IrFunctionAccessExpression): Map<IrTypeParameterSymbol, IrType>? {
            val f = call.symbol.owner
            val map = LinkedHashMap<IrTypeParameterSymbol, IrType>()
            val cls = f.parent as? IrClass
            if (f !is IrConstructor && cls != null && cls.typeParameters.isNotEmpty()) {
                val receiver = call.dispatchReceiver?.type?.let { receiverAs(it, cls) } ?: return null
                cls.typeParameters.forEachIndexed { i, p -> map[p.symbol] = argument(receiver, i) ?: return null }
            }
            parameters(call).forEachIndexed { i, p -> map[p.symbol] = call.typeArguments.getOrNull(i) ?: return null }
            return map
        }

        fun result(f: IrFunction): IrType = if (f is IrConstructor) f.parentAsClass.defaultType else f.returnType

        /**
         * What the type parameters in [declared] have to be for it to be the type [wide], added to [found]; false when one of them would have to be two types. A part of [wide] that is a star
         * projection, or a type that [declared] is no subtype of, decides nothing.
         */
        fun unify(declared: IrType, wide: IrType, parameters: Set<IrTypeParameterSymbol>, found: MutableMap<IrTypeParameterSymbol, IrType>): Boolean {
            val p = declared.classifierOrNull
            if (p is IrTypeParameterSymbol) {
                if (p !in parameters) return true
                // the `T?` of `Int?` is `T = Int`
                val type = if (declared.isMarkedNullable() && wide.isMarkedNullable()) wide.makeNotNull() else wide
                val known = found.put(p, type) ?: return true
                return !ProgramGenerics.argumentsDiffer(known, type)
            }
            val target = (wide as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return true
            if (wide.arguments.isEmpty() || TypeMapper.isErased(wide)) return true
            val own = supertypeAs(declared.makeNotNull(), target) ?: return true
            return wide.arguments.indices.all { i -> unify(argument(own, i) ?: return@all true, argument(wide, i) ?: return@all true, parameters, found) }
        }

        /**
         * The type arguments that make the result of [call] a [wide], by type parameter; null when it cannot be made as one. The callee has to have type parameters that say it, which it does
         * not look at itself (`reified`), and to take the arguments of the call as they are with the new ones: `boxOf(mutableListOf(Sq(1)))` of a `fun <T> boxOf(xs: MutableList<T>)` does not.
         */
        fun plan(call: IrExpression, wide: IrType): Map<IrTypeParameterSymbol, IrType>? {
            if (call !is IrCall && call !is IrConstructorCall) return null
            val f = call.symbol.owner
            if (GoStub.ofFunction(f) != null || (f.parent as? IrClass)?.let { GoStub.isStubClass(it) || it.isInner } == true) return null
            val parameters = parameters(call)
            val all = if (parameters.isEmpty()) return null else substitution(call) ?: return null
            val declared = result(f)
            val found = LinkedHashMap<IrTypeParameterSymbol, IrType>()
            if (!unify(declared, wide, parameters.map { it.symbol }.toSet(), found)) return null
            // a call that cannot be null stays one: `T = Box<Shape>` where a `Box<Shape>?` is expected
            (declared.classifierOrNull as? IrTypeParameterSymbol)?.let { p -> found[p]?.let { if (all[p]?.isMarkedNullable() == false) found[p] = it.makeNotNull() } }
            found.entries.removeAll { (p, t) -> !ProgramGenerics.argumentsDiffer(all.getValue(p), t) && !holdsObject(all.getValue(p), t) }
            return found.takeIf { it.isNotEmpty() && admits(call, all, it) }
        }

        /** True when [call] can have the type arguments [new] instead of its own ones ([old], all that its types can name). */
        fun admits(call: IrFunctionAccessExpression, old: Map<IrTypeParameterSymbol, IrType>, new: Map<IrTypeParameterSymbol, IrType>): Boolean {
            val f = call.symbol.owner
            val all = old + new
            for ((p, t) in new) {
                if (p.owner.isReified) return false
                if (p.owner.superTypes.any { !isSubtype(t, it.substitute(all)) }) return false
            }
            val library = isLibrary(f)
            return f.parameters.withIndex().all { (i, p) ->
                val a = call.arguments.getOrNull(i) ?: return@all true
                if (a is IrVararg) {
                    val element = p.varargElementType?.substitute(all) ?: return@all false
                    return@all a.elements.all { e -> if (e is IrExpression) isSubtype(e.type, element) else e is IrSpreadElement && isSubtype(e.expression.type, p.type.substitute(all)) }
                }
                val type = p.type.substitute(all)
                isSubtype(a.type, type) &&
                    // `xs.first()` of a list that exists: its result is not made by the call, so the place says what does not fit
                    !(library && p.kind != IrParameterKind.Regular && differ(a.type, type) && !made(a, type))
            }
        }

        /** True when the arguments of [call] are what its parameters take with its type arguments and those of its receiver. */
        fun fits(call: IrFunctionAccessExpression): Boolean {
            val all = substitution(call) ?: return false
            return call.symbol.owner.parameters.withIndex().all { (i, p) ->
                val a = call.arguments.getOrNull(i)
                a == null || a is IrVararg || p.kind == IrParameterKind.DispatchReceiver || isSubtype(a.type, p.type.substitute(all))
            }
        }

        /** True when [e] is a value that is made where it stands, as a [wide]. */
        private fun made(e: IrExpression, wide: IrType): Boolean = !differ(e.type, wide) || plan(e, wide) != null

        /**
         * P-784: true when [e] gives a [wide] once each place in it has its type: a call that [plan] makes so with arguments that do as well, each branch, the result of a lambda. False for a value
         * that exists with other type arguments (a variable, a property, the result of a function that says its type).
         */
        fun makes(e: IrExpression, wide: IrType): Boolean = when (e) {
            is IrWhen -> e.branches.all { makes(it.result, wide) }
            is IrTry -> makes(e.tryResult, wide) && e.catches.all { makes(it.result, wide) }
            is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let { makes(it, wide) } ?: !differ(e.type, wide)
            is IrFunctionExpression -> !differ(e.type, wide) && results(e.function).all { makes(it, e.function.returnType) } || FuncTypes.isFunctionType(wide) && result(wide).let { r -> r != null && results(e.function).all { makes(it, r) } }
            else -> e.type.isNothing() || !differ(e.type, wide) || plan(e, wide)?.let { new ->
                val all = substitution(e as IrFunctionAccessExpression).orEmpty() + new
                e.symbol.owner.parameters.withIndex().all { (i, p) ->
                    val a = e.arguments.getOrNull(i)
                    when {
                        a == null || p.kind == IrParameterKind.DispatchReceiver -> true
                        // the spread of an array is a copy
                        a is IrVararg -> p.varargElementType?.substitute(all).let { t -> t == null || a.elements.all { v -> v !is IrExpression || makes(v, t) } }
                        else -> makes(a, p.type.substitute(all))
                    }
                }
            } == true
        }

        private fun result(function: IrType): IrType? = (function as? IrSimpleType)?.arguments?.let { argument(function, it.lastIndex) }

        /** The values that the function [f] of a lambda returns. */
        private fun results(f: IrFunction): List<IrExpression> = ArrayList<IrExpression>().also { out ->
            f.body?.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitReturn(expression: IrReturn) {
                    if (expression.returnTargetSymbol == f.symbol) out += expression.value
                    super.visitReturn(expression)
                }
            })
        }

        /** True when Kotlin takes an [a] as a [b]: a function with the result `struct{}` ([TypeMapper.unitResult]) is a `() -> Unit` for it, and IrToGo converts the one to the other. */
        fun isSubtype(a: IrType, b: IrType): Boolean = kotlinType(a).isSubtypeOf(kotlinType(b), typeSystem)

        /** [t] with `Unit` for each [TypeMapper.unitResult]. */
        private fun kotlinType(t: IrType): IrType {
            if (!TypeMapper.hasUnitResult(t)) return t
            val s = t as IrSimpleType
            val result = if (TypeMapper.givesUnitValue(s)) s.arguments.lastIndex else -1
            return IrSimpleTypeImpl(s.classifier, s.nullability, s.arguments.mapIndexed { i, a ->
                val p = a as? IrTypeProjection ?: return@mapIndexed a
                makeTypeProjection(if (i == result) typeSystem.irBuiltIns.unitType else kotlinType(p.type), p.variance)
            }, s.annotations)
        }

        fun isLibrary(f: IrFunction): Boolean {
            var d: Any? = f
            while (d is org.jetbrains.kotlin.ir.declarations.IrDeclaration) d = d.parent
            return d !is IrFile || !UserCode.isUser(d)
        }

        /** Gives [call] the type arguments [new]: its type, and those of its `vararg` arguments, follow. */
        fun apply(call: IrFunctionAccessExpression, new: Map<IrTypeParameterSymbol, IrType>) {
            parameters(call).forEachIndexed { i, p -> new[p.symbol]?.let { call.typeArguments[i] = it } }
            val all = substitution(call) ?: return
            val f = call.symbol.owner
            call.type = result(f).substitute(all)
            f.parameters.forEachIndexed { i, p ->
                val a = call.arguments.getOrNull(i) ?: return@forEachIndexed
                if (a is IrVararg) {
                    p.varargElementType?.let { a.varargElementType = it.substitute(all) }
                    a.type = p.type.substitute(all)
                }
                // the `null` of a `T` that is a type parameter of the caller is the zero value of it, which the type of the constant says
                val type = p.type.substitute(all)
                if (a is IrConst && a.value == null && type.classifierOrNull is IrTypeParameterSymbol) a.type = type
            }
        }
    }

    /** The places that expect a type. */
    private class Places(private val calls: Calls) : IrVisitorVoid() {
        fun make(e: IrExpression, type: IrType) {
            expect(e, type)
            e.acceptVoid(this)
        }

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitVariable(declaration: IrVariable) {
            declaration.initializer?.let { expect(it, declaration.type) }
            super.visitVariable(declaration)
        }

        override fun visitValueParameter(declaration: IrValueParameter) {
            declaration.defaultValue?.let { expect(it.expression, declaration.type) }
            super.visitValueParameter(declaration)
        }

        override fun visitField(declaration: IrField) {
            declaration.initializer?.let { expect(it.expression, declaration.type) }
            super.visitField(declaration)
        }

        /** `val b: Box<Shape> by lazy { Box(Sq(2)) }`: the delegate is inferred from the block, and the property has the type. */
        override fun visitProperty(declaration: IrProperty) {
            val field = declaration.backingField
            val getter = declaration.getter
            if (declaration.isDelegated && field != null && getter != null) lazyDelegate(field.type, getter.returnType)?.let { type ->
                field.type = type
                getter.acceptVoid(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                    override fun visitGetField(expression: IrGetField) {
                        super.visitGetField(expression)
                        if (expression.symbol == field.symbol) expression.type = type
                    }
                })
            }
            super.visitProperty(declaration)
        }

        override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
            val delegate = declaration.delegate
            if (delegate != null) lazyDelegate(delegate.type, declaration.type)?.let { type ->
                delegate.type = type
                declaration.getter.acceptVoid(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                    override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == delegate.symbol) expression.type = type }
                })
            }
            super.visitLocalDelegatedProperty(declaration)
        }

        /** The type of the `lazy` delegate of the type [delegate] for a property of the type [property], or null when it has it. */
        private fun lazyDelegate(delegate: IrType, property: IrType): IrType? {
            if (!TypeMapper.isLazy(delegate)) return null
            val value = argument(delegate, 0) ?: return null
            // P-859: `val x: Int by lazy { throw e }` is a `Lazy<Nothing>`, which Go would hold without a value
            // P-878: `val x: String? by lazyOf(null)` is a `Lazy<Nothing?>`, whose Go value is an `any`
            val none = value.isNothing() && !property.isNothing() || value.isNullableNothing() && !property.isNullableNothing()
            if (!differ(value, property) && !holdsObject(value, property) && !none) return null
            return delegate.classOrNull?.typeWith(property)
        }

        override fun visitReturn(expression: IrReturn) {
            (expression.returnTargetSymbol.owner as? IrFunction)?.let { expect(expression.value, it.returnType) }
            super.visitReturn(expression)
        }

        override fun visitSetValue(expression: IrSetValue) {
            expect(expression.value, expression.symbol.owner.type)
            super.visitSetValue(expression)
        }

        override fun visitSetField(expression: IrSetField) {
            expect(expression.value, expression.symbol.owner.type)
            super.visitSetField(expression)
        }

        override fun visitWhen(expression: IrWhen) {
            for (b in expression.branches) expect(b.result, expression.type)
            super.visitWhen(expression)
        }

        override fun visitTry(aTry: IrTry) {
            expect(aTry.tryResult, aTry.type)
            for (c in aTry.catches) expect(c.result, aTry.type)
            super.visitTry(aTry)
        }

        override fun visitContainerExpression(expression: IrContainerExpression) {
            (expression.statements.lastOrNull() as? IrExpression)?.let { expect(it, expression.type) }
            super.visitContainerExpression(expression)
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            // `Box(Sq(2)) as Box<Shape>`
            if (expression.operator == IrTypeOperator.CAST || expression.operator == IrTypeOperator.SAFE_CAST) expect(expression.argument, expression.typeOperand)
            super.visitTypeOperator(expression)
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            consumer(expression)
            val f = expression.symbol.owner
            val map = calls.substitution(expression)
            f.parameters.forEachIndexed { i, p ->
                val a = expression.arguments.getOrNull(i) ?: return@forEachIndexed
                if (map == null && p.type.let { it.classifierOrNull is IrTypeParameterSymbol || (it as? IrSimpleType)?.arguments?.isNotEmpty() == true }) return@forEachIndexed
                val type = if (map == null) p.type else placeType(p.type, map)
                if (a is IrVararg) a.elements.forEach { e -> if (e is IrExpression) expect(e, p.varargElementType?.takeIf { map != null }?.let { placeType(it, map!!) } ?: a.varargElementType) else if (e is IrSpreadElement) spread(e.expression, type) } else expect(a, type)
            }
            if (map != null && TypeMapper.isLazy(expression.type)) f.parameters.forEachIndexed { i, p -> lazyInitializer(expression.arguments.getOrNull(i), placeType(p.type, map)) }
            super.visitFunctionAccess(expression)
        }

        /** P-859: the lambda [a] of a `lazy<R> { object : R { .. } }` gives the [type] that the `Lazy` holds: Go infers the type of the `rt.Lazy` from it. */
        private fun lazyInitializer(a: IrExpression?, type: IrType) {
            if (a !is IrFunctionExpression || !FuncTypes.isFunctionType(type)) return
            val value = argument(type, 0) ?: return
            if (ProgramGenerics.argumentsDiffer(a.function.returnType, value) || holdsObject(a.function.returnType, value)) lambda(a, type, always = true)
        }

        /**
         * `boxes += Box(Sq(2))` of a `MutableList<Box<Shape>>`: the receiver is a `MutableCollection<in T>`, for which Kotlin infers `T = Box<Sq>`. The value goes into the collection, so
         * `T` is what the collection holds.
         */
        private fun consumer(call: IrFunctionAccessExpression) {
            val f = call.symbol.owner
            if (f.typeParameters.isEmpty()) return
            val at = f.parameters.indexOfFirst { it.kind == IrParameterKind.ExtensionReceiver }
            val declared = f.parameters.getOrNull(at)?.type as? IrSimpleType ?: return
            if (declared.arguments.none { (it as? IrTypeProjection)?.variance == Variance.IN_VARIANCE }) return
            val c = declared.classOrNull?.takeIf { it.isBound }?.owner ?: return
            val receiver = call.arguments[at]?.type?.let { supertypeAs(it.makeNotNull(), c) } as? IrSimpleType ?: return
            val old = calls.substitution(call) ?: return
            val new = LinkedHashMap<IrTypeParameterSymbol, IrType>()
            for ((i, a) in declared.arguments.withIndex()) {
                val p = (a as? IrTypeProjection)?.takeIf { it.variance == Variance.IN_VARIANCE }?.type?.classifierOrNull as? IrTypeParameterSymbol ?: continue
                val held = argument(receiver, i) ?: continue
                if (differ(old[p] ?: continue, held)) new[p] = held
            }
            if (new.isNotEmpty() && calls.admits(call, old, new)) calls.apply(call, new)
        }

        /** The type of a parameter that is declared as [declared]: an `Array<() -> T>` or a `List<() -> T>` with `T = Unit` takes functions with the result `struct{}` ([TypeMapper.instantiate]). */
        private fun placeType(declared: IrType, arguments: Map<IrTypeParameterSymbol, IrType>): IrType =
            if (FuncTypes.isFunctionType(declared)) declared.substitute(arguments) else TypeMapper.instantiate(declared, arguments)

        /** The spread `*arr` of an array into a `vararg` copies it (IrToGo converts the elements): only a class of the program in its elements, or a function with the result `struct{}`, has to be made at the type of the place. */
        private fun spread(e: IrExpression, type: IrType) {
            val element = argument(type, 0) ?: return
            if (TypeMapper.givesUnitValue(element) || differ(argument(e.type, 0) ?: return, element)) expect(e, type)
        }

        /** [e] goes where a value of [type] is expected. */
        private fun expect(e: IrExpression, type: IrType) {
            if ((type as? IrSimpleType)?.arguments.isNullOrEmpty() || !differ(e.type, type) && !holdsObject(e.type, type)) return
            when (e) {
                is IrFunctionAccessExpression -> calls.plan(e, type)?.let { calls.apply(e, it) }
                // the branches and the last expression are visited next, with the type set here
                is IrWhen -> e.type = nullableAs(type, e.type)
                is IrTry -> e.type = nullableAs(type, e.type)
                is IrContainerExpression -> e.type = nullableAs(type, e.type)
                is IrFunctionExpression -> lambda(e, type)
                is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.SAM_CONVERSION) samConversion(e, type)
                else -> {}
            }
        }

        private fun nullableAs(type: IrType, own: IrType): IrType = if (own.isMarkedNullable()) type else type.makeNotNull()

        /** The lambda [e] where the function type [type] is expected: its body gives the result that [type] has. With [always] also a result that is no generic class. */
        private fun lambda(e: IrFunctionExpression, type: IrType, always: Boolean = false) {
            val own = e.type as? IrSimpleType ?: return
            if (!FuncTypes.isFunctionType(type) || !FuncTypes.isFunctionType(own)) return
            val last = own.arguments.lastIndex
            if ((type as IrSimpleType).arguments.size != own.arguments.size) return
            val wide = argument(type, last) ?: return
            if (!always && !differ(e.function.returnType, wide)) return
            val result = if (always) wide else nullableAs(wide, e.function.returnType)
            e.function.returnType = result
            e.type = IrSimpleTypeImpl(own.classifier, own.nullability, own.arguments.mapIndexed { i, a -> if (i == last) makeTypeProjection(result, Variance.INVARIANT) else a }, own.annotations)
        }

        /** `Src { Sq(3) }`, the conversion of a function to the `fun interface` of [type]. */
        private fun samConversion(e: IrTypeOperatorCall, type: IrType) {
            val c = ProgramGenerics.instantiated(type) ?: return
            if (e.typeOperand.classOrNull != c.symbol) return
            e.typeOperand = type.makeNotNull()
            e.type = nullableAs(type, e.type)
            val method = c.declarations.filterIsInstance<IrSimpleFunction>().singleOrNull { it.modality == Modality.ABSTRACT } ?: return
            val f = e.argument as? IrFunctionExpression ?: return
            val own = f.type as? IrSimpleType ?: return
            if (own.arguments.isEmpty()) return
            val result = method.returnType.substitute(c.typeParameters.mapIndexed { i, p -> p.symbol to (argument(type, i) ?: return) }.toMap())
            lambda(f, IrSimpleTypeImpl(own.classifier, own.nullability, own.arguments.mapIndexed { i, a -> if (i == own.arguments.lastIndex) makeTypeProjection(result, Variance.INVARIANT) else a }, own.annotations))
        }
    }

    /**
     * The smart cast of a `Box<Shape>` to a `Box<Circle>`, or of a `Res<Shape>` to an `Ok<Circle>`, that Kotlin makes after an assignment: the object has the type argument `Shape` in Go. The
     * cast is one to `Box<Shape>` (`Ok<Shape>`), the calls that take it are made for that type, and the result that is a `T` has the smart cast.
     */
    private class SmartCasts(private val calls: Calls) : IrElementTransformerVoid() {
        /** The expressions that have other type arguments than Kotlin gave them, with the type that it gave. */
        private val changed = java.util.IdentityHashMap<IrExpression, IrType>() // lookups only

        /** The smart casts that stay because what takes the value does not take it with its own type arguments. */
        val left: MutableSet<IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap()) // lookups only

        /** The calls that give a list, map or function of a changed value (`b.items`), which keeps its smart cast, with the type that the call has without the cast. */
        private val containers = java.util.IdentityHashMap<IrExpression, IrType>() // lookups only

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            super.visitTypeOperator(expression)
            if (expression.operator != IrTypeOperator.IMPLICIT_CAST) return expression
            val from = expression.argument.type
            val declared = ProgramGenerics.invariantInGo(from) ?: return expression
            val narrow = expression.typeOperand
            val c = ProgramGenerics.invariantInGo(narrow) ?: return expression
            val differing = ProgramGenerics.differingArguments(narrow, from).ifEmpty { return expression }
            // the type parameters of the narrower class that are the arguments of the declared one
            val own = supertypeAs(c.defaultType, declared) ?: return expression
            val arguments = c.typeParameters.mapIndexedTo(ArrayList()) { i, _ -> argument(narrow, i) ?: return expression }
            for (i in differing) {
                val p = c.typeParameters.indexOfFirst { it.symbol == argument(own, i)?.classifierOrNull }
                if (p >= 0) arguments[p] = argument(from, i) ?: return expression
            }
            val type = c.typeWith(arguments).let { if (narrow.isMarkedNullable()) it.makeNullable() else it }
            expression.typeOperand = type
            expression.type = type
            val result = if (c === declared && from.isMarkedNullable() == type.isMarkedNullable()) expression.argument else expression
            changed[result] = narrow
            return result
        }

        /**
         * P-784: `for (x in a)` of an `Array<out Shape>` that Kotlin reads as the `Array<Sq>` it was given last: the loop walks the array as it is declared, and each element has the smart cast.
         */
        override fun visitBlock(expression: IrBlock): IrExpression {
            val iterator = expression.statements.firstOrNull() as? IrVariable
            val source = iterator?.initializer as? IrCall
            val cast = source?.dispatchReceiver as? IrTypeOperatorCall
            if (expression.origin == IrStatementOrigin.FOR_LOOP && cast?.operator == IrTypeOperator.IMPLICIT_CAST) {
                val wide = ProgramGenerics.arrayElement(cast.argument.type)
                val narrow = ProgramGenerics.arrayElement(cast.typeOperand)
                if (wide != null && narrow != null && ProgramGenerics.argumentsDiffer(wide, narrow) && !cast.argument.type.isMarkedNullable()) {
                    source.dispatchReceiver = cast.argument
                    retypeIterator(iterator, source, wide)
                    expression.transformChildrenVoid(object : IrElementTransformerVoid() {
                        override fun visitGetValue(expression: IrGetValue): IrExpression = expression.also { if (it.symbol == iterator.symbol) it.type = iterator.type }
                        override fun visitCall(expression: IrCall): IrExpression {
                            super.visitCall(expression)
                            if (expression.origin != IrStatementOrigin.FOR_LOOP_NEXT || (expression.dispatchReceiver as? IrGetValue)?.symbol != iterator.symbol) return expression
                            expression.type = wide
                            return expression
                        }
                        // the variable of the loop is the element of the array, the one of the program its smart cast; ForLoopsLowering makes a temporary of the name `destruct`
                        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                            super.visitContainerExpression(expression)
                            val at = expression.statements.indexOfFirst { s -> ((s as? IrVariable)?.initializer as? IrCall)?.let { it.origin == IrStatementOrigin.FOR_LOOP_NEXT && (it.dispatchReceiver as? IrGetValue)?.symbol == iterator.symbol } == true }
                            if (at < 0) return expression
                            val v = expression.statements[at] as IrVariable
                            val element = buildVariable(v.parent, v.startOffset, v.endOffset, IrDeclarationOrigin.FOR_LOOP_VARIABLE, Name.identifier("destruct"), wide).also { it.initializer = v.initializer }
                            v.origin = IrDeclarationOrigin.DEFINED
                            v.initializer = cast(IrGetValueImpl(v.startOffset, v.endOffset, wide, element.symbol), narrow)
                            expression.statements.add(at, element)
                            return expression
                        }
                    })
                }
            }
            return super.visitBlock(expression)
        }

        /**
         * A call that takes a changed value has the type arguments that follow from it, and its result the smart cast. Where the call does not take the value (a lambda for a `Circle`, a `reified`
         * type parameter), the value keeps the smart cast, which IrToGo reports. So does a list, map or function in the result (`b.items`), but as the receiver of a member that gives none (`b.items.size`).
         */
        override fun visitFunctionAccess(expression: IrFunctionAccessExpression): IrExpression {
            super.visitFunctionAccess(expression)
            val f = expression.symbol.owner
            val receiver = expression.dispatchReceiver
            val wide = containers[receiver]
            if (receiver is IrCall && wide != null && f.typeParameters.isEmpty()) {
                val narrow = expression.type
                val given = receiver.type
                receiver.type = wide
                val type = calls.substitution(expression)?.let { f.returnType.substitute(it) }
                if (type != null && calls.fits(expression) && (!ProgramGenerics.argumentsDiffer(type, narrow) || f.returnType.classifierOrNull is IrTypeParameterSymbol && !differ(narrow, type))) {
                    receiver.dispatchReceiver = (receiver.dispatchReceiver as IrTypeOperatorCall).argument
                    return typed(expression, type, narrow)
                }
                receiver.type = given
            }
            if (expression.arguments.none { it in changed }) return expression
            val narrow = expression.type
            val old = calls.substitution(expression) ?: return kept(expression)
            val own = f.typeParameters.map { it.symbol }.toSet()
            val found = LinkedHashMap<IrTypeParameterSymbol, IrType>()
            for ((i, p) in f.parameters.withIndex()) {
                val a = expression.arguments.getOrNull(i) ?: continue
                if (a !in changed || p.kind == IrParameterKind.DispatchReceiver) continue
                // an `Ok<Shape>` for a `Res<T>`: as the `Res<Shape>` it is
                val given = p.type.classOrNull?.takeIf { it.isBound }?.owner?.let { supertypeAs(a.type.makeNotNull(), it) } ?: a.type
                if (!calls.unify(p.type, given, own, found)) return kept(expression)
            }
            found.entries.removeAll { (p, t) -> !ProgramGenerics.argumentsDiffer(old.getValue(p), t) }
            if (found.isNotEmpty()) if (calls.admits(expression, old, found)) calls.apply(expression, found) else return kept(expression)
            if (!calls.fits(expression)) return kept(expression)
            if (f is IrConstructor) return expression
            val type = f.returnType.substitute(calls.substitution(expression) ?: return expression)
            if (ProgramGenerics.argumentsDiffer(type, narrow) && ProgramGenerics.invariantInGo(type) == null && (f.returnType.classifierOrNull !is IrTypeParameterSymbol || differ(narrow, type))) {
                if (found.isNotEmpty()) calls.apply(expression, old.filterKeys { it in found })
                val alone = expression.arguments.withIndex().all { (i, a) -> a !in changed || f.parameters[i].kind == IrParameterKind.DispatchReceiver }
                kept(expression)
                expression.type = narrow
                if (alone && found.isEmpty()) containers[expression] = type
                return expression
            }
            return typed(expression, type, narrow)
        }

        /** [call] with its new type [type] where Kotlin has a [narrow]. */
        private fun typed(call: IrFunctionAccessExpression, type: IrType, narrow: IrType): IrExpression {
            if (!ProgramGenerics.argumentsDiffer(type, narrow)) return call
            call.type = type
            return if (ProgramGenerics.invariantInGo(type) != null) call.also { changed[it] = narrow } else cast(call, narrow)
        }

        /** [call] with the smart casts of its arguments as Kotlin has them. */
        private fun kept(call: IrFunctionAccessExpression): IrExpression {
            for (i in call.arguments.indices) call.arguments[i]?.let { a -> changed[a]?.let { type -> call.arguments[i] = cast(a, type).also { left += it } } }
            return call
        }

        private fun cast(e: IrExpression, type: IrType): IrExpression = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, type, IrTypeOperator.IMPLICIT_CAST, type, e)
    }
}
