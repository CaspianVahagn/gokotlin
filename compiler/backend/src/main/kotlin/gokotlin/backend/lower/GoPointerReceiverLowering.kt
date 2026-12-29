package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSliceValues
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isString
import org.jetbrains.kotlin.ir.util.isOverridable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * Q163: a method of a named non-struct Go type that has a pointer receiver (`func (l *Level) UnmarshalText(...)` of `slog.Level`) needs an addressable receiver
 * in Go; `f().unmarshalText(b)` on a call result is a Go compile error. The receiver that is not a variable, a field or a box is moved into a temporary first,
 * `{ val _t1 = f(); _t1.unmarshalText(b) }`, which Go takes the address of (`_t1.UnmarshalText(b)`); the expression lowering flattens the block.
 *
 * P-816: the method changes the variable or field that the receiver was read from, also after a smart cast, `!!` and `?.` and inside `with`, `apply`, `run`, `let` ([GoValuePlaces]). Where only a copy can
 * change (a parameter, an element, a computed property, ...), the JVM would change the one object, so the call is reported: as a warning, because the Go method may be called for its result
 * (`f().unmarshalText(b)` checks the text) or the changed copy is used on (`val l = c.level; l.unmarshalText(b); c.level = l`, no warning then); the `add` of a defined slice type (P-799,
 * [GoSliceValues.isAdd], `b = append(b, x)`) has no other purpose than the change, there it is an error.
 */
class GoPointerReceiverLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val kit = IrKit(ctx)
        val replacements = Replacements(module)
        val answers = CalleeAnswers()
        for (file in module.files) {
            GoValuePlaces(kit, replacements).run(file, file)
            file.transformChildrenVoid(Rewriter(kit, ctx, file, answers))
        }
    }

    private class Rewriter(private val kit: IrKit, private val ctx: GoktContext, private val file: IrFile, private val answers: CalleeAnswers) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            val stub = GoStub.ofFunction(callee) ?: return expression
            val type = callee.parent as? IrClass ?: return expression
            if (stub.recv != "pointer" || !GoStub.isValue(type)) return expression
            val index = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val given = expression.arguments.getOrNull(index) ?: return expression
            // `h.names.also { it.add("a") }.add("b")`: what the inlined function did comes first, its value is the receiver
            val before = ArrayList<IrStatement>()
            var value: IrExpression = given
            while (value is IrContainerExpression && value !is IrReturnableBlock && value.statements.lastOrNull() is IrExpression) {
                before += value.statements.dropLast(1)
                value = value.statements.last() as IrExpression
            }
            expression.arguments[index] = value
            if (before.isNotEmpty()) return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, before + called(expression, stub, type, index))
            return called(expression, stub, type, index)
        }

        private fun called(expression: IrCall, stub: GoStub, type: IrClass, index: Int): IrExpression {
            val receiver = asPlace(expression.arguments[index]!!)
            expression.arguments[index] = receiver
            val inPlace = receiver is IrGetValue || isFieldPlace(receiver) || boxRead(receiver) != null
            val copied = copied(receiver)
            if (GoSliceValues.isAdd(stub)) {
                val lost = if (inPlace) copied?.takeIf { it != Copied.RESULT || !usedOn(receiver) } else copied ?: Copied.RESULT
                if (lost != null) report(expression, "unsupported: " + lostElement(lost, receiver, type.name.asString()), warning = false)
                GoSliceValues.markAdd(expression, inPlace = fn?.let { quiet(it, receiver, expression.arguments.getOrNull(index + 1)) } == true)
                return expression
            }
            if (copied != null && !usedOn(receiver)) report(expression, lostChange(copied, receiver, expression.symbol.owner.name.asString(), type.name.asString()), warning = true)
            if (inPlace) return expression
            val t = kit.temp(fn ?: file, receiver)
            expression.arguments[index] = kit.read(t, receiver)
            return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, GoktOrigins.INTRINSIC_ARGS, listOf(t, expression))
        }

        /** What a receiver is a copy of. */
        private enum class Copied { PARAMETER, RECEIVER, LOOP, VARIABLE, VALUE, RESULT }

        /** The variable that [receiver] reads, or whose box it reads; the temporary `_t = n` of `n?.add(x)` is the box of `n`. */
        private fun variable(receiver: IrExpression): IrValueDeclaration? {
            var v = (unchecked(boxRead(receiver) ?: receiver) as? IrGetValue)?.symbol?.owner ?: return null
            while (isTemporary(v) && v.type.isMarkedNullable()) {
                val from = (v as IrVariable).initializer?.let(::unchecked) as? IrGetValue ?: break
                if (!from.type.isMarkedNullable()) break
                v = from.symbol.owner
            }
            return v
        }

        /** What the value or box that the method changes is a copy of; null when it is the variable or field itself, or a value that nobody else has. */
        private fun copied(receiver: IrExpression): Copied? {
            val v = variable(receiver) ?: return (boxRead(receiver) ?: receiver).let { if (isFieldPlace(unchecked(it))) null else copiedValue(it) }
            return when {
                v is IrValueParameter -> if ((v.parent as? IrSimpleFunction)?.isInline == true) null else if (v.kind == IrParameterKind.Regular && !v.name.isSpecial) Copied.PARAMETER else Copied.RECEIVER // an inline function is judged where it is called
                v !is IrVariable -> null
                v.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE -> Copied.LOOP.takeIf { !v.type.isMarkedNullable() } // the collection holds the boxes of a `T?`
                isTemporary(v) || isResultTemporary(v) -> copiedTemporary(v)
                else -> Copied.VARIABLE.takeIf { copiedValue(v.initializer).let { it != null && it != Copied.RESULT } }
            }
        }

        /** `n` of the box `n!!`. */
        private fun unchecked(box: IrExpression): IrExpression = if (isNotNullCheck(box)) unchecked((box as IrCall).arguments[0]!!) else box

        /**
         * The same for the value [e] of a variable or an operand. A `T?` that is read from a variable or a property is its box, which they share. [leaving]: a function returns the value, after which its
         * variable is gone.
         */
        private fun copiedValue(e: IrExpression?, leaving: Boolean = false): Copied? = leaves(e).firstNotNullOfOrNull { x ->
            val v = (x as? IrGetValue)?.symbol?.owner
            when {
                x.boxedInPlace == true || x is IrConst -> null
                boxRead(x) != null -> Copied.VALUE
                isNotNullCheck(x) -> (x as IrCall).arguments[0].let { if (it?.type?.isMarkedNullable() == true && !x.type.isMarkedNullable()) Copied.VALUE else copiedValue(it, leaving) }
                v != null && (isTemporary(v) || isResultTemporary(v)) -> copiedTemporary(v as IrVariable, leaving)
                x.type.isMarkedNullable() && (v != null || isFieldPlace(x)) -> null
                v != null -> if (leaving && v is IrVariable) copiedValue(v.initializer, leaving) else Copied.VALUE
                isFieldPlace(x) -> Copied.VALUE
                x is IrTypeOperatorCall && x.argument.let { it is IrConst && it.value == null } -> null
                x is IrTypeOperatorCall -> Copied.VALUE // out of an `Any` or an interface
                x is IrCall -> when {
                    GoStub.ofFunction(x.symbol.owner) != null -> null // what Go returned, or a constant
                    x.type.isMarkedNullable() && holdsBoxes(x.arguments.firstOrNull()?.type) && (Builtins.isElementRead(x) || x.symbol.owner.name.asString() == "get") -> null
                    TypeMapper.isOpt(x.symbol.owner.returnType) -> Copied.VALUE // `rt.Opt[T]` gives a new box
                    Builtins.isElementRead(x) || inLibraryPackage(x.symbol.owner) -> Copied.VALUE
                    returnsCopy(x.symbol.owner) -> if (x.symbol.owner.correspondingPropertySymbol != null) Copied.VALUE else Copied.RESULT
                    else -> null
                }
                else -> null
            }
        }

        /** The elements of the collection [t], or the values of the map, are nullable: it holds the boxes, not the values. */
        private fun holdsBoxes(t: IrType?): Boolean = ((t as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type?.isMarkedNullable() == true

        private val open = HashSet<IrVariable>() // lookups only

        private fun copiedTemporary(v: IrVariable, leaving: Boolean = false): Copied? {
            if (!open.add(v)) return null
            return valuesOf(v).firstNotNullOfOrNull { copiedValue(it, leaving) }.also { open -= v }
        }

        private val returning = HashMap<IrFunction, Boolean>() // lookups only

        /** The function [f] returns a copy of a value that something else holds, or may do so: not one that it has just made. */
        private fun returnsCopy(f: IrSimpleFunction): Boolean {
            returning[f]?.let { return it }
            returning[f] = false // a recursion adds nothing
            val body = f.body
            var copy = body == null || f.isOverridable
            if (!copy) body!!.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!copy) element.acceptChildren(this, null) }
                override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == f.symbol && copiedValue(expression.value, leaving = true) != null) copy = true; super.visitReturn(expression) }
            }, null)
            returning[f] = copy
            return copy
        }

        private val values = HashSet<IrValueSymbol>() // lookups only
        private val scanned = HashSet<IrElement>()

        /**
         * The program goes on with the value of the variable that [receiver] reads: it returns or stores it, or gives it to a function. Then the variable is one of its own that is meant to change. Reading
         * its members (`l.size`) or its text says nothing of that kind.
         */
        private fun usedOn(receiver: IrExpression): Boolean {
            val v = variable(receiver) ?: return false
            val owner = v.parent as? IrElement ?: return false
            if (scanned.add(owner)) object : IrVisitorVoid() {
                private var member: IrExpression? = null
                private val temporaries = ArrayList<IrVariable>()
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitCall(expression: IrCall) {
                    val f = expression.symbol.owner
                    val reads = f.dispatchReceiverParameter != null && (f.parent as? IrClass)?.let { GoStub.isStubClass(it) } == true || f.kotlinFqName.asString().let { it in TEXT || it.endsWith(".EQEQ") || it.endsWith(".CHECK_NOT_NULL") }
                    expression.arguments.forEachIndexed { i, a -> if (a != null) { if (i == 0 && reads) member = core(a); a.accept(this, null) } }
                }
                override fun visitStringConcatenation(expression: IrStringConcatenation) { for (a in expression.arguments) { member = core(a); a.accept(this, null) } }
                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) member = core(expression.argument)
                    super.visitTypeOperator(expression)
                }
                override fun visitVariable(declaration: IrVariable) {
                    if (isTemporary(declaration)) declaration.initializer?.let { member = core(it); temporaries += declaration }
                    super.visitVariable(declaration)
                }
                override fun visitGetValue(expression: IrGetValue) { if (expression !== member) values += expression.symbol }
                /** What the program does with a temporary, it does with the variable that the temporary was read from. */
                fun close() { for (t in temporaries.asReversed()) if (t.symbol in values) (core(t.initializer!!) as? IrGetValue)?.let { values += it.symbol } }
            }.let { owner.accept(it, null); it.close() }
            return v.symbol in values
        }

        private fun core(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall) core(e.argument) else if (isNotNullCheck(e)) core((e as IrCall).arguments[0]!!) else e

        private fun a(type: String) = (if (type.first() in "AEIOU") "an " else "a ") + type

        /** Why the element of an `add` to the copy [receiver] of a [type] would be lost, with a way out. */
        private fun lostElement(copied: Copied, receiver: IrExpression, type: String): String {
            val v = variable(receiver)
            val lost = "${a(type)} is a Go slice, so the element would be lost"
            fun own(of: String) = "make ${a(type)} of its own: val x = $type(${of}toList()); x.add(...)"
            return when (copied) {
                Copied.PARAMETER -> "`add` on the parameter `${v!!.name}`: $lost for the caller; ${own("${v.name}.")}"
                Copied.RECEIVER -> "`add` on the receiver of the function: $lost for the caller; ${own("")}"
                Copied.LOOP -> "`add` on the loop variable `${v!!.name}`: $lost for the collection; ${own("${v.name}.")}"
                Copied.VARIABLE -> "`add` on `${v!!.name}`, a copy of another $type: $lost there; call add on that one, or ${own("${v.name}.")}"
                Copied.VALUE -> "`add` on a copy of ${a(type)} ($COPIES): $lost; call add on the variable or final property that holds it, or ${own("...")}, and store x back"
                Copied.RESULT -> "`add` on the result of a call: $lost; store the $type first: val x = ...; x.add(...)"
            }
        }

        /** Why nobody sees what the method [name] changes in the copy [receiver] of a [type], with a way out. */
        private fun lostChange(copied: Copied, receiver: IrExpression, name: String, type: String): String {
            val v = variable(receiver)
            val back = "val x = ...; x.$name(...), then store x back"
            // the box of a nullable variable is shared, one that the call makes of a value is not
            val caller = if (v?.type?.isMarkedNullable() == true) "a caller that gives ${a(type)} that is not nullable" else "the caller of the function"
            return "`$name` changes a copy: Go holds ${a(type)} by value, " + when (copied) {
                Copied.PARAMETER -> "so $caller does not see the change; return `${v!!.name}` and store the result, or give the function the object that holds it"
                Copied.RECEIVER -> "so $caller does not see the change; return `this` and store the result, or make the function inline"
                Copied.LOOP -> "so the collection keeps the old value; put the changed `${v!!.name}` back, `items[i] = ${v.name}`"
                Copied.VARIABLE -> "and `${v!!.name}` is a copy of another one, which does not change; call $name on that one, or store `${v.name}` back"
                Copied.VALUE -> "and this is a copy ($COPIES), so the one it was read from does not change; call $name on the variable or final property that holds it, or change a copy: $back"
                Copied.RESULT -> "and the function returned a copy, so the one it was read from does not change; change it there, or: $back"
            }
        }

        /** True when evaluating [element] cannot change the slice that [receiver] reads, so that Go may read it before or after (`b = append(b, x)`). */
        private fun quiet(owner: IrFunction, receiver: IrExpression, element: IrExpression?): Boolean {
            val effects = Effects(owner, answers)
            // a stdlib function of strings and numbers that is Go or rt (`"x".encodeToByteArray()`) runs no code of the program
            fun quiet(e: IrExpression?): Boolean = e == null || (!effects.runsCode(e) && effects.of(e) and Effects.WRITES == 0) ||
                (e is IrCall && Builtins.intrinsic(e.symbol.owner)?.isStatement == false && e.arguments.all { it == null || (it.type.isString() || TypeMapper.isPrimitive(it.type)) && quiet(it) })
            if (quiet(element)) return true
            return receiver is IrGetValue && !changedElsewhere(owner, element!!, receiver.symbol.owner)
        }

        /** Evaluating [element] may change the variable [v] of [owner]: it calls a Go method that does (`b.add(b.pop())`), a lambda or an object captured [v], or a pointer to it exists. */
        private fun changedElsewhere(owner: IrFunction, element: IrExpression, v: IrValueDeclaration): Boolean {
            if (v.capturedByObject == true) return true
            var declared = false
            var elsewhere = false
            element.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitCall(expression: IrCall) {
                    if ((addressOperand(expression) as? IrGetValue)?.symbol == v.symbol) elsewhere = true
                    super.visitCall(expression)
                }
            }, null)
            owner.body?.accept(object : IrVisitorVoid() {
                private var depth = 0
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
                override fun visitVariable(declaration: IrVariable) { if (declaration === v && depth == 0) declared = true; super.visitVariable(declaration) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol && depth > 0) elsewhere = true }
                override fun visitCall(expression: IrCall) {
                    if (Effects.isPtr(expression) && (expression.arguments.firstOrNull() as? IrGetValue)?.symbol == v.symbol) elsewhere = true
                    super.visitCall(expression)
                }
            }, null)
            return !declared || elsewhere
        }

        private val reported = HashSet<Pair<Int, String>>() // a call in an inline function is there once per use

        private fun report(at: IrElement, message: String, warning: Boolean) {
            if (!reported.add(at.startOffset to message)) return
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, message, warning = warning))
        }
    }

    private companion object {
        const val COPIES = "a list element, a computed property or one of an open class or interface, a variable or property that is assigned meanwhile"

        /** What only reads the value of a variable. */
        val TEXT = setOf("kotlin.io.println", "kotlin.io.print", "kotlin.toString")
    }
}
