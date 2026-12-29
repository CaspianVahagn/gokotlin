package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.BaseReads
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/*
 * P-816: where the value of a defined non-struct Go type (`scanner.ErrorList`, `slog.Level`) lives. Kotlin holds the Go value itself, so a method with a pointer receiver changes the
 * variable or field that it is called on, its *place*: a variable, a field, or what a box holds (`T?` is Go's `*T`, so `n!!` and a smart cast `n` are `*n`).
 */

/** This read of a variable or field goes where a `T?` is expected and a pointer-receiver method is called through that box: the box is the address of the place (`&h.List`), not a new one. */
internal var IrExpression.boxedInPlace: Boolean? by irAttribute(copyByDefault = true)

/** True for a defined non-struct Go type that Kotlin holds as the Go value (its nullable form is a box, `*T`). */
internal fun isGoValue(t: IrType): Boolean = t.classOrNull?.owner?.let { GoStub.isValue(it) && !GoStub.isFuncType(it) } == true

/** The box that [e] reads: `n` of the smart cast of a `T?` to the `T` of [isGoValue]. */
internal fun boxRead(e: IrExpression?): IrExpression? {
    val cast = e as? IrTypeOperatorCall ?: return null
    if (cast.operator != IrTypeOperator.IMPLICIT_CAST || cast.type.isMarkedNullable() || !isGoValue(cast.type)) return null
    return cast.argument.takeIf { it.type.isMarkedNullable() && it.type.classOrNull == cast.type.classOrNull }
}

internal fun isNotNullCheck(e: IrExpression?): Boolean = e is IrCall && e.symbol.owner.name.asString() == "CHECK_NOT_NULL" && e.arguments.size == 1

/** The receiver [e] without the casts that change nothing for Go, and with `n!!` as the read of the box `n!!` ([boxRead]), so that a box has one shape. */
internal fun asPlace(e: IrExpression): IrExpression {
    var x = e
    while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST && isGoValue(x.type) && x.type.classOrNull == x.argument.type.classOrNull && x.type.isMarkedNullable() == x.argument.type.isMarkedNullable()) x = x.argument
    if (!isNotNullCheck(x) || !isGoValue(x.type) || x.type.isMarkedNullable()) return x
    val operand = (x as IrCall).arguments[0] ?: return x
    if (!operand.type.isMarkedNullable()) return asPlace(operand)
    val value = operand.type.makeNotNull()
    x.type = value.makeNullable()
    return IrTypeOperatorCallImpl(x.startOffset, x.endOffset, value, IrTypeOperator.IMPLICIT_CAST, value, x)
}

/** [e] is a field or a package variable that Go can take the address of: `p.f`, `x.F`, `pkg.V`; not a constant, not a getter that is a function, not the `rt.Opt` of a `T?`, whose value is read out of it. */
internal fun isFieldPlace(e: IrExpression?): Boolean {
    if (e is IrGetField) return !TypeMapper.isOpt(e.symbol.owner.type)
    val getter = (e as? IrCall)?.symbol?.owner ?: return false
    val property = getter.correspondingPropertySymbol?.owner ?: return false
    if (property.getter !== getter || e.superQualifierSymbol != null || TypeMapper.isOpt(getter.returnType)) return false
    GoStub.ofFunction(if (getter.isFakeOverride) getter.resolveFakeOverride() ?: return false else getter)?.let { return it.value.isEmpty() }
    val owner = getter.parent as? IrClass ?: return !property.isDelegated && getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR
    return !owner.isValue && (isFieldRead(getter) || BaseReads.isOwnField(property, e.arguments.firstOrNull()?.let(BaseReads::thisClassOf)))
}

/** A variable that the compiler made for a receiver or an argument, not one that the program declares. */
internal fun isTemporary(v: IrValueDeclaration): Boolean = v is IrVariable && !v.isVar && !v.isLateinit && (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE ||
    v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER)

/** The `var` that holds the result of an inlined function with more than one `return` (`xs.firstOrNull()`): it is assigned once on every path. */
internal fun isResultTemporary(v: IrValueDeclaration): Boolean = v is IrVariable && v.isVar && v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE

/** The values that the temporary [v] may hold: its initialiser, or what is assigned to a result ([isResultTemporary]). */
internal fun valuesOf(v: IrVariable): List<IrExpression> {
    if (!isResultTemporary(v)) return listOfNotNull(v.initializer)
    val all = ArrayList<IrExpression>()
    (v.parent as? IrElement)?.accept(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
        override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == v.symbol) all += expression.value; super.visitSetValue(expression) }
    }, null)
    return listOfNotNull(v.initializer) + all
}

