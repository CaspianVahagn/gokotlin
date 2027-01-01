package gokotlin.backend.lower

import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import gokotlin.backend.codegen.GoImplements
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * P-693: what the `toString`, and what the `equals`, `hashCode` and `compareTo` of the program's classes do besides giving their result, as the bits of [Writes]: they write (or print) something,
 * they may throw, they depend on a `var` of the function around an object. Asked once per program, before [ExpressionToStatementLowering] moves the first statement. [ofText] and [ofComparison]
 * answer for a type: the class itself and everything that it may hide, so `Any` has the bits of every class. In a program without such a member every answer is 0 and nothing changes in its Go.
 *
 * A member may run another one (the generated `toString` of `data class Holder(val v: Any)`, `"<$inner>"`), so the classes are asked again until nothing is added: the bits of a type only grow, and
 * the result does not depend on the order of the files. An open member and a function value that a `toString` calls are followed to every body of the program that may stand behind them ([Callees]).
 *
 * The class of a library header has no bodies: its header records what the library's own compile found ([records], `@GoHeaderEffects`, ADR-0045), also for the private classes that the header does not
 * name. Open: the templates of a library know nothing of the classes of its program, and a class of a header whose hand-written `toString` prints a value of the program is taken not to write.
 */
class MemberEffects private constructor(private val classes: List<IrClass>, private val callees: Callees) {
    /** By the name of a type, for its class and for every class below it. Lookups only. */
    private val text = HashMap<String, Int>()
    private val comparison = HashMap<String, Int>()

    /** Of the pass that asks: first [compute], then [ExpressionToStatementLowering]. */
    internal var answers = CalleeAnswers()
        private set

    val isEmpty: Boolean get() = text.isEmpty() && comparison.isEmpty()

    /** What making the text of a value of type [t] may do. */
    fun ofText(t: IrType): Int = of(t, text, emptySet())

    /** What comparing, hashing or ordering values of type [t] may do. */
    fun ofComparison(t: IrType): Int = of(t, comparison, emptySet())

    private fun of(t: IrType, bits: Map<String, Int>, seen: Set<IrTypeParameterSymbol>): Int {
        if (bits.isEmpty()) return 0
        val simple = t as? IrSimpleType ?: return bits[ANY] ?: 0
        val c = simple.classOrNull?.owner
        if (c == null) { // a type parameter: a value is of every bound
            val p = simple.classifier as? IrTypeParameterSymbol ?: return bits[ANY] ?: 0
            if (p in seen) return 0
            return p.owner.superTypes.fold(bits[ANY] ?: 0) { b, s -> b and of(s, bits, seen + p) }
        }
        val result = TypeMapper.isResult(t) || TypeMapper.isChannelResult(t)
        // P-861, P-867: a Result has the members of its value or of its exception, a ChannelResult those of its value or of the exception that its channel was closed with
        val own = bits[if (result) "kotlin.Throwable" else c.kotlinFqName.asString()] ?: 0
        // a list has the members of its elements; a class of the program says itself what it prints, one of a header does not
        if (!result && !inLibraryPackage(c) && !HeaderDeclarations.inHeader(c)) return own
        if (gokotlin.backend.codegen.FuncTypes.isFunctionType(t)) return own
        return simple.arguments.fold(own) { b, a -> b or ((a as? IrTypeProjection)?.type?.let { of(it, bits, seen) } ?: bits[ANY] ?: 0) }
    }

    /** The bits of the own members of each class of the program and of the library headers. */
    private val ownText = LinkedHashMap<IrClass, Int>()
    private val ownComparison = LinkedHashMap<IrClass, Int>()

