package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.name
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-443 (MQ-016, MQ-017): a Go slice field or variable whose elements Go holds in another form than Kotlin does: structs by value (`[]SubscribeOptions`, Kotlin has pointers), functions
 * with other parameters or results (`[]func(PublishReceived) (bool, error)`), `[][]byte`, `[]uint32`, `[]error`. Its Kotlin type is `MutableList<E>`, and its value the address of the Go
 * slice itself (`&s.Subscriptions`), so that an `add` is Go's; but it is no `*[]E` in Go, so each use converts what it moves. This pass writes those conversions into the IR as calls
 * of the marker functions of [GoSlices], which `GoCalls` emits with the converters of parameters and results:
 *
 * - `xs.add(e)`, `add(i, e)`, `xs[i] = e`: the element as Go takes it (`append(s.Subscriptions, *o)`); `addAll(es)`: the list (`rt.DerefAll(es)...`);
 * - `xs[i]`: the element as Kotlin holds it. A struct is a copy, `rt.Ptr(xs[i])`, as every struct that Go hands over by value; where a member of it is read, written or called at the
 *   place (`xs[i].qoS = 1`), or in the body of `apply` / `with`, it is the element itself;
 * - the size, `clear`, `removeAt` and the like do not look at the elements and stay as they are;
 * - any other use as a read-only list or a value (a `for`, `map { }`, a `List` parameter, a template) is a converted list, a snapshot. A `for` over it converts one element per turn;
 * - a local `val` (also one that the inliner makes) is the same place under another name. Any other place of the type `MutableList<E>` (a `var`, a parameter, a property, a result)
 *   would need a `*[]E` that shares the Go slice, which does not exist: reported.
 *
 * Runs on inlined bodies ([ReturnableBlocks] is done) and before [IntrinsicLowering], which orders the arguments, conversions included. Slices whose elements are the same Go type on
 * both sides (`[]string`, `[]*T`) are not touched.
 */
class GoSliceFieldLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            val rewriter = Rewriter(file, ctx)
            file.transformChildrenVoid(rewriter)
            if (rewriter.found) {
                file.acceptChildrenVoid(rewriter.Rest())
                CopyWrites(file, ctx).run()
            }
        }
    }

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext) : IrElementTransformerVoid() {
        /** The local `val`s that hold the address of a Go slice, with its token. */
        private val places = HashMap<IrValueSymbol, String>()
        /** The reads of a slice that stay the address of the place (identity: IR nodes have no equals). */
        private val kept: MutableSet<IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        var found = false
            private set

        private fun tokenOf(e: IrExpression?): String? = when (e) {
            is IrGetValue -> places[e.symbol]
            is IrCall -> GoSlices.fieldToken(e)
            is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isMutableList(e.typeOperand)) tokenOf(e.argument) else null
            else -> null
        }

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1, "unsupported: $message"))
        }

        private fun keep(e: IrExpression) {
            kept += e
            if (e is IrTypeOperatorCall) keep(e.argument)
        }

        /** [e] where a value of the type [expected] is wanted: a converted list for a slice of converted elements, [e] itself for anything else. */
        private fun value(e: IrExpression, expected: IrType): IrExpression {
            val token = tokenOf(e) ?: return e
            found = true
            keep(e)
            if (expected.isUnit()) return e
            if (token.startsWith("!")) { report(e, "the elements of this Go slice have no conversion to Kotlin yet: only its size can be read"); return e }
            if (TypeMapper.isMutableListOrNullable(expected) || expected.classifierOrNull is IrTypeParameterSymbol) {
                report(e, "a Go slice of ${GoSlices.describe(token)} used as a `MutableList` value: Kotlin's list has other elements, so the two cannot share it. Change the Go slice where it is (`x.items.add(v)`, `x.items[i] = v`), " +
                    "copy it with toMutableList() and assign the copy when it is finished, or give the place a read-only `List` type")
                return e
            }
            return GoSlices.call(ctx, GoSlices.LIST, token, GoSlices.readOnly(e.type), e)
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            val init = declaration.initializer ?: return declaration
            val token = tokenOf(init) ?: return declaration
            // the receiver of an inlined `map { }` or `last()` is the Go slice itself (`xs := s.Items`), so its loop converts one element per turn
            if (!declaration.isVar && (TypeMapper.isMutableList(declaration.type) || (temporary(declaration) && TypeMapper.isSliceView(declaration.type)))) {
                found = true
                keep(init)
                places[declaration.symbol] = token
            } else declaration.initializer = value(init, declaration.type)
            return declaration
        }

        override fun visitSetValue(expression: IrSetValue): IrExpression {
            expression.transformChildrenVoid(this)
            expression.value = value(expression.value, expression.symbol.owner.type)
            return expression
        }

        override fun visitSetField(expression: IrSetField): IrExpression {
            expression.transformChildrenVoid(this)
            expression.value = value(expression.value, expression.symbol.owner.type)
            return expression
        }

        override fun visitReturn(expression: IrReturn): IrExpression {
            expression.transformChildrenVoid(this)
            val target = expression.returnTargetSymbol.owner as? org.jetbrains.kotlin.ir.declarations.IrFunction ?: return expression
            expression.value = value(expression.value, target.returnType)
            return expression
        }

        override fun visitWhen(expression: IrWhen): IrExpression {
            expression.transformChildrenVoid(this)
            for (b: IrBranch in expression.branches) b.result = value(b.result, expression.type)
            return expression
        }

        override fun visitTry(aTry: IrTry): IrExpression {
            aTry.transformChildrenVoid(this)
            aTry.tryResult = value(aTry.tryResult, aTry.type)
            for (c in aTry.catches) c.result = value(c.result, aTry.type)
            return aTry
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            joinSafeCalls(expression)
            expression.transformChildrenVoid(this)
            for ((i, s) in expression.statements.withIndex()) {
                if (s !is IrExpression || tokenOf(s) == null) continue
                if (i == expression.statements.lastIndex) expression.statements[i] = value(s, expression.type) else keep(s)
            }
            return expression
        }

        /**
         * `x?.items?.add(v)`: `{ val t = { val r = x; if (r == null) null else r.items }; if (t == null) null else t.add(v) }`. The slice `r.items` is never null, so `t` is null exactly
         * where `r` is, and the second call moves to the first test: `{ val r = x; if (r == null) null else { val t = r.items; t.add(v) } }`. `t` is a local `val` of the place then.
         */
        private fun joinSafeCalls(outer: IrContainerExpression) {
            if (outer.statements.size != 2) return
            val t = outer.statements[0] as? IrVariable ?: return
            val use = outer.statements[1] as? IrWhen ?: return
            val inner = t.initializer as? IrContainerExpression ?: return
            val test = inner.statements.lastOrNull() as? IrWhen ?: return
            if (t.isVar || !safeCall(use, t.symbol) || !safeCall(test, null)) return
            val items = test.branches[1].result
            if (tokenOf(items) == null) return
            t.initializer = items
            t.type = items.type
            // the reads of `t` are no longer nullable; the only one is the slice itself, `r.Items = append(r.Items, v)`
            val reads = ArrayList<IrGetValue>()
            val value = use.branches[1].result.transform(object : IrElementTransformerVoid() {
                private fun isRead(e: IrExpression): Boolean = (e as? IrGetValue)?.symbol == t.symbol || (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isRead(e.argument))
                override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression =
                    if (isRead(expression) && TypeMapper.isMutableList(expression.typeOperand)) expression.argument.transform(this, null) else super.visitTypeOperator(expression)
                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    if (expression.symbol != t.symbol) return expression
                    return IrGetValueImpl(expression.startOffset, expression.endOffset, items.type, t.symbol, expression.origin).also { reads += it }
                }
            }, null)
            val only = reads.singleOrNull()
            // a call or a lambda in front of or around the one read could still see another `r.items`: only the receiver of the call itself takes its place
            if (only != null && (value as? IrCall)?.arguments?.firstOrNull() === only) { value.arguments[0] = items; test.branches[1].result = value }
            else test.branches[1].result = IrBlockImpl(use.startOffset, use.endOffset, use.type, null, listOf(t, value))
            test.type = use.type
            outer.statements.clear()
            outer.statements += inner.statements
        }

        /** `if (v == null) null else ...` of the variable [v], of any variable for null. */
        private fun safeCall(w: IrWhen, v: IrValueSymbol?): Boolean {
            if (w.branches.size != 2 || (w.branches[0].result as? IrConst)?.let { it.value == null } != true || (w.branches[1].condition as? IrConst)?.value != true) return false
            val c = w.branches[0].condition as? IrCall ?: return false
            return c.symbol.owner.name.asString() == "EQEQ" && c.arguments.size == 2 && (c.arguments[0] as? IrGetValue)?.let { v == null || it.symbol == v } == true && (c.arguments[1] as? IrConst)?.let { it.value == null } == true
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            // the cast of the inliner from the list to itself is looked through ([tokenOf])
            if (expression.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isMutableList(expression.typeOperand)) return expression
            expression.argument = value(expression.argument, if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) expression.type else expression.typeOperand)
            return expression
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            expression.transformChildrenVoid(this)
            for (i in expression.arguments.indices) expression.arguments[i] = value(expression.arguments[i], ctx.irBuiltIns.anyType)
            return expression
        }

        override fun visitVararg(expression: IrVararg): IrExpression {
            expression.transformChildrenVoid(this)
            for ((i, x) in expression.elements.withIndex()) if (x is IrExpression) expression.elements[i] = value(x, expression.varargElementType)
            return expression
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression): IrExpression {
            expression.transformChildrenVoid(this)
            val callee = expression.symbol.owner
            if (expression is IrCall) {
                elementPlace(expression)
                val receiver = expression.arguments.firstOrNull()
                val token = tokenOf(receiver)
                if (receiver != null && token != null) listOperation(expression, callee as IrSimpleFunction, receiver, token)?.let { return it }
            }
            for (i in expression.arguments.indices) {
                val a = expression.arguments[i] ?: continue
                if (a in kept || tokenOf(a) == null) continue
                // `s.items == null`: the place is never null, a list made of a nil slice would be
                if (expression.arguments.any { it is IrConst && it.value == null } && callee.name.asString() == "EQEQ") { keep(a); found = true; continue }
                // `t.items = s.items`: Go's own slice, as for elements without a conversion
                if (callee is IrSimpleFunction && callee.correspondingPropertySymbol?.owner?.setter === callee && !tokenOf(a)!!.startsWith("!") && GoStub.ofFunction(callee)?.returns?.firstOrNull() == tokenOf(a)) {
                    found = true
                    keep(a)
                    expression.arguments[i] = GoSlices.call(ctx, GoSlices.SLICE, tokenOf(a)!!, a.type, a)
                    continue
                }
                // an intrinsic that changes the list (`sortBy`, `sortWith`) would change the snapshot
                val spec = Builtins.intrinsic(callee)
                if (i == 0 && spec != null && (spec.statement || spec.into != null)) {
                    keep(a)
                    report(a, "sorting a Go slice of ${GoSlices.describe(tokenOf(a)!!)} in place: assign a sorted copy, `x.items = x.items.sortedBy { ... }.toMutableList()`")
                    continue
                }
                expression.arguments[i] = value(a, callee.parameters.getOrNull(i)?.type ?: continue)
            }
            return expression
        }

        /** The operation [name] of `MutableList` on the slice [list] itself; null when [c] is another call, which takes a converted list. */
        private fun listOperation(c: IrCall, callee: IrSimpleFunction, list: IrExpression, token: String): IrExpression? {
            val owner = callee.parent
            val collections = when (owner) {
                is IrClass -> (owner.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.collections"
                is IrPackageFragment -> owner.packageFqName.asString() == "kotlin.collections"
                else -> false
            }
            if (!collections) return null
            val property = callee.correspondingPropertySymbol?.owner?.takeIf { it.getter === callee }
            val name = property?.name?.asString() ?: callee.name.asString()
            if (name in ELEMENT_FREE || (name == "sort" && token.startsWith("nums:"))) { found = true; keep(list); return c } // the order of `uint32` is the order of `uint`
            if (token.startsWith("!")) return null
            fun convert(i: Int) { c.arguments[i] = c.arguments[i]?.let { GoSlices.call(ctx, GoSlices.ELEMENT, token, GoSlices.elementOf(list.type) ?: it.type, it) } }
            val member = owner is IrClass
            when {
                member && name == "add" -> convert(c.arguments.size - 1)
                member && name == "set" -> convert(2)
                name == "addAll" || name == "appendArray" -> items(c, token)
                member && name == "get" -> { found = true; keep(list); return GoSlices.call(ctx, GoSlices.GET, token, c.type, c) }
                else -> return null
            }
            found = true
            keep(list)
            return c
        }

        /** `addAll(es)`: [es] may be a converted slice itself (`a.items.addAll(b.items)`), a list then ([value]). */
        private fun items(c: IrCall, token: String) {
            val given = c.arguments[1] ?: return
            if (tokenOf(given) == token) { keep(given); return } // `a.items.addAll(b.items)`: Go's own elements
            val es = value(given, c.symbol.owner.parameters[1].type)
            c.arguments[1] = GoSlices.call(ctx, GoSlices.ITEMS, token, GoSlices.readOnly(c.arguments[0]!!.type), es)
        }

        /** `s.items[i].name`, `s.items[i].inc()`: the receiver of a member of a Go struct is the element itself, not a copy. */
        private fun elementPlace(c: IrCall) {
            val callee = c.symbol.owner
            if (GoStub.ofFunction(callee)?.takeIf { it.recv != "copy" } == null || callee.parameters.firstOrNull()?.kind != IrParameterKind.DispatchReceiver) return
            placeOf(ctx, c.arguments[0] ?: return)?.let { c.arguments[0] = it }
        }

        /** What no rule above took: a slice in a place that this pass does not know (a default value, a delegate). */
        inner class Rest : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitExpression(expression: IrExpression) {
                if (expression !in kept && tokenOf(expression) != null && (expression is IrCall || expression is IrGetValue)) report(expression, "a Go slice of ${GoSlices.describe(tokenOf(expression)!!)} used here: copy it with toList() into a `val` first")
                super.visitExpression(expression)
            }
        }
    }

    /**
     * The `val`s that hold an element of a slice of Go structs: a copy. One that the compiler made (the receiver of `apply` / `with` / `run` or of `x.n++`, a parameter of an inlined
     * lambda) and that is only used through its members is the element itself instead. A write to a member of any other copy that is used through its members alone
     * (`for (o in s.items) o.qoS = 1`), so is neither put back nor passed on, does not reach Go: a warning says how to write it back.
     */
    private class CopyWrites(private val file: IrFile, private val ctx: GoktContext) {
        private class Copy(val variable: IrVariable, val from: IrValueSymbol?) {
            val writes = ArrayList<IrCall>()
            val copies = ArrayList<IrValueSymbol>()
            var escapes = false
        }

        private val copies = LinkedHashMap<IrValueSymbol, Copy>()
        /** The temporaries that also hold something else. */
        private val others = HashSet<IrValueSymbol>()

        /** What [e] evaluates to: the last statement of a block, the operand of a smart cast. */
        private fun valueOf(e: IrExpression): IrExpression = when {
            e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST -> valueOf(e.argument)
            e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::valueOf) ?: e
            else -> e
        }

        fun run() {
            // the reads that use the element through its members or as another name, the other reads let it escape; a block's value is read after its statements, so both are judged at the end
            val receivers: MutableSet<IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
            val reads = ArrayList<IrGetValue>()
            val writes = ArrayList<Pair<IrValueSymbol, IrCall>>()
            file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

                override fun visitVariable(declaration: IrVariable) {
                    super.visitVariable(declaration)
                    val init = declaration.initializer
                    if (!declaration.isLateinit) {
                        val read = init?.let(::valueOf) as? IrGetValue
                        val source = read?.symbol?.takeIf { it in copies }
                        if (source != null) {
                            copies[declaration.symbol] = Copy(declaration, source)
                            copies.getValue(source).copies += declaration.symbol
                            receivers += read
                        } else if ((init?.let(::valueOf) as? IrCall)?.let(::isElement) == true) copies[declaration.symbol] = Copy(declaration, null)
                    }
                }

                /** A `var`, also the result of an inlined `first { }` / `find { }`: another name of the elements that are stored in it. */
                override fun visitSetValue(expression: IrSetValue) {
                    super.visitSetValue(expression)
                    val target = expression.symbol.owner as? IrVariable
                    if (target != null) {
                        val value = valueOf(expression.value)
                        val source = (value as? IrGetValue)?.takeIf { it.symbol in copies && it.symbol != target.symbol }
                        if (source != null) {
                            copies.getOrPut(target.symbol) { Copy(target, source.symbol) }
                            copies.getValue(source.symbol).copies += target.symbol
                            receivers += source
                        } else if (value is IrCall && isElement(value)) copies.getOrPut(target.symbol) { Copy(target, null) }
                        else if (value !is IrConst) others += target.symbol
                    }
                }

                override fun visitCall(expression: IrCall) {
                    val callee = expression.symbol.owner
                    // `x == null`, the test of `x?.n = 1`
                    if (callee.name.asString() == "EQEQ" && expression.arguments.any { it is IrConst && it.value == null }) for (a in expression.arguments) if (a is IrGetValue) receivers += a
                    val receiver = expression.arguments.firstOrNull()?.let(::valueOf)
                    if (receiver is IrGetValue && callee.parameters.firstOrNull()?.kind == IrParameterKind.DispatchReceiver && GoStub.ofFunction(callee) != null) {
                        receivers += receiver
                        if (callee.correspondingPropertySymbol?.owner?.setter === callee) writes += receiver.symbol to expression
                    }
                    super.visitCall(expression)
                }

                override fun visitContainerExpression(expression: IrContainerExpression) {
                    for ((i, s) in expression.statements.withIndex()) if (s is IrGetValue && (i < expression.statements.lastIndex || expression.type.isUnit())) receivers += s
                    super.visitContainerExpression(expression)
                }

                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) (expression.argument as? IrGetValue)?.let { receivers += it }
                    super.visitTypeOperator(expression)
                }

                override fun visitGetValue(expression: IrGetValue) { reads += expression }
            })
            for (x in reads) if (x !in receivers) copies[x.symbol]?.escapes = true
            for ((v, w) in writes) copies[v]?.writes?.add(w)
            for (c in copies.values) {
                if (escapes(c)) continue
                val init = c.variable.initializer
                if (c.from == null && !c.variable.isVar && temporary(c.variable) && init != null) placeOf(ctx, init)?.let { c.variable.initializer = it; continue }
                if (isPlace(c)) continue
                for (w in c.writes) warn(w)
            }
        }

        private fun escapes(c: Copy, seen: MutableSet<IrValueSymbol> = HashSet()): Boolean =
            seen.add(c.variable.symbol) && (c.escapes || c.variable.symbol in others || c.copies.any { escapes(copies.getValue(it), seen) })

        /** [c] is another name of a variable that became the element itself. */
        private fun isPlace(c: Copy): Boolean {
            var x = c
            repeat(copies.size) { x = copies[x.from ?: return@repeat] ?: return@repeat }
            val init = x.variable.initializer?.let(::valueOf) as? IrCall ?: return false
            return GoSlices.marker(init.symbol.owner)?.recv == GoSlices.PLACE
        }

        /** An element of a slice of structs: `s.items[i]`, or what the iterator of a `for` over the slice hands out. */
        private fun isElement(c: IrCall): Boolean {
            GoSlices.marker(c.symbol.owner)?.let { return it.recv == GoSlices.GET && it.returns.firstOrNull() == "vals" }
            if (c.symbol.owner.name.asString() != "next") return false
            val iterator = (c.arguments.firstOrNull() as? IrGetValue)?.symbol?.owner as? IrVariable ?: return false
            val list = (iterator.initializer as? IrCall)?.takeIf { it.symbol.owner.name.asString() == "iterator" }?.arguments?.firstOrNull()
            return (list as? IrCall)?.let { GoSlices.marker(it.symbol.owner) }?.let { it.recv == GoSlices.LIST && it.returns.firstOrNull() == "vals" } == true
        }

        private fun warn(w: IrCall) {
            val fe = file.fileEntry
            val name = w.symbol.owner.correspondingPropertySymbol?.owner?.name?.asString()
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(w.startOffset) + 1, fe.getColumnNumber(w.startOffset) + 1,
                "this sets `$name` of a copy: Go holds the structs of this slice by value, and an element read into a variable is a copy (write it at the element, `items[i].$name = ...`, or put the copy back, `items[i] = x`)", warning = true))
        }
    }

    private companion object {
        /** [e], the read of an element of a slice of structs, as the element itself; null for anything else. The value of an inlined `s.items.last()` is the last statement of its block. */
        fun placeOf(ctx: GoktContext, e: IrExpression): IrExpression? {
            if (e is IrCall) return GoSlices.toPlace(ctx, e)
            val last = (e as? IrContainerExpression)?.statements?.lastOrNull() as? IrExpression ?: return null
            e.statements[e.statements.lastIndex] = placeOf(ctx, last) ?: return null
            return e
        }

        /** A variable that the compiler made: a receiver that is evaluated once, the receiver or a parameter of an inlined function or lambda. */
        fun temporary(v: IrVariable): Boolean =
            v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER

        /** The operations that do not look at an element (and the ones whose element nobody can use: `removeAt` is a statement, Q63). */
        val ELEMENT_FREE = setOf("size", "isEmpty", "isNotEmpty", "indices", "lastIndex", "clear", "removeAt", "ensureCapacity")
    }
}
