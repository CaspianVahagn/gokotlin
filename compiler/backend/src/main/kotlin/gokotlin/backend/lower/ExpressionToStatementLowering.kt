package gokotlin.backend.lower

import gokotlin.backend.codegen.GoImplements
import gokotlin.backend.codegen.GuaranteedCasts
import gokotlin.backend.codegen.InterfaceSites
import gokotlin.backend.codegen.GoNameRules
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktOrigins
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.TempNames
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.types.isNullableAny
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.statements
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * S1-02 expression -> statement lowering (spec 03-core-language.md#expression--statement-s1-02).
 *
 * Go has no value-producing `if`/`when`/block, so every such construct used as a *value* is rewritten into statements
 * placed before the statement that uses it; the value flows through a temporary `_t<n>` (`var _tN T`, each branch ends
 * in `_tN = <branch value>`). Rules:
 *
 * - Branches whose type is `Nothing` (`return`, `throw`, `TODO()`) are emitted as plain statements, no assignment.
 * - A `when` in statement position, or whose value is discarded, becomes a plain `if`/`else if` chain with no temporary.
 *   An `else if` chain shares one temporary (the chain is not nested per level).
 * - Evaluation order: while hoisting an operand, the operands *before* it that are not pure (calls, reads of a `var`)
 *   are first spilled to temporaries, so `g(a(), if (c) b() else d())` still calls `a` first. A condition that needs
 *   statements of its own moves into an `else { ... }` so it is still evaluated lazily.
 * - `while (cond)` whose condition needs statements becomes `while (true) { <stmts>; if (!cond) break; body }`;
 *   `do { body } while (cond)` becomes `do { body; if (!cond) break } while (true)` (so the condition sees the body's variables).
 * - Synthetic blocks (`when` subject, `i++`) are flattened into the enclosing statement list and their compiler
 *   temporaries are renamed to `_t<n>`; a postfix `i++` whose value is unused collapses to a plain increment.
 * - Trees that need none of this are returned untouched, so the output of simple code does not change.
 *
 * - Lambdas and local functions are Go func literals with a body of their own: each is lowered as a function of its own, with
 *   its own temporary counter (`_t1` restarts inside every literal; a literal never sees the temporaries of the function around it,
 *   so the names cannot collide). The enclosing function's statement list is not touched by them.
 * - A `var` that some lambda or local function assigns is not stable: a call between two operands may change it (S1-07, Q41), so
 *   such a read is spilled like a call result when a later operand contains a call. The same holds for a `var` top-level property, an array element and a
 *   `var` field (P-274), a local whose address the program takes (P-476), and the elements of a vararg literal (`listOf(n, inc())`, the key and value of a `mapOf` entry) are operands like call arguments.
 *   An operand before a spilled one is spilled too when it must be evaluated first (P-476, [FunctionLowering.operands]).
 *
 * Source offsets of the originating expression are copied to every node created here, which keeps `//line` mapping.
 * - `try` (S4-02) is handled like a `when`: as a value it gets a temporary that the body and every `catch` assign (a branch that ends in
 *   `return`, `throw`, `break` assigns nothing); the `try` itself stays an `IrTry` whose body, catches and `finally` are plain statement blocks,
 *   which IrToGo prints as a func literal with `defer` / `recover` (the closure and the control-flow flags are codegen, not IR).
 *
 * - The value of a statement-template intrinsic (`@GoIntrinsic(into = ...)` / `statement = true`, P-10, Q63 / Q82) is made from statements: `val x = xs.removeAt(0)`
 *   is `val x = xs[0]; xs = slices.Delete(...)` (the value is read before the call), `if (s.add(e))` is `val _t1 = !(e in s); s[e] = {}; if (_t1)`, `sb.append(a).append(b)`
 *   is the two statements on `sb` (the value of `append` is its receiver); see [ValueForm].
 *
 * Runs last before IR -> Go (spec 01-pipeline.md#lowering-order). Elvis/safe calls (S3-09) are
 * left alone and reported by IrToGo as unsupported. Returnable blocks only appear with inlining (S2-01).
 */
class ExpressionToStatementLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            // P-377: the casts that a dominating `is` guarantees are smart casts in IrToGo (P-344), not candidates of [FunctionLowering.hoistSites]
            val guaranteed = GuaranteedCasts.find(file)
            for (d in file.declarations) declaration(d, ctx, file, guaranteed)
        }
    }

    private fun declaration(d: IrDeclaration, ctx: GoktContext, file: IrFile, guaranteed: Set<IrTypeOperatorCall>) {
        when (d) {
            is IrSimpleFunction -> if (d.body is IrBlockBody) FunctionLowering(d, ctx, Effects(d), DeclaredNames.of(d), sites = guaranteed).run()
            is org.jetbrains.kotlin.ir.declarations.IrConstructor -> if (d.body is IrBlockBody) FunctionLowering(d, ctx, Effects(d), DeclaredNames.of(d), sites = guaranteed).run()
            is IrClass -> d.declarations.forEach { declaration(it, ctx, file, guaranteed) }
            // the body of an enum entry (`ADD { override fun apply... }`) is a class of its own (P-09, Q13); the arguments of an entry without one, a function (P-323)
            is org.jetbrains.kotlin.ir.declarations.IrEnumEntry -> d.correspondingClass?.let { declaration(it, ctx, file, guaranteed) } ?: entryArguments(d, ctx, file)
            is IrProperty -> {
                d.getter?.let { declaration(it, ctx, file, guaranteed) }
                d.setter?.let { declaration(it, ctx, file, guaranteed) }
                d.backingField?.let { initializer(it, ctx, file) }
            }
            else -> {}
        }
    }

    /**
     * The initializer of a top-level property (S1-09) is lowered like the body of a function `() -> T` that returns it. When that
     * needs no statements the initializer stays the plain expression; otherwise it becomes a block of origin
     * [GoktOrigins.INIT_FUNC] holding that function, which IrToGo prints as `var x = func() T { ...; return v }()`.
     */
    private fun initializer(field: IrField, ctx: GoktContext, file: IrFile) {
        val body = field.initializer ?: return
        val init = body.expression
        if (init is IrConst) return
        val fn = hosted(init, GoktOrigins.INIT_FUNC) ?: function("<init-${field.name}>", field.type, init, ctx, file)
        val block = fn.body as IrBlockBody
        FunctionLowering(fn, ctx, Effects(fn), DeclaredNames.of(fn)).run()
        val single = block.statements.singleOrNull() as? IrReturn
        if (single != null) { body.expression = single.value; return }
        val wrapper = IrBlockImpl(init.startOffset, init.endOffset, field.type, GoktOrigins.INIT_FUNC)
        wrapper.statements += fn
        body.expression = wrapper
    }

    /** The function that [ReturnableBlocks] already built around an initializer whose inlined bodies need statements. */
    private fun hosted(init: IrExpression, origin: IrStatementOrigin): IrSimpleFunction? = (init as? IrBlock)?.takeIf { it.origin == origin }?.statements?.singleOrNull() as? IrSimpleFunction

    private fun function(called: String, type: IrType, init: IrExpression, ctx: GoktContext, file: IrFile): IrSimpleFunction {
        val fn = ctx.irBuiltIns.irFactory.buildFun {
            name = Name.identifier(called)
            returnType = type
            startOffset = init.startOffset
            endOffset = init.endOffset
        }
        fn.parent = file
        val block = ctx.irBuiltIns.irFactory.createBlockBody(init.startOffset, init.endOffset)
        block.statements += IrReturnImpl(init.startOffset, init.endOffset, ctx.irBuiltIns.nothingType, fn.symbol, init)
        fn.body = block
        ReturnableBlocks().lowerBuilt(fn, ctx, file)
        return fn
    }

    /**
     * P-323: the constructor call of an enum entry without a body whose arguments are not all constants (`A(listOf("x").joinToString("+"))`, `A(next())`) is lowered
     * like the initializer of a top-level property, as the body of a function `<entry-A>` that returns it: the statements that its arguments need (the loop of an inlined
     * `joinToString`, the temporaries of an `if`) come before `return A(...)`, in Kotlin's order. The initializer becomes a block of origin [GoktOrigins.ENTRY_ARGS] that
     * holds the function, which ClassCodegen turns into package variables of the entry ([gokotlin.backend.codegen.entryCall]); it stays the plain call when that needs no
     * statements and every argument can stay in the tables ([gokotlin.backend.codegen.entryArgumentInTable]).
     */
    private fun entryArguments(e: org.jetbrains.kotlin.ir.declarations.IrEnumEntry, ctx: GoktContext, file: IrFile) {
        val body = e.initializerExpression ?: return
        val init = body.expression
        // a lambda argument is lowered in the argument function, which stays its parent (ClassCodegen keeps a call whose arguments are pure in the tables, P-355)
        if (init is IrFunctionAccessExpression && init.arguments.indices.all { gokotlin.backend.codegen.entryArgumentInTable(init, it, functions = false) }) return
        val fn = hosted(init, GoktOrigins.ENTRY_ARGS) ?: function("<entry-${e.name}>", init.type, init, ctx, file)
        val block = fn.body as IrBlockBody
        FunctionLowering(fn, ctx, Effects(fn), DeclaredNames.of(fn)).run()
        val call = (block.statements.singleOrNull() as? IrReturn)?.value as? IrFunctionAccessExpression
        if (call != null && call.arguments.indices.all { gokotlin.backend.codegen.entryArgumentInTable(call, it, functions = false) }) { body.expression = call; return }
        val wrapper = IrBlockImpl(init.startOffset, init.endOffset, init.type, GoktOrigins.ENTRY_ARGS)
        wrapper.statements += fn
        body.expression = wrapper
    }
}

private val TEMP = Name.identifier("_t")
/** The templates that read a list without a call of the program ([FunctionLowering.evaluation]): its size, a copy of it. */
private val READS_LIST = listOf("len(\$0)", "append([]\$T0{}, \$0...)", "append(\$R{}, \$0...)")
private val PLAIN_MAP_ACCESS = setOf("get", "getOrZero", "containsKey", "put", "set")
private val STATEMENT_ONLY = setOf("defer", "go", "send", "select")

/** The Go `range` loops of ForLoopsLowering: their condition is the collection, evaluated once (P-425). */
private val RANGE_OVER = setOf(GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY, GoktOrigins.RANGE_PAIR)

/**
 * P-243: how many locals, parameters and local functions of a top-level function (literals included) have each name. GoNames gives every local of one Kotlin
 * name the same Go name, so only a name declared once may move into the scope around its block ([FunctionLowering.flattenable]).
 */
private class DeclaredNames(private val counts: Map<Name, Int>) {
    fun unique(n: Name): Boolean = counts[n] == 1

    companion object {
        fun of(root: IrFunction): DeclaredNames {
            val counts = HashMap<Name, Int>() // lookups only
            fun add(n: Name) { counts[n] = (counts[n] ?: 0) + 1 }
            root.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { add(declaration.name); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter) { add(declaration.name); super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { add(declaration.name); super.visitSimpleFunction(declaration) }
            }, null)
            return DeclaredNames(counts)
        }
    }
}

/** P-242: where the value of a branching expression goes: each branch hands its own value there. */
private sealed interface Sink

/** Stored into [v]; [fresh]: declared right before the branches, so nothing else (a `finally`, a `catch`) can read it before they assign it. */
private class Store(val v: IrVariable, val fresh: Boolean) : Sink

/** Returned by a copy of [r] in every branch. */
private class Ret(val r: IrReturn) : Sink

/**
 * [selectBlock]: [fn] is the lambda of a `select { }` (P-232), whose statements are the cases of the Go `select`. [sites]: the guaranteed casts of the file (P-344) when
 * the interface assertions of [fn] go into statements of their own ([hoistSites], P-377); null for the function of a package variable's or enum entry's initializer,
 * which stays one expression where it can.
 */