    private fun compute(recorded: Collection<String>) {
        for (r in recorded) r.indexOf('=').takeIf { it > 0 }?.let { i -> // `text.writes=lib.Loud`
            val bit = BITS.firstOrNull { (name, _) -> name == r.substring(0, i).substringAfter('.') }?.second ?: return@let
            val to = if (r.startsWith("$TEXT.")) text else comparison
            to[r.substring(i + 1)] = (to[r.substring(i + 1)] ?: 0) or bit
        }
        val members = classes.map { c -> Triple(c, textFunction(c), COMPARING.mapNotNull { (name, parameters) -> function(c, name, parameters) }) }
        do {
            var grown = false
            for ((c, toString, comparing) in members) {
                if (toString != null && add(c, ownText, text, ofMember(c, toString, ::ofText))) grown = true
                for (f in comparing) if (add(c, ownComparison, comparison, ofMember(c, f, ::ofComparison))) grown = true
            }
        } while (grown) // ends: every round but the last sets a bit of a class, and there are three for each
        answers = CalleeAnswers(lazyOf(this))
    }

    /** What [f] does as a member of [c]. The generated one of a data class does what those of its properties do. */
    private fun ofMember(c: IrClass, f: IrSimpleFunction, ofValue: (IrType) -> Int): Int = when {
        f.origin in TextChange.GENERATED -> c.primaryConstructor?.parameters.orEmpty().fold(0) { b, p -> b or ofValue(p.type) }
        f.body == null -> 0
        else -> Writes(unknown = false, this, Writes.WRITES or Writes.FAILS or Writes.LOCALS, prints = true, callees).inFunction(f)
    }

    private fun add(c: IrClass, own: MutableMap<IrClass, Int>, all: MutableMap<String, Int>, bits: Int): Boolean {
        val old = own[c] ?: 0
        if (old or bits == old) return false
        own[c] = old or bits
        for (fq in names(c)) all[fq] = (all[fq] ?: 0) or bits
        return true
    }

    private fun names(c: IrClass, kept: (IrClass) -> Boolean = { true }): List<String> = (listOf(c) + c.getAllSuperclasses()).filter(kept).map { it.kotlinFqName.asString() }

    /** Everything that is known, as `text.writes=pkg.Type`, sorted: what a compile of another selection of `@file:GoBuild` files needs ([gokotlin.backend.VariantDemand]). */
    fun records(): List<String> = records(text, comparison)

    /**
     * What the header of the library file [file] records (`@GoHeaderEffects`): the bits of the members of its classes, each for the class and its supertypes, but for no type that the headers do not
     * have ([kept] is asked for the classes of the library). Sorted; empty for a file without such a member.
     */
    fun records(file: IrFile, kept: (IrClass) -> Boolean): List<String> {
        val inLibrary = classes.toHashSet()
        fun of(own: Map<IrClass, Int>): Map<String, Int> {
            val out = HashMap<String, Int>()
            for ((c, bits) in own) if (c.fileOrNull === file) for (fq in names(c) { it !in inLibrary || kept(it) }) out[fq] = (out[fq] ?: 0) or bits
            return out
        }
        return records(of(ownText), of(ownComparison))
    }

    private fun records(text: Map<String, Int>, comparison: Map<String, Int>): List<String> = listOf(TEXT to text, COMPARISON to comparison).flatMap { (member, bits) ->
        BITS.flatMap { (name, bit) -> bits.keys.filter { bits.getValue(it) and bit != 0 }.sorted().map { "$member.$name=$it" } }
    }

    /**
     * The bodies of the program behind a call whose function is not certain, for the members that [MemberEffects] asks about: collected when the first one calls such a function.
     */
    class Callees(private val files: List<IrFile>, private val classes: List<IrClass>) {
        /** By an open or abstract member (or accessor): the functions with a body that override it, directly or not. Lookups only. */
        private val overriding: Map<IrSimpleFunctionSymbol, List<IrSimpleFunction>> by lazy(LazyThreadSafetyMode.NONE) {
            val out = HashMap<IrSimpleFunctionSymbol, MutableList<IrSimpleFunction>>()
            for (c in classes) for (f in c.functions + c.declarations.filterIsInstance<IrProperty>().flatMap { listOfNotNull(it.getter, it.setter) }) {
                val real = (if (f.isFakeOverride) f.resolveFakeOverride() else f)?.takeIf { it.body != null } ?: continue
                val seen = HashSet<IrSimpleFunctionSymbol>()
                fun up(o: IrSimpleFunctionSymbol) { if (seen.add(o)) { out.getOrPut(o) { ArrayList() } += real; o.owner.overriddenSymbols.forEach(::up) } }
                up(f.symbol)
            }
            out
        }

