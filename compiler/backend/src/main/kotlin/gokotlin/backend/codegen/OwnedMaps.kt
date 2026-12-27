package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrLoop
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import java.util.IdentityHashMap

/**
 * P-764: the reads of a local map of mutable lists where a copy cannot be told from Kotlin's view of the same map. A `MutableMap<K, MutableList<V>>` is a
 * `Map<K, List<V>>` in Kotlin, one object with two types; in Go `map[K]*[]V` and `map[K][]V` are two types, so the value that goes there is a new map
 * (`rt.MapOfLists(m)`), which would not see a later change. Like [MutableLists] this looks at the lowered IR of a declaration, where the stdlib's inline functions
 * (`getOrPut`, `apply`, `buildMap`, `groupByTo`) are plain statements over locals:
 *
 * ```kotlin
 * val m = mutableMapOf<K, MutableList<V>>()
 * for (x in xs) m.getOrPut(key(x)) { mutableListOf() }.add(x)
 * return m
 * ```
 *
 * The locals that hold the map, one of its lists, its `values` ... are one *group* (`val l = m[k]`, `for (l in m.values)`, `m[k] = l`). The group is *closed* when
 * - every value stored into one of its variables, or into the map, is a new collection, null, or a part of the group itself, and
 * - every read of its variables is the receiver of an intrinsic, is only looked at (`println(m)`, `m == n`), goes to another variable of the group, gives a
 *   `MutableList` as a `List` (a snapshot already, Q198), or is one of the conversions asked for here; none is in a lambda, a local function or an object.
 *
 * So nothing outside the locals can reach the map. The conversion itself is then right when nothing changes the map after it: it is the value of a `return` (and no
 * `finally` around it touches the group), or no read of the group that follows in the code may change anything, and no loop around it began after the group was made.
 * Anything that is not known is not closed: the caller reports it.
 *
 * [converts] tells whether a value of the first type is converted to the second by such a copy, [argumentType] the type that a call wants for its argument.
 */
class OwnedMaps(file: IrFile, private val converts: (IrType, IrType) -> Boolean, private val argumentType: (IrFunctionAccessExpression, Int) -> IrType?) {
    private val copies = java.util.Collections.newSetFromMap(IdentityHashMap<IrGetValue, Boolean>())

    /** True when the copy made of the map that [e] reads is as good as the view. */
    fun isCopy(e: IrGetValue): Boolean = e in copies

