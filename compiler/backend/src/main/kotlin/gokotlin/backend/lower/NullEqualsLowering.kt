package gokotlin.backend.lower

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrGetClass
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.name.FqName
import java.util.Collections
import java.util.IdentityHashMap

/** P-704: the `==` whose right operand the program wrote as a value, no literal `null`: it stays one when the inliner puts the `null` of the call there. */
internal var IrCall.comparesValue: Boolean? by irAttribute(copyByDefault = true)

/** P-704: the `equals` of a class of [GoktContext.nullEquals], also in the copies that the inliner makes of an anonymous object. The Go file of such a class imports `rt/nullequals` (P-712). */
internal var IrSimpleFunction.runsForNull: Boolean? by irAttribute(copyByDefault = true)

/** P-716: the `x == element` of a stdlib walk marked `@AsksArgument`: Kotlin's asks `element`, which [EqualsOrderLowering] sees to once the types are known. */
internal var IrCall.asksArgument: Boolean? by irAttribute(copyByDefault = true)

/**
 * P-704: on the JVM `a == b` calls `a.equals(b)` for every `a` that is not null, for a null `b` too (only a literal `null` in the source is a test and no call). Go answers `false`
 * without the call, which no program can see when its `equals` is `false` for null and does nothing else. This pass, the first one, finds the classes of the program for which that is
 * not provable ([NullArgument]) and stores them and their supertypes in [GoktContext.nullEquals]; IrToGo then calls the `equals` where a value of such a type is compared with one that
 * may be null. A program without such a class, which is nearly every one, has the Go it had.
 *
 * P-712: what a comparison of `rt` finds in a list, a map, a pair, an array or an `Any` is decided at run time: the Go file of such a class imports `rt/nullequals`, which makes `rt.Equals` and
 * the functions over it call the `equals` for null. That holds for the code of every library of the program too. Three things need the compiler: a literal null that the inliner puts in, a map
 * whose values Go's `maps.EqualFunc` compares, and which of the two operands is asked ([askArgument]). For them a class of a library header counts by the header's record ([records]).
 */
class NullEqualsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val called = ArrayList<IrClass>()
        val written = ArrayList<IrClass>()
        for (file in module.files) if (UserCode.isUser(file)) file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitClass(declaration: IrClass) {
                val equals = ownEquals(declaration)
                if (equals != null) written += declaration
                if (equals != null && !declaration.isValue && equals.body != null && !NullArgument(ctx).isHarmless(equals)) { called += declaration; equals.runsForNull = true }
                super.visitClass(declaration)
            }
        })
        ctx.nullEqualsClasses += called
        val recorded = (ctx.variantDemand?.nullEquals.orEmpty() + module.files.flatMap { HeaderDeclarations.effects(it) }.filter { it.startsWith(RECORD) }.map { it.removePrefix(RECORD) }).toSet()
        for (c in written) addWithSupertypes(c, ctx.ownEquals)
        if (called.isEmpty() && recorded.isEmpty()) {
            if (written.isNotEmpty()) askArgumentLater(module, ctx)
            return
        }
        for (c in called) addWithSupertypes(c, ctx.nullEquals)
        val asked = ArrayList<IrSimpleFunction>()
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitClass(declaration: IrClass) {
                if (declaration.kotlinFqName.asString() in recorded) ctx.nullEquals += declaration
                super.visitClass(declaration)
            }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.hasAnnotation(ASKS_ARGUMENT)) askArgument(declaration, ctx)
                if (isMinusAsked(declaration)) asked += declaration
                super.visitSimpleFunction(declaration)
            }
        })
        if ("kotlin.Any" in recorded) ctx.nullEquals += ctx.irBuiltIns.anyClass.owner
        val minus = asked.single().symbol
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitCall(expression: IrCall) {
                if (expression.symbol == ctx.irBuiltIns.eqeqSymbol && expression.arguments[1].let { it !is IrConst || it.value != null }) expression.comparesValue = true
                // `xs - x` over `indexOf` asks x, Kotlin asks the elements
                if (expression.symbol.owner.hasAnnotation(ASKS_ELEMENTS)) expression.symbol = minus
                super.visitCall(expression)
            }
        })
    }

    /**
     * P-716: a program with an `equals` of its own, which need not be symmetric, asks the operand that Kotlin asks. The walks of the stdlib are marked here, before the inliner; the operands
     * are turned round after it ([EqualsOrderLowering]) where their type is known to reach such an `equals`, so a lookup of numbers or strings stays as it is. `xs - x` of such a
     * `List` is `minusAsked`, which asks the elements.
     */
    private fun askArgumentLater(module: IrModuleFragment, ctx: GoktContext) {
        val asked = ArrayList<IrSimpleFunction>()
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration.hasAnnotation(ASKS_ARGUMENT)) declaration.acceptVoid(object : IrVisitorVoid() {
                    override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                    override fun visitCall(expression: IrCall) {
                        val (l, r) = expression.arguments.takeIf { expression.symbol == ctx.irBuiltIns.eqeqSymbol } ?: return super.visitCall(expression)
                        if (l is IrGetValue && r is IrGetValue && r.symbol.owner in declaration.parameters) expression.asksArgument = true
                    }
                })
                if (isMinusAsked(declaration)) asked += declaration
                super.visitSimpleFunction(declaration)
            }
        })
        module.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitCall(expression: IrCall) {
                if (expression.symbol.owner.hasAnnotation(ASKS_ELEMENTS) && expression.typeArguments.singleOrNull()?.let { reachesOwnEquals(it, ctx.ownEquals) } == true) expression.symbol = asked.single().symbol
                super.visitCall(expression)
            }
        })
    }

    private fun isMinusAsked(f: IrSimpleFunction): Boolean = f.kotlinFqName.asString() == "gokotlin.internal.minusAsked"

    /**
     * P-712: [f], a stdlib function that looks for its parameter `element` with `x == element` in a walk, compares `element == x` as Kotlin's own: whose `equals` runs shows only in a
     * program with such a class. Both operands are reads.
     */
    private fun askArgument(f: IrSimpleFunction, ctx: GoktContext) = f.acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
        override fun visitCall(expression: IrCall) {
            val (l, r) = expression.arguments.takeIf { expression.symbol == ctx.irBuiltIns.eqeqSymbol } ?: return super.visitCall(expression)
            if (l is IrGetValue && r is IrGetValue && r.symbol.owner in f.parameters) { expression.arguments[0] = r; expression.arguments[1] = l }
        }
    })

    private fun addWithSupertypes(c: IrClass, to: MutableSet<IrClass>) {
        if (!to.add(c)) return
        for (t in c.superTypes) t.classOrNull?.owner?.let { addWithSupertypes(it, to) }
    }

    companion object {
        private val ASKS_ARGUMENT = FqName("gokotlin.internal.AsksArgument")
        private val ASKS_ELEMENTS = FqName("gokotlin.internal.AsksElements")
        private const val RECORD = "null.equals="

        /**
         * What the header of the library file [file] records in `@GoHeaderEffects`: the classes of [GoktContext.nullEqualsClasses] in it and their supertypes, but no class of the library
         * that its headers do not have ([kept]). Sorted.
         */
        fun records(file: IrFile, ctx: GoktContext, kept: (IrClass) -> Boolean): List<String> {
            val types = LinkedHashSet<IrClass>()
            for (c in ctx.nullEqualsClasses) if (c.fileOrNull === file) { types += c; types += c.getAllSuperclasses() }
            return types.filter { !UserCode.isUser(it.file) || kept(it) }.map { RECORD + it.kotlinFqName.asString() }.sorted()
        }

        /** The names of the classes of [ctx] and their supertypes, for the compiles of the other selections of `@file:GoBuild` files ([gokotlin.backend.VariantDemand.nullEquals]). */
        fun names(ctx: GoktContext): List<String> = ctx.nullEqualsClasses.flatMap { listOf(it) + it.getAllSuperclasses() }.map { it.kotlinFqName.asString() }.distinct().sorted()

        /** The `equals(other: Any?)` that [c] itself writes; the generated one of a data class compares the type first. */
        internal fun ownEquals(c: IrClass): IrSimpleFunction? = c.declarations.firstOrNull {
            it is IrSimpleFunction && !it.isFakeOverride && it.name.asString() == "equals" && it.origin == IrDeclarationOrigin.DEFINED && it.returnType.fq() == "kotlin.Boolean" &&
                it.parameters.size == 2 && it.parameters[1].let { p -> p.kind == IrParameterKind.Regular && p.type.fq() == "kotlin.Any" && p.type.isMarkedNullable() }
        } as IrSimpleFunction?

        internal fun superclass(c: IrClass): IrClass? = c.superTypes.mapNotNull { it.classOrNull?.owner }.firstOrNull { it.kind != ClassKind.INTERFACE }

        /** P-716: true when `==` of a value of the type [t] may run an `equals` that the program wrote ([ownEquals] with their supertypes). */
        internal fun reachesOwnEquals(t: IrType, ownEquals: Set<IrClass>): Boolean = when (val c = (t as? IrSimpleType)?.classifierOrNull?.owner) {
            is IrClass -> c in ownEquals || generateSequence(c, ::superclass).any { UserCode.isUser(it.file) && ownEquals(it) != null }
            is IrTypeParameter -> c.superTypes.any { reachesOwnEquals(it, ownEquals) }
            else -> false
        }

        /** True when a value of the type [t] may be of a class whose `equals` must run for a null argument. */
        internal fun mayBeCalled(t: IrType, nullEquals: Set<IrClass>): Boolean {
            if (nullEquals.isEmpty()) return false
            return when (val c = (t as? IrSimpleType)?.classifierOrNull?.owner) {
                is IrClass -> c in nullEquals || generateSequence(c, ::superclass).firstNotNullOfOrNull(::ownEquals)?.runsForNull == true
                is IrTypeParameter -> c.superTypes.any { mayBeCalled(it, nullEquals) }
                else -> false
            }
        }
    }
}

