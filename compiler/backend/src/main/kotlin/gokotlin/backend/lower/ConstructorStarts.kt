package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.AnonymousObjects
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBreakContinue
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrCallableReference
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isInlineParameter
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

/** P-884: the class of this constructor call starts after the evaluation of the arguments ([LateStarts]). */
internal var IrConstructorCall.startsAfterArguments: Boolean? by irAttribute(copyByDefault = true)

/**
 * P-884: which constructor calls start their class after the arguments. The JVM has the new object on its stack while the arguments are evaluated, and some code cannot run above it: a `try`, a loop, a
 * `break` or `continue` out of the arguments, a `suspend` call, and a lambda that is inlined there (`Own(xs.map { f(it) })`, `Own(x.let { f(it) })`). Kotlin's compiler then makes the object, and so
 * starts the class, behind the arguments. An inline function without an inlined lambda, or whose lambda runs in an object that it makes (`sortedBy { }`), is ordinary code but for its own loops.
 *
 * Runs before the inliners: the lambdas and the calls of inline functions are gone behind them.
 */
class LateStarts : GoktLowering {
    /** Functions with a lambda that are `inline` in gokt's stdlib and not in Kotlin's. */
    private val notInline = setOf("binarySearch", "chunked", "joinTo", "joinToString", "removeAll", "retainAll", "windowed")
    private val jumping = HashMap<IrFunction, Boolean>()
    private val invoking = HashMap<IrValueParameter, Boolean>()

    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitConstructorCall(expression: IrConstructorCall) {
                super.visitConstructorCall(expression)
                if (expression.arguments.any { it != null && it !is IrConst && it !is IrGetValue && jumps(it, inArguments = true) } || isInlineClass(expression.symbol.owner.parent as? IrClass)) expression.startsAfterArguments = true
            }
        }, null)
        jumping.clear()
        invoking.clear()
    }

    /** P-886: the value of a `@JvmInline value class` is made by a static function of the class, which gets the arguments; any other value class is an object, as of a class. */
    private fun isInlineClass(c: IrClass?): Boolean = c != null && c.isValue && c.annotations.any { it.type.classFqName?.asString() == "kotlin.jvm.JvmInline" }

    /** [e] holds code that cannot run above an unfinished object. [inArguments]: it is the argument itself, not the body of an inline function called there, whose lambdas were inlined before. */
    private fun jumps(e: IrElement, inArguments: Boolean): Boolean {
        var found = false
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
            override fun visitTry(aTry: IrTry) { found = true }
            override fun visitLoop(loop: IrLoop) { found = true }
            override fun visitBreakContinue(jump: IrBreakContinue) { found = true }
            override fun visitCall(expression: IrCall) {
                val f = expression.symbol.owner
                if (f.isSuspend || inArguments && inlineParameter(expression.arguments.firstOrNull()) != null && f.name.asString() == "invoke") { found = true; return }
                super.visitCall(expression)
                if (found || !f.isInline || inLibraryPackage(f) && f.name.asString() in notInline) return
                for ((i, p) in f.parameters.withIndex()) {
                    if (!p.isInlineParameter()) continue
                    val lambda = expression.arguments.getOrNull(i) ?: p.defaultValue?.expression ?: continue
                    if (!isInlined(lambda) || !isInvoked(p, f)) continue
                    if (inArguments || lambda is IrFunctionExpression && lambda.function.body?.let { jumps(it, inArguments = false) } == true) { found = true; return }
                }
                // a library function without a lambda is `inline` on the JVM only for its reified type parameter
                if (!inLibraryPackage(f) || f.typeParameters.any { it.isReified }) found = bodyJumps(f)
            }
        }, null)
        return found
    }

    private fun bodyJumps(f: IrFunction): Boolean = jumping[f] ?: run {
        jumping[f] = false // an inline function does not call itself
        (f.body?.let { jumps(it, inArguments = false) } ?: false).also { jumping[f] = it }
    }

    /** The code of the function argument [a] stands at the call. */
    private fun isInlined(a: IrExpression): Boolean = a is IrFunctionExpression || a is IrCallableReference<*> || inlineParameter(a) != null ||
        a is IrTypeOperatorCall && isInlined(a.argument) || a is IrBlock && a.statements.lastOrNull().let { it is IrExpression && isInlined(it) }

    private fun inlineParameter(a: IrExpression?): IrValueParameter? =
        ((a as? IrGetValue)?.symbol?.owner as? IrValueParameter)?.takeIf { it.isInlineParameter() && (it.parent as? IrFunction)?.isInline == true }

    /** The inline function [f] calls its parameter [p] in its own code, or hands it to one that does; not in a lambda or an object that it makes. */
    private fun isInvoked(p: IrValueParameter, f: IrFunction): Boolean = invoking[p] ?: run {
        invoking[p] = false
        var found = false
        f.body?.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunction(declaration: IrFunction) {}
            override fun visitFunctionExpression(expression: IrFunctionExpression) {}
            override fun visitClass(declaration: IrClass) {}
            override fun visitCall(expression: IrCall) {
                super.visitCall(expression)
                val g = expression.symbol.owner
                expression.arguments.forEachIndexed { i, a ->
                    val inner = a as? IrFunctionExpression
                    if (found) return
                    val q = g.parameters.getOrNull(i) ?: return@forEachIndexed
                    if ((a as? IrGetValue)?.symbol == p.symbol) found = i == 0 && g.name.asString() == "invoke" || g.isInline && q.isInlineParameter() && isInvoked(q, g)
                    // `forEach { f(it) }` in the body: the lambda is inlined, so what it calls is called here
                    else if (inner != null && g.isInline && q.isInlineParameter() && isInvoked(q, g)) inner.function.body?.accept(this, null)
                }
            }
        }, null)
        found.also { invoking[p] = it }
    }
}