    init {
        file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrFunction || element is IrField) Analysis(element).run() else element.acceptChildren(this, null)
            }
        }, null)
    }

    private class Use(val index: Int, val changes: Boolean, val variable: IrVariable)
    private class Site(val index: Int, val read: IrGetValue, val variable: IrVariable)

    private inner class Analysis(private val root: IrElement) {
        private val parents = IdentityHashMap<IrElement, IrElement>()
        private val variables = ArrayList<IrVariable>()
        private val reads = ArrayList<IrGetValue>()
        private val writes = ArrayList<IrSetValue>()

        /** The variables of a `for` loop, whose values come from the condition of the loop. */
        private val loopVariables = java.util.Collections.newSetFromMap(IdentityHashMap<IrVariable, Boolean>())
        private val walked = java.util.Collections.newSetFromMap(IdentityHashMap<IrVariable, Boolean>())
        private val group = IdentityHashMap<IrVariable, IrVariable>()
        private val open = java.util.Collections.newSetFromMap(IdentityHashMap<IrVariable, Boolean>())
        private val uses = ArrayList<Use>()
        private val sites = ArrayList<Site>()

        fun run() {
            collect(root)
            if (variables.none { it.type.let { t -> TypeMapper.isMap(t.makeNotNull()) } }) return
            for (v in variables) group[v] = v
            for (v in variables) v.initializer?.let { if (!owned(it)) open += v }
            for (w in writes) (w.symbol.owner as? IrVariable)?.let { v -> if (v in group && (!owned(w.value) || functionOf(w) !== functionOf(v))) open += v }
            for ((i, r) in reads.withIndex()) use(r, r.symbol.owner as IrVariable, i)
            for (v in loopVariables) if (v in group && v !in walked) open += v
            val closed = { v: IrVariable -> open.none { find(it) === find(v) } }
            for (s in sites) if (closed(s.variable) && unchangedAfter(s)) copies += s.read
        }

        private fun collect(e: IrElement) {
            e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    parents[element] = parent
                    if (element is IrVariable && holds(element.type)) variables += element
                    if (element is IrGetValue && (element.symbol.owner as? IrVariable)?.let { holds(it.type) } == true) reads += element
                    if (element is IrSetValue && holds(element.symbol.owner.type)) writes += element
                    if (element is IrWhileLoop) loopVariables += rangeVariables(element)
                    val outer = parent
                    parent = element
                    element.acceptChildren(this, null)
                    parent = outer
                }

                private var parent: IrElement = e
            }, null)
        }

        private fun rangeVariables(l: IrWhileLoop): List<IrVariable> {
            val n = when (l.origin) { GoktOrigins.RANGE_PAIR -> 2; GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY -> 1; else -> return emptyList() }
            return (l.body as? IrContainerExpression)?.statements?.take(n)?.filterIsInstance<IrVariable>().orEmpty()
        }

        private fun find(v: IrVariable): IrVariable {
            var r = v
            while (group[r] !== r) r = group.getValue(r)
            return r
        }

        private fun join(a: IrVariable, b: IrVariable) { group[find(a)] = find(b) }

        private fun functionOf(e: IrElement): IrElement = generateSequence(parents[e]) { parents[it] }.firstOrNull { it is IrFunction || it is IrClass || it === root } ?: root

        /** True when [t] is a mutable collection or something that holds one: a value through which a list of the map can be reached. */
        private fun holds(t: IrType): Boolean {
            if (t !is IrSimpleType) return false
            val fq = t.classFqName?.asString().orEmpty()
            if (fq.startsWith("kotlin.collections.") && fq.removePrefix("kotlin.collections.").let { it.startsWith("Mutable") || it == "ArrayDeque" || it.startsWith("Linked") }) return true
            return t.arguments.any { a -> (a as? IrTypeProjection)?.type?.let(::holds) == true }
        }

        /** The variable of the group that the value [e] is read from: `m`, `m[k]`, `m.values`, the cast of one. */
        private fun variableOf(e: IrExpression?): IrVariable? = when (e) {
            is IrGetValue -> (e.symbol.owner as? IrVariable)?.takeIf { holds(it.type) }
            is IrTypeOperatorCall -> variableOf(e.argument).takeIf { isCast(e) }
            is IrCall -> if (isNotNullCheck(e.symbol.owner) || Builtins.intrinsic(e.symbol.owner) != null && isReceiver(e.symbol.owner.parameters.firstOrNull())) variableOf(e.arguments.firstOrNull()) else null
            else -> null
        }

        private fun isReceiver(p: IrValueParameter?): Boolean = p != null && p.kind != IrParameterKind.Regular && p.kind != IrParameterKind.Context

        private fun isCast(e: IrTypeOperatorCall): Boolean =
            e.operator == IrTypeOperator.IMPLICIT_CAST || e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST || e.operator == IrTypeOperator.IMPLICIT_NOTNULL

        /** True for a new collection that nothing else holds: `mutableListOf(a)`, `mutableMapOf()`, `HashMap()`, `mutableMapOf(k to mutableListOf(a))`. */
        private fun isNew(e: IrExpression?): Boolean {
            if (e is IrTypeOperatorCall) return isCast(e) && isNew(e.argument)
            val c = e as? IrCall ?: return false
            if (MutableLists.isFresh(c)) return true
            val spec = Builtins.intrinsic(c.symbol.owner) ?: return false
            if (spec.isStatement || !spec.target.startsWith("\$R{")) return false
            return c.arguments.all { a -> a == null || a is IrVararg && a.elements.all { it !is IrSpreadElement && isNewPart(it as IrExpression) } }
        }

        private fun isNewPart(e: IrExpression): Boolean = !holds(e.type) || isNew(e) || isWrapper(e) && (e as IrFunctionAccessExpression).arguments.all { it == null || isNewPart(it) }

        /** `a to b`, `Pair(a, b)`, the entry of a map: what it holds is what its arguments are. */
        private fun isWrapper(e: IrElement?): Boolean = when (e) {
            is IrCall -> e.symbol.owner.let { f -> (f.name.asString() == "to" && packageOf(f) == "kotlin") || (f.name.asString() == "mapEntry" && packageOf(f) == "kotlin.collections") }
            is IrFunctionAccessExpression -> TypeMapper.isTuple(e.type)
            else -> false
        }

        private fun packageOf(f: IrFunction): String? = (f.parent as? IrPackageFragment)?.packageFqName?.asString()

        /** True for a value that may be stored in a group: new, null, or read from a variable, which [use] puts into the same group. */
        private fun owned(e: IrExpression): Boolean = !holds(e.type) || e is IrConst || isNew(e) || variableOf(e) != null ||
            isWrapper(e) && (e as IrFunctionAccessExpression).arguments.all { it == null || owned(it) } || e is IrTypeOperatorCall && isCast(e) && owned(e.argument)

        /** Follows the value that [read] gives to where it goes. */
        private fun use(read: IrGetValue, v: IrVariable, index: Int) {
            if (v !in group || functionOf(read) !== functionOf(v)) { if (v in group) open += v; return }
            var e: IrExpression = read
            var changes = false
            fun done(ok: Boolean) { if (!ok) open += v; uses += Use(index, changes, v) }
            while (true) {
                val p = parents[e]
                when {
                    p is IrTypeOperatorCall -> when {
                        isCast(p) && holds(p.type) -> e = p
                        else -> return done(!isCast(p)) // `x is T`, a value that is dropped
                    }
                    p is IrVariable -> return done(into(e, p.type, p, v, read, index))
                    p is IrSetValue -> return done(into(e, p.symbol.owner.type, p.symbol.owner as? IrVariable, v, read, index))
                    p is IrSetField -> return done(p.value === e && given(e, p.symbol.owner.type, v, read, index))
                    p is IrField || p is IrBody && parents[p] is IrField -> return done(given(e, (p as? IrField ?: parents[p] as IrField).type, v, read, index))
                    p is IrReturn -> return done((p.returnTargetSymbol.owner as? IrFunction)?.let { given(e, it.returnType, v, read, index) } == true)
                    p is IrStringConcatenation -> return done(true)
                    p is IrWhileLoop && p.condition === e -> {
                        val vars = rangeVariables(p)
                        for (l in vars) if (l in group) { join(l, v); walked += l }
                        return done(vars.isNotEmpty())
                    }
                    p is IrContainerExpression -> if (p.statements.lastOrNull() === e && holds(p.type)) e = p else return done(p.statements.lastOrNull() !== e || TypeMapper.isUnit(p.type))
                    p is IrBlockBody -> return done(true)
                    p is IrBranch && p.result === e -> (parents[p] as? IrWhen).let { w -> if (w != null && holds(w.type)) e = w else return done(w != null && TypeMapper.isUnit(w.type)) }
                    p is IrVararg -> return done(given(e, p.varargElementType, v, read, index))
                    p is IrFunctionAccessExpression -> {
                        val i = p.arguments.indexOfFirst { it === e }
                        val callee = p.symbol.owner
                        val param = callee.parameters.getOrNull(i) ?: return done(false)
                        // `m[k]!!`
                        if (isNotNullCheck(callee)) { e = p; continue }
                        val wanted = if (looksAt(callee, i)) return done(true) else argumentType(p, i)
                        val kept = wanted != null && sameGoType(e.type, wanted)
                        if (isWrapper(p)) {
                            if (!kept) return done(given(e, wanted ?: return done(false), v, read, index))
                            if (!sameParts(p, v)) return done(false)
                            e = p
                            continue
                        }
                        if (p !is IrCall || Builtins.intrinsic(p.symbol.owner) == null) return done(given(e, wanted ?: return done(false), v, read, index))
                        if (isReceiver(param)) {
                            if (callee.name.asString() !in READS) changes = true
                            // what is put into the map or a list of it belongs to it
                            if (!sameParts(p, v)) return done(false)
                            if (holds(p.type)) e = p else return done(true)
                        } else if (param.type.classifierOrNull is IrTypeParameterSymbol) {
                            // stored in the receiver (`m[k] = l`): one group with it
                            val receiver = if (isReceiver(callee.parameters.firstOrNull())) variableOf(p.arguments[0]) else null
                            if (receiver == null || !kept) return done(given(e, wanted ?: return done(false), v, read, index))
                            join(receiver, v)
                            return done(true)
                        } else return done(plainElements(e.type)) // the elements of a collection argument (`addAll(l)`) are copied, and are no part of the map
                    }
                    else -> return done(false)
                }
            }
        }

        private fun isNotNullCheck(f: IrFunction): Boolean = f.name.asString() == "CHECK_NOT_NULL" && packageOf(f) == "kotlin.internal.ir"

        private fun sameGoType(a: IrType, b: IrType): Boolean = TypeMapper.map(a.makeNotNull()).let { it != null && it == TypeMapper.map(b.makeNotNull()) }

        /** True when every part that the call [c] is given besides the value of [v] may belong to the group of [v]; their variables join it. An argument that is converted is no part. */
        private fun sameParts(c: IrFunctionAccessExpression, v: IrVariable): Boolean {
            for ((i, a) in c.arguments.withIndex()) if (a != null && holds(a.type) && argumentType(c, i)?.let { sameGoType(a.type, it) } != false) {
                if (!owned(a)) return false
                variableOf(a)?.let { join(it, v) }
            }
            return true
        }

        /** The value [e] of [v] stored into the variable [to] of the type [type]: one more name of it, or [given] to it. */
        private fun into(e: IrExpression, type: IrType, to: IrVariable?, v: IrVariable, read: IrGetValue, index: Int): Boolean {
            if (to != null && to in group && sameGoType(e.type, type)) { join(to, v); return true }
            if (to != null && to in group) open += to
            return given(e, type, v, read, index)
        }

        /** The value [e] of [v] goes where a [to] is expected and leaves the group: right for a conversion of the map and for a snapshot of a list. */
        private fun given(e: IrExpression, to: IrType, v: IrVariable, read: IrGetValue, index: Int): Boolean {
            // `return Pair(m, n)`: the literal is made of the parts that its place expects
            if (isWrapper(e) && TypeMapper.isTuple(e.type) && TypeMapper.isTuple(to)) {
                val i = (e as IrFunctionAccessExpression).arguments.indexOfFirst { it != null && isInside(read, it) }
                val part = ((to as IrSimpleType).arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return false
                return given(e.arguments[i]!!, part, v, read, index)
            }
            if (converts(e.type, to)) {
                if (value(e) !== read) return false
                sites += Site(index, read, v)
                return true
            }
            return TypeMapper.isMutableListOrNullable(e.type) && TypeMapper.isSliceViewOrNullable(to) && plainElements(e.type)
        }

        /** True when no type argument of the collection [t] is one through which a list of the map can be reached. */
        private fun plainElements(t: IrType): Boolean = (t as? IrSimpleType)?.arguments?.none { a -> (a as? IrTypeProjection)?.type?.let(::holds) != false } == true

        /** The read that [e] is once the casts and the blocks around it are taken away. */
        private fun value(e: IrExpression): IrExpression = when {
            e is IrTypeOperatorCall && isCast(e) -> value(e.argument)
            e is IrContainerExpression -> (e.statements.lastOrNull() as? IrExpression)?.let(::value) ?: e
            else -> e
        }

        /** `println(m)`, `m == n`, `m.toString()`: the value is read as a whole and not kept. */
        private fun looksAt(callee: IrFunction, i: Int): Boolean {
            val name = callee.name.asString()
            return when (packageOf(callee)) {
                "kotlin.io" -> name == "println" || name == "print"
                "kotlin.internal.ir" -> (callee as? IrSimpleFunction)?.let { Builtins.classify(it, callee.parameters.size) is CalleeKind.Operator } == true
                "kotlin" -> name == "toString" || name == "hashCode"
                else -> callee.parent is IrClass && i <= 1 && (name == "toString" || name == "hashCode" || name == "equals") && Builtins.intrinsic(callee) == null
            }
        }

        /** True when nothing may change the group of the [site] after it. */
        private fun unchangedAfter(site: Site): Boolean {
            val g = find(site.variable)
            val members = variables.filter { find(it) === g }
            val function = functionOf(site.read)
            val chain = generateSequence<IrElement>(site.read) { parents[it] }.takeWhile { it !== function }.toList()
            if (isReturned(site.read, function)) {
                val finals = chain.zipWithNext().mapNotNull { (e, p) -> (p as? IrTry)?.finallyExpression?.takeIf { it !== e } }
                return finals.none { f -> reads.any { r -> (r.symbol.owner as IrVariable).let { it in group && find(it) === g } && isInside(r, f) } }
            }
            // the next turn of a loop around the conversion runs what is before it in the code
            if (chain.any { l -> l is IrLoop && members.any { !isInside(it, l) } }) return false
            return uses.none { it.index > site.index && it.changes && find(it.variable) === g }
        }

        /** True when the value of [e] is the value of a `return` of [function] itself. */
        private fun isReturned(e: IrExpression, function: IrElement): Boolean = when (val p = parents[e]) {
            is IrReturn -> p.returnTargetSymbol.owner === function
            is IrTypeOperatorCall -> isReturned(p, function)
            is IrContainerExpression -> p.statements.lastOrNull() === e && isReturned(p, function)
            else -> false
        }

        private fun isInside(e: IrElement, outer: IrElement): Boolean = generateSequence(e) { parents[it] }.any { it === outer }
    }

    private companion object {
        /** The members and functions that change neither their receiver nor anything reached through it (their result is followed). Any other intrinsic may. */
        val READS: Set<String> = setOf(
            "get", "getOrZero", "getValue", "getOrDefault", "getOrNull", "<get-size>", "isEmpty", "containsKey", "containsValue", "contains", "indexOf", "lastIndexOf",
            "<get-keys>", "<get-values>", "<get-entries>", "<get-key>", "<get-value>", "<get-first>", "<get-second>", "component1", "component2", "<get-lastIndex>", "toString", "hashCode", "equals",
        )
    }
}