private class FunctionLowering(
    private val fn: IrFunction, private val ctx: GoktContext, private val effects: Effects, private val declaredNames: DeclaredNames,
    private val selectBlock: Boolean = false, private val sites: Set<IrTypeOperatorCall>? = null,
) {
    private val temps = TempNames()
    private val builtIns = ctx.irBuiltIns

    fun run() {
        val body = fn.body as IrBlockBody
        // P-496: the parameter of a lambda literal `{ (a, b) -> }` that is not inlined; the components are its first statements (`a := _t1.First`)
        for (p in fn.parameters) if (p.name.asString() == "<destruct>") { p.name = Name.identifier(temps.next()); p.origin = IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
        lowerNested(body)
        inlineCopies(body)
        // P-256 (Q605): a statement after one that cannot complete (`return null` after a `select` whose every case returns) is dropped below, even when nothing else is to do
        if (!hasWork(body) && (selectBlock || body.statements.dropLast(1).none(::terminates))) return
        val out = ArrayList<IrStatement>()
        topLevel = body.statements.toList()
        if (selectBlock) selectCases(body.statements, out)
        else for (s in body.statements) { statement(s, out); if (terminates(s) || ended(out)) break }
        body.statements.clear()
        body.statements.addAll(out)
        // P-349: so does a function with pair results ([gokotlin.backend.PairResults])
        if (fn is IrSimpleFunction && (GoImplements.stubMethod(fn)?.let { GoImplements.directMulti(fn, it) } == true || gokotlin.backend.PairResults.of(fn) != null || gokotlin.backend.OptResults.of(fn))) returnInBranches(body)
        if (droppedReads) while (UnreadTemporaries().dropUnread(body)) { /* one may have been read by another only */ }
        numberTemporaries(body)
    }

    /** P-496: true once an expression was dropped because an operand never completes ([statement]); a temporary may have been read only there. */
    private var droppedReads = false

    /**
     * P-113: `return if (c) Pair(a, b) else Pair(x, y)` of a member that is the Go method with several results was lowered to `val t; if (c) t = Pair(a, b) else t = Pair(x, y); return t`. The
     * Go method returns the values, not the pair, so the `return` goes into the branches (`return a, b`) and the temporary is dropped. Only when the last two statements are that `when` and
     * the `return` of the temporary, every branch ends in an assignment to it, and nothing else uses it.
     */
    private fun returnInBranches(body: IrBlockBody) {
        val st = body.statements
        if (st.size < 3) return
        val ret = st.last() as? IrReturn ?: return
        val v = ((ret.value as? IrGetValue)?.symbol?.owner as? IrVariable)?.takeIf { it.initializer == null && it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE } ?: return
        val w = st[st.size - 2] as? IrWhen ?: return
        var sets = 0
        fun can(e: IrExpression): Boolean = when {
            e is IrSetValue && e.symbol == v.symbol -> { sets++; true }
            e is IrWhen -> e.branches.isNotEmpty() && e.branches.last() is IrElseBranch && e.branches.all { can(it.result) }
            e is IrContainerExpression && e.statements.isNotEmpty() -> (e.statements.last() as? IrExpression)?.let(::can) == true
            else -> false
        }
        if (!can(w)) return
        var uses = 0
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) uses++ }
        }, null)
        if (uses != 1) return
        fun convert(e: IrExpression): IrExpression = when (e) {
            is IrSetValue -> IrReturnImpl(e.startOffset, e.endOffset, builtIns.nothingType, fn.symbol, e.value)
            is IrWhen -> { for (b in e.branches) b.result = convert(b.result); e }
            is IrContainerExpression -> { e.statements[e.statements.lastIndex] = convert(e.statements.last() as IrExpression); e }
            else -> e
        }
        convert(w)
        st.removeAt(st.size - 1)
        st.remove(v)
    }

    /**
     * P-243: `val tmp = x` of a compiler temporary (the receiver of a safe call, the left side of an elvis, a `when` subject) is no copy when its source cannot change
     * while the temporary is read: the reads of `tmp` read `x`. The source is a parameter or a `val` of the same Go type (not a `MutableList`, whose local may be a
     * bare slice, ADR-0004), or a `var` that nothing after the copy in the same block assigns (a lambda that assigns it counts as soon as anything is called, Q41) and
     * that no lambda reads in its place. Every read of the temporary must be in the statements after it in that block, and no declaration there may hide the
     * source's name ([hidden], P-339). Literals are lowered on their own (they ran before), so they are not entered here.
     */
    private fun inlineCopies(body: IrBlockBody) {
        val reads = HashMap<IrValueSymbol, Int>() // lookups only
        val assigned = HashSet<IrValueSymbol>()
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { reads[expression.symbol] = (reads[expression.symbol] ?: 0) + 1 }
            override fun visitSetValue(expression: IrSetValue) { assigned += expression.symbol; super.visitSetValue(expression) }
        }, null)
        fun inList(st: MutableList<IrStatement>) {
            var i = 0
            while (i < st.size) {
                val v = st[i] as? IrVariable
                val source = v?.let { copySource(it) }
                if (v == null || source == null || !copyIsAlias(v, source, st, i, reads, assigned)) { i++; continue }
                val cast = v.initializer as? IrTypeOperatorCall
                val view = v.initializer as? IrCall
                val t = object : org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression {
                        if (expression.symbol != v.symbol) return expression
                        // the view call again at each read (nothing in Go: see copySource)
                        if (view != null) return view.deepCopyWithSymbols(fn)
                        val read = IrGetValueImpl(expression.startOffset, expression.endOffset, cast?.argument?.type ?: expression.type, source.symbol, expression.origin)
                        // the smart cast of the copy, at each read (it is nothing in Go: see copySource)
                        return if (cast == null) read else IrTypeOperatorCallImpl(expression.startOffset, expression.endOffset, cast.type, cast.operator, cast.typeOperand, read)
                    }
                }
                for (j in i + 1 until st.size) st[j] = st[j].transform(t, null) as IrStatement
                st.removeAt(i)
            }
        }
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitContainerExpression(expression: IrContainerExpression) { super.visitContainerExpression(expression); inList(expression.statements) }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
        }, null)
        inList(body.statements)
    }

    /** The parameter or local that the compiler temporary [v] copies (see [inlineCopies]), when it has the temporary's Go type; null otherwise. */
    private fun copySource(v: IrVariable): org.jetbrains.kotlin.ir.declarations.IrValueDeclaration? {
        if (v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.isVar || v.isLateinit) return null
        val init = v.initializer
        // `val tmp = x as T` where `x: T?` is smart cast (the safe call of a local known to be non-null): the same Go value when `null` is Go's `nil` of
        // that type (a class, an interface, a collection, a function), not for a box (`*int` -> `int`) or a type parameter
        val cast = (init as? IrTypeOperatorCall)?.takeIf { c ->
            val from = c.argument.type
            c.operator == IrTypeOperator.IMPLICIT_CAST && c.argument is IrGetValue && from.isMarkedNullable() && c.typeOperand == from.makeNotNull() && c.type == c.typeOperand &&
                !TypeMapper.isBoxed(from) && !TypeMapper.isOpt(from) && !TypeMapper.isTypeParam(from) && (TypeMapper.isNullableCollection(from) || TypeMapper.isNilable(from))
        }
        // `val tmp = xs.asList()`: a call whose Go form is its one argument (`@GoIntrinsic("$0")`, the array viewed as a list), of the same Go type
        val view = (init as? IrCall)?.takeIf { c ->
            c.arguments.size == 1 && c.arguments[0] is IrGetValue && Builtins.intrinsic(c.symbol.owner)?.let { it.target == "\$0" && it.into == null && !it.statement } == true
        }
        val read = (cast?.argument ?: view?.arguments?.get(0) ?: init) as? IrGetValue ?: return null
        val source = read.symbol.owner
        if (source !is org.jetbrains.kotlin.ir.declarations.IrValueParameter && (source !is IrVariable || source.isLateinit)) return null
        if (TypeMapper.isMutableList(v.type) || TypeMapper.isMutableList(source.type)) return null
        if (cast != null) return source.takeIf { read.type == source.type && cast.type == v.type }
        if (view != null) return source.takeIf { read.type == source.type && (TypeMapper.map(v.type)?.let { it == TypeMapper.map(source.type) } == true || arrayAsListOfSameElement(source.type, v.type)) }
        if (v.type.isMarkedNullable() != source.type.isMarkedNullable()) return null
        if (read.type != v.type) return null
        // the same Go type; a class of the user's code has none in TypeMapper (IrToGo names it), so the same IR type then
        val goType = TypeMapper.map(v.type)
        return source.takeIf { if (goType != null) goType == TypeMapper.map(source.type) else source.type == v.type }
    }

    /**
     * P-337 (MK-32): the array [array] (`Array<X>`, `Array<out X>`: a `vararg` parameter) viewed as the list [list] (`List<X>`) of the same element type is one Go slice `[]X`,
     * also for an element type that TypeMapper cannot name before code generation (a class of the program): `opts.forEach { }` over `vararg opts: Option` ranges over `opts`.
     */
    private fun arrayAsListOfSameElement(array: IrType, list: IrType): Boolean {
        fun elem(t: IrType) = ((t as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type
        if (array.isMarkedNullable() || list.isMarkedNullable() || TypeMapper.fqName(array) != "kotlin.Array" || TypeMapper.fqName(list) != "kotlin.collections.List") return false
        val a = elem(array) ?: return false
        return a == elem(list)
    }

    private fun copyIsAlias(
        v: IrVariable, source: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration, st: List<IrStatement>, at: Int,
        reads: Map<IrValueSymbol, Int>, assigned: Set<IrValueSymbol>,
    ): Boolean {
        val later = st.subList(at + 1, st.size)
        var count = 0
        var inLiteral = false
        var written = false
        val visitor = object : IrVisitorVoid() {
            var depth = 0
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) { count++; if (depth > 0) inLiteral = true } }
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == source.symbol) written = true; super.visitSetValue(expression) }
            override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
        }
        later.forEach { it.accept(visitor, null) }
        if (count != (reads[v.symbol] ?: 0)) return false
        if (hidden(v, source, later)) return false
        val shared = effects.isShared(source.symbol) // P-476 (Q1172): also a `val` or a parameter that a pointer may write
        val stable = !shared && ((source is IrVariable && !source.isVar) || (source !is IrVariable && source.symbol !in assigned))
        if (stable) return true
        return !written && !inLiteral && (!shared || !readAfterCall(v.symbol, later))
    }

    /** `k in m`, `m[k]`, `m[k] = v` of a Go map: a key that is a `String` or a primitive runs no code of the program. What the arguments run is theirs. */
    private fun isPlainMapAccess(c: IrCall): Boolean = c.symbol.owner.name.asString() in PLAIN_MAP_ACCESS && inLibraryPackage(c.symbol.owner) && Builtins.intrinsic(c.symbol.owner) != null &&
        c.arguments.size >= 2 && c.arguments[0]?.type?.let { t -> TypeMapper.fqName(t).let { it == "kotlin.collections.Map" || it == "kotlin.collections.MutableMap" } && !TypeMapper.isHashed(t) } == true &&
        c.arguments[1]?.type?.let(::isPlainValue) == true

    /** True when [v] is read in [stmts] (not in a literal) after something that may run code of the program: a branch that does not complete (`tmp ?: throw e()`) is no such place for what follows it. */
    private fun readAfterCall(v: IrValueSymbol, stmts: List<IrStatement>): Boolean {
        var called = false
        var found = false
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (called && expression.symbol == v) found = true }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitWhen(expression: IrWhen) {
                var after = false
                for (b in expression.branches) {
                    b.condition.accept(this, null)
                    val before = called
                    b.result.accept(this, null)
                    if (!cannotComplete(b.result)) after = after || called
                    called = before
                }
                called = called || after
            }
            override fun visitLoop(loop: IrLoop) { if (containsCall(loop)) called = true; super.visitLoop(loop) }
            override fun visitTry(aTry: IrTry) { if (containsCall(aTry)) called = true; super.visitTry(aTry) }
            override fun visitGetObjectValue(expression: IrGetObjectValue) { if (containsCall(expression)) called = true }
            override fun visitStringConcatenation(expression: IrStringConcatenation) { super.visitStringConcatenation(expression); if (containsCall(expression)) called = true }
            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) { super.visitMemberAccess(expression); if (if (expression is IrCall) !isPlainMapAccess(expression) && callRunsCode(expression) else containsCall(expression)) called = true }
        }
        for (st in stmts) st.accept(visitor, null)
        return found
    }

    /**
     * P-339 (Q794): true when a read of the copy [v] in [stmts] (the statements after it) would be hidden in Go by a declaration of the Go name of
     * [source] (a value, a parameter of a lambda, a local function): Go would read that declaration where the copy is replaced by [source]
     * (`w.apply { val w = Out(); write("x") }` writes to the outer `w`, not to the local). A local's Go name is its Kotlin name, made distinct per function
     * (GoNames.nameLocals), so the names are compared; a receiver (`<this>`) has a Go name that no local takes.
     *
     * Go keeps the order of the statements of a list, so a declaration hides a read when it is in an earlier statement of the list (at any depth: IrToGo
     * may splice an inlined block into the one around it, so a nested declaration can be in the Go scope of a later read) or in the same statement. A
     * statement that is a block of statements is looked into the same way (the receiver copied into the named local of an inlined lambda before the
     * lambda's own `val w`), and so is each branch of a `when` whose conditions declare nothing; any other statement counts as a whole, as lowering it may
     * put a part of it (a hoisted block) before a read in it.
     */
    private fun hidden(v: IrVariable, source: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration, stmts: List<IrStatement>): Boolean {
        if (source.name.isSpecial) return false
        val name = source.name
        fun declares(s: IrStatement): Boolean {
            var found = false
            s.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitVariable(declaration: IrVariable) { if (declaration.name == name) found = true; super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter) { if (declaration.name == name) found = true }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (declaration.name == name) found = true; super.visitSimpleFunction(declaration) }
            }, null)
            return found
        }
        fun reads(s: IrStatement): Boolean {
            var found = false
            s.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == v.symbol) found = true }
            }, null)
            return found
        }
        fun inList(list: List<IrStatement>): Boolean {
            var before = false
            for (s in list) {
                if (!reads(s)) { if (!before && declares(s)) before = true; continue }
                if (before) return true
                when {
                    s is IrContainerExpression -> if (inList(s.statements)) return true
                    // `?.let { val w = ...; it.write() }`: a branch is a Go block of its own, entered after the conditions; a declaration in a condition
                    // may be hoisted before the whole `if` (or into the `else` around a later branch), so it counts for every read
                    s is IrWhen && s.branches.none { declares(it.condition) } -> for (b in s.branches) {
                        val r = b.result
                        if (!reads(r)) continue
                        if (if (r is IrContainerExpression) inList(r.statements) else declares(r)) return true
                    }
                    declares(s) -> return true
                }
                if (declares(s)) before = true
            }
            return false
        }
        return inList(stmts)
    }

    /** The statements of the body of [fn] before lowering: a `return` among them ends the function (see [into], `lacksElse`). */
    private var topLevel: List<IrStatement> = emptyList()

    /** The lambdas of the `select { }`s of this function (not of the literals in it): their statements are statements of this function in Go. */
    private val selectBlocks: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

    /** Lambdas and local functions inside [body] are lowered as functions of their own (each recursion handles the literals nested deeper). */
    private fun lowerNested(body: IrBlockBody) {
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {}
            override fun visitCall(expression: IrCall) {
                if (SelectCalls.isSelect(expression)) (expression.arguments.singleOrNull() as? IrFunctionExpression)?.let { selectBlocks += it.function }
                super.visitCall(expression)
            }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.body is IrBlockBody) FunctionLowering(declaration, ctx, effects, declaredNames, declaration in selectBlocks, sites).run()
            }
        }, null)
    }

    /**
     * P-232: the block of `select { }`. Its case calls stay its statements (IrToGo reads them as the cases of the Go `select`); the arguments of the cases (the
     * channels, the sent values, the duration of `onAfter`) are what Go evaluates once, in source order, when the `select` is reached. When one needs statements
     * (`onAfter((if (left < 1L) 1L else left).milliseconds)`), they go into one block of origin [GoktOrigins.SELECT_ARGS] at the start, printed before the `select`.
     * Order: an argument of an earlier case that is not pure is first spilled to a temporary, so that it is still evaluated before those statements. A `val` of
     * the block is a statement of that block too, in its place; any other statement is left as it is and reported by IrToGo (S5-06).
     */
    private fun selectCases(statements: List<IrStatement>, out: MutableList<IrStatement>) {
        val scope = fn.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.symbol
        val pre = ArrayList<IrStatement>()
        val earlier = ArrayList<Pair<IrCall, Int>>() // the arguments of the cases before the one being lowered
        fun spillEarlier(later: List<IrStatement>) {
            for ((call, i) in earlier) {
                val a = call.arguments[i] ?: continue
                if (isPure(a, later)) continue
                val t = temp(a.type, a)
                t.initializer = a
                pre += t
                call.arguments[i] = read(t, a)
            }
        }
        val cases = ArrayList<IrStatement>()
        for (s in statements) {
            val call = SelectCalls.caseCall(s, scope)
            when {
                call != null -> {
                    // the arguments between the receiver and the case's block
                    for (i in 1 until call.arguments.size - 1) {
                        val a = call.arguments[i] ?: continue
                        val p = ArrayList<IrStatement>()
                        val v = value(a, p)
                        if (p.isNotEmpty()) spillEarlier(p)
                        pre += p
                        call.arguments[i] = v
                        earlier += call to i
                    }
                    cases += s
                }
                s is IrVariable -> {
                    val p = ArrayList<IrStatement>()
                    statement(s, p)
                    if (p.size > 1 || containsCall(s)) spillEarlier(p)
                    pre += p
                }
                else -> cases += s
            }
        }
        if (pre.isNotEmpty()) out += IrBlockImpl(fn.startOffset, fn.endOffset, builtIns.unitType, GoktOrigins.SELECT_ARGS, pre)
        out += cases
    }

    /**
     * Names every compiler temporary `_t1`, `_t2`, ... in order of appearance, so the numbers read top to bottom. The temporaries of the arguments of a `select`
     * (P-232) are printed before the Go `select`, in this function: they go on from its numbers instead of starting a second `_t1`.
     */
    private fun numberTemporaries(body: IrBlockBody) {
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

            override fun visitVariable(declaration: IrVariable) {
                if (declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) declaration.name = Name.identifier(temps.next())
                super.visitVariable(declaration)
            }

            override fun visitFunction(declaration: IrFunction) { // a literal numbers its own temporaries
                if (declaration in selectBlocks) declaration.body?.acceptChildren(this, null)
            }
        }, null)
    }

    // ------------------------------------------------------------ detection

    /** True when [e] contains something this pass rewrites. Untouched trees keep their exact IR. */
    private fun hasWork(e: IrElement): Boolean {
        var found = false
        val discarded = HashSet<IrCall>() // a statement-template call whose value nobody uses needs no work (identity: IrCall has no equals)
        // P-326 (MK-03): > 0 inside a `&&` / `||` that [isLogical] accepted. [hasHoist] walked all of it then (it stops nowhere in a tree without a hoist), so
        // every `&&` / `||` inside is logical too: not asking again keeps a chain of n operands linear (asking at every level walked the chain n times)
        var inLogical = 0
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (found) return
                element.acceptChildren(this, null)
            }

            override fun visitExpression(expression: IrExpression) {
                if (takesNothing(expression)) found = true else super.visitExpression(expression)
            }

            override fun visitBlockBody(body: IrBlockBody) {
                body.statements.filterIsInstance<IrCall>().forEach { discarded += it }
                super.visitBlockBody(body)
            }

            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) (expression.argument as? IrCall)?.let { discarded += it }
                // P-377: an interface assertion may go into a statement of its own ([hoistSites])
                if (sites != null && InterfaceSites.candidate(expression)) { found = true; return }
                super.visitTypeOperator(expression)
            }

            override fun visitCall(expression: IrCall) {
                if (hasValueForm(expression) && expression !in discarded) found = true else super.visitCall(expression)
            }

            override fun visitWhen(expression: IrWhen) {
                if (inLogical > 0 && isLogicalOrigin(expression)) super.visitWhen(expression)
                else if (isLogical(expression)) { inLogical++; super.visitWhen(expression); inLogical-- }
                else found = true
            }

            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE) found = true // that one is a function value, see IrToGo
            }

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                if (hasClosureHazard(evaluated(expression), isStringPlus(expression)) || expression.arguments.any { it != null && unitOperand(it) }) found = true else super.visitMemberAccess(expression)
            }

            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (hasClosureHazard(expression.arguments, stringified = true)) found = true else super.visitStringConcatenation(expression)
            }

            // P-274: the elements of a vararg literal are the operands of one Go composite literal (`[]int{n, inc()}`), the literal is one argument of its call
            override fun visitVararg(expression: IrVararg) {
                if (hasClosureHazard(varargOperands(expression))) found = true else super.visitVararg(expression)
            }

            override fun visitVariable(declaration: IrVariable) {
                if (declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) found = true else super.visitVariable(declaration)
            }

            override fun visitWhileLoop(loop: IrWhileLoop) {
                if (hasHoist(loop.condition)) found = true else super.visitWhileLoop(loop)
            }

            override fun visitDoWhileLoop(loop: IrDoWhileLoop) {
                found = true
            }

            override fun visitTry(aTry: IrTry) {
                found = true
            }

            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
        }, null)
        return found
    }

    /** True when evaluating [e] as a value needs statements before it. */
    private fun hasHoist(e: IrExpression): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (found) return
                element.acceptChildren(this, null)
            }

            override fun visitExpression(expression: IrExpression) {
                if (takesNothing(expression)) found = true else super.visitExpression(expression)
            }

            // a `&&` / `||` needs statements when one of its operands does: visiting the operands with this visitor is that question ([isLogical] here
            // asked it once per level and then walked the operands again, which doubled the work at every level of a chain: exponential, P-326 / MK-03)
            override fun visitWhen(expression: IrWhen) {
                if (isLogicalOrigin(expression) && !takesNothing(expression)) super.visitWhen(expression) else found = true
            }

            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE) found = true // that one is a function value, see IrToGo
            }

            override fun visitTry(aTry: IrTry) {
                found = true
            }

            override fun visitThrow(expression: IrThrow) {
                found = true // a statement of its own when it is a value (`error()` in an expression, S2-09)
            }

            override fun visitCall(expression: IrCall) {
                if (hasValueForm(expression)) found = true else super.visitCall(expression)
            }

            override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
                if (hasClosureHazard(evaluated(expression), isStringPlus(expression)) || expression.arguments.any { it != null && unitOperand(it) }) found = true else super.visitMemberAccess(expression)
            }

            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (hasClosureHazard(expression.arguments, stringified = true)) found = true else super.visitStringConcatenation(expression)
            }

            // P-274: the elements of a vararg literal are the operands of one Go composite literal (`[]int{n, inc()}`), the literal is one argument of its call
            override fun visitVararg(expression: IrVararg) {
                if (hasClosureHazard(varargOperands(expression))) found = true else super.visitVararg(expression)
            }

            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        }, null)
        return found
    }

    /** P-496: true when an operand of [e] is `Nothing` (`f(error("x"))`, `b && error("x")`): the operand is a statement, [divergingOperand]. */
    private fun takesNothing(e: IrExpression): Boolean = when {
        e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> false
        e is IrWhen -> e.branches.any { it.condition.type.isNothing() || isLogicalOrigin(e) && it.result.type.isNothing() }
        else -> orderedOperands(e).any { it.type.isNothing() }
    }

    /** `a && b` / `a || b` are `when` in IR and stay Go operators as long as no operand needs statements. Linear in the size of [w] (P-326). */
    private fun isLogical(w: IrWhen): Boolean = isLogicalOrigin(w) && !takesNothing(w) && w.branches.none { hasHoist(it.condition) || hasHoist(it.result) }

    private fun isLogicalOrigin(w: IrWhen): Boolean = w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR

    // ------------------------------------------------------------ interface assertions (P-377)

    /**
     * P-377 (Q880): the interface assertions of [s] ([InterfaceSites.candidate]) that Go cannot write in place are moved into temporaries right before it
     * (`val _t1 = n as Inline`, `val _t2 = x is Node`), which IrToGo declares by the assertion of the site (`_t1, _t3 := n.(Inline)`, `_, _t2 := x.(Node)`). The
     * statement then reads the temporary. Kotlin's order stays: an assertion moves only when nothing that [s] evaluates before it has an effect ([SiteScan]);
     * an `is`, `!is` or `as?` of a `val` or parameter (no effect, cannot throw, the value cannot change) moves from anywhere in [s] that is not a literal's body.
     * Not moved: the value of a variable that has the cast's type (`val i = n as Inline`, IrToGo declares it by the assertion itself), the tests that are
     * conjuncts of the first condition of an `if` (IrToGo makes them the `if`'s own statement), the casts of the conditions of later branches and of loops.
     */
    private fun hoistSites(s: IrStatement, out: MutableList<IrStatement>) {
        val guaranteed = sites ?: return
        val scan = SiteScan(guaranteed)
        when (s) {
            is IrVariable -> s.initializer?.let { init ->
                if (init is IrTypeOperatorCall && init.type == s.type && scan.isCandidate(init)) scan.expr(init.argument) else scan.expr(init)
            }
            is IrReturn -> scan.expr(s.value)
            is IrSetValue -> scan.expr(s.value)
            is IrSetField -> { s.receiver?.let { scan.expr(it) }; scan.expr(s.value) }
            is IrThrow -> scan.expr(s.value)
            is IrCall -> scan.expr(s)
            is IrTypeOperatorCall -> if (s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) scan.expr(s.argument)
            is IrWhen -> if (s.origin == IrStatementOrigin.IF || s.origin == IrStatementOrigin.WHEN || s.origin == null) {
                s.branches.firstOrNull()?.takeIf { !isElse(it) }?.let { b ->
                    // the tests that IrToGo makes the `if`'s statement stay where they are: `if _, ok := x.(I); ok && ...`
                    val parts = ArrayList<IrExpression>().also { conjunctsOf(b.condition, it) }
                    parts.forEach { c -> if (c is IrTypeOperatorCall && InterfaceSites.isTest(c) && scan.isCandidate(c)) scan.inPlace += c }
                    scan.expr(b.condition)
                }
            }
            else -> {}
        }
        if (scan.found.isEmpty()) return
        val replacement = java.util.IdentityHashMap<IrTypeOperatorCall, IrExpression>()
        val replace = object : IrElementTransformerVoid() {
            override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression =
                replacement[expression] ?: super.visitTypeOperator(expression)
        }
        // inner assertions first ([SiteScan.found] is in evaluation order): an outer one's operand reads their temporaries
        for (e in scan.found) {
            e.argument = e.argument.transform(replace, null)
            val value = if (e.operator == IrTypeOperator.NOT_INSTANCEOF)
                IrTypeOperatorCallImpl(e.startOffset, e.endOffset, builtIns.booleanType, IrTypeOperator.INSTANCEOF, e.typeOperand, e.argument) else e
            val t = buildVariable(fn, e.startOffset, e.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, value.type, isVar = false)
            t.initializer = value
            out += t
            replacement[e] = if (e.operator == IrTypeOperator.NOT_INSTANCEOF) not(read(t, e)) else read(t, e)
        }
        s.transformChildrenVoid(replace)
    }

    /** The conjuncts of `a && b && ...` (IR `when`s of origin ANDAND), in source order. */
    private fun conjunctsOf(c: IrExpression, out: MutableList<IrExpression>) {
        if (c is IrWhen && c.origin == IrStatementOrigin.ANDAND && c.branches.isNotEmpty()) {
            conjunctsOf(c.branches[0].condition, out)
            conjunctsOf(c.branches[0].result, out)
        } else out += c
    }

    /**
     * P-377: walks a statement's expressions in Kotlin's evaluation order and collects the interface assertions that may move before the statement ([found],
     * inner ones first). [clean] stays true as long as nothing evaluated so far has an effect or may throw: a read of a value, a constant, an object, a field
     * read (also by the default getter of a property with a backing field), a test or a safe cast. A call, a constructor, a cast that can fail, a string that runs
     * a `toString`, a branching expression or a block end it. In the operands that Kotlin may not evaluate (after the first of `&&` / `||`), only a test or safe
     * cast of a `val` or parameter moves: evaluating it once more than Kotlin does has no effect.
     */
    private inner class SiteScan(private val guaranteed: Set<IrTypeOperatorCall>) {
        val found = ArrayList<IrTypeOperatorCall>()
        val inPlace: MutableSet<IrTypeOperatorCall> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        private var clean = true

        fun isCandidate(e: IrTypeOperatorCall): Boolean = e !in guaranteed && InterfaceSites.candidate(e)

        fun expr(e: IrExpression) {
            when (e) {
                is IrTypeOperatorCall -> typeOperator(e)
                is IrGetValue -> if ((e.symbol.owner as? IrVariable)?.isLateinit == true) clean = false
                is IrConst, is IrGetObjectValue, is IrGetEnumValue, is IrFunctionExpression -> {}
                is IrGetField -> e.receiver?.let { expr(it) }
                is IrCall -> {
                    e.arguments.forEach { a -> a?.let { expr(it) } }
                    if (!fieldRead(e)) clean = false
                }
                is IrFunctionAccessExpression -> { e.arguments.forEach { a -> a?.let { expr(it) } }; clean = false }
                is IrStringConcatenation -> e.arguments.forEach { a -> expr(a); if (!isPlainValue(a.type)) clean = false }
                is IrVararg -> e.elements.forEach { el -> if (el is IrSpreadElement) expr(el.expression) else if (el is IrExpression) expr(el) }
                is IrWhen -> {
                    if (isLogicalOrigin(e) && e.branches.isNotEmpty()) {
                        expr(e.branches[0].condition)
                        lazy(e.branches[0].result)
                        e.branches.drop(1).forEach { b -> lazy(b.condition); lazy(b.result) }
                    }
                    clean = false
                }
                else -> clean = false
            }
        }

        private fun typeOperator(e: IrTypeOperatorCall) {
            val before = clean
            expr(e.argument)
            if (e in inPlace) return
            if (isCandidate(e)) {
                if (before || (e.operator != IrTypeOperator.CAST && stableValue(e.argument))) { found += e; clean = before; return }
            }
            when (e.operator) {
                IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.SAFE_CAST,
                IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.SAM_CONVERSION -> {}
                else -> clean = false
            }
        }

        /** An operand that Kotlin may not evaluate: only a test or safe cast of a `val` or parameter moves. */
        private fun lazy(e: IrExpression) {
            when (e) {
                is IrTypeOperatorCall -> {
                    if (e !in inPlace && e.operator != IrTypeOperator.CAST && isCandidate(e) && stableValue(e.argument)) found += e
                    else lazy(e.argument)
                }
                is IrWhen -> if (isLogicalOrigin(e)) e.branches.forEach { b -> lazy(b.condition); lazy(b.result) }
                is IrCall -> e.arguments.forEach { a -> a?.let { lazy(it) } }
                else -> {}
            }
        }

        /** A read of a `val` or regular parameter: its value is the same wherever the statement reads it. */
        private fun stableValue(e: IrExpression): Boolean = when (val v = (e as? IrGetValue)?.symbol?.owner) {
            is IrVariable -> !v.isVar && !v.isLateinit
            is org.jetbrains.kotlin.ir.declarations.IrValueParameter -> v.kind == IrParameterKind.Regular
            else -> false
        }

        /** The default getter of a property that Go reads as a field ([isFieldRead]), not a `lateinit` one (its read throws before the first assignment). */
        private fun fieldRead(c: IrCall): Boolean {
            val f = c.symbol.owner
            if (!isFieldRead(f)) return false
            val property = (if (f.isFakeOverride) f.resolveFakeOverride() else f)?.correspondingPropertySymbol?.owner ?: return false
            return !property.isLateinit
        }
    }

    // ------------------------------------------------------------ statements

    private fun statement(s: IrStatement, out: MutableList<IrStatement>) {
        val from = out.size
        lowerStatement(s, out)
        // P-496: a part of [s] that never completes after it was lowered (`return xs.first { fail() }`: the loop has no `break` any more): what follows it is dropped, as [ended] does for the next statements
        for (k in from until out.size - 1) if (terminates(out[k])) {
            while (out.size > k + 1) out.removeAt(out.size - 1)
            droppedReads = true
            break
        }
    }

    /** True when the statement before the end of [out] never completes, so that nothing after it runs. */
    private fun ended(out: List<IrStatement>): Boolean = out.lastOrNull()?.let(::terminates) == true

    private fun lowerStatement(s: IrStatement, out: MutableList<IrStatement>) {
        // P-496: an operand that never completes ends the statement: what Kotlin evaluates before it, then the operand; the expression around it never has a value
        (s as? IrExpression)?.let(::divergingOperand)?.let { (before, last) ->
            droppedReads = true
            for (b in before) if (!isPureValue(b)) statement(b, out)
            statement(last, out)
            return
        }
        hoistSites(s, out)
        when (s) {
            is IrVariable -> {
                // a variable initialised by a `Nothing` expression (`val s: String = error(...)`) is unreachable: its initializer is a statement
                val init = s.initializer
                if (init != null && neverCompletes(init)) { statement(init, out); return }
                // `val x = xs.removeAt(0)`: the variable takes the value read before the call, the call follows it
                if (init is IrCall && hasValueForm(init)) {
                    val form = valueForm(init, out)
                    if (form.before != null) { s.initializer = form.before; out += s; out += init; return }
                    s.initializer = form.after
                    out += init
                    out += s
                    return
                }
                // P-337 (MK-31): `val l = src ?: SegmentList().also { src = it }` is `l := src; if l == nil { l = NewSegmentList(); src = l }`
                if (init != null && (elvisIntoVal(s, init, out) || elvisJumpIntoVal(s, init, out))) return
                // P-141: `val x: T? = if (c) a else b` / `when` (also as the value of an inlined block, `withTimeoutOrNull`): the variable is declared first and the branches assign it, no result temporary that is copied to it
                if (s.origin == IrDeclarationOrigin.DEFINED && init != null && assignableWhen(init, s.type)?.let { jumpingElse(it) == null } == true) {
                    declareThenAssign(s, init, out)
                    return
                }
                val before = out.size
                s.initializer?.let { s.initializer = value(it, out) }
                nameHoistedAfter(s, out, before)
                out += s
            }
            // P-242: `x = if (c) a else b` assigns `x` in the branches (the assignment is the last thing each path does, as in Kotlin)
            is IrSetValue -> if (s.symbol.owner is IrVariable && pushable(s.value, forReturn = false) && tailWhen(s.value)?.let { jumpingElse(it) } == null) {
                into(s.value, Store(s.symbol.owner as IrVariable, fresh = false), out)
            } else { s.value = value(s.value, out); out += s }
            is IrSetField -> { s.value = value(s.value, out); out += s }
            // a return of a `Nothing` value (`fun f(): Int = TODO()`) is unreachable: the value is a statement, the return is dropped
            is IrReturn -> if (neverCompletes(s.value)) statement(s.value, out)
            // P-337 (MK-31): `return a ?: B().also { a = it }` is `_t1 := a; if _t1 == nil { _t1 = B(); a = _t1 }; return _t1` (no second temporary for `it`)
            else if (elvisAssign(s.value)?.let { aliasedTail(it.rhs, it.type) != null } == true) { s.value = value(s.value, out); out += s }
            // P-242: `return if (c) a else b` is `if c { return a }; return b`, no result temporary
            else if (pushesReturn(s)) into(s.value, Ret(s), out, lacksElse = topLevel.any { it === s })
            else {
                s.value = value(s.value, out)
                // P-143 (B1): `fun f(xs: List<Int>) = xs.forEach { println(it) }`: what is left of the inlined call is a block (the inliner's argument container) or the
                // loop of type Unit; it is a statement of the function, as in the block body `{ xs.forEach { } }`, and the return keeps no value
                val v = s.value
                if ((v is IrContainerExpression || v is IrLoop) && v.type.isUnit() && (s.returnTargetSymbol.owner as? IrSimpleFunction)?.returnType?.isUnit() == true) {
                    statement(v, out)
                    s.value = unitValue(v)
                }
                out += s
            }
            is IrThrow -> { s.value = value(s.value, out); out += s }
            is IrTypeOperatorCall ->
                if (s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) statement(s.argument, out)
                else out += value(s, out)
            is IrWhen -> whenStmt(s, null, out)
            is IrTry -> tryStmt(s, null, out)
            is IrContainerExpression -> container(s, out)
            is IrWhileLoop -> whileLoop(s, out)
            is IrDoWhileLoop -> doWhileLoop(s, out)
            is IrBreak, is IrContinue -> out += s
            is IrConst, is IrGetValue -> {} // a value without effect
            is IrGetField -> s.receiver?.let { statement(it, out) } // P-496: `p.copy(b = error("x"))` reads `p.a` for the call that never happens
            // a statement-template call whose value is dropped stays the one statement (its operands may still need statements)
            is IrCall -> if (hasValueForm(s)) { operands(s.arguments, out); beforeList(s, out); out += s } else { val v = value(s, out); if (!hasNoEffect(v)) out += v }
            is IrExpression -> { val v = value(s, out); if (!hasNoEffect(v)) out += v }
            else -> out += s
        }
    }

    /** The `when` that [e] is, or that ends the plain block [e] (no statement before it never completes), when it is a branching value of type [type] with an `else`. */
    private fun assignableWhen(e: IrExpression, type: IrType): IrWhen? = when {
        // P-414 (Q808): a `when` whose branches do not fit its own type but fit the variable's (`val w: Any? = if (r == null) l else 3`) assigns the variable too
        e is IrWhen -> e.takeIf { !isLogical(it) && !it.type.isNothing() && it.type != builtIns.unitType && (it.type == type || (branchesMisfit(it, it.type) && !branchesMisfit(it, type))) && it.branches.any { b -> b is IrElseBranch } && hasHoist(it) }
        e is IrContainerExpression && e.statements.isNotEmpty() && e.statements.dropLast(1).none { st -> st is IrExpression && neverCompletes(st) } ->
            (e.statements.last() as? IrExpression)?.let { assignableWhen(it, type) }
        else -> null
    }

    /** The `when` that [e] is or that ends the plain block [e]. */
    private fun tailWhen(e: IrExpression): IrWhen? = when (e) {
        is IrWhen -> e
        is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::tailWhen)
        else -> null
    }

    /** P-242: a `return` whose value is a `when` (not of a function without result) returns in its branches. */
    private fun pushesReturn(r: IrReturn): Boolean {
        val target = r.returnTargetSymbol.owner as? IrFunction ?: return false
        return !target.returnType.isUnit() && !target.returnType.isNothing() && pushable(r.value, forReturn = true)
    }

    private fun declareThenAssign(v: IrVariable, e: IrExpression, out: MutableList<IrStatement>) {
        if (e is IrContainerExpression) {
            for (st in e.statements.dropLast(1)) statement(st, out)
            declareThenAssign(v, e.statements.last() as IrExpression, out)
            return
        }
        v.initializer = null
        out += v
        whenStmt(e as IrWhen, Store(v, fresh = true), out)
    }

    /**
     * `val titles = xs.filter { }.map { }`: the value is the last local that the hoisted blocks declared (`result_1`), named for being that value. It takes the name of [v], which IrToGo
     * then prints as the same Go variable (a `val` that copies a local of its own name declares nothing), so the chain is the loops that fill `titles`, not `titles := result_1` (P-138).
     */
    private fun nameHoistedAfter(v: IrVariable, out: List<IrStatement>, from: Int) {
        val r = (v.initializer as? IrGetValue)?.symbol?.owner as? IrVariable ?: return
        if (v.isVar || (from until out.size).none { out[it] === r } || r.origin != IrDeclarationOrigin.DEFINED || v.origin != IrDeclarationOrigin.DEFINED) return
        if (r.name.asString().startsWith("_t") || r.name.asString().startsWith("<") || v.name.asString().startsWith("_t") || v.name.asString().startsWith("<")) return
        // [r] is one of the locals that this initializer hoisted (not a variable of the user), and the declaration of [v] is its only reader: the name was claimed against the user's variables
        if (!sameGoType(r.type, v.type)) return
        // P-143: a value of a fused loop (named after the next lambda's parameter, `it_1`) that is the user's local of the lambda before it (`var score = 0; ...; score`)
        // takes that local's name: the local is the value, nothing writes it after the lambda (the gate admits no closures)
        if (FusedLocals.keepsName(v) && !FusedLocals.isFused(r) && !TypeMapper.isMutableList(r.type)) { v.name = r.name; return }
        HoistedNames.renamed(r, r.name)
        r.name = v.name
    }

    /** [from] is [to], or a subtype of it with the same nullability (`MutableList<String>` held as `List<String>`: both are the slice). */
    private fun sameGoType(from: IrType, to: IrType): Boolean =
        from == to || (from.isMarkedNullable() == to.isMarkedNullable() && to.classOrNull?.let { from.isSubtypeOfClass(it) } == true)

    /**
     * A statement after which the code is unreachable: an expression of type `Nothing` (`throw`, `return`, `error()`), or a variable that
     * such an expression initialises. The statements after it are dropped, so Go sees no unreachable code (vet) after a `panic`.
     */
    private fun terminates(s: IrStatement): Boolean = when (s) {
        is IrVariable -> s.initializer?.let(::neverCompletes) == true
        is IrExpression -> neverCompletes(s)
        else -> false
    }

    /**
     * True when [e] never completes: its type is `Nothing`, or it is a `throw`, or a block whose last statement is one (the inliner
     * types the body of `TODO()` in `fun f(): Int = TODO()` as `Unit`).
     */
    private fun neverCompletes(e: IrExpression): Boolean = cannotComplete(e)

    /**
     * A comparison or negation of constants and reads, whose value nobody uses: `index >= 0` left over when an inlined function's
     * result is discarded (`list.remove(x)` as a statement). Go rejects such an expression statement.
     */
    private fun hasNoEffect(e: IrExpression): Boolean = when (e) {
        is IrConst, is IrGetValue -> true
        // P-337 (MK-30): also the Go map index `m[k]` (the `getOrZero` of a `getOrPut` whose value is dropped), which runs no code and cannot fail
        is IrCall -> (Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.Operator || mapIndexForm(e) == true) && e.arguments.all { it != null && hasNoEffect(it) }
        else -> false
    }

    /** P-496: an operand whose evaluation nobody can see: a constant, a variable, a function literal or reference, `Unit`. */
    private fun isPureValue(e: IrExpression): Boolean = hasNoEffect(e) || e is IrFunctionExpression || e is IrFunctionReference || (e is IrGetObjectValue && e.type.isUnit())

    private fun container(c: IrContainerExpression, out: MutableList<IrStatement>) {
        incrementOf(c)?.let { out += it; return }
        // a user block only needs Go braces when it declares something (a `do { } while` is wrapped in a block of its own)
        if (c is IrBlock && (c.origin == null || (c.origin == GoktOrigins.TAIL_BODY && !flattenable(c))) && c.statements.any { it is IrVariable }) {
            val inner = ArrayList<IrStatement>()
            for (s in c.statements) { statement(s, inner); if (terminates(s) || ended(inner)) break }
            out += IrBlockImpl(c.startOffset, c.endOffset, builtIns.unitType, null, inner)
        } else {
            for (s in c.statements) { statement(s, out); if (terminates(s) || ended(out)) break }
        }
    }

    /**
     * `i++` / `i--` / `++i` / `--i` whose value is unused collapse to the single assignment `i = i.inc()` (which IrToGo prints as
     * `i++`). Postfix: `{ val tmp = i; i = tmp.inc(); tmp }`, the temporary read inside `inc` becomes a read of `i`.
     * Prefix: `{ i = i.inc(); i }`.
     */
    private fun incrementOf(c: IrContainerExpression): IrStatement? {
        val st = c.statements
        when (c.origin) {
            IrStatementOrigin.POSTFIX_INCR, IrStatementOrigin.POSTFIX_DECR -> {
                val tmp = st.getOrNull(0) as? IrVariable ?: return null
                val init = tmp.initializer ?: return null
                val set = st.getOrNull(1) ?: return null
                if (st.size != 3 || (st[2] as? IrGetValue)?.symbol != tmp.symbol) return null
                val call: IrCall
                when {
                    set is IrSetValue && init is IrGetValue && init.symbol == set.symbol -> call = set.value as? IrCall ?: return null
                    set is IrCall && isDefaultSetter(set) && init is IrCall && isGetterOf(init, set) -> call = set.arguments.last() as? IrCall ?: return null
                    else -> return null
                }
                if ((call.arguments[0] as? IrGetValue)?.symbol != tmp.symbol) return null
                // `{ val tmp = i; i = tmp.inc(); tmp }` -> `i = i.inc()`: the temporary read becomes a read of the variable itself
                call.arguments[0] = if (init is IrGetValue) IrGetValueImpl(init.startOffset, init.endOffset, init.type, init.symbol, null) else init
                return set
            }
            IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.PREFIX_DECR -> {
                val set = st.getOrNull(0) ?: return null
                if (st.size != 2) return null
                return when {
                    set is IrSetValue && (st[1] as? IrGetValue)?.symbol == set.symbol -> set
                    set is IrCall && isDefaultSetter(set) && (st[1] as? IrCall)?.let { isGetterOf(it, set) } == true -> set
                    else -> null
                }
            }
            else -> return null
        }
    }

    private fun isDefaultSetter(c: IrCall): Boolean =
        Builtins.classify(c.symbol.owner, c.arguments.size) is CalleeKind.PropertyWrite || isMemberDefault(c.symbol.owner) && c.symbol.owner.correspondingPropertySymbol?.owner?.setter === c.symbol.owner

    private fun isMemberDefault(f: IrSimpleFunction) = f.parent is IrClass && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR

    /** [get] reads the property that the setter call [set] writes (both default accessors of a property; a member's on the same receiver variable). */
    private fun isGetterOf(get: IrCall, set: IrCall): Boolean {
        val g = get.symbol.owner.correspondingPropertySymbol
        if (g == null || g != set.symbol.owner.correspondingPropertySymbol) return false
        if (isMemberDefault(get.symbol.owner)) {
            val a = get.arguments[0] as? IrGetValue ?: return false
            val b = set.arguments[0] as? IrGetValue ?: return false
            return a.symbol == b.symbol && g.owner.getter === get.symbol.owner
        }
        return Builtins.classify(get.symbol.owner, get.arguments.size) is CalleeKind.PropertyRead
    }

    private fun whileLoop(w: IrWhileLoop, out: MutableList<IrStatement>) {
        val condPre = ArrayList<IrStatement>()
        val cond = value(w.condition, condPre)
        val body = w.body?.let { countingLoopBody(w, it) ?: loopBody(it) }
        // P-425 (Q1080): the condition of a Go `range` loop is its collection, evaluated once before the first element (Kotlin's `iterator()` call, Go's
        // `range` operand): its statements (`_t1 := xs[0]` of `for (o in listOf(xs[0], Note(listOf("a"))))`) precede the loop. The `while (true)` form
        // below is for a condition tested before every iteration; on a range loop it put them where IrToGo reads the loop variables.
        if (w.origin in RANGE_OVER) {
            out += condPre
            w.condition = cond
            w.body = body
            out += w
            return
        }
        if (condPre.isEmpty()) {
            w.condition = cond
            w.body = body
            out += w
            return
        }
        // while (true) { <condPre>; if (!cond) break; <body> }: the condition is re-evaluated every iteration
        val exit = IrWhenImpl(cond.startOffset, cond.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        exit.branches += IrBranchImpl(cond.startOffset, cond.endOffset, not(cond), IrBreakImpl(cond.startOffset, cond.endOffset, builtIns.nothingType, w))
        val stmts = ArrayList<IrStatement>(condPre)
        stmts += exit
        if (body is IrContainerExpression) stmts += body.statements else if (body != null) stmts += body
        w.condition = IrConstImpl(w.condition.startOffset, w.condition.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
        w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
        out += w
    }

    /**
     * `do { body } while (cond)` -> `do { body; <cond statements>; if (!cond) break } while (true)`, printed as `for { ... }`.
     * The condition may read variables declared in the body, which is why the test sits inside the same scope. A `continue`
     * would skip the test, so a loop with one keeps its test in the loop header when it can ([GoktOrigins.DO_WHILE_FOR]) and
     * otherwise marks where the test begins ([GoktOrigins.DO_WHILE_GOTO]), for a label that the `continue` jumps to.
     */
    private fun doWhileLoop(w: IrDoWhileLoop, out: MutableList<IrStatement>) {
        val stmts = ArrayList<IrStatement>()
        val body = w.body?.let { loopBody(it) }
        if (body is IrContainerExpression) stmts += body.statements else if (body != null) stmts += body
        val pre = ArrayList<IrStatement>()
        val ends = cannotComplete(w.condition) // P-496: `do { } while (error("x"))` runs once
        val cond = if (ends) { statement(w.condition, pre); unitValue(w) } else value(w.condition, pre)
        if (isTrueConst(cond)) {
            stmts += pre
        } else if (!continues(w, stmts)) {
            stmts += pre
            if (!ends) stmts += exitIfNot(cond, w)
            w.origin = GoktOrigins.DO_WHILE
        } else if (pre.isEmpty() && !readsAnyOf(cond, stmts.filterIsInstance<IrVariable>())) {
            w.origin = GoktOrigins.DO_WHILE_FOR
            w.condition = cond
            w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
            out += w
            return
        } else {
            val inner = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, GoktOrigins.DO_WHILE_BODY, ArrayList(stmts))
            stmts.clear()
            stmts += inner
            stmts += pre
            if (!ends) stmts += exitIfNot(cond, w)
            w.origin = GoktOrigins.DO_WHILE_GOTO
        }
        w.condition = IrConstImpl(w.condition.startOffset, w.condition.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
        w.body = IrBlockImpl(w.startOffset, w.endOffset, builtIns.unitType, null, stmts)
        out += w
    }

    private fun exitIfNot(cond: IrExpression, w: IrDoWhileLoop): IrStatement {
        val exit = IrWhenImpl(cond.startOffset, cond.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        exit.branches += IrBranchImpl(cond.startOffset, cond.endOffset, not(cond), IrBreakImpl(cond.startOffset, cond.endOffset, builtIns.nothingType, w))
        return exit
    }

    /** True when a `continue` of [loop] is in [body]; a lambda or a local class has jumps of its own. */
    private fun continues(loop: IrLoop, body: List<IrStatement>): Boolean {
        var found = false
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitContinue(jump: IrContinue) { if (jump.loop === loop) found = true }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
        }
        body.forEach { it.accept(visitor, null) }
        return found
    }

    private fun readsAnyOf(e: IrExpression, vars: List<IrVariable>): Boolean {
        if (vars.isEmpty()) return false
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (vars.any { it.symbol == expression.symbol }) found = true }
        }, null)
        return found
    }

    private fun not(e: IrExpression): IrExpression {
        val call = IrCallImpl(e.startOffset, e.endOffset, builtIns.booleanType, builtIns.booleanNotSymbol, 0, IrStatementOrigin.EXCL, null)
        call.arguments[0] = e
        return call
    }

    private fun loopBody(body: IrExpression): IrExpression {
        if (!hasWork(body)) return body
        val stmts = ArrayList<IrStatement>()
        into(body, null, stmts)
        return IrBlockImpl(body.startOffset, body.endOffset, builtIns.unitType, null, stmts)
    }

    /**
     * P-191: the body of a counting loop ([GoktOrigins.RANGE_FOR], [GoktOrigins.RANGE_FOR_GUARDED]) ends with its step (and the next test of a guarded loop), which
     * IrToGo prints as the post statement of the Go `for` header. A user body that ends in `return`, `throw`, `break` or `continue` makes them unreachable *in the
     * body*, but not in Go: `continue` still runs the post statement. So they are kept: the user statements are lowered as before (what follows a jump in them is
     * dropped as anywhere), then the step is appended. Null for any other loop, or a body without that tail (left to [loopBody]).
     */
    private fun countingLoopBody(w: IrWhileLoop, body: IrExpression): IrExpression? {
        if (w.origin != GoktOrigins.RANGE_FOR && w.origin != GoktOrigins.RANGE_FOR_GUARDED) return null
        if (!hasWork(body)) return null
        val all = (body as? IrContainerExpression)?.statements ?: return null
        val tail = if (w.origin == GoktOrigins.RANGE_FOR_GUARDED) 2 else 1
        if (all.size < tail || all.takeLast(tail).zip(listOf(GoktOrigins.RANGE_NEXT, GoktOrigins.RANGE_STEP).takeLast(tail)).any { (s, o) -> (s as? IrSetValue)?.origin != o }) return null
        // as [into] lowers the whole body (each statement on its own, nothing after a jump), but the tail stays
        val stmts = ArrayList<IrStatement>()
        for (s in all.dropLast(tail)) { statement(s, stmts); if (terminates(s) || ended(stmts)) break }
        for (s in all.takeLast(tail)) statement(s, stmts)
        return IrBlockImpl(body.startOffset, body.endOffset, builtIns.unitType, null, stmts)
    }

    // ------------------------------------------------------------ values

    /** Lowers [e] used as a value: statements it needs are appended to [pre]; the result is a pure-after-[pre] expression. */
    private fun value(e: IrExpression, pre: MutableList<IrStatement>): IrExpression {
        if (!hasHoist(e)) return e
        if (divergingOperand(e) != null) { statement(e, pre); return unitValue(e) }
        elvisAssign(e)?.let { return elvisValue(it, pre) }
        return when (e) {
            is IrWhen -> {
                if (isLogical(e)) e
                else if (e.type.isNothing() || e.type == builtIns.unitType) { whenStmt(e, null, pre); unitValue(e) }
                // P-242/P-243: `f(s ?: return)`: the branches that jump are a statement, the value is the `else`'s, no temporary
                else if (jumpingElse(e) != null) {
                    val last = e.branches.last()
                    whenStmt(withoutElse(e), null, pre)
                    // the value is the `when`'s: the `else` of an elvis is the nullable temporary itself (`tmp`, not `tmp as T`); the old temporary of the
                    // `when`'s type narrowed it, here the cast does
                    val v = value(last.result, pre)
                    if (v.type == e.type) v
                    else if (misfits(v.type, e.type)) fitted(v, e.type, pre)
                    else IrTypeOperatorCallImpl(v.startOffset, v.endOffset, e.type, IrTypeOperator.IMPLICIT_CAST, e.type, v)
                }
                else {
                    // P-414 (Q808): a branch whose value has another Go type than the `when` (a smart cast the IR does not spell, `if (r == null) l else 3`
                    // typed `Int?` after `r = l`) makes the temporary the common type `Any?` (Go `any`); its read is the `when`'s type again
                    val common = branchesMisfit(e, e.type)
                    val t = temp(if (common) builtIns.anyNType else e.type, e)
                    pre += t
                    whenStmt(e, Store(t, fresh = true), pre)
                    if (common) fitted(read(t, e), e.type, pre) else read(t, e)
                }
            }
            is IrTry -> {
                if (e.type.isNothing() || e.type == builtIns.unitType) { tryStmt(e, null, pre); unitValue(e) }
                else {
                    val t = temp(e.type, e)
                    pre += t
                    tryStmt(e, Store(t, fresh = true), pre)
                    read(t, e)
                }
            }
            is IrThrow -> { statement(e, pre); unitValue(e) }
            is IrContainerExpression -> {
                if (e.statements.isEmpty()) return unitValue(e)
                for (s in e.statements.dropLast(1)) { statement(s, pre); if (terminates(s) || ended(pre)) return unitValue(e) }
                when (val last = e.statements.last()) {
                    is IrExpression -> value(last, pre)
                    else -> { statement(last, pre); unitValue(e) }
                }
            }
            // P-448 (MQ-013): the last statement of an inlined `Unit` function where the call is a value (`fun show(id: String) = withBox(id) { }`): its own value (the `Unit?` of
            // `boxes[id]?.let(block)`) is dropped, so it is a statement and needs no temporary
            is IrTypeOperatorCall ->
                if (e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT && e.argument.let { it is IrContainerExpression || it is IrWhen || it is IrTry }) { statement(e, pre); unitValue(e) }
                else { e.argument = value(e.argument, pre); e }
            is IrStringConcatenation -> {
                val args = e.arguments.toMutableList<IrExpression?>()
                operands(args, pre, stringified = true)
                e.arguments.clear()
                e.arguments.addAll(args.filterNotNull())
                e
            }
            is IrCall -> {
                if (!hasValueForm(e)) {
                    val place = addressRead(e)
                    if (place == null) operands(e.arguments, pre, isStringPlus(e))
                    else {
                        val args = evaluated(e).toMutableList()
                        operands(args, pre)
                        if (place is IrCall) place.arguments[0] = args[0]
                        args[0] = place
                        args.forEachIndexed { i, a -> e.arguments[i] = a }
                    }
                    e
                }
                else {
                    val form = valueForm(e, pre)
                    if (form.before == null) { pre += e; form.after!! }
                    else {
                        val t = temp(form.before.type, form.before)
                        t.initializer = form.before
                        pre += t
                        pre += e
                        read(t, e)
                    }
                }
            }
            is IrMemberAccessExpression<*> -> { operands(e.arguments, pre); e }
            is IrVararg -> {
                // P-262 (GK-101): an element written `a to b` is two operands, its key and its value: making the Pair runs nothing, so an earlier entry of a map
                // literal is spilled as its key and value where the order needs it (constants and pure reads not at all), never as a Pair variable, which the map
                // literal intrinsic could not read as an entry (`mapOf("a" to "x", "env" to r.query("env"))` with an inline `query` that has a local)
                val pairs = e.elements.map { el -> (el as? IrCall)?.takeIf { isKotlinTo(it) } }
                val parts = varargOperands(e).toMutableList<IrExpression?>()
                operands(parts, pre)
                var k = 0
                e.elements.forEachIndexed { i, el ->
                    val pair = pairs[i]
                    if (pair != null) { pair.arguments[0] = parts[k++]; pair.arguments[1] = parts[k++] }
                    else {
                        val v = parts[k++]!!
                        if (el is IrSpreadElement) el.expression = v else e.elements[i] = v
                    }
                }
                e
            }
            else -> e
        }
    }

    /**
     * Evaluation order: operands before the last one that needs statements are spilled unless they are pure. A read that a call may
     * change ([readsClosureVar]: a `var` a closure assigns, a variable that a pointer may write, a `var` property or field, an array element) is also spilled when a later operand calls something:
     * Go leaves the order of such a read and the call unspecified (gc reads after the call), Kotlin reads first.
     *
     * P-476 (Q1170): a spilled operand is evaluated before the whole expression, so an earlier one that must come before it ([mustPrecede]) is spilled too:
     * `f(e(a), a.x, g(a))` is `_t1 := e(a); _t2 := a.X; f(_t1, _t2, g(a))`. The operands are therefore decided from the last one to the first.
     */
    private fun operands(args: MutableList<IrExpression?>, pre: MutableList<IrStatement>, stringified: Boolean = false) {
        val parts = args.map { a -> ArrayList<IrStatement>().let { p -> p to a?.let { unitArgument(value(it, p), p) } } }
        val last = parts.indexOfLast { it.first.isNotEmpty() }
        val lastCall = parts.indexOfLast { p -> p.second?.let { operandRunsCode(it, stringified) } == true }
        val spill = BooleanArray(parts.size)
        var spilled = 0 // what the evaluation of the later operands that are spilled reads and does ([evaluation])
        for (i in parts.indices.reversed()) {
            val r = parts[i].second ?: continue
            spill[i] = (i < last && !isPure(r, parts.drop(i + 1).flatMap { it.first })) || (i < lastCall && readsClosureVar(r, stringified)) ||
                (spilled != 0 && Effects.mustPrecede(evaluation(r, stringified), spilled))
            if (spill[i]) spilled = spilled or evaluation(r, stringified)
        }
        for ((i, part) in parts.withIndex()) {
            pre += part.first
            var r = part.second
            if (r != null && spill[i]) {
                val t = temp(r.type, r)
                t.initializer = r
                pre += t
                r = read(t, r)
            }
            args[i] = r
        }
    }

    /**
     * P-476 (Q1173): [c] writes a local list that a lambda or local function makes another slice (`xs = append(xs, g())`, `xs[0] = g()` where `g` appends to `xs`). Go does not say whether `xs` is
     * read before the calls of the other operands or after them, so an operand that runs code is evaluated in a statement of its own ([out]), and the ones before it that it may change.
     */
    private fun beforeList(c: IrCall, out: MutableList<IrStatement>) {
        val list = (c.arguments.firstOrNull() as? IrGetValue)?.symbol ?: return
        if (!effects.isChangedInside(list) || Builtins.intrinsic(c.symbol.owner)?.into == null) return
        val last = c.arguments.indexOfLast { it != null && containsCall(it) }
        for (i in 1..last) {
            val a = c.arguments[i] ?: continue
            if (a is IrConst || !(containsCall(a) || readsClosureVar(a))) continue
            val t = temp(a.type, a)
            t.initializer = a
            out += t
            c.arguments[i] = read(t, a)
        }
    }

    /**
     * P-476: the receiver of the pointer-receiver method [e] of a named non-struct Go type, when it is a variable or a field: Go takes its address (`c.Level.UnmarshalText(b)` is
     * `(&c.Level).UnmarshalText(b)`), so its value is not read before the arguments, and a copy of it in a temporary would be what the method changes.
     */
    private fun addressRead(e: IrExpression): IrExpression? = (e as? IrCall)?.takeIf { !Effects.isPtr(it) }?.let(::addressOperand)?.takeIf { r ->
        r is IrGetValue || (r is IrCall && r.arguments.size == 1 && isFieldRead(r.symbol.owner))
    }

    /** What Go evaluates as the operands of [e], in order: its arguments, of an [addressRead] only the object whose field it is. */
    private fun evaluated(e: IrMemberAccessExpression<*>): List<IrExpression?> {
        val place = addressRead(e) ?: return e.arguments
        return listOf((place as? IrCall)?.arguments?.get(0)) + e.arguments.drop(1)
    }

    /** The bits of [Effects] of the operand [e]. What runs code of the program is [operandRunsCode], which knows the Go forms that are no call (a map index, an object without an initialiser). */
    private fun evaluation(e: IrExpression, stringified: Boolean): Int {
        if (e is IrCall && e.arguments.size == 1) {
            // `len(xs)` and the copy `append([]T{}, xs...)` only read the list: they change nothing and cannot fail
            if (Builtins.intrinsic(e.symbol.owner)?.let { it.into == null && READS_LIST.any(it.target::startsWith) } == true) return evaluation(e.arguments[0]!!, false) or Effects.SHARED
            // a `val` field of a smart cast `val`, which [isStableField] leaves to the cast's Go form
            val receiver = (e.arguments[0] as? IrTypeOperatorCall)?.takeIf { it.operator == IrTypeOperator.IMPLICIT_CAST && it.argument is IrGetValue }
            if (receiver != null && isStableField(e.deepCopyWithSymbols(fn).also { it.arguments[0] = receiver.argument })) return 0
        }
        if (operandRunsCode(e, stringified)) return effects.of(e) or Effects.RUNS
        if (e is IrGetObjectValue || (e is IrCall && Effects.isPtr(e) && e.arguments[0] is IrGetValue)) return 0
        if (e is IrCall && GoSlices.isPlace(e)) return e.arguments.fold(0) { b, a -> if (a == null) b else b or evaluation(a, false) } // the address of a Go slice field
        val bits = effects.of(e)
        return if (bits and Effects.RUNS == 0) bits else bits and Effects.RUNS.inv() or Effects.SHARED or Effects.FAILS
    }

    /**
     * P-414 (Q1022): an operand of type `Unit` that runs code (`resultSuccess(check(a, b))` of an inlined `runCatching { check(a, b) }`, `println(f())`): Go has no
     * value of a function without result, so the call is a statement of its own and the operand is the value `Unit` (`struct{}{}`, D9).
     */
    private fun unitOperand(e: IrExpression): Boolean = e.type.isUnit() && !statementOnly(e) &&
        (e is IrCall || (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT))

    /** `defer`, `go`, `send` and `select` of the dialect are statements (S5-05): used as a value they keep their diagnostic in IrToGo, never hoisted. */
    private fun statementOnly(e: IrExpression): Boolean {
        val callee = (e as? IrCall)?.symbol?.owner ?: return false
        return (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" &&
            callee.name.asString() in STATEMENT_ONLY
    }

    /**
     * P-414 (Q1022): the value [v] of an operand, or `Unit` after [v] went into [pre] as a statement ([unitOperand]); the read of a `Unit` property that is a
     * field runs nothing and is dropped.
     */
    private fun unitArgument(v: IrExpression, pre: MutableList<IrStatement>): IrExpression {
        if (!unitOperand(v)) return v
        if (!(v is IrCall && isFieldRead(v.symbol.owner) && v.arguments.all { it == null || it is IrGetValue })) pre += v
        return unitValue(v)
    }

    /** P-262: Kotlin's `a to b` with both arguments (not a `to` of the user's code, which may run anything): it only makes the Pair. */
    private fun isKotlinTo(c: IrCall): Boolean =
        c.arguments.size == 2 && c.arguments.all { it != null } && c.symbol.owner.kotlinFqName.asString() == "kotlin.to"

    /**
     * The operands of the vararg literal [v] in Kotlin's order (P-262, P-274): an element, the array of a spread element, or the key and the value of an element
     * written `a to b`. Go evaluates them as the operands of one composite literal, so [hasClosureHazard] and [operands] look at them, not at the literal as a whole.
     */
    private fun varargOperands(v: IrVararg): List<IrExpression> = v.elements.flatMap { el ->
        val pair = (el as? IrCall)?.takeIf { isKotlinTo(it) }
        when {
            pair != null -> listOf(pair.arguments[0]!!, pair.arguments[1]!!)
            el is IrSpreadElement -> listOf(el.expression)
            else -> listOf(el as IrExpression)
        }
    }

    /**
     * True when an operand reads something a call may change ([readsClosureVar]) and a later operand runs code ([operandRunsCode]; [stringified]: the
     * operands of a string template or of `String.plus`, which Go turns into text).
     */
    private fun hasClosureHazard(args: List<IrExpression?>, stringified: Boolean = false): Boolean {
        val firstRead = args.indexOfFirst { it != null && readsClosureVar(it, stringified) }
        return firstRead >= 0 && args.drop(firstRead + 1).any { it != null && operandRunsCode(it, stringified) }
    }

    /**
     * P-275: Go runs code when it evaluates the operand [e]: [containsCall], or, as an operand of a string template or of `String.plus` ([stringified]),
     * a value that is no `String` or primitive: its text is a call that may run the user's `toString` (`t.String()`, `rt.ToString(xs)`).
     */
    private fun operandRunsCode(e: IrExpression, stringified: Boolean): Boolean = (stringified && !isPlainValue(e.type)) || containsCall(e)

    /**
     * P-275: Go writes a template operand of type [t] as a call that receives it: `strconv.Itoa(n)`, `strconv.FormatBool(b)`, `rt.FormatDouble(d)`,
     * `rt.Str(p)` of a nullable box (`Int?`, `String?`; IrToGo's `templateParts`, `Templates`). Go evaluates that call's argument before the call and the
     * calls of the expression in order, so a read there needs no temporary before a later call ([readsClosureVar]). Not a `String` (no call) nor a `Char`
     * (the conversion `string(c)`).
     */
    private fun textIsCall(t: IrType): Boolean {
        if (TypeMapper.isBoxed(t)) return true
        if (t.isMarkedNullable()) return false
        val fq = TypeMapper.fqName(t) ?: return false
        return (fq in gokotlin.backend.codegen.Operators.OWNERS || fq in gokotlin.backend.codegen.Operators.UNSIGNED) && fq != "kotlin.Char"
    }

    /** `s + x` of `String.plus`: Go writes its operand as text, as a template's ([operandRunsCode]). */
    private fun isStringPlus(e: IrMemberAccessExpression<*>): Boolean =
        e is IrCall && Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.StringPlus

    /**
     * True when [e] reads something that a call elsewhere may change: a `var` that a closure assigns (Q41), a `var` top-level property
     * (S1-09, Q48), an array element, or a `var` field (P-274: a `var` member property with a default getter, a field of a Go struct or a Go
     * package variable of a binding stub, a non-final backing field), the element of a `List` / `MutableList` (P-275: Go's slice index `xs[i]`) or
     * an entry of a map that Go may read as the index `m[k]` ([mapIndexForm]). Go leaves the order of such a read and a later call unspecified.
     *
     * P-275 (Q675): a read inside a Go call ([isGoCall]: its function value, receiver or arguments) is not counted. Go evaluates them before the call runs,
     * and runs the calls of an expression in their lexical order, so the read already happens before every call that comes after the call that holds it.
     */
    private fun readsClosureVar(e: IrExpression, stringified: Boolean = false): Boolean {
        if (stringified && textIsCall(e.type)) return false
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (effects.isShared(expression.symbol)) found = true }
            override fun visitGetField(expression: IrGetField) { if (!expression.symbol.owner.isFinal) found = true else super.visitGetField(expression) }
            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                expression.arguments.forEach { a -> if (!found && !textIsCall(a.type)) a.accept(this, null) }
            }
            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.owner
                // P-443: `s.names` as a `MutableList` is the address of the Go field, which no call changes; the pointer in front of it may be read ([expression]'s arguments)
                if (GoSlices.isPlace(expression)) { super.visitCall(expression); return }
                if (Effects.isPtr(expression) && expression.arguments[0] is IrGetValue) return // P-476: so is `ptr(x)`
                val kind = Builtins.classify(callee, expression.arguments.size)
                if (kind is CalleeKind.StringPlus) { // `s + n`: the text of `n` is a call that reads it ([textIsCall])
                    expression.arguments.forEachIndexed { i, a -> if (!found && a != null && (i == 0 || !textIsCall(a.type))) a.accept(this, null) }
                    return
                }
                if ((kind is CalleeKind.PropertyRead && callee.correspondingPropertySymbol?.owner?.isVar == true) || (kind is CalleeKind.ArrayOp && kind.op == "get") ||
                    (isFieldRead(callee) && callee.correspondingPropertySymbol?.owner?.isVar == true) || Builtins.isElementRead(expression) ||
                    ((isMapGet(expression) || isGetOrZero(expression)) && mapIndexForm(expression) != false) || mayDivideByZero(expression)) found = true
                else if (!isGoCall(expression, kind) && !isNullCheckCall(expression)) super.visitCall(expression)
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        }, null)
        return found
    }

    /**
     * P-482 (Q1191): an integer `/` or `%` whose divisor is no constant other than zero. It can fail, and Go runs the calls of an expression before an
     * operator of it, so it counts as a read a call may change: before a later call it is evaluated in a statement of its own.
     */
    private fun mayDivideByZero(c: IrCall): Boolean {
        val kind = Builtins.classify(c.symbol.owner, c.arguments.size) as? CalleeKind.Primitive ?: return false
        if (kind.name != "div" && kind.name != "rem" || TypeMapper.fqName(c.type).let { it == "kotlin.Double" || it == "kotlin.Float" }) return false
        val divisor = gokotlin.backend.GoConstants.of(c.arguments.getOrNull(1))
        return divisor == null || divisor.isZero
    }

    /**
     * P-275: how Go reads the entry of a Kotlin `Map` that [c] reads: true when it is the index `m[k]`, which runs no code, false when it is a call, null
     * when that is not known here (and for any other call). `Map.get` of a Go map is the index when its result is a nullable class reference, an interface or
     * a box the map holds itself (the intrinsic's `refTarget`, IrToGo's `ownBox`), else the call `rt.Lookup(m, k)`; the stdlib's `getOrZero` (`getOrPut`)
     * is the index; a map of an `rt.HashMap` is read through its methods. A class of the program has no Go type before IrToGo, so whether a result that is
     * no box is nilable is not known for it: null. A read counts as one a call may change unless false ([readsClosureVar]), and as no call only when true
     * ([containsCall]): a temporary too many, never one too few.
     */
    private fun mapIndexForm(c: IrCall): Boolean? {
        val getOrZero = isGetOrZero(c)
        if (!getOrZero && !isMapGet(c)) return null
        val map = c.arguments.getOrNull(0)?.type ?: return null
        if (TypeMapper.isHashed(map)) return false
        if (getOrZero) return true
        if (!TypeMapper.isBoxed(c.type)) return if (TypeMapper.isNilable(c.type)) true else null
        // a box: the index when the map holds that box itself (`Map<K, Int?>`), else `rt.Lookup`
        val v = ((map as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.takeIf { TypeMapper.fqName(it).let { fq -> fq == "kotlin.collections.Map" || fq == "kotlin.collections.MutableMap" } }
            ?.arguments?.getOrNull(1) as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type ?: return null
        val held = TypeMapper.map(v) ?: return null
        return v.isMarkedNullable() && held == TypeMapper.map(c.type)
    }

    /** `m[k]`: `Map.get` (also through `MutableMap`); P-316: and `m[k]` of a defined Go map type (`jwt.MapClaims`), the same Go index or `rt.Lookup`. */
    private fun isMapGet(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "get" && c.arguments.size == 2 && (f.parent as? IrClass)?.kotlinFqName?.asString().let { it == "kotlin.collections.Map" || it == "kotlin.collections.MutableMap" }
    } || GoStub.indexRead(c) == GoStub.RangeKind.MAP

    /** The stdlib's `getOrZero` (`m[k]` of `getOrPut`). */
    private fun isGetOrZero(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "getOrZero" && (f.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "gokotlin.internal"
    }

    /**
     * P-275 (Q675): [c] is a Go call of a function the program declares: a top-level function, a local function, a function value (`f(x)`) or a method
     * written in a class of the program. Go evaluates its function value, receiver and arguments before the call, and the call before every later call of the
     * same expression. Everything else may be an operator, an index, a field, a conversion or a composite literal in Go (an intrinsic, a property accessor,
     * a member of the stdlib or of a Go binding, a generated member of a data class or an enum), which Go does not order: false.
     */
    private fun isGoCall(c: IrCall, kind: CalleeKind): Boolean {
        val callee = c.symbol.owner
        if (c.superQualifierSymbol != null || callee.isInline || callee.correspondingPropertySymbol != null || Builtins.intrinsic(callee) != null) return false
        // a function or method of a Go binding: a Go call, but for a conversion, an operator, a copy or a zero value (GoCalls)
        GoStub.ofFunction(callee)?.let { stub -> return stub.name.isNotEmpty() && stub.recv in GO_CALL_RECEIVERS }
        return when (kind) {
            CalleeKind.LocalFunction, CalleeKind.Invoke -> true
            // P-198c: a function of a library header is a Go function of the library's package (its body is not in the header)
            CalleeKind.UserFunction -> (callee.body != null || gokotlin.backend.HeaderDeclarations.inHeader(callee)) && !inLibraryPackage(callee)
            else -> {
                val f = if (callee.isFakeOverride) callee.resolveFakeOverride() ?: return false else callee
                val owner = f.parent as? IrClass ?: return false
                f.origin == IrDeclarationOrigin.DEFINED && f.correspondingPropertySymbol == null && !f.isInline && Builtins.intrinsic(f) == null &&
                    GoStub.ofFunction(f) == null && owner.kind != org.jetbrains.kotlin.descriptors.ClassKind.ENUM_ENTRY && !inLibraryPackage(owner) &&
                    f.name.asString().let { it != "toString" && it != "equals" && it != "hashCode" } // the members of `Any` may be rt's structural helpers
            }
        }
    }

    /**
     * P-275: `x!!` of a nullable `x`: Go's `rt.NotNil(x)`, `rt.Deref(x)` or `x.Get()`, a call that reads `x` before it runs ([readsClosureVar]). IrToGo
     * leaves out the call only for a `val`, a parameter or a final field a test proved non-null (`knownNonNull`), which are no reads a call may change.
     */
    private fun isNullCheckCall(c: IrCall): Boolean = c.symbol.owner.let { f ->
        f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir"
    } && c.arguments.singleOrNull()?.type?.isMarkedNullable() == true

    /** The `recv` of a Go binding's function or method whose Go form is a call (`""`: a package function; `call`: a value of a Go function type). */
    private val GO_CALL_RECEIVERS = setOf("", "value", "pointer", "interface", "call")

    /**
     * True when [e] evaluates to the same value after the statements [later] ran, so it needs no spill: constants, reads of
     * `val`s and compiler temporaries (assigned once before any read), and reads of a `var` that [later] never assigns.
     * A `var` that a lambda or local function assigns ([Effects.isShared]) may also change in any call, so such a read counts as assigned
     * when [later] contains a call that is not a primitive operator (S1-07, Q41).
     */
    private fun isPure(e: IrExpression, later: List<IrStatement>): Boolean {
        if (e is IrConst) return true
        // P-337 (MK-29): a top-level `val` of the program is set before any function runs, like a local `val` it reads the same after any statement
        if (stableTopLevelVal(e, null) != null) return true
        if (e is IrCall && GoSlices.isPlace(e)) return e.arguments.all { it == null || isPure(it, later) } // P-443: the address of a Go slice field
        if (isStableField(e)) return true
        // P-473: an operator that cannot fail, or the text of strings and numbers, over such values is the same later too (`NewRect(a.X + left, _t1)`); the generated `hashCode` keeps its form
        if (!SingleUseTemporaries.isGenerated(fn)) operandsOfStable(e)?.let { ops -> return ops.all { isPure(it, later) } }
        val v = (e as? IrGetValue)?.symbol?.owner ?: return false
        if ((v !is IrVariable || !v.isVar || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) && !v.isAddressed) return true
        var assigned = false
        for (s in later) s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol == v.symbol) assigned = true
                super.visitSetValue(expression)
            }
        }, null)
        if (!assigned && effects.isShared(v.symbol) && later.any { containsCall(it) }) assigned = true
        return !assigned
    }

    /** [containsCall] of the call itself, not of what its arguments run. */
    private fun callRunsCode(expression: IrCall): Boolean {
        val kind = Builtins.classify(expression.symbol.owner, expression.arguments.size)
        // P-443: the conversion of an element of a Go slice (`*o`, `rt.DerefAll(xs)`) runs no code of the program
        if (GoSlices.marker(expression.symbol.owner) != null) return false
        // P-275: these run code of the program although their IR is an operator or a property read: `a == b` of values that are no `String` or
        // primitive (Go's `a.Equals(b)`, `rt.Equals`), `s + x` of such an `x` (`x.String()`), a property of a companion that initialises lazily
        // (`HolderSize()` runs the companion's `init`, P-09)
        if (isUserEquals(expression) || (kind is CalleeKind.StringPlus && expression.arguments.getOrNull(1)?.let { !isPlainValue(it.type) } == true) ||
            (kind is CalleeKind.PropertyRead && companionMayInit(kind.property))) return true
        // P-275: a list element `xs[i]` is Go's slice index, as an array element is, and so is a map entry Go reads as `m[k]`: they run no code; so does an
        // intrinsic whose Go forms have no call (`len(xs)`, a collection literal), unless its receiver is an rt.HashSet / rt.HashMap (methods, P-25)
        return !(kind is CalleeKind.Operator || kind is CalleeKind.Primitive || kind is CalleeKind.StringPlus || kind is CalleeKind.ArrayOp ||
            kind is CalleeKind.ArrayFactory || kind is CalleeKind.PropertyRead || isFieldRead(expression.symbol.owner) || Builtins.isElementRead(expression) ||
            mapIndexForm(expression) == true || (kind is CalleeKind.GoIntrinsic && kind.spec.isCallFree && expression.arguments.none { a -> a?.type?.let { TypeMapper.isHashed(it) } == true } &&
                !TypeMapper.isHashed(expression.type)))
    }

    private fun containsCall(s: IrStatement): Boolean {
        var found = false
        s.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) { if (callRunsCode(expression)) found = true else super.visitCall(expression) }
            // P-275: a constructor runs the code of the class (`init`, property initialisers), and so does the first read of an object that is not a constant (S3-03).
            // A class of the stdlib runs none of the program's code unless it is handed something that has some (`Array(n) { f(it) }`, a set of the program's
            // classes that hashes them): only plain values
            override fun visitConstructorCall(expression: IrConstructorCall) {
                val cls = expression.symbol.owner.parent as? IrClass
                if (cls != null && inLibraryPackage(cls) && expression.arguments.all { it == null || isPlainValue(it.type) }) super.visitConstructorCall(expression) else found = true
            }
            override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { found = true }
            override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { found = true }
            override fun visitGetObjectValue(expression: IrGetObjectValue) {
                val c = expression.symbol.owner
                if (!c.isCompanion && !inLibraryPackage(c) && !gokotlin.backend.codegen.objectHasConstInit(c)) found = true
            }
            override fun visitStringConcatenation(expression: IrStringConcatenation) {
                if (expression.arguments.any { !isPlainValue(it.type) }) found = true else super.visitStringConcatenation(expression)
            }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {} // creating a closure runs nothing
        }, null)
        return found
    }

    /** `when` lowered to an if chain; each branch hands its value to [target] (null: value unused or Unit). */
    private fun whenStmt(w: IrWhen, target: Sink?, out: MutableList<IrStatement>) = branches(w, 0, target, out)

    /**
     * The branches of [w] from index [from] on as an if chain appended to [out]. [lowered] is the condition of branch [from] when it was already lowered (its
     * statements are in [out]): lowering rewrites the condition's nodes in place, so a second [value] of it would find nothing to hoist and lose the statements (P-232).
     *
     * P-243: in an if chain (not a `switch`), once every branch so far ends in a jump (`return`, `throw`, `break`, `continue`), the rest of the chain is not its `else`
     * but the statements after it: `if a { return }; if b { ... }`, and an `else` is `if a { return }; B`. Only when what moves out of the `else` declares no name
     * that another local of the function also has ([flattenable]): Go would see the two in one scope.
     */
    private fun branches(w: IrWhen, from: Int, target: Sink?, out: MutableList<IrStatement>, lowered: IrExpression? = null) {
        val chain = w.origin != GoktOrigins.SWITCH && w.origin != GoktOrigins.TYPE_SWITCH
        val kept = ArrayList<IrBranch>()
        var i = from
        while (i < w.branches.size) {
            val b = w.branches[i]
            val allJump = chain && kept.isNotEmpty() && kept.all { cannotComplete(it.result) }
            if (isElse(b)) {
                if (allJump && flattenable(b.result)) { chainOf(w, kept, out, target); into(b.result, target, out); return }
                kept += IrElseBranchImpl(b.startOffset, b.endOffset, trueConst(b), branchBody(b.result, target))
                break
            }
            if (allJump && (i != from || lowered == null) && flattenable(b.condition)) { chainOf(w, kept, out, target); kept.clear() }
            if (cannotComplete(b.condition)) { // P-496: no branch is chosen after it
                if (kept.isEmpty()) { statement(b.condition, out); return }
                kept += IrElseBranchImpl(b.startOffset, b.endOffset, trueConst(b), branchBody(b.condition, null))
                break
            }
            val condPre = ArrayList<IrStatement>()
            val cond = if (i == from && lowered != null) lowered else value(b.condition, condPre)
            if (condPre.isNotEmpty() && kept.isNotEmpty()) {
                // the condition's statements must only run when the earlier conditions failed: nest in else, the statements first
                val rest = ArrayList<IrStatement>(condPre)
                branches(w, i, target, rest, cond)
                kept += IrElseBranchImpl(b.startOffset, b.endOffset, trueConst(b), IrBlockImpl(b.startOffset, b.endOffset, builtIns.unitType, null, rest))
                break
            }
            out += condPre
            kept += IrBranchImpl(b.startOffset, b.endOffset, cond, branchBody(b.result, target))
            i++
        }
        chainOf(w, kept, out, target)
    }

    /** The branches [kept] of [w] as one `when` statement appended to [out] (a lone `else` is its block); [target] is where the branches put their values. */
    private fun chainOf(w: IrWhen, kept: List<IrBranch>, out: MutableList<IrStatement>, target: Sink?) {
        if (kept.isEmpty()) return
        if (kept.size == 1 && kept[0] is IrElseBranch) { out += kept[0].result; return }
        // an `else` left with nothing to do because its value was the variable's own (`best = if (x > best) x else best`) is no `else`. Only for a store: the
        // `else` of a `when` whose value nobody uses may be empty while IrToGo drops the other branches too (a read), and the `if` it keeps then reads a variable
        fun empty(b: IrBranch) = (b.result as? IrContainerExpression)?.statements?.isEmpty() == true
        val last = kept.last()
        val stores = kept.dropLast(1).any { (it.result as? IrContainerExpression)?.statements?.lastOrNull() is IrSetValue }
        if (target is Store && kept.size > 1 && last is IrElseBranch && empty(last) && stores) { chainOf(w, kept.dropLast(1), out, target); return }
        val origin = when (w.origin) {
            IrStatementOrigin.WHEN, GoktOrigins.SWITCH, GoktOrigins.TYPE_SWITCH, GoktOrigins.CONSUMER_PANIC -> w.origin // the strategy chosen by WhenLowering survives the rebuild
            else -> IrStatementOrigin.IF
        }
        val nw = IrWhenImpl(w.startOffset, w.endOffset, builtIns.unitType, origin)
        nw.branches += kept
        out += nw
    }

    private fun isElse(b: IrBranch): Boolean = b is IrElseBranch || isTrueConst(b.condition)

    /**
     * P-243: true when the statements that lowering [e] makes may go into the scope around it instead of a block of their own: every variable and local function
     * declared in it is a compiler temporary (numbered apart) or the only declaration of its name in the function (Go names the locals of a function by their
     * Kotlin names, so two locals called `y` in sibling blocks are one Go name). A local class is never moved. The literals in [e] are scopes of their own.
     */
    private fun flattenable(e: IrElement): Boolean {
        var ok = true
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (ok) element.acceptChildren(this, null) }
            override fun visitVariable(declaration: IrVariable) {
                if (declaration.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !declaredNames.unique(declaration.name)) ok = false
                super.visitVariable(declaration)
            }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (!declaredNames.unique(declaration.name)) ok = false }
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) { ok = false }
        }, null)
        return ok
    }

    /**
     * P-242/P-243: the `else` of [w] when every branch before it ends in a jump (`val w = s ?: return "empty"`, `x ?: throw ...`): the chain without it is a
     * statement, the value is the `else`'s own. Null for a `switch`, a `when` without `else` or a branch that may complete.
     */
    private fun jumpingElse(w: IrWhen): IrBranch? {
        if (w.origin == GoktOrigins.SWITCH || w.origin == GoktOrigins.TYPE_SWITCH || w.branches.size < 2 || isLogical(w)) return null
        val last = w.branches.last().takeIf(::isElse) ?: return null
        if (w.branches.dropLast(1).any { isElse(it) || !cannotComplete(it.result) } || !flattenable(last.result)) return null
        return last
    }

    /** The statement of [w] without its last branch (see [jumpingElse]). */
    private fun withoutElse(w: IrWhen): IrWhen =
        IrWhenImpl(w.startOffset, w.endOffset, builtIns.unitType, w.origin).also { it.branches += w.branches.dropLast(1) }

    /**
     * `try` lowered in place: the body and every `catch` store their value into [target] (null: the value is dropped), the `finally` block is
     * a plain statement block. The node stays an [IrTry]; IrToGo makes the Go closure (S4-02).
     */
    private fun tryStmt(t: IrTry, target: Store?, out: MutableList<IrStatement>) {
        t.tryResult = branchBody(t.tryResult, target)
        for (c in t.catches) c.result = branchBody(c.result, target)
        t.finallyExpression = t.finallyExpression?.let { branchBody(it, null) }
        out += t
    }

    private fun branchBody(result: IrExpression, target: Sink?): IrExpression {
        val stmts = ArrayList<IrStatement>()
        into(result, target, stmts)
        return IrBlockImpl(result.startOffset, result.endOffset, builtIns.unitType, null, stmts)
    }

    /**
     * Evaluates [e] in a scope of its own (a branch or loop body) and hands it to [target]; `Nothing`-typed
     * expressions (`return`, `throw`, ...) store nothing, and with a null [target] the value is dropped.
     * User blocks are flattened into the scope instead of becoming a nested Go block.
     * P-242: a nested `when` hands its branches' values to [target] itself; [lacksElse] allows one without an `else` (exhaustive over a sealed type) for a [Ret]
     * at the end of the function, where IrToGo gives the type switch its unreachable `default`.
     */
    private fun into(e: IrExpression, target: Sink?, out: MutableList<IrStatement>, lacksElse: Boolean = false) {
        when {
            e is IrContainerExpression && e.statements.isNotEmpty() -> {
                if (target == null) incrementOf(e)?.let { out += it; return }
                // the statements after a `Nothing` statement of a branch body are unreachable (S4-11): dropped, as in `container`
                for (s in e.statements.dropLast(1)) { statement(s, out); if (terminates(s) || ended(out)) return }
                when (val last = e.statements.last()) {
                    is IrExpression -> into(last, target, out, lacksElse)
                    else -> statement(last, out)
                }
            }
            target == null || e.type.isNothing() || divergingOperand(e) != null || e is IrReturn || e is IrThrow || e is IrBreak || e is IrContinue -> statement(e, out)
            e is IrWhen && !isLogical(e) && (target !is Ret || lacksElse || e.branches.any(::isElse)) -> whenStmt(e, target, out)
            // a value that a `finally` or a `catch` could see half made stays in a temporary: only a fresh variable takes it in the branches of the `try`
            e is IrTry && target is Store && target.fresh -> tryStmt(e, target, out)
            // a Unit-valued branch (`println(..)`) is a statement, then the value is `Unit`: Go has no value to store (Q258, ADR-0003)
            e.type.isUnit() && e !is IrGetObjectValue -> {
                statement(e, out)
                target.take(unitValue(e), e, out)?.let { out += it }
            }
            else -> {
                val v = value(e, out)
                target.take(v, e, out)?.let { out += it }
            }
        }
    }

    /**
     * The statement that hands [v] (made from [origin]) to the sink: `x = v` or `return v`; none for `x = x` (`best = if (x > best) x else best`). A value that
     * [misfits] the sink is [fitted] (its statement goes to [out]).
     */
    private fun Sink.take(v: IrExpression, origin: IrElement, out: MutableList<IrStatement>): IrStatement? = when (this) {
        is Store -> if ((v as? IrGetValue)?.symbol == this.v.symbol) null else IrSetValueImpl(origin.startOffset, origin.endOffset, builtIns.unitType, this.v.symbol, fitted(unboxed(v, this.v.type), this.v.type, out), null)
        is Ret -> IrReturnImpl(origin.startOffset, origin.endOffset, builtIns.nothingType, r.returnTargetSymbol, (r.returnTargetSymbol.owner as? IrFunction)?.returnType.let { t -> unboxed(v, t).let { u -> if (t == null) u else fitted(u, t, out) } })
    }

    private val typeSystem by lazy { IrTypeSystemContextImpl(builtIns) }

    /**
     * P-414 (Q808): true when a value of [t] has another Go type than a variable of [target] although Kotlin hands it there: the frontend typed the `when` by a smart
     * cast that the branch does not spell (`if (r == null) l else 3` is an `Int?` after `r = l`: `l` is null there). Not for a subtype (Go converts it), a type
     * parameter or a type without a Go mapping (left as they are).
     */
    private fun misfits(t: IrType, target: IrType): Boolean {
        if (t == target || t.isNothing() || target.isUnit() || TypeMapper.isTypeParam(t) || TypeMapper.isTypeParam(target)) return false
        if (t.isSubtypeOf(target, typeSystem)) return false
        // the `else` of an elvis is the nullable temporary itself (`tmp`, of `T?`, for a `T`): a smart cast that the IR does not spell either, which [unboxed] and IrToGo read
        if (t.isMarkedNullable() && t.makeNotNull().isSubtypeOf(target, typeSystem)) return false
        val from = TypeMapper.map(t) ?: return false
        val to = TypeMapper.map(target) ?: return false
        return from != to
    }

    /** P-414 (Q808): true when the value of a branch of [w] [misfits] [target]. */
    private fun branchesMisfit(w: IrWhen, target: IrType): Boolean = w.branches.any { b -> tailOf(b.result)?.let { misfits(it.type, target) } == true }

    /** The expression whose value [e] is: the last one of a block, else [e] itself; a nested `when` is checked where its own branches are stored. */
    private fun tailOf(e: IrExpression): IrExpression? = when (e) {
        is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::tailOf)
        else -> e
    }

    /**
     * P-414 (Q808): [v] as a value of [target] when it [misfits] there: the checked cast `v as target` of the value held as an `Any?` (a temporary declared in [out]
     * unless [v] is one already: `_t2 := rt.SliceOrNil(l)`, then `rt.AsPtrOrNilCast[int](_t2, "kotlin.Int")`). The frontend proved that the value is a [target]
     * (the JVM checks the same cast), so the cast does not fail. Any other value is [v] itself.
     */
    private fun fitted(v: IrExpression, target: IrType, out: MutableList<IrStatement>): IrExpression {
        if (!misfits(v.type, target)) return v
        val any = if (v.type.isAny() || v.type.isNullableAny()) v
        else {
            val t = temp(builtIns.anyNType, v).also { it.initializer = v }
            out += t
            read(t, v)
        }
        return IrTypeOperatorCallImpl(v.startOffset, v.endOffset, target, IrTypeOperator.CAST, target, any)
    }

    /**
     * P-244: [v] as a value of [target] when it is the box of a `T?` local that the branch knows is there (the `else` of an elvis is the temporary itself, not
     * `tmp as T`): the same cast a smart cast makes, so IrToGo sees the read of the value (a comma-ok map lookup reads its value variable there).
     */
    private fun unboxed(v: IrExpression, target: IrType?): IrExpression {
        if (target == null || v !is IrGetValue || !v.type.isMarkedNullable() || target.isMarkedNullable() || !TypeMapper.isBoxed(v.type) || target != v.type.makeNotNull()) return v
        return IrTypeOperatorCallImpl(v.startOffset, v.endOffset, target, IrTypeOperator.IMPLICIT_CAST, target, v)
    }

    /**
     * P-242: true when [e] is a branching value whose branches may hand their values to their consumer themselves: a `when` (not `&&` / `||`) that is no `Unit`
     * or `Nothing`, also as the last statement of a block. [forReturn]: no branch value is `Unit` (a `return` of `Unit` has no Go value).
     */
    private fun pushable(e: IrExpression, forReturn: Boolean): Boolean = when {
        e is IrWhen -> !isLogical(e) && !e.type.isNothing() && !e.type.isUnit() && hasHoist(e) && (!forReturn || e.branches.none { unitTail(it.result) })
        e is IrContainerExpression && e.origin != IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE && e.statements.isNotEmpty() ->
            (e.statements.last() as? IrExpression)?.let { pushable(it, forReturn) } == true
        else -> false
    }

    /** True when the value of [e] at its end may be `Unit` (a branch of an `Any` `when` that calls `println`). */
    private fun unitTail(e: IrExpression): Boolean = when {
        e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::unitTail) ?: true
        e is IrWhen && !isLogical(e) -> e.branches.any { unitTail(it.result) }
        e is IrTry -> unitTail(e.tryResult) || e.catches.any { unitTail(it.result) }
        else -> e.type.isUnit()
    }

    // ------------------------------------------------------------ P-337 (MK-31): an elvis as `x := a; if x == nil { x = b }`

    /** An elvis `a ?: rhs` of the shape fir2ir makes (`{ val tmp = a; when { tmp == null -> rhs; else -> tmp } }`) whose value is the temporary's own Go value. */
    private class Elvis(val tmp: IrVariable, val test: IrCall, val rhs: IrExpression, val type: IrType, val at: IrElement)

    /**
     * [e] as an [Elvis] when its value may be held by the variable of its left side, assigned the right side when it is null: the right side completes (an elvis with
     * `?: return` already is `if tmp == nil { return }`), and `null` is Go's `nil` of the very Go type of the value ([nilIsSameGoValue]): a class, an interface, a
     * collection, a function, not a box (`Int?` is `*int`, `Int` is `int`), an `Opt` or a type parameter. Null for any other expression.
     */
    private fun elvisAssign(e: IrExpression): Elvis? = elvisOf(e)?.takeIf { !neverCompletes(it.rhs) }

    /** [e] as an [Elvis] whose left side and value are one Go value, whatever its right side does ([elvisAssign], [elvisJumpIntoVal]). */
    private fun elvisOf(e: IrExpression): Elvis? {
        val b = e as? IrBlock ?: return null
        if (b.origin != IrStatementOrigin.ELVIS || b.statements.size != 2) return null
        val tmp = b.statements[0] as? IrVariable ?: return null
        val init = tmp.initializer ?: return null
        if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || tmp.isLateinit || neverCompletes(init)) return null
        val w = b.statements[1] as? IrWhen ?: return null
        if (w.origin == GoktOrigins.SWITCH || w.origin == GoktOrigins.TYPE_SWITCH || w.branches.size != 2 || !isElse(w.branches[1])) return null
        if ((w.branches[1].result as? IrGetValue)?.symbol != tmp.symbol) return null
        val test = w.branches[0].condition as? IrCall ?: return null
        if (test.symbol != builtIns.eqeqSymbol || test.arguments.size != 2 || (test.arguments[0] as? IrGetValue)?.symbol != tmp.symbol || (test.arguments[1] as? IrConst)?.value != null || test.arguments[1] !is IrConst) return null
        val rhs = w.branches[0].result
        if (!tmp.type.isMarkedNullable() || b.type != tmp.type.makeNotNull() || !nilIsSameGoValue(tmp.type)) return null
        // a list that the variable would hold as a private bare slice (ADR-0004) is no `*[]T` that may be nil
        if (TypeMapper.isMutableListOrNullable(tmp.type) && (init as? IrCall)?.let { Builtins.intrinsic(it.symbol.owner)?.target?.trimStart()?.startsWith("&") } == true) return null
        var reads = 0
        b.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == tmp.symbol) reads++ }
        }, null)
        if (reads != 2) return null
        return Elvis(tmp, test, rhs, b.type, b)
    }

    /**
     * True when the nullable [t] is Go's `nil` of the same Go type as its non-null form, so a variable of [t] holds either. TypeMapper names the classes of the program
     * only for code generation: a final class (`*T`) or an interface or open class (the Go interface) is that too; a value class, an enum, an object, an inner class is not.
     */
    private fun nilIsSameGoValue(t: IrType): Boolean {
        if (!t.isMarkedNullable() || TypeMapper.isBoxed(t) || TypeMapper.isOpt(t) || TypeMapper.isTypeParam(t)) return false
        if (TypeMapper.isNullableCollection(t) || TypeMapper.isNilable(t)) return true
        val c = t.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (inLibraryPackage(c) || GoStub.isStubClass(c) || c.isValue || c.isInner || c.isExpect) return false
        return (c.kind == org.jetbrains.kotlin.descriptors.ClassKind.CLASS || c.kind == org.jetbrains.kotlin.descriptors.ClassKind.INTERFACE) && c.parent !is IrFunction
    }

    /** The null test of [v], a variable that holds the nullable left side of an elvis: a read of its own nullable type. */
    private fun nullableRead(v: IrVariable, at: IrElement): IrGetValue = IrGetValueImpl(at.startOffset, at.endOffset, v.type, v.symbol, null)

    /**
     * A read of [v] (of a nullable type) after its null test: of the non-null [type], which is the same Go value ([nilIsSameGoValue]). It is a plain read, as the program's own
     * reads of a `val x = a ?: rhs` are (they keep the type the program gave `x`), so whatever looks for a read of a local (a type test that narrows it) finds one.
     */
    private fun nonNullRead(v: IrVariable, type: IrType, at: IrElement): IrGetValue = IrGetValueImpl(at.startOffset, at.endOffset, type, v.symbol, null)

    /** `a ?: rhs` as a value: `tmp := a; if tmp == nil { tmp = rhs }`, the value is `tmp`. */
    private fun elvisValue(el: Elvis, pre: MutableList<IrStatement>): IrExpression {
        val tmp = el.tmp
        tmp.isVar = true
        tmp.settledBeforeReads = true
        tmp.initializer = value(tmp.initializer!!, pre)
        pre += tmp
        elvisIf(el, tmp, pre)
        return nonNullRead(tmp, el.type, el.at)
    }

    /**
     * `val x = a ?: rhs` of the program (or a compiler temporary of an earlier pass, the receiver of `(a ?: rhs).add(e)`): `x := a; if x == nil { x = rhs }`. The variable
     * takes the nullable type of `a` (its reads keep the elvis's type, [nonNullRead]) and becomes a `var` for the passes after this one, which is assigned after its declaration
     * and before any read of the program ([settledBeforeReads]). Only for a `val` of the elvis's own type.
     */
    private fun elvisIntoVal(x: IrVariable, init: IrExpression, out: MutableList<IrStatement>): Boolean {
        if ((x.origin != IrDeclarationOrigin.DEFINED && x.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) || x.isVar || x.isLateinit) return false
        val el = elvisAssign(init)?.takeIf { x.type == it.type } ?: return false
        // no [nameHoistedAfter]: a hoisted local that took the name of [x] would be the variable that is assigned below, which IrToGo prints as the same Go variable only for a `val`
        x.initializer = value(el.tmp.initializer!!, out)
        x.type = el.tmp.type
        x.isVar = true
        x.settledBeforeReads = true
        out += x
        elvisIf(el, x, out)
        return true
    }

    /**
     * P-473: `val x = a ?: return` (any right side that jumps) is `x := a; if x == nil { return }`: the variable is the temporary of the elvis, of the nullable type of `a`, its
     * reads keep the type the program gave it ([nonNullRead]). Not when `null` is another Go value than the variable's type has (`Int?` is `*int`: the temporary is read through), nor when the
     * right side reads another local or parameter of the same name (`val x = f() ?: return x`): Go's `x` is the new variable there. A function, a property, a type or a package has a Go
     * name that no local takes (GoNames.nameLocals).
     */
    private fun elvisJumpIntoVal(x: IrVariable, init: IrExpression, out: MutableList<IrStatement>): Boolean {
        if ((x.origin != IrDeclarationOrigin.DEFINED && x.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) || x.isVar || x.isLateinit) return false
        // the pair of a destructuring: GoMultiResultLowering reads the results of the call from the temporary, the test and the copy (`a, b, _t1 := f(); if !_t1 { return }`)
        if (x.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && TypeMapper.isTuple(x.type)) return false
        val el = elvisOf(init)?.takeIf { x.type == it.type && neverCompletes(it.rhs) } ?: return false
        var hidden = false
        el.rhs.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!hidden) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner.name == x.name) hidden = true }
            override fun visitSetValue(expression: IrSetValue) { if (expression.symbol.owner.name == x.name) hidden = true else super.visitSetValue(expression) }
        }, null)
        if (hidden) return false
        x.initializer = value(el.tmp.initializer!!, out)
        x.type = el.tmp.type
        out += x
        val test = el.test
        test.arguments[0] = nullableRead(x, test.arguments[0]!!)
        val w = IrWhenImpl(el.at.startOffset, el.at.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        w.branches += IrBranchImpl(test.startOffset, test.endOffset, test, branchBody(el.rhs, null))
        out += w
        return true
    }

    /** `if holder == nil { holder = rhs }`: the elvis's null test of [holder], the right side stored into it (its `also { }` value is [holder] itself, [aliasedTail]). */
    private fun elvisIf(el: Elvis, holder: IrVariable, out: MutableList<IrStatement>) {
        val test = el.test
        test.arguments[0] = nullableRead(holder, test.arguments[0]!!)
        val rhs = aliasInto(el.rhs, holder, el.type)
        val w = IrWhenImpl(el.at.startOffset, el.at.endOffset, builtIns.unitType, IrStatementOrigin.IF)
        w.branches += IrBranchImpl(test.startOffset, test.endOffset, test, branchBody(rhs, Store(holder, fresh = false)))
        out += w
    }

    /**
     * The compiler temporary that [rhs] declares and ends with a read of (`B().also { a = it }`: the inliner's `val tmp0 = B(); a = tmp0; tmp0`), of the elvis's [type]:
     * declared on the straight path to that read (not in a branch or a loop), never assigned. Null for any other right side.
     */
    private fun aliasedTail(rhs: IrExpression, type: IrType): IrVariable? {
        val spine = ArrayList<IrStatement>()
        var x: IrExpression = rhs
        while (x is IrBlock && x !is IrReturnableBlock && (x.origin == null || x.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER) && x.statements.isNotEmpty()) {
            spine += x.statements.dropLast(1)
            x = x.statements.last() as? IrExpression ?: return null
        }
        val v = (x as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
        if (v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || v.isVar || v.isLateinit || v.initializer == null || v.type != type) return null
        return v.takeIf { spine.any { st -> st === v } }
    }

    /**
     * [rhs] storing into [holder] when it is an [aliasedTail] shape: its temporary is [holder] (`holder = B(); a = holder`), its reads are [holder]'s, so the value is
     * made once, in place, with no second variable. Nothing else assigns [holder] (a fresh temporary, or the `val` being declared), so the reads see that value.
     */
    private fun aliasInto(rhs: IrExpression, holder: IrVariable, type: IrType): IrExpression {
        val v = aliasedTail(rhs, type) ?: return rhs
        val tail = run { var x: IrExpression = rhs; while (x is IrBlock && x !is IrReturnableBlock) x = x.statements.last() as IrExpression; x }
        val t = object : org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid() {
            override fun visitVariable(declaration: IrVariable): IrStatement {
                if (declaration !== v) return super.visitVariable(declaration)
                val init = declaration.initializer!!.transform(this, null)
                return IrSetValueImpl(declaration.startOffset, declaration.endOffset, builtIns.unitType, holder.symbol, init, null)
            }
            override fun visitGetValue(expression: IrGetValue): IrExpression = when {
                expression.symbol != v.symbol -> expression
                expression === tail -> nullableRead(holder, expression)
                else -> nonNullRead(holder, type, expression)
            }
        }
        return rhs.transform(t, null)
    }

    // ------------------------------------------------------------ values of statement-template intrinsics (P-10)

    /**
     * What a statement-template intrinsic stands for as a value: [before] is an expression that reads the value *before* the call runs (the removed
     * element, the old value of a key, whether the set holds the element) and is kept in a variable; [after] is a value that needs no variable (`true`, the
     * receiver of a `StringBuilder` append). The call itself is the statement that follows.
     */
    private class ValueForm(val before: IrExpression?, val after: IrExpression?)

    private val valueForms: Map<String, String> = linkedMapOf(
        "kotlin.collections.appendArray" to "nonEmpty", "kotlin.collections.MutableList.add" to "true", "kotlin.collections.MutableList.addAll" to "nonEmpty", "kotlin.collections.MutableList.set" to "get", "kotlin.collections.MutableList.removeAt" to "get",
        "kotlin.collections.MutableSet.add" to "!contains", "kotlin.collections.MutableSet.remove" to "contains",
        "kotlin.collections.MutableMap.put" to "get", "kotlin.collections.MutableMap.remove" to "get",
        "kotlin.collections.LinkedHashMap.put" to "get", "kotlin.collections.LinkedHashMap.remove" to "get",
        "kotlin.text.StringBuilder.append" to "receiver", "kotlin.text.StringBuilder.appendLine" to "receiver",
        // P-501: the changes of a builder give the builder too
        "kotlin.text.StringBuilder.appendRange" to "receiver", "kotlin.text.StringBuilder.insert" to "receiver", "kotlin.text.StringBuilder.reverse" to "receiver",
        "kotlin.text.StringBuilder.deleteCharAt" to "receiver", "kotlin.text.StringBuilder.delete" to "receiver", "kotlin.text.StringBuilder.replace" to "receiver",
        "kotlin.text.StringBuilder.setRange" to "receiver",
    )

    /** The key of [c] in [valueForms] when it is a statement-template call that has a value (a `Unit` one has the value `Unit`). */
    private fun formKey(c: IrCall): String? {
        val callee = c.symbol.owner
        val spec = Builtins.intrinsic(callee) ?: return null
        if (!spec.isStatement) return null
        // `addAll(array)` as one `append`: the hidden function of the stdlib, not a member
        if (callee.name.asString() == "appendArray" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.collections") return "kotlin.collections.appendArray"
        val owner = (callee.parent as? IrClass)?.kotlinFqName?.asString() ?: return if (c.type == builtIns.unitType) "unit" else null
        val key = (owner + "." + callee.name.asString()).takeIf { it in valueForms } ?: return if (c.type == builtIns.unitType) "unit" else null
        // an rt.HashSet's Add / Remove is an expression that already returns the Boolean (HashedCollections): no value form, no `!Has` + `Add` (P-138)
        if (key.startsWith("kotlin.collections.MutableSet.") && c.arguments.firstOrNull()?.type?.let { TypeMapper.isHashed(it) } == true) return null
        return key
    }

    private fun hasValueForm(c: IrCall): Boolean = formKey(c) != null

    /**
     * The value of the statement-template call [c] (see [ValueForm]). The operands are hoisted first; one that is not a constant or a read is moved to a
     * temporary, since the value reads it as well as the call. [c] keeps its place as the statement the caller emits after what this appends to [pre].
     */
    private fun valueForm(c: IrCall, pre: MutableList<IrStatement>): ValueForm {
        val key = formKey(c)!!
        operands(c.arguments, pre)
        // P-473: a value that is known without the operands (`true`, `Unit`, the receiver of `append`) leaves the ones that run no code where they are, in the call
        val read = when (valueForms[key]) { "true", null -> IntRange.EMPTY; "receiver" -> 0..0; else -> c.arguments.indices }
        for (i in c.arguments.indices) {
            val a = c.arguments[i] ?: continue
            // an argument that runs code may change the list: Go leaves open whether `append(xs, g())` reads `xs` before the call (a `StringBuilder` is a pointer)
            if (i !in read && (valueForms[key] == "receiver" || !containsCall(a))) continue
            if (a is IrConst || a is IrGetValue || isStableField(a)) continue
            val t = temp(a.type, a)
            t.initializer = a
            pre += t
            c.arguments[i] = read(t, a)
        }
        fun again(i: Int): IrExpression = c.arguments[i]!!.deepCopyWithSymbols(fn)
        fun call(cls: IrClass, name: String, vararg args: Int): IrExpression {
            // P-452: the old value in a Go map of structs is a pointer to a copy
            if (name == "get" && GoSlices.isOnMap(c)) return GoSlices.call(ctx, GoSlices.MAP_GET, GoSlices.MAP, c.type, again(0), again(1))
            val f = memberOf(cls, name, args.size - 1) ?: error("no member $name in ${cls.name}")
            val g = IrCallImpl(c.startOffset, c.endOffset, if (name == "contains") builtIns.booleanType else c.type, f.symbol, 0, null, null)
            for ((k, i) in args.withIndex()) g.arguments[k] = again(i)
            return g
        }
        // `addAll(elements)` and `addAll(index, elements)` change the list when there are elements to add
        if (valueForms[key] == "nonEmpty") return ValueForm(nonEmpty(c, again(c.arguments.lastIndex)), null)
        val cls = (c.symbol.owner.parent as? IrClass) ?: return ValueForm(null, unitValue(c))
        return when (valueForms[key]) {
            "true" -> ValueForm(null, IrConstImpl(c.startOffset, c.endOffset, builtIns.booleanType, IrConstKind.Boolean, true))
            "receiver" -> ValueForm(null, again(0))
            "get" -> ValueForm(call(cls, "get", 0, 1), null)
            "contains" -> ValueForm(call(cls, "contains", 0, 1), null)
            "!contains" -> ValueForm(not(call(cls, "contains", 0, 1)), null)
            else -> ValueForm(null, unitValue(c))
        }
    }

    /** `!elements.isEmpty()`, `elements.size > 0` for an array (its `isEmpty` is an extension). */
    private fun nonEmpty(c: IrCall, elements: IrExpression): IrExpression {
        val cls = elements.type.classOrNull?.owner ?: builtIns.collectionClass.owner
        val isEmpty = memberOf(cls, "isEmpty", 0)
        if (isEmpty != null) return not(IrCallImpl(c.startOffset, c.endOffset, builtIns.booleanType, isEmpty.symbol, 0, null, null).also { it.arguments[0] = elements })
        val size = cls.declarations.filterIsInstance<IrProperty>().first { it.name.asString() == "size" }.getter!!
        val greater = builtIns.greaterFunByOperandType.getValue(builtIns.intClass)
        return IrCallImpl(c.startOffset, c.endOffset, builtIns.booleanType, greater, 0, null, null).also { g ->
            g.arguments[0] = IrCallImpl(c.startOffset, c.endOffset, builtIns.intType, size.symbol, 0, null, null).also { it.arguments[0] = elements }
            g.arguments[1] = IrConstImpl(c.startOffset, c.endOffset, builtIns.intType, IrConstKind.Int, 0)
        }
    }

    /** The member [name] of [cls] with [params] value parameters, declared there (a fake override too) or in a supertype. */
    private fun memberOf(cls: IrClass, name: String, params: Int): IrSimpleFunction? {
        cls.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { f -> f.name.asString() == name && f.parameters.count { it.kind == IrParameterKind.Regular } == params }?.let { return it }
        for (t in cls.superTypes) t.classOrNull?.owner?.let { memberOf(it, name, params)?.let { f -> return f } }
        return null
    }

    // ------------------------------------------------------------ builders

    private fun temp(type: IrType, origin: IrElement): IrVariable =
        buildVariable(fn, origin.startOffset, origin.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, type, isVar = true)

    private fun read(v: IrVariable, origin: IrElement): IrExpression = IrGetValueImpl(origin.startOffset, origin.endOffset, v.type, v.symbol, null)

    private fun unitValue(origin: IrElement): IrExpression = IrGetObjectValueImpl(origin.startOffset, origin.endOffset, builtIns.unitType, builtIns.unitClass)

    private fun isTrueConst(e: IrExpression): Boolean = e is IrConst && e.value == true

    private fun trueConst(b: IrBranch): IrExpression = IrConstImpl(b.startOffset, b.endOffset, builtIns.booleanType, IrConstKind.Boolean, true)
}
