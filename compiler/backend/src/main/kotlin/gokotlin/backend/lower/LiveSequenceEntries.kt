package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import java.util.Collections
import java.util.IdentityHashMap
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrElseBranch
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementContainer
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionExpressionImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames

/**
 * P-847: the entries of a map that pass through a chain of calls, `m.asSequence().filter { .. }.map { e -> m[e.key] = 0; e.value }`, `m.entries.sortedBy { .. }.forEach { .. }`, or come
 * from an iterator in a `val`. Go's entry is a copy (ADR-0004), Kotlin's is live. Where a lambda of the chain, or the body of the `for` over it, writes the map, the reads of the value that may
 * follow ([MapWrites.staleReads]) are reads of the map, as [LiveMapEntries] makes them for the functions of the map itself; and an entry that leaves such a chain is made again with the value
 * it has then ([fresh]). Before every inliner: the functions of a `Sequence` are Go calls or inline functions of the stdlib, and here they are one form, a call with a lambda.
 *
 * A chain without a known write stays as it is. Code that cannot be seen (a function value that is a parameter, an open member) is **not** taken for a write here: a predicate
 * `m.asSequence().filter { ok(it.key) }.map { it.value }` would read the map again for each entry ([MapWrites.surelyWrites]).
 */
class LiveSequenceEntries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val library = Library(module)
        for (file in module.files) if (file.packageFqName.asString().let { !isLibraryPackage(it) }) file.transformChildrenVoid(Chains(file, ctx, library))
    }

    private class Library(module: IrModuleFragment) {
        val reads = MapReads.of(module)
        val mapEntry: IrSimpleFunctionSymbol? = functions(module, "kotlin.collections").firstOrNull { it.name.asString() == "mapEntry" }?.symbol
        val mapSequence: IrSimpleFunctionSymbol? = functions(module, "kotlin.sequences").firstOrNull { it.name.asString() == "map" && it.parameters.size == 2 && it.parameters[0].type.fq() == SEQUENCE }?.symbol

        private fun functions(module: IrModuleFragment, pkg: String) =
            module.files.asSequence().filter { it.packageFqName.asString() == pkg }.flatMap { it.declarations.asSequence() }.filterIsInstance<IrSimpleFunction>()
    }

    /** What the elements of a step of the chain are: entries, or the `IndexedValue`s of entries. */
    private enum class Element { ENTRY, INDEXED }

    /** One call of a chain. [element]: what its receiver gives, [result]: what its result gives (null: no entries). */
    private class Op(val call: IrCall, val element: Element, val result: Element?) {
        val name: String = call.symbol.owner.name.asString()
        val lambdas: List<IrFunctionExpression> = call.arguments.drop(1).filterIsInstance<IrFunctionExpression>()
    }

    /**
     * A chain over the entries of the map that is the argument of [source] (`m.asSequence()`, `m.entries`, `m.iterator()`). [copied]: Go has made copies of the entries before the walk.
     * [variable]: the `val` that the chain starts from, whose initializer has the source.
     */
    private class Chain(val source: IrCall, val copied: Boolean, val ops: List<Op>, val variable: IrVariable?) {
        val result: Element? get() = if (ops.isEmpty()) Element.ENTRY else ops.last().result
    }

    private class Chains(private val file: IrFile, private val ctx: GoktContext, private val library: Library) : IrElementTransformerVoid() {
        private val kit = IrKit(ctx)
        private val b = ctx.irBuiltIns
        private var fn: IrFunction? = null
        private val done = Collections.newSetFromMap(IdentityHashMap<IrExpression, Boolean>()) // calls of chains that are finished; lookups only
        private val initializerNames = HashSet<String>()
        private val before = IdentityHashMap<IrVariable, MutableList<IrVariable>>() // the temporaries that stand before a declaration; lookups only

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitField(declaration: IrField): IrStatement = initializer(declaration.name, declaration.initializer) { super.visitField(declaration) }

        override fun visitEnumEntry(declaration: IrEnumEntry): IrStatement = initializer(declaration.name, declaration.initializerExpression) { super.visitEnumEntry(declaration) }

        override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer): IrStatement = initializer(SpecialNames.INIT, declaration.body) { super.visitAnonymousInitializer(declaration) }

        private fun initializer(name: Name, init: IrBody?, visit: () -> IrStatement): IrStatement {
            if (fn != null || init == null) return visit()
            fn = kit.standIn(name, init, file)
            try { return visit() } finally { fn = null }
        }

        override fun visitBlockBody(body: IrBlockBody): IrBody {
            iterators(body)
            super.visitBlockBody(body)
            settle(body)
            return body
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            var made: IrVariable? = null
            if (expression is IrBlock && expression.origin == IrStatementOrigin.FOR_LOOP) made = forLoop(expression) else iterators(expression)
            super.visitContainerExpression(expression)
            settle(expression)
            return if (made == null) expression else around(expression, made)
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            // what a `val s = m.asSequence()` walks is read before it, for the chains that start from it
            (declaration.initializer as? IrCall)?.takeIf { it !in done && lazy(declaration.type) }?.let(::chainOf)?.let { c ->
                live(c, null, null)?.let { before.getOrPut(declaration) { ArrayList() } += it }
                declaration.initializer = fresh(c, declaration.initializer!!)
            }
            return super.visitVariable(declaration)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            if (expression in done) return super.visitCall(expression)
            val chain = chainOf(expression) ?: return super.visitCall(expression)
            val made = live(chain, null, null)
            val result = fresh(chain, expression)
            if (result === expression) super.visitCall(expression) else result.transformChildrenVoid(this)
            return if (made == null) result else around(result, made)
        }

        private fun around(e: IrExpression, made: IrVariable): IrExpression = IrBlockImpl(e.startOffset, e.endOffset, e.type, null, listOf(made, e))

        /** Puts the temporaries of [before] into the statements of [container]. */
        private fun settle(container: IrStatementContainer) {
            if (before.isEmpty()) return
            var i = 0
            while (i < container.statements.size) {
                val made = before.remove(container.statements[i])
                if (made != null) { container.statements.addAll(i, made); i += made.size }
                i++
            }
        }

        // ------------------------------------------------------------ the walks

        /** `for (e in m.asSequence().filter { .. })`: the body is one more reader of the chain. A loop over the map or its entries themselves is the one of ForLoopsLowering. */
        private fun forLoop(block: IrBlock): IrVariable? {
            val iterator = (block.statements.getOrNull(0) as? IrVariable)?.initializer as? IrCall ?: return null
            val chain = chainOf(iterator) ?: return null
            if (chain.variable == null && chain.source.symbol.owner.name.asString() != "asSequence" && chain.ops.all { it.name == "withIndex" || it.name == "iterator" }) return null
            val body = (block.statements.getOrNull(1) as? IrWhileLoop)?.body as? IrContainerExpression ?: return null
            val element = body.statements.firstOrNull() as? IrVariable ?: return null
            return live(chain, element.symbol, body.statements.subList(1, body.statements.size))
        }

        /** `val e = it.next()` of an iterator over the entries, in the statements of [container]. */
        private fun iterators(container: IrStatementContainer) {
            var i = -1
            while (++i < container.statements.lastIndex) { // [live] may add a statement behind it
                val st = container.statements[i] as? IrVariable ?: continue
                if (st.isVar) continue
                val next = st.initializer as? IrCall ?: continue
                if (next.symbol.owner.name.asString() != "next" || next.origin == IrStatementOrigin.FOR_LOOP_NEXT) continue // [forLoop]
                val chain = (next.arguments.firstOrNull() as? IrGetValue)?.let(::chainOf)?.takeIf { it.result == Element.ENTRY } ?: continue
                live(Chain(chain.source, true, emptyList(), chain.variable), st.symbol, container.statements.subList(i + 1, container.statements.size))
            }
        }

        /**
         * Makes the reads of [chain] live, and those of [element] in [body], which consumes it. The result is the variable that the map has to be read into first, null where it needs none or
         * where it stands before [Chain.variable] ([before]).
         */
        private fun live(chain: Chain, element: IrValueSymbol?, body: MutableList<IrStatement>?): IrVariable? {
            for (op in chain.ops) done += op.call
            done += chain.source
            val owner = fn ?: return null
            val map = chain.source.arguments[0] ?: return null
            val type = map.type
            val get = library.reads(type.makeNotNull().fq() ?: return null) ?: return null
            val types = (type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }?.takeIf { it.size == 2 } ?: return null
            val writes = MapWrites(type)
            val other = { written: IrExpression -> isOther(written, map) }
            val writers = chain.ops.map { op -> op.lambdas.any { writes.surelyWrites(it, other) } }
            val bodyWrites = body?.any { writes.surelyWrites(it, other) } == true
            if (!bodyWrites && writers.none { it }) return null

            var made: IrVariable? = null
            var source = plain(map)
            while (source is IrGetValue && (source.symbol.owner as? IrVariable)?.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) source = plain((source.symbol.owner as IrVariable).initializer ?: break) // of a `?.`
            val stable = (source as? IrGetValue)?.symbol?.owner.let { it != null && (it !is IrVariable || it.neverChanges) }
            fun readMap(at: IrElement): IrExpression {
                if (!stable && made == null) {
                    val t = kit.temp(owner, map)
                    named(t, owner, chain.ops.flatMap { op -> op.lambdas.map { it.function } } + body.orEmpty(), "source")
                    chain.source.arguments[0] = kit.read(t, map)
                    made = t
                }
                val read = made?.let { kit.read(it, at) } ?: source.deepCopyWithSymbols()
                return if (!read.type.isMarkedNullable()) read else IrTypeOperatorCallImpl(at.startOffset, at.endOffset, read.type.makeNotNull(), IrTypeOperator.IMPLICIT_CAST, read.type.makeNotNull(), read)
            }

            val removes = body?.let { writes.mayRemove(it) } == true || chain.ops.any { op -> writes.mayRemove(op.lambdas.map { it.function }) }
            fun rewrite(statements: MutableList<IrStatement>, entry: IrValueDeclaration, written: Boolean) {
                val entryType = (entry.type as? IrSimpleType) ?: return
                val valueType = (entryType.arguments.getOrNull(1) as? IrTypeProjection)?.type ?: return
                if (entryType.isMarkedNullable() || TypeMapper.withIdentityNames { TypeMapper.map(valueType) != TypeMapper.map(types[1]) }) return
                val stale = writes.staleReads(statements, setOf(entry.symbol), null, written) { 0 }
                if (stale.isEmpty()) return
                fun part(name: String, index: Int, at: IrElement): IrExpression {
                    val getter = entryType.classOrNull!!.owner.properties.first { it.name.asString() == name }.getter!!
                    return IrCallImpl(at.startOffset, at.endOffset, types[index], getter.symbol, 0, null, null).also { it.arguments[0] = IrGetValueImpl(at.startOffset, at.endOffset, entry.type, entry.symbol) }
                }
                val start = statements.firstOrNull { it.startOffset >= 0 } ?: return
                fun now(at: IrElement, fallback: IrExpression?) = get.read(readMap(at), part("key", 0, at), fallback, types)
                val kept = writes.beforeRemovals(owner, kit, statements, part("value", 1, start)) { now(start, it) }
                fun value(at: IrElement) = now(at, if (!removes) null else kept?.let { kit.read(it, at) } ?: part("value", 1, at))
                val replace = object : IrElementTransformerVoid() {
                    override fun visitCall(expression: IrCall): IrExpression = if (expression in stale) value(expression) else super.visitCall(expression)
                    override fun visitGetValue(expression: IrGetValue): IrExpression =
                        if (expression in stale) entry(expression.type, types, part("key", 0, expression), value(expression), expression) ?: expression else expression
                }
                for (i in statements.indices) statements[i] = statements[i].transform(replace, null) as IrStatement
                if (kept != null) { named(kept, owner, statements, "last"); statements.add(0, kept) }
            }
            fun reader(statements: MutableList<IrStatement>, given: IrValueDeclaration, kind: Element, written: Boolean) {
                if (kind == Element.ENTRY) rewrite(statements, given, written)
                else if (written || statements.any(writes::hasWrite)) indexed(owner, statements, given.symbol)?.let { rewrite(statements, it, written) }
            }

            var copied = chain.copied
            var upstream = false
            val anywhere = bodyWrites || writers.any { it }
            for ((i, op) in chain.ops.withIndex()) {
                if (op.name !in ONE_BY_ONE) copied = true
                val t = elementOf(op.call.symbol.owner)!!
                for (lambda in op.lambdas) {
                    val statements = (lambda.function.body as? IrBlockBody)?.statements ?: continue
                    val declared = (op.call.symbol.owner.parameters.getOrNull(op.call.arguments.indexOf(lambda))?.type as? IrSimpleType)?.arguments?.dropLast(1) ?: continue
                    for ((n, p) in declared.withIndex()) {
                        if ((p as? IrTypeProjection)?.type?.classifierOrNull != t) continue
                        reader(statements, lambda.function.parameters.getOrNull(n) ?: continue, op.element, upstream || copied && anywhere)
                    }
                }
                upstream = upstream || writers[i]
            }
            if (body != null && element != null) reader(body, element.owner, chain.result ?: return null, upstream || copied && anywhere)
            writtenChains[chain] = Written(writers.indexOf(true), types) { at, entry -> get.read(readMap(at), entry(0), if (removes) entry(1) else null, types) }
            if (chain.ops.isNotEmpty() && writers.any { it } && refreshes(chain)) readMap(map) // before the temporary is given to the caller
            val temporary = made ?: return null
            if (chain.variable == null) return temporary
            before.getOrPut(chain.variable) { ArrayList() } += temporary
            return null
        }

        /** A temporary that an object in [code] may read has a name: the numbers (`_t1`) are those of one function, and the members of the object are others (P-840). */
        private fun named(temporary: IrVariable, owner: IrFunction, code: List<IrStatement>, name: String) {
            var objects = false
            for (st in code) st.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitClass(declaration: IrClass) { objects = true }
            }, null)
            if (!objects) return
            var free = freeName(owner, code, name)
            // the initializers of a class are one constructor later, and an object finds what it captures by the name
            var n = 1
            while (owner.body == null && !initializerNames.add(free.asString())) free = freeName(owner, code, "${name}_${n++}")
            temporary.name = free
            temporary.origin = IrDeclarationOrigin.DEFINED
        }

        /** What [fresh] needs of a chain that writes the map: the first of its calls that does, and the read of the value of an entry. */
        private class Written(val first: Int, val types: List<IrType>, val now: (at: IrElement, part: (Int) -> IrExpression) -> IrExpression)

        private val writtenChains = IdentityHashMap<Chain, Written>() // lookups only

        /** True where an entry leaves [chain], in a `Sequence` or alone (`first()`, `maxByOrNull { }`). In a list it is a copy, as any other that is kept. */
        private fun refreshes(chain: Chain): Boolean = chain.ops.last().let { it.result == Element.ENTRY || isElement(it.call) }

        private fun isElement(call: IrCall): Boolean = call.symbol.owner.let { f -> elementOf(f) == f.returnType.classifierOrNull }

        /** [root], the last call of [chain]: where its lambdas write the map, the entries that it gives get the value they have after the last lambda. */
        private fun fresh(chain: Chain, root: IrExpression): IrExpression {
            val written = writtenChains[chain]?.takeIf { it.first >= 0 } ?: return root
            if (chain.ops.last().call !== root || !refreshes(chain)) return root
            val last = chain.ops.indices.last { i -> chain.ops[i].lambdas.any { MapWrites(chain.source.arguments[0]!!.type).surelyWrites(it) { false } } }
            // behind the last lambda that writes, as long as it is a sequence: `filter { m[1] = 0; true }.toList()`
            val at = chain.ops.indices.firstOrNull { it >= last && chain.ops[it].result == Element.ENTRY && chain.ops[it].call.type.fq() == SEQUENCE }
            if (at != null) {
                val call = chain.ops[at].call
                val mapped = mapped(call, written) ?: return root
                if (at == chain.ops.lastIndex) return mapped
                chain.ops[at + 1].call.arguments[0] = mapped
                return root
            }
            if (!isElement(chain.ops.last().call)) return root
            val t = kit.temp(fn!!, root)
            val entry = entry(root.type.makeNotNull(), written.types, part(t, 0, root), written.now(root) { part(t, it, root) }, root) ?: return root
            if (!root.type.isMarkedNullable()) return IrBlockImpl(root.startOffset, root.endOffset, root.type, null, listOf(t, entry))
            return IrBlockImpl(root.startOffset, root.endOffset, root.type, null, listOf(t, kit.orNull(kit.read(t, root), entry, root.type)))
        }

        /** `sequence.map { it }` with the value that the entry has now. */
        private fun mapped(sequence: IrCall, written: Written): IrExpression? {
            val map = library.mapSequence ?: return null
            val type = ((sequence.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: return null
            val s = sequence.startOffset
            val e = sequence.endOffset
            val f = b.irFactory.buildFun {
                name = SpecialNames.ANONYMOUS
                origin = IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA
                visibility = DescriptorVisibilities.LOCAL
                returnType = type
                startOffset = s
                endOffset = e
            }
            f.parent = fn!!
            val it = f.addValueParameter { name = Name.identifier("it"); this.type = type; startOffset = s; endOffset = e }
            val entry = entry(type, written.types, part(it, 0, sequence), written.now(sequence) { i -> part(it, i, sequence) }, sequence) ?: return null
            f.body = b.irFactory.createBlockBody(s, e).also { body -> body.statements += IrReturnImpl(s, e, b.nothingType, f.symbol, entry) }
            return IrCallImpl(s, e, sequence.type, map, 2, null, null).also { c ->
                c.typeArguments[0] = type
                c.typeArguments[1] = type
                c.arguments[0] = sequence
                c.arguments[1] = IrFunctionExpressionImpl(s, e, b.functionN(1).typeWith(type, type), f, IrStatementOrigin.LAMBDA)
            }
        }

        private fun part(entry: IrValueDeclaration, index: Int, at: IrElement): IrExpression {
            val type = entry.type.makeNotNull() as IrSimpleType
            val getter = type.classOrNull!!.owner.properties.first { it.name.asString() == listOf("key", "value")[index] }.getter!!
            val read = IrGetValueImpl(at.startOffset, at.endOffset, entry.type, entry.symbol)
            return IrCallImpl(at.startOffset, at.endOffset, (type.arguments[index] as IrTypeProjection).type, getter.symbol, 0, null, null).also {
                it.arguments[0] = if (!entry.type.isMarkedNullable()) read else IrTypeOperatorCallImpl(at.startOffset, at.endOffset, type, IrTypeOperator.IMPLICIT_CAST, type, read)
            }
        }

        private fun entry(type: IrType, types: List<IrType>, key: IrExpression, value: IrExpression, at: IrElement): IrExpression? {
            val make = library.mapEntry ?: return null
            return IrCallImpl(at.startOffset, at.endOffset, type, make, 2, null, null).also { m ->
                m.typeArguments[0] = types[0]
                m.typeArguments[1] = types[1]
                m.arguments[0] = key
                m.arguments[1] = value
            }
        }

        /** The entry of the `IndexedValue` [given] as a variable of [statements]: the one that a destructuring declares, else a new one that replaces its reads; null where nothing reads it. */
        private fun indexed(owner: IrFunction, statements: MutableList<IrStatement>, given: IrValueSymbol): IrVariable? {
            fun isValue(e: IrElement?): Boolean = e is IrCall && e.arguments.size == 1 && (e.arguments[0] as? IrGetValue)?.symbol == given && e.symbol.owner.name.asString().let { it == "component2" || it == "<get-value>" }
            statements.firstOrNull { it is IrVariable && !it.isVar && isValue(it.initializer) }?.let { return it as IrVariable }
            var first: IrCall? = null
            for (st in statements) st.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitCall(expression: IrCall) { if (isValue(expression) && first == null) first = expression; super.visitCall(expression) }
            }, null)
            val init = first ?: return null
            val start = statements.first()
            val v = buildVariable(owner, start.startOffset, start.endOffset, IrDeclarationOrigin.DEFINED, freeName(owner, statements, "entry"), init.type)
            v.initializer = init.deepCopyWithSymbols()
            for (i in statements.indices) statements[i] = statements[i].transform(object : IrElementTransformerVoid() {
                override fun visitCall(expression: IrCall): IrExpression = if (isValue(expression)) kit.read(v, expression) else super.visitCall(expression)
            }, null) as IrStatement
            statements.add(0, v)
            return v
        }

        // ------------------------------------------------------------ what a chain is

        /** The chain whose last call is [e], or that the variable [e] holds; null where [e] gives no entries of a map, and for the entries themselves (`m.entries.map { }`, [LiveMapEntries]). */
        private fun chainOf(e: IrExpression): Chain? {
            val ops = ArrayList<IrCall>()
            var at: IrExpression = plain(e)
            var variable: IrVariable? = null
            while (true) {
                if (at is IrGetValue) {
                    val v = (at.symbol.owner as? IrVariable)?.takeIf { it.neverChanges && lazy(it.type) } ?: return null
                    if (variable == null) variable = v
                    // the calls before the variable are a chain of their own
                    val started = chainOf(safe(v.initializer ?: return null)) ?: return null
                    if (started.variable != null) variable = started.variable
                    return build(started.source, started.copied || started.ops.any { it.name !in ONE_BY_ONE }, started.result ?: return null, ops, variable)
                }
                val call = at as? IrCall ?: return null
                val callee = call.symbol.owner
                if (!inLibraryPackage(callee) || call.arguments.isEmpty()) return null
                val receiver = plain(call.arguments[0] ?: return null)
                if (receiver.type.makeNotNull().fq() in MAPS) {
                    if (callee.name.asString() !in SOURCES || call.arguments.size != 1) return null
                    val direct = callee.name.asString() == "<get-entries>"
                    if (direct && ops.size <= 1 && ops.none { it.symbol.owner.name.asString() in setOf("asSequence", "iterator") } && ops.none { elementResult(it.symbol.owner, Element.ENTRY) == Element.INDEXED }) return null
                    return build(call, callee.name.asString() != "asSequence", Element.ENTRY, ops, null)
                }
                ops += call
                at = receiver
            }
        }

        private fun build(source: IrCall, copied: Boolean, element: Element, calls: List<IrCall>, variable: IrVariable?): Chain? {
            val ops = ArrayList<Op>()
            var kind = element
            for (call in calls.asReversed()) {
                val callee = call.symbol.owner
                elementOf(callee) ?: return null
                val result = elementResult(callee, kind)
                ops += Op(call, kind, result)
                if (result == null && call !== calls.first()) return null
                kind = result ?: break
            }
            return Chain(source, copied, ops, variable)
        }

        /** The type parameter that stands for the elements of the receiver of the library function [f]. */
        private fun elementOf(f: IrSimpleFunction): IrClassifierSymbol? {
            val receiver = f.parameters.firstOrNull()?.takeIf { it.kind == IrParameterKind.ExtensionReceiver || it.kind == IrParameterKind.DispatchReceiver }?.type as? IrSimpleType ?: return null
            return (receiver.arguments.singleOrNull() as? IrTypeProjection)?.type?.classifierOrNull as? IrTypeParameterSymbol
        }

        /** What the collection that [f] returns has for elements, when its receiver has [given]: those of the receiver, with none from elsewhere (`plus(element)`), or their `IndexedValue`s. */
        private fun elementResult(f: IrSimpleFunction, given: Element): Element? {
            val t = elementOf(f) ?: return null
            fun mentions(type: IrType?): Boolean = type is IrSimpleType && (type.classifier == t || type.arguments.any { mentions((it as? IrTypeProjection)?.type) })
            for (p in f.parameters.drop(1)) {
                val type = p.type as? IrSimpleType ?: return null
                val gives = when {
                    type.fq()?.startsWith("kotlin.Function") == true -> mentions((type.arguments.last() as? IrTypeProjection)?.type)
                    type.fq() in COMPARATORS -> false
                    else -> mentions(type)
                }
                if (gives) return null
            }
            val element = ((f.returnType as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type as? IrSimpleType ?: return null
            return when {
                element.classifier == t -> given
                given == Element.ENTRY && element.fq() == "kotlin.collections.IndexedValue" && mentions(element) -> Element.INDEXED
                else -> null
            }
        }

        /** The value of `x?.f()` where `x` is not null. */
        private fun safe(e: IrExpression): IrExpression {
            val last = (e as? IrBlock)?.takeIf { it.origin == IrStatementOrigin.SAFE_CALL }?.statements?.lastOrNull() as? IrWhen ?: return e
            return last.branches.lastOrNull { it is IrElseBranch }?.result ?: e
        }

        /** A `val` of these types does not keep entries: they are read when it is walked. */
        private fun lazy(type: IrType): Boolean = type.makeNotNull().fq().let { it == SEQUENCE || it in ITERATORS }

        private fun plain(e: IrExpression): IrExpression {
            var at = e
            while (at is IrTypeOperatorCall && at.operator == IrTypeOperator.IMPLICIT_CAST) at = at.argument
            return at
        }

        /** True when [written] is certainly not the map [walked]: each is made in the program's code here, or the one is a parameter of the function that makes the other. */
        private fun isOther(written: IrExpression, walked: IrExpression): Boolean {
            val a = (plain(written) as? IrGetValue)?.symbol?.owner ?: return false
            val b = (plain(walked) as? IrGetValue)?.symbol?.owner ?: return false
            fun made(v: IrValueDeclaration) = v is IrVariable && !v.isVar && (v.initializer as? IrFunctionAccessExpression)?.symbol?.owner?.let { inLibraryPackage(it) && it.kotlinFqName.asString().removeSuffix(".<init>") in MapWrites.MAKERS } == true
            fun beside(made: IrValueDeclaration, v: IrValueDeclaration) = made(made) && (made(v) || v !is IrVariable && v.parent === made.parent)
            return a !== b && (beside(a, b) || beside(b, a))
        }
    }

    private companion object {
        const val SEQUENCE = "kotlin.sequences.Sequence"
        val ITERATORS = setOf("kotlin.collections.Iterator", "kotlin.collections.MutableIterator")
        val MAPS = setOf("kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.LinkedHashMap")
        val SOURCES = setOf("asSequence", "<get-entries>", "iterator")
        val COMPARATORS = setOf("kotlin.Comparator", "java.util.Comparator")

        /** The functions that hand on one element before they ask for the next, so that Go reads the value of an entry when its step begins; every other one may have it from before. */
        val ONE_BY_ONE = setOf(
            "asSequence", "iterator", "withIndex", "map", "mapIndexed", "mapNotNull", "mapIndexedNotNull", "flatMap", "filter", "filterIndexed", "filterNot", "forEach", "forEachIndexed", "onEach", "onEachIndexed",
            "any", "all", "none", "count", "sumOf", "fold", "foldIndexed", "first", "firstOrNull", "find", "firstNotNullOf", "firstNotNullOfOrNull", "associate", "associateBy", "associateWith", "groupBy",
            "take", "takeWhile", "drop", "dropWhile", "distinct", "distinctBy", "joinToString",
        )
    }
}
