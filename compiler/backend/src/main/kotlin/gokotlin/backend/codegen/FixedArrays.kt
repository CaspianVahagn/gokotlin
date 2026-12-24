package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.GoktOrigins
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-380 (ADR-0056): the `val` lookup tables of constant size that are a Go array (`[256]bool`) instead of a slice, and how each read of one is written.
 *
 * A property qualifies when (ADR-0056 section 1) it is a `val` with a backing field and the default getter, `private` or `internal`, top level, in an
 * `object` / non-lazy `companion object` or a member of a class whose accessors are no methods ([GoNameRules.hasAccessorMethods]: not of an interface,
 * an enum, a value class, not open or overriding, not an `internal` property of an open class), its type is a non-null `XArray` or an `Array<E>` of an `E`
 * that is no type parameter, and its value is made by `XArray(N)`, `arrayOfNulls<E>(N)` or `Array(N) { }` / `XArray(N) { }` (the inlined `newArray`),
 * optionally followed by `.also { }` / `.apply { }`, with a constant `N` of at most [LIMIT] elements. The decision reads only the declaration (its initialiser,
 * after the lowerings), so every file of the module, the tests included, sees the same Go type.
 *
 * The lowered initialiser has one of these shapes, anything else keeps the slice:
 * - the factory call itself: the Go zero value (`var t [256]bool`; in a constructor the store is dropped, the struct is allocated zeroed);
 * - a top-level (or companion) initialiser function `func() [N]T { var _t1 [N]T; ...; return _t1 }()` ([GoktOrigins.INIT_FUNC]) whose temporary `_t1` is
 *   declared by the factory call and only indexed, measured, iterated and returned at the end;
 * - in a constructor, the same temporary, stored into the field as the constructor's statement (`p.t = _t1`).
 * The temporary is a local Go array whose value is copied once into the declaration: a use that could keep a reference to it (an argument, a capture,
 * a store elsewhere, another local) would see a different array afterwards, so such a use makes the declaration a slice.
 *
 * Every read of a qualifying declaration is the array where the array is meant: the receiver of `get` / `set` / `size` (`t[i]`, `len(t)`, a Go constant),
 * the returned temporary, the stored temporary ([isRaw]). Everywhere else it is `t[:]`, a slice over the same memory, so the Go from there on is the Go of a
 * slice as before. A compiler temporary that holds such a read and is only indexed (`trig[i] += 1`, the receiver of an inlined function) is a pointer to the
 * array (`_t1 := &p.trig`, [alias]).
 *
 * A constant index outside the array is reported here (Go rejects it, Kotlin would throw at run time). Lookups by identity only; the reports follow the order
 * of the files and of the IR.
 */
class FixedArrays private constructor() {
    /** The array of a declaration: [size] elements of the Kotlin array type [type] (the element type of its Go slice), declared by the property [name]. */
    class Table(val size: Int, val type: IrType, val name: String)

    private val fields = IdentityHashMap<IrField, Table>()
    private val temps = IdentityHashMap<IrVariable, Table>()
    private val aliases = IdentityHashMap<IrVariable, Table>()
    private val initFunctions = IdentityHashMap<IrFunction, Table>()
    private val zeroValues: MutableSet<IrExpression> = Collections.newSetFromMap(IdentityHashMap())
    private val raw: MutableSet<IrExpression> = Collections.newSetFromMap(IdentityHashMap())

    /** The table of the backing field [f], or null when it is a slice. */
    fun field(f: IrField): Table? = fields[f]

    /** The table that [e] reads: a read of a qualifying field (through its getter or directly), of an initialiser's temporary or of a pointer temporary. */
    fun read(e: IrExpression): Table? = when (e) {
        is IrGetField -> fields[e.symbol.owner]
        is IrGetValue -> (e.symbol.owner as? IrVariable)?.let { temps[it] ?: aliases[it] }
        is IrCall -> getterField(e)?.let { fields[it] }
        else -> null
    }

    /** True when the read [e] is written as the array itself (`t`), not as the slice over it (`t[:]`). */
    fun isRaw(e: IrExpression): Boolean = e in raw

    /** True when [e], the initialiser of a qualifying declaration or temporary, is the Go zero value of the array (no Go code). */
    fun isZeroValue(e: IrExpression): Boolean = e in zeroValues

