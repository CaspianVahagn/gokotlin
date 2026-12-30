package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.objectHasConstInit
import java.util.Collections
import java.util.IdentityHashMap
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrSetValueImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.properties
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid
import org.jetbrains.kotlin.name.Name

/**
 * P-621 / P-630: an entry of Kotlin's map is live, the value of Go's `range` is the one the key had when the step began. Finds the reads of the value that may come after a write of the
 * walked map (of the type [walked]): after one in the order of the text, anywhere in a loop that has one, and in a function literal or an object of a body that has one.
 *
 * [walked] is null before the inliners (P-845): a write of any map counts there.
 */
internal class MapWrites(private val walked: IrType?) {
    private val effects = CalleeAnswers()

    /**
     * The reads in [body] that may follow a write: the value of an entry and an entry as a whole, where [entries] are its variables, and, in a loop of the stdlib over a map ([value]
     * is the loop's own variable), its reads; a variable that a `mapEntry(k, v)` or another of them initializes is an entry there too. [partOf] is 1 for a read of the key of an entry, 2 for its value, else 0.
     * [before] (P-847): the map may have been written since the entry was read, before [body] runs.
     */
    fun staleReads(body: List<IrStatement>, entries: Set<IrValueSymbol>, value: IrValueSymbol?, before: Boolean = false, partOf: (IrExpression) -> Int): Set<IrExpression> {
        val found = Collections.newSetFromMap(IdentityHashMap<IrExpression, Boolean>())
        if (!before && !body.any(::hasWrite)) return found
        val same = HashSet(entries)
        val objects = HashSet<IrClass>() // lookups only
        var written = before
        val walk = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                val init = declaration.initializer
                if (isEntry(declaration, value, same)) {
                    same += declaration.symbol
                    if (init !is IrGetValue) init!!.acceptChildren(this, null)
                } else super.visitVariable(declaration)
            }
            override fun visitGetValue(expression: IrGetValue) { if (written && (expression.symbol in same || expression.symbol == value)) found += expression }
            override fun visitCall(expression: IrCall) {
                val part = partOf(expression).takeIf { it != 0 } ?: entryPart(expression, same)
                if (part != 0) { if (written && part == 2) found += expression; return } // the key stays
                super.visitCall(expression)
                // P-847: a lambda that is given to the call has run after it, though the walk of the lambda alone ends at its own end
                if (puts(effect(expression)) || expression.arguments.any { it is IrFunctionExpression && hasWrite(it) }) written = true
            }
            override fun visitConstructorCall(expression: IrConstructorCall) {
                super.visitConstructorCall(expression)
                // P-840: the members of an object run later, as a function literal does
                (expression.symbol.owner.parent as? IrClass)?.takeIf { AnonymousObjects.isAnonymous(it) && objects.add(it) }?.let { c -> later { c.acceptChildren(this, null) } }
                if (puts(effect(expression))) written = true
            }
            override fun visitGetObjectValue(expression: IrGetObjectValue) { if (puts(effect(expression))) written = true }
            override fun visitLoop(loop: IrLoop) { if (hasWrite(loop)) written = true; super.visitLoop(loop) }
            override fun visitFunction(declaration: IrFunction) = later { super.visitFunction(declaration) }
            private fun later(body: () -> Unit) { val before = written; written = true; body(); written = before }
        }
        for (st in body) st.accept(walk, null)
        return found
    }

    /** True for a variable that a `mapEntry(k, v)` of [value] or one of [same] initializes; in the loops of the stdlib only: the user's own `val x = e` is a use of the whole entry. */
    private fun isEntry(v: IrVariable, value: IrValueSymbol?, same: Set<IrValueSymbol>): Boolean {
        val init = v.initializer
        return value != null && !v.isVar && (init is IrGetValue && init.symbol in same || init != null && isEntryOf(init, value))
    }

    /** The entries of a step in [body], a part of a stdlib loop over a map whose own variable is [value]. */
    fun entriesOf(body: List<IrStatement>, value: IrValueSymbol): Set<IrValueSymbol> {
        val same = HashSet<IrValueSymbol>()
        for (st in body) st.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { if (isEntry(declaration, value, same)) same += declaration.symbol; super.visitVariable(declaration) }
        }, null)
        return same
    }

    /**
     * P-845: whether an object that [e] makes has to read the map: [hasWrite], but it follows the calls of the program's functions and constructors instead of taking each for a write
     * (`log(o.read())`), and leaves out a write of a map that is made there (the result of a `filter`). Unknown code (a function value, an open member) writes.
     */
    fun writesWalked(e: IrElement): Boolean = reaches(e, unknown = true, removals = false) { false }

    /** P-847: [writesWalked] that takes unknown code for no write, and a write of a map that [isOther] for one of another map. */
    fun surelyWrites(e: IrElement, isOther: (IrExpression) -> Boolean): Boolean = reaches(e, unknown = false, removals = false, isOther)

    /** True when [e], or code of the program that it calls, writes the walked map ([removals]: or takes a key out of it); [unknown] is the answer for code that cannot be seen. */
    private fun reaches(e: IrElement, unknown: Boolean, removals: Boolean, isOther: (IrExpression) -> Boolean): Boolean {
        val seen = Collections.newSetFromMap(IdentityHashMap<IrElement, Boolean>()) // lookups only
        val todo = ArrayDeque(listOf(e))
        while (todo.isNotEmpty()) {
            val code = todo.removeFirst()
            if (!seen.add(code)) continue
            val made = mapsMadeIn(code)
            val writes = has(withObjects(code), sameTypes = code !== e, resolve = false) { effect, at ->
                fun walked() = (at as? IrCall)?.arguments?.firstOrNull().let { !isMade(it, made) && (it == null || !isOther(it)) }
                when (effect) {
                    ANY -> codeOf(at)?.let { todo += it } == null && unknown
                    PUT -> walked()
                    REMOVE -> removals && walked()
                    else -> false
                }
            }
            if (writes) return true
        }
        return false
    }

    /** The variables of [code] that hold a map which it makes itself. */
    private fun mapsMadeIn(code: IrElement): Set<IrValueSymbol> {
        val made = HashSet<IrValueSymbol>()
        for (part in withObjects(code)) part.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { super.visitVariable(declaration); if (!declaration.isVar && isMade(declaration.initializer, made)) made += declaration.symbol }
        }, null)
        return made
    }

    private fun isMade(map: IrExpression?, made: Set<IrValueSymbol>): Boolean = when (map) {
        is IrTypeOperatorCall -> map.operator == IrTypeOperator.IMPLICIT_CAST && isMade(map.argument, made)
        is IrGetValue -> map.symbol in made
        is IrFunctionAccessExpression -> map.symbol.owner.kotlinFqName.asString().removeSuffix(".<init>") in MAKERS
        else -> false
    }

    /** What the call or the first read of an object [e] runs, null where that is not known. */
    private fun codeOf(e: IrExpression): List<IrElement>? {
        if (e is IrGetObjectValue) return e.symbol.owner.primaryConstructor?.let(::codeOf)
        if (e !is IrFunctionAccessExpression || e is IrCall && e.superQualifierSymbol != null) return null
        if (isInvoke(e)) return referred(e.arguments[0])?.let { if (inLibraryPackage(it)) null else listOfNotNull(it.body) }?.takeIf { it.isNotEmpty() }
        val callee = CalleeEffects.target(e.symbol.owner) ?: e.symbol.owner.takeIf { it.parent is IrFunction } ?: return null // a local function
        if (callee is IrConstructor) return codeOf(callee)
        if (inLibraryPackage(callee)) return given(e).takeIf { it.isNotEmpty() }
        if ((callee as? IrSimpleFunction)?.let { GoStub.ofFunction(it) != null || it.correspondingPropertySymbol?.owner?.isDelegated == true } == true) return null
        return callee.body?.let { listOf(it) + given(e) }
    }

    /** P-847: the bodies of the functions of the program that [call] is given as a value, `m.let(::put)`; a lambda that stands there is a part of the call. */
    private fun given(call: IrFunctionAccessExpression): List<IrElement> =
        call.arguments.filter { it != null && it !is IrFunctionExpression && it.type.fq().let { fq -> fq != null && FUNCTION_TYPES.any(fq::startsWith) } }.mapNotNull { a -> referred(a)?.takeIf { !inLibraryPackage(it) }?.body }

    /** `f(x)` of a function value or a callable reference ([FuncTypes]). */
    private fun isInvoke(e: IrFunctionAccessExpression): Boolean = e.symbol.owner.name.asString() == "invoke" && e.arguments.firstOrNull()?.type?.fq().let { it != null && FUNCTION_TYPES.any(it::startsWith) }

    /** P-847: the function that the function value [f] runs, where a `val` or a name that the inliner gave it holds a reference or a lambda; null where that is not known. */
    private fun referred(f: IrExpression?): IrFunction? = when (f) {
        is IrTypeOperatorCall -> referred(f.argument)
        is IrGetValue -> (f.symbol.owner as? IrVariable)?.takeIf { it.neverChanges && !it.isAddressed }?.let { referred(it.initializer) }
        is IrFunctionReference -> CalleeEffects.target(f.symbol.owner) ?: f.symbol.owner.takeIf { it.parent is IrFunction }
        is IrRichFunctionReference -> f.invokeFunction
        is IrFunctionExpression -> f.function
        is IrContainerExpression -> referred(f.statements.lastOrNull() as? IrExpression) // `m::put`: the receiver, then the lambda
        else -> null
    }

    /**
     * P-847: a call `f(m)` of a callable reference, whose type is a `KFunction`, or of a property reference: [ANY] unless the function is known and does nothing to the map. A reference is
     * most often one of a function that writes nothing (`val show = ::show`), whose loop reads no value again.
     */
    private fun ofReference(call: IrCall): Int {
        val f = referred(call.arguments[0]) ?: return if (call.arguments[0]!!.type.fq()!!.startsWith("kotlin.reflect.KProperty")) NONE else ANY
        if (inLibraryPackage(f)) return if (f.name.asString() in WRITES || f.name.asString() in REMOVALS) ANY else NONE
        return if (reaches(f.body ?: return ANY, unknown = true, removals = true) { false }) ANY else NONE
    }

    /** The bodies of [c] and of the constructors that it calls, with the initializers of their classes. */
    private fun codeOf(c: IrConstructor): List<IrElement>? {
        val out = ArrayList<IrElement>()
        var next: IrConstructor? = c
        while (next != null && !inLibraryPackage(next)) {
            val body = next.body ?: return null
            out += body
            for (d in next.parentAsClass.declarations) if (d is IrAnonymousInitializer) out += d.body else if (d is IrProperty) d.backingField?.initializer?.let { out += it }
            next = (body as? IrBlockBody)?.statements?.firstNotNullOfOrNull { it as? IrDelegatingConstructorCall }?.symbol?.owner
        }
        return out
    }

    /** [e] and the objects that it makes, whose members are in the file and not in [e]. */
    private fun withObjects(e: IrElement): List<IrElement> = listOf(e) + AnonymousObjects.madeIn(listOf(e))

    /** `mapEntry(k, v)` of the loop's own [value]: the one of a loop inside this one (a `mapValues` in the lambda of a `mapValues`) is an entry of another map (P-764). */
    private fun isEntryOf(e: IrExpression, value: IrValueSymbol): Boolean {
        if (!isMapEntry(e)) return false
        var v = (e as IrCall).arguments.getOrNull(1)
        while (v is IrTypeOperatorCall && v.operator == IrTypeOperator.IMPLICIT_CAST) v = v.argument
        return (v as? IrGetValue)?.symbol == value
    }

    fun hasWrite(e: IrElement): Boolean = has(listOf(e)) { effect, _ -> puts(effect) }

    /** A removal alone leaves the value of the step, which is that of the removed entry. */
    private fun puts(effect: Int) = effect == PUT || effect == ANY

    /** True when [body] may take a key out of the map: the value of an entry whose key is gone is then the one of the step, not the zero value of a read of the map. */
    fun mayRemove(body: List<IrStatement>): Boolean = body.any { st -> has(listOf(st)) { effect, _ -> effect >= REMOVE } }

    /**
     * For a body that writes a key and then removes it (`m[k] = 12; m.remove(k)`, or with a call that removes), whose removed entry has the value of the write: a variable that starts
     * as [step] and takes the value of the key before every removal of [body], `last = m.getOrDefault(k, last)` ([now], of the value so far), and, where the body writes the map
     * itself, before every call that may remove. Null where the body does not do both, and [body] is unchanged.
     */
    fun beforeRemovals(owner: IrFunction, kit: IrKit, body: MutableList<IrStatement>, step: IrExpression, now: (fallback: IrExpression) -> IrExpression): IrVariable? {
        fun any(vararg effects: Int) = body.any { st -> has(listOf(st)) { effect, _ -> effect in effects } }
        // P-845: a call of such a member is a call that may do both, but the write is here
        val writers = AnonymousObjects.madeIn(body).filter { c -> mapsMadeIn(c).let { made -> has(listOf(c)) { effect, at -> effect == PUT && !isMade((at as? IrCall)?.arguments?.firstOrNull(), made) } } }
        val puts = any(PUT) || writers.isNotEmpty()
        if (!(any(REMOVE) && (puts || any(ANY))) && !(puts && any(ANY))) return null
        val last = kit.temp(owner, step).also { it.isVar = true }
        val keep = object : IrElementTransformerVoid() {
            override fun visitCall(expression: IrCall): IrExpression {
                expression.transformChildrenVoid(this)
                val effect = effect(expression)
                if (effect != REMOVE && !(effect == ANY && puts)) return expression
                val keeping = IrSetValueImpl(expression.startOffset, expression.endOffset, kit.unitType, last.symbol, now(kit.read(last, expression)), null)
                return IrBlockImpl(expression.startOffset, expression.endOffset, expression.type, null, listOf(keeping, expression))
            }
        }
        for (i in body.indices) body[i] = body[i].transform(keep, null) as IrStatement
        for (c in writers) c.transformChildren(keep, null)
        return last
    }

    /** True when an expression in [parts] has a [wanted] effect. */
    private fun has(parts: List<IrElement>, sameTypes: Boolean = false, resolve: Boolean = true, wanted: (effect: Int, at: IrExpression) -> Boolean): Boolean {
        var found = false
        fun at(x: IrExpression): Boolean { if (wanted(effect(x, sameTypes, resolve), x)) found = true; return found }
        for (part in parts) part.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) { if (!at(expression)) super.visitCall(expression) }
            override fun visitConstructorCall(expression: IrConstructorCall) { if (!at(expression)) super.visitConstructorCall(expression) }
            override fun visitGetObjectValue(expression: IrGetObjectValue) { at(expression) }
        }, null)
        return found
    }

    /**
     * What [e] may do to the walked map: [NONE]; [PUT], a write of a map of the same Go type by the stdlib, which gives keys other values; [REMOVE], a removal of such a map or of a
     * view or an iterator; [ANY], which may do both: a call of the program's code that is not known to write nothing ([CalleeEffects]: also a constructor, an accessor, a delegated property, the
     * first read of an object), a function value, a lazy value, a Go function that is given a map. [sameTypes]: a map of any type may be the walked one (in a function with type parameters).
     * [resolve]: look at the function of a callable reference ([ofReference]), else its call is [ANY].
     */
    private fun effect(e: IrExpression, sameTypes: Boolean = false, resolve: Boolean = true): Int {
        when (e) {
            is IrGetObjectValue -> return e.symbol.owner.let { if (!inLibraryPackage(it) && !objectHasConstInit(it)) ANY else NONE }
            is IrConstructorCall -> return if (!inLibraryPackage(e.symbol.owner) && CalleeEffects.of(e, effects) and Effects.RUNS != 0) ANY else NONE
            !is IrCall -> return NONE
            else -> {}
        }
        val call: IrCall = e
        val callee = call.symbol.owner
        val name = callee.name.asString()
        fun isMap(t: IrType) = t.classOrNull?.owner?.let { c -> c.kotlinFqName.asString() in MAPS || GoStub.rangeKind(c) == GoStub.RangeKind.MAP } == true
        val root = callee.kotlinFqName.asString().substringBefore('.')
        if (root != "kotlin" && GoStub.ofFunction(callee) != null) return if (call.arguments.any { it != null && isMap(it.type) }) ANY else NONE
        if (root != "kotlin" && root != "gokotlin") {
            if (callee.correspondingPropertySymbol?.owner?.isDelegated == true) return ANY
            return if (CalleeEffects.of(call, effects) and Effects.RUNS != 0) ANY else NONE
        }
        if (name != "invoke" && given(call).let { fs -> fs.isNotEmpty() && (!resolve || fs.any { reaches(it, unknown = true, removals = true) { false } }) }) return ANY
        val receiver = call.arguments.firstOrNull()?.type ?: return NONE
        val fq = receiver.classOrNull?.owner?.kotlinFqName?.asString() ?: return NONE
        if (name == "invoke") return if (!isInvoke(call)) NONE else if (resolve && fq.startsWith("kotlin.reflect.")) ofReference(call) else ANY
        if ((name == "<get-value>" || name == "getValue") && fq == "kotlin.Lazy") return ANY
        val map = isMap(receiver) || fq == "kotlin.collections.MutableMapLike"
        val removal = name in REMOVALS && (map || fq in CHANGEABLE)
        if (!removal && !(map && name in WRITES)) return NONE
        // a map of another Go type is another map
        if (map) {
            val a = TypeMapper.map(receiver)
            val b = walked?.takeIf { !sameTypes }?.let { TypeMapper.map(it) }
            if (a != null && b != null && a != b) return NONE
        }
        return if (removal) REMOVE else PUT
    }

    companion object {
        private const val NONE = 0
        private const val PUT = 1
        private const val REMOVE = 2
        private const val ANY = 3
        /** The types whose `invoke` runs a function value; that of a callable reference is a `KFunction` or a `KProperty` (P-847). */
        private val FUNCTION_TYPES = listOf("kotlin.Function", "kotlin.coroutines.SuspendFunction", "kotlin.reflect.KFunction", "kotlin.reflect.KSuspendFunction", "kotlin.reflect.KProperty")
        private val REMOVALS = setOf("remove", "removeAll", "removeIf", "retainAll", "clear", "minusAssign")
        /** The views of a map and their iterators, through which a key is removed. */
        private val CHANGEABLE = setOf("MutableSet", "LinkedHashSet", "LinkedKeys", "LinkedValues", "LinkedEntries", "MutableCollection", "MutableIterable", "MutableIterator", "LinkedCollection", "MutableSetLike")
            .map { "kotlin.collections.$it" }.toSet()
        private val MAPS = setOf("kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.LinkedHashMap")
        /** The functions and constructors of the stdlib that make a map. */
        val MAKERS = setOf("mutableMapOf", "linkedMapOf", "hashMapOf", "toMutableMap", "HashMap", "LinkedHashMap", "MutableMap").map { "kotlin.collections.$it" }.toSet()
        /** The writes of a map that give a key another value; what is inline (`getOrPut`, `+=`) is there before the inliner only ([InlinedObjectLowering]). */
        private val WRITES = setOf("set", "put", "putAll", "merge", "replaceAll", "getOrPut", "plusAssign")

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
 * P-845: an object in an inlined lambda has the values that it captures as arguments of its constructor call ([CapturedValues]), so it holds a copy of an entry of the lambda. Where the
 * lambda may write the map, the object reads the variable of the entry instead, as a function literal and an object of a `for` loop do, and [MapWrites.staleReads] finds its reads.
 */
internal class EntryArguments(private val module: IrModuleFragment, private val ctx: GoktContext) {
    private val refused = HashSet<IrClass>() // lookups only

    /** Makes the objects that [body] makes read the variables [entries] themselves. */
    fun share(body: MutableList<IrStatement>, entries: Set<IrValueSymbol>) {
        if (entries.isEmpty()) return
        val visited = HashSet<IrClass>() // lookups only
        val calls = object : IrElementTransformerVoid() {
            override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
                val c = (expression.symbol.owner.parent as? IrClass)?.takeIf { AnonymousObjects.isAnonymous(it) } ?: return super.visitConstructorCall(expression)
                val copies = expression.symbol.owner.parameters.filter { p ->
                    AnonymousObjects.isPassed(p) && (expression.arguments[p.indexInParameters] as? IrGetValue)?.symbol in entries && readsValue(c, p)
                }
                var call = expression
                if (copies.isNotEmpty()) {
                    if (constructorCalls(c) > 1) return reported(c, expression)
                    call = CapturedValues.takeBack(c, expression, copies)
                }
                if (visited.add(c)) c.transformChildren(this, null)
                return super.visitConstructorCall(call)
            }
        }
        for (i in body.indices) body[i] = body[i].transform(calls, null) as IrStatement
    }

    /** True when [c], or an object that it makes, reads more of the entry [p] than its key, which does not change. */
    private fun readsValue(c: IrClass, p: IrValueParameter): Boolean {
        var found = false
        for (k in AnonymousObjects.madeIn(listOf(c)) + c) k.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == p.symbol) found = true }
            override fun visitCall(expression: IrCall) { if (MapWrites.entryPart(expression, setOf(p.symbol)) != 1) super.visitCall(expression) }
        }, null)
        return found
    }

    private fun constructorCalls(c: IrClass): Int {
        var n = 0
        for (f in module.files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitConstructorCall(expression: IrConstructorCall) { if (expression.symbol.owner.parent === c) n++; super.visitConstructorCall(expression) }
        }, null)
        return n
    }

    /** One class whose objects are made in several copies of the lambda ([InlinedObjectLowering]) has no single variable to read. */
    private fun reported(c: IrClass, call: IrConstructorCall): IrExpression {
        if (!refused.add(c)) return call
        val fe = c.file.fileEntry
        ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(c.startOffset) + 1, fe.getColumnNumber(c.startOffset) + 1, "unsupported: this anonymous object reads an entry of a map that may change while the object exists, " +
            "a member of the object is used outside of its lambda, and the lambda is inlined in several places: read the value before the object is made (`val v = e.value`), or declare an interface with the member and write it as the type"))
        return call
    }
}

