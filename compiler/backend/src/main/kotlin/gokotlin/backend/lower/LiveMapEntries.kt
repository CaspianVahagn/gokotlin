package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-621 / P-630: an entry of Kotlin's map is live, the value of Go's `range` is the one the key had when the step began. Finds the reads of the value that may come after a write of the
 * walked map (of the type [walked]): after one in the order of the text, anywhere in a loop that has one, and in a function literal of a body that has one.
 */
internal class MapWrites(private val walked: IrType) {
    private val effects = HashMap<IrFunction, Int>() // lookups only

    /**
     * The reads in [body] that may follow a write: the value of an entry and an entry as a whole, where [entries] are its variables, and, in a loop of the stdlib ([value] is the
     * loop's own variable), its reads; a variable that a `mapEntry(k, v)` or another of them initializes is an entry there too. [partOf] is 1 for a read of the key of an entry, 2 for its value, else 0.
     */
    fun staleReads(body: List<IrStatement>, entries: Set<IrValueSymbol>, value: IrValueSymbol?, partOf: (IrExpression) -> Int): Set<IrExpression> {
        val found = Collections.newSetFromMap(IdentityHashMap<IrExpression, Boolean>())
        if (!body.any(::hasWrite)) return found
        val same = HashSet(entries)
        var written = false
        val walk = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                val init = declaration.initializer
                // (of a `mapEntry` only: the user's own `val x = e` is a use of the whole entry)
                if (value != null && !declaration.isVar && (init is IrGetValue && init.symbol in same || init != null && isMapEntry(init))) {
                    same += declaration.symbol
                    if (init !is IrGetValue) init.acceptChildren(this, null)
                } else super.visitVariable(declaration)
            }
            override fun visitGetValue(expression: IrGetValue) { if (written && (expression.symbol in same || expression.symbol == value)) found += expression }
            override fun visitCall(expression: IrCall) {
                val part = partOf(expression).takeIf { it != 0 } ?: entryPart(expression, same)
                if (part != 0) { if (written && part == 2) found += expression; return } // the key stays
                super.visitCall(expression)
                if (mayWrite(expression)) written = true
            }
            override fun visitLoop(loop: IrLoop) { if (hasWrite(loop)) written = true; super.visitLoop(loop) }
            override fun visitFunction(declaration: IrFunction) { val before = written; written = true; super.visitFunction(declaration); written = before }
        }
        for (st in body) st.accept(walk, null)
        return found
    }

    private fun hasWrite(e: IrElement): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) { if (mayWrite(expression)) found = true else super.visitCall(expression) }
        }, null)
        return found
    }

    /**
     * True when the call may give a key of the walked map another value: a write of a map of the same Go type, a call of the program's code that is not known to write nothing
     * ([CalleeEffects]) or of a function value, and a Go function that is given a map. A removal is none: the entry keeps its value in Kotlin, as the variable of the `range` does.
     */
    private fun mayWrite(call: IrCall): Boolean {
        val callee = call.symbol.owner
        val name = callee.name.asString()
        fun isMap(t: IrType) = t.classOrNull?.owner?.let { c -> c.kotlinFqName.asString() in MAPS || GoStub.rangeKind(c) == GoStub.RangeKind.MAP } == true
        val root = callee.kotlinFqName.asString().substringBefore('.')
        if (root != "kotlin" && GoStub.ofFunction(callee) != null) return call.arguments.any { it != null && isMap(it.type) }
        if (root == "kotlin" || root == "gokotlin") {
            val receiver = call.arguments.firstOrNull()?.type ?: return false
            val fq = receiver.classOrNull?.owner?.kotlinFqName?.asString() ?: return false
            if (name == "invoke") return fq.startsWith("kotlin.Function") || fq.startsWith("kotlin.coroutines.SuspendFunction")
            if (name !in WRITES || !isMap(receiver) && fq != "kotlin.collections.MutableMapLike") return false
            // a map of another Go type is another map
            val (a, b) = (TypeMapper.map(receiver) ?: return true) to (TypeMapper.map(walked) ?: return true)
            return a == b
        }
        return CalleeEffects.of(call, effects) and Effects.RUNS != 0
    }

    companion object {
        private val MAPS = setOf("kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.LinkedHashMap")
        /** The writes of a map that give a key another value; what is inline (`getOrPut`, `+=`) is one of them after the inliner. */
        private val WRITES = setOf("set", "put", "putAll", "merge", "replaceAll")

        fun isMapEntry(e: IrExpression): Boolean = (e as? IrCall)?.symbol?.owner?.let { it.name.asString() == "mapEntry" && it.kotlinFqName.asString() == "kotlin.collections.mapEntry" } == true

        /** 1 for `e.key` / `e.component1()` of an entry variable of [entries], 2 for its value, else 0. */
        fun entryPart(e: IrExpression, entries: Set<IrValueSymbol>): Int {
            val c = e as? IrCall ?: return 0
            if (c.arguments.size != 1 || (c.arguments[0] as? IrGetValue)?.symbol !in entries) return 0
            return when (c.symbol.owner.name.asString()) { "<get-key>", "component1" -> 1; "<get-value>", "component2" -> 2; else -> 0 }
        }
    }
}