/** The expressions one of which is the value of [e]: the branches of a `when`, the last statement of a block. */
internal fun leaves(e: IrExpression?): List<IrExpression> = when (e) {
    null -> emptyList()
    is IrWhen -> e.branches.flatMap { leaves(it.result) }
    is IrContainerExpression -> leaves(e.statements.lastOrNull() as? IrExpression)
    is IrTypeOperatorCall if e.operator == IrTypeOperator.IMPLICIT_CAST && isGoValue(e.type) && e.type.classOrNull == e.argument.type.classOrNull && boxRead(e) == null -> leaves(e.argument)
    else -> listOf(e)
}

/**
 * P-816: the receiver of `with(h.list) { }` / `apply` / `run` / `let` / `?.` is a temporary of the inliner, `_t1 := h.List`, which is a copy in Go. Where a pointer-receiver method is called on it,
 * the place that it was read from takes its reads (`h.List.Add(..)`), as long as nothing can put another value there meanwhile ([Replacements]): then Kotlin's receiver is still the old value.
 * What the place is reached through is evaluated once, where the temporary was (`_t1 := rt.NotNilPtr(h.Inner)`, `_t1.List.Add(..)`).
 */
internal class GoValuePlaces(private val kit: IrKit, private val replacements: Replacements) {
    /** The variables of [root] that a pointer-receiver method of their value is called on, and those that such a one was read from. Lookups only. */
    private val receivers = HashSet<IrValueSymbol>()