/** P-716: after the inliner, `x == element` of a walk marked by [NullEqualsLowering] is `element == x` where that runs an `equals` of the program. Both operands are reads. */
class EqualsOrderLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        if (ctx.ownEquals.isEmpty()) return
        for (file in module.files) file.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
            override fun visitCall(expression: IrCall) {
                expression.acceptChildrenVoid(this)
                if (expression.asksArgument != true) return
                val l = expression.arguments[0] ?: return
                val r = expression.arguments[1] ?: return
                if (listOf(l, r).any { NullEqualsLowering.reachesOwnEquals(it.type, ctx.ownEquals) }) { expression.arguments[0] = r; expression.arguments[1] = l }
            }
        })
    }
}

/**
 * What an `equals` does for the argument null: a small interpreter that knows of each value whether it is null, `true`, `false`, not null or unknown. It follows both ways of a test
 * it cannot decide, and gives up (not harmless) at everything that may have an effect or fail: a call of the program, a loop, a `throw`, a read of an object.
 */
private class NullArgument(private val ctx: GoktContext, private val depth: Int = 0) {
    private enum class V { NULL, TRUE, FALSE, SOME, UNKNOWN }
    private object Harm : RuntimeException() { private fun readResolve(): Any = Harm; override fun fillInStackTrace(): Throwable = this }

    private lateinit var function: IrSimpleFunction
    private var known = HashMap<IrValueSymbol, V>() // lookups and merges by key only
    private val results = ArrayList<V>()

    /** True when [equals] returns `false` for null and does nothing else. */
    fun isHarmless(equals: IrSimpleFunction): Boolean {
        if (depth > 4) return false
        function = equals
        known[equals.parameters[1].symbol] = V.NULL
        return try {
            when (val body: IrBody? = equals.body) {
                is IrBlockBody -> run(body.statements)
                is IrExpressionBody -> value(body.expression)?.let { results += it }
                else -> return false
            }
            results.isNotEmpty() && results.all { it == V.FALSE }
        } catch (_: Harm) { false }
    }