/**
 * P-884: the `new` of the JVM starts the class before the arguments of the constructor are evaluated (but for [LateStarts]), and the Go constructor starts it after them. Where the program can tell
 * ([startIsSeen]), the call `Own(f())` becomes the block `{ Own; Own(f()) }`: the trigger that a companion has as a statement (`ownClassInit.Run(initOwnCompanion)`), then the call.
 * [ExpressionToStatementLowering] orders the operands around it, as for [CompanionValueLowering]. `this(f())` and `super(f())` have theirs in the constructor ([gokotlin.backend.codegen.ClassCodegen]).
 *
 * P-887: so does a call of a member of a companion, `E.g(f())` and `E.v = f()`: the JVM reads the companion, which starts the class, and then evaluates the arguments; in Go the function of the member
 * starts it. Whatever the arguments hold, they come after the start there, also with `@JvmStatic` and `@JvmField`. No trigger when the first thing that the arguments run starts the class itself
 * (`E.v += f()`), and none for what the inliners have replaced: their temporary of the receiver is the start. Enum classes and value classes have theirs from [EntryStarts], but for the defaults.
 *
 * Runs after the inliners, whose temporaries are evaluated before the call as on the JVM (also those of named arguments in another order), and before [DefaultArgsLowering]: a default is
 * evaluated after the start, and the passes behind it move temporaries into the call.
 */