    fun run(root: IrElement, parent: IrDeclarationParent) {
        var any = false
        val temporaries = ArrayList<IrVariable>()
        root.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { if ((isTemporary(declaration) || isResultTemporary(declaration)) && isGoValue(declaration.type)) temporaries += declaration; super.visitVariable(declaration) }
            override fun visitCall(expression: IrCall) {
                if (!Effects.isPtr(expression)) addressOperand(expression)?.let { any = true; variableOf(it)?.let { v -> receivers += v } }
                super.visitCall(expression)
            }
        }, null)
        if (!any) return
        do {
            var more = false
            for (v in temporaries) if (v.symbol in receivers) for (l in valuesOf(v).flatMap(::leaves)) variableOf(l)?.let { if (receivers.add(it)) more = true }
        } while (more)
        root.accept(Placing(parent), null)
    }

    /** The variable that [e] reads, or whose box it reads. */
    private fun variableOf(e: IrExpression): IrValueSymbol? {
        var x = e
        while (true) x = when {
            x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST -> x.argument
            isNotNullCheck(x) -> (x as IrCall).arguments[0] ?: return null
            else -> return (x as? IrGetValue)?.symbol
        }
    }

    private inner class Placing(private var parent: IrDeclarationParent) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

        override fun visitFunction(declaration: IrFunction) {
            val saved = parent
            parent = declaration
            super.visitFunction(declaration)
            parent = saved
        }

        override fun visitBlockBody(body: IrBlockBody) { place(body.statements); super.visitBlockBody(body) }

        override fun visitContainerExpression(expression: IrContainerExpression) { place(expression.statements); super.visitContainerExpression(expression) }

        /** `h.inner?.list!!.add(x)`: the box is an operand of the call itself. */
        override fun visitCall(expression: IrCall) {
            if (!Effects.isPtr(expression)) addressOperand(expression)?.let { r ->
                val box = boxRead(r) ?: (r as? IrCall)?.takeIf(::isNotNullCheck)?.arguments?.get(0)
                if (box != null && box.type.isMarkedNullable()) boxes(box, expression.arguments.drop(1).filterNotNull(), null)
            }
            super.visitCall(expression)
        }

        private val placed = HashSet<IrVariable>()

        override fun visitVariable(declaration: IrVariable) {
            if (declaration.symbol !in receivers || placed.add(declaration)) super.visitVariable(declaration)
        }

        private fun reads(s: IrStatement, v: IrVariable): Boolean {
            var found = false
            s.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) found = true }
            }, null)
            return found
        }

        private fun place(statements: MutableList<IrStatement>) {
            var i = 0
            while (i < statements.size) {
                val v = statements[i] as? IrVariable
                if (v != null && isResultTemporary(v) && v.symbol in receivers && v.type.isMarkedNullable() && isGoValue(v.type)) {
                    val rest = statements.subList(i + 1, statements.size)
                    for (s in rest) s.accept(this, null)
                    for (value in valuesOf(v)) boxes(value, rest, v)
                }
                val init = v?.initializer
                if (v == null || init == null || v.symbol !in receivers || !isTemporary(v) || !isGoValue(v.type)) { i++; continue }
                visitVariable(v) // what the initialiser reads is in place first
                val end = (i + 1 until statements.size).lastOrNull { reads(statements[it], v) } ?: i
                val rest = statements.subList(i + 1, end + 1)
                if (v.type.isMarkedNullable()) { boxes(init, rest, v); i++; continue }
                val before = ArrayList<IrStatement>()
                val place = take(asPlace(init), rest, v, before)
                if (place == null) { i++; continue }
                val reads = Reads(v, place)
                for (k in rest.indices) rest[k] = rest[k].transform(reads, null) as IrStatement
                statements.removeAt(i)
                statements.addAll(i, before)
                i += before.size
            }
        }

        /** [place] instead of the temporary [v]. The null test of a `?.` on it (`n?.put(x)` after `n != null`) goes with it: [v] is not nullable. */
        private inner class Reads(private val v: IrVariable, private val place: IrExpression) : IrElementTransformerVoid() {
            private fun isNullTest(e: IrExpression) = e is IrCall && e.symbol.owner.name.asString() == "EQEQ" && (e.arguments.getOrNull(0) as? IrGetValue)?.symbol == v.symbol && (e.arguments.getOrNull(1) as? IrConst)?.let { it.value == null } == true
            override fun visitGetValue(expression: IrGetValue): IrExpression = if (expression.symbol == v.symbol) place.deepCopyWithSymbols(parent) else expression
            override fun visitWhen(expression: IrWhen): IrExpression {
                val otherwise = expression.branches.getOrNull(1)?.takeIf { expression.branches.size == 2 && isNullTest(expression.branches[0].condition) && (it.condition as? IrConst)?.value == true }
                return otherwise?.result?.transform(this, null) ?: super.visitWhen(expression)
            }
        }

        /** The place of [e] as an expression that may be evaluated wherever [rest] reads [v]; [before] is what is evaluated first. Null when [e] is no place, or not the same one all the time. */
        private fun take(e: IrExpression, rest: List<IrStatement>, v: IrVariable?, before: MutableList<IrStatement>): IrExpression? {
            fun once(x: IrExpression): IrExpression = if (stable(x, rest, v)) x else kit.temp(parent, x).let { before += it; kit.read(it, x) }
            boxRead(e)?.let { box ->
                boxes(box, rest, v)
                (e as IrTypeOperatorCall).argument = once(box)
                return e
            }
            if (e is IrGetValue) return e.takeIf { !replacements.ofVariable(e.symbol.owner, rest, v) }?.also { it.symbol.owner.addressTaken = true }
            if (e is IrCall && isFieldPlace(e)) {
                if (replacements.ofProperty(e.symbol.owner.correspondingPropertySymbol!!.owner, rest, v)) return null
                e.arguments.firstOrNull()?.let { e.arguments[0] = once(it) }
                return e
            }
            return null
        }

        /** Evaluating [x] again anywhere in [rest] gives the same object, and does nothing. */
        private fun stable(x: IrExpression, rest: List<IrStatement>, v: IrVariable?): Boolean = when (x) {
            is IrGetValue -> !replacements.ofVariable(x.symbol.owner, rest, v)
            is IrGetObjectValue -> true
            is IrTypeOperatorCall -> x.operator == IrTypeOperator.IMPLICIT_CAST && x.type.classOrNull == x.argument.type.classOrNull && stable(x.argument, rest, v)
            is IrCall -> isStableField(x) || stableTopLevelVal(x, null) != null
            else -> false
        }

        /** The branches of the `T?` [box] that are a `T` read from a place: the box is the address of it, if that is the same place in all of [rest]. */
        private fun boxes(box: IrExpression, rest: List<IrStatement>, v: IrVariable?) {
            for (l in leaves(box)) {
                val d = (l as? IrGetValue)?.symbol?.owner
                if (d is IrVariable && l.type.isMarkedNullable() && (isTemporary(d) || isResultTemporary(d)) && open.add(d)) {
                    for (value in valuesOf(d)) boxes(value, rest, v)
                    open -= d
                }
                if (l.type.isMarkedNullable() || !isGoValue(l.type)) continue
                val same = when {
                    d != null -> !replacements.ofVariable(d, rest, v)
                    l is IrCall && isFieldPlace(l) -> !replacements.ofProperty(l.symbol.owner.correspondingPropertySymbol!!.owner, rest, v)
                    else -> false
                }
                l.boxedInPlace = same && l.boxedInPlace != false // of the block that made the box and of the one that uses it
                if (same) d?.addressTaken = true
            }
        }

        private val open = HashSet<IrVariable>()
    }
}