        /** The function values that the program makes: lambdas and references. */
        private val values: List<IrFunction> by lazy(LazyThreadSafetyMode.NONE) {
            val out = ArrayList<IrFunction>()
            for (file in files) file.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitFunctionExpression(expression: IrFunctionExpression) { out += expression.function; super.visitFunctionExpression(expression) }
                override fun visitFunctionReference(expression: IrFunctionReference) { out += expression.symbol.owner; super.visitFunctionReference(expression) }
            }, null)
            out
        }

        fun of(f: IrSimpleFunction): List<IrSimpleFunction> = overriding[f.symbol].orEmpty().distinct()

        /** Those with [arity] parameters whose result can be a [type]. */
        fun values(arity: Int, type: IrType): List<IrFunction> = values.filter { it.parameters.size == arity && mayBe(it.returnType, type) }

        private fun mayBe(a: IrType, b: IrType): Boolean {
            val ca = a.classOrNull?.owner ?: return true
            val cb = b.classOrNull?.owner ?: return true
            return ca == cb || ca.modality != Modality.FINAL || cb.modality != Modality.FINAL
        }
    }

    companion object {
        private const val ANY = "kotlin.Any"
        private const val TEXT = "text"
        private const val COMPARISON = "compare"
        private val BITS = listOf("writes" to Writes.WRITES, "fails" to Writes.FAILS, "locals" to Writes.LOCALS)
        /** With the number of parameters, the receiver included. */
        private val COMPARING = listOf("equals" to 2, "hashCode" to 1, "compareTo" to 2)

        /** Of a program that has none. */
        val NONE = MemberEffects(emptyList(), Callees(emptyList(), emptyList()))

        /** Those of the classes of [module]; [others]: the [records] of the other selections of the program. */
        fun of(module: IrModuleFragment, others: Collection<String>): MemberEffects {
            val files = module.files.filter { f -> !isLibraryPackage(f.packageFqName.asString()) }
            val classes = ArrayList<IrClass>()
            fun visit(d: IrDeclaration) {
                if (d is IrClass) { classes += d; d.declarations.forEach(::visit) } else if (d is IrEnumEntry) d.correspondingClass?.let(::visit)
            }
            for (f in files) f.declarations.forEach(::visit)
            return MemberEffects(classes, Callees(files, classes)).also { it.compute(others + files.flatMap(HeaderDeclarations::effects)) }
        }

        /** The member [name] of [c] that runs, when it is one of the program. */
        private fun function(c: IrClass, name: String, parameters: Int): IrSimpleFunction? =
            c.functions.firstOrNull { it.name.asString() == name && it.parameters.size == parameters }?.let { if (it.isFakeOverride) it.resolveFakeOverride() else it }?.takeIf { !inLibraryPackage(it) }

        /** The function of the program that makes the text of a [c]: its `toString`, the `message` of an exception without one, or [goText]. */
        private fun textFunction(c: IrClass): IrSimpleFunction? = function(c, "toString", 1)
            ?: (c.declarations.firstOrNull { it is IrProperty && it.name.asString() == "message" } as? IrProperty)?.getter?.let { if (it.isFakeOverride) it.resolveFakeOverride() else it }
                ?.takeIf { g -> !inLibraryPackage(g) && c.getAllSuperclasses().any { it.kotlinFqName.asString() == "kotlin.Throwable" } }
            ?: goText(c)

        /** The `string()` of a class of the program without a `toString` that implements a Go interface with `String() string` (`fmt.Stringer`): Go makes the text of the object with it. */
        fun goText(c: IrClass): IrSimpleFunction? = c.takeIf { function(c, "toString", 1) == null }?.functions?.firstOrNull { f ->
            f.name.asString() == "string" && f.parameters.size == 1 && GoImplements.stubMethod(f)?.name == "String"
        }?.let { if (it.isFakeOverride) it.resolveFakeOverride() else it }?.takeIf { GoStub.ofFunction(it) == null }
    }
}
