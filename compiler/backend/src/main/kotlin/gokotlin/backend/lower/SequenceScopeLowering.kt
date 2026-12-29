package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.IrValueParameterBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrElseBranch
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrBranchImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrThrowImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrWhenImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.TypeRemapper
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/** P-505: on the class `SequenceScope`: `Boolean`, the result of the Go function that it is ([SequenceScopeLowering.scopeParts]); the emitter has no IrBuiltIns. */
private var IrClass.yieldResult: IrType? by irAttribute(copyByDefault = false)

/**
 * P-505 (ADR-0023 and ADR-0029, amendments): `sequence { yield(x) }` is a Go push function, without a coroutine and without a `ctx`:
 *
 *     sequence { yield(1); yieldAll(xs) }   ->   func(yield func(int) bool) { if !yield(1) { return }; for _, x := range xs { if !yield(x) { return } } }
 *
 * A `SequenceScope<T>` is Go's `yield` itself, `func(T) bool`. `@RestrictsSuspension` lets a suspend function with that receiver call only `yield`, `yieldAll` and other
 * functions with the same receiver, on its own receiver: these calls, [Rewriter.stopping] below, are all the places where control goes to the consumer.
 *
 * - A **helper** (`suspend fun SequenceScope<T>.f()`, a member, a local function, a lambda that is a value) is no suspend function any more. It returns a `Boolean`, false
 *   when the consumer has stopped; one with a result `R` returns a `Pair<R, Boolean>`, which is `(R, bool)` in Go for a function or member (P-349, PairResults).
 * - Every call in such a body is followed by the exit, `if (!call) return`. A call that ends the body gives its result on.
 * - A `catch` around such a call must not see an exception of the consumer, which passes the block as a panic: the calls in the `try` go through `emit`, which keeps in
 *   `away` whether control is with the consumer, and the handler passes such a panic on ([GoktOrigins.CONSUMER_PANIC]). The `catch` of the stdlib's `use` only looks
 *   at the exception and throws it again, so it stays as it is.
 * - A call in a `finally` is a diagnostic: the block runs when the consumer has stopped as well, and Go panics when `yield` is called then.
 *
 * It runs right after the full inliner: `yieldAll`, `forEach`, `use`, `runCatching` and the program's own inline functions are their bodies then, so a `yield` is in the
 * function that it ends. The types `suspend SequenceScope<T>.(A) -> R` become `(SequenceScope<T>, A) -> Boolean` / `Pair<R, Boolean>` in all files of the program and in
 * the library headers, whose functions change in the same way as in the library's own compile.
 */
class SequenceScopeLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val files = module.files.filter { !UserCode.isLibrary(it) }
        // a program has something to do here only with a function on SequenceScope or a value of such a function type
        val types = ScopeTypes(module, ctx)
        for (file in files) file.remapTypes(types)
        val scoped = Scoped()
        for (file in files) file.acceptChildrenVoid(scoped)
        if (!types.changed && scoped.functions.isEmpty()) return
        module.files.filter { it.packageFqName.asString() == "kotlin.sequences" }.flatMap { it.declarations }.filterIsInstance<IrClass>().filter { it.kotlinFqName.asString() == SCOPE }
            .forEach { it.yieldResult = ctx.irBuiltIns.booleanType }
        val helpers = HashMap<IrSimpleFunctionSymbol, Result>() // lookups only
        for (f in scoped.functions) {
            f.isSuspend = false
            val result = if (f.symbol in scoped.blocks) Result.NONE else types.resultOf(f.returnType)
            helpers[f.symbol] = result
            f.returnType = types.returned(f.returnType, result)
        }
        for (file in files) file.transformChildrenVoid(Rewriter(module, ctx, types, helpers, file))
    }

    /** What the Go function of a suspend function on `SequenceScope` returns. */
    private enum class Result {
        /** The block of `sequence { }`: nothing. */
        NONE,

        /** `Unit` (also `Nothing`): whether to go on. */
        GO_ON,

        /** A value and whether to go on. */
        VALUE,
    }

    private class ScopeTypes(private val module: IrModuleFragment, private val ctx: GoktContext) : TypeRemapper {
        private val b = ctx.irBuiltIns
        var changed = false

        val pair: IrClass by lazy { module.files.filter { it.packageFqName.asString() == "kotlin" }.firstNotNullOf { f -> f.declarations.firstOrNull { it is IrClass && it.name.asString() == "Pair" } as IrClass? } }

        override fun enterScope(irTypeParametersContainer: org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer) {}
        override fun leaveScope() {}

        override fun remapType(type: IrType): IrType {
            if (type !is IrSimpleType || type.arguments.isEmpty()) return type
            var args: List<IrTypeArgument> = type.arguments
            for ((i, a) in type.arguments.withIndex()) {
                if (a !is IrTypeProjection) continue
                val t = remapType(a.type)
                if (t === a.type) continue
                if (args === type.arguments) args = ArrayList(args)
                (args as MutableList<IrTypeArgument>)[i] = makeTypeProjection(t, a.variance)
            }
            val n = args.size - 1
            val function = when {
                n < 1 || !isScope((args[0] as? IrTypeProjection)?.type) -> null
                type.classFqName?.asString() == "kotlin.coroutines.SuspendFunction$n" -> b.functionN(n).symbol
                type.classFqName?.asString() == "kotlin.reflect.KSuspendFunction$n" -> b.kFunctionN(n).symbol
                else -> null
            }
            if (function == null) return if (args === type.arguments) type else IrSimpleTypeImpl(type.classifier, type.nullability, args, type.annotations)
            changed = true
            val r = (args[n] as? IrTypeProjection)?.type ?: b.anyNType
            return IrSimpleTypeImpl(function, type.nullability, args.dropLast(1) + makeTypeProjection(returned(r, resultOf(r)), org.jetbrains.kotlin.types.Variance.INVARIANT), type.annotations)
        }

        fun resultOf(r: IrType): Result = if (r.isUnit() || r.isNothing()) Result.GO_ON else Result.VALUE

        fun returned(r: IrType, result: Result): IrType = when (result) {
            Result.NONE -> r
            Result.GO_ON -> b.booleanType
            Result.VALUE -> pair.symbol.typeWith(r, b.booleanType)
        }
    }

    /** The suspend functions and lambdas whose receiver is a `SequenceScope`; [blocks] are the lambdas written at a call of `sequence`. */
    private class Scoped : IrVisitorVoid() {
        val functions = LinkedHashSet<IrSimpleFunction>()
        val blocks = HashSet<IrSimpleFunctionSymbol>()

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
        override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            if (declaration.isSuspend && scopeOf(declaration) != null) functions += declaration
            super.visitSimpleFunction(declaration)
        }
        override fun visitCall(expression: IrCall) {
            if (isSequence(expression)) (expression.arguments.singleOrNull() as? IrFunctionExpression)?.let { blocks += it.function.symbol }
            super.visitCall(expression)
        }
    }

    private class Rewriter(
        private val module: IrModuleFragment, private val ctx: GoktContext, private val types: ScopeTypes, private val helpers: Map<IrSimpleFunctionSymbol, Result>, private val file: IrFile,
    ) : IrElementTransformerVoid() {
        private val b = ctx.irBuiltIns
        private val internals: Map<String, IrSimpleFunction> by lazy {
            module.files.filter { it.packageFqName.asString() == "gokotlin.internal" }.flatMap { it.declarations }.filterIsInstance<IrSimpleFunction>()
                .filter { it.name.asString() in setOf("push", "seqOfBlock", "noValue") }.associateBy { it.name.asString() }
        }

        /** The body of a function on `SequenceScope` being rewritten. */
        private inner class Frame(val function: IrSimpleFunction, val result: Result, val scope: IrValueParameter, val names: Set<String>) {
            /** The compiler's and the program's `val s = this`: the receiver under another name. */
            val aliases = aliasesOf(function, scope)

            /** The `try`s with a `catch` around the code being rewritten, innermost last, and whether that code is in a `finally`. */
            val tries = ArrayList<IrTry>()
            var inFinally = false

            /** The `try`s of [tries] that give control to the consumer. */
            val guarded = LinkedHashSet<IrTry>()

            // the ones of a block around this one may be hidden: nothing here reads them
            val away: IrVariable by lazy {
                buildVariable(function, function.startOffset, function.startOffset, IrDeclarationOrigin.DEFINED, Name.identifier(free("away")), b.booleanType, isVar = true)
                    .also { it.initializer = kit.bool(false, it) }
            }
            val emit: IrVariable by lazy {
                buildVariable(function, function.startOffset, function.startOffset, IrDeclarationOrigin.DEFINED, Name.identifier(free("emit")), scope.type, isVar = false)
            }

            private fun free(name: String): String {
                var n = name
                val taken = names
                var i = 2
                while (n in taken) n = name + i++
                return n
            }
        }

        private val kit = IrKit(ctx)
        private var frame: Frame? = null
        private var root: IrElement? = null

        /** The names that the declarations of [root] have in the program; asked for by the first [Frame] in it. */
        private var names: Set<String>? = null

        // ------------------------------------------------------------ functions

        override fun visitDeclaration(declaration: org.jetbrains.kotlin.ir.declarations.IrDeclarationBase): IrStatement {
            val outer = root
            if (outer == null && declaration !is IrClass) enter(declaration)
            try { return super.visitDeclaration(declaration) } finally { root = outer }
        }

        private fun enter(d: IrDeclaration) { root = d; names = null }

        override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement {
            val outerRoot = root
            val outer = frame
            if (outerRoot == null) enter(declaration)
            val result = helpers[declaration.symbol]
            // a lambda that is no block of its own (`map { }` of a sequence) cannot yield: the reads of the receiver in it are plain reads
            frame = if (result == null) null else Frame(declaration, result, scopeOf(declaration)!!, names ?: namesIn(root!!).also { names = it })
            try {
                val f = frame
                if (f != null && f.scope.kind != IrParameterKind.ExtensionReceiver) {
                    report(declaration, "a suspend lambda that takes a SequenceScope as a parameter (write the type with it as the receiver: `suspend SequenceScope<T>.() -> Unit`)")
                    return declaration
                }
                if (f != null) dropAliases(f)
                super.visitSimpleFunction(declaration)
                if (f != null) finish(f)
                return declaration
            } finally {
                frame = outer
                root = outerRoot
            }
        }

        private fun dropAliases(f: Frame) {
            if (f.aliases.isEmpty()) return
            f.function.body?.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitBlockBody(body: IrBlockBody) { drop(body.statements); super.visitBlockBody(body) }
                override fun visitContainerExpression(expression: IrContainerExpression) { drop(expression.statements); super.visitContainerExpression(expression) }
                private fun drop(statements: MutableList<IrStatement>) { statements.removeAll { it is IrVariable && it.symbol in f.aliases } }
            })
            (f.function.body as? IrBlockBody)?.statements?.removeAll { it is IrVariable && it.symbol in f.aliases }
        }

        /** The end of the body, the `emit` of its guarded `try`s and their handlers. */
        private fun finish(f: Frame) {
            val body = f.function.body as? IrBlockBody ?: return
            val list = body.statements
            val last = list.lastOrNull()
            val at = last ?: f.function
            if (f.result == Result.GO_ON && (last as? IrExpression)?.let(::ends) != true) list += giveBack(f, kit.bool(true, at), at)
            if (f.guarded.isEmpty()) return
            for (t in f.guarded) for (c in t.catches) {
                val passOn = IrWhenImpl(c.startOffset, c.endOffset, b.unitType, GoktOrigins.CONSUMER_PANIC)
                val thrown = IrThrowImpl(c.startOffset, c.endOffset, b.nothingType, IrGetValueImpl(c.startOffset, c.endOffset, c.catchParameter.type, c.catchParameter.symbol, null))
                passOn.branches += IrBranchImpl(c.startOffset, c.endOffset, kit.read(f.away, c), thrown)
                val result = c.result
                if (result is IrContainerExpression && result.origin == null && result !is IrReturnableBlock && result !is IrInlinedFunctionBlock) result.statements.add(0, passOn)
                else c.result = IrBlockImpl(c.startOffset, c.endOffset, result.type, null, listOf(passOn, result))
            }
            f.emit.initializer = emitter(f)
            list.add(0, f.away)
            list.add(1, f.emit)
        }

        /** `{ v -> away = true; away = !yield(v); !away }`: [Frame.away] is true while the consumer runs, and from its stop on. */
        private fun emitter(f: Frame): IrExpression {
            val s = f.function.startOffset
            val lambda = b.irFactory.createSimpleFunction(
                s, s, IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA, Name.special("<anonymous>"), DescriptorVisibilities.LOCAL, isInline = false, isExpect = false, returnType = b.booleanType,
                modality = Modality.FINAL, symbol = org.jetbrains.kotlin.ir.symbols.impl.IrSimpleFunctionSymbolImpl(), isTailrec = false, isSuspend = false, isOperator = false, isInfix = false,
            )
            lambda.parent = f.function
            val element = (f.scope.type as IrSimpleType).arguments.single().let { (it as? IrTypeProjection)?.type } ?: b.anyNType
            val v = b.irFactory.buildValueParameter(IrValueParameterBuilder().also {
                it.startOffset = s; it.endOffset = s; it.name = Name.identifier("v"); it.type = element; it.kind = IrParameterKind.Regular
            }, lambda)
            lambda.parameters = listOf(v)
            fun set(value: IrExpression) = IrSetValueImpl(s, s, b.unitType, f.away.symbol, value, null)
            fun read(p: IrValueSymbol, t: IrType) = IrGetValueImpl(s, s, t, p, null)
            val pushed = push(read(f.scope.symbol, f.scope.type), element, read(v.symbol, element), f.scope)
            lambda.body = b.irFactory.createBlockBody(s, s).also { body ->
                body.statements += listOf(set(kit.bool(true, f.scope)), set(not(pushed, f.scope)), IrReturnImpl(s, s, b.nothingType, lambda.symbol, not(kit.read(f.away, f.scope), f.scope)))
            }
            return IrFunctionExpressionImpl(s, s, b.functionN(1).typeWith(element, b.booleanType), lambda, IrStatementOrigin.LAMBDA)
        }

        // ------------------------------------------------------------ the receiver

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            val f = frame ?: return expression
            if (expression.symbol != f.scope.symbol && expression.symbol !in f.aliases) return expression
            val s = expression.startOffset
            val e = expression.endOffset
            if (f.tries.isEmpty()) return IrGetValueImpl(s, e, f.scope.type, f.scope.symbol, null)
            f.guarded += f.tries
            return IrGetValueImpl(s, e, f.scope.type, f.emit.symbol, null)
        }

        /** The body of the stdlib's `use` around the code being rewritten. */
        private var use: IrFunction? = null

        /** The outermost inlined call around the code being rewritten: where its problems are reported. Null in the code of the function, also in a lambda that is written at such a call. */
        private var site: IrElement? = null

        private fun siteOf(e: IrContainerExpression): IrElement? {
            val s = site
            if (e is IrReturnableBlock) return s ?: e
            val lambda = e is IrInlinedFunctionBlock && e.inlinedFunctionSymbol == null
            if (s != null && lambda && e.inlinedFunctionFileEntry === file.fileEntry && e.inlinedFunctionStartOffset >= s.startOffset && e.inlinedFunctionEndOffset <= s.endOffset) return null
            return s
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            if (frame == null) return super.visitContainerExpression(expression)
            val inlined = (expression as? IrInlinedFunctionBlock)?.inlinedFunctionSymbol?.owner
            val outer = use
            if (inlined != null) use = inlined.takeIf { it.kotlinFqName.asString() == "kotlin.use" }
            val outerSite = site
            site = siteOf(expression)
            try { statements(expression.statements, value = true) } finally { use = outer; site = outerSite }
            return expression
        }

        override fun visitTry(aTry: IrTry): IrExpression {
            val f = frame ?: return super.visitTry(aTry)
            val guard = aTry.catches.isNotEmpty() && use == null
            use = null
            if (guard) f.tries += aTry
            try { aTry.tryResult = aTry.tryResult.transform(this, null) } finally { if (guard) f.tries.removeAt(f.tries.lastIndex) }
            for (c in aTry.catches) c.result = c.result.transform(this, null)
            val outer = f.inFinally
            f.inFinally = true
            try { aTry.finallyExpression = aTry.finallyExpression?.transform(this, null) } finally { f.inFinally = outer }
            return aTry
        }

        // ------------------------------------------------------------ the calls that give control to the consumer

        /** A call that gives control to the consumer: [call] returns a `Boolean` (true: go on) or, with a [value] type, the pair of it. */
        private class Stopping(val call: IrExpression, val value: IrType?, val nothing: Boolean)

        /** [c] (its children not rewritten yet) as such a call, or null. */
        private fun stopping(c: IrCall): Stopping? {
            val callee = c.symbol.owner
            val member = (callee.parent as? IrClass)?.kotlinFqName?.asString()
            when {
                member == SCOPE && callee.name.asString() == "yield" -> {
                    c.transformChildrenVoid(this)
                    val scope = c.arguments[0]!!
                    val element = ((scope.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: b.anyNType
                    return Stopping(push(scope, element, c.arguments[1]!!, c), null, false).also { inFinally(c) }
                }
                c.symbol in helpers -> {
                    c.transformChildrenVoid(this)
                    val value = if (helpers[c.symbol] == Result.VALUE) c.type else null
                    val nothing = value == null && c.type.isNothing()
                    c.type = types.returned(c.type, helpers.getValue(c.symbol))
                    return Stopping(c, value, nothing).also { inFinally(c) }
                }
                member != null && member.startsWith("kotlin.coroutines.SuspendFunction") && callee.name.asString() == "invoke" -> {
                    val function = c.arguments[0]?.type as? IrSimpleType ?: return null
                    val n = function.arguments.size - 1
                    if (function.classFqName?.asString() != "kotlin.Function$n" || !isScope((function.arguments.firstOrNull() as? IrTypeProjection)?.type)) return null
                    c.transformChildrenVoid(this)
                    val returned = (function.arguments[n] as IrTypeProjection).type
                    val call = IrCallImpl(c.startOffset, c.endOffset, returned, invoke(n), 0, c.origin, null)
                    for (i in c.arguments.indices) call.arguments[i] = c.arguments[i]
                    val value = if (returned.classOrNull == types.pair.symbol) c.type else null
                    return Stopping(call, value, value == null && c.type.isNothing()).also { inFinally(c) }
                }
                else -> return null
            }
        }

        private fun invoke(n: Int): IrSimpleFunctionSymbol = b.functionN(n).declarations.filterIsInstance<IrSimpleFunction>().first { it.name.asString() == "invoke" }.symbol

        private fun inFinally(at: IrElement) {
            if (frame?.inFinally != true) return
            val place = site ?: at
            if (reported.add(place.startOffset)) report(place, "a `yield` in a `finally` of a sequence: the block also runs when the consumer has stopped, and nothing may be yielded then (yield after the `try`)")
        }

        /** The offsets of the diagnostics so far: `yieldAll` and an inlined function are one place. */
        private val reported = HashSet<Int>()

        override fun visitCall(expression: IrCall): IrExpression {
            if (isSequence(expression)) {
                expression.transformChildrenVoid(this)
                val block = expression.arguments.single()
                if ((block as? IrFunctionExpression)?.function?.symbol?.let { helpers[it] } == Result.NONE) return expression
                return call("seqOfBlock", expression.type, expression, expression.typeArguments.single()!!, block!!)
            }
            val f = frame
            val s = stopping(expression) ?: return super.visitCall(expression)
            if (f == null) return s.call // the frontend lets no other function call it
            return checked(f, s, used = true)
        }

        /** [s] and the exit behind it, as an expression of the type the call had. */
        private fun checked(f: Frame, s: Stopping, used: Boolean): IrExpression {
            val at = s.call
            if (s.nothing) return IrBlockImpl(at.startOffset, at.endOffset, b.nothingType, null, listOf(discarded(at), stop(f, at)))
            if (s.value == null) {
                // P-807: nothing but the end of the function is behind a tail call, which stays one so: `return down(n - 1)`
                if (at is IrCall && at.isTailCall == true && at.symbol == f.function.symbol && f.result == Result.GO_ON) return giveBack(f, at, at)
                val exit = exit(f, at, at)
                return IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, if (used) listOf(exit, IrGetObjectValueImpl(at.startOffset, at.endOffset, b.unitType, b.unitClass)) else listOf(exit))
            }
            val value = if (used) temporary(f, at, s.value) else null
            val list = parts(f, s, value)
            return IrBlockImpl(at.startOffset, at.endOffset, if (value == null) b.unitType else s.value, null, list + listOfNotNull(value?.let { kit.read(it, at) }))
        }

        /** The statements of a call with a result, `value, goOn := call` and `if (!goOn) return`: the shape of `val (value, goOn) = call` that GoMultiResultLowering reads. */
        private fun parts(f: Frame, s: Stopping, value: IrVariable?): List<IrStatement> {
            val at = s.call
            val result = temporary(f, at, at.type)
            fun component(k: Int, type: IrType): IrExpression {
                val c = types.pair.declarations.filterIsInstance<IrSimpleFunction>().first { it.name.asString() == "component$k" }
                val read = IrCallImpl(at.startOffset, at.endOffset, type, c.symbol, 0, IrStatementOrigin.COMPONENT_N.withIndex(k), null)
                read.arguments[0] = kit.read(result, at)
                return read
            }
            value?.initializer = component(1, s.value!!)
            val goOn = temporary(f, component(2, b.booleanType), b.booleanType)
            for (v in listOfNotNull(result, value, goOn)) v.isMultiResult = true
            return listOfNotNull(result, value, goOn, exit(f, kit.read(goOn, at), at))
        }

        /** The statements of a block, the last one its [value]. `val n = header("x")`: the variable is the component itself (`n, _t1 := ...`). */
        private fun statements(statements: MutableList<IrStatement>, value: Boolean) {
            val f = frame ?: return
            var i = 0
            while (i < statements.size) {
                val v = statements[i] as? IrVariable
                val c = v?.initializer as? IrCall
                if (c != null && c.symbol in helpers && helpers[c.symbol] == Result.VALUE && c.type == v.type) {
                    val parts = parts(f, stopping(c)!!, v)
                    statements.removeAt(i)
                    statements.addAll(i, parts)
                    i += parts.size
                } else {
                    val s = statements[i]
                    val end = if (s is IrCall && (!value || i < statements.lastIndex)) stopping(s) else null
                    if (end?.value != null) {
                        val parts = parts(f, end, null)
                        statements.removeAt(i)
                        statements.addAll(i, parts)
                        i += parts.size
                        continue
                    }
                    statements[i] = if (end != null) checked(f, end, used = false) else s.transform(this, null) as IrStatement
                    i++
                }
            }
        }

        private fun temporary(f: Frame, e: IrExpression, type: IrType): IrVariable =
            buildVariable(f.function, e.startOffset, e.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), type, isVar = false).also { it.initializer = e }

        private fun exit(f: Frame, goOn: IrExpression, at: IrElement): IrExpression =
            IrWhenImpl(at.startOffset, at.endOffset, b.unitType, IrStatementOrigin.IF).also { it.branches += IrBranchImpl(at.startOffset, at.endOffset, not(goOn, at), stop(f, at)) }

        /** The `return` of [f] when the consumer has stopped. */
        private fun stop(f: Frame, at: IrElement): IrExpression = when (f.result) {
            Result.NONE -> IrReturnImpl(at.startOffset, at.endOffset, b.nothingType, f.function.symbol, IrGetObjectValueImpl(at.startOffset, at.endOffset, b.unitType, b.unitClass))
            Result.GO_ON -> giveBack(f, kit.bool(false, at), at)
            Result.VALUE -> {
                val r = ((f.function.returnType as IrSimpleType).arguments[0] as IrTypeProjection).type
                giveBack(f, pairOf(f, call("noValue", r, at, r), false, at), at)
            }
        }

        private fun giveBack(f: Frame, value: IrExpression, at: IrElement) = IrReturnImpl(at.startOffset, at.endOffset, b.nothingType, f.function.symbol, value)

        private fun pairOf(f: Frame, value: IrExpression, goOn: Boolean, at: IrElement): IrExpression {
            val type = f.function.returnType as IrSimpleType
            val c = IrConstructorCallImpl.fromSymbolOwner(at.startOffset, at.endOffset, type, types.pair.constructors.first().symbol)
            for ((i, a) in type.arguments.withIndex()) c.typeArguments[i] = (a as IrTypeProjection).type
            c.arguments[0] = value
            c.arguments[1] = kit.bool(goOn, at)
            return c
        }

        // ------------------------------------------------------------ the ends of the body, results that nothing uses

        override fun visitReturn(expression: IrReturn): IrExpression {
            val f = frame?.takeIf { it.function.symbol == expression.returnTargetSymbol && it.result != Result.NONE } ?: return super.visitReturn(expression)
            val value = expression.value
            // `return walk(n)`: its result is the function's own
            (dropped(value) as? IrCall)?.let(::stopping)?.let { s ->
                if (!s.nothing && (s.value == null) == (f.result == Result.GO_ON) && s.call.type == f.function.returnType) { expression.value = s.call; return expression }
                return returned(f, expression, if (s.nothing) checked(f, s, used = false) else checked(f, s, used = f.result == Result.VALUE))
            }
            return returned(f, expression, value.transform(this, null))
        }

        /** `return` of [value], a `Unit`, a `Nothing` or the result of the function as it was written. */
        private fun returned(f: Frame, at: IrReturn, value: IrExpression): IrExpression {
            if (value.type.isNothing()) return value
            if (f.result == Result.VALUE) { at.value = pairOf(f, value, true, at); return at }
            at.value = kit.bool(true, at)
            if (value is IrGetObjectValue) return at
            return IrBlockImpl(at.startOffset, at.endOffset, b.nothingType, null, listOf(value, at))
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            val f = frame
            if (f != null && expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) (expression.argument as? IrCall)?.let(::stopping)?.let { return checked(f, it, used = false) }
            return super.visitTypeOperator(expression)
        }

        /** A call that ends the body needs no exit behind it. */
        override fun visitBlockBody(body: IrBlockBody): IrBody {
            val f = frame?.takeIf { it.function.body === body } ?: return super.visitBlockBody(body)
            val last = body.statements.removeLastOrNull() ?: return body
            statements(body.statements, value = false)
            val e = if (last is IrReturn && last.returnTargetSymbol == f.function.symbol && f.result == Result.NONE) last.value else last as? IrExpression
            val end = if (f.result != Result.VALUE) (e?.let(::dropped) as? IrCall)?.let(::stopping) else null
            body.statements += when {
                end == null -> last.transform(this, null) as IrStatement
                f.result == Result.NONE -> discarded(end.call)
                end.value == null && !end.nothing -> giveBack(f, end.call, end.call)
                else -> checked(f, end, used = false)
            }
            return body
        }

        private fun dropped(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) e.argument else e

        // ------------------------------------------------------------ small builders

        private fun discarded(e: IrExpression) = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, b.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, b.unitType, e)

        private fun not(e: IrExpression, at: IrElement): IrExpression =
            IrCallImpl(at.startOffset, at.endOffset, b.booleanType, b.booleanNotSymbol, 0, IrStatementOrigin.EXCL, null).also { it.arguments[0] = e }

        private fun push(scope: IrExpression, element: IrType, value: IrExpression, at: IrElement): IrExpression = call("push", b.booleanType, at, element, scope, value)

        private fun call(name: String, type: IrType, at: IrElement, typeArgument: IrType, vararg args: IrExpression): IrExpression =
            IrCallImpl(at.startOffset, at.endOffset, type, internals.getValue(name).symbol, 1, null, null).also { c ->
                c.typeArguments[0] = typeArgument
                for ((i, a) in args.withIndex()) c.arguments[i] = a
            }

        private fun report(at: IrElement, message: String) {
            val entry = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(at.startOffset) + 1, entry.getColumnNumber(at.startOffset) + 1, "unsupported: $message"))
        }
    }

    companion object {
        const val SCOPE = "kotlin.sequences.SequenceScope"

        fun isScope(type: IrType?): Boolean = (type as? IrSimpleType)?.classFqName?.asString() == SCOPE

        /** The element and the result of Go's `yield`, `func(T) bool`, when [type] is a `SequenceScope<T>`: the parts of its function type. */
        fun scopeParts(type: IrType): List<IrType>? {
            if (!isScope(type)) return null
            val element = ((type as IrSimpleType).arguments.singleOrNull() as? IrTypeProjection)?.type ?: return null
            return listOf(element, (type.classOrNull?.owner ?: return null).yieldResult ?: return null)
        }

        /** True for `gokotlin.internal.push`, the `yield` of a block after this pass. */
        fun isPush(f: IrFunction): Boolean = f.name.asString() == "push" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "gokotlin.internal"

        /** The parameter of the suspend function [f] that is its `SequenceScope`: its receiver, or the first parameter of a lambda. */
        private fun scopeOf(f: IrSimpleFunction): IrValueParameter? =
            f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver && isScope(it.type) }
                ?: f.parameters.firstOrNull()?.takeIf { f.origin == IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA && isScope(it.type) }

        /** A call of `kotlin.sequences.sequence`. */
        private fun isSequence(c: IrCall): Boolean {
            val callee = c.symbol.owner
            return callee.name.asString() == "sequence" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.sequences"
        }

        /** The `val`s in the body of [f] that hold its receiver [scope]. */
        private fun aliasesOf(f: IrFunction, scope: IrValueParameter): Set<IrValueSymbol> {
            val out = HashSet<IrValueSymbol>()
            f.body?.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitVariable(declaration: IrVariable) {
                    var e = declaration.initializer
                    while (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) e = e.argument
                    val s = (e as? IrGetValue)?.symbol
                    if (!declaration.isVar && s != null && isScope(declaration.type) && (s == scope.symbol || s in out)) out += declaration.symbol
                    super.visitVariable(declaration)
                }
            })
            return out
        }

        /** [cannotComplete] before ReturnableBlocks: an inlined block goes on behind a `return` of its own. */
        private fun ends(e: IrExpression): Boolean = when (e) {
            is IrReturn -> true
            is IrReturnableBlock -> !returnsTo(e) && e.statements.any { it is IrExpression && ends(it) }
            is IrContainerExpression -> e.statements.any { it is IrExpression && ends(it) }
            is IrWhen -> e.branches.lastOrNull()?.let { it is IrElseBranch || (it.condition as? IrConst)?.value == true } == true && e.branches.all { ends(it.result) }
            is IrTry -> e.finallyExpression?.let(::ends) == true || ends(e.tryResult) && e.catches.all { ends(it.result) }
            is IrTypeOperatorCall -> ends(e.argument)
            else -> cannotComplete(e)
        }

        private fun returnsTo(b: IrReturnableBlock): Boolean {
            var found = false
            b.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == b.symbol) found = true else super.visitReturn(expression) }
            })
            return found
        }

        /** Every name that a declaration in [e] has, and that a value read in it has (a captured one is declared around it). */
        private fun namesIn(e: IrElement): Set<String> {
            val out = HashSet<String>()
            e.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (element is IrDeclarationWithName) out += element.name.asString()
                    element.acceptChildrenVoid(this)
                }
            })
            return out
        }
    }
}