/** P-816: may a variable or property get another value while an inlined body runs? A pointer-receiver method changes the value in its place, only an assignment replaces it. */
internal class Replacements(private val module: IrModuleFragment) {
    /** The functions that assign a property, null for an initialiser outside of any. Lookups only. */
    private val assigners: Map<IrProperty, List<IrFunction?>> by lazy {
        val all = HashMap<IrProperty, MutableList<IrFunction?>>()
        for (file in module.files) file.acceptChildren(object : IrVisitorVoid() {
            private var fn: IrFunction? = null
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) { val saved = fn; fn = declaration; super.visitFunction(declaration); fn = saved }
            override fun visitSetField(expression: IrSetField) { assigned(expression)?.let { p -> if (fn !is IrConstructor && fn !== p.setter) all.getOrPut(p) { ArrayList() } += fn }; super.visitSetField(expression) }
            override fun visitCall(expression: IrCall) { assigned(expression)?.let { all.getOrPut(it) { ArrayList() } += fn }; super.visitCall(expression) }
        }, null)
        all
    }

    private fun assigned(e: IrElement): IrProperty? = when (e) {
        is IrSetField -> e.symbol.owner.correspondingPropertySymbol?.owner
        is IrCall -> e.symbol.owner.let { f -> f.correspondingPropertySymbol?.owner?.takeIf { it.setter === f }?.let(::declared) }
        else -> null
    }

    private fun declared(p: IrProperty): IrProperty = p.getter?.takeIf { it.isFakeOverride }?.resolveFakeOverride()?.correspondingPropertySymbol?.owner ?: p

    /** [rest], the statements that read the temporary [v], may assign the local [d]; a function value that reads [v] runs at any time. */
    fun ofVariable(d: IrValueDeclaration, rest: List<IrStatement>, v: IrVariable?): Boolean {
        if (d !is IrVariable || !d.isVar) return false
        if (d.assignedInObject == true) return true
        val anytime = v != null && readInside(rest, v)
        var found = false
        // the function that declares [d], and with it every lambda and local function that may assign it
        (d.parent as? IrElement ?: return true).accept(object : IrVisitorVoid() {
            private var depth = 0
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == d.symbol && (depth > 1 || anytime)) found = true; super.visitSetValue(expression) }
        }, null)
        if (!found) for (s in rest) s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == d.symbol) found = true; super.visitSetValue(expression) }
        }, null)
        return found
    }

    /** The same for the property [property], also through the functions that [rest] calls. */
    fun ofProperty(property: IrProperty, rest: List<IrStatement>, v: IrVariable?): Boolean {
        if (!property.isVar) return false
        val p = declared(property)
        val anywhere = assigners[p] ?: return false
        if (v != null && readInside(rest, v)) return true
        val seen = HashSet<IrFunction>()
        var found = false
        var unknown = false
        val here = rest.firstNotNullOfOrNull { (it as? IrVariable)?.parent as? IrFunction } ?: v?.parent as? IrFunction
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitSetField(expression: IrSetField) { if (assigned(expression) === p) found = true; super.visitSetField(expression) }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) { called(expression.symbol.owner); super.visitFunctionAccess(expression) }
            override fun visitCall(expression: IrCall) { if (assigned(expression) === p) found = true; visitFunctionAccess(expression) }
            private fun called(callee: IrFunction) {
                val f = if (callee is IrSimpleFunction && callee.isFakeOverride) callee.resolveFakeOverride() ?: callee else callee
                when {
                    f.name.asString() == "invoke" -> unknown = true
                    inLibraryPackage(f) || GoStub.ofFunction(f) != null || Builtins.intrinsic(f) != null || (f.parent as? IrClass)?.let { GoStub.isStubClass(it) } == true -> {}
                    f is IrSimpleFunction && f.parent is IrClass && f.modality != Modality.FINAL -> unknown = true
                    f.body == null -> unknown = true
                    seen.add(f) -> f.body!!.accept(this, null)
                }
            }
        }
        for (s in rest) s.accept(visitor, null)
        return found || unknown && anywhere.any { it !== here }
    }

    private fun readInside(rest: List<IrStatement>, v: IrVariable): Boolean {
        var found = false
        for (s in rest) s.accept(object : IrVisitorVoid() {
            private var depth = 0
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
            override fun visitGetValue(expression: IrGetValue) { if (depth > 0 && expression.symbol == v.symbol) found = true }
        }, null)
        return found
    }
}