/**
 * P-630: the functions of a map are stdlib loops `for ((key, value) in this)` that give their lambda `mapEntry(key, value)` and use `value` again (`filter` puts it into its result). After the
 * inliner, one pass for all of them: where the body may write the map ([MapWrites]), the reads of the value that follow (of the entry in the lambda and of `value` in the function) are reads of
 * the map, `this.getOrZero(key)`, which is what Kotlin's live entry gives. Runs before [ReturnableBlocks], which makes the parts of an entry the variables of the loop. A `val (k, v)` of a
 * lambda reads at its start, before any write. A lambda that is a value is not inlined: it receives the entry of the step, a copy (ADR-0004).
 */
class LiveMapEntries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        fun read(cls: String) = module.files.asSequence().filter { it.packageFqName.asString() == "gokotlin.internal" }.flatMap { it.declarations.asSequence() }
            .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "getOrZero" && it.parameters.first().type.classOrNull?.owner?.name?.asString() == cls }?.symbol
        val mapRead = read("Map")
        val linkedRead = read("LinkedHashMap")
        for (file in module.files) file.transformChildrenVoid(Loops(IrKit(ctx), mapRead, linkedRead))
    }

    private class Loops(private val kit: IrKit, private val mapRead: IrSimpleFunctionSymbol?, private val linkedRead: IrSimpleFunctionSymbol?) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null
        private var inStdlib = false

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn
            fn = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved }
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            val saved = inStdlib
            if (expression is IrInlinedFunctionBlock) inStdlib = expression.inlinedFunctionFileEntry.name.startsWith("<stdlib>")
            try {
                super.visitContainerExpression(expression)
                if (inStdlib && expression is IrBlock && expression.origin == IrStatementOrigin.FOR_LOOP) live(expression)
                return expression
            } finally { inStdlib = saved }
        }

        private fun live(block: IrBlock) {
            val owner = fn ?: return
            val iterator = block.statements.getOrNull(0) as? IrVariable ?: return
            val iterate = iterator.initializer as? IrCall ?: return
            val map = iterate.arguments.getOrNull(0) ?: return
            val name = map.type.classOrNull?.owner?.kotlinFqName?.asString() ?: return
            val get = when (name) { "kotlin.collections.Map", "kotlin.collections.MutableMap" -> mapRead; "kotlin.collections.LinkedHashMap" -> linkedRead; else -> null } ?: return
            val body = (block.statements.getOrNull(1) as? IrWhileLoop)?.body as? IrContainerExpression ?: return
            val element = body.statements.firstOrNull() as? IrVariable ?: return
            var key: IrVariable? = null
            var value: IrVariable? = null
            var next = 1
            while (next < body.statements.size) {
                val v = body.statements[next] as? IrVariable ?: break
                when (MapWrites.entryPart(v.initializer ?: break, setOf(element.symbol))) { 1 -> key = v; 2 -> value = v; else -> break }
                next++
            }
            val k = key ?: return
            val v = value ?: return
            val rest = body.statements.subList(next, body.statements.size)
            val stale = MapWrites(map.type).staleReads(rest, emptySet(), v.symbol) { 0 }
            if (stale.isEmpty()) return
            val types = (map.type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return }?.takeIf { it.size == 2 } ?: return
            // the map is read again: a `val` or a parameter, else a `val` of what the loop walks (a `var` that the body assigns stays the map of the loop)
            var source = map
            while (source is IrTypeOperatorCall && source.operator == IrTypeOperator.IMPLICIT_CAST) source = source.argument
            if (!((source as? IrGetValue)?.symbol?.owner.let { it != null && (it !is IrVariable || !it.isVar) })) {
                val t = kit.temp(owner, map)
                block.statements.add(0, t)
                iterate.arguments[0] = kit.read(t, map)
                source = iterate.arguments[0]!!
            }
            val walked = source
            fun current(at: IrElement): IrExpression = IrCallImpl(at.startOffset, at.endOffset, v.type, get, 2, null, null).also { c ->
                c.typeArguments[0] = types[0]
                c.typeArguments[1] = types[1]
                c.arguments[0] = walked.deepCopyWithSymbols()
                c.arguments[1] = kit.read(k, at)
            }
            // the `mapEntry` of each variable that is an entry: a whole use after a write makes the entry again
            val entries = HashMap<IrValueSymbol, IrCall>() // lookups only
            val reads = object : IrElementTransformerVoid() {
                override fun visitVariable(declaration: IrVariable): IrStatement {
                    val init = declaration.initializer
                    if (init is IrCall && MapWrites.isMapEntry(init)) entries[declaration.symbol] = init
                    else if (init is IrGetValue) entries[init.symbol]?.let { entries[declaration.symbol] = it; return declaration }
                    return super.visitVariable(declaration)
                }
                override fun visitCall(expression: IrCall): IrExpression = if (expression in stale) current(expression) else super.visitCall(expression)
                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    if (expression !in stale) return expression
                    if (expression.symbol == v.symbol) return current(expression)
                    val make = entries[expression.symbol] ?: return expression
                    return IrCallImpl(expression.startOffset, expression.endOffset, make.type, make.symbol, 2, null, null).also { m ->
                        m.typeArguments[0] = make.typeArguments[0]
                        m.typeArguments[1] = make.typeArguments[1]
                        m.arguments[0] = kit.read(k, expression)
                        m.arguments[1] = current(expression)
                    }
                }
            }
            for (i in rest.indices) rest[i] = rest[i].transform(reads, null) as IrStatement
        }
    }
}
