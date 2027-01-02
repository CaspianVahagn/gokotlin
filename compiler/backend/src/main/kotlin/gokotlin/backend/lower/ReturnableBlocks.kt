package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.codegen.GoNameRules
import gokotlin.backend.codegen.GoSlices
import gokotlin.backend.codegen.GoStub
import gokotlin.goast.GoNames as GoSyntax
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * S2-01: what the IR inliner leaves ([InlinePhase]) -> plain blocks the later passes know. After the inliner a call is
 * `RETURNABLE_BLOCK { INLINED_BLOCK { <argument variables>; body; return@block value } }`, optionally inside a
 * `INLINE_ARGS_CONTAINER` block that evaluates the arguments once, in order. This pass, per function body:
 *
 * 1. **Positions.** Everything that came from the callee (or from a lambda written elsewhere) gets the offsets of the call site, so
 *    `//line` of inlined code points at the call (docs/debugging.md). Lambdas written at the call site keep their own lines.
 * 2. **Names.** Variables declared by the callee are renamed (`x` -> `x_1`) when the name is used by user code of the function or by an
 *    enclosing inlined callee, so an inlined body can never capture a user variable; lambda parameters that shadow an enclosing
 *    inlined lambda parameter (`it` in `it`) get a distinct name.
 * 3. **Argument variables.** An inlined parameter whose argument is a constant or a read of a `val` is replaced by that argument (unless a
 *    variable of that name is declared in its scope); one that is never read is dropped (its argument is kept as a statement when it
 *    has an effect). Everything else stays a local, so an argument is evaluated once and in order.
 * 4. **Blocks.** `return@block v`: a single `return` at the end is just the block's value (`{ stmts; v }`); returns in tail position of
 *    `if`/`when` become assignments of a result temporary `_t` (no jump). P-450: an early return where the block is the end of the function (or the value it
 *    returns) is the function's own `return`; any other early return of a guard (`if (c) return`, `val x = y ?: return`) leaves what follows it to the other branch
 *    (`if !c { ... }`, [restructured]). What is left (a return out of a loop, a `try`, a guard with more than one way on) becomes `_t = v; break` out of a
 *    wrapper `for { ...; break }` (Go has no labeled block to break out of; labels of the wrapper come from the usual loop labels).
 *    A block that declares variables and is used as a value is `var _t T; { ...; _t = v }; _t`, so its variables stay in their own braces.
 *
 * Non-local `return` from an inlined lambda needs nothing: it targets the enclosing function and is a plain Go `return`.
 */
class ReturnableBlocks : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) for (d in file.declarations) declaration(d, ctx, file)
    }

    /**
     * A function that a later pass builds around an expression (the initializer of a top-level property, S1-09, see [ExpressionToStatementLowering]):
     * its inlined blocks are converted as those of a function of the file. Without it, the `return` of an inlined body (`lazy(mode, init)` of S3-28)
     * would reach IrToGo as a return of the callee.
     */
    fun lowerBuilt(fn: IrFunction, ctx: GoktContext, file: IrFile) {
        if (fn.body != null && containsInlined(fn)) FunctionPass(fn, ctx, file).run()
    }

    /**
     * P-497: the initializer of a top-level property and the arguments of an enum entry are lowered here too, as the body of a function that returns them, not only when
     * [ExpressionToStatementLowering] builds that function: the passes in between ([RangeValueLowering], [ForLoopsLowering]) need the argument in place of the parameter
     * (`val squares = (1..5).map { it * it }`). What is one `return` afterwards stays the plain expression; otherwise the block of [origin] keeps the function.
     */
    private fun hosted(body: IrExpressionBody, origin: IrStatementOrigin, ctx: GoktContext, file: IrFile) {
        val init = body.expression
        val fn = initialiserFunction(init, ctx, file)
        val block = fn.body as IrBlockBody
        if (!containsInlined(fn)) return
        FunctionPass(fn, ctx, file).run()
        val only = (block.statements.singleOrNull() as? IrReturn)?.takeIf { returnsOf(fn) == 1 }
        body.expression = only?.value ?: IrBlockImpl(init.startOffset, init.endOffset, init.type, origin).apply { statements += fn }
    }

    private fun returnsOf(fn: IrFunction): Int {
        var n = 0
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitReturn(expression: IrReturn) {
                if (expression.returnTargetSymbol == fn.symbol) n++
                super.visitReturn(expression)
            }
        }, null)
        return n
    }

    private fun declaration(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration, ctx: GoktContext, file: IrFile) {
        when (d) {
            is IrSimpleFunction -> if (d.body != null && containsInlined(d)) FunctionPass(d, ctx, file).run()
            is org.jetbrains.kotlin.ir.declarations.IrConstructor -> if (d.body != null && containsInlined(d)) FunctionPass(d, ctx, file).run()
            is IrProperty -> {
                d.getter?.let { declaration(it, ctx, file) }
                d.setter?.let { declaration(it, ctx, file) }
                d.backingField?.initializer?.let { hosted(it, GoktOrigins.INIT_FUNC, ctx, file) }
            }
            is org.jetbrains.kotlin.ir.declarations.IrClass -> d.declarations.forEach { declaration(it, ctx, file) }
            // the body of an enum entry is a class of its own (P-09, Q13)
            is org.jetbrains.kotlin.ir.declarations.IrEnumEntry -> d.correspondingClass?.let { declaration(it, ctx, file) } ?: d.initializerExpression?.let { hosted(it, GoktOrigins.ENTRY_ARGS, ctx, file) }
            else -> {}
        }
    }

    private fun containsInlined(f: IrFunction): Boolean {
        var found = false
        f.body?.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitContainerExpression(expression: IrContainerExpression) {
                if (expression is IrReturnableBlock || expression is IrInlinedFunctionBlock) found = true else super.visitContainerExpression(expression)
            }
        }, null)
        return found
    }
}

/** A function that returns [init], the initializer of a top-level property or the call of an enum entry: the code that needs statements in front of [init] puts them into its body. */
internal fun initialiserFunction(init: IrExpression, ctx: GoktContext, file: IrFile): IrSimpleFunction {
    val fn = ctx.irBuiltIns.irFactory.buildFun {
        name = Name.identifier("<init>")
        origin = GoktOrigins.INITIALIZER
        returnType = init.type
        startOffset = init.startOffset
        endOffset = init.endOffset
    }
    fn.parent = file
    fn.body = ctx.irBuiltIns.irFactory.createBlockBody(init.startOffset, init.endOffset).apply {
        statements += IrReturnImpl(init.startOffset, init.endOffset, ctx.irBuiltIns.nothingType, fn.symbol, init)
    }
    return fn
}

private val TEMP = Name.identifier("_t")

/**
 * P-309: the `ptr` calls whose operand [ReturnableBlocks] replaced by the caller's argument of an inline function (a field, an element), with the message IrToGo
 * reports when Go cannot take that argument's address after all (a field of a class that has no Go struct field).
 */
internal object InlinedPointers {
    private val messages = java.util.Collections.synchronizedMap(java.util.WeakHashMap<IrCall, String>())
    fun mark(c: IrCall, message: String) { messages[c] = message }
    fun message(c: IrCall): String? = messages[c]
}