    /** Runs [statements]; the value of the last one, null when the function has returned on every way through them. */
    private fun run(statements: List<IrStatement>): V? {
        var last: V = V.SOME
        for (s in statements) last = when (s) {
            is IrVariable -> { s.initializer?.let { known[s.symbol] = value(it) ?: return null }; V.SOME }
            is IrExpression -> value(s) ?: return null
            else -> throw Harm
        }
        return last
    }

    /** What [t] says of a value that is not known otherwise. */
    private fun ofType(t: IrType): V = if (t.isMarkedNullable() || t.classOrNull == null) V.UNKNOWN else V.SOME

    private fun value(e: IrExpression): V? = when (e) {
        is IrConst -> when (e.value) { null -> V.NULL; true -> V.TRUE; false -> V.FALSE; else -> V.SOME }
        is IrGetValue -> if (isLateinitRead(e)) throw Harm else known[e.symbol] ?: ofType(e.type)
        is IrSetValue -> value(e.value)?.let { known[e.symbol] = it; V.SOME }
        is IrGetEnumValue, is IrClassReference -> V.SOME
        is IrGetClass -> value(e.argument)?.let { if (it == V.SOME) it else throw Harm }
        is IrGetObjectValue -> if (e.symbol.owner === function.parent) V.SOME else throw Harm // the first use of an object runs its initialisers
        is IrGetField -> e.receiver.let { if (it == null) V.SOME else value(it) }?.let { ofType(e.type) }
        is IrReturn -> { if (e.returnTargetSymbol != function.symbol) throw Harm; value(e.value)?.let { results += it }; null }
        is IrContainerExpression -> run(e.statements)
        is IrTypeOperatorCall -> value(e.argument)?.let { operator(e, it) }
        is IrWhen -> branches(e)
        is IrCall -> call(e)
        else -> throw Harm
    }

    private fun operator(e: IrTypeOperatorCall, v: V): V {
        fun instance(): V = if (v == V.NULL) { if (e.typeOperand.isMarkedNullable()) V.TRUE else V.FALSE } else V.UNKNOWN
        return when (e.operator) {
            IrTypeOperator.INSTANCEOF -> instance()
            IrTypeOperator.NOT_INSTANCEOF -> not(instance())
            IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.IMPLICIT_NOTNULL -> v
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> V.SOME
            IrTypeOperator.SAFE_CAST -> if (v == V.NULL) v else V.UNKNOWN
            IrTypeOperator.CAST -> if (v == V.NULL && e.typeOperand.isMarkedNullable()) v else throw Harm // it may fail
            else -> throw Harm
        }
    }

    private fun not(v: V): V = when (v) { V.TRUE -> V.FALSE; V.FALSE -> V.TRUE; else -> V.UNKNOWN }

    private fun branches(e: IrWhen): V? {
        val before = known
        val ways = ArrayList<Pair<V?, HashMap<IrValueSymbol, V>>>()
        var open = true // the test after the last branch is reached
        for (b in e.branches) {
            val c = value(b.condition)
            if (c == null) { open = false; break }
            if (c == V.FALSE) continue
            val here = known
            known = HashMap(here)
            ways += value(b.result) to known
            known = here
            if (c == V.TRUE) { open = false; break }
        }
        if (open) ways += V.SOME to known
        val left = ways.filter { it.first != null }
        if (left.isEmpty()) { known = before; return null }
        known = left.map { it.second }.reduce { a, b -> HashMap<IrValueSymbol, V>().also { m -> for ((k, v) in a) b[k]?.let { w -> m[k] = join(v, w) } } }
        return left.map { it.first!! }.reduce(::join)
    }

    private fun join(a: V, b: V): V = if (a == b) a else if (a == V.NULL || b == V.NULL || a == V.UNKNOWN || b == V.UNKNOWN) V.UNKNOWN else V.SOME

