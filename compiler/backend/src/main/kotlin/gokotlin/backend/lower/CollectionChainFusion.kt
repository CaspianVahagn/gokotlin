package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-142 (ADR-0044): a chain of eager collection operations whose lambdas pass the [FusionGate] is **one loop**: `books.filter { it.pages > 300 }.map { it.title }` is
 *
 *     result := make([]string, 0, len(books))
 *     for _, it := range books { if it.Pages > 300 { result = append(result, it.Title) } }
 *
 * with no intermediate list, and a terminal (`count`, `sumOf`, `first`, `any`, ...) allocates no list at all and leaves the loop where Kotlin's result is known.
 * Runs before [InlinePhase]: the chain is still the nested calls of the stdlib's transforms (matched by name, package and receiver class in [TABLE]), and the result
 * is ordinary IR the later passes know: a `for` loop in fir2ir's shape (`ForLoopsLowering` makes the Go `range`), `if`s, `break`s, the stdlib's own `mutableListOf` /
 * `add` / `ensureCapacity`, and each lambda applied through `gokotlin.internal.fusedApply`, which the inliner splices in as it splices the lambda of a `filter`
 * (so a lambda keeps its own lines, its parameter collapses into the loop's variable).
 *
 * - **Segments.** From the outermost call down, the stages of the table form the segment; anything else ends it (a barrier: `sorted`, `distinct`, `zip`, `flatMap`,
 *   a stage or terminal whose lambda fails the gate, ...) and is the segment's source. The source is evaluated once (a temporary unless it is a read, a range
 *   written at the call or an expression that passes the gate itself, `this.books`); the transformer then visits it, so the chain below a barrier is fused again.
 *   A segment of one call stays the stdlib call (today's code).
 * - **Terminals.** A terminal ends the segment only when it runs no user code (its lambda passes the gate; the elements it hashes or prints compare and print without
 *   user code). Otherwise it is a barrier: the stages before it are fused into a list and it runs on that list, as in Kotlin, after all of them. A terminal with
 *   effects that interleaved with the stages could observe them (`xs.filter { it !in seen }.forEach { seen.add(it) }`).
 * - **Names.** The loop variable and the values of the stages are named after the lambda parameter that reads them (`it`, `b`), with the clash suffix (`it_1`)
 *   when the name is the one of another variable the loop reads or of an earlier value of the loop; the locals before the loop (`result`, `count`, `found`, the
 *   accumulator of `fold`) are unique in the function ([FusedLocals]: the inliner's naming numbers the made-up ones with the hoisted locals of the inlined calls).
 *   Every statement carries the offsets of the call it comes from (`//line` of the `filter`, the `map`); the locals before the loop and the loop itself map to the
 *   first call of the chain.
 */
class CollectionChainFusion : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val lib = FusionLib.find(module) ?: return
        for (file in module.files) {
            if (isLibrary(file)) continue
            file.transformChildrenVoid(Rewriter(lib, ctx))
        }
    }

    /** The stdlib and the compiler-shipped extensions: their inline bodies stay as written (they are fused where a program calls them, if at all). */
    private fun isLibrary(file: IrFile): Boolean =
        file.fileEntry.name.startsWith("<") || file.packageFqName.asString().let { it == "kotlin" || it.startsWith("kotlin.") || it == "gokotlin" || it.startsWith("gokotlin.") }
}

// ------------------------------------------------------------ the table

internal enum class FusionKind(val terminal: Boolean, val filterLike: Boolean = false) {
    FILTER(false, true), FILTER_NOT(false, true), FILTER_NOT_NULL(false, true), FILTER_IS_INSTANCE(false, true), MAP(false), MAP_INDEXED(false),
    MAP_NOT_NULL(false, true), TAKE(false), TAKE_WHILE(false, true), ON_EACH(false), TO_LIST(false),
    COUNT(true), SUM(true), SUM_OF(true), FOLD(true), REDUCE(true), ANY(true), ALL(true), NONE(true), FIRST(true), FIRST_OR_NULL(true), FOR_EACH(true),
    JOIN(true), TO_SET(true), ASSOCIATE(true), ASSOCIATE_BY(true), ASSOCIATE_WITH(true), GROUP_BY(true),
}

private enum class Recv { LIST, SET, ARRAY, PROGRESSION }

/** One stdlib function the pass knows: its name, the receivers it is fused for, its count of regular parameters and the parameter count of its lambda (the last parameter; 0: none). */
private class Row(val name: String, val kind: FusionKind, val receivers: Set<Recv>, val params: Int, val lambdaArity: Int)

private val L = setOf(Recv.LIST)
private val LSP = setOf(Recv.LIST, Recv.SET, Recv.PROGRESSION)

/** The stages, terminals and their receivers. A new transform of the stdlib is one row here and one case in [Fusion.stage] / [Fusion.step]. */
private val TABLE: List<Row> = listOf(
    Row("filter", FusionKind.FILTER, LSP, 1, 1), Row("filterNot", FusionKind.FILTER_NOT, L, 1, 1),
    Row("filterNotNull", FusionKind.FILTER_NOT_NULL, setOf(Recv.LIST, Recv.ARRAY), 0, 0), Row("filterIsInstance", FusionKind.FILTER_IS_INSTANCE, L, 0, 0),
    Row("map", FusionKind.MAP, LSP, 1, 1), Row("mapIndexed", FusionKind.MAP_INDEXED, L, 1, 2), Row("mapNotNull", FusionKind.MAP_NOT_NULL, L, 1, 1),
    Row("take", FusionKind.TAKE, L, 1, 0), Row("takeWhile", FusionKind.TAKE_WHILE, L, 1, 1), Row("onEach", FusionKind.ON_EACH, L, 1, 1),
    Row("toList", FusionKind.TO_LIST, LSP, 0, 0),
    Row("count", FusionKind.COUNT, L, 0, 0), Row("count", FusionKind.COUNT, L, 1, 1), Row("sum", FusionKind.SUM, setOf(Recv.LIST, Recv.PROGRESSION), 0, 0),
    Row("sumOf", FusionKind.SUM_OF, L, 1, 1), Row("fold", FusionKind.FOLD, L, 2, 2), Row("reduce", FusionKind.REDUCE, L, 1, 2),
    Row("any", FusionKind.ANY, L, 0, 0), Row("any", FusionKind.ANY, L, 1, 1), Row("none", FusionKind.NONE, L, 0, 0), Row("none", FusionKind.NONE, L, 1, 1),
    Row("all", FusionKind.ALL, L, 1, 1), Row("first", FusionKind.FIRST, L, 0, 0), Row("first", FusionKind.FIRST, L, 1, 1),
    Row("firstOrNull", FusionKind.FIRST_OR_NULL, L, 0, 0), Row("firstOrNull", FusionKind.FIRST_OR_NULL, L, 1, 1), Row("find", FusionKind.FIRST_OR_NULL, L, 1, 1),
    Row("forEach", FusionKind.FOR_EACH, L, 1, 1), Row("joinToString", FusionKind.JOIN, L, 3, 0), Row("joinToString", FusionKind.JOIN, L, 4, 1),
    Row("toSet", FusionKind.TO_SET, L, 0, 0), Row("associate", FusionKind.ASSOCIATE, L, 1, 1), Row("associateBy", FusionKind.ASSOCIATE_BY, L, 1, 1),
    Row("associateWith", FusionKind.ASSOCIATE_WITH, L, 1, 1), Row("groupBy", FusionKind.GROUP_BY, L, 1, 1),
)