    /** The table of the declaration [d] whose Go type is the array: a backing field, an initialiser's temporary, the function of a top-level initialiser. */
    fun declared(d: IrDeclaration): Table? = when (d) {
        is IrField -> fields[d]
        is IrVariable -> temps[d]
        is IrFunction -> initFunctions[d]
        else -> null
    }

    /** The table of a compiler temporary that holds a pointer to the array (`_t1 := &p.trig`). */
    fun alias(v: IrVariable): Table? = aliases[v]

    companion object {
        /** ADR-0056 Q-b: at most this many elements, so that a class with a table does not grow by much more than a few KiB per instance by accident. */
        const val LIMIT = 4096

        private val PRIMITIVE_ARRAYS = setOf(
            "kotlin.BooleanArray", "kotlin.CharArray", "kotlin.ByteArray", "kotlin.ShortArray", "kotlin.IntArray", "kotlin.LongArray", "kotlin.FloatArray", "kotlin.DoubleArray",
        )

        /**
         * The tables of [files] (all files of the module, tests included); [lazyCompanion] tells a companion whose properties are read through accessors (P-09).
         * P-198c (ADR-0045 B'): [headerTables] are the backing fields of library header properties that the library's compile made a table (the header role
         * `array=<n>`): the program declares none of them, its reads (through an inlined body of the library) are written as for a table of its own.
         */
        fun scan(files: List<IrFile>, lazyCompanion: (IrClass) -> Boolean, diagnostics: GoktDiagnostics, headerTables: Map<IrField, Int> = emptyMap()): FixedArrays {
            val r = FixedArrays()
            for ((field, n) in headerTables) r.fields[field] = Table(n, field.type, field.name.asString())
            val uses = Uses()
            for (f in files) uses.collect(f)
            val properties = ArrayList<IrProperty>()
            for (f in files) f.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitProperty(declaration: IrProperty) { properties += declaration; super.visitProperty(declaration) }
            })
            for (p in properties) r.decide(p, uses, lazyCompanion)
            for (v in uses.variables) r.decideAlias(v, uses)
            r.markReads(uses, diagnostics)
            return r
        }

        /** The backing field that the call [c] of a default getter reads. */
        private fun getterField(c: IrCall): IrField? {
            val callee = c.symbol.owner
            if (callee.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) return null
            val p = callee.correspondingPropertySymbol?.owner ?: return null
            return if (p.getter === callee) p.backingField else null
        }

        /** `get`, `set` or `size` for such a call of an array class, else null. */
        private fun arrayOp(c: IrCall): String? = (Builtins.classify(c.symbol.owner, c.arguments.size) as? CalleeKind.ArrayOp)?.op

        /**
         * The value of the `Int` expression [e] where Go has a constant expression too: a literal, a `const val`, `'c'.code`, the size of a table and the
         * arithmetic of those; null for anything else (or a result Go would not compute the same way, such as an overflow).
         */
        internal fun constant(e: IrExpression, size: (IrExpression) -> Int?): Long? {
            when (e) {
                is IrConst -> return when (val v = e.value) {
                    is Int -> v.toLong()
                    is Long -> v.takeIf { TypeMapper.fqName(e.type) == "kotlin.Int" }
                    is Short -> v.toLong()
                    is Byte -> v.toLong()
                    else -> null
                }
                // P-479: a constant negative index that was bound to a local before this stays an error of the table
                is IrGetValue -> return (e.symbol.owner as? IrVariable)?.takeIf { !it.isVar && it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }?.initializer?.let { constant(it, size) }
                is IrCall -> {}
                else -> return null
            }
            val c = e
            val callee = c.symbol.owner
            if (arrayOp(c) == "size") return c.arguments[0]?.let(size)?.toLong()
            val property = callee.correspondingPropertySymbol?.owner
            if (property != null && property.isConst && property.getter === callee) {
                val init = property.backingField?.initializer?.expression as? IrConst ?: return null
                return constant(init, size)
            }
            val owner = (callee.parent as? IrClass)?.kotlinFqName?.asString()
            val name = callee.name.asString()
            if (owner == "kotlin.Char" && name == "<get-code>") return ((c.arguments[0] as? IrConst)?.value as? Char)?.code?.toLong()
            if (owner != "kotlin.Int") return null
            val a = constant(c.arguments[0] ?: return null, size) ?: return null
            if (c.arguments.size == 1) return when (name) { "unaryMinus" -> Math.negateExact(a); "unaryPlus" -> a; "inv" -> a.inv(); else -> null }
            val b = constant(c.arguments[1] ?: return null, size) ?: return null
            return try {
                when (name) {
                    "plus" -> Math.addExact(a, b)
                    "minus" -> Math.subtractExact(a, b)
                    "times" -> Math.multiplyExact(a, b)
                    "div" -> if (b == 0L) null else a / b
                    "rem" -> if (b == 0L) null else a % b
                    "and" -> a and b
                    "or" -> a or b
                    "xor" -> a xor b
                    "shl" -> if (b in 0..30 && a in 0..Int.MAX_VALUE) Math.multiplyExact(a, 1L shl b.toInt()) else null
                    "shr" -> if (b in 0..62) a shr b.toInt() else null
                    else -> null
                }
            } catch (_: ArithmeticException) {
                null
            }
        }

        /** The same Kotlin type: classifier, nullability and type arguments. */
        private fun sameType(a: IrType, b: IrType): Boolean {
            if (a !is IrSimpleType || b !is IrSimpleType) return false
            if (a.classifier != b.classifier || a.isMarkedNullable() != b.isMarkedNullable() || a.arguments.size != b.arguments.size) return false
            return a.arguments.indices.all { i ->
                val x = a.arguments[i]
                val y = b.arguments[i]
                when {
                    x is IrStarProjection || y is IrStarProjection -> x is IrStarProjection && y is IrStarProjection
                    x is IrTypeProjection && y is IrTypeProjection -> x.variance == y.variance && sameType(x.type, y.type)
                    else -> false
                }
            }
        }
    }

    /** What a read of a local is part of: the receiver of `get` / `set` / `size`, the returned or stored value, the collection of a `range` loop. */
    private enum class Ctx { RECEIVER, RETURN, STORE, RANGE }

    private class Use(val read: IrGetValue, val fn: IrFunction?, val ctx: Ctx?)

    /** The reads and stores of the module that the decisions need, collected once. */
    private class Uses {
        val variables = ArrayList<IrVariable>()
        val declaredIn = IdentityHashMap<IrVariable, IrFunction?>()
        val reads = IdentityHashMap<IrVariable, MutableList<Use>>()
        val assigned: MutableSet<IrVariable> = Collections.newSetFromMap(IdentityHashMap())
        val stores = IdentityHashMap<IrField, MutableList<Pair<IrSetField, IrFunction?>>>()
        val returns = IdentityHashMap<IrFunction, Int>()
        val contexts = IdentityHashMap<IrExpression, Ctx>()
        /** The array calls (`get`, `set`, `size`) with the file they are in, in IR order. */
        val arrayCalls = ArrayList<Pair<IrCall, IrFile>>()
        /** The returns and stores of a local's read, with the function they leave or the field they store into. */
        val returnTargets = IdentityHashMap<IrExpression, IrFunction>()
        val storeTargets = IdentityHashMap<IrExpression, IrField>()

        fun collect(file: IrFile) {
            val fns = ArrayList<IrFunction>()
            file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitFunction(declaration: IrFunction) {
                    fns += declaration
                    try { super.visitFunction(declaration) } finally { fns.removeAt(fns.size - 1) }
                }
                override fun visitVariable(declaration: IrVariable) {
                    variables += declaration
                    declaredIn[declaration] = fns.lastOrNull()
                    super.visitVariable(declaration)
                }
                override fun visitCall(expression: IrCall) {
                    if (arrayOp(expression) != null) {
                        arrayCalls += expression to file
                        expression.arguments[0]?.let { contexts[it] = Ctx.RECEIVER }
                    }
                    super.visitCall(expression)
                }
                override fun visitReturn(expression: IrReturn) {
                    (expression.returnTargetSymbol.owner as? IrFunction)?.let { t ->
                        returns[t] = (returns[t] ?: 0) + 1
                        contexts[expression.value] = Ctx.RETURN
                        returnTargets[expression.value] = t
                    }
                    super.visitReturn(expression)
                }
                override fun visitSetField(expression: IrSetField) {
                    stores.getOrPut(expression.symbol.owner) { ArrayList() } += expression to fns.lastOrNull()
                    contexts[expression.value] = Ctx.STORE
                    storeTargets[expression.value] = expression.symbol.owner
                    super.visitSetField(expression)
                }
                override fun visitSetValue(expression: IrSetValue) {
                    (expression.symbol.owner as? IrVariable)?.let { assigned += it }
                    super.visitSetValue(expression)
                }
                override fun visitWhileLoop(loop: IrWhileLoop) {
                    if (loop.origin == GoktOrigins.RANGE_VALUE || loop.origin == GoktOrigins.RANGE_KEY || loop.origin == GoktOrigins.RANGE_PAIR) contexts[loop.condition] = Ctx.RANGE
                    super.visitWhileLoop(loop)
                }
                override fun visitGetValue(expression: IrGetValue) {
                    (expression.symbol.owner as? IrVariable)?.let { v -> reads.getOrPut(v) { ArrayList() } += Use(expression, fns.lastOrNull(), contexts[expression]) }
                    super.visitGetValue(expression)
                }
            })
        }
    }

    /** The number of elements that [e] makes when it is a factory of the array type [type] with a constant size within [LIMIT], else null. */
    private fun factorySize(e: IrExpression?, type: IrType): Int? {
        val size = when {
            e is IrConstructorCall && TypeMapper.fqName(e.type) in PRIMITIVE_ARRAYS && e.arguments.size == 1 -> e.arguments[0]
            e is IrCall && (e.symbol.owner.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" && e.symbol.owner.name.asString().let { it == "arrayOfNulls" || it == "newArray" } &&
                e.arguments.size == 1 -> e.arguments[0]
            else -> null
        } ?: return null
        if (!sameType(e!!.type, type)) return null
        val n = constant(size) { null } ?: return null
        return if (n in 0..LIMIT.toLong()) n.toInt() else null
    }

    /** ADR-0056 section 1 for the property [p]; records its field (and temporary or initialiser function) when it qualifies. */
    private fun decide(p: IrProperty, uses: Uses, lazyCompanion: (IrClass) -> Boolean) {
        val field = p.backingField ?: return
        if (p.isVar || p.isConst || p.isLateinit || p.isDelegated || p.isExpect || p.isFakeOverride || p.setter != null) return
        if (p.visibility != DescriptorVisibilities.PRIVATE && p.visibility != DescriptorVisibilities.INTERNAL) return
        if (p.getter?.let { it.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || it.overriddenSymbols.isNotEmpty() } == true) return
        if (p.modality != Modality.FINAL || GoNameRules.hasAccessorMethods(p)) return
        val type = field.type as? IrSimpleType ?: return
        if (type.isMarkedNullable()) return
        val fq = type.classFqName?.asString() ?: return
        if (fq != "kotlin.Array" && fq !in PRIMITIVE_ARRAYS) return
        if (fq == "kotlin.Array") {
            val elem = (type.arguments.singleOrNull() as? IrTypeProjection)?.type ?: return
            if (TypeMapper.isTypeParam(elem)) return
        }
        val name = p.name.asString()
        when (val owner = p.parent) {
            is IrFile -> packageLevel(field, type, name, uses)
            is IrClass -> when {
                owner.isCompanion -> if (!lazyCompanion(owner)) packageLevel(field, type, name, uses)
                owner.isValue || owner.isExpect -> {}
                owner.kind == ClassKind.CLASS || owner.kind == ClassKind.OBJECT -> member(owner, field, type, name, uses)
                else -> {}
            }
            else -> {}
        }
    }

    /** A package variable: the zero value, or the function that fills its temporary and returns it. */
    private fun packageLevel(field: IrField, type: IrType, name: String, uses: Uses) {
        if (uses.stores[field].orEmpty().isNotEmpty()) return // a store outside the initialiser (a lowering's): keep the slice
        val init = field.initializer?.expression ?: return
        factorySize(init, type)?.let { n ->
            fields[field] = Table(n, type, name)
            zeroValues += init
            return
        }
        val block = init as? IrBlock ?: return
        if (block.origin != GoktOrigins.INIT_FUNC) return
        val fn = block.statements.singleOrNull() as? IrSimpleFunction ?: return
        val body = fn.body as? IrBlockBody ?: return
        val ret = body.statements.lastOrNull() as? IrReturn ?: return
        if (ret.returnTargetSymbol.owner !== fn || uses.returns[fn] != 1) return
        val temp = (ret.value as? IrGetValue)?.symbol?.owner as? IrVariable ?: return
        if (body.statements.none { it === temp }) return
        val n = tempSize(temp, type, fn, uses) { u -> u.ctx == Ctx.RETURN && uses.returnTargets[u.read] === fn } ?: return
        val table = Table(n, type, name)
        fields[field] = table
        temps[temp] = table
        initFunctions[fn] = table
        temp.initializer?.let { zeroValues += it }
        raw += ret.value
    }

    /** A member of a class or object: every store of the field is a statement of a constructor of [owner], of the zero value or of a temporary of it. */
    private fun member(owner: IrClass, field: IrField, type: IrType, name: String, uses: Uses) {
        if (field.initializer != null) return
        val stores = uses.stores[field].orEmpty()
        if (stores.isEmpty()) return
        var size: Int? = null
        val zero = ArrayList<IrExpression>()
        val tempsOf = ArrayList<IrVariable>()
        for ((store, fn) in stores) {
            val ctor = fn as? IrConstructor ?: return
            if (ctor.parent !== owner) return
            val body = ctor.body as? IrBlockBody ?: return
            if (body.statements.none { it === store }) return
            if ((store.receiver as? IrGetValue)?.symbol !== owner.thisReceiver?.symbol) return
            val n = factorySize(store.value, type)?.also { zero += store.value } ?: run {
                val temp = (store.value as? IrGetValue)?.symbol?.owner as? IrVariable ?: return
                if (body.statements.none { it === temp }) return
                tempSize(temp, type, ctor, uses) { u -> u.ctx == Ctx.STORE && uses.storeTargets[u.read] === field }?.also { tempsOf += temp } ?: return
            }
            if (size != null && size != n) return
            size = n
        }
        val table = Table(size ?: return, type, name)
        fields[field] = table
        zeroValues += zero
        for (t in tempsOf) {
            temps[t] = table
            t.initializer?.let { zeroValues += it }
            for (u in uses.reads[t].orEmpty()) if (u.ctx == Ctx.STORE) raw += u.read
        }
    }

    /**
     * The size of the temporary [temp] of the function [fn] when it is a `val` made by a factory of [type] whose every read is in [fn] itself (no lambda or local
     * function) and is the receiver of `get` / `set` / `size`, the collection of a `range` loop, or the one [final] read (the returned or stored value).
     */
    private fun tempSize(temp: IrVariable, type: IrType, fn: IrFunction, uses: Uses, final: (Use) -> Boolean): Int? {
        if (temp.isVar || temp in uses.assigned || uses.declaredIn[temp] !== fn) return null
        val n = factorySize(temp.initializer, type) ?: return null
        var finals = 0
        for (u in uses.reads[temp].orEmpty()) {
            if (u.fn !== fn) return null
            when {
                u.ctx == Ctx.RECEIVER || u.ctx == Ctx.RANGE -> {}
                final(u) -> finals++
                else -> return null
            }
        }
        return if (finals == 1) n else null
    }

    /**
     * A compiler temporary that holds the read of a table, is never assigned (the expression lowering declares some as `var`: `rejectable[c] = l.all { }`) and is
     * only the receiver of `get` / `set` / `size`: a pointer to the array.
     */
    private fun decideAlias(v: IrVariable, uses: Uses) {
        if (v in uses.assigned) return
        if (v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) return
        val init = v.initializer ?: return
        val table = when (init) {
            is IrGetField -> fields[init.symbol.owner]
            is IrCall -> getterField(init)?.let { fields[it] }
            else -> null
        } ?: return
        val reads = uses.reads[v].orEmpty()
        val fn = uses.declaredIn[v]
        if (reads.isEmpty() || reads.any { it.ctx != Ctx.RECEIVER || it.fn !== fn }) return
        aliases[v] = table
        raw += init
    }

    /** The receivers of `get` / `set` / `size` that read a table are the array; a constant index outside it is an error. */
    private fun markReads(uses: Uses, diagnostics: GoktDiagnostics) {
        for ((c, file) in uses.arrayCalls) {
            val recv = c.arguments[0] ?: continue
            val table = read(recv) ?: continue
            raw += recv
            if (arrayOp(c) == "size") continue
            val index = c.arguments.getOrNull(1) ?: continue
            val i = constant(index) { e -> read(e)?.size } ?: continue
            if (i in 0 until table.size) continue
            val entry = file.fileEntry
            val at = if (index.startOffset >= 0) index else c
            diagnostics.report(
                GoktDiagnostic(
                    entry.name, entry.getLineNumber(at.startOffset) + 1, entry.getColumnNumber(at.startOffset) + 1,
                    "index $i is outside the fixed-size array '${table.name}' (${table.size} elements, a Go array: ADR-0056); Kotlin would throw at run time, Go rejects the constant index",
                ),
            )
        }
    }
}