    private fun call(c: IrCall): V? {
        val f = c.symbol.owner
        val b = ctx.irBuiltIns
        val name = f.name.asString()
        val args = c.arguments.map { a -> value(a ?: throw Harm) ?: return null }
        return when {
            c.symbol == b.booleanNotSymbol -> not(args[0])
            c.symbol == b.eqeqeqSymbol || c.symbol == b.eqeqSymbol -> {
                val (l, r) = args
                when {
                    l == V.NULL && r == V.NULL -> V.TRUE
                    l == V.NULL -> if (r == V.UNKNOWN) r else V.FALSE
                    // `==` calls the `equals` of the left side
                    c.symbol == b.eqeqSymbol && !isLiteralNull(c.arguments[1]) && !hasQuietEquals(c.arguments[0]!!.type) -> throw Harm
                    r == V.NULL && l != V.UNKNOWN -> V.FALSE
                    else -> V.UNKNOWN
                }
            }
            c.symbol in b.lessFunByOperandType.values || c.symbol in b.lessOrEqualFunByOperandType.values || c.symbol in b.greaterFunByOperandType.values || c.symbol in b.greaterOrEqualFunByOperandType.values -> V.UNKNOWN
            // `super.equals(other)`: that of Any is the identity
            name == "equals" && c.superQualifierSymbol != null && args.size == 2 && args[1] == V.NULL -> if (superIsHarmless(c.superQualifierSymbol!!.owner)) V.FALSE else throw Harm
            name == "equals" && args.size == 2 && hasQuietEquals(c.arguments[0]!!.type) -> if (args[1] == V.NULL && args[0] != V.UNKNOWN) V.FALSE else V.UNKNOWN
            isFieldRead(c) -> ofType(c.type)
            Builtins.classify(f, c.arguments.size) is CalleeKind.Primitive && name != "div" && name != "rem" -> ofType(c.type)
            else -> throw Harm
        }
    }

    private fun isLiteralNull(e: IrExpression?): Boolean = e is IrConst && e.value == null

    /** A property that is its field: not lateinit, not delegated, no accessor of the program, not overridden. */
    private fun isFieldRead(c: IrCall): Boolean {
        val p = c.symbol.owner.correspondingPropertySymbol?.owner ?: return false
        return p.getter === c.symbol.owner && !p.isLateinit && !p.isDelegated && !p.isFakeOverride && p.backingField != null && p.modality == Modality.FINAL &&
            p.getter?.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && (p.parent as? IrClass)?.let { !it.isCompanion } == true
    }

    /** True when the `equals` of a value of the static type [t] does nothing but compare and is `false` for null. */
    private fun hasQuietEquals(t: IrType): Boolean {
        val c = t.classOrNull?.owner ?: return false
        if (c.kotlinFqName.asString() in QUIET || Builtins.isArrayClass(c.kotlinFqName.asString())) return true
        return c.kind == ClassKind.ENUM_CLASS || c.modality == Modality.FINAL && !c.isData && !c.isValue && superIsHarmless(c)
    }

    /** The `equals` that [c] has, its own or inherited, is harmless. */
    private fun superIsHarmless(c: IrClass): Boolean {
        val seen: MutableSet<IrClass> = Collections.newSetFromMap(IdentityHashMap())
        var k: IrClass = c
        while (seen.add(k)) {
            if (k.kotlinFqName.asString() == "kotlin.Any") return true
            NullEqualsLowering.ownEquals(k)?.let { return NullArgument(ctx, depth + 1).isHarmless(it) }
            if (k.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && it.name.asString() == "equals" && it.parameters.size == 2 }) return k.isData
            k = NullEqualsLowering.superclass(k) ?: return true
        }
        return false
    }

    private companion object {
        val QUIET = setOf("Int", "Long", "Short", "Byte", "Char", "Boolean", "Float", "Double", "String", "UInt", "ULong", "UShort", "UByte", "reflect.KClass").map { "kotlin.$it" }.toSet()
    }
}