class ConstructorStarts : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val answers = CalleeAnswers(lazy { MemberEffects.of(module, ctx.variantDemand?.memberEffects.orEmpty()) })
        for (file in module.files) file.transformChildren(Rewriter(file, answers), null)
    }

    private class Rewriter(private var parent: IrDeclarationParent, private val answers: CalleeAnswers) : IrElementTransformerVoid() {
        private var inside: IrClass? = null
        /** The [Effects] of the outermost function or field around the calls. */
        private var effects: Lazy<Effects>? = null

        override fun visitClass(declaration: IrClass): IrStatement {
            val (outer, around) = inside to effects
            inside = declaration
            effects = null
            try { return super.visitClass(declaration) } finally { inside = outer; effects = around }
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val outer = parent
            parent = declaration
            try { return within(declaration) { super.visitFunction(declaration) } } finally { parent = outer }
        }
        override fun visitField(declaration: IrField): IrStatement = within(declaration) { super.visitField(declaration) }

        private fun within(root: IrElement, visit: () -> IrStatement): IrStatement {
            val around = effects
            if (around == null) effects = lazy { Effects(root, answers) }
            try { return visit() } finally { effects = around }
        }

        override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
            // asked first: afterwards the arguments may hold triggers of their own
            val comp = start(expression)
            expression.transformChildren(this, null)
            if (comp == null) return expression
            val s = expression.startOffset; val e = expression.endOffset
            val statements = ArrayList<IrStatement>()
            // the start is between the arguments and the defaults
            if (expression.startsAfterArguments == true) for ((i, a) in expression.arguments.withIndex()) {
                if (a == null || a is IrConst) continue
                val companion = companionOperand(a)
                if (companion != null) { statements += companion.first; expression.arguments[i] = companion.second; continue }
                val t = buildVariable(parent, a.startOffset, a.endOffset, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("_t"), a.type)
                t.initializer = a
                statements += t
                expression.arguments[i] = IrGetValueImpl(a.startOffset, a.endOffset, t.type, t.symbol, null)
            }
            statements += IrGetObjectValueImpl(s, e, comp.defaultType, comp.symbol)
            return IrBlockImpl(s, e, expression.type, null, statements + expression)
        }

        override fun visitCall(expression: IrCall): IrExpression {
            val comp = startedFor(expression)
            expression.transformChildren(this, null)
            if (comp == null) return expression
            (expression.arguments[0] as IrGetObjectValue).startedBefore = true
            val s = expression.startOffset; val e = expression.endOffset
            return IrBlockImpl(s, e, expression.type, null, listOf(IrGetObjectValueImpl(s, e, comp.defaultType, comp.symbol), expression))
        }

        /** P-887: the companion that has to start in front of the call [call] of its member. */
        private fun startedFor(call: IrCall): IrClass? {
            val f = call.symbol.owner
            val comp = answers.startedByMember(f) ?: return null
            val receiver = call.arguments.firstOrNull() as? IrGetObjectValue ?: return null
            if (receiver.symbol.owner !== comp || receiver.startedBefore == true || isStarted(comp, inside)) return null
            val given = call.arguments.drop(1).filterNotNull()
            val effects = effects?.value ?: Effects(call, answers)
            if (startsFirst(given, comp, effects) == true) return null
            val defaults = call.arguments.indices.mapNotNull { i -> if (call.arguments[i] == null) f.parameters.getOrNull(i)?.defaultValue?.expression else null }
            if (defaults.isNotEmpty() && memberStartIsSeen(comp, defaults, Effects(f, answers), answers)) return comp
            if ((comp.parent as IrClass).let { it.kind == ClassKind.ENUM_CLASS || it.isValue }) return null
            return comp.takeIf { memberStartIsSeen(it, given, effects, answers) }
        }

        /** The first thing that the evaluation of [args] runs starts [comp] (true), or does something else (false); null when they run nothing. */
        private fun startsFirst(args: List<IrStatement>, comp: IrClass, effects: Effects): Boolean? = args.firstNotNullOfOrNull { a ->
            if (effects.of(a) == 0) return@firstNotNullOfOrNull null
            when (a) {
                is IrTypeOperatorCall -> startsFirst(listOf(a.argument), comp, effects) ?: false
                is IrCall ->
                    if ((a.arguments.firstOrNull() as? IrGetObjectValue)?.symbol?.owner === comp && answers.startedByMember(a.symbol.owner) === comp) true
                    else startsFirst(a.arguments.filterNotNull(), comp, effects) ?: false
                // `E.last = E()`
                is IrConstructorCall -> startsFirst(a.arguments.filterNotNull(), comp, effects) ?: ((a.symbol.owner.parent as? IrClass)?.let(answers::startedBy) === comp && a.arguments.all { it != null })
                else -> false
            }
        }

        /** The companion that has to start in front of [call], or of its defaults. */
        private fun start(call: IrConstructorCall): IrClass? {
            val ctor = call.symbol.owner
            val c = ctor.parent as? IrClass ?: return null
            if (ctor.parameters.isEmpty() || AnonymousObjects.isAnonymous(c)) return null // Kotlin evaluates the arguments for the superclass of an object expression before the start
            val comp = answers.startedBy(c) ?: return null
            if (isStarted(comp, inside)) return null
            // a default is evaluated in the scope of the constructor
            val defaults = call.arguments.indices.mapNotNull { i -> if (call.arguments[i] == null) ctor.parameters.getOrNull(i)?.defaultValue?.expression else null }
            if (defaults.isNotEmpty() && startIsSeen(comp, defaults, Effects(ctor, answers), answers)) return comp
            return comp.takeIf { call.startsAfterArguments != true && startIsSeen(it, call.arguments.filterNotNull(), effects?.value ?: Effects(call, answers), answers) }
        }
    }
}