private val IDENT = Regex("[A-Za-z][A-Za-z0-9_]*")

private val NUMBERS = setOf("kotlin.Int", "kotlin.Long", "kotlin.Double")

/** One call of a chain. [args] are its regular arguments (the lambda last), read from the call (the transformer may replace them). */
private class Op(val kind: FusionKind, val call: IrCall, val recv: Recv, val receiverIndex: Int, private val regular: List<Int>, private val hasLambda: Boolean) {
    val receiver: IrExpression get() = call.arguments[receiverIndex]!!
    val args: List<IrExpression?> get() = regular.map { call.arguments[it] }
    val lambda: IrFunctionExpression? get() = if (hasLambda) call.arguments[regular.last()] as IrFunctionExpression else null
    val fn: IrSimpleFunction? get() = lambda?.function
}

/** The stdlib declarations the fused loops use. */
private class FusionLib(
    val fusedApply: IrSimpleFunctionSymbol, val fusedApply2: IrSimpleFunctionSymbol, val mutableListOf: IrSimpleFunctionSymbol, val mutableSetOf: IrSimpleFunctionSymbol,
    val mutableMapOf: IrSimpleFunctionSymbol, val ensureCapacity: IrSimpleFunctionSymbol, val mapSet: IrSimpleFunctionSymbol, val listWithAppended: IrSimpleFunctionSymbol,
    val getOrZero: IrSimpleFunctionSymbol, val panicEmpty: IrSimpleFunctionSymbol, val panicUnsupported: IrSimpleFunctionSymbol, val progressionCount: IrSimpleFunctionSymbol,
    val minInt: IrSimpleFunctionSymbol, val maxInt: IrSimpleFunctionSymbol,
) {
    companion object {
        private val PACKAGES = setOf("kotlin.collections", "kotlin.ranges", "kotlin.math", "gokotlin.internal")

        fun find(module: IrModuleFragment): FusionLib? {
            val top = HashMap<String, MutableList<IrSimpleFunction>>()
            for (f in module.files) {
                val pkg = f.packageFqName.asString()
                if (pkg !in PACKAGES) continue
                for (d in f.declarations) if (d is IrSimpleFunction) top.getOrPut("$pkg.${d.name.asString()}") { ArrayList() } += d
            }
            fun one(key: String, ok: (IrSimpleFunction) -> Boolean = { true }): IrSimpleFunctionSymbol? = top[key]?.firstOrNull(ok)?.symbol
            fun regular(f: IrSimpleFunction) = f.parameters.filter { it.kind == IrParameterKind.Regular }
            fun ext(f: IrSimpleFunction) = f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classOrNull?.owner?.kotlinFqName?.asString()
            return FusionLib(
                one("gokotlin.internal.fusedApply") ?: return null,
                one("gokotlin.internal.fusedApply2") ?: return null,
                one("kotlin.collections.mutableListOf") { regular(it).size == 1 } ?: return null,
                one("kotlin.collections.mutableSetOf") { regular(it).size == 1 } ?: return null,
                one("kotlin.collections.mutableMapOf") { regular(it).size == 1 } ?: return null,
                one("kotlin.collections.ensureCapacity") ?: return null,
                one("kotlin.collections.set") { ext(it) == "kotlin.collections.MutableMap" } ?: return null,
                one("kotlin.collections.listWithAppended") ?: return null,
                one("gokotlin.internal.getOrZero") ?: return null,
                one("kotlin.collections.panicEmptyCollection") ?: return null,
                one("kotlin.collections.panicUnsupportedOperation") ?: return null,
                one("kotlin.ranges.progressionCount") { regular(it).firstOrNull()?.type?.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.ranges.IntProgression" } ?: return null,
                one("kotlin.math.min") { regular(it).all { p -> p.type.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.Int" } } ?: return null,
                one("kotlin.math.max") { regular(it).all { p -> p.type.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.Int" } } ?: return null,
            )
        }
    }
}

// ------------------------------------------------------------ matching

private fun classify(call: IrCall): Op? {
    val f = call.symbol.owner
    val pkg = (f.parent as? IrPackageFragment)?.packageFqName?.asString() ?: return null
    if (pkg != "kotlin.collections" && pkg != "kotlin.ranges") return null
    val name = f.name.asString()
    if (TABLE.none { it.name == name }) return null
    if (f.parameters.any { it.kind == IrParameterKind.DispatchReceiver || it.kind == IrParameterKind.Context }) return null
    val ext = f.parameters.indexOfFirst { it.kind == IrParameterKind.ExtensionReceiver }
    if (ext < 0) return null
    val recv = when (f.parameters[ext].type.classOrNull?.owner?.kotlinFqName?.asString()) {
        "kotlin.collections.List" -> Recv.LIST
        "kotlin.collections.Set" -> Recv.SET
        "kotlin.Array" -> Recv.ARRAY
        "kotlin.ranges.IntProgression" -> Recv.PROGRESSION
        else -> return null
    }
    val regular = f.parameters.indices.filter { f.parameters[it].kind == IrParameterKind.Regular }
    val row = TABLE.firstOrNull { it.name == name && recv in it.receivers && it.params == regular.size } ?: return null
    if (call.arguments[ext] == null) return null
    val args = regular.map { call.arguments[it] }
    val lambda = if (row.lambdaArity > 0) {
        val l = args.last() as? IrFunctionExpression ?: return null
        if (l.function.parameters.size != row.lambdaArity || l.function.parameters.any { it.kind != IrParameterKind.Regular }) return null
        l
    } else null
    val values = if (lambda != null) args.dropLast(1) else args
    if (row.kind != FusionKind.JOIN && values.any { it == null }) return null
    when (row.kind) {
        FusionKind.SUM, FusionKind.SUM_OF -> if (call.type.classOrNull?.owner?.kotlinFqName?.asString() !in NUMBERS) return null
        FusionKind.FILTER_IS_INSTANCE -> if (call.typeArguments.getOrNull(0)?.classOrNull == null) return null
        else -> {}
    }
    return Op(row.kind, call, recv, ext, regular, lambda != null)
}

/** The element type of a list / set / array type, Int for a range. */
private fun elementOf(t: IrType, recv: Recv, ctx: GoktContext): IrType? =
    if (recv == Recv.PROGRESSION) ctx.irBuiltIns.intType else (t as? IrSimpleType)?.arguments?.firstOrNull()?.typeOrNull

/** True when the terminal or stage [op] runs no user code with effects: its lambda and value arguments pass the gate, what it hashes or prints is plain. */
private fun gated(op: Op, ctx: GoktContext): Boolean {
    op.fn?.let { if (!FusionGate.lambda(it)) return false }
    val elem = elementOf(op.receiver.type, op.recv, ctx) ?: return false
    fun mapKey(): IrType? = (op.call.type as? IrSimpleType)?.arguments?.firstOrNull()?.typeOrNull
    return when (op.kind) {
        FusionKind.TAKE -> FusionGate.expression(op.args[0]!!)
        FusionKind.FOLD -> FusionGate.expression(op.args[0]!!)
        FusionKind.JOIN -> op.args.take(3).all { it == null || FusionGate.expression(it) } && (op.lambda != null || FusionGate.plainText(elem))
        FusionKind.TO_SET, FusionKind.ASSOCIATE_WITH -> FusionGate.equalsSafe(elem)
        FusionKind.ASSOCIATE, FusionKind.ASSOCIATE_BY, FusionKind.GROUP_BY -> mapKey()?.let(FusionGate::equalsSafe) == true
        else -> true
    }
}

// ------------------------------------------------------------ the rewrite

private class Rewriter(private val lib: FusionLib, private val ctx: GoktContext) : IrElementTransformerVoid() {
    private val functions = ArrayList<IrFunction>()
    private val scopes = java.util.IdentityHashMap<IrFunction, FunctionNames>()

    override fun visitFunction(declaration: IrFunction): IrStatement {
        functions += declaration
        try { return super.visitFunction(declaration) } finally { functions.removeAt(functions.size - 1) }
    }

    // the default value of a parameter is copied to the calls by a later pass, and the initializers and `init` blocks of a class (a local one too) are
    // no body of the enclosing function: no fused loop there, the chain stays the stdlib calls
    override fun visitValueParameter(declaration: IrValueParameter): IrStatement = declaration

    override fun visitClass(declaration: IrClass): IrStatement {
        val outer = ArrayList(functions)
        functions.clear()
        try { return super.visitClass(declaration) } finally { functions.clear(); functions.addAll(outer) }
    }

    override fun visitCall(expression: IrCall): IrExpression {
        val plan = plan(expression)
        if (plan == null) {
            expression.transformChildrenVoid(this)
            return expression
        }
        // what the segment does not consume is visited first: its source (a barrier with a chain below it) and the arguments of its calls
        for (op in plan.ops) for (i in op.call.arguments.indices) if (i != op.receiverIndex) op.call.arguments[i] = op.call.arguments[i]?.transform(this, null)
        val source = plan.source.transform(this, null)
        val root = functions.first()
        val names = scopes.getOrPut(root) { FunctionNames(root) }
        return Fusion(lib, ctx, functions.last(), names, plan.ops, source, expression).build()
    }

    private class Plan(val ops: List<Op>, val source: IrExpression)

    /** The segment that ends in [top] (inner to outer) and its source, or null when there is nothing to fuse (fewer than two calls). */
    private fun plan(top: IrCall): Plan? {
        if (functions.isEmpty()) return null // a property initializer: no function to declare the loop's variables in
        val ops = ArrayList<Op>()
        var x: IrExpression = top
        while (true) {
            val call = x as? IrCall ?: break
            val op = classify(call) ?: break
            if (ops.isNotEmpty() && op.kind.terminal) break
            if (!gated(op, ctx)) break
            ops += op
            x = op.receiver
        }
        ops.reverse()
        var source = x
        // the innermost call must loop over something ForLoopsLowering makes a Go loop of
        while (ops.isNotEmpty() && !loopable(ops[0], source)) { source = ops[0].call; ops.removeAt(0) }
        if (ops.size < 2) return null
        if (ops.any { it.kind.terminal } && !ops.last().kind.terminal) return null
        return Plan(ops, source)
    }

    private fun loopable(first: Op, source: IrExpression): Boolean {
        if (elementOf(source.type, first.recv, ctx) == null) return false
        val fq = source.type.classOrNull?.owner?.kotlinFqName?.asString() ?: return false
        return when (first.recv) {
            Recv.PROGRESSION -> source is IrCall && (fq == "kotlin.ranges.IntRange" || fq == "kotlin.ranges.IntProgression")
            Recv.LIST -> fq == "kotlin.collections.List" || fq == "kotlin.collections.MutableList"
            Recv.SET -> fq == "kotlin.collections.Set" || fq == "kotlin.collections.MutableSet"
            Recv.ARRAY -> fq == "kotlin.Array"
        } && !source.type.isMarkedNullable()
    }
}

/** The names declared in a function (with the lambdas and local functions in it), counted by name; the names this pass adds are counted too. */
private class FunctionNames(root: IrFunction) {
    val counts = HashMap<String, Int>()

    init {
        root.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { add(declaration.name.asString()); super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { add(declaration.name.asString()); super.visitValueParameter(declaration) }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) { add(declaration.name.asString()); super.visitSimpleFunction(declaration) }
        }, null)
        root.parameters.forEach { add(it.name.asString()) }
    }

    fun add(n: String) { counts.merge(n, 1, Int::plus) }

    fun count(n: String): Int = counts[n] ?: 0

    /** `base_1`, `base_2`, ...: the first that no declaration of the function has. */
    fun fresh(base: String): String {
        var k = 1
        while (count("${base}_$k") > 0) k++
        return "${base}_$k"
    }
}

/** A value of the loop: a variable (its read typed [type], a smart-cast read when the Go types agree), the smart cast of a variable, or an expression used once. */
private sealed class Value(val type: IrType) {
    class Var(val v: IrVariable, type: IrType = v.type) : Value(type)
    class Cast(val v: IrVariable, type: IrType) : Value(type)
    class Expr(val e: IrExpression) : Value(e.type) { var used = false }
}

/** Builds the loop of one segment: [ops] inner to outer over [source]; [top] is the outermost call, which the result replaces. */
private class Fusion(
    private val lib: FusionLib, private val ctx: GoktContext, private val fn: IrFunction, private val names: FunctionNames,
    private val ops: List<Op>, private val source: IrExpression, private val top: IrCall,
) {
    private val b = ctx.irBuiltIns
    private val kit = IrKit(ctx)
    private val stages = ops.filter { !it.kind.terminal }
    private val terminal: Op? = ops.last().takeIf { it.kind.terminal }
    private val pre = ArrayList<IrStatement>()
    private val loop = IrWhileLoopImpl(ops.first().call.startOffset, ops.first().call.endOffset, b.unitType, IrStatementOrigin.FOR_LOOP_INNER_WHILE)

    /** Names the loop must not shadow: variables its lambdas read that are not their own parameters, the locals of the lambdas, and the names given to this loop. */
    private val avoid = HashSet<String>()
    private val lambdaParams = HashMap<String, Int>()

    init {
        val params = java.util.IdentityHashMap<IrValueSymbol, Boolean>()
        for (op in ops) op.fn?.parameters?.forEach { params[it.symbol] = true; lambdaParams.merge(it.name.asString(), 1, Int::plus) }
        for (op in ops) for (a in op.args) a?.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (!params.containsKey(expression.symbol)) avoid += expression.symbol.owner.name.asString() }
            override fun visitSetValue(expression: IrSetValue) { avoid += expression.symbol.owner.name.asString(); super.visitSetValue(expression) }
            override fun visitVariable(declaration: IrVariable) { avoid += declaration.name.asString(); super.visitVariable(declaration) }
        }, null)
        for (op in ops) op.args.forEach { if (it is IrGetValue) avoid += it.symbol.owner.name.asString() }
        // the locals of the inline functions the lambdas call (a whitelisted stdlib function written in Kotlin): the inliner may put them into the loop body
        // later, where one named like a variable of the loop would shadow it; it renames them only against user names, which the loop's own are not
        val seen = java.util.IdentityHashMap<IrFunction, Boolean>()
        fun inlineLocals(f: IrFunction) {
            if (!f.isInline || seen.put(f, true) != null) return
            f.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { avoid += declaration.name.asString(); super.visitVariable(declaration) }
                override fun visitCall(expression: IrCall) { inlineLocals(expression.symbol.owner); super.visitCall(expression) }
            }, null)
        }
        for (op in ops) for (a in op.args) a?.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) { inlineLocals(expression.symbol.owner); super.visitCall(expression) }
        }, null)
    }

    // ------------------------------------------------------------ names

    private fun usable(n: String) = !n.startsWith("<") && !n.startsWith("$") && !n.startsWith("_") && IDENT.matches(n)

    /** A local declared before the loop, in the scope of the code around the chain: unique in the function (the lambda parameter it replaces aside). */
    private fun outerName(base0: String?, generic: Boolean = false): String {
        val base = base0?.takeIf(::usable) ?: "value"
        val n = if (names.count(base) - (lambdaParams[base] ?: 0) <= 0 && base !in avoid) base else names.fresh(base)
        names.add(n)
        avoid += n
        if (generic || base != base0) genericOuter[n] = base
        return n
    }

    /** A variable of the loop body: the lambda's parameter name unless the loop reads another variable of that name or gave it already. */
    private fun loopName(base0: String?, default: String): String {
        val base = base0?.takeIf(::usable) ?: default
        val n = if (base !in avoid) base else names.fresh(base)
        names.add(n)
        avoid += n
        if (base != base0) genericLoop += n
        return n
    }

    /** Names this pass made up (not a lambda parameter's): [FusedLocals] tells the inliner's naming that they are no user names. */
    private val genericOuter = HashMap<String, String>() // name -> the base it was made from
    private val genericLoop = HashSet<String>()

    // ------------------------------------------------------------ small IR

    private fun get(v: IrVariable, at: IrElement, type: IrType = v.type): IrExpression = IrGetValueImpl(at.startOffset, at.endOffset, type, v.symbol, null)

    private fun read(value: Value, at: IrElement): IrExpression = when (value) {
        is Value.Var -> get(value.v, at, value.type)
        is Value.Cast -> IrTypeOperatorCallImpl(at.startOffset, at.endOffset, value.type, IrTypeOperator.IMPLICIT_CAST, value.type, get(value.v, at))
        is Value.Expr -> { check(!value.used) { "a fused value read twice" }; value.used = true; value.e }
    }

    private fun variable(name: String, type: IrType, init: IrExpression?, at: IrElement, isVar: Boolean, origin: IrDeclarationOrigin = IrDeclarationOrigin.DEFINED): IrVariable {
        val v = buildVariable(fn, at.startOffset, at.endOffset, origin, Name.identifier(name), type, isVar = isVar)
        v.initializer = init
        genericOuter[name]?.let { FusedLocals.markOuter(v, it) } ?: run { if (name in genericLoop) FusedLocals.markLoop(v) }
        return v
    }

    private fun call(fn: IrSimpleFunctionSymbol, type: IrType, at: IrElement, typeArgs: List<IrType>, vararg args: IrExpression?, origin: IrStatementOrigin? = null): IrCall {
        val c = IrCallImpl(at.startOffset, at.endOffset, type, fn, typeArgs.size, origin, null)
        typeArgs.forEachIndexed { i, t -> c.typeArguments[i] = t }
        args.forEachIndexed { i, a -> c.arguments[i] = a }
        return c
    }

    private fun const(v: Int, at: IrElement) = IrConstImpl(at.startOffset, at.endOffset, b.intType, IrConstKind.Int, v)
    private fun bool(v: Boolean, at: IrElement) = kit.bool(v, at)
    private fun nullConst(t: IrType, at: IrElement) = IrConstImpl(at.startOffset, at.endOffset, t, IrConstKind.Null, null)

    private fun not(e: IrExpression, at: IrElement, origin: IrStatementOrigin = IrStatementOrigin.EXCL): IrExpression =
        call(b.booleanNotSymbol, b.booleanType, at, emptyList(), e, origin = origin)

    private fun isNull(e: IrExpression, at: IrElement): IrExpression = call(b.eqeqSymbol, b.booleanType, at, emptyList(), e, nullConst(e.type, at), origin = IrStatementOrigin.EQEQ)

    private fun block(stmts: List<IrStatement>, at: IrElement) = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, stmts)

    private fun ifThen(cond: IrExpression, then: List<IrStatement>, at: IrElement, els: List<IrStatement>? = null): IrWhen {
        val w = IrWhenImpl(at.startOffset, at.endOffset, b.unitType, IrStatementOrigin.IF)
        w.branches += IrBranchImpl(at.startOffset, at.endOffset, cond, block(then, at))
        if (els != null) w.branches += IrElseBranchImpl(at.startOffset, at.endOffset, bool(true, at), block(els, at))
        return w
    }

    private fun brk(at: IrElement) = IrBreakImpl(at.startOffset, at.endOffset, b.nothingType, loop)

    private fun set(v: IrVariable, value: IrExpression, at: IrElement, origin: IrStatementOrigin? = null) = IrSetValueImpl(at.startOffset, at.endOffset, b.unitType, v.symbol, value, origin)

    private fun coerce(e: IrExpression): IrExpression = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, b.unitType, IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, b.unitType, e)

    /** The member [name] of the class of [t] (or of a supertype) with [params] parameters, the dispatch receiver included. */
    private fun member(t: IrType, name: String, params: Int, ok: (IrSimpleFunction) -> Boolean = { true }): IrSimpleFunction? {
        val seen = HashSet<IrClass>()
        fun search(c: IrClass): IrSimpleFunction? {
            if (!seen.add(c)) return null
            val fns = c.declarations.asSequence().flatMap { d -> if (d is IrProperty) listOfNotNull(d.getter, d.setter).asSequence() else sequenceOf(d) }.filterIsInstance<IrSimpleFunction>()
            fns.firstOrNull { it.name.asString() == name && it.parameters.size == params && ok(it) }?.let { return it }
            for (s in c.superTypes) s.classOrNull?.owner?.let { search(it)?.let { f -> return f } }
            return null
        }
        return search(t.classOrNull?.owner ?: return null)
    }

    private fun getter(t: IrType, property: String): IrSimpleFunction? = member(t, "<get-$property>", 1)

    /** `a + b` of a number type (`Int`, `Long`, `Double`) or a `String` and anything. */
    private fun plus(a: IrExpression, bv: IrExpression, at: IrElement): IrExpression {
        val f = member(a.type, "plus", 2) { it.parameters[1].type.classifierOrNull == bv.type.classifierOrNull || a.type.classOrNull == b.stringClass }
            ?: error("no plus on ${a.type}")
        return call(f.symbol, a.type, at, emptyList(), a, bv, origin = IrStatementOrigin.PLUS)
    }

    private fun increment(v: IrVariable, at: IrElement) = set(v, plus(get(v, at), const(1, at), at), at, IrStatementOrigin.POSTFIX_INCR)

    private fun zero(t: IrType, at: IrElement): IrExpression = when (t.classOrNull?.owner?.kotlinFqName?.asString()) {
        "kotlin.Long" -> IrConstImpl(at.startOffset, at.endOffset, t, IrConstKind.Long, 0L)
        "kotlin.Double" -> IrConstImpl(at.startOffset, at.endOffset, t, IrConstKind.Double, 0.0)
        else -> IrConstImpl(at.startOffset, at.endOffset, t, IrConstKind.Int, 0)
    }

    private fun stringConst(s: String, at: IrElement) = IrConstImpl(at.startOffset, at.endOffset, b.stringType, IrConstKind.String, s)

    // ------------------------------------------------------------ values and lambdas

    private fun sameGo(a: IrType, c: IrType): Boolean {
        val x = TypeMapper.map(a) ?: return false
        return x == TypeMapper.map(c) && !TypeMapper.isBoxed(a) && !TypeMapper.isOpt(a)
    }

    /** [value] as a variable a lambda's parameter can collapse into (a binding `val` named [name] in [out] when it is not one already). */
    private fun asVar(value: Value, name: String?, out: MutableList<IrStatement>, at: IrElement): Value.Var = when {
        value is Value.Var -> value
        value is Value.Cast && sameGo(value.v.type, value.type) -> Value.Var(value.v, value.type)
        else -> {
            val v = variable(loopName(name, "it"), value.type, read(value, at), at, isVar = false)
            out += v
            Value.Var(v)
        }
    }

    /** The parameter name of the lambda that reads the element [i] stages on (the next stage's or the terminal's), null when that reader has no lambda. */
    private fun readerName(i: Int): String? {
        val op = if (i < stages.size) stages[i] else terminal ?: return null
        val f = op.fn ?: return null
        val index = when (op.kind) { FusionKind.MAP_INDEXED, FusionKind.FOLD, FusionKind.REDUCE -> 1; else -> 0 }
        return f.parameters.getOrNull(index)?.name?.asString()
    }

    /** The lambda of [op] applied to [args]: `fusedApply(x) { ... }`, inlined later with the parameters collapsed into the variables. */
    private fun apply(op: Op, args: List<Value>, out: MutableList<IrStatement>): IrExpression {
        val lambda = op.lambda!!
        val params = lambda.function.parameters
        val vars = args.mapIndexed { k, a -> asVar(a, params[k].name.asString(), out, op.call) }
        val r = lambda.function.returnType
        val at = op.call
        return if (vars.size == 1) call(lib.fusedApply, r, at, listOf(vars[0].type, r), read(vars[0], at), lambda)
        else call(lib.fusedApply2, r, at, listOf(vars[0].type, vars[1].type, r), read(vars[0], at), read(vars[1], at), lambda)
    }

    // ------------------------------------------------------------ the loop

    fun build(): IrExpression {
        val first = ops.first()
        val elem = elementOf(source.type, first.recv, ctx)!!
        // the source, evaluated once
        val srcType = source.type
        var srcExpr: IrExpression = source
        // a source that passes the gate (`this.books`) may be read where the loop starts, after the arguments: unless the capacity reads it a second time
        val readTwice = terminal == null
        if (first.recv == Recv.PROGRESSION) spillRange(srcExpr as IrCall)
        else if (source !is IrGetValue && source !is IrConst && (readTwice || !FusionGate.expression(source))) {
            val t = kit.temp(fn, source)
            pre += t
            srcExpr = get(t, source)
        }
        val srcFirst = srcExpr
        var srcUsed = false
        fun src(): IrExpression = if (!srcUsed) { srcUsed = true; srcFirst } else srcFirst.deepCopyWithSymbols(fn)

        // value arguments evaluated once, before the loop (in the order of the calls; each passed the gate, so the order is free)
        val argVals = java.util.IdentityHashMap<IrExpression, IrVariable?>()
        fun once(e: IrExpression): () -> IrExpression {
            if (e is IrConst || (e is IrGetValue)) return { e.deepCopyWithSymbols(fn) }
            val t = argVals.getOrPut(e) { kit.temp(fn, e).also { pre += it } }!!
            return { get(t, e) }
        }
        val takeN = stages.firstOrNull { it.kind == FusionKind.TAKE }?.let { once(it.args[0]!!) }

        val acc = prologue(elem, src = ::src, capacity = { capacity(::src, takeN) })

        val loopVarName = loopName(if (first.kind == FusionKind.MAP_INDEXED) first.fn?.parameters?.getOrNull(1)?.name?.asString() else first.fn?.parameters?.firstOrNull()?.name?.asString(), "element")
        val loopVar = variable(loopVarName, elem, null, first.call, isVar = false, origin = IrDeclarationOrigin.FOR_LOOP_VARIABLE)
        val body = ArrayList<IrStatement>()
        emit(0, Value.Var(loopVar), body, takeN, acc)
        pre += forLoop(src(), srcType, loopVar, body, first.call)
        val value = epilogue(acc)
        if (value != null) pre += value
        return IrBlockImpl(top.startOffset, top.endOffset, if (value != null) top.type else b.unitType, null, pre)
    }

    /** P-123's rule for a range written at the call: a bound that is not a constant or a read is evaluated once, into a temporary. */
    private fun spillRange(call: IrCall) {
        for (k in call.arguments.indices) {
            val a = call.arguments[k] ?: continue
            if (a is IrCall && a.type.classOrNull?.owner?.kotlinFqName?.asString()?.startsWith("kotlin.ranges.") == true) spillRange(a)
            else if (a !is IrConst && a !is IrGetValue) {
                val t = kit.temp(fn, a)
                pre += t
                call.arguments[k] = get(t, a)
            }
        }
    }

    /**
     * The capacity of the list result: the most elements it can get, `len(src)` (with filter-like stages too: the two loops before P-142 allocated the length of the
     * previous stage for the `map` step anyway, and one slice of the final element type at its bound beats growing it from zero, Q489), `min(n, len(src))` for
     * `take(n)` (`max(min(n, len(src)), 0)` when `n` is not a constant: a negative `n` takes nothing); null when the source has no cheap length.
     */
    private fun capacity(src: () -> IrExpression, takeN: (() -> IrExpression)?): IrExpression? {
        val take = stages.firstOrNull { it.kind == FusionKind.TAKE }
        val at = ops.last().call
        val size: () -> IrExpression? = {
            val s = src()
            if (ops.first().recv == Recv.PROGRESSION) call(lib.progressionCount, b.intType, at, emptyList(), s)
            else getter(s.type, "size")?.let { g -> call(g.symbol, b.intType, at, emptyList(), s, origin = IrStatementOrigin.GET_PROPERTY) }
        }
        if (take == null) return size()
        val constant = take.args[0] as? IrConst
        val n = constant?.value as? Int
        if (constant != null && (n == null || n < 0)) return null
        val bounded = size()?.let { call(lib.minInt, b.intType, at, emptyList(), takeN!!(), it) } ?: return null
        return if (constant != null) bounded else call(lib.maxInt, b.intType, at, emptyList(), bounded, const(0, at))
    }

    /** The locals of the terminal, declared before the loop. */
    private class Acc(val main: IrVariable?, val flag: IrVariable?)

    private fun prologue(elem: IrType, src: () -> IrExpression, capacity: () -> IrExpression?): Acc {
        val t = terminal
        // the locals before the loop map to the start of the chain, like the loop: a breakpoint on a later line stops in the loop only
        val at = ops.first().call
        val type = top.type
        fun args(): List<IrType> = (type as? IrSimpleType)?.arguments?.map { it.typeOrNull ?: b.anyNType } ?: emptyList()
        fun decl(v: IrVariable): IrVariable { pre += v; return v }
        return when (t?.kind) {
            null -> {
                val e = args()[0]
                val listType = lib.mutableListOf.owner.returnType.classOrNull!!.typeWith(e)
                val r = decl(variable(outerName("result", generic = true), listType, call(lib.mutableListOf, listType, at, listOf(e), null), at, isVar = false))
                capacity()?.let { pre += call(lib.ensureCapacity, b.unitType, at, listOf(e), get(r, at), it) }
                Acc(r, null)
            }
            FusionKind.TO_SET -> {
                val e = args()[0]
                val setType = lib.mutableSetOf.owner.returnType.classOrNull!!.typeWith(e)
                Acc(decl(variable(outerName("result", generic = true), setType, call(lib.mutableSetOf, setType, at, listOf(e), null), at, isVar = false)), null)
            }
            FusionKind.ASSOCIATE, FusionKind.ASSOCIATE_BY, FusionKind.ASSOCIATE_WITH, FusionKind.GROUP_BY -> {
                val kv = args()
                val mapType = lib.mutableMapOf.owner.returnType.classOrNull!!.typeWith(kv)
                val name = if (t.kind == FusionKind.GROUP_BY) "groups" else "result"
                Acc(decl(variable(outerName(name, generic = true), mapType, call(lib.mutableMapOf, mapType, at, kv, null), at, isVar = false)), null)
            }
            FusionKind.COUNT -> Acc(decl(variable(outerName("count", generic = true), b.intType, const(0, at), at, isVar = true)), null)
            FusionKind.SUM, FusionKind.SUM_OF -> Acc(decl(variable(outerName("total", generic = true), type, zero(type, at), at, isVar = true)), null)
            // the accumulator is read by the lambda as its parameter: declared `val` (so the inliner's argument collapses into it) though this pass assigns it, only outside the lambda
            FusionKind.FOLD -> Acc(decl(variable(outerName(t.fn!!.parameters[0].name.asString()), type, t.args[0]!!, at, isVar = false)), null)
            FusionKind.REDUCE -> {
                val accV = decl(variable(outerName(t.fn!!.parameters[0].name.asString()), type, null, at, isVar = false))
                Acc(accV, decl(variable(outerName("empty", generic = true), b.booleanType, bool(true, at), at, isVar = true)))
            }
            FusionKind.ANY, FusionKind.NONE -> Acc(decl(variable(outerName("found", generic = true), b.booleanType, bool(false, at), at, isVar = true)), null)
            FusionKind.ALL -> Acc(decl(variable(outerName("holds", generic = true), b.booleanType, bool(true, at), at, isVar = true)), null)
            FusionKind.FIRST -> {
                val v = decl(variable(outerName("first", generic = true), type, null, at, isVar = true))
                Acc(v, decl(variable(outerName("found", generic = true), b.booleanType, bool(false, at), at, isVar = true)))
            }
            FusionKind.FIRST_OR_NULL -> Acc(decl(variable(outerName("first", generic = true), type, nullConst(type, at), at, isVar = true)), null)
            FusionKind.FOR_EACH -> Acc(null, null)
            FusionKind.JOIN -> {
                val prefix = t.args[1] ?: defaultArg(t, 1)
                val r = decl(variable(outerName("result", generic = true), b.stringType, prefix, at, isVar = true))
                // `joinToString("")`: no separator, so no flag for the first element
                Acc(r, if (noSeparator(t)) null else decl(variable(outerName("first", generic = true), b.booleanType, bool(true, at), at, isVar = true)))
            }
            else -> error("not a terminal: ${t.kind}")
        }
    }

    private fun noSeparator(t: Op): Boolean = (t.args[0] ?: defaultArg(t, 0)).let { it is IrConst && it.value == "" }

    /** The default value of the regular parameter [index] of [op]'s callee (a constant for every one the table fuses). */
    private fun defaultArg(op: Op, index: Int): IrExpression {
        val f = op.call.symbol.owner
        val p = f.parameters.filter { it.kind == IrParameterKind.Regular }[index]
        return (p.defaultValue?.expression as? IrConst)?.let { IrConstImpl(op.call.startOffset, op.call.endOffset, it.type, it.kind, it.value) } ?: stringConst("", op.call)
    }

    private fun epilogue(acc: Acc): IrExpression? {
        val t = terminal
        val at = t?.call ?: ops.last().call
        return when (t?.kind) {
            null, FusionKind.TO_SET, FusionKind.ASSOCIATE, FusionKind.ASSOCIATE_BY, FusionKind.ASSOCIATE_WITH, FusionKind.GROUP_BY, FusionKind.COUNT, FusionKind.SUM,
            FusionKind.SUM_OF, FusionKind.FOLD, FusionKind.ANY, FusionKind.ALL, FusionKind.FIRST_OR_NULL -> get(acc.main!!, at)
            FusionKind.NONE -> not(get(acc.main!!, at), at)
            FusionKind.REDUCE -> {
                pre += ifThen(get(acc.flag!!, at), listOf(call(lib.panicUnsupported, b.nothingType, at, emptyList(), stringConst("Empty collection can't be reduced.", at))), at)
                get(acc.main!!, at)
            }
            FusionKind.FIRST -> {
                val msg = if (t.lambda != null) "Collection contains no element matching the predicate." else "List is empty."
                pre += ifThen(not(get(acc.flag!!, at), at), listOf(call(lib.panicEmpty, b.nothingType, at, emptyList(), stringConst(msg, at))), at)
                get(acc.main!!, at)
            }
            FusionKind.JOIN -> {
                val postfix = t.args[2] ?: defaultArg(t, 2)
                if (postfix is IrConst && postfix.value == "") get(acc.main!!, at) else plus(get(acc.main!!, at), postfix, at)
            }
            FusionKind.FOR_EACH -> null
            else -> error("not a terminal: ${t.kind}")
        }
    }

    /** The statements of stage [i] and everything after it for one element [value], into [out]. */
    private fun emit(i: Int, value: Value, out: MutableList<IrStatement>, takeN: (() -> IrExpression)?, acc: Acc) {
        if (i == stages.size) { step(value, out, acc); return }
        val op = stages[i]
        val at = op.call
        fun rest(v: Value, into: MutableList<IrStatement>) = emit(i + 1, v, into, takeN, acc)
        when (op.kind) {
            FusionKind.FILTER, FusionKind.FILTER_NOT -> {
                val v = asVar(value, op.fn!!.parameters[0].name.asString(), out, at)
                val test = apply(op, listOf(v), out)
                val then = ArrayList<IrStatement>()
                rest(v, then)
                out += ifThen(if (op.kind == FusionKind.FILTER) test else not(test, at), then, at)
            }
            FusionKind.FILTER_NOT_NULL -> {
                val v = asVar(value, readerName(i + 1), out, at)
                val then = ArrayList<IrStatement>()
                val nonNull = v.type.makeNotNull()
                rest(if (sameGo(v.type, nonNull)) Value.Var(v.v, nonNull) else Value.Cast(v.v, nonNull), then)
                out += ifThen(not(isNull(get(v.v, at, v.type), at), at, IrStatementOrigin.EXCLEQ), then, at)
            }
            FusionKind.FILTER_IS_INSTANCE -> {
                val target = op.call.typeArguments[0]!!
                val v = asVar(value, readerName(i + 1), out, at)
                val test = IrTypeOperatorCallImpl(at.startOffset, at.endOffset, b.booleanType, IrTypeOperator.INSTANCEOF, target, get(v.v, at, v.type))
                val then = ArrayList<IrStatement>()
                rest(Value.Cast(v.v, target), then)
                out += ifThen(test, then, at)
            }
            FusionKind.MAP -> rest(Value.Expr(apply(op, listOf(value), out)), out)
            FusionKind.MAP_INDEXED -> {
                val start = ops.first().call
                val index = variable(outerName(op.fn!!.parameters[0].name.asString()), b.intType, const(0, start), start, isVar = false) // read by the lambda: see FOLD in [prologue]
                pre += index
                rest(Value.Expr(apply(op, listOf(Value.Var(index), value), out)), out)
                out += increment(index, at)
            }
            FusionKind.MAP_NOT_NULL -> {
                val f = op.fn!!
                val r = f.returnType
                val nonNull = r.makeNotNull()
                val same = sameGo(r, nonNull)
                val x = variable(loopName(if (same) readerName(i + 1) else null, "value"), r, apply(op, listOf(value), out), at, isVar = false)
                out += x
                val then = ArrayList<IrStatement>()
                rest(if (same) Value.Var(x, nonNull) else Value.Cast(x, nonNull), then)
                out += ifThen(not(isNull(get(x, at), at), at, IrStatementOrigin.EXCLEQ), then, at)
            }
            FusionKind.TAKE -> {
                val start = ops.first().call
                val taken = variable(outerName("taken", generic = true), b.intType, const(0, start), start, isVar = true)
                pre += taken
                out += ifThen(kit.cmp(Cmp.GE, get(taken, at), takeN!!(), at)!!, listOf(brk(at)), at)
                out += increment(taken, at)
                rest(value, out)
            }
            FusionKind.TAKE_WHILE -> {
                val v = asVar(value, op.fn!!.parameters[0].name.asString(), out, at)
                out += ifThen(not(apply(op, listOf(v), out), at), listOf(brk(at)), at)
                rest(v, out)
            }
            // a lambda that passed the gate has no effect: nothing to run
            FusionKind.ON_EACH, FusionKind.TO_LIST -> rest(value, out)
            else -> error("not a stage: ${op.kind}")
        }
    }

    /** What the terminal does with one element that reached it. */
    private fun step(value: Value, out: MutableList<IrStatement>, acc: Acc) {
        val t = terminal
        val at = t?.call ?: ops.last().call
        when (t?.kind) {
            null -> out += coerce(call(member(acc.main!!.type, "add", 2)!!.symbol, b.booleanType, at, emptyList(), get(acc.main, at), read(value, at)))
            FusionKind.TO_SET -> out += coerce(call(member(acc.main!!.type, "add", 2)!!.symbol, b.booleanType, at, emptyList(), get(acc.main, at), read(value, at)))
            FusionKind.COUNT -> {
                val inc = increment(acc.main!!, at)
                out += if (t.lambda != null) ifThen(apply(t, listOf(value), out), listOf(inc), at) else inc
            }
            FusionKind.SUM -> out += set(acc.main!!, plus(get(acc.main, at), read(value, at), at), at, IrStatementOrigin.PLUSEQ)
            FusionKind.SUM_OF -> out += set(acc.main!!, plus(get(acc.main, at), apply(t, listOf(value), out), at), at, IrStatementOrigin.PLUSEQ)
            FusionKind.FOLD -> out += set(acc.main!!, apply(t, listOf(Value.Var(acc.main), value), out), at)
            FusionKind.REDUCE -> {
                val v = asVar(value, t.fn!!.parameters[1].name.asString(), out, at)
                val firstOne = listOf(set(acc.main!!, get(v.v, at, v.type), at), set(acc.flag!!, bool(false, at), at))
                val others = ArrayList<IrStatement>()
                others += set(acc.main, apply(t, listOf(Value.Var(acc.main), v), others), at)
                out += ifThen(get(acc.flag, at), firstOne, at, others)
            }
            FusionKind.ANY, FusionKind.NONE -> {
                val hit = listOf(set(acc.main!!, bool(true, at), at), brk(at))
                if (t.lambda != null) out += ifThen(apply(t, listOf(value), out), hit, at) else out += hit
            }
            FusionKind.ALL -> out += ifThen(not(apply(t, listOf(value), out), at), listOf(set(acc.main!!, bool(false, at), at), brk(at)), at)
            FusionKind.FIRST, FusionKind.FIRST_OR_NULL -> {
                val v = if (t.lambda != null) asVar(value, t.fn!!.parameters[0].name.asString(), out, at) else value
                val hit = ArrayList<IrStatement>()
                hit += set(acc.main!!, read(v, at), at)
                acc.flag?.let { hit += set(it, bool(true, at), at) }
                hit += brk(at)
                if (t.lambda != null) out += ifThen(apply(t, listOf(v), out), hit, at) else out += hit
            }
            FusionKind.FOR_EACH -> out += coerce(apply(t, listOf(value), out))
            FusionKind.JOIN -> {
                val sep = t.args[0] ?: defaultArg(t, 0)
                if (acc.flag != null) {
                    out += ifThen(not(get(acc.flag, at), at), listOf(set(acc.main!!, plus(get(acc.main, at), sep.deepCopyWithSymbols(fn), at), at, IrStatementOrigin.PLUSEQ)), at)
                    out += set(acc.flag, bool(false, at), at)
                }
                val text = if (t.lambda != null) apply(t, listOf(value), out) else read(value, at)
                out += set(acc.main!!, plus(get(acc.main, at), text, at), at, IrStatementOrigin.PLUSEQ)
            }
            FusionKind.ASSOCIATE_BY, FusionKind.ASSOCIATE_WITH -> {
                val v = asVar(value, t.fn!!.parameters[0].name.asString(), out, at)
                val kv = (acc.main!!.type as IrSimpleType).arguments.map { it.typeOrNull!! }
                val computed = apply(t, listOf(v), out)
                val (k, x) = if (t.kind == FusionKind.ASSOCIATE_BY) computed to get(v.v, at, v.type) else get(v.v, at, v.type) to computed
                out += call(lib.mapSet, b.unitType, at, kv, get(acc.main, at), k, x)
            }
            FusionKind.ASSOCIATE -> {
                val kv = (acc.main!!.type as IrSimpleType).arguments.map { it.typeOrNull!! }
                val pairValue = apply(t, listOf(value), out)
                val pair = variable(loopName(null, "pair"), pairValue.type, pairValue, at, isVar = false)
                out += pair
                val k = call(getter(pair.type, "first")!!.symbol, kv[0], at, emptyList(), get(pair, at), origin = IrStatementOrigin.GET_PROPERTY)
                val x = call(getter(pair.type, "second")!!.symbol, kv[1], at, emptyList(), get(pair, at), origin = IrStatementOrigin.GET_PROPERTY)
                out += call(lib.mapSet, b.unitType, at, kv, get(acc.main, at), k, x)
            }
            FusionKind.GROUP_BY -> {
                val v = asVar(value, t.fn!!.parameters[0].name.asString(), out, at)
                val kv = (acc.main!!.type as IrSimpleType).arguments.map { it.typeOrNull!! }
                val keyValue = apply(t, listOf(v), out)
                val key = variable(loopName(null, "key"), keyValue.type, keyValue, at, isVar = false)
                out += key
                val elemT = (kv[1] as IrSimpleType).arguments[0].typeOrNull!!
                val old = call(lib.getOrZero, kv[1], at, kv, get(acc.main, at), get(key, at))
                val appended = call(lib.listWithAppended, kv[1], at, listOf(elemT), old, get(v.v, at, v.type))
                out += call(lib.mapSet, b.unitType, at, kv, get(acc.main, at), get(key, at), appended)
            }
            else -> error("not a terminal: ${t.kind}")
        }
    }

    /** `for (loopVar in src) { body }` in fir2ir's shape (iterator, `hasNext`, `next`), which ForLoopsLowering turns into the Go `range` / counting loop. */
    private fun forLoop(src: IrExpression, srcType: IrType, loopVar: IrVariable, body: List<IrStatement>, at: IrElement): IrStatement {
        val s = at.startOffset
        val e = at.endOffset
        val iterator = member(srcType, "iterator", 1) ?: error("no iterator() on $srcType")
        val iterCls = iterator.returnType.classOrNull ?: error("no iterator class")
        val iterType = if (iterCls.owner.typeParameters.size == 1) iterCls.typeWith(loopVar.type) else iterator.returnType
        val hasNext = member(iterator.returnType, "hasNext", 1) ?: error("no hasNext()")
        val next = member(iterator.returnType, "next", 1) ?: error("no next()")
        val itVar = buildVariable(fn, s, e, IrDeclarationOrigin.FOR_LOOP_ITERATOR, Name.special("<iterator>"), iterType, isVar = false)
        itVar.initializer = call(iterator.symbol, iterType, at, emptyList(), src, origin = IrStatementOrigin.FOR_LOOP_ITERATOR)
        loop.condition = call(hasNext.symbol, b.booleanType, at, emptyList(), get(itVar, at), origin = IrStatementOrigin.FOR_LOOP_HAS_NEXT)
        loopVar.initializer = call(next.symbol, loopVar.type, at, emptyList(), get(itVar, at), origin = IrStatementOrigin.FOR_LOOP_NEXT)
        loop.body = IrBlockImpl(s, e, b.unitType, IrStatementOrigin.FOR_LOOP_INNER_WHILE, listOf(loopVar, block(body, at)))
        return IrBlockImpl(s, e, b.unitType, IrStatementOrigin.FOR_LOOP, listOf(itVar, loop))
    }
}

