package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.VariantDemand
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBreak
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContinue
import org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrThrow
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-710: Kotlin's `flow { }` remembers when `emit` has thrown and refuses every later element (`Flow exception transparency is violated`). It can only come to that when the body
 * catches the exception, or leaves a `finally` by a jump or another `emit`, and emits again. This pass finds the bodies in which that is possible and wraps them alone:
 *
 *     flow { try { emit(1) } catch (e: Exception) { }; emit(2) }   ->   rt.NewFlow(rt.CheckedEmit(func(ctx, this) { ... }))
 *
 * Every other body (one without a `catch`, with a `finally` that only cleans up, with `use { }`, with one `try` around everything and no `emit` in the `catch`) has the Go it had, and
 * its `emit` costs what it did: remembering an exception takes a `defer` for every element.
 *
 * [Walk] follows the body in the order of execution and knows at each place whether an `emit` may have failed before. It looks into the functions of the program that get the collector
 * or a lambda that emits ([Summary]), also into those that `override` them, and into local functions. It runs after the inliner, so `runCatching { emit(x) }`, `transform { }` and the inline
 * functions of the program are their bodies. Where a body gives the collector to a function value ([Summaries.values]) or to an object ([KeptCollectors]), it is asked what the program does
 * with such a collector anywhere. A function of a library header counts by the record of its header ([Summaries.records]). Not seen: the body of a flow of a library that calls a function
 * value of the program.
 */
class CheckedEmitLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val files = module.files.filter { !UserCode.isLibrary(it) }
        val summaries = Summaries(files, ctx)
        val roots = Roots()
        for (f in files) f.acceptChildrenVoid(roots)
        for (f in files) summaries.records(f).let { if (it.isNotEmpty()) ctx.catchingFunctions[f] = it }
        summaries.readValues(roots.values)
        val checked: Set<IrExpression> = roots.found.filterTo(HashSet()) { summaries.needsCheck(it) } // lookups only
        if (checked.isEmpty()) return
        val wrapper = module.files.filter { it.packageFqName.asString() == FLOW_PACKAGE }.flatMap { it.declarations }.filterIsInstance<IrSimpleFunction>().single { it.name.asString() == "checkedEmit" }
        for (f in files) f.transformChildrenVoid(object : IrElementTransformerVoid() {
            override fun visitFunctionExpression(expression: IrFunctionExpression): IrExpression {
                expression.transformChildrenVoid(this)
                return if (expression in checked) wrapped(expression) else expression
            }
            private fun wrapped(e: IrExpression): IrExpression {
                val element = (e.type as IrSimpleType).arguments.first().typeOrNull?.let { (it as IrSimpleType).arguments.single().typeOrNull } ?: return e
                return IrCallImpl.fromSymbolOwner(e.startOffset, e.endOffset, e.type, wrapper.symbol).also { it.typeArguments[0] = element; it.arguments[0] = e }
            }
        })
    }

    /** The lambdas with a `FlowCollector` as the receiver: the bodies of flows (a reference to a suspend function is no value in this dialect). */
    private class Roots : IrVisitorVoid() {
        val found = ArrayList<IrFunctionExpression>()
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        /** The lambdas that get a collector or a suspend function and are not written at a call of `flow`. */
        val values = ArrayList<IrFunctionExpression>()
        private val ofFlow = HashSet<IrElement>() // lookups only

        override fun visitCall(expression: IrCall) {
            if (expression.symbol.owner.kotlinFqName.asString() == "$FLOW_PACKAGE.flow") expression.arguments.forEach { if (it != null) ofFlow += it }
            super.visitCall(expression)
        }

        override fun visitFunctionExpression(expression: IrFunctionExpression) {
            if (isBody(expression.type)) found += expression
            if (expression.function.isSuspend && expression !in ofFlow && expression.function.parameters.any { isCollector(it.type) || isSuspendFunction(it.type) }) values += expression
            super.visitFunctionExpression(expression)
        }

        /** `suspend FlowCollector<T>.() -> Unit`, the parameter of `flow`. */
        private fun isBody(t: IrType): Boolean = (t as? IrSimpleType)?.let { it.classFqName?.asString() in BODY_TYPES && it.arguments.size == 2 && isCollector(it.arguments[0].typeOrNull) } == true
    }

    /** What a function does with the parameters through which it may emit. */
    data class Summary(
        /** It may emit. */
        val emits: Boolean = false,
        /** It may emit after an exception of `emit`. */
        val again: Boolean = false,
        /** It may return although `emit` has thrown. */
        val swallows: Boolean = false,
    ) {
        fun or(o: Summary) = Summary(emits || o.emits, again || o.again, swallows || o.swallows)
    }

    /** The [Summary] of each function that a body calls, by the indices of the parameters that emit. */
    class Summaries(private val files: List<IrFile>, ctx: GoktContext) {
        private val known = LinkedHashMap<Pair<IrSimpleFunctionSymbol, Set<Int>>, Summary>()
        private var changed = false

        /** The functions whose summary is being made, and whether one of them was asked for meanwhile (a function that calls itself). */
        private val open = HashSet<Pair<IrSimpleFunctionSymbol, Set<Int>>>()
        private var cyclic = false

        /** What the library headers and the other selections of the program record. */
        private val recorded = (ctx.variantDemand?.catchingFunctions.orEmpty() + files.flatMap { HeaderDeclarations.effects(it) }).toSet()

        /** By a function: the functions with a body that override it, directly or not. */
        private val overriding: Map<IrSimpleFunctionSymbol, List<IrSimpleFunction>> by lazy(LazyThreadSafetyMode.NONE) {
            val out = HashMap<IrSimpleFunctionSymbol, MutableList<IrSimpleFunction>>() // lookups only
            for (file in files) file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                    if (declaration.body != null) {
                        val seen = HashSet<IrSimpleFunctionSymbol>()
                        fun up(o: IrSimpleFunctionSymbol) { if (seen.add(o)) { out.getOrPut(o) { ArrayList() } += declaration; o.owner.overriddenSymbols.forEach(::up) } }
                        declaration.overriddenSymbols.forEach(::up)
                    }
                    super.visitSimpleFunction(declaration)
                }
            })
            out
        }

        /** What the lambdas of the program that are no body of `flow { }` do with a collector or a suspend function that they get: any of them may be the function value that a body calls. */
        var values = Summary()
            private set

        fun readValues(lambdas: List<IrFunctionExpression>) {
            values = if (RECORD + VALUES in recorded) Summary(emits = true, again = true, swallows = true) else ofValues(lambdas)
            known.clear() // made without the values
        }

        private fun ofValues(lambdas: List<IrFunctionExpression>): Summary {
            var s = Summary()
            for (l in lambdas) {
                val given = l.function.parameters.filterTo(ArrayList()) { isCollector(it.type) || isSuspendFunction(it.type) }.mapTo(HashSet<IrValueSymbol>()) { it.symbol }
                s = s.or(settled { Walk(this, given).let { w -> val failed = w.function(l.function); Summary(w.emits, w.again, failed) } })
            }
            return s
        }

        private val kept = KeptCollectors(files, recorded)

        /** Whether a `try` of the program, or of a library, is around an `emit` of a collector that an object keeps. */
        val keptCatches: Boolean by lazy(LazyThreadSafetyMode.NONE) { RECORD + KEPT in recorded || files.any(kept::catches) }

        /** Whether the body [root] of a flow may emit after an exception of `emit`. */
        fun needsCheck(root: IrFunctionExpression): Boolean = settled { Walk(this, setOf(root.function.parameters.first().symbol)).also { it.function(root.function) }.again }

        /** The result of [ask] when no summary that it used changes any more: a function that calls itself is asked again with what is known of it. Ends: a summary only grows, by three bits. */
        private fun <R> settled(ask: () -> R): R {
            while (true) {
                changed = false
                cyclic = false
                val r = ask()
                if (!cyclic) return r
                for ((key, old) in known.toList()) store(key, old.or(compute(key.first, key.second)))
                if (!changed) return r
            }
        }

        private fun store(key: Pair<IrSimpleFunctionSymbol, Set<Int>>, s: Summary) { if (known.put(key, s) != s) changed = true }

        fun of(f: IrSimpleFunctionSymbol, emitting: Set<Int>): Summary {
            val key = f to emitting
            if (key in open) cyclic = true
            known[key]?.let { return it }
            store(key, Summary())
            open += key
            return compute(f, emitting).also { store(key, it); open -= key }
        }

        private fun compute(f: IrSimpleFunctionSymbol, emitting: Set<Int>): Summary {
            var s = if (f.owner.body != null) ofBody(f.owner, emitting) else recordedOf(f.owner, emitting)
            for (o in overriding[f].orEmpty()) s = s.or(ofBody(o, emitting))
            return s
        }

        private fun ofBody(f: IrSimpleFunction, emitting: Set<Int>): Summary {
            val w = Walk(this, emitting.mapNotNullTo(HashSet()) { f.parameters.getOrNull(it)?.symbol })
            val failed = w.function(f)
            return Summary(w.emits, w.again, failed)
        }

        private fun recordedOf(f: IrSimpleFunction, emitting: Set<Int>): Summary {
            val name = VariantDemand.function(f)
            val s = Summary(emits = true, again = emitting.any { "$RECORD$name#$it:again" in recorded }, swallows = emitting.any { "$RECORD$name#$it:swallows" in recorded })
            // it may give the collector to a function value of the program
            return if (f.parameters.any { p -> isSuspendFunction(p.type) && (p.type as IrSimpleType).arguments.any { isCollector(it.typeOrNull) } }) s.or(values) else s
        }

        /**
         * What the header of the library file [file], and the compiles of the other selections of `@file:GoBuild` files, have to know of its functions
         * (`flow.catches=<function>#<parameter>:swallows`); empty for a file without such a function. Made before [readValues]: a record is about the file alone, and the program that
         * reads it adds its own function values.
         */
        fun records(file: IrFile): List<String> {
            val functions = ArrayList<IrSimpleFunction>()
            file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                // what a header can have: no local function
                override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                    if (declaration.isSuspend && !declaration.isInline && declaration.body != null && !DescriptorVisibilities.isPrivate(declaration.visibility)) functions += declaration
                }
            })
            val keeping = functions.filter { it.symbol in kept.emitters }.map { EMITS + VariantDemand.function(it) } + listOfNotNull(
                (RECORD + KEPT).takeIf { kept.catches(file) }, (RECORD + VALUES).takeIf { ofValues(Roots().also { file.acceptChildrenVoid(it) }.values).let { it.again || it.swallows } },
            )
            return (keeping + functions.flatMap { f ->
                f.parameters.withIndex().filter { (_, p) -> isCollector(p.type) || isFunction(p.type) }.flatMap { (i, _) ->
                    val s = settled { of(f.symbol, setOf(i)) }
                    val name = RECORD + VariantDemand.function(f) + "#" + i
                    listOfNotNull("$name:again".takeIf { s.again }, "$name:swallows".takeIf { s.swallows })
                }
            }).sorted()
        }
    }

    /** The collectors, and the suspend functions, that objects keep: in a property, or as a captured variable of an anonymous object. A flow body that makes such an object is not followed into it. */
    private class KeptCollectors(private val files: List<IrFile>, private val recorded: Set<String>) {
        private val inLibraries = recorded.any { it.startsWith(EMITS) }

        /** The functions that use such a collector, directly or by a call, with the functions that they override. */
        val emitters: Set<IrSimpleFunctionSymbol> by lazy(LazyThreadSafetyMode.NONE) {
            val out = HashSet<IrSimpleFunctionSymbol>() // lookups only
            val callers = HashMap<IrSimpleFunctionSymbol, MutableList<IrSimpleFunctionSymbol>>()
            fun add(f: IrSimpleFunctionSymbol) { if (out.add(f)) { callers[f]?.forEach(::add); f.owner.overriddenSymbols.forEach(::add) } }
            val using = ArrayList<IrSimpleFunctionSymbol>()
            for (file in files) file.acceptChildrenVoid(object : Uses() {
                override fun uses(by: IrSimpleFunction) { using += by.symbol }
                override fun calls(callee: IrSimpleFunctionSymbol, by: IrSimpleFunction?) { if (by != null) callers.getOrPut(callee) { ArrayList() } += by.symbol }
            })
            for (f in using) add(f)
            for (f in callers.keys.toList()) if (recordedEmitter(f)) add(f)
            out
        }

        private fun recordedEmitter(f: IrSimpleFunctionSymbol): Boolean = inLibraries && f.owner.body == null && EMITS + VariantDemand.function(f.owner) in recorded

        /** Whether a `try` in [file] is around the use of such a collector. */
        fun catches(file: IrFile): Boolean {
            if (emitters.isEmpty()) return false
            var found = false
            file.acceptChildrenVoid(object : Uses() {
                override fun uses(by: IrSimpleFunction) { if (tries > 0) found = true }
                override fun calls(callee: IrSimpleFunctionSymbol, by: IrSimpleFunction?) { if (tries > 0 && callee in emitters) found = true }
            })
            return found
        }

        /** Finds the uses in the functions that have a name; what a lambda does counts for the function around it. */
        private abstract class Uses : IrVisitorVoid() {
            var tries = 0
            private var function: IrSimpleFunction? = null

            abstract fun uses(by: IrSimpleFunction)
            abstract fun calls(callee: IrSimpleFunctionSymbol, by: IrSimpleFunction?)

            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitTry(aTry: IrTry) { tries++; super.visitTry(aTry); tries-- }

            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.origin == IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA || declaration.correspondingPropertySymbol != null) return super.visitSimpleFunction(declaration)
                val (outer, outerTries) = function to tries
                function = declaration
                tries = 0
                super.visitSimpleFunction(declaration)
                function = outer
                tries = outerTries
            }

            override fun visitGetField(expression: IrGetField) { if (emitting(expression.type)) use(); super.visitGetField(expression) }

            override fun visitCall(expression: IrCall) {
                if (expression.symbol.owner.correspondingPropertySymbol != null && emitting(expression.type)) use() else calls(expression.symbol, function)
                super.visitCall(expression)
            }

            override fun visitGetValue(expression: IrGetValue) { if (emitting(expression.type) && captured(expression.symbol)) use() }

            private fun use() { function?.let(::uses) }

            private fun emitting(t: IrType) = isCollector(t) || isSuspendFunction(t)

            /** Whether [v] belongs to code around the class of the function being visited. */
            private fun captured(v: IrValueSymbol): Boolean {
                val f = function ?: return false
                return f.parent is IrClass && generateSequence(v.owner.parent) { (it as? IrDeclaration)?.parent }.none { it === f }
            }
        }
    }

    /**
     * Walks code in the order in which it runs. [state] says which ways lead to the place: one on which no `emit` has failed ([CLEAN]), one on which one has ([FAILED]), or none (0) after a
     * `throw` or a jump. [emitting] are the values through which the code emits: the collector, a function value that emits.
     */
    private class Walk(private val summaries: Summaries, emitting: Set<IrValueSymbol>) : IrVisitorVoid() {
        private val emitting = HashSet(emitting) // lookups only

        /** The lambda that a local value holds. Lookups only. */
        private val lambdas = HashMap<IrValueSymbol, IrFunction>()

        /** The local functions being walked: a call of one of them in itself adds nothing. */
        private val active = HashSet<IrFunction>()

        /** The states with which jumps leave to a loop's end, a loop's next round, the end of a function or of an inlined one. Lookups only. */
        private val breaks = HashMap<Any, Int>()
        private val nexts = HashMap<Any, Int>()

        /** An `emit` was seen. */
        var emits = false
            private set

        /** An `emit` was seen where another may have failed. */
        var again = false
            private set

        /** The states of the places in the `try` or `catch` being walked, with that of a failed `emit` in it. */
        private var seen = 0
        private var state = CLEAN
            set(value) { field = value; seen = seen or value }

        /** Walks the body of [f]; true when it may return after a failed `emit`. */
        fun function(f: IrFunction): Boolean { lambda(f, CLEAN); return state and FAILED != 0 }

        /** Walks the body of [f] from [start]; [state] is then that of its returns. */
        private fun lambda(f: IrFunction, start: Int) {
            if (!active.add(f)) return
            state = start
            f.body?.acceptVoid(this)
            state = state or (breaks.remove(f.symbol) ?: 0)
            active -= f
        }

        private fun emit() {
            emits = true
            if (state and FAILED != 0) again = true
            if (state != 0) seen = seen or FAILED
        }

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in emitting) handOver() }

        /** The collector goes somewhere that is not followed (an object keeps it): it may emit there, and catch, if anything in the program does so with a kept collector. */
        private fun handOver() {
            emit()
            if (summaries.keptCatches) { again = true; state = state or FAILED }
        }

        override fun visitVariable(declaration: IrVariable) {
            val value = declaration.initializer?.let(::uncast)
            when {
                value is IrGetValue && value.symbol in emitting -> { emitting += declaration.symbol; lambdas[value.symbol]?.let { lambdas[declaration.symbol] = it } }
                value is IrFunctionExpression && !declaration.isVar && emitsIn(value.function) -> { emitting += declaration.symbol; lambdas[declaration.symbol] = value.function }
                else -> super.visitVariable(declaration)
            }
        }

        override fun visitSetValue(expression: IrSetValue) {
            super.visitSetValue(expression)
            uncast(expression.value).let { v -> if (v is IrGetValue && v.symbol in emitting || v is IrFunctionExpression && emitsIn(v.function)) emitting += expression.symbol }
        }

        // a declaration runs nothing; a local function is walked where it is called
        override fun visitSimpleFunction(declaration: IrSimpleFunction) {}

        /** An object that has the collector: its members may run at any time. */
        override fun visitClass(declaration: IrClass) {
            if (declaration.declarations.any { it is IrSimpleFunction && emitsIn(it) }) handOver()
            for (d in declaration.declarations) if (d is IrSimpleFunction && emitsIn(d)) repeated { val s = state; lambda(d, s); state = state or s } else if (d !is IrSimpleFunction) d.acceptVoid(this)
        }

        /** A lambda that something else gets: it may run any number of times. */
        override fun visitFunctionExpression(expression: IrFunctionExpression) { if (emitsIn(expression.function)) anyTimes(expression.function) }

        private fun anyTimes(f: IrFunction) = repeated { val s = state; lambda(f, s); state = state or s }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            val callee = expression.symbol.owner
            val passed = LinkedHashSet<Int>()
            val called = ArrayList<IrFunction>() // the lambdas that the callee gets
            for ((i, a) in expression.arguments.withIndex()) {
                val v = a?.let(::uncast) ?: continue
                when {
                    v is IrGetValue && v.symbol in emitting -> { passed += i; lambdas[v.symbol]?.let { called += it } }
                    v is IrFunctionExpression && emitsIn(v.function) -> { passed += i; called += v.function }
                    else -> a.acceptVoid(this)
                }
            }
            val local = callee is IrSimpleFunction && callee.parent !is IrFile && callee.parent !is IrClass && callee.body != null
            when {
                callee is IrSimpleFunction && passed.isNotEmpty() -> call(callee, passed, called)
                passed.isNotEmpty() -> handOver() // a constructor
            }
            // a local function has the collector of the function around it
            if (local && emitsIn(callee)) lambda(callee, state)
            if (expression.type.isNothing()) state = 0
        }

        private fun call(callee: IrSimpleFunction, passed: Set<Int>, called: List<IrFunction>) {
            val fq = callee.kotlinFqName.asString()
            when {
                fq == "$FLOW_PACKAGE.FlowCollector.emit" -> return emit()
                callee.name.asString() == "invoke" && 0 in passed && called.isEmpty() -> return emit()
                callee.name.asString() == "invoke" && 0 in passed -> { for (f in called) lambda(f, state); return }
                callee.name.asString() == "invoke" && callee.fileOrNull?.let(UserCode::isUser) != true -> {
                    // a function value that is not known: it may do what any of the program does
                    for (f in called) anyTimes(f)
                    emit()
                    if (summaries.values.again) again = true
                    if (summaries.values.swallows) state = state or FAILED
                    return
                }
                UserCode.isLibrary(callee) -> {
                    val before = emits
                    emits = false
                    for (f in called) anyTimes(f)
                    if (called.isEmpty()) handOver()
                    if (emits && fq in CATCHING) state = state or FAILED
                    emits = emits || before
                    return
                }
            }
            val s = summaries.of(callee.symbol, passed)
            val before = emits
            emits = false
            // the lambdas run where the function calls them; the collector itself is used in the function
            for (f in called) anyTimes(f)
            if (s.emits && called.size < passed.size) emit()
            if (emits) {
                if (s.again) again = true
                if (s.swallows) state = state or FAILED
            }
            emits = emits || before
        }

        // ------------------------------------------------------------ control flow

        override fun visitThrow(expression: IrThrow) { super.visitThrow(expression); state = 0 }

        override fun visitReturn(expression: IrReturn) { super.visitReturn(expression); jump(breaks, expression.returnTargetSymbol) }

        override fun visitBreak(jump: IrBreak) = jump(breaks, jump.loop)

        override fun visitContinue(jump: IrContinue) = jump(nexts, jump.loop)

        private fun jump(to: MutableMap<Any, Int>, target: Any) { to[target] = (to[target] ?: 0) or state; state = 0 }

        override fun visitReturnableBlock(expression: IrReturnableBlock) { super.visitReturnableBlock(expression); state = state or (breaks.remove(expression.symbol) ?: 0) }

        override fun visitWhen(expression: IrWhen) {
            var out = 0
            var exhaustive = false
            for (b in expression.branches) {
                b.condition.acceptVoid(this)
                val here = state
                b.result.acceptVoid(this)
                out = out or state
                state = here
                if ((b.condition as? IrConst)?.value == true) { exhaustive = true; break }
            }
            state = if (exhaustive) out else out or state
        }

        override fun visitWhileLoop(loop: IrWhileLoop) = visitLoop(loop)
        override fun visitDoWhileLoop(loop: IrDoWhileLoop) = visitLoop(loop)

        override fun visitLoop(loop: IrLoop) {
            val atEnd = loop is IrDoWhileLoop
            var end = 0
            repeated {
                if (!atEnd) { loop.condition.acceptVoid(this); end = end or state }
                loop.body?.acceptVoid(this)
                state = state or (nexts.remove(loop) ?: 0)
                if (atEnd) { loop.condition.acceptVoid(this); end = end or state }
            }
            state = (if ((loop.condition as? IrConst)?.value == true) 0 else end) or (breaks.remove(loop) ?: 0)
        }

        /** Runs [round] until its end adds nothing to its start: twice at most, there are two bits. */
        private fun repeated(round: () -> Unit) {
            var start = state
            while (true) {
                round()
                val next = start or state
                if (next == start) break
                start = next
                state = next
            }
        }

        override fun visitTry(aTry: IrTry) {
            val outerSeen = seen
            seen = state
            aTry.tryResult.acceptVoid(this)
            var out = state
            // what a handler starts with: any place of the block, with the exception of an `emit` in it
            var thrown = seen
            if (aTry.catches.isNotEmpty()) {
                val caught = thrown
                for (c in aTry.catches) {
                    state = caught
                    c.result.acceptVoid(this)
                    out = out or state
                }
                thrown = seen
            }
            val finally = aTry.finallyExpression
            if (finally != null) {
                state = thrown or out
                finally.acceptVoid(this) // after an exception or a jump: it goes on after the block, unless the block itself jumps
                state = CLEAN
                finally.acceptVoid(this)
                // an `emit` that the block itself catches has failed for the jumps that pass through it too
                if (state and FAILED != 0) for (jumps in listOf(breaks, nexts)) jumps.replaceAll { _, s -> s or FAILED }
                state = out
                if (out != 0) finally.acceptVoid(this)
                out = state
            }
            seen = outerSeen or seen or thrown
            state = out
        }

        /** Whether the body of [f] mentions something that emits. */
        private fun emitsIn(f: IrFunction): Boolean {
            var found = false
            val asked = HashSet<IrFunction>()
            fun ask(g: IrFunction) {
                if (!asked.add(g)) return
                g.body?.acceptChildrenVoid(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) { if (!found) element.acceptChildrenVoid(this) }
                    override fun visitGetValue(expression: IrGetValue) { if (expression.symbol in emitting) found = true }
                    override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                        expression.symbol.owner.let { if (it is IrSimpleFunction && it.parent !is IrFile && it.parent !is IrClass) ask(it) }
                        super.visitFunctionAccess(expression)
                    }
                })
            }
            ask(f)
            return found
        }

        private fun uncast(e: IrExpression): IrExpression = if (e is IrTypeOperatorCall) uncast(e.argument) else e
    }

    companion object {
        private const val CLEAN = 1
        private const val FAILED = 2
        private const val FLOW_PACKAGE = "kotlinx.coroutines.flow"
        private const val RECORD = "flow.catches="
        private const val KEPT = "kept"
        private const val VALUES = "values"
        private const val EMITS = "flow.emits="
        private val BODY_TYPES = setOf("kotlin.coroutines.SuspendFunction1", "kotlin.reflect.KSuspendFunction1")

        /** The function of the library that gives a value for an exception of its lambda: `withTimeoutOrNull`, inlined. */
        private val CATCHING = setOf("kotlinx.coroutines.withTimeoutPair")

        private fun isCollector(t: IrType?): Boolean = when (val c = (t as? IrSimpleType)?.classifierOrNull?.owner) {
            is IrClass -> c.kotlinFqName.asString() == "$FLOW_PACKAGE.FlowCollector"
            is IrTypeParameter -> c.superTypes.any(::isCollector)
            else -> false
        }

        private fun isSuspendFunction(t: IrType): Boolean = t.classFqName?.asString()?.startsWith("kotlin.coroutines.SuspendFunction") == true

        private fun isFunction(t: IrType): Boolean = isSuspendFunction(t) || t.classFqName?.asString()?.startsWith("kotlin.Function") == true
    }
}

/** True for a function of the standard library or of a bound Go package. */
private fun UserCode.isLibrary(f: IrSimpleFunction): Boolean = f.fileOrNull?.let(::isUser) != true