/**
 * P-884: the program can tell whether the companion [comp] starts before or after the evaluation of [args] (expressions, and the temporaries in front of a call): they have an effect, they may fail or
 * leave the function where the start can be seen, or they read what the start may change.
 */
internal fun startIsSeen(comp: IrClass, args: List<IrStatement>, effects: Effects, answers: CalleeAnswers): Boolean {
    val bits = args.fold(0) { b, a -> b or effects.of(a) } and (Effects.RUNS or Effects.FAILS or Effects.SHARED)
    if (bits == 0) return false
    val start = CalleeEffects.ofStart(comp, answers)
    if (start == 0) return false
    // [Effects] does not look into a loop: `xs.map { it + 1 }` writes nothing but its own list
    val does = Writes(unknown = true, answers.members ?: MemberEffects.NONE, Writes.WRITES or Writes.FAILS, prints = true).bitsOf(args)
    if (does and Writes.WRITES != 0) return true
    if (bits and (Effects.RUNS or Effects.SHARED) != 0 && answers.startWrites(comp)) return true
    val fails = does and Writes.FAILS != 0 || bits and (Effects.RUNS or Effects.FAILS) != 0 && args.any { InitialiserFailures().mayFail(it) }
    return fails && start and (Effects.RUNS or Effects.FAILS) != 0
}

/**
 * P-887: [startIsSeen] for the call of a member of a companion, which looks closer, since such calls stand in hot loops: into the functions of the program for what may fail, and into the loops of inlined
 * library functions, which only make their own list. (For constructor calls that is P-894.)
 */
private fun memberStartIsSeen(comp: IrClass, args: List<IrStatement>, effects: Effects, answers: CalleeAnswers): Boolean {
    val bits = args.fold(0) { b, a -> b or effects.of(a) } and (Effects.RUNS or Effects.FAILS or Effects.SHARED)
    if (bits == 0 || CalleeEffects.ofStart(comp, answers) == 0) return false
    val does = Writes(unknown = true, answers.members ?: MemberEffects.NONE, Writes.WRITES or Writes.FAILS, prints = true, inlined = true).bitsOf(args)
    if (does and Writes.WRITES != 0) return true
    if (bits and (Effects.RUNS or Effects.SHARED) != 0 && answers.startAssigns(comp)) return true
    val fails = does and Writes.FAILS != 0 || bits and (Effects.RUNS or Effects.FAILS) != 0 && args.any { InitialiserFailures(comp, program = true).mayFail(it) }
    return fails && answers.startShows(comp)
}