/**
 * The locals that [CollectionChainFusion] names itself (`result`, `count`, `found`, `element`, `pair` ...), for the naming of the inlined bodies in
 * [ReturnableBlocks]: they are no user names, so a stdlib call elsewhere in the function keeps its `result` / `element`. One declared before the loop is
 * named like a hoisted local of an inlined call (back to its base name first, then numbered in the order of the code, `result_1` after a
 * `result` above it; the pass's own unique name stays when the function has no inlined code); one of the loop body is in a scope of its
 * own that only the fused lambdas see (they are user code, their names were avoided when the name was chosen).
 */
internal object FusedLocals {
    private val kinds = java.util.Collections.synchronizedMap(java.util.WeakHashMap<IrVariable, String>()) // the base name of an outer local, "" for a loop local
    fun markOuter(v: IrVariable, base: String) { kinds[v] = base }
    fun markLoop(v: IrVariable) { kinds[v] = "" }
    fun isFused(v: IrVariable): Boolean = kinds.containsKey(v)
    fun isOuter(v: IrVariable): Boolean = !kinds[v].isNullOrEmpty()
    /** The name the pass started from (`result` for `result_1`): the inliner's naming numbers it again among the hoisted locals. */
    fun baseOf(v: IrVariable): String? = kinds[v]?.takeIf { it.isNotEmpty() }
}