private class FunctionPass(private val fn: IrFunction, private val ctx: GoktContext, private val file: IrFile) {
    private val b = ctx.irBuiltIns
    /** Of [fn] as it was before this pass: a lambda that assigns a local may be out of the tree while its call is rewritten. */
    private val effects = Effects(fn, CalleeAnswers())
    private val calleeVars = ArrayList<Pair<IrVariable, IntArray>>()
    private val userNames = HashSet<String>()
    private val userNameCount = HashMap<String, Int>() // how many user declarations (parameters, variables, local functions) have the name
    private val userVars = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
    private val lambdaParams = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()) // P-308: lookups only
    private val userLambdaParams = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()) // P-309: of a lambda written at the call site; lookups only
    private val locations = LinkedHashMap<IrVariable, IrCall>() // P-309: argument copy -> the first `ptr` that reads it, for [collapse] (IR elements compare by identity); in order: leftovers are reported
    private fun userName(n: String) { userNames += n; userNameCount.merge(n, 1, Int::plus) }
    private val stmtBlocks = java.util.IdentityHashMap<IrElement, Boolean>()
    private val functions = ArrayList<IrFunction>().apply { add(fn) }
    private val aliasName = java.util.IdentityHashMap<IrVariable, String>() // user temporary -> user name of the parameter that aliased it
    private val receiverAliases = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()) // P-447: the variables whose name in [preferred] a receiver lent (`g` of `g.block(gctx)`), not a parameter that the user wrote; lookups only
    private val preferred = LinkedHashMap<IrVariable, String>() // callee variable -> the user name of the lambda parameter that was its alias

    /** P-448: the inlined parameters that stay variables of their declared type ([narrowedElsewhere]); lookups only. */
    private val keepsType = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
    private val keepsAny = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())

    /**
     * P-448 (MQ-018): fills [keepsType]. `inline fun show(x: Shape) { if (x is Circle) println(x.r) else if (x is Square) println(x.side) }` called with `val c = Circle(1)`: with `c`
     * in the place of `x` the smart cast of the second branch would be one of a `Circle` to `Square`, which no Go type assertion can say. Such a parameter (its
     * argument has a final type, and something in the body smart-casts it to a class the argument is not, or a `when (x)` tests it with `is`, which is a type switch in Go)
     * is the variable `var x Shape = c`, and the tests and casts are the ones of the same function that is not inline. Reads through copies (the subject of a `when`, a
     * parameter of a nested inline call) count.
     *
     * P-778: so is a parameter that is a tuple, an entry or a function value of another Go type than its argument ([otherComponents]).
     */
    private fun narrowedElsewhere() {
        val copies = java.util.IdentityHashMap<IrVariable, MutableList<IrVariable>>()
        val casts = java.util.IdentityHashMap<IrVariable, MutableList<IrType>>()
        val switched = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()) // the subjects of a `when` with an `is`
        val params = ArrayList<IrVariable>()
        val parts = java.util.IdentityHashMap<IrVariable, MutableSet<Int>>() // the components of a tuple or an entry that are read, -1 for the value of a block
        fun read(e: IrExpression?): IrVariable? = when (e) {
            is IrGetValue -> e.symbol.owner as? IrVariable
            is IrTypeOperatorCall -> if (e.operator == IrTypeOperator.IMPLICIT_CAST) read(e.argument) else null
            else -> null
        }
        fun part(e: IrExpression?, i: Int) { read(e)?.takeIf { hasParts(it.type) }?.let { parts.getOrPut(it) { HashSet() } += i } }
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                if (inlinedParam(declaration) && !declaration.isVar) params += declaration
                read(declaration.initializer)?.let { copies.getOrPut(it) { ArrayList() } += declaration }
                super.visitVariable(declaration)
            }
            override fun visitCall(expression: IrCall) {
                val f = expression.symbol.owner
                (SmartCastReads.component(f) ?: if (f.name.asString() == "invoke") -1 else null)?.let { part(expression.arguments.getOrNull(0), it) }
                super.visitCall(expression)
            }
            override fun visitContainerExpression(expression: IrContainerExpression) { part(expression.statements.lastOrNull() as? IrExpression, -1); super.visitContainerExpression(expression) }
            override fun visitWhen(expression: IrWhen) { for (b in expression.branches) part(b.result, -1); super.visitWhen(expression) }
            override fun visitReturn(expression: IrReturn) { part(expression.value, -1); super.visitReturn(expression) }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.IMPLICIT_CAST) read(expression)?.let { casts.getOrPut(it) { ArrayList() } += expression.typeOperand }
                else if (expression.operator == IrTypeOperator.INSTANCEOF || expression.operator == IrTypeOperator.NOT_INSTANCEOF)
                    read(expression.argument)?.takeIf { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }?.let { switched += it }
                super.visitTypeOperator(expression)
            }
        }, null)
        for (p in params) {
            // what [collapse] would put in the place of the parameter: the argument behind the inliner's temporaries (`tmp0: Shape = c`)
            var root: IrExpression? = p.initializer
            val chain = arrayListOf(p)
            while (true) {
                if (root is IrTypeOperatorCall && root.operator == IrTypeOperator.IMPLICIT_CAST) { root = root.argument; continue }
                val v = (root as? IrGetValue)?.symbol?.owner as? IrVariable ?: break
                if (v.isVar || !(inlinedParam(v) || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)) break
                chain += v
                root = v.initializer
            }
            val given = root?.type ?: continue
            // any other argument has a temporary of the parameter's type already
            if (root is IrGetValue && otherComponents(p, root.symbol.owner.type, parts, copies)) { keepsType += p; continue }
            val c = given.classOrNull?.takeIf { it.isBound }?.owner ?: continue
            // P-870: `xs + b` with `val b = null`: the variable of a `Nothing?` is a Go `any`, the parameter the null of its own type
            if (given.isNullableNothing() && root !is IrConst && !isErased(p.type) && !p.type.isNullableNothing()) { keepsType += chain; continue }
            if (given.isNothing() || TypeMapper.isException(given) || (given.isNullableNothing() && !isErased(p.type))) continue
            // a value of a Go interface type (an open class, an interface, `Any`) can be asserted to be another class; anything else has one Go type
            val oneGoType = (c.kind != org.jetbrains.kotlin.descriptors.ClassKind.INTERFACE && c.modality == org.jetbrains.kotlin.descriptors.Modality.FINAL) ||
                TypeMapper.isCollection(given.makeNotNull()) || TypeMapper.isMutableListOrNullable(given) || gokotlin.backend.codegen.FuncTypes.isFunctionType(given)
            if (!oneGoType) continue
            if (p.type.classOrNull.let { it == null || it == given.classOrNull }) continue
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
            fun foreign(v: IrVariable): Boolean = seen.add(v) &&
                (v in switched || casts[v].orEmpty().any { t -> t.classOrNull?.let { !given.isSubtypeOfClass(it) } == true } || copies[v].orEmpty().any(::foreign))
            if (!foreign(p)) continue
            // an argument that stays in a temporary has the declared type there: the parameter may be that temporary, only an `Any` must not take the type of the argument
            if (root is IrGetValue || root is IrConst || root is IrGetObjectValue) keepsType += p else keepsAny += chain
        }
    }

    /**
     * P-778: true when the inlined parameter [p] is a tuple, an entry or a function value whose Go type is not the one of its argument of the type [given] (`inline fun f(q: Pair<String, Int?>)` called with a
     * `Pair<String, Int>`), and the body reads a component that differs (`q.second`, an `Int?` for the body and an `int` in the argument), calls the function or has the parameter as the value
     * of a block. [parts] are the components that are read, by variable, -1 for a call and such a value. Where the parameter goes to a place of its own type the argument is converted there, as any value.
     */
    private fun otherComponents(p: IrVariable, given: IrType, parts: Map<IrVariable, Set<Int>>, copies: Map<IrVariable, List<IrVariable>>): Boolean {
        val (from, to) = given.makeNotNull() to p.type.makeNotNull()
        if (from.classOrNull != to.classOrNull || from == to || !hasParts(to)) return false
        fun args(t: IrType) = (t as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.map { (it as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type }
        val (a, b) = (args(from) ?: return false) to (args(to) ?: return false)
        val other = TypeMapper.withIdentityNames { a.indices.filterTo(HashSet()) { i -> a[i] != null && b[i] != null && TypeMapper.map(a[i]!!) != TypeMapper.map(b[i]!!) } }
        if (other.isEmpty()) return false
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
        fun read(v: IrVariable): Boolean = seen.add(v) && (parts[v].orEmpty().any { it == -1 || it in other } ||
            copies[v].orEmpty().any { !inlinedParam(it) && it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && read(it) })
        return read(p)
    }

    private fun hasParts(t: IrType): Boolean = TypeMapper.isTuple(t) || TypeMapper.isEntry(t.makeNotNull()) || gokotlin.backend.codegen.FuncTypes.isFunctionType(t)

    fun run() {
        narrowedElsewhere()
        fn.body!!.transformChildrenVoid(StripCasts())
        // the locals of a fused chain (P-142) are numbered again with the hoisted locals of the inlined calls ([claim] in the transformer)
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                FusedLocals.baseOf(declaration)?.let { declaration.name = Name.identifier(it) }
                super.visitVariable(declaration)
            }
        }, null)
        prepare()
        pointersToArguments()
        mark(fn.body, true)
        markTails()
        Transformer().let { fn.body!!.transformChildrenVoid(it) }
        IterableSources.SizeHints().let { fn.body!!.transformChildrenVoid(it) }
        // a copy that no [collapse] replaced by its argument would leave `&_t1`: never silently (none is known; the argument containers and inlined bodies are all collapsed)
        for ((_, at) in locations) report(at, "`ptr` of a parameter of an inline function takes the address of a copy of the argument; call `ptr` at the call site")
    }

    // ------------------------------------------------------------ 1 + 2: positions and names

    /**
     * P-138 (Q442): the receiver of a lambda with receiver that an inline function calls (`group { }`, `newServeMux { }`) is the Kotlin parameter `$this$group`, in Go
     * `_this_group`. A Go developer names it after its type: `group`, `mux`, `server`, `config`, `sb`; kept distinct from every name of the function (`mux_1`).
     */
    private fun nameReceivers() {
        val receivers = ArrayList<IrVariable>()
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                if (declaration.name.asString().startsWith("\$this\$")) receivers += declaration
                super.visitVariable(declaration)
            }
        }, null)
        val claimed = HashSet<String>()
        val byCallee = java.util.IdentityHashMap<IrVariable, String>() // the receivers of `get`, `post` ... that all name the one `mux` are called alike
        for (v in receivers) {
            fillNames()
            // one that only names another variable (`buildString`'s `sb`, the `mux` of `newServeMux`) is called like it: that variable adopts the name ([collapse]), so a nested call of the same function gets a distinct one
            var callee = (v.initializer as? IrGetValue)?.symbol?.owner as? IrVariable
            while (callee != null && callee.origin != IrDeclarationOrigin.DEFINED) callee = (callee.initializer as? IrGetValue)?.symbol?.owner as? IrVariable // through the temporaries of the inliner
            val base = (if (callee != null) callee.name.asString() else receiverName(v.type)) ?: continue
            val name = (if (callee != null) byCallee[callee] else null) ?: (if (base !in claimed && (callee != null || base !in allNames)) base else fresh(base)).also {
                claimed += it
                allNames += it
                if (callee != null) byCallee[callee] = it
            }
            v.name = Name.identifier(name)
            receiverVars += v
        }
    }

    private val receiverVars = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()) // aliases of another variable: not user names

    private fun receiverName(t: IrType): String? {
        val cls = t.classOrNull?.takeIf { it.isBound }?.owner?.name?.asString() ?: return null
        when (cls) {
            "StringBuilder" -> return "sb"
            "MutableList" -> return "list"
            "MutableMap" -> return "m"
            "MutableSet" -> return "set"
        }
        val cut = (1 until cls.length).lastOrNull { (cls[it].isUpperCase() && (cls[it - 1].isLowerCase() || cls[it - 1].isDigit())) } ?: 0
        val word = cls.substring(cut)
        val n = if (word.all { it.isUpperCase() || it.isDigit() }) word.lowercase() else word.replaceFirstChar { it.lowercaseChar() }
        return n.takeIf { GoSyntax.isValidIdentifier(it) && !GoNameRules.needsEscape(it) && it !in GoNameRules.IMPORT_QUALIFIERS && n.length > 1 }
    }

    private fun prepare() {
        fn.parameters.forEach { userName(it.name.asString()) }
        nameReceivers()
        val lambdaParamStack = ArrayList<Set<String>>()
        // `site` null: user code; otherwise the call-site range everything below is mapped to; `range`: the outermost call site
        fun walk(e: IrElement, site: IntArray?, range: IntArray?, near: IntArray? = null) {
            if (site != null) { e.startOffset = site[0]; e.endOffset = site[1] }
            else if (e.startOffset < 0 && near != null) { e.startOffset = near[0]; e.endOffset = near[1] } // compiler-made nodes (argument variables)
            val here = if (e.startOffset >= 0) intArrayOf(e.startOffset, e.endOffset) else near
            var childSite = site
            var childRange = range
            var pushed = false
            when (e) {
                is IrReturnableBlock -> if (site == null) { childSite = intArrayOf(e.startOffset, e.endOffset); childRange = childSite }
                is IrInlinedFunctionBlock -> {
                    val isLambda = e.inlinedFunctionSymbol == null
                    // P-308: the parameters of an inlined lambda carry the names its author wrote (`outer` of `let { outer -> }`)
                    if (isLambda) for (st in e.statements) if (st is IrVariable && st.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) lambdaParams += st
                    val atCallSite = isLambda && e.inlinedFunctionFileEntry === file.fileEntry && range != null &&
                        e.inlinedFunctionStartOffset >= range[0] && e.inlinedFunctionEndOffset <= range[1]
                    if (atCallSite) {
                        childSite = null
                        for (st in e.statements) if (st is IrVariable && st.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) userLambdaParams += st
                        val names = e.statements.filterIsInstance<IrVariable>().filter { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER }
                        val ancestors = lambdaParamStack.flatten()
                        for (v in names) {
                            val n = v.name.asString()
                            if (n in ancestors) v.name = Name.identifier(fresh(n))
                        }
                        lambdaParamStack += names.map { it.name.asString() }.toSet()
                        pushed = true
                    }
                }
                is IrVariable -> if (site != null) calleeVars += e to site else if (e !in receiverVars && !FusedLocals.isFused(e)) { userName(e.name.asString()); userVars += e }
                is IrValueParameter -> { userName(e.name.asString()); if (site != null) calleeParameters += e }
                is IrSimpleFunction -> if (e !== fn) { if (site == null) userName(e.name.asString()); functions += e }
                else -> {}
            }
            if (e is IrInlinedFunctionBlock && childSite == null && site != null) { /* lambda written at the call site: user code again */ }
            e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = walk(element, childSite, childRange, here)
            }, null)
            if (pushed) lambdaParamStack.removeAt(lambdaParamStack.size - 1)
        }
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = walk(element, null, null)
        }, null)
        // P-505: the parameter of a lambda of the callee (`yield` in `seq { yield -> }`) must not hide what the user's code inlined into that lambda calls by its name
        for (p in calleeParameters) if (hides(p)) {
            val n = p.name.asString()
            p.name = Name.identifier(fresh(n))
            userNameCount[n]?.let { userNameCount[n] = it - 1 } // the name is the user's alone now (see [claim])
        }
        // within one inlined call (outermost call site) names stay distinct, so a callee nested in a callee cannot capture; sibling calls reuse names
        val seen = java.util.IdentityHashMap<IntArray, HashSet<String>>()
        for ((v, site) in calleeVars) {
            val n = v.name.asString()
            if (n.startsWith("<") || n.startsWith("_t")) continue
            val names = seen.getOrPut(site) { HashSet() }
            // P-143 (I4): the variable of a fused loop named after the lambda's parameter: the pass chose it against every variable the loop reads, and the user's lambda
            // parameter of that name (I3) is collapsed into it
            if ((n in userNames && !FusedLocals.keepsName(v)) || n in names) v.name = Name.identifier(fresh(n))
            names += v.name.asString()
        }
    }

    private val calleeParameters = ArrayList<IrValueParameter>()

    /** True when the function of the parameter [p] reads or declares another value with the name of [p]; the parameter of an inlined lambda that just gets [p] (through temporaries) is the same value. */
    private fun hides(p: IrValueParameter): Boolean {
        val f = p.parent as? IrFunction ?: return false
        var found = false
        fun same(d: IrDeclaration): Boolean = d === p || d is IrVariable && (d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER || d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) && !d.isVar && (d.initializer as? IrGetValue)?.symbol?.owner?.let(::same) == true
        // the parameter of a lambda that just gets another variable: gone when nobody reads it, and a read counts below
        fun passes(d: IrVariable): Boolean = d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER && d.initializer is IrGetValue
        f.body?.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner.let { it.name == p.name && !same(it) }) found = true }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name == p.name && !same(declaration) && !passes(declaration)) found = true else super.visitVariable(declaration) }
        }, null)
        return found
    }

    private val hoisted = HashSet<String>() // names of the variables that hoisted blocks left in the enclosing scope (P-130)

    private fun claim(v: IrVariable) {
        val n = v.name.asString()
        if (n.startsWith("<") || n.startsWith("_t")) return
        // P-143: a local of the user's lambda (`map { var points = ...; points }`) hoisted with the lambda's body keeps its name unless another declaration has it
        val ownName = v in userVars && userNameCount[n] == 1
        if (n in hoisted || (n in userNames && !ownName)) v.name = Name.identifier(fresh(n))
        hoisted += v.name.asString()
    }

    private val allNames = HashSet<String>()
    private var namesFilled = false
    private fun fillNames() {
        if (namesFilled) return
        namesFilled = true
        fn.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { allNames += declaration.name.asString(); super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { allNames += declaration.name.asString(); super.visitValueParameter(declaration) }
        }, null)
        allNames += userNames
    }

    private fun fresh(base: String): String {
        fillNames()
        var n = 1
        while ("${base}_$n" in allNames) n++
        return "${base}_$n".also { allNames += it }
    }

    // ------------------------------------------------------------ P-309: `ptr` of a parameter of an inline function

    /**
     * P-309: the inliner binds each argument of an inline function to a copy (`tmp0 = xs[1]`, then the parameter `x = tmp0`), so `ptr(x)` in the body would be the
     * address of that copy (`_t1 := xs[1]; fmt.Sscan("42", &_t1)`): a write through the pointer never reaches the caller. Here, before anything is collapsed, every
     * `ptr` of such a parameter (or of a lambda parameter of the callee's own code that was bound to it) is resolved to the caller's argument:
     * - a variable or a parameter of the caller: `ptr` reads it (`&n`); so do the body's reads of the parameter as a value when it is a `val` or a parameter;
     * - a field of a class with a default getter (`s.hits`) or an element of a list or an array (`xs[i]`) whose receiver and index denote the same thing when the
     *   `ptr` runs ([stable]): the copy becomes the argument at each `ptr` ([locations], replaced in [collapse]): `&s.Hits`, `&xs[i]`;
     * - anything else (a call, a constant, a map element, a `var` index that the call writes, a body that also reads the parameter as a value when the argument is a
     *   `var`, a field or an element) is an error at the call.
     * A lambda parameter of a lambda written at the call site is the user's own variable: `ptr(it)` stays the address of `it`.
     */
    private fun pointersToArguments() {
        val body = fn.body ?: return
        val container = java.util.IdentityHashMap<IrVariable, IrContainerExpression>() // a variable -> the block whose statement it is
        val calleeOf = java.util.IdentityHashMap<IrVariable, IrInlinedFunctionBlock>() // a parameter of an inlined function or lambda -> its block
        val reads = java.util.IdentityHashMap<IrValueSymbol, MutableList<IrGetValue>>()
        val boundBy = java.util.IdentityHashMap<IrExpression, IrVariable>() // the read that is the whole initializer of a variable -> that variable
        val pointers = ArrayList<Pair<IrCall, List<IrElement>>>() // `ptr(v)` of a variable, with the elements around it (outermost first)
        val pointerOf = java.util.IdentityHashMap<IrExpression, Pair<IrCall, List<IrElement>>>() // the operand of such a `ptr` -> the `ptr`
        val pointed = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrValueSymbol, Boolean>()) // every variable some `ptr` reads
        val stack = ArrayList<IrElement>()
        body.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                stack += element
                when (element) {
                    is IrContainerExpression -> for (st in element.statements) if (st is IrVariable) {
                        container[st] = element
                        if (element is IrInlinedFunctionBlock && inlinedParam(st)) calleeOf[st] = element
                    }
                    is IrVariable -> (element.initializer as? IrGetValue)?.let { boundBy[it] = element }
                    is IrGetValue -> reads.getOrPut(element.symbol) { ArrayList() } += element
                    is IrCall -> if (isPtr(element)) (element.arguments[0] as? IrGetValue)?.let {
                        pointed += it.symbol
                        val p = element to ArrayList(stack)
                        pointers += p
                        pointerOf[it] = p
                    }
                    else -> {}
                }
                element.acceptChildren(this, null)
                stack.removeAt(stack.size - 1)
            }
        }, null)
        if (pointers.isEmpty()) return

        // a copy of an argument: a parameter of an inlined function or of a lambda of the callee's code, or a temporary of the inliner's argument container
        fun copy(v: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration): Boolean = v is IrVariable && !v.isVar && v.initializer != null && (
            (calleeOf[v] != null && v !in userLambdaParams) ||
                (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && container[v]?.let { it is IrBlock && it.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER } == true))
        // the copy that [v] was bound from, up to the one that holds the argument
        fun root(v: IrVariable): IrVariable {
            var r = v
            while (true) r = ((r.initializer as? IrGetValue)?.symbol?.owner)?.takeIf(::copy) as? IrVariable ?: return r
        }

        val done = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
        for ((call, around) in pointers) {
            val v = (call.arguments[0] as IrGetValue).symbol.owner as? IrVariable ?: continue
            if (!copy(v) || calleeOf[v] == null) continue
            val r = root(v)
            if (!done.add(r)) continue
            // the copies bound from [r] (a parameter passed on to another inline function, a callee's lambda parameter) and the `ptr`s that read one of them
            val members = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>()).apply { add(r) }
            val group = ArrayList<Pair<IrCall, List<IrElement>>>()
            var valueRead: IrVariable? = null
            val values = ArrayList<IrGetValue>() // the reads of a member as a value
            val queue = ArrayDeque<IrVariable>().apply { add(r) }
            while (queue.isNotEmpty()) {
                val m = queue.removeFirst()
                for (g in reads[m.symbol].orEmpty()) {
                    val bound = boundBy[g] // the read is the whole value of another variable
                    val ptr = pointerOf[g]
                    when {
                        ptr != null -> group += ptr
                        bound != null && copy(bound) -> if (members.add(bound)) queue += bound
                        else -> { if (valueRead == null) valueRead = m; values += g }
                    }
                }
            }
            val (what, where, name) = describe(v, around)
            fun fail(why: String) = report(call, "`ptr` of $what of $where takes the address of a copy of the argument: $why")
            val alsoValue = "`$name` also reads $what as a value; copy it into a local `var` there and take `ptr` of that, or call `ptr` at the call site"
            val arg = r.initializer!!
            val target = (arg as? IrGetValue)?.symbol?.owner
            when {
                // a temporary of another lowering (`?.`, `?:`) is a copy too
                // a variable: `ptr` reads it. The body's reads of the parameter as a value read it too when it is a `val` or a parameter (only the pointer changes it, so the
                // parameter is the variable, as the substitution of [collapse] has it), not a `var` (a lambda of the call could assign it: the copy and the variable would differ)
                target != null && (target is IrValueParameter || (target is IrVariable && target.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)) ->
                    if (valueRead != null && target is IrVariable && (target.isVar || target.isLateinit)) fail(alsoValue)
                    else {
                        for ((p, _) in group) p.arguments[0] = IrGetValueImpl(p.arguments[0]!!.startOffset, p.arguments[0]!!.endOffset, arg.type, target.symbol, null)
                        for (g in values) { g.symbol = target.symbol; g.type = arg.type }
                    }
                !addressable(arg) -> fail("the argument is not a variable, a field of a class of the program or an element of a list or an array; pass one of those, or call `ptr` at the call site")
                !stable(arg, container[r], group, pointed) -> fail("the list, the index or the object of the argument may change before `ptr` runs (a `var` that the call or a lambda writes, or a computed value); pass a `val`, or call `ptr` at the call site")
                valueRead != null -> fail(alsoValue)
                else -> {
                    for ((p, _) in group) p.arguments[0] = IrGetValueImpl(p.arguments[0]!!.startOffset, p.arguments[0]!!.endOffset, r.type, r.symbol, null)
                    locations[r] = call
                    for ((p, _) in group) InlinedPointers.mark(p, "`ptr` of $what of $where takes the address of a copy of the argument: the argument is not addressable in Go; pass a variable, a field of a class of the program or an element of a list or an array, or call `ptr` at the call site")
                }
            }
        }
    }

    /** `the parameter `x`` / `the receiver` and `the inline function `addr`` / `the inline property `$`` for a message about the `ptr` [at] of [v]. */
    private fun describe(v: IrVariable, at: List<IrElement>): Triple<String, String, String> {
        val block = at.lastOrNull { it is IrInlinedFunctionBlock && it.inlinedFunctionSymbol != null } as? IrInlinedFunctionBlock
        val f = block?.inlinedFunctionSymbol?.owner
        val property = (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner
        val name = property?.name?.asString() ?: (f as? IrSimpleFunction)?.name?.asString() ?: "?"
        val where = when {
            property != null -> "the inline property `$name`"
            else -> "the inline function `$name`"
        }
        val n = v.name.asString()
        val what = when {
            v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER || n == "this" || n == "<this>" || n.startsWith("\$this") -> "the receiver"
            v in lambdaParams -> "the lambda parameter `$n`"
            else -> "the parameter `$n`"
        }
        return Triple(what, where, name)
    }

    private fun isPtr(c: IrCall): Boolean {
        val callee = c.symbol.owner
        return callee.name.asString() == "ptr" && c.arguments.size == 1 && (callee.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin"
    }

    /** [e] is what Go can take the address of (IrToGo's rule, Q152): a field of a class with a default getter, or an element of a list or an array. */
    private fun addressable(e: IrExpression): Boolean = e is IrCall && (fieldRead(e) || gokotlin.backend.Builtins.isElementRead(e))

    /** The read of a property with a backing field and a default getter of a class (not a Go stub's): Go's `p.field`. */
    private fun fieldRead(c: IrCall): Boolean {
        val getter = c.symbol.owner
        val property = getter.correspondingPropertySymbol?.owner ?: return false
        return property.getter === getter && property.backingField != null && getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR &&
            getter.parent is org.jetbrains.kotlin.ir.declarations.IrClass && c.arguments.size == 1 && GoStub.ofFunction(getter) == null
    }

    /**
     * The field or element [e] is the same one when a `ptr` of [group] runs as where the argument was evaluated: its receiver (and index) are constants, objects,
     * `val`s or parameters, `val` fields of such (a final default getter), or `var`s that nothing writes inside [scope] (the block that evaluates the argument and
     * runs the inlined body), in no lambda of the function and through no `ptr` ([pointed]), with every `ptr` of [group] outside any lambda of [scope].
     */
    private fun stable(e: IrExpression, scope: IrContainerExpression?, group: List<Pair<IrCall, List<IrElement>>>, pointed: Set<IrValueSymbol>): Boolean {
        fun value(x: IrExpression?): Boolean = when (x) {
            is IrConst, is IrGetObjectValue -> true
            is IrGetValue -> when (val o = x.symbol.owner) {
                is IrValueParameter -> x.symbol !in pointed
                is IrVariable -> !o.isLateinit && x.symbol !in pointed && (!o.isVar || unwritten(o, scope, group))
                else -> false
            }
            is IrCall -> fieldRead(x) && x.symbol.owner.correspondingPropertySymbol?.owner?.isVar == false &&
                x.symbol.owner.modality == org.jetbrains.kotlin.descriptors.Modality.FINAL && value(x.arguments[0])
            else -> false
        }
        return e is IrCall && e.arguments.all { value(it) }
    }

    /** No assignment of [v] inside [scope] or inside a lambda / local function of the function, and no `ptr` of [group] inside a lambda of [scope]. */
    private fun unwritten(v: IrVariable, scope: IrContainerExpression?, group: List<Pair<IrCall, List<IrElement>>>): Boolean {
        if (scope == null) return false
        for ((_, around) in group) {
            val k = around.indexOfFirst { it === scope }
            if (k < 0 || around.drop(k + 1).any { it is IrFunction }) return false
        }
        var written = false
        fun scan(root: IrElement, inFunction: Boolean) = root.acceptChildren(object : IrVisitorVoid() {
            var depth = if (inFunction) 1 else 0
            override fun visitElement(element: IrElement) { if (!written) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) { depth++; super.visitFunction(declaration); depth-- }
            override fun visitSetValue(expression: IrSetValue) {
                if (expression.symbol == v.symbol && (depth > 0 || !inFunction)) written = true
                super.visitSetValue(expression)
            }
        }, null)
        scan(scope, false)
        fn.body?.let { b -> b.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!written) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) = scan(declaration, true)
        }, null) }
        return !written
    }

    private fun report(at: IrElement, message: String) {
        val fe = file.fileEntry
        val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
        val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
        ctx.diagnostics.report(gokotlin.backend.GoktDiagnostic(fe.name, line, col, message))
    }

    // ------------------------------------------------------------ generic substitution leftovers

    private fun isErased(t: IrType): Boolean = t.fq() == "kotlin.Any"

    /**
     * The inliner substitutes a callee's type parameter by its upper bound (`T` -> `Any?`) and wraps the uses in `IMPLICIT_CAST`s.
     * Go code needs the real type, so: argument variables take the type of their argument, and a cast that only restores that type
     * (up to `Any?`, to the same class, to a supertype, or onto a block whose value it types) disappears. Any other cast (a smart cast, S3-08) stays and
     * is reported by IrToGo.
     */
    private inner class StripCasts : IrElementTransformerVoid() {
        private val retyped = java.util.IdentityHashMap<IrVariable, Boolean>()
        /** The element type of the collection that a `for` walks, by the variable of its iterator; lookups only. */
        private val walked = java.util.IdentityHashMap<IrVariable, IrType>()

        /** The variables that hold the arguments of an inlined function of the stdlib; lookups only. */
        private val ofStdlib = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            val inlined = expression as? IrInlinedFunctionBlock
                ?: expression.takeIf { it.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER }?.statements?.lastOrNull()?.let { it as? IrReturnableBlock }?.statements?.singleOrNull() as? IrInlinedFunctionBlock
            if (inlined?.inlinedFunctionFileEntry?.name?.startsWith("<stdlib>") == true) for (st in expression.statements) if (st is IrVariable) ofStdlib += st
            return super.visitContainerExpression(expression)
        }

        /** A body of the stdlib only reads the list it walks: the variable is the slice (`_t1 := *r.items`), not the pointer to it that a `MutableList` is in Go. */
        private fun readOnly(t: IrType): IrType =
            if (t.fq() == "kotlin.collections.MutableList") b.listClass.typeWith(IterableSources.elementType(t) ?: return t).let { if (t.isMarkedNullable()) it.makeNullable() else it } else t

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.transformChildrenVoid(this)
            val init = declaration.initializer
            if (init != null && !declaration.isVar && declaration !in keepsType && declaration !in keepsAny) {
                if (inlinedParam(declaration) || declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)
                    IterableSources.narrowed(declaration.type, init.type)?.let {
                        val t = if (declaration in ofStdlib) readOnly(it) else it
                        retype(declaration, t)
                    }
                // the pointer of a `MutableList` read as a `List` in each branch of `(x.a ?: x.b).count { }`, `(try { a } catch ...).map { }`: the value has one Go variable, a slice
                if (declaration.type.fq() == "kotlin.collections.List" && init.type.fq() == "kotlin.collections.MutableList" && (init is IrContainerExpression || init is IrWhen || init is IrTry)) retypeBlock(init, declaration.type)
                // the same for the elements of a collection of collections: the `inner` of `Iterable<Iterable<E>>.flatten()` over a `List<Set<Int>>` is a `Set<Int>`
                val c = init as? IrCall
                val name = c?.symbol?.owner?.name?.asString()
                if (name == "iterator" && c.origin == IrStatementOrigin.FOR_LOOP_ITERATOR) c.arguments.getOrNull(0)?.type?.let(IterableSources::elementType)?.let { walked[declaration] = it }
                if (name == "next" && c.origin == IrStatementOrigin.FOR_LOOP_NEXT)
                    ((c.arguments.getOrNull(0) as? IrGetValue)?.symbol?.owner as? IrVariable)?.let { walked[it] }?.let { IterableSources.narrowed(declaration.type, it) }?.let { retype(declaration, it) }
            }
            if (init != null && isErased(declaration.type) && !declaration.isVar && !isErased(init.type) && declaration !in keepsType && declaration !in keepsAny &&
                (inlinedParam(declaration) || declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)) {
                declaration.type = init.type
                retyped[declaration] = true
            }
            return declaration
        }

        private fun retype(v: IrVariable, t: IrType) {
            v.type = t
            retyped[v] = true
        }

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            val o = expression.symbol.owner
            if (o is IrVariable && retyped.containsKey(o)) expression.type = o.type
            return expression
        }

        /** P-768: `element!!` of a retyped variable is of its type too: the `List<Int>` that `listOfNotNull<Iterable<Int>>(xs)` stores is converted there. */
        override fun visitCall(expression: IrCall): IrExpression {
            expression.transformChildrenVoid(this)
            val read = expression.arguments.singleOrNull() as? IrGetValue ?: return expression
            if (isNotNullCheck(expression) && (read.symbol.owner as? IrVariable)?.let(retyped::containsKey) == true)
                IterableSources.narrowed(expression.type, read.type.makeNotNull())?.let { expression.type = it }
            return expression
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            expression.transformChildrenVoid(this)
            if (expression.operator != IrTypeOperator.IMPLICIT_CAST) return expression
            val arg = expression.argument
            narrowedVariable(arg, expression.type)?.let { expression.type = it; expression.typeOperand = it; return expression }
            // P-497: the receiver of `set?.first()` is cast to the parameter's `Iterable<T>` by the inliner; it is the non-null `Set<T>`
            IterableSources.narrowed(expression.type, if (expression.type.isMarkedNullable()) arg.type else arg.type.makeNotNull())?.let { expression.type = it; expression.typeOperand = it }
            val target = expression.type
            // `String?` to `String` is a smart cast, not a restored type: it reads the box (S3-09)
            val unboxes = arg.type.isMarkedNullable() && !target.isMarkedNullable()
            return when {
                // P-775: `x.also { }.size` of an `x: T` with `T : List<Int>`: the value of the block is a `T`, the cast makes the list of it
                CollectionBounds.boundFor(arg.type, target) != null -> expression
                arg is IrContainerExpression || arg is IrWhen -> { retypeBlock(arg, target); arg }
                isErased(target) -> arg
                // P-744: two `Result`s of other value types are two Go types: the cast is a conversion
                TypeMapper.isResult(arg.type) && TypeMapper.isResult(target) && TypeMapper.map(arg.type.makeNotNull()) != TypeMapper.map(target.makeNotNull()) -> expression
                !unboxes && arg.type.fq() != null && arg.type.fq() == target.fq() -> arg
                // an upcast (`MutableList<Int>` to `List<Int>`) changes nothing at run time
                !unboxes && target.classOrNull?.let { c -> arg.type.isSubtypeOfClass(c) } == true && arg.type.fq() != null -> arg
                else -> expression
            }
        }

        /**
         * P-778: `for (x in q)`, `q.sumOf { }` of a `var q: List<Shape>` that Kotlin reads as the `List<Sq>` it was given last: the `List<Sq>` of the cast to [target], as the `x` is a
         * `Sq`. Null when the cast of [arg] is another one, or changes no Go type.
         */
        private fun narrowedVariable(arg: IrExpression, target: IrType): IrType? {
            val v = (arg as? IrGetValue)?.symbol?.owner as? IrVariable ?: return null
            if (!v.isVar || v.origin != IrDeclarationOrigin.DEFINED) return null
            if (gokotlin.backend.codegen.FuncTypes.isFunctionType(arg.type) && gokotlin.backend.codegen.FuncTypes.isFunctionType(target) || TypeMapper.isComparator(arg.type) && TypeMapper.isComparator(target)) return target.takeIf {
                TypeMapper.withIdentityNames { TypeMapper.map(arg.type.makeNotNull()) != TypeMapper.map(target.makeNotNull()) } && target.makeNotNull().isSubtypeOf(arg.type.makeNotNull(), IrTypeSystemContextImpl(b))
            }
            val sequence = TypeMapper.isSequence(arg.type) && TypeMapper.isSequence(target)
            if (!sequence && !(TypeMapper.isSliceViewOrNullable(arg.type) && (TypeMapper.isSliceViewOrNullable(target) || TypeMapper.isIterable(target)))) return null
            fun element(t: IrType) = if (sequence) ((t as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.arguments?.singleOrNull() as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.type else IterableSources.elementType(t)
            val from = element(arg.type) ?: return null
            val to = element(target) ?: return null
            if (from == to || TypeMapper.withIdentityNames { TypeMapper.map(from) == TypeMapper.map(to) } || !to.isSubtypeOf(from, IrTypeSystemContextImpl(b))) return null
            if (sequence) return target
            return b.listClass.typeWith(to).let { if (target.isMarkedNullable()) it.makeNullable() else it }
        }

        private fun retypeBlock(e: IrExpression, t: IrType) {
            when (e) {
                is IrReturnableBlock -> {
                    e.type = t
                    // the erased `Any` of a lambda's result and `CharSequence`, which has no Go type, restore nothing: `{ it.uppercase() }` of `replaceFirstChar` stays a `String`
                    if (!isErased(t) && t.fq() != "kotlin.CharSequence") e.acceptChildren(object : IrVisitorVoid() {
                        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                        override fun visitReturn(expression: IrReturn) {
                            if (expression.returnTargetSymbol == e.symbol) retypeBlock(expression.value, t)
                            super.visitReturn(expression)
                        }
                    }, null)
                }
                is IrTry -> { e.type = t; retypeBlock(e.tryResult, t); e.catches.forEach { retypeBlock(it.result, t) } }
                is IrContainerExpression -> { e.type = t; (e.statements.lastOrNull() as? IrExpression)?.let { retypeBlock(it, t) } }
                is IrWhen -> { e.type = t; e.branches.forEach { retypeBlock(it.result, t) } }
                else -> {}
            }
        }
    }

    private fun IrType.fq(): String? = (this as? org.jetbrains.kotlin.ir.types.IrSimpleType)?.classFqName?.asString()

    // ------------------------------------------------------------ statement positions

    private fun isUnitish(t: IrType) = TypeMapper.isUnit(t) || t.isNothing()

    private fun mark(e: IrElement?, stmt: Boolean) {
        when (e) {
            null -> {}
            is IrBlockBody -> e.statements.forEach { mark(it, true) }
            is IrContainerExpression -> {
                if (e is IrReturnableBlock && stmt) stmtBlocks[e] = true
                val n = e.statements.size
                e.statements.forEachIndexed { i, s -> mark(s, i < n - 1 || stmt || isUnitish(e.type)) }
            }
            is IrWhen -> e.branches.forEach { mark(it.condition, false); mark(it.result, stmt || isUnitish(e.type)) }
            // the value of a `try` body or catch is the value of the try: a discarded try discards it too (S4-11, `use` as a statement)
            is IrTry -> { mark(e.tryResult, stmt || isUnitish(e.type)); e.catches.forEach { mark(it.result, stmt || isUnitish(e.type)) }; mark(e.finallyExpression, true) }
            is IrLoop -> { mark(e.condition, false); mark(e.body, true) }
            is IrTypeOperatorCall -> mark(e.argument, e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT)
            // P-448: what a block whose value is dropped `return`s is dropped too (`lock.withLock { boxes[id]?.let(block) }` as a statement: the lambda's `Unit?`)
            is IrReturn -> mark(e.value, (e.returnTargetSymbol.owner as? IrReturnableBlock)?.let { stmtBlocks.containsKey(it) || isUnitish(it.type) } == true)
            else -> e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = mark(element, false)
            }, null)
        }
    }

    // ------------------------------------------------------------ P-450: early returns without a loop

    /** The blocks after which their function returns at once: the last statement of a function without result, or the value of a `return`; with that function. Lookups only. */
    private val tailOf = java.util.IdentityHashMap<IrReturnableBlock, IrSimpleFunction>()

    /**
     * Fills [tailOf] for this function and the local functions in it (a lambda is left out: its `return` may be read by the construct that takes it, as in `select`).
     * A `try` without `catch` at the end of the function (`withLock`, `use`) is `defer` and the body in place, where a `return` is as good as anywhere.
     */
    private fun markTails() {
        fun ofFunction(f: IrSimpleFunction) {
            val body = f.body as? IrBlockBody ?: return
            val unit = TypeMapper.isUnit(f.returnType)
            fun target(rb: IrReturnableBlock) { if (unit || rb.type == f.returnType) tailOf[rb] = f }
            // [e] is the last thing that [f] does ([last]), or the value of one of its `return`s; what a tail block returns to itself is too
            fun end(e: IrStatement?, last: Boolean) {
                when (e) {
                    is IrReturnableBlock -> { target(e); if (tailOf[e] === f) end(e.statements.lastOrNull(), last) }
                    is IrContainerExpression -> end(e.statements.lastOrNull(), last)
                    is IrReturn -> if (e.returnTargetSymbol == f.symbol || tailOf[e.returnTargetSymbol.owner as? IrReturnableBlock] === f) end(e.value, last)
                    is IrTypeOperatorCall -> if (unit && e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) end(e.argument, last)
                    is IrWhen -> if (unit) e.branches.forEach { end(it.result, last) }
                    is IrTry -> if (last && e.catches.isEmpty()) end(e.tryResult, true)
                    else -> {}
                }
            }
            end(body.statements.lastOrNull(), true)
            body.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitReturn(expression: IrReturn) {
                    if (expression.returnTargetSymbol == f.symbol && expression !== body.statements.lastOrNull()) end(expression.value, false)
                    super.visitReturn(expression)
                }
            }, null)
        }
        (fn as? IrSimpleFunction)?.takeIf { it.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA }?.let(::ofFunction)
        fn.body!!.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA) ofFunction(declaration)
                super.visitSimpleFunction(declaration)
            }
        }, null)
    }

    private fun returnsTo(e: IrElement, target: IrReturnTargetSymbol): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == target) found = true else super.visitReturn(expression) }
        }, null)
        return found
    }

    /**
     * [body] without its early `return`s to [target], or null when one of them needs a jump. `if (c) { a; return@target v }; rest` is `if (c) { a; <v> } else { rest }`, and `if (!c)
     * { rest }` when the branch has nothing left; `val x = y ?: return@target v; rest` is `val tmp = y; if (tmp == null) <v> else { val x = tmp; rest }`. [value] makes the statements
     * of `<v>`. Nothing runs twice or in another order: a guard has one branch that goes on, and what follows the guard moves to the end of that branch. Nothing is
     * changed unless all of it can be.
     */
    private fun restructured(body: List<IrStatement>, target: IrReturnTargetSymbol, value: (IrExpression) -> List<IrStatement>): List<IrStatement>? {
        val i = body.indexOfFirst { returnsTo(it, target) }
        if (i < 0) return body
        val st = body[i]
        val before = body.subList(0, i)
        val rest = body.subList(i + 1, body.size)
        if (st is IrReturn && st.returnTargetSymbol == target) return if (returnsTo(st.value, target)) null else before + value(st.value)
        // a plain block at the end (`run { if (c) return@target; ... }`): its end is the end of [body]
        if (rest.isEmpty() && st is IrBlock && st.origin == null && st !is IrReturnableBlock && st !is IrInlinedFunctionBlock)
            return restructured(st.statements, target, value)?.let { before + IrBlockImpl(st.startOffset, st.endOffset, b.unitType, null, it) }
        // the parts of the guard: what runs before its `when`, the `when`, and the variable that takes the value of the branch that goes on
        val v = st as? IrVariable
        var e: IrExpression = v?.initializer ?: st as? IrExpression ?: return null
        val pre = ArrayList<IrStatement>()
        var subject = false // `when (x) { .. }`: the temporary and the `when` stay together, WhenLowering makes a `switch` of them
        while (e !is IrWhen) {
            if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) { e = e.argument; continue }
            if (e !is IrBlock || e is IrReturnableBlock || e is IrInlinedFunctionBlock) return null
            subject = pre.isEmpty() && e.origin == IrStatementOrigin.WHEN && e.statements.size == 2
            pre += e.statements.dropLast(1)
            e = e.statements.lastOrNull() as? IrExpression ?: return null
        }
        val w: IrWhen = e
        if (w.origin == IrStatementOrigin.ANDAND || w.origin == IrStatementOrigin.OROR || pre.any { returnsTo(it, target) } || w.branches.any { returnsTo(it.condition, target) }) return null
        // a name of the user's code must not meet another one in the scope it moves to
        if (pre.any { it !is IrVariable || it.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }) return null
        val hasElse = w.branches.lastOrNull().let { it is IrElseBranch || (it?.condition as? IrConst)?.value == true }
        if (v != null && !hasElse) return null
        val goesOn = w.branches.filterNot { cannotComplete(it.result) }
        if (goesOn.size + (if (hasElse) 0 else 1) != 1) return null
        fun statements(x: IrExpression): List<IrStatement> = if (x is IrBlock && x !is IrReturnableBlock && x !is IrInlinedFunctionBlock) x.statements else listOf(x)

        val branches = ArrayList<IrBranch>()
        fun block(at: IrElement, list: List<IrStatement>) = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, list)
        fun empty(br: IrBranch) = (br.result as? IrBlock)?.statements?.isEmpty() == true
        // the `else`; when all it does is the next guard (`if (a) return 1; if (b) return 2; ...`), the chain goes on: `if a { } else if b { }`
        fun last(at: IrElement, done: List<IrStatement>) {
            val next = (done.singleOrNull() as? IrWhen)?.takeIf { !subject && it.origin == IrStatementOrigin.IF && branches.none(::empty) && it.branches.none(::empty) }
            if (next != null) branches += next.branches else branches += IrElseBranchImpl(at.startOffset, at.endOffset, trueConst(at), block(at, done))
        }
        for (br in w.branches) {
            val on = br === goesOn.singleOrNull()
            val done: List<IrStatement> = when {
                !on -> restructured(statements(br.result), target, value)
                v == null -> restructured(statements(br.result) + rest, target, value)
                returnsTo(br.result, target) -> null
                else -> {
                    val given = br.result
                    // the declaration moves with the statements that read it; it gets its new initializer once the whole body is restructured
                    moved[v] = if (given.type == w.type) given else IrTypeOperatorCallImpl(given.startOffset, given.endOffset, w.type, IrTypeOperator.IMPLICIT_CAST, w.type, given)
                    restructured(rest, target, value)?.let { listOf(v) + it }
                }
            } ?: return null
            if (br === w.branches.last() && hasElse) last(br, done) else branches += IrBranchImpl(br.startOffset, br.endOffset, br.condition, block(br.result, done))
        }
        if (!hasElse) {
            val done = restructured(rest, target, value) ?: return null
            if (done.isNotEmpty()) last(st, done)
        }
        val nw = IrWhenImpl(st.startOffset, st.endOffset, b.unitType, IrStatementOrigin.IF)
        when {
            branches.none(::empty) -> {
                nw.branches += branches
                if (subject) {
                    nw.origin = IrStatementOrigin.WHEN
                    return before + IrBlockImpl(st.startOffset, st.endOffset, b.unitType, IrStatementOrigin.WHEN, pre + nw)
                }
            }
            branches.size == 2 && branches[1] is IrElseBranch && empty(branches[0]) && !empty(branches[1]) ->
                nw.branches += IrBranchImpl(st.startOffset, st.endOffset, not(branches[0].condition), branches[1].result)
            branches.size == 2 && branches[1] is IrElseBranch && empty(branches[1]) && !empty(branches[0]) -> nw.branches += branches[0]
            branches.size == 1 && empty(branches[0]) -> nw.branches += branches // the guard at the very end: only its condition runs
            else -> return null
        }
        return before + pre + nw
    }

    /** The initializers that [restructured] will give the variables of the guards (`val x = y ?: return`) once it has succeeded; in order. */
    private val moved = LinkedHashMap<IrVariable, IrExpression>()

    private fun trueConst(at: IrElement) = irConst(at.startOffset, at.endOffset, b.booleanType, IrConstKind.Boolean, true)

    private fun not(c: IrExpression): IrExpression {
        if (c is IrCall && c.symbol == b.booleanNotSymbol) return c.arguments[0]!!
        return IrCallImpl(c.startOffset, c.endOffset, b.booleanType, b.booleanNotSymbol, 0, IrStatementOrigin.EXCL).also { it.arguments[0] = c }
    }

    // ------------------------------------------------------------ 3 + 4: the rewrite

    private inner class Transformer : IrElementTransformerVoid() {
        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            // before the blocks inside are converted, so that the argument variables only the result read are unread ([collapse])
            if (expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) dropDiscardedResult(expression.argument, null)
            return super.visitTypeOperator(expression)
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            functions += declaration
            val r = super.visitFunction(declaration)
            functions.removeAt(functions.size - 1)
            return r
        }

        override fun visitBlock(expression: IrBlock): IrExpression {
            expression.transformChildrenVoid(this)
            return when {
                expression is IrReturnableBlock -> oneExpression(convert(expression))
                expression is IrInlinedFunctionBlock -> expression // flattened by its returnable block
                expression.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER -> {
                    collapse(expression.statements) { it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
                    oneExpression(expression)
                }
                else -> {
                    // a fused chain (P-142): its locals before the loop are named like the hoisted locals of an inlined call, in the order of the code
                    for (st in expression.statements) if (st is IrVariable && FusedLocals.isOuter(st)) claim(st)
                    // P-143 (R1): the source of a fused loop after a barrier (`sortedBy { }`) is the list the barrier's inlined body declares (`result_1`), not a copy of
                    // it (after the claims: the spliced locals were named with their own block)
                    if (expression.statements.any { it is IrVariable && FusedLocals.isTemp(it) }) collapse(expression.statements) { FusedLocals.isTemp(it) }
                    expression
                }
            }
        }
    }

    /**
     * P-337 (MK-27): what is left of an inlined call (its block, the argument container around it) when that is one expression of the block's own type and nothing
     * else (`'-'.b` of `inline val Char.b get() = code.toByte()`: `int8('-')`): that expression. A block holds no value of its own, so the two are the same, and
     * the expression stays an operand where it is (`a && line[1] == '-'.b` is Go's `&&`, not a result temporary assigned in an `if`).
     */
    private fun oneExpression(e: IrExpression): IrExpression {
        var x = e
        while (x is IrBlock && x !is IrReturnableBlock && x !is IrInlinedFunctionBlock && (x.origin == null || x.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER)) {
            val only = x.statements.singleOrNull() as? IrExpression ?: break
            if (only.type != x.type || only is IrReturnableBlock || only is IrInlinedFunctionBlock) break
            x = only
        }
        return x
    }

    private fun temp(type: IrType, at: IrElement): IrVariable = temp(type, at.startOffset, at.endOffset)

    private fun temp(type: IrType, s: Int, e: Int): IrVariable =
        buildVariable(functions.last(), s, e, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, type, isVar = true)

    /**
     * The operands of the range call or view [call] (`a..b`, `m.values`, `m.values.withIndex()`), the argument of [v], that have to be evaluated here and not where [rest] reads [v] become
     * temporaries (appended to [out], in evaluation order); a nested range or view is walked into. That is an operand that is not pure, and a local that an operand to the right or [rest] may change before it reads [v]
     * (P-814: `s.withIndex().fold(run { s = setOf(9); 0 }) { }` walks the first `s`). [everyVar]: the callee uses it more than once, so a `var` is read once, too.
     */
    private fun spillOperands(call: IrCall, out: MutableList<IrStatement>, v: IrVariable, rest: List<IrStatement>, everyVar: Boolean) {
        for (k in call.arguments.indices) {
            val a = call.arguments[k] ?: continue
            // what runs from here on: the operands to the right (`n..next()`), then [rest]
            val after = if (k == call.arguments.lastIndex) rest else call.arguments.subList(k + 1, call.arguments.size).filterNotNull() + rest
            if (a is IrCall && (IterableSources.isRange(a.type) || IterableSources.isView(a))) spillOperands(a, out, v, after, everyVar)
            else if (a !is IrGetValue && !isPure(a) || a is IrGetValue && (everyVar && (a.symbol.owner as? IrVariable)?.isVar == true || effects.readAfterChange(v.symbol, a.symbol, after))) {
                val t = buildVariable(functions.last(), a.startOffset, a.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, TEMP, a.type, isVar = false)
                t.initializer = a
                out += t
                call.arguments[k] = IrGetValueImpl(a.startOffset, a.endOffset, a.type, t.symbol, null)
            }
        }
    }

    /**
     * P-449: [e] is a statement. The result of an inlined call that nothing reads and that cannot have an effect or panic (a comparison of variables, constants and
     * sizes: `return size < before` of `removeAll`) is taken out, so that an argument only it read (`before`) is no Go local with a `_ = x`. [target]: the
     * returnable block around [e] whose last `return` is the value.
     */
    private fun dropDiscardedResult(e: IrStatement, target: IrReturnableBlock?) {
        when (e) {
            is IrReturnableBlock -> e.statements.lastOrNull()?.let { dropDiscardedResult(it, e) }
            is IrContainerExpression -> e.statements.lastOrNull()?.let { dropDiscardedResult(it, target) }
            is IrReturn -> if (target != null && e.returnTargetSymbol == target.symbol) {
                if (e.value is IrContainerExpression) dropDiscardedResult(e.value, target)
                else if (isComparisonOfReads(e.value)) e.value = IrGetObjectValueImpl(e.value.startOffset, e.value.endOffset, b.unitType, b.unitClass)
            }
            else -> {}
        }
    }

    private fun isComparisonOfReads(e: IrExpression): Boolean {
        fun read(x: IrExpression?): Boolean = when (x) {
            is IrConst -> true
            is IrGetValue -> isPlainRead(x)
            is IrTypeOperatorCall -> x.operator == IrTypeOperator.IMPLICIT_CAST && read(x.argument)
            // the size of a collection: `len` of a receiver that is a value
            is IrCall -> x.symbol.owner.correspondingPropertySymbol?.owner?.name?.asString() == "size" &&
                x.symbol.owner.parent.let { (it as? org.jetbrains.kotlin.ir.declarations.IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") == true } &&
                x.arguments.all { read(it) }
            else -> false
        }
        if (e !is IrCall) return false
        val f = e.symbol.owner
        val comparison = f.symbol in b.lessFunByOperandType.values || f.symbol in b.greaterFunByOperandType.values ||
            f.symbol in b.lessOrEqualFunByOperandType.values || f.symbol in b.greaterOrEqualFunByOperandType.values
        return comparison && e.arguments.all { read(it) }
    }

    /** A constant or a read: an enum entry is read (the enum's values are made at program start), an object too unless its first use runs code (P-680, Q667). */
    private fun isPure(e: IrExpression) = e is IrConst || isPlainRead(e) || e is IrGetEnumValue ||
        e is IrGetObjectValue && isInertObject(e.symbol.owner)

    /** A value whose evaluation runs nothing: a lambda literal, a reference to a function without a bound receiver or argument, the `size` of a collection (P-496: Go's `len`). */
    private fun noEffect(e: IrExpression) = e is IrFunctionExpression || (e is org.jetbrains.kotlin.ir.expressions.IrFunctionReference && e.arguments.all { it == null }) || isSize(e)

    /** P-610: `Random` as a value ([RandomDefaultLowering]) is `rt.DefaultRandom`, which no Kotlin code assigns: an argument of an inline function (`random: Random = Random`) needs no local. */
    private fun isDefaultRandom(e: IrExpression): Boolean = e is IrCall && e.symbol.owner.let {
        it.name.asString() == "defaultRandom" && (it.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() == "kotlin.random"
    }

    private fun isSize(e: IrExpression): Boolean = e is IrCall && e.arguments.singleOrNull()?.let(::isPure) == true &&
        e.symbol.owner.let { it.name.asString() == "<get-size>" && (it.parent as? org.jetbrains.kotlin.ir.declarations.IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") == true }

    /**
     * P-308 (GK-116): [o] is a compiler temporary (the argument container of the inliner, `tmp2`), whose Go name is a `_t<n>` of its own, never its IR name: a
     * declaration of the same IR name in a nested inlined call (its own `tmp2`) cannot hide it, so a parameter of the callee that aliases it is replaced by it
     * (`exec.Command("true")`, not `args := _t3`; `"git"`, not `name := "git"`). A parameter that a lambda of the user's code names (`preferred`: `let { outer -> }`,
     * `use { a -> }`) and a lambda parameter itself stay, so the user's name is kept (`outer := _t1`).
     */
    private fun goTemporary(o: org.jetbrains.kotlin.ir.declarations.IrValueDeclaration) = o is IrVariable && o.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE

    private fun inlinedParam(v: IrVariable) =
        v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER || v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER

    /**
     * P-543: [v] is the entry `mapEntry(key, value)` that a function of a map gives to its lambda (`mapValues { it.value.size }`), and [rest] only asks for its key and its value: they are the
     * variables of the loop, no `rt.Entry` is made. A `val (k, v)` of the lambda is that variable as well, which takes the name, also where an object of the lambda captures it.
     */
    private fun entryParts(v: IrVariable, init: IrExpression, rest: MutableList<IrStatement>): Boolean {
        val make = init as? IrCall ?: return false
        if (make.arguments.size != 2 || make.symbol.owner.name.asString() != "mapEntry" || (make.symbol.owner.parent as? org.jetbrains.kotlin.ir.declarations.IrPackageFragment)?.packageFqName?.asString() != "kotlin.collections") return false
        val parts = make.arguments.map { a -> ((a as? IrGetValue)?.symbol?.owner as? IrVariable)?.takeIf { !it.isVar && !it.isAddressed && it.type == a.type } ?: return false }
        if (parts.any { p -> calleeVars.none { it.first === p } || declares(rest, p.name.asString()) }) return false
        val same = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrVariable, Boolean>())
        same += v
        fun part(e: IrExpression?): Int {
            val c = e as? IrCall ?: return -1
            if (c.arguments.size != 1 || (c.arguments[0] as? IrGetValue)?.symbol?.owner !in same) return -1
            return when (c.symbol.owner.name.asString()) { "<get-key>", "component1" -> 0; "<get-value>", "component2" -> 1; else -> -1 }.takeIf { it < 0 || c.type == parts[it].type } ?: -1
        }
        var whole = false
        for (st in rest) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!whole) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner in same) whole = true }
            override fun visitCall(expression: IrCall) { if (part(expression) < 0) super.visitCall(expression) }
            override fun visitVariable(declaration: IrVariable) {
                // a parameter of the lambda that is the entry (behind the temporaries of the inliner)
                if (!declaration.isVar && (inlinedParam(declaration) || goTemporary(declaration)) && (declaration.initializer as? IrGetValue)?.symbol?.owner in same) same += declaration else super.visitVariable(declaration)
            }
        }, null)
        if (whole) return false
        val bound = HashMap<IrValueSymbol, IrVariable>() // the `val`s that a destructuring declares: the variable that each is
        val named = HashSet<IrVariable>()
        val replace = object : IrElementTransformerVoid() {
            fun list(st: MutableList<IrStatement>) = st.removeAll { s ->
                if (s !is IrVariable) return@removeAll false
                if (s in same) return@removeAll true
                val p = parts.getOrNull(part(s.initializer))?.takeIf { !s.isVar && !s.isAddressed && s.type == it.type } ?: return@removeAll false
                bound[s.symbol] = p
                if (named.add(p)) preferred[p] = s.name.asString()
                true
            }
            override fun visitContainerExpression(expression: IrContainerExpression): IrExpression { list(expression.statements); return super.visitContainerExpression(expression) }
            override fun visitBlockBody(body: IrBlockBody): org.jetbrains.kotlin.ir.expressions.IrBody { list(body.statements); return super.visitBlockBody(body) }
            override fun visitGetValue(expression: IrGetValue): IrExpression = bound[expression.symbol]?.let { read(it, expression) } ?: expression
            override fun visitCall(expression: IrCall): IrExpression = parts.getOrNull(part(expression))?.let { read(it, expression) } ?: super.visitCall(expression)
            private fun read(p: IrVariable, at: IrExpression) = IrGetValueImpl(at.startOffset, at.endOffset, p.type, p.symbol, null)
        }
        val objects = AnonymousObjects.madeIn(rest)
        replace.list(rest)
        for (j in rest.indices) rest[j] = rest[j].transform(replace, null) as IrStatement
        // P-840: the `val`s are gone, and the objects of the lambda, which are classes of the file by now, read them as well
        for (c in objects) c.transformChildren(replace, null)
        return true
    }

    /**
     * P-543: `retainAll { x -> }` calls the lambda of the user in one of its own, `{ element -> !predicate(element) }`: the parameter [p] of that one takes the [name] of the parameter that
     * is it ([v]), where nothing else in its body has the name.
     */
    private fun adoptParameterName(p: IrValueParameter, v: IrVariable, name: String) {
        if (calleeParameters.none { it === p } || name.startsWith("<") || name == "destruct" /* the inliner's name of a `<destruct>` parameter */ || name.startsWith("_t") || name == p.name.asString()) return
        val f = p.parent as? IrFunction ?: return
        if (f.parameters.size != 1) return // `sortedBy { it.n }` gives `it` to both `a` and `b`
        var taken = false
        f.body?.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!taken) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner.let { it.name.asString() == name && it !== v }) taken = true }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString() == name && declaration !== v) taken = true else super.visitVariable(declaration) }
            override fun visitFunction(declaration: IrFunction) { if (declaration.name.asString() == name || declaration.parameters.any { it.name.asString() == name }) taken = true else super.visitFunction(declaration) }
        }, null)
        if (!taken) p.name = Name.identifier(name)
    }

    /** P-887: the temporary [v] of a companion is read in the place of the copies that nested inlined calls have of it (`E.run { g(f().let { it + 1 }) }`: the temporary of `run`, and its parameter). */
    private inner class CompanionCopies(private val v: IrVariable) : IrElementTransformerVoid() {
        private val copies = HashSet<IrValueSymbol>().also { it += v.symbol } // lookups only

        private fun isCopy(s: IrStatement): Boolean = s is IrVariable && !s.isVar && s.type == v.type && (inlinedParam(s) || goTemporary(s)) && (s.initializer as? IrGetValue)?.symbol in copies && copies.add(s.symbol)

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression { expression.statements.removeAll(::isCopy); return super.visitContainerExpression(expression) }
        override fun visitBlockBody(body: IrBlockBody): org.jetbrains.kotlin.ir.expressions.IrBody { body.statements.removeAll(::isCopy); return super.visitBlockBody(body) }
        override fun visitGetValue(expression: IrGetValue): IrExpression { if (expression.symbol in copies) expression.symbol = v.symbol; return expression }
    }

    /** Replaces argument variables of [stmts] by their trivial argument, drops unread ones; see the class comment, point 3. */
    private fun collapse(stmts: MutableList<IrStatement>, eligible: (IrVariable) -> Boolean = { inlinedParam(it) }) {
        var i = 0
        while (i < stmts.size) {
            val v = stmts[i] as? IrVariable
            // P-291: the blocks of one expression around an argument (an inlined `3.seconds` in the argument container of `attr(..)`) are that expression
            v?.initializer?.let { e -> singleExpression(e)?.let { if (it !== e && (goValue(it, stmts.subList(i + 1, stmts.size)) || IterableSources.isRange(it.type) || IterableSources.isView(it))) v.initializer = it } }
            val init = v?.initializer
            if (v == null || init == null || v.isVar || !(inlinedParam(v) || eligible(v)) || v in keepsType) { i++; continue }
            // P-309: the copy of an argument that only `ptr` reads is that argument at each `ptr`: `&xs[1]`, `&s.Hits` ([pointersToArguments])
            if (locations.remove(v) != null) {
                stmts.removeAt(i)
                for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                continue
            }
            // P-130: an argument that is an inlined block whose value is a read of a `val` it declares (`xs.filter { }.map { }`: the receiver of `map`) is that block's statements
            // in place, and the `val` is the argument: no temporary for a value that already has a name
            val spliced = hoistedValue(init)
            if (spliced != null) {
                val (hoist, value) = spliced
                stmts.removeAt(i)
                stmts.addAll(i, hoist)
                i += hoist.size
                val read = IrGetValueImpl(init.startOffset, init.endOffset, value.type, value.symbol, null)
                for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, read), null) as IrStatement
                continue
            }
            val rest = stmts.subList(i + 1, stmts.size)
            if (entryParts(v, init, rest)) { stmts.removeAt(i); continue }
            val reads = countReads(rest, v.symbol)
            // P-671: a companion has no Go type that a temporary could have. What its first use runs stands here, at the call (`configClassInit.Run(..)`, [startedBefore]
            // keeps the reads that take its place from running it again), and the companion itself is at each read
            var companion: IrExpression = init
            while (companion is IrTypeOperatorCall && companion.operator == IrTypeOperator.IMPLICIT_CAST) companion = companion.argument
            if (companion is IrGetObjectValue && companion.symbol.owner.isCompanion && !isInertObject(companion.symbol.owner)) {
                if (companion.startedBefore == true) stmts.removeAt(i) else stmts[i++] = companion
                val copies = CompanionCopies(v)
                for (j in i until stmts.size) stmts[j] = (stmts[j].transform(copies, null) as IrStatement).transform(Replace(v.symbol, init, started = true), null) as IrStatement
                continue
            }
            // P-887: in the companion itself it is `this`, which its members have no Go variable for
            if (companion is IrGetValue && companion.symbol.owner.let { it is IrValueParameter && it.kind == IrParameterKind.DispatchReceiver && (it.type.classOrNull?.owner?.isCompanion == true) }) {
                stmts.removeAt(i)
                val copies = CompanionCopies(v)
                for (j in i until stmts.size) stmts[j] = (stmts[j].transform(copies, null) as IrStatement).transform(Replace(v.symbol, init), null) as IrStatement
                continue
            }
            val trivial = init is IrConst || init is IrGetObjectValue && isInertObject(init.symbol.owner) || goConstant(init) || isDefaultRandom(init) || (reads <= 1 && !movesAddressed(v, init) && goValue(init, rest)) || topLevelVal(init, rest) || (!movesAddressed(v, init) && sameGoCast(init, rest)) ||
                (init is IrGetValue && !movesAddressed(v, init) && init.symbol.owner.let { o -> (o is IrValueParameter || (o is IrVariable && !o.isVar)) && ((goTemporary(o) && v !in lambdaParams && calleeVars.any { it.first === v } && v !in preferred) || !declares(rest, (o as org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName).name.asString())) })
            when {
                trivial -> {
                    val o = (init as? IrGetValue)?.symbol?.owner
                    if (o is IrVariable) {
                        val alias = if (inlinedParam(v) && !v.name.asString().startsWith("<")) v.name.asString() else aliasName[v]
                        if (alias != null && (v in receiverVars || v in receiverAliases)) receiverAliases += o
                        if (alias != null && !FusedLocals.keepsName(o)) { if (o.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && calleeVars.any { it.first === o }) preferred[o] = alias else aliasName[o] = alias }
                    }
                    if (o is IrValueParameter) (if (inlinedParam(v) && !v.name.asString().startsWith("<")) v.name.asString() else aliasName[v])?.let { adoptParameterName(o, v, it) }
                    stmts.removeAt(i)
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                // P-98: a lambda that the callee passes on once as a value (`noinline h` of `fun ServeMux.get(p, noinline h) = handleFunc("GET $p", h)`) is the func literal at that use
                init is IrFunctionExpression && reads == 1 && passedOnce(rest, v.symbol) -> {
                    stmts.removeAt(i)
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                // P-123: a range / progression expression (`(1..5)` of `(1..5).map { }`) is that expression wherever the callee reads the parameter (its `for`, the size hint of its result):
                // a range is never a value. P-497 (ADR-0064): so is a view of a map (`m.values`, `m.keys`, `m.entries`) or `withIndex()` that the callee only walks, which needs no copy
                // of the elements then. An operand that is not pure is evaluated once, in place, into a temporary (so no read repeats an effect).
                init is IrCall && (IterableSources.isRange(init.type) || IterableSources.isView(init) && IterableSources.onlyWalked(rest, v.symbol, init)) -> {
                    stmts.removeAt(i)
                    val spilled = ArrayList<IrStatement>()
                    val after = stmts.subList(i, stmts.size)
                    spillOperands(init, spilled, v, after, everyVar = IterableSources.uses(after, v.symbol) > 1)
                    // nothing reads it (`null in 1..f()`): the operands that have an effect, as statements
                    stmts.addAll(i, if (reads == 0) spilled.map { (it as IrVariable).initializer!! } else spilled)
                    i += spilled.size
                    for (j in i until stmts.size) stmts[j] = stmts[j].transform(Replace(v.symbol, init), null) as IrStatement
                }
                // P-138 (Q432): a lambda that is called once, in place (`mw(w, r, next)` inside the `HandlerFunc` literal), is its body there with the arguments bound to its parameters
                init is IrFunctionExpression && reads == 1 && betaReduce(stmts, i + 1, v, init) -> stmts.removeAt(i)
                // P-291 (Q687, Q721): a vararg argument whose one read spreads it into the vararg of another call (`query(sql, *args)`, a Go variadic) is its elements
                // there: `db.Query(q, repoId)`, `db.QueryRow(q)` for none, no slice temporary
                init is IrVararg && reads == 1 && init.elements.all { stableElement(it, rest) } && spliceSpread(rest, v.symbol, init) -> stmts.removeAt(i)
                // P-308 (GK-116): the same with a spread of a new copy of a stable list (`command(ctx, "git", *args.toTypedArray())`): `exec.CommandContext(ctx, "git", append([]string{}, args...)...)`.
                // The copy reads the list when it runs, so it moves only where nothing runs between the argument and the call that spreads it ([spreadFirst])
                init is IrVararg && reads == 1 && init.elements.any { freshSpread(it, rest) } && init.elements.all { stableElement(it, rest) || freshSpread(it, rest) } &&
                    spreadFirst(rest, v.symbol, init) && spliceSpread(rest, v.symbol, init) -> stmts.removeAt(i)
                // P-271: an unread vararg argument (`ignore(f(), 2)`) is no array: its elements (a spread's array) that have an effect stay, in order, as statements
                reads == 0 && init is IrVararg -> {
                    stmts.removeAt(i)
                    val effects = init.elements.map { if (it is IrSpreadElement) it.expression else it as IrExpression }.filterNot(::isPure)
                    stmts.addAll(i, effects)
                    i += effects.size
                }
                // P-309: after a removed one the next statement is at [i] (it was skipped: an unread `tmp0 = m` before `tmp2 = 2` left `var _t1 = 2`)
                // P-328 (MK-12): a lambda or an unbound function reference has no effect of its own either (`noinline g` that a constant argument folded away)
                reads == 0 -> if (isPure(init) || noEffect(init)) stmts.removeAt(i) else { stmts[i] = init; i++ }
                else -> i++
            }
        }
    }

    /**
     * P-476 (Q1172): the argument [init] of [v] reads a variable that a pointer may write while the inlined body runs (`late(n) { sscan("42", ptr(n)) }`, [addressTaken]): the
     * argument is the value at the call, a variable of its own. Not when the body takes the address of [v] itself, which is the caller's variable (P-309).
     */
    private fun movesAddressed(v: IrVariable, init: IrExpression): Boolean {
        if (v.isAddressed) return false
        var found = false
        init.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol.owner.isAddressed) found = true }
        }, null)
        return found
    }

    /**
     * The one read of [v] in [stmts] from [from] on is the call `v(a, b)` of its lambda [lambda]: the call becomes the lambda's body (`convertBody`, its `return`s leave the block), its
     * parameters variables of the arguments (a trivial argument replaces its parameter, [collapse]). False, and nothing changed, when the shape is another or a name of the body
     * is one that code outside the lambda declares too (P-141: such a local of the body is renamed, the body moves into a scope where that name could mean the other variable).
     */
    private fun betaReduce(stmts: MutableList<IrStatement>, from: Int, v: IrVariable, lambda: IrFunctionExpression): Boolean {
        val f = lambda.function
        val body0 = f.body as? IrBlockBody ?: return false
        // P-337 (MK-28): the receiver of a lambda with receiver (`configure: Settings.() -> Unit = {}`, the default value of an inline function's parameter, which the
        // inliner leaves a value) is its first argument, as for the inliner's own lambdas
        if (f.isSuspend || f.typeParameters.isNotEmpty() || f.parameters.any { it.kind != IrParameterKind.Regular && it.kind != IrParameterKind.ExtensionReceiver }) return false
        var site: IrCall? = null
        var siteFn: IrFunction = functions.last()
        for (j in from until stmts.size) stmts[j].accept(object : IrVisitorVoid() {
            val stack = ArrayList<IrFunction>().apply { add(functions.last()) }
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) { stack += declaration; super.visitFunction(declaration); stack.removeAt(stack.size - 1) }
            override fun visitCall(expression: IrCall) {
                if (expression.symbol.owner.name.asString() == "invoke" && (expression.arguments.firstOrNull() as? IrGetValue)?.symbol == v.symbol) { site = expression; siteFn = stack.last() }
                super.visitCall(expression)
            }
        }, null)
        val call = site ?: return false
        if (call.arguments.size != f.parameters.size + 1 || call.arguments.any { it == null }) return false
        // names declared by the body against names declared anywhere else in the function
        val inside = HashSet<String>()
        body0.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { inside += declaration.name.asString(); super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { inside += declaration.name.asString() }
        }, null)
        val clashing = HashSet<String>()
        fn.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunction(declaration: IrFunction) { if (declaration !== f) super.visitFunction(declaration) }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString() in inside) clashing += declaration.name.asString(); super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.name.asString() in inside) clashing += declaration.name.asString() }
        }, null)
        // P-141: such a name is the other variable's in the scope the body moves to; the body's locals that carry it are renamed (the same name for every use of one variable)
        if (clashing.isNotEmpty()) body0.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                if (declaration.name.asString() in clashing) declaration.name = Name.identifier(fresh(declaration.name.asString()))
                super.visitVariable(declaration)
            }
        }, null)
        val body = ArrayList<IrStatement>()
        val bind = ArrayList<Pair<IrValueParameter, IrVariable>>()
        for ((k, p) in f.parameters.withIndex()) {
            val arg = call.arguments[k + 1]!!
            val receiver = p.kind == IrParameterKind.ExtensionReceiver
            // the receiver keeps its special name `<this>` while [collapse] may replace it by its argument (a special name lends no name to the argument's variable)
            val origin = if (receiver) IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER else IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER
            val pv = buildVariable(siteFn, arg.startOffset, arg.endOffset, origin, p.name, p.type, isVar = false)
            pv.initializer = arg
            bind += p to pv
            body += pv
        }
        val inner = ArrayList<IrStatement>(body0.statements)
        val rebind = object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                bind.firstOrNull { it.first.symbol == expression.symbol }?.let { expression.symbol = it.second.symbol }
                return expression
            }
        }
        // P-840: an object of the lambda is a class of the file by now; a parameter that it captures is a variable of the function, as [LocalObjectLowering] makes a captured temporary
        val captured = AnonymousObjects.madeIn(inner)
        for (c in captured) for (d in AnonymousObjects.analyze(c).captures) bind.firstOrNull { it.first === d }?.second?.origin = IrDeclarationOrigin.DEFINED
        for (c in captured) c.transformChildren(rebind, null)
        for (k in inner.indices) inner[k] = inner[k].transform(rebind, null) as IrStatement
        // what the lambda declared now belongs to the function around the call
        for (st in inner) st.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { if (declaration.parent === f) declaration.parent = siteFn; super.visitVariable(declaration) }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) { if (declaration.parent === f) declaration.parent = siteFn; super.visitSimpleFunction(declaration) }
        })
        body += inner
        val replacement = convertBody(call.startOffset, call.endOffset, call.type, f.symbol, false, body)
        // P-337: a receiver that stays a variable (its argument is no value that may be read in place) is named after its type, as [nameReceivers] names the inliner's
        for ((p, pv) in bind) if (p.kind == IrParameterKind.ExtensionReceiver && pv.name.isSpecial) replacement.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                if (declaration === pv) pv.name = Name.identifier((receiverName(p.type) ?: "receiver").let { n -> fillNames(); if (n in allNames) fresh(n) else n.also { allNames += it } })
                super.visitVariable(declaration)
            }
        })
        val swap = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression = if (expression === call) replacement else super.visitCall(expression)
        }
        for (j in from until stmts.size) stmts[j] = stmts[j].transform(swap, null) as IrStatement
        return true
    }

    /**
     * The statements and the value of [e] when it is a block (origin `null`, or the argument container of the inliner) that ends in a read of a `val` that it declares
     * (an inlined `xs.filter { }`, nested containers included), else null (P-130). The statements are the block's up to the value.
     */
    private fun hoistedValue(e: IrExpression): Pair<List<IrStatement>, IrGetValue>? {
        fun flat(x: IrExpression): Pair<List<IrStatement>, IrExpression>? {
            if (x !is IrBlock || (x.origin != null && x.origin != IrStatementOrigin.INLINE_ARGS_CONTAINER) || x.statements.isEmpty()) return null
            val last = x.statements.last() as? IrExpression ?: return null
            val inner = flat(last)
            return if (inner == null) x.statements.dropLast(1) to last else x.statements.dropLast(1) + inner.first to inner.second
        }
        val (stmts, v) = flat(e) ?: return null
        val read = v as? IrGetValue ?: return null
        val local = read.symbol.owner as? IrVariable ?: return null
        return if (!local.isVar && !local.isAddressed && stmts.any { it === local }) stmts to read else null
    }

    /**
     * P-291: an element of a vararg argument that may be evaluated where the argument is read instead of where it was given: a constant, an object, a read
     * of a `val` or a parameter whose name no declaration of [rest] hides. Its value is the same there and reading it has no effect; a spread is not.
     */
    private fun stableElement(e: IrVarargElement, rest: List<IrStatement>): Boolean = when (e) {
        is IrConst -> true
        is IrGetObjectValue -> isInertObject(e.symbol.owner)
        is IrExpression if goConstant(e) -> true
        is IrGetValue -> e.symbol.owner.let { o -> (o is IrValueParameter || (o is IrVariable && !o.isVar && !o.isLateinit)) && !o.isAddressed && !declares(rest, o.name.asString()) }
        else -> false
    }

    /**
     * P-308 (GK-116): [e] is the spread of a new array copied from a value that may be read where the vararg argument is read: `*xs.toTypedArray()`, `*arr.copyOf()` (an
     * intrinsic whose Go form is the copy `append($R{}, $0...)`) of a `val` or a parameter whose name no declaration of [rest] hides. The copy is the spread's own
     * array (no other holder sees it), but it reads the elements when it runs: see [spreadFirst] for where it may run instead.
     */
    private fun freshSpread(e: IrVarargElement, rest: List<IrStatement>): Boolean {
        val copy = (e as? IrSpreadElement)?.expression as? IrCall ?: return false
        if (gokotlin.backend.Builtins.intrinsic(copy.symbol.owner)?.let { it.target == FRESH_COPY && it.into == null } != true) return false
        val source = copy.arguments.singleOrNull() ?: return false
        return source is IrGetValue && goValue(source, rest)
    }

    /**
     * P-308: the one read of [s] in [stmts] is a spread `*s` that Go evaluates before anything else of [stmts] runs: the statements before the one that reads it
     * declare values without an effect (a constant, a read, a lambda), and the read is the vararg argument of the call that is that statement (or the initializer of the
     * `val` it declares), whose receiver and earlier arguments, and the elements before the spread, have no effect either. Moving an argument that reads a
     * list (a [freshSpread]) there reads the same elements: nothing could change the list in between. A read in a loop, a lambda or a branch is not such a read.
     */
    private fun spreadFirst(stmts: List<IrStatement>, s: IrValueSymbol, array: IrVararg): Boolean = spreadFirstIn(stmts, s, array) == true

    /**
     * [spreadFirst] over [stmts]: true or false once the read is found or something with an effect runs before it, null when [stmts] run without an effect and do not read [s].
     * A Go function takes a spread only as its whole variadic (`f(xs...)`): there [array] must be that one spread and `*s` the only element.
     */
    private fun spreadFirstIn(stmts: List<IrStatement>, s: IrValueSymbol, array: IrVararg): Boolean? {
        fun spreadOf(el: IrVarargElement) = el is IrSpreadElement && (el.expression as? IrGetValue)?.symbol == s
        fun quiet(e: IrExpression?) = e == null || isPure(e) || goValue(e, emptyList())
        for (st in stmts) {
            // the block of an inlined call that is the value of an argument container (`INLINE_ARGS_CONTAINER`, its argument temporaries before it) runs its statements in order
            if (st is IrBlock && (st.origin == null || st.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER)) { spreadFirstIn(st.statements, s, array)?.let { return it }; continue }
            val call = ((st as? IrVariable)?.initializer ?: st) as? IrFunctionAccessExpression
            val at = call?.arguments?.indexOfFirst { a -> a is IrVararg && a.elements.any(::spreadOf) } ?: -1
            if (call != null && at >= 0) {
                if (countReads(listOf(st), s) != 1) return false
                val vararg = call.arguments[at] as IrVararg
                if (GoStub.ofFunction(call.symbol.owner) != null && (vararg.elements.size != 1 || array.elements.size != 1)) return false
                val before = vararg.elements.takeWhile { !spreadOf(it) }
                return call.arguments.take(at).all(::quiet) && before.all { it is IrExpression && quiet(it) }
            }
            if (countReads(listOf(st), s) > 0) return false
            val init = (st as? IrVariable)?.initializer
            if (st !is IrVariable || !(quiet(init) || init is IrFunctionExpression)) return false
        }
        return null
    }

    /**
     * P-291: the one read of [s] in [stmts] is the spread `*s` among the elements of a vararg (an argument of a call): that spread becomes the elements of [array]
     * (moved, [s] is read nowhere else). False, and nothing changed, when the read is anything else.
     */
    private fun spliceSpread(stmts: List<IrStatement>, s: IrValueSymbol, array: IrVararg): Boolean {
        var at: IrVararg? = null
        for (st in stmts) st.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVararg(expression: IrVararg) {
                if (expression.elements.any { it is IrSpreadElement && (it.expression as? IrGetValue)?.symbol == s }) at = expression
                super.visitVararg(expression)
            }
        })
        val target = at ?: return false
        val k = target.elements.indexOfFirst { it is IrSpreadElement && (it.expression as? IrGetValue)?.symbol == s }
        target.elements.removeAt(k)
        target.elements.addAll(k, array.elements)
        return true
    }

    /**
     * P-291 (Q666, Q702): [e] is a Go constant, the same value wherever it is evaluated and without an effect: the read of a Go constant of a named type (the
     * top-level `external val` of a binding stub, `slog.LevelDebug`; a Go variable is an `external var`) or the conversion of a constant to a named Go integer
     * type (`FileMode("644".toInt(8))`, which IrToGo writes `fs.FileMode(0o644)`, ADR-0049). Such an argument is written where the inlined body reads it.
     */
    private fun goConstant(e: IrExpression): Boolean = when (e) {
        is IrCall -> goConstantRead(e)
        is IrConstructorCall -> {
            val cls = e.symbol.owner.parent as? org.jetbrains.kotlin.ir.declarations.IrClass
            val arg = e.arguments.singleOrNull()
            cls != null && GoStub.isStubClass(cls) && GoStub.isValue(cls) && e.typeArguments.isEmpty() && arg != null &&
                ((arg is IrConst && (arg.kind == IrConstKind.Int || arg.kind == IrConstKind.Long)) || (arg is IrCall && radixLiteral(arg) != null))
        }
        else -> false
    }

    /** See [goConstant]: the read of a Go constant of a named type, the top-level `external val` of a binding stub. */
    private fun goConstantRead(e: IrCall): Boolean {
        val callee = e.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner ?: return false
        val stub = GoStub.ofFunction(callee) ?: return false
        return property.getter === callee && !property.isVar && property.parent is org.jetbrains.kotlin.ir.declarations.IrFile &&
            callee.parameters.isEmpty() && stub.returns.all { it.isEmpty() } && stub.nonNull.isEmpty()
    }

    /**
     * P-291 (Q701): [e] is a Go value that may be evaluated where an inlined body reads it (once) instead of where it was given: a constant, a [goConstant],
     * a read of a `val` or a parameter whose name no declaration of [rest] hides, or an operator or conversion of a named Go integer type over such values
     * (`go.time.Second * this` of `3.seconds`, `time.Second * 3`): Go operators that cannot fail (no `/`, `%`, shifts) and run no code, so the value is the same
     * there. An argument that is such a value needs no temporary, which would make the arguments before it temporaries too (P-275).
     */
    private fun goValue(e: IrExpression, rest: List<IrStatement>): Boolean = when (e) {
        is IrConst -> true
        is IrGetValue -> e.symbol.owner.let { o -> (o is IrValueParameter || (o is IrVariable && !o.isVar && !o.isLateinit)) && !declares(rest, o.name.asString()) }
        is IrConstructorCall -> goConstant(e)
        // P-443: the address of a Go slice field (`this` of `s.names += x`), the same wherever it is taken
        is IrCall -> goConstantRead(e) || (GoSlices.isPlace(e) && e.arguments.all { it == null || goValue(it, rest) }) || run {
            val callee = e.symbol.owner
            val stub = GoStub.ofFunction(callee)
            stub != null && (stub.recv == "operator" || stub.recv == "convert") && stub.name !in FALLIBLE_OPERATORS &&
                callee.typeParameters.isEmpty() && e.arguments.all { it != null && goValue(it, rest) }
        }
        else -> false
    }

    /** The expression that the blocks of one statement (no origin, or the argument container of the inliner) around [e] hold, or null when [e] is no such block. */
    private fun singleExpression(e: IrExpression): IrExpression? {
        var x: IrExpression = e
        while (x is IrBlock && (x.origin == null || x.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER) && x !is IrReturnableBlock) {
            x = x.statements.singleOrNull() as? IrExpression ?: return null
        }
        return x
    }

    /** Go operators of a named integer type that may panic (a division by zero, a negative shift count) or that Go does not write as an operator. */
    private val FALLIBLE_OPERATORS = setOf("/", "%", "<<", ">>", "compareTo")

    /** P-308: the `@GoIntrinsic` template of a new copy of its receiver (`List.toTypedArray()`, `Array.copyOf()`, `List<Byte>.toByteArray()`). */
    private val FRESH_COPY = "append(\$R{}, \$0...)"

    private class Replace(val symbol: IrValueSymbol, val by: IrExpression, val started: Boolean = false) : IrElementTransformerVoid() {
        /**
         * P-448 (MQ-018): the smart cast `store as Store` of a parameter `store: Store?` that was given a value of a subtype (`val g = Gated()`): with the argument in place
         * nothing is cast. A `Gated` is the value itself, a `Gated?` is cast to `Gated` (the null check that made the smart cast has run); the place that reads it
         * converts it to `Store` as it does any other `Gated`.
         */
        override fun visitTypeOperator(expression: IrTypeOperatorCall): IrExpression {
            val replaced = (expression.argument as? IrGetValue)?.symbol == symbol
            expression.transformChildrenVoid(this)
            if (!replaced || expression.operator != IrTypeOperator.IMPLICIT_CAST) return expression
            val given = expression.argument.type
            val target = expression.type.classOrNull ?: return expression
            if (given.classOrNull == null || given.isNothing() || given.isNullableNothing() || given.classOrNull == target || !given.isSubtypeOfClass(target)) return expression
            if (!given.isMarkedNullable()) return expression.argument
            expression.type = given.makeNotNull()
            expression.typeOperand = expression.type
            return expression
        }

        /** P-768: the same for `x!!` of a parameter `x: Iterable<Shape>?` that was given a `Bag`, or of a `Pair<Shape, Int>?` that was given a `Pair<T, Int>`. */
        override fun visitCall(expression: IrCall): IrExpression {
            val replaced = isNotNullCheck(expression) && (expression.arguments.singleOrNull() as? IrGetValue)?.symbol == symbol
            expression.transformChildrenVoid(this)
            if (!replaced) return expression
            val given = expression.arguments[0]!!.type
            val target = expression.type.classOrNull ?: return expression
            if (given.classOrNull != null && !given.isNothing() && !given.isNullableNothing() && given.isSubtypeOfClass(target)) expression.type = given.makeNotNull()
            return expression
        }

        override fun visitGetValue(expression: IrGetValue): IrExpression {
            if (expression.symbol != symbol) return expression
            val s = expression.startOffset; val e = expression.endOffset
            val copy = when (by) {
                is IrFunctionExpression -> by
                is IrCall -> by.deepCopyWithSymbols()
                is IrConstructorCall -> by.deepCopyWithSymbols()
                is IrConst -> irConst(s, e, by.type, by.kind, by.value)
                is IrGetValue -> IrGetValueImpl(s, e, by.type, by.symbol, null)
                is IrTypeOperatorCall -> by.deepCopyWithSymbols()
                else -> IrGetObjectValueImpl(s, e, by.type, (by as IrGetObjectValue).symbol)
            }
            if (started) {
                var read: IrExpression = copy
                while (read is IrTypeOperatorCall) read = read.argument
                (read as? IrGetObjectValue)?.startedBefore = true
            }
            return copy
        }
    }

    /**
     * The only read of [s] is an argument of a call (not the call of the lambda itself, `invoke`): the lambda is handed on as a value, so the func literal is that argument
     * (`Store(func() {...})`), not a temporary that is passed on once (P-98, P-138: Kotlin callees and the P-100 bridge `callSuspending` too). A lambda that is called
     * (`_t1()`) is not: `func() {...}()` would be worse Go than the call of a local.
     */
    private fun passedOnce(stmts: List<IrStatement>, s: IrValueSymbol): Boolean {
        var args = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                if (expression !is IrCall || expression.symbol.owner.name.asString() != "invoke") args += expression.arguments.count { it is IrGetValue && it.symbol == s }
                super.visitFunctionAccess(expression)
            }
        }, null)
        return args == 1
    }

    private fun countReads(stmts: List<IrStatement>, s: IrValueSymbol): Int {
        var n = 0
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == s) n++ }
        }, null)
        return n
    }

    private fun declares(stmts: List<IrStatement>, name: String, ignoreCase: Boolean = false): Boolean {
        var found = false
        for (st in stmts) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitVariable(declaration: IrVariable) { if (declaration.name.asString().equals(name, ignoreCase)) found = true; super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.name.asString().equals(name, ignoreCase)) found = true }
            override fun visitSimpleFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrSimpleFunction) {
                if (ignoreCase && declaration.name.asString().equals(name, ignoreCase = true)) found = true
                super.visitSimpleFunction(declaration)
            }
        }, null)
        return found
    }

    /**
     * P-337 (MK-27): [e] is the smart cast of a `val` or a parameter that no declaration of [rest] hides to a type of the same Go type (`vs` of `MutableMap<K, V>?` as the
     * `Map<K, V>` receiver of the inline `contains`, both `map[K]V`): no Go code, so a read of it, like the read of the `val` (`vs == nil || !rt.HasKey(vs, key)`).
     * Not for a box (`Int?` to `Int` reads the box), an `Opt`, a type parameter, or a type that TypeMapper cannot name yet (a class of the program).
     */
    private fun sameGoCast(e: IrExpression, rest: List<IrStatement>): Boolean {
        val c = e as? IrTypeOperatorCall ?: return false
        val read = c.argument as? IrGetValue ?: return false
        if (c.operator != IrTypeOperator.IMPLICIT_CAST || !goValue(read, rest)) return false
        if (TypeMapper.isBoxed(read.type) || TypeMapper.isOpt(read.type) || TypeMapper.isTypeParam(read.type) || TypeMapper.isTypeParam(c.typeOperand)) return false
        val to = TypeMapper.map(c.typeOperand) ?: return false
        return to == TypeMapper.map(read.type)
    }

    /**
     * P-337 (MK-29): [e] reads a top-level `val` of this Go package that never changes ([stableTopLevelVal]): an argument that is such a read is that read where the
     * inlined body uses it, as a local `val` is (`renderAttributes(w, source, node, EmphasisAttributeFilter, rc)`, not `_t1 := EmphasisAttributeFilter` before the body).
     * Not when a declaration of [rest] could hide its Go name (the Kotlin name, capitalised when exported: compared ignoring case).
     */
    private fun topLevelVal(e: IrExpression, rest: List<IrStatement>): Boolean {
        val property = stableTopLevelVal(e, file.packageFqName) ?: return false
        return !declares(rest, property.name.asString(), ignoreCase = true)
    }

    /**
     * `repeat(n) { i -> }`: the loop variable is the callee's `index`, the lambda parameter `i` was collapsed into it. The user's name
     * is better Go (`for i := 0; i < n; i++`) and is taken when nothing else of that name is read or declared in the inlined body.
     */
    private fun adoptUserNames(body: List<IrStatement>) {
        if (preferred.isEmpty()) return
        val declared = HashSet<IrVariable>()
        val names = HashMap<String, Int>() // declared names in the body
        val reads = HashSet<String>() // names of everything read in the body
        for (st in body) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { declared += declaration; names.merge(declaration.name.asString(), 1, Int::plus); super.visitVariable(declaration) }
            override fun visitGetValue(expression: IrGetValue) {
                val o = expression.symbol.owner
                reads += o.name.asString()
            }
        }, null)
        // P-447 (NG-015): a name that a variable of the body has taken is gone for the next one (`group(ctx) { g -> }`: the group and its context would both be `g`), and
        // the parameter that the user wrote comes before the name of a receiver
        for ((o, p) in preferred.entries.map { it.key to it.value }.sortedBy { it.first in receiverAliases }) {
            if (o !in declared) continue
            preferred.remove(o)
            val old = o.name.asString()
            val clash = (names[p] ?: 0) > 0 || (p in reads && p != old)
            if (!clash && !Regex("_t\\d*").matches(p)) {
                o.name = Name.identifier(p)
                names.merge(old, -1, Int::plus)
                names.merge(p, 1, Int::plus)
            }
        }
    }

    /**
     * P-248, P-273: after the `return`s at the ends of a trailing `try`, `if` / `when` or block became stores, the blocks, `when`s and the `try` on those paths may complete: a `Nothing`
     * type that said they could not is `Unit` now (later passes read `Nothing` as "the code after it never runs"). One that still cannot complete keeps it.
     */
    private fun retype(e: IrExpression) {
        when (e) {
            is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::retype)
            is IrWhen -> e.branches.forEach { retype(it.result) }
            is IrTry -> { retype(e.tryResult); e.catches.forEach { retype(it.result) } }
            else -> return
        }
        if (e.type.isNothing() && !ends(e)) e.type = b.unitType
    }

    /** True when [e] cannot complete by its structure (a `when` that was typed `Nothing` whose branches all end is exhaustive). */
    private fun ends(e: IrExpression): Boolean = when (e) {
        is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::ends) == true
        is IrWhen -> e.branches.isNotEmpty() && e.branches.all { ends(it.result) }
        is IrTry -> ends(e.tryResult) && e.catches.all { ends(it.result) }
        else -> cannotComplete(e)
    }

    /** True when every `return` to [target] in [list] is at an end of it, where `tail` of [convertBody] makes it a store: no jump, and nothing to gain from [tailOf]. */
    private fun endsOnly(list: List<IrStatement>, target: IrReturnTargetSymbol): Boolean {
        fun end(e: IrStatement): Boolean = when {
            !returnsTo(e, target) -> true
            e is IrReturn -> e.returnTargetSymbol == target && !returnsTo(e.value, target)
            e is IrContainerExpression -> endsOnly(e.statements, target)
            e is IrWhen -> e.branches.all { !returnsTo(it.condition, target) && end(it.result) }
            e is IrTry -> end(e.tryResult) && e.catches.all { end(it.result) } && e.finallyExpression?.let { returnsTo(it, target) } != true
            else -> false
        }
        return list.dropLast(1).none { returnsTo(it, target) } && list.lastOrNull()?.let(::end) != false
    }

    private fun convert(rb: IrReturnableBlock): IrExpression {
        val body = ArrayList<IrStatement>()
        for (st in rb.statements) if (st is IrInlinedFunctionBlock) body += st.statements else body += st
        return convertBody(rb.startOffset, rb.endOffset, rb.type, rb.symbol, stmtBlocks.containsKey(rb), body)
    }

    /** [body] as the statements and the value of a block that the `return`s to [target] leave (an inlined call, or a lambda that is called in place, [betaReduce]). */
    private fun convertBody(s: Int, e: Int, type: IrType, target: IrReturnTargetSymbol, stmtPos: Boolean, body: ArrayList<IrStatement>): IrExpression {
        collapse(body)

        val returns = ArrayList<IrReturn>()
        for (st in body) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == target) returns += expression; super.visitReturn(expression) }
        }, null)
        val wantValue = !stmtPos && !isUnitish(type)
        val hasDecls = body.any { it is IrVariable }
        val plainType = if (wantValue) type else b.unitType

        fun effect(out: MutableList<IrStatement>, v: IrExpression) {
            if (!isPure(v)) out += v
        }
        adoptUserNames(body)
        if (returns.isEmpty()) return IrBlockImpl(s, e, if (isUnitish(type) || stmtPos) b.unitType else type, null, body)
        val only = returns.singleOrNull()
        if (only != null && body.last() === only && !(wantValue && hasDecls)) {
            body.removeAt(body.size - 1)
            if (wantValue) body += only.value else effect(body, only.value)
            return IrBlockImpl(s, e, plainType, null, body)
        }

        // P-130: a value-wanted block that ends in `return v` and has no other exit hoists its declarations into the enclosing statement list (the lowering to statements puts
        // them before the statement that uses the value): `xs.map { }` is `result := ...; for ... { }` and the value is `result`, not `var _t T; { ...; _t = result }; _t`.
        // A name that a user variable or an earlier hoisted block has is renamed, so the declarations of siblings do not meet.
        if (only != null && body.last() === only && wantValue && hasDecls) {
            body.removeAt(body.size - 1)
            for (st in body) if (st is IrVariable) claim(st)
            body += only.value
            return IrBlockImpl(s, e, plainType, null, body)
        }

        // the `return` that ends a block without a value is nothing (P-450: what stands before it is the end of the block, `if (c) return` there needs no jump)
        if (!wantValue) (body.last() as? IrReturn)?.takeIf { it.returnTargetSymbol == target }?.let { body.removeAt(body.size - 1); effect(body, it.value) }
        // P-450: an early return of a block that ends its function is the function's `return`: `if !b.on { return }; ...`
        tailOf[target.owner as? IrReturnableBlock]?.takeIf { it === functions.last() && !endsOnly(body, target) }?.let { f ->
            val toFunction = object : IrElementTransformerVoid() {
                override fun visitReturn(expression: IrReturn): IrExpression {
                    expression.transformChildrenVoid(this)
                    if (expression.returnTargetSymbol != target) return expression
                    if (!TypeMapper.isUnit(f.returnType)) return IrReturnImpl(expression.startOffset, expression.endOffset, b.nothingType, f.symbol, expression.value)
                    val out = ArrayList<IrStatement>()
                    effect(out, expression.value)
                    val leave = IrReturnImpl(expression.startOffset, expression.endOffset, b.nothingType, f.symbol, IrGetObjectValueImpl(expression.startOffset, expression.endOffset, b.unitType, b.unitClass))
                    if (out.isEmpty()) return leave
                    return IrBlockImpl(expression.startOffset, expression.endOffset, b.nothingType, null, out + leave)
                }
            }
            for (i in body.indices) body[i] = body[i].transform(toFunction, null) as IrStatement
            return IrBlockImpl(s, e, if (TypeMapper.isUnit(f.returnType)) b.unitType else b.nothingType, GoktOrigins.TAIL_BODY, body)
        }

        val tmp = if (wantValue) temp(type, s, e) else null
        fun assign(v: IrExpression, out: MutableList<IrStatement>) {
            if (tmp != null) out += IrSetValueImpl(v.startOffset, v.endOffset, b.unitType, tmp.symbol, v, null) else effect(out, v)
        }
        // tail position: the last statement, or the last of the branches of a trailing `if` / `when`, or the end of the body and of each catch of a trailing `try`
        fun tail(list: MutableList<IrStatement>) {
            val last = list.lastOrNull() ?: return
            when {
                last is IrReturn && last.returnTargetSymbol == target -> { list.removeAt(list.size - 1); assign(last.value, list) }
                last is IrWhen -> for (br in last.branches) {
                    val r = br.result
                    if (r is IrReturn && r.returnTargetSymbol == target) {
                        val o = ArrayList<IrStatement>()
                        assign(r.value, o)
                        br.result = IrBlockImpl(r.startOffset, r.endOffset, b.unitType, null, o)
                    } else if (r is IrContainerExpression) tail(r.statements)
                }
                last is IrContainerExpression -> tail(last.statements)
                // P-248: `try { ...; return@block v } catch (..) { ...; return@block w } finally { .. }` at the end (`use`, `withLock`, `runCatching`): the
                // `return`s at the ends of the body and of the catches are the stores `_t = v` / `_t = w`; the `finally` runs after them as it ran after the
                // `return`, and the block ends right after the `try`, so no jump (no `for { ...; break }`) is needed for them. A `return` in the `finally` or
                // inside the body stays a jump.
                last is IrTry -> {
                    fun end(r: IrExpression): IrExpression = when {
                        r is IrReturn && r.returnTargetSymbol == target -> IrBlockImpl(r.startOffset, r.endOffset, b.unitType, null, ArrayList<IrStatement>().also { assign(r.value, it) })
                        r is IrContainerExpression -> { tail(r.statements); r }
                        else -> r
                    }
                    last.tryResult = end(last.tryResult)
                    for (c in last.catches) c.result = end(c.result)
                }
            }
        }
        body.let { tail(it) }
        // the blocks, `when`s and `try`s whose ending `return`s became stores may complete now: the jump after the body (below) must see that. P-273: a trailing
        // `if (c) return a else return b` stayed `Nothing`, so the `for { }` of an earlier `return` got no `break` after it and looped for ever (and without
        // such a `return` a value of the block in an expression was Go that does not compile, `struct{}{}` for an `int`).
        (body.lastOrNull() as? IrExpression)?.let(::retype)
        moved.clear()
        restructured(body, target) { v -> ArrayList<IrStatement>().also { assign(v, it) } }?.let { done ->
            for ((v, init) in moved) v.initializer = init
            if (done !== body) { body.clear(); body += done }
        }
        moved.clear()
        var needsJump = false
        val loop = IrWhileLoopImpl(s, e, b.unitType, null)
        val jump = object : IrElementTransformerVoid() {
            override fun visitReturn(expression: IrReturn): IrExpression {
                expression.transformChildrenVoid(this)
                if (expression.returnTargetSymbol != target) return expression
                needsJump = true
                val out = ArrayList<IrStatement>()
                assign(expression.value, out)
                out += IrBreakImpl(expression.startOffset, expression.endOffset, b.nothingType, loop)
                return IrBlockImpl(expression.startOffset, expression.endOffset, b.nothingType, null, out)
            }
        }
        for (i in body.indices) body[i] = body[i].transform(jump, null) as IrStatement

        val out = ArrayList<IrStatement>()
        if (tmp != null) out += tmp
        if (needsJump) {
            if (body.lastOrNull()?.let { it is IrExpression && cannotComplete(it) } != true) body += IrBreakImpl(s, e, b.nothingType, loop)
            loop.condition = irConst(s, e, b.booleanType, IrConstKind.Boolean, true)
            loop.body = IrBlockImpl(s, e, b.unitType, null, body)
            out += loop
        } else if (wantValue && hasDecls) {
            out += IrBlockImpl(s, e, b.unitType, null, body)
        } else out += body
        if (tmp != null) out += IrGetValueImpl(s, e, tmp.type, tmp.symbol, null)
        return IrBlockImpl(s, e, plainType, null, out)
    }
}

/** `x!!` */
private fun isNotNullCheck(c: IrCall): Boolean =
    c.symbol.owner.let { f -> f.name.asString() == "CHECK_NOT_NULL" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir" }
