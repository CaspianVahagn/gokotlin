package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.name
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.getPackageFragment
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
 * P-452: a Go field or variable of the type `map[K]Struct` is the same: a `MutableMap<K, V>` whose values are pointers in Kotlin. `s.m[k] = v` is `s.M[k] = *v`, `s.m[k]` a pointer to a copy or
 * null (`rt.Lookup(s.M, k)`), `remove`, `clear`, `size`, `k in s.m`, `keys` work on the Go map, any other read-only use is a converted map. The value of a Go map has no address, so an element of
 * it is never the place. A write to a nil map panics, as for every Go map.
 *
 * Runs on inlined bodies ([ReturnableBlocks] is done) and before [IntrinsicLowering], which orders the arguments, conversions included. Slices whose elements are the same Go type on
 * both sides (`[]string`, `[]*T`) are not touched.
 */
class GoSliceFieldLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        var found = false
        for (file in module.files) {
            val rewriter = Rewriter(file, ctx)
            file.transformChildrenVoid(rewriter)
            if (rewriter.found) { file.acceptChildrenVoid(rewriter.Rest()); found = true }
        }
        if (found) CopyWrites(module.files, ctx).run()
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
            is IrTypeOperatorCall -> if (isListCast(e)) tokenOf(e.argument) else null
            else -> null
        }

        /** The smart cast or the cast of the inliner from the list or map to itself. */
        private fun isListCast(e: IrTypeOperatorCall): Boolean =
            e.operator == IrTypeOperator.IMPLICIT_CAST && (TypeMapper.isMutableList(e.typeOperand) || TypeMapper.isSliceView(e.typeOperand) || TypeMapper.isMap(e.typeOperand))

        private fun isMutableMap(t: IrType): Boolean = t.classFqName?.asString() == "kotlin.collections.MutableMap"

        private fun uncast(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall && isListCast(e)) uncast(e.argument) else e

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
            if (token == GoSlices.MAP && (isMutableMap(expected) || expected.classifierOrNull is IrTypeParameterSymbol)) {
                report(e, "a Go map of ${GoSlices.describe(token)} used as a `MutableMap` value: Kotlin's map has other values, so the two cannot share it. Change the Go map where it is (`x.items[k] = v`, `x.items.remove(k)`), " +
                    "copy it with toMutableMap() and assign the copy when it is finished, or give the place a read-only `Map` type")
                return e
            }
            if (TypeMapper.isMutableListOrNullable(expected) || expected.classifierOrNull is IrTypeParameterSymbol) {
                report(e, "a Go slice of ${GoSlices.describe(token)} used as a `MutableList` value: Kotlin's list has other elements, so the two cannot share it. Change the Go slice where it is (`x.items.add(v)`, `x.items[i] = v`), " +
                    "copy it with toMutableList() and assign the copy when it is finished, or give the place a read-only `List` type")
                return e
            }
            return uncast(e).let { GoSlices.call(ctx, GoSlices.LIST, token, GoSlices.readOnly(it.type), it) }
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            val init = declaration.initializer ?: return declaration
            val token = tokenOf(init) ?: return declaration
            // the receiver of an inlined `map { }` or `last()` is the Go slice itself (`xs := s.Items`), so its loop converts one element per turn
            if (!declaration.isVar && (TypeMapper.isMutableList(declaration.type) || isMutableMap(declaration.type) || (temporary(declaration) && (TypeMapper.isSliceView(declaration.type) || TypeMapper.isMap(declaration.type))))) {
                found = true
                keep(init)
                val place = uncast(init)
                declaration.initializer = place
                // another name of a local that holds the address holds the address too
                if (place is IrGetValue) declaration.type = place.type
                places[declaration.symbol] = token
            } else declaration.initializer = value(init, declaration.type)
            return declaration
        }

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            if (expression.symbol in places) expression.type = expression.symbol.owner.type
            return expression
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
                    if (isRead(expression) && (TypeMapper.isMutableList(expression.typeOperand) || isMutableMap(expression.typeOperand))) expression.argument.transform(this, null) else super.visitTypeOperator(expression)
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
            if (isListCast(expression)) return expression // looked through ([tokenOf])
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
                if (receiver != null && token != null) (if (token == GoSlices.MAP) mapOperation(expression, callee as IrSimpleFunction, receiver) else listOperation(expression, callee as IrSimpleFunction, receiver, token))?.let { return it }
            }
            for (i in expression.arguments.indices) {
                val a = expression.arguments[i] ?: continue
                if (a in kept || tokenOf(a) == null) continue
                // `s.items == null`: the place is never null, a list made of a nil slice would be
                if (expression.arguments.any { it is IrConst && it.value == null } && callee.name.asString() == "EQEQ") { keep(a); found = true; continue }
                // each read of the map would be a map of new pointers: never equal to anything
                if (tokenOf(a) == GoSlices.MAP && callee.name.asString() in EQUALS) {
                    found = true
                    keep(a)
                    report(a, "comparing a Go map of structs by value: its values are copies, and Kotlin compares a Go struct by identity. Compare the keys or the members you need")
                    expression.arguments.forEach { x -> if (tokenOf(x) == GoSlices.MAP) keep(x!!) }
                    return expression
                }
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
                    val what = GoSlices.describe(tokenOf(a)!!)
                    // P-449: `removeAll` / `retainAll` of the stdlib are `deleteWhere`
                    val removes = callee.name.asString() == "deleteWhere"
                    report(if (removes) expression else a, if (removes) "removing from a Go slice of $what in place: assign a filtered copy, `x.items = x.items.filter { ... }.toMutableList()`"
                    else "sorting a Go slice of $what in place: assign a sorted copy, `x.items = x.items.sortedBy { ... }.toMutableList()`")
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
            // `for (x in s.items)`: the loop only reads. An iterator that is kept could remove from the copy, so any other `iterator()` is reported
            if (name == "iterator" && c.origin == IrStatementOrigin.FOR_LOOP_ITERATOR) {
                found = true
                keep(list)
                c.arguments[0] = GoSlices.call(ctx, GoSlices.LIST, token, GoSlices.readOnly(uncast(list).type), uncast(list))
                return c
            }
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

        /** P-452: the operation [c] of `MutableMap` on the Go map [map] itself; null when it is another call, which takes a converted map. */
        private fun mapOperation(c: IrCall, callee: IrSimpleFunction, map: IrExpression): IrExpression? {
            if (callee.getPackageFragment().packageFqName.asString().let { it != "kotlin.collections" && it != "gokotlin.internal" }) return null
            val name = (callee.correspondingPropertySymbol?.owner?.takeIf { it.getter === callee } ?: callee).let { (it as org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName).name.asString() }
            val result = when (name) {
                in VALUE_FREE -> c
                "remove" -> c.also { GoSlices.markOnMap(it) }
                "put", "set" -> c.also {
                    GoSlices.markOnMap(it)
                    c.arguments[2] = c.arguments[2]?.let { v -> GoSlices.call(ctx, GoSlices.ELEMENT, GoSlices.MAP, GoSlices.elementOf(map.type) ?: v.type, v) }
                }
                "get" -> GoSlices.call(ctx, GoSlices.MAP_GET, GoSlices.MAP, c.type, map, c.arguments[1]!!).also { it.startOffset = c.startOffset; it.endOffset = c.endOffset }
                "getValue", "getOrZero" -> GoSlices.call(ctx, GoSlices.GET, GoSlices.MAP, c.type, c)
                else -> return null
            }
            found = true
            keep(map)
            return result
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
                if (expression !in kept && tokenOf(expression) != null && (expression is IrCall || expression is IrGetValue)) {
                    val map = tokenOf(expression) == GoSlices.MAP
                    report(expression, "a Go ${if (map) "map" else "slice"} of ${GoSlices.describe(tokenOf(expression)!!)} used here: copy it with ${if (map) "toMap()" else "toList()"} into a `val` first")
                }
                super.visitExpression(expression)
            }
        }
    }

    /**
     * Where the elements of a slice of Go structs go that were read out of it: a copy each ([GoSlices.GET], [GoSlices.LIST]), unless nobody can tell. An element whose value only compiler-made
     * variables hold (the receiver of `apply` / `with` / `?.`, the parameter of an inlined lambda, the result of an inlined `last()`, `if` or `?:`), and that is only used through its members,
     * is the element itself ([GoSlices.PLACE]): `s.items[0]?.let { it.qoS = 1 }`, `(s.items.getOrNull(3) ?: s.items[0]).qoS = 1`. A write to a member of any other copy that is neither put back nor
     * passed on (`for (o in s.items) o.qoS = 1`, `s.items.filter { }.forEach { it.qoS = 1 }`) does not reach Go: a warning says how to write it back.
     *
     * The analysis does not look at the order of statements: [flows] has an edge from each origin (a copy or a variable) to each variable that may hold it, a list and its elements being
     * one thing. A copy escapes when one of its holders is an argument of a function, a result, a property, an element that is put into a Go slice. The call of a function of the program
     * (or of a lambda in a `val`) that returns a copy is a copy of its own there. A function that writes to its parameter and does not let it out of its body (`fun mark(o: Option) { o.qoS = 1 }`)
     * is a write as well: `mark(s.items[0])` gives it the element, a copy given to it is a lost write; when it returns its parameter, the call is another name of the argument. A function that
     * only reads its parameter is passed the copy.
     *
     * P-460: the same graph tells which comparisons by identity can never be true ([Comparisons]).
     */
    private class CopyWrites(private val files: List<IrFile>, private val ctx: GoktContext) {
        /**
         * What an origin (an `IrCall` of [GoSlices.GET] / [GoSlices.LIST], an [IrValueSymbol]) flows into: variables, and a call of the stdlib that is given a lambda (a sequence holds what its
         * lambda yields). Lookups only.
         */
        private val flows = HashMap<Any, LinkedHashSet<Any>>()
        private val escaped = HashSet<Any>()
        /** What a function returns: gone for a copy, not for a parameter, which the caller has anyway. */
        private val returned = HashSet<Any>()
        /** What was put into a list, a map, a pair of the program: a write to it is seen there, no matter what happens to that. A write through the list (`found[0].qoS = 1`) is not. */
        private val stored = HashSet<Any>()
        /** The copies, in source order; a call of a function of the program is one when that function returns a copy ([results]). */
        private val copies = ArrayList<IrCall>()
        private val calls = ArrayList<Pair<IrCall, IrFunctionSymbol>>()
        /** P-460: every call of a function of the program, also of one that returns a number, with its file. */
        private val callSites = ArrayList<Triple<IrFile, IrCall, IrFunction>>()
        private val results = HashMap<IrFunctionSymbol, LinkedHashSet<Any>>()
        /** The assignment to a member, or the change of a list member, with what its receiver may be. */
        private val writes = ArrayList<Write>()

        /** [call] is the setter, or changes the list that [list] reads. */
        private class Write(val file: IrFile, val call: IrCall, val receiver: Set<Any>, val list: IrCall? = null)

        /** The argument [index] of the call [call] of a function of the program, for its parameter [parameter]. */
        private class Pass(val file: IrFile, val call: IrFunctionAccessExpression, val index: Int, val from: Set<Any>, val parameter: IrValueSymbol) {
            val function: IrFunctionSymbol? get() = (parameter.owner.parent as? IrFunction)?.symbol
        }
        private val passes = ArrayList<Pass>()
        private val comparisons = Comparisons()
        /** The stdlib call that a lambda, or a parameter of one, belongs to. */
        private val lambdaCalls = HashMap<Any, IrFunctionAccessExpression>()
        /** The list fields (`x.tags`, the address of the Go slice) that a variable is another name of. */
        private val listFields = HashMap<IrValueSymbol, Set<IrCall>>()

        /** The list fields that [e] may be. */
        private fun listFields(e: IrElement?): Set<IrCall> = when (e) {
            is IrGetValue -> listFields[e.symbol].orEmpty()
            is IrTypeOperatorCall -> listFields(e.argument)
            is IrContainerExpression -> listFields(e.statements.lastOrNull())
            is IrWhen -> e.branches.flatMapTo(LinkedHashSet()) { listFields(it.result) }
            is IrCall -> if (GoSlices.isPlace(e)) setOf(e) else emptySet()
            else -> emptySet()
        }

        /**
         * What the value of [e] may be or hold: copies and variables. A list, an iterator, an indexed value or a pair that the stdlib makes of a copy holds it; a number or a text does not.
         * The struct in a field (`x.name`, held by value) is a part of `x`.
         */
        private fun origins(e: IrElement?): Set<Any> = when (e) {
            is IrGetValue -> setOf(e.symbol)
            is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) emptySet() else origins(e.argument)
            is IrContainerExpression -> origins(e.statements.lastOrNull())
            is IrWhen -> e.branches.flatMapTo(LinkedHashSet()) { origins(it.result) }
            is IrTry -> e.catches.flatMapTo(LinkedHashSet(origins(e.tryResult))) { origins(it.result) }
            is IrVararg -> e.elements.flatMapTo(LinkedHashSet()) { origins(if (it is IrSpreadElement) it.expression else it) }
            is IrFunctionAccessExpression -> {
                val callee = e.symbol.owner
                val marker = (callee as? IrSimpleFunction)?.let { GoSlices.marker(it) }
                val stub = GoStub.ofFunction(callee)
                when {
                    marker != null -> if (e is IrCall && isCopy(e)) setOf(e) else emptySet()
                    stub != null -> if (isStructField(callee, stub) || (e is IrCall && GoSlices.isPlace(e))) origins(e.arguments.firstOrNull()) else emptySet()
                    e is IrCall && programFunction(e) != null -> setOf(e)
                    inStdlib(callee) && !isScalar(e.type) -> e.arguments.flatMapTo(if (e.arguments.any { it is IrFunctionExpression }) linkedSetOf<Any>(e) else LinkedHashSet()) { origins(it) }
                    else -> emptySet()
                }
            }
            else -> emptySet()
        }

        /** [e] reads elements out of a Go slice or map of structs: the marker calls that copy. */
        private fun isCopy(e: IrCall): Boolean = GoSlices.marker(e.symbol.owner)?.let { it.recv in COPIES && (it.returns[0] == "vals" || it.returns[0] == GoSlices.MAP) } == true

        private fun isMapCopy(c: IrCall): Boolean = GoSlices.marker(c.symbol.owner)?.returns?.firstOrNull() == GoSlices.MAP

        private fun isStructField(callee: IrFunction, stub: GoStub): Boolean =
            (callee as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.getter === callee && callee.parameters.isNotEmpty() && stub.returns.firstOrNull() == "val"

        /** The function that [c] calls when its body is in the program: a function, a getter, a lambda in a local `val`. */
        private fun programFunction(c: IrCall): IrFunctionSymbol? = if (isScalar(c.type)) null else program(c)?.symbol

        private fun program(c: IrCall): IrFunction? {
            val callee = c.symbol.owner
            if (callee.name.asString() != "invoke") return callee.takeIf { it.body != null && !inStdlib(it) && (it.dispatchReceiverParameter == null || it.modality == Modality.FINAL) }
            val local = ((c.arguments.firstOrNull() as? IrGetValue)?.symbol?.owner as? IrVariable)?.takeIf { !it.isVar }
            return when (val value = local?.initializer) {
                is IrFunctionExpression -> value.function
                is IrFunctionReference -> value.symbol.owner.takeIf { f -> value.arguments.all { it == null } && f.body != null && !inStdlib(f) }
                else -> null
            }
        }

        private fun inStdlib(f: IrFunction): Boolean = f.getPackageFragment().packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") || it == "gokotlin.internal" }

        private fun isScalar(t: IrType): Boolean = t.isUnit() || t.classFqName?.asString() in SCALARS

        private fun flow(from: Set<Any>, to: Any) { for (o in from) if (o != to) flows.getOrPut(o) { LinkedHashSet() } += to }

        private fun escape(e: IrElement?) { escaped.addAll(origins(e)) }

        fun run() {
            for (f in files) collect(f)
            // `fun Option.named(t: String): Option { topic = t; return this }`: the call is its argument
            do {
                val reach = HashMap<IrValueSymbol, Set<Any>>()
                val more = passes.filter { p ->
                    val result = p.function?.let { results[it] }.orEmpty()
                    result.isNotEmpty() && p.from.any { p.call !in flows[it].orEmpty() } && reach.getOrPut(p.parameter) { holders(p.parameter) }.any { it in result }
                }
                for (p in more) flow(p.from, p.call)
            } while (more.isNotEmpty())
            // a function that returns the copy that another one returns: until no call becomes one (each round adds a function)
            val returning = HashSet<IrFunctionSymbol>()
            while (true) {
                val held = copies.flatMapTo(HashSet<Any>()) { holders(it) }
                val more = results.filter { (f, origins) -> f !in returning && origins.any { it in held } }.keys
                if (more.isEmpty()) break
                returning += more
                for ((c, f) in calls) if (f in more) copies += c
            }
            judge()
        }

        private fun collect(file: IrFile) {
            file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

                override fun visitVariable(declaration: IrVariable) {
                    flow(origins(declaration.initializer), declaration.symbol)
                    comparisons.given(declaration.initializer, declaration.symbol)
                    listFields(declaration.initializer).takeIf { it.isNotEmpty() }?.let { listFields[declaration.symbol] = it }
                    super.visitVariable(declaration)
                }

                override fun visitSetValue(expression: IrSetValue) {
                    flow(origins(expression.value), expression.symbol)
                    comparisons.given(expression.value, expression.symbol)
                    super.visitSetValue(expression)
                }

                override fun visitField(declaration: IrField) { escape(declaration.initializer?.expression); super.visitField(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { escape(declaration.defaultValue?.expression); super.visitValueParameter(declaration) }
                override fun visitSetField(expression: IrSetField) { escape(expression.value); super.visitSetField(expression) }
                override fun visitReturn(expression: IrReturn) {
                    val lambda = lambdaCalls[expression.returnTargetSymbol]
                    comparisons.given(expression.value, lambda ?: expression.returnTargetSymbol)
                    if (lambda != null) flow(origins(expression.value), lambda) else returned.addAll(origins(expression.value))
                    (expression.returnTargetSymbol as? IrFunctionSymbol)?.let { f -> results.getOrPut(f) { LinkedHashSet() }.addAll(origins(expression.value)) }
                    super.visitReturn(expression)
                }
                override fun visitStringConcatenation(expression: IrStringConcatenation) { expression.arguments.forEach(::escape); super.visitStringConcatenation(expression) }

                override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                    if (inStdlib(expression.symbol.owner)) for (a in expression.arguments) if (a is IrFunctionExpression) {
                        lambdaCalls[a.function.symbol] = expression
                        for (p in a.function.parameters) {
                            lambdaCalls[p.symbol] = expression
                            for (x in expression.arguments) if (x !== a) { flow(origins(x), p.symbol); comparisons.given(x, p.symbol) }
                            comparisons.yields(expression, p.symbol)
                        }
                    }
                    super.visitFunctionAccess(expression)
                    if (expression is IrCall && isCopy(expression)) copies += expression
                    if (expression is IrCall && GoStub.ofFunction(expression.symbol.owner) == null) programFunction(expression)?.let { calls += expression to it }
                    if (expression is IrCall && (!inStdlib(expression.symbol.owner) || expression.symbol.owner.name.asString() == "invoke")) program(expression)?.let { callSites += Triple(file, expression, it) }
                    call(file, expression)
                }
            })
        }

        private fun judge() {
            val given = HashMap<Any, ArrayList<Pass>>()
            for (p in passes) for (o in p.from) given.getOrPut(o) { ArrayList() } += p
            val changed = writes.flatMapTo(HashSet()) { it.receiver }
            val reach = HashMap<IrValueSymbol, Set<Any>>()
            for (p in passes) { val _ = reach.getOrPut(p.parameter) { holders(p.parameter) } }
            // the parameters that a function lets out of its body, and those it writes to: both also through the calls it makes with them
            val out = reach.keys.filterTo(HashSet()) { p -> reach.getValue(p).any { it in escaped } }
            val writtenTo = reach.keys.filterTo(HashSet()) { p -> reach.getValue(p).any { it in changed } }
            do {
                val before = out.size + writtenTo.size
                for ((p, held) in reach) for (o in held) for (x in given[o].orEmpty()) {
                    if (x.parameter in out) out += p
                    if (x.parameter in writtenTo) writtenTo += p
                }
            } while (out.size + writtenTo.size > before)
            comparisons.judge { holders -> holders.any { it in escaped } || holders.any { h -> given[h].orEmpty().any { it.parameter in out } } }

            val places = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrCall, Boolean>())
            val lost = HashSet<Any>() // what holds a copy that goes nowhere
            val ofMaps = HashSet<Any>() // those of a Go map
            for (c in copies) {
                val holders = holders(c)
                val passed = holders.flatMap { given[it].orEmpty() }
                if (holders.any { it in escaped || it in returned } || passed.any { it.parameter in out }) continue
                val nameless = holders.all { h -> h === c || ((h as? IrValueSymbol)?.owner as? IrVariable)?.let(::temporary) == true || passed.any { it.call === h } }
                // a function that only reads its parameter is given the copy, unless the element was written to before
                val written = passed.isEmpty() || passed.any { it.parameter in writtenTo } || holders.any { it in changed }
                if (GoSlices.marker(c.symbol.owner)?.recv == GoSlices.GET && !isMapCopy(c) && nameless && written) places += c
                else if (passed.all { it.parameter in writtenTo }) { lost.addAll(holders); if (isMapCopy(c)) ofMaps.addAll(holders) }
            }
            if (places.isNotEmpty()) for (f in files) f.transformChildrenVoid(object : IrElementTransformerVoid() {
                override fun visitCall(expression: IrCall): IrExpression {
                    expression.transformChildrenVoid(this)
                    return if (expression in places) GoSlices.toPlace(ctx, expression) ?: expression else expression
                }
            })
            val gone = { from: Set<Any> -> from.any { it in lost } && from.none { o -> holders(o).any { it in stored } } }
            for (w in writes) if (gone(w.receiver)) warn(w.file, w.call, w.list, w.receiver.any { it in ofMaps })
            for (p in passes) if (p.parameter in writtenTo && gone(p.from)) warn(p, p.from.any { it in ofMaps })
        }

        /** The copy or variable [c] and everything that may hold it. */
        private fun holders(c: Any): Set<Any> {
            val seen = LinkedHashSet<Any>()
            val todo = ArrayDeque<Any>().apply { add(c) }
            while (todo.isNotEmpty()) {
                val o = todo.removeFirst()
                if (seen.add(o)) flows[o]?.let { todo.addAll(it) }
            }
            return seen
        }

        /** What the call [c] does with its arguments. */
        private fun call(file: IrFile, c: IrFunctionAccessExpression) {
            val callee = c.symbol.owner
            if (c is IrCall && inStdlib(callee) && callee.name.asString() in COMPARING && c.arguments.size == 2) { comparisons.add(file, c); return } // neither operand holds the other
            val stub = GoStub.ofFunction(callee)
            val receiver = c.arguments.firstOrNull()
            if (stub != null) {
                val member = callee.parameters.firstOrNull()?.kind == IrParameterKind.DispatchReceiver
                // a member of the copy: only an assignment is of interest
                if (member && (callee as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.setter === callee) writes += Write(file, c as IrCall, origins(receiver))
                for ((i, a) in c.arguments.withIndex()) if (i > 0 || !member) escape(a)
                // `s.items[0].copy()` is one copy already
                if (stub.recv == "copy") origins(receiver).filterTo(escaped) { it is IrCall }
                for ((i, a) in c.arguments.withIndex()) if (i > 0 || !member) comparisons.passed(origins(a))
                return
            }
            if (!inStdlib(callee) || callee.name.asString() in PRINTS || callee.name.asString() == "invoke" || SequenceScopeLowering.isPush(callee)) {
                // the `yield` of a sequence (P-505: of a `sequence { }` the call `push`, whose element goes to the consumer), any function parameter of a lambda that the stdlib calls
                val yields = if (callee.name.asString() == "invoke") (receiver as? IrGetValue)?.let { lambdaCalls[it.symbol] } else null
                val target = if (yields == null) (c as? IrCall)?.let { program(it) } else null
                val offset = if (callee.name.asString() == "invoke") 1 else 0
                for ((i, a) in c.arguments.withIndex()) {
                    val from = origins(a)
                    comparisons.passed(from)
                    if (from.isEmpty()) continue
                    val p = target?.parameters?.getOrNull(i - offset)
                    if (yields != null) flow(from, yields) else if (p != null) passes += Pass(file, c, i, from, p.symbol) else escaped.addAll(from)
                }
                return
            }
            val spec = (c as? IrCall)?.let { Builtins.intrinsic(it.symbol.owner) }
            // `x.tags.add("b")`: the new slice is stored in the copy
            if (spec?.into == "\$0") for (field in listFields(receiver)) writes += Write(file, c, origins(field.arguments.firstOrNull()), field)
            val extension = callee.parameters.firstOrNull()?.let { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.ExtensionReceiver } == true && callee.name.asString() != "to"
            if (!isScalar(c.type) && callee.name.asString() !in PASSING) c.arguments.drop(if (extension) 1 else 0).forEach { stored.addAll(origins(it)) }
            // `found.add(x)`: the list holds the copy; a list that is no local variable passes it on
            val to = origins(receiver)
            for (i in 1 until c.arguments.size) {
                val from = origins(c.arguments[i])
                if (spec != null && spec.into == null && !spec.statement && callee.name.asString() != "add") continue
                comparisons.put(c.arguments[i], to)
                if (from.isEmpty()) continue
                stored.addAll(from)
                if (to.isEmpty()) escaped.addAll(from)
                for (t in to) if (t is IrValueSymbol && t.owner is IrVariable && t !in listFields) flow(from, t) else escaped.addAll(from)
            }
        }

        /**
         * P-460: the comparisons of structs that can never be true. Kotlin compares a Go struct by identity, and an element of a Go slice or map of structs is a new copy at each read
         * ([copies]). So `s.opts.contains(s.opts[0])`, `s.opts == s.opts`, `s.opts.remove(a)` find nothing, silently, while Kotlin's list would. The stdlib functions are inlined here: `minus`,
         * `containsAll`, `assertEquals`, `assertContentEquals` are comparisons of what their variables hold.
         *
         * A comparison is reported when one side holds nothing but copies that nobody else can have (none escaped), and the other side holds none of these: `val l: List<Opt> = s.opts;
         * l.contains(l[0])` is true and stays, as is a list with an element of another origin. What is not known makes a comparison possible, never impossible. Two lists that are both empty are
         * equal, so `==` with an empty list stays as well. A parameter stands for the argument: `has(s.opts, a)` is judged, and warned about, at the call.
         */
        private inner class Comparisons {
            /** The operands of [call], the comparison or (P-460, [through]) the call of the function that compares its parameters. */
            private inner class Comparison(val file: IrFile, val call: IrFunctionAccessExpression, val equality: Boolean, val left: Side, val right: Side, val through: Boolean)

            /** What an operand may hold, by its [origins]; [opaque] when it may hold something that these do not name. */
            private inner class Side(val origins: Set<Any>, val opaque: Boolean)

            /** All that a side holds in the end. */
            private inner class Held(val copies: Set<Any>, val parameters: Set<IrValueParameter>, val unknown: Boolean) {
                val onlyCopies: Boolean get() = copies.isNotEmpty() && parameters.isEmpty() && !unknown
                val nothing: Boolean get() = copies.isEmpty() && parameters.isEmpty() && !unknown
            }

            private val found = ArrayList<Comparison>()
            /** The holders that may hold what [origins] does not name (a new struct, a property). */
            private val opaqueHolders = HashSet<Any>()
            /** The elements put into a list, a map (by the variables that name it), which its other names see too. */
            private val puts = ArrayList<Pair<Side, Set<Any>>>()
            private val lambdaParameters = ArrayList<Pair<Any, Any>>()
            /** What a function was given: it may change a list. */
            private val given = HashSet<Any>()
            private val sites = HashMap<IrFunction, ArrayList<Pair<IrFile, IrCall>>>()
            /** What flows into a holder: the reverse of [flows], with [puts] and [lambdaParameters]. */
            private val sources = HashMap<Any, LinkedHashSet<Any>>()

            fun given(e: IrElement?, to: Any) { if (opaque(e)) opaqueHolders += to }
            fun yields(call: Any, parameter: Any) { lambdaParameters += call to parameter }
            fun put(e: IrElement?, to: Set<Any>) { puts += side(e) to to }
            fun passed(from: Set<Any>) { given.addAll(from) }

            private fun side(e: IrElement?) = Side(origins(e), opaque(e))

            fun add(file: IrFile, c: IrCall) {
                val (a, b) = c.arguments
                if (a == null || b == null || isNull(a) || isNull(b)) return
                val equality = c.symbol.owner.name.asString() !in LOOKUPS
                // `l.keys == s.m.keys`: no struct is compared, although the map holds some
                if (!holdsStruct(a.type) || !holdsStruct(b.type) || (!equality && TypeMapper.isMap(a.type))) return
                found += Comparison(file, c, equality, side(a), side(b), false)
            }

            private fun isNull(e: IrExpression): Boolean = (e as? IrConst)?.let { it.value == null } == true

            /** A value of the type [t] holds Go structs: the struct, a type parameter, a type with such an argument. An `Any` may be a text, which is equal to another one. */
            private fun holdsStruct(t: IrType): Boolean {
                if (t.classifierOrNull is IrTypeParameterSymbol) return true
                val s = t as? IrSimpleType ?: return false
                return (s.classifier.owner as? IrClass)?.let { GoStub.isStubClass(it) } == true || s.arguments.any { a -> a is IrTypeProjection && holdsStruct(a.type) }
            }

            /** Whether the value of [e] may hold a struct that [origins] does not name. */
            private fun opaque(e: IrElement?): Boolean = when (e) {
                null, is IrConst, is IrGetValue, is IrFunctionExpression, is IrFunctionReference -> false
                is IrTypeOperatorCall -> e.operator != IrTypeOperator.IMPLICIT_COERCION_TO_UNIT && opaque(e.argument)
                is IrContainerExpression -> opaque(e.statements.lastOrNull())
                is IrWhen -> e.branches.any { opaque(it.result) }
                is IrTry -> opaque(e.tryResult) || e.catches.any { opaque(it.result) }
                is IrVararg -> e.elements.any { opaque(if (it is IrSpreadElement) it.expression else it) }
                is IrExpression -> when {
                    isScalar(e.type) || e.type.isNothing() -> false
                    e !is IrFunctionAccessExpression -> true
                    GoStub.ofFunction(e.symbol.owner) != null -> origins(e).isEmpty()
                    e is IrCall && programFunction(e) != null -> false // by what the function returns
                    inStdlib(e.symbol.owner) -> e.arguments.any(::opaque)
                    else -> true
                }
                else -> false
            }

            fun judge(shared: (Set<Any>) -> Boolean) {
                if (found.isEmpty()) return
                for ((from, to) in flows) for (t in to) source(from, t)
                for ((call, p) in lambdaParameters) source(call, p)
                for ((file, c, f) in callSites) sites.getOrPut(f) { ArrayList() } += file to c
                // `val b = a; b.add(x)`: `a` holds it too. Only a list or map can be another name of one
                for ((what, to) in puts) for (t in to.flatMapTo(LinkedHashSet()) { names(it) }) {
                    for (o in what.origins) source(o, t)
                    if (what.opaque) opaqueHolders += t
                }
                for (g in given) for (n in names(g)) if (n is IrValueSymbol && isMutable(n.owner.type)) opaqueHolders += n
                val copySet = copies.toHashSet<Any>()
                val own = HashMap<Any, Boolean>()
                fun owned(c: Any): Boolean = own.getOrPut(c) {
                    own[c] = false // a recursive function: not known
                    // the copy that a function returns may be kept by it; its caller has it under the name of the call
                    !shared(holders(c)) && ((c as? IrCall)?.let(::programFunction)?.let { f -> held(Side(results[f].orEmpty(), f in opaqueHolders), copySet).let { h -> !h.unknown && h.copies.all(::owned) } } ?: true)
                }
                val seen = HashSet<Pair<IrElement, IrElement>>()
                val reported = HashSet<Pair<IrFile, Int>>()
                val todo = ArrayDeque<Pair<Comparison, IrElement>>()
                for (c in found) todo += c to c.call
                while (todo.isNotEmpty()) {
                    val (c, root) = todo.removeFirst()
                    val left = held(c.left, copySet)
                    val right = held(c.right, copySet)
                    val common = left.copies.any { it in right.copies } || left.parameters.any { it in right.parameters }
                    if (common || (c.equality && (left.nothing || right.nothing))) continue
                    // a parameter may hold what its function is given anywhere (`val l: List<Opt> = s.opts; val f = { o: Opt -> o in l }; f(l[0])`), and a copy that the function returned before
                    val given = arguments(left.parameters + right.parameters)
                    if (listOf(left, right).any { h -> h.onlyCopies && h.copies.all { owned(it) && it !in given && holders(it).none { x -> x in returned } } }) {
                        if (reported.add(c.file to c.call.startOffset)) report(c)
                        continue
                    }
                    for (f in (left.parameters + right.parameters).mapNotNullTo(LinkedHashSet()) { it.parent as? IrFunction }) for ((file, call) in sites[f].orEmpty()) {
                        if (seen.add(root to call)) todo += Comparison(file, call, c.equality, at(left, f, call), at(right, f, call), true) to root
                    }
                }
            }

            private fun source(from: Any, to: Any) { if (from != to) sources.getOrPut(to) { LinkedHashSet() } += from }

            private fun isMutable(t: IrType): Boolean = t.classFqName?.asString()?.let { it.startsWith("kotlin.collections.") && ("Mutable" in it || it.endsWith("ArrayDeque") || it.endsWith("ArrayList")) } == true

            /** [holder] and the variables of a collection type that name the same one, or one that is a part of the other. */
            private fun names(holder: Any): Set<Any> {
                val all = LinkedHashSet(holders(holder))
                all.addAll(closure(holder))
                return all.filterTo(LinkedHashSet()) { it === holder || (it as? IrValueSymbol)?.owner?.type?.classFqName?.asString()?.startsWith("kotlin.") == true }
            }

            private fun closure(o: Any): Set<Any> {
                val seen = LinkedHashSet<Any>()
                val todo = ArrayDeque<Any>().apply { add(o) }
                while (todo.isNotEmpty()) {
                    val x = todo.removeFirst()
                    if (seen.add(x)) sources[x]?.let { todo.addAll(it) }
                }
                return seen
            }

            private fun held(s: Side, copySet: Set<Any>): Held {
                val all = s.origins.flatMapTo(LinkedHashSet()) { closure(it) }
                val parameters = all.mapNotNullTo(LinkedHashSet()) { ((it as? IrValueSymbol)?.owner as? IrValueParameter)?.takeIf { p -> p.symbol !in lambdaCalls } }
                val unknown = s.opaque || all.any { o -> o in opaqueHolders || (o is IrCall && o !in copySet && programFunction(o)?.let { f -> sources[o] == null || f in opaqueHolders } == true) }
                return Held(all.filterTo(LinkedHashSet()) { it in copySet }, parameters, unknown)
            }

            /** Everything that the calls of the program give to [parameters], also through the parameters of the callers. */
            private fun arguments(parameters: Set<IrValueParameter>): Set<Any> {
                val seen = LinkedHashSet<Any>()
                val todo = ArrayDeque<Any>(parameters.map { it.symbol })
                while (todo.isNotEmpty()) {
                    val p = todo.removeFirst()
                    for (x in passes) if (x.parameter == p) for (o in x.from) for (h in closure(o)) if (seen.add(h)) todo += h
                }
                return seen
            }

            /** [h] of the function [f] as its call [call] has it: the arguments for the parameters. */
            private fun at(h: Held, f: IrFunction, call: IrCall): Side {
                val offset = if (call.symbol.owner.name.asString() == "invoke" && call.symbol.owner !== f) 1 else 0
                val sides = h.parameters.map { p -> if (p.parent !== f) Side(setOf(p.symbol), false) else call.arguments.getOrNull(f.parameters.indexOf(p) + offset)?.takeIf { holdsStruct(it.type) }?.let(::side) ?: Side(emptySet(), true) }
                return Side(sides.flatMapTo(LinkedHashSet(h.copies)) { it.origins }, h.unknown || sides.any { it.opaque })
            }

            private fun report(c: Comparison) {
                val fe = c.file.fileEntry
                val why = "a struct read from a Go slice or map that holds structs by value is a new copy each time, and Kotlin compares a Go struct by identity"
                val how = if (c.equality) "Compare the members you need, `a.map { it.name } == b.map { it.name }`" else "Look for a member, `any { it.name == x.name }`, `indexOfFirst { it.name == x.name }`, `filter { it.name != x.name }`"
                val what = if (c.through) c.call.symbol.owner.name.asString().let { (if (it == "invoke") "the function" else "`$it`") + " compares structs by identity here that are never the same" } else "unsupported: comparing structs by identity that are never the same"
                ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(c.call.startOffset) + 1, fe.getColumnNumber(c.call.startOffset) + 1, "$what: $why. $how", warning = c.through))
            }
        }

        private fun warn(file: IrFile, w: IrCall, list: IrCall?, map: Boolean) {
            val fe = file.fileEntry
            val setter = w.symbol.owner.correspondingPropertySymbol?.owner
            val name = (list?.symbol?.owner?.correspondingPropertySymbol?.owner ?: setter)?.name?.asString()
            val (does, how) = if (setter != null) "sets" to "`items[i].$name = ...`" else "changes" to "`items[i].$name.${w.symbol.owner.name.asString()}(...)`"
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(w.startOffset) + 1, fe.getColumnNumber(w.startOffset) + 1,
                "this $does `$name` of a copy: " + (if (map) MAP_COPY else "Go holds the structs of this slice by value, and an element read into a variable is a copy (write it at the element, $how, or put the copy back, `items[i] = x`)"), warning = true))
        }

        private fun warn(p: Pass, map: Boolean) {
            val fe = p.file.fileEntry
            val at = p.call.arguments[p.index]?.takeIf { it.startOffset >= 0 } ?: p.call
            val name = p.call.symbol.owner.name.asString().let { if (it == "invoke") "the function" else "`$it`" }
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(at.startOffset) + 1, fe.getColumnNumber(at.startOffset) + 1,
                "$name changes a copy here: " + (if (map) MAP_COPY else "Go holds the structs of this slice by value, and an element read into a variable is a copy (pass the element itself, `items[i]`, or put the copy back, `items[i] = x`)"), warning = true))
        }

        private companion object {
            const val MAP_COPY = "Go holds the structs of this map by value, and a value read from it is a copy (put the copy back: `val x = items[k]`, change `x`, `items[k] = x`)"
            val COPIES = setOf(GoSlices.GET, GoSlices.LIST, GoSlices.MAP_GET)
            val PRINTS = setOf("print", "println")
            /** P-460: the operations that look for an element, and with [EQUALS] all that compare. */
            val LOOKUPS = setOf("contains", "indexOf", "lastIndexOf")
            val COMPARING = LOOKUPS + EQUALS + "contentEquals"
            /** `x!!`, `m.getOrDefault(k, x)`: the value is `x` itself, nothing holds it. */
            val PASSING = setOf("CHECK_NOT_NULL", "getOrDefault")
            /** Types that cannot hold a struct. */
            val SCALARS = setOf("Int", "Long", "Short", "Byte", "UInt", "ULong", "UShort", "UByte", "Double", "Float", "Boolean", "Char", "String", "Unit").map { "kotlin.$it" }.toSet()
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

        val EQUALS = setOf("EQEQ", "EQEQEQ", "equals")

        /** P-452: the operations of a map that do not look at a value. */
        val VALUE_FREE = setOf("size", "isEmpty", "isNotEmpty", "containsKey", "contains", "clear", "keys")

        /** The operations that do not look at an element (and the ones whose element nobody can use: `removeAt` is a statement, Q63). */
        val ELEMENT_FREE = setOf("size", "isEmpty", "isNotEmpty", "indices", "lastIndex", "clear", "removeAt", "ensureCapacity")
    }
}