/** The element variable of a loop of the stdlib over a map: [LiveMapEntries] has made its reads live, ForLoopsLowering leaves them. */
internal var IrVariable.ofStdlibLoop: Boolean? by irAttribute(copyByDefault = true)

/** The stdlib functions that read the value of a map: `getOrZero` (`m[k]`) and `getOrDefault`, of a `Map` and of a `LinkedHashMap`. */
internal class MapReads(private val zero: IrSimpleFunctionSymbol, private val orDefault: IrSimpleFunctionSymbol) {
    /** `map[key]`, or with a [fallback] `map.getOrDefault(key, fallback)`: the value the key has now, that of the step where it has been removed. */
    fun read(map: IrExpression, key: IrExpression, fallback: IrExpression?, types: List<IrType>): IrExpression {
        val get = if (fallback == null) zero else orDefault
        return IrCallImpl(key.startOffset, key.endOffset, types[1], get, get.owner.typeParameters.size, null, null).also { c ->
            if (get.owner.typeParameters.size == 2) { c.typeArguments[0] = types[0]; c.typeArguments[1] = types[1] }
            c.arguments[0] = map
            c.arguments[1] = key
            if (fallback != null) c.arguments[2] = fallback
        }
    }

    companion object {
        /** The reads of a map of the class [name], null for any other class. */
        fun of(module: IrModuleFragment): (name: String) -> MapReads? {
            fun functions(pkg: String) = module.files.asSequence().filter { it.packageFqName.asString() == pkg }.flatMap { it.declarations.asSequence() }
            fun zero(cls: String) = functions("gokotlin.internal").filterIsInstance<IrSimpleFunction>()
                .firstOrNull { it.name.asString() == "getOrZero" && it.parameters.first().type.classOrNull?.owner?.name?.asString() == cls }?.symbol
            fun orDefault(cls: String) = functions("kotlin.collections").filterIsInstance<IrClass>().firstOrNull { it.name.asString() == cls }
                ?.declarations?.filterIsInstance<IrSimpleFunction>()?.firstOrNull { it.name.asString() == "getOrDefault" }?.symbol
            fun reads(cls: String): MapReads? = MapReads(zero(cls) ?: return null, orDefault(cls) ?: return null)
            val map = reads("Map")
            val linked = reads("LinkedHashMap")
            return { name -> when (name) { "kotlin.collections.Map", "kotlin.collections.MutableMap" -> map; "kotlin.collections.LinkedHashMap" -> linked; else -> null } }
        }
    }
}

/**
 * P-630: the functions of a map are stdlib loops `for ((key, value) in this)` that give their lambda `mapEntry(key, value)` and use `value` again (`filter` puts it into its result), and
 * those of `m.entries` walk the entries, many over a list of them by index (`joinToString`), which holds copies. After the inliner, one pass for all of them: where the body of a loop over a map may
 * write it ([MapWrites]), the reads of the value that follow (of the entry in the lambda and of `value` in the function) are reads of the map, which is what Kotlin's live entry gives
 * ([MapReads]); where a lambda of a function of `m.entries` may write it, every read of the value of an entry in that function is one. Runs before
 * [ReturnableBlocks], which makes the parts of an entry the variables of the loop. The chains of a sequence are done by [LiveSequenceEntries] (P-847). A `val (k, v)` of a lambda reads at its start, before any write. A lambda that is a value is not inlined:
 * it receives the entry of the step, a copy (ADR-0004).
 */
class LiveMapEntries : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val reads = MapReads.of(module)
        val mapEntry = module.files.asSequence().filter { it.packageFqName.asString() == "kotlin.collections" }.flatMap { it.declarations.asSequence() }
            .filterIsInstance<IrSimpleFunction>().firstOrNull { it.name.asString() == "mapEntry" }?.symbol
        for (file in module.files) {
            val loops = Loops(file, IrKit(ctx), reads, mapEntry, EntryArguments(module, ctx))
            file.transformChildrenVoid(loops)
        }
    }

    private class Loops(private val file: IrFile, private val kit: IrKit, private val reads: (String) -> MapReads?, private val mapEntry: IrSimpleFunctionSymbol?, private val arguments: EntryArguments) : IrElementTransformerVoid() {
        private var fn: IrFunction? = null
        private var root: IrElement? = null // what [fn] is the body of: itself, or the initializer that it stands in for
        private var inStdlib = false

        /** P-847: the initializer of a top-level property, of a companion object and of an enum entry has no function around it. */
        override fun visitField(declaration: IrField): IrStatement = initializer(declaration.name, declaration.initializer) { super.visitField(declaration) }

        override fun visitEnumEntry(declaration: IrEnumEntry): IrStatement = initializer(declaration.name, declaration.initializerExpression) { super.visitEnumEntry(declaration) }

        private fun initializer(name: Name, init: IrExpressionBody?, visit: () -> IrStatement): IrStatement {
            if (fn != null || init == null) return visit()
            fn = kit.standIn(name, init, file)
            root = init
            try { return visit() } finally { fn = null; root = null }
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val saved = fn to root
            fn = declaration
            root = declaration
            try { return super.visitFunction(declaration) } finally { fn = saved.first; root = saved.second }
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            val saved = inStdlib
            if (expression is IrInlinedFunctionBlock) inStdlib = expression.inlinedFunctionFileEntry.name.startsWith("<stdlib>")
            try {
                super.visitContainerExpression(expression)
                for (st in expression.statements.filterIsInstance<IrVariable>()) if (st.origin != IrDeclarationOrigin.DEFINED) overEntries(expression, st)
                if (inStdlib && expression is IrBlock && expression.origin == IrStatementOrigin.FOR_LOOP) live(expression)
                return expression
            } finally { inStdlib = saved }
        }

        private fun live(block: IrBlock) {
            val owner = fn ?: return
            val iterator = block.statements.getOrNull(0) as? IrVariable ?: return
            val iterate = iterator.initializer as? IrCall ?: return
            val walked = iterate.arguments.getOrNull(0) ?: return
            val body = (block.statements.getOrNull(1) as? IrWhileLoop)?.body as? IrContainerExpression ?: return
            val element = body.statements.firstOrNull() as? IrVariable ?: return
            val name = walked.type.classOrNull?.owner?.kotlinFqName?.asString() ?: return
            if (reads(name) == null) return
            // ForLoopsLowering leaves the loop: it is done here
            element.ofStdlibLoop = true
            overMap(owner, block, iterate, walked, body, element)
        }

        /** `for ((key, value) in map)` of a function of a map. */
        private fun overMap(owner: IrFunction, block: IrBlock, iterate: IrCall, map: IrExpression, body: IrContainerExpression, element: IrVariable) {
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
            val writes = MapWrites(map.type)
            // P-845: an object reads the map only where a lambda may write it, the other writes (`filter` fills its result) are none of the walked map
            val objects = if (lambdasIn(rest).any(writes::writesWalked)) AnonymousObjects.madeIn(rest) else emptySet()
            val entries = if (objects.isNotEmpty()) writes.entriesOf(rest, v.symbol) else emptySet()
            arguments.share(rest, entries)
            val stale = writes.staleReads(rest, emptySet(), v.symbol) { 0 }
            if (stale.isEmpty()) return
            val types = typesOf(map.type) ?: return
            val get = reads(map.type.classOrNull!!.owner.kotlinFqName.asString()) ?: return
            var source = plain(map)
            if (!isStableRead(source)) {
                // a `var` that the body assigns stays the map of the loop
                val t = kit.temp(owner, map)
                block.statements.add(0, t)
                iterate.arguments[0] = kit.read(t, map)
                source = iterate.arguments[0]!!
            } else if (objects.isNotEmpty()) source = original(source)
            val removes = writes.mayRemove(rest)
            fun now(at: IrElement, fallback: IrExpression?) = get.read(source.deepCopyWithSymbols(), kit.read(k, at), fallback, types)
            var step = v
            // P-732: [v] is a variable of the stdlib's own loop, with the offsets of its file; the temporary is a statement of the body, so it is where the body starts
            val last = writes.beforeRemovals(owner, kit, rest, kit.read(v, rest.firstOrNull { it.startOffset >= 0 } ?: v)) { now(v, it) }
            if (last != null) step = last
            for (c in objects) c.transformChildren(object : IrElementTransformerVoid() { // no entry is made for its key
                override fun visitCall(expression: IrCall): IrExpression = if (MapWrites.entryPart(expression, entries) == 1) kit.read(k, expression) else super.visitCall(expression)
            }, null)
            rewrite(rest, objects, stale, v.symbol, { at -> kit.read(k, at) }) { at -> now(at, if (removes) kit.read(step, at) else null) }
            last?.let { rest.add(0, it) }
            if (objects.isNotEmpty()) CapturedTemporaries.settle(owner, rest)
            // P-764: the lambda reads them now, and a function of another map in it has variables of the same names, which would hide them there
            for (d in listOf(k, v)) distinct(root!!, d, rest)
        }

        /** The lambdas of the program that a function of the stdlib has inlined in [body], without those inside of them. */
        private fun lambdasIn(body: List<IrStatement>): List<IrInlinedFunctionBlock> {
            val found = ArrayList<IrInlinedFunctionBlock>()
            for (st in body) st.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitContainerExpression(expression: IrContainerExpression) {
                    if (expression is IrInlinedFunctionBlock && !expression.inlinedFunctionFileEntry.name.startsWith("<stdlib>")) found += expression else super.visitContainerExpression(expression)
                }
            }, null)
            return found
        }

        /** Gives [v] a name of its own where [body] declares another variable of its name. */
        private fun distinct(owner: IrElement, v: IrVariable, body: List<IrStatement>) {
            fun names(of: IrElement, into: HashSet<String>) = of.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { if (declaration !== v) into += declaration.name.asString(); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { into += declaration.name.asString(); super.visitValueParameter(declaration) }
            }, null)
            val name = v.name.asString()
            val inner = HashSet<String>().also { for (st in body) names(st, it) }
            if (name !in inner) return
            val all = HashSet<String>().also { names(owner, it) }
            v.name = Name.identifier(generateSequence(1) { it + 1 }.map { "${name}_$it" }.first { it !in all })
        }

        /**
         * A function of `m.entries`, inlined: [holder] is the variable of its receiver. Its entries are those of the walk, or of a list made before it, so where one of its lambdas may
         * write the map, every read of the value of an entry anywhere in the function is a read of the map.
         */
        private fun overEntries(container: IrContainerExpression, holder: IrVariable) {
            val owner = fn ?: return
            val entries = plain(holder.initializer ?: return) as? IrCall ?: return
            if (entries.symbol.owner.name.asString() != "<get-entries>" || entries.arguments.size != 1) return
            val map = entries.arguments[0] ?: return
            val get = reads(map.type.classOrNull?.owner?.kotlinFqName?.asString() ?: return) ?: return
            val types = typesOf(map.type) ?: return
            val writes = MapWrites(map.type)
            val lambdas = ArrayList<IrInlinedFunctionBlock>()
            val variables = HashSet<IrValueSymbol>()
            // P-833: the receiver and the arguments (`fold(m2.mapValues { (a, b) -> .. }) { .. }`) are evaluated before the walk: an entry in one of them is one of another map
            val hasArguments = container.origin == IrStatementOrigin.INLINE_ARGS_CONTAINER
            val walk = container.statements.drop(container.statements.indexOf(holder) + 1).filterNot { hasArguments && it is IrVariable }
            val scan = object : IrVisitorVoid() {
                private var inLambda = false

                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitContainerExpression(expression: IrContainerExpression) {
                    if (expression !is IrInlinedFunctionBlock || expression.inlinedFunctionFileEntry.name.startsWith("<stdlib>")) return super.visitContainerExpression(expression)
                    if (writes.hasWrite(expression)) lambdas += expression
                    val saved = inLambda
                    inLambda = true
                    super.visitContainerExpression(expression)
                    inLambda = saved
                }
                override fun visitVariable(declaration: IrVariable) {
                    val type = declaration.type as? IrSimpleType
                    // P-764: in a lambda only its parameter and other names of it are entries of this walk, another entry there is one of another map
                    if (type != null && !type.isMarkedNullable() && type.classOrNull?.owner?.kotlinFqName?.asString() == "kotlin.collections.Map.Entry" &&
                        (!inLambda || declaration.initializer?.let { (plain(it) as? IrGetValue)?.symbol in variables } == true)) variables += declaration.symbol
                    super.visitVariable(declaration)
                }
            }
            for (st in walk) st.accept(scan, null)
            if (lambdas.isEmpty()) return
            val objects = if (lambdas.any(writes::writesWalked)) AnonymousObjects.madeIn(walk) else emptySet() // lookups only
            if (objects.isNotEmpty()) arguments.share(container.statements, variables)
            var read = plain(map)
            if (!isStableRead(read)) {
                val t = kit.temp(owner, map)
                entries.arguments[0] = kit.read(t, map)
                container.statements.add(container.statements.indexOf(holder), t)
                read = entries.arguments[0]!!
            } else if (objects.isNotEmpty()) read = original(read)
            fun part(entry: IrValueSymbol, index: Int, at: IrElement): IrExpression {
                val variable = entry.owner as IrVariable
                val getter = variable.type.classOrNull!!.owner.properties.first { it.name.asString() == listOf("key", "value")[index] }.getter!!
                return IrCallImpl(at.startOffset, at.endOffset, types[index], getter.symbol, 0, null, null).also { it.arguments[0] = kit.read(variable, at) }
            }
            val removes = writes.mayRemove(container.statements)
            fun now(entry: IrValueSymbol, at: IrElement, fallback: IrExpression?) = get.read(read.deepCopyWithSymbols(), part(entry, 0, at), fallback, types)
            var last: IrVariable? = null
            val done = HashSet<IrClass>() // lookups only
            val replace = object : IrElementTransformerVoid() {
                fun value(entry: IrValueSymbol, at: IrElement) = now(entry, at, if (!removes) null else last?.let { kit.read(it, at) } ?: part(entry, 1, at))

                override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
                    if (expression !in lambdas) return super.visitContainerExpression(expression)
                    // a lambda that writes and removes itself keeps what it has written
                    val declaration = expression.statements.firstOrNull { it is IrVariable && it.symbol in variables } as? IrVariable
                    val entry = declaration?.symbol
                    val saved = last
                    // P-732: the offsets of the block of a lambda that the stdlib calls are those of the call in the stdlib: the temporary is where the body starts
                    val start = expression.statements.firstOrNull { it !== declaration && it.startOffset >= 0 } ?: expression
                    val kept = entry?.let { e -> writes.beforeRemovals(owner, kit, expression.statements, part(e, 1, start)) { now(e, expression, it) } }
                    if (entry != null) last = kept
                    super.visitContainerExpression(expression)
                    last = saved
                    if (kept != null) expression.statements.add(expression.statements.indexOfFirst { (it as? IrVariable)?.symbol == entry } + 1, kept)
                    return expression
                }

                override fun visitVariable(declaration: IrVariable): IrStatement {
                    val init = declaration.initializer
                    // another name of an entry, and the variable of [beforeRemovals]
                    if (declaration.symbol in variables && init is IrGetValue && init.symbol in variables) return declaration
                    return super.visitVariable(declaration)
                }

                // P-845: the members of an object read the entry of the lambda that makes it
                override fun visitConstructorCall(expression: IrConstructorCall): IrExpression {
                    (expression.symbol.owner.parent as? IrClass)?.takeIf { it in objects && done.add(it) }?.transformChildren(this, null)
                    return super.visitConstructorCall(expression)
                }

                override fun visitCall(expression: IrCall): IrExpression {
                    val part = MapWrites.entryPart(expression, variables)
                    if (part == 0) return super.visitCall(expression)
                    return if (part == 2) value((expression.arguments[0] as IrGetValue).symbol, expression) else expression
                }

                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    if (expression.symbol !in variables) return expression
                    val make = mapEntry ?: return expression
                    return entry(make, expression.type, types, part(expression.symbol, 0, expression), value(expression.symbol, expression), expression)
                }
            }
            val at = container.statements.indexOf(holder)
            for (i in at + 1 until container.statements.size) container.statements[i] = container.statements[i].transform(replace, null) as IrStatement
            if (objects.isNotEmpty()) CapturedTemporaries.settle(owner, container.statements)
        }

        /**
         * The reads in [stale], in [rest] and in the [objects] that it makes, as reads of the map: [current] is the value now, [key] the key of the step; a use of an entry as a whole
         * makes the entry again. [value] is the loop's own variable of a walk over a map, null over entries, whose variables are the element and what a `mapEntry` or one of them initializes.
         */
        private fun rewrite(rest: MutableList<IrStatement>, objects: Set<IrClass>, stale: Set<IrExpression>, value: IrValueSymbol?, key: (IrElement) -> IrExpression, current: (IrElement) -> IrExpression) {
            val replace = object : IrElementTransformerVoid() {
                override fun visitCall(expression: IrCall): IrExpression = if (expression in stale) current(expression) else super.visitCall(expression)
                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    if (expression !in stale) return expression
                    if (expression.symbol == value) return current(expression)
                    val make = mapEntry ?: return expression
                    return entry(make, expression.type, typesOf(expression.type) ?: return expression, key(expression), current(expression), expression)
                }
            }
            for (i in rest.indices) rest[i] = rest[i].transform(replace, null) as IrStatement
            for (c in objects) c.transformChildren(replace, null)
        }

        private fun entry(make: IrSimpleFunctionSymbol, type: IrType, types: List<IrType>, key: IrExpression, value: IrExpression, at: IrElement): IrExpression =
            IrCallImpl(at.startOffset, at.endOffset, type, make, 2, null, null).also { m ->
                m.typeArguments[0] = types[0]
                m.typeArguments[1] = types[1]
                m.arguments[0] = key
                m.arguments[1] = value
            }

        private fun typesOf(map: IrType): List<IrType>? = (map as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }?.takeIf { it.size == 2 }

        private fun plain(e: IrExpression): IrExpression {
            var source = e
            while (source is IrTypeOperatorCall && source.operator == IrTypeOperator.IMPLICIT_CAST) source = source.argument
            return source
        }

        /** The variable of the program that [read] reads through the names that the inliner gives it: an object is not in the function, where [ReturnableBlocks] resolves them. */
        private fun original(read: IrExpression): IrExpression {
            val v = (read as? IrGetValue)?.symbol?.owner as? IrVariable ?: return read
            val source = v.initializer?.takeIf { v.origin != IrDeclarationOrigin.DEFINED }?.let(::plain) ?: return read
            return if (isStableRead(source)) original(source) else read
        }

        /** A read of a `val` or a parameter. */
        private fun isStableRead(e: IrExpression): Boolean = (e as? IrGetValue)?.symbol?.owner.let { it != null && (it !is IrVariable || !it.isVar) }
    }
}
