package gokotlin.backend.codegen

import gokotlin.backend.Builtins
import gokotlin.backend.CalleeKind
import gokotlin.backend.ClosedWorld
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.GoktOrigins
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.SourceLayer
import gokotlin.backend.SourceLayers
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.getAllSuperclasses
import org.jetbrains.kotlin.ir.util.isSubclassOf
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import gokotlin.backend.lower.CalleeEffects
import gokotlin.backend.lower.InitialiserFailures
import gokotlin.backend.lower.MemberEffects
import gokotlin.backend.lower.companionRunsAtFirstUse
import gokotlin.backend.lower.companionStartedIn
import gokotlin.backend.lower.inLibraryPackage
import gokotlin.backend.lower.isInertObject
import gokotlin.backend.lower.isUserEquals
import gokotlin.backend.lower.noticedCompanion
import gokotlin.backend.lower.startedSuperclass

/**
 * P-879, P-882: the top-level properties whose value a Go `func init()` sets. `val f: (Int) -> Int = { .. again(it - 1) }` with an `again` that calls `f` is an "initialization cycle" for Go, also
 * when nothing of it runs while `f` is made: what counts are the names in the initialiser and, through them, in the bodies of functions. Go's rule does not look into an `init()`, and a variable
 * without an initialiser depends on nothing:
 *
 * ```go
 * var F func(int) int
 * func init() { F = func(it int) int { .. } }
 * ```
 *
 * Go runs every `init()` after the initialisers of all package variables. So a property whose initialiser may *read* such a variable while it runs is set in an `init()` too ([StartCode]), and so is one
 * that runs code after one of those in its file, as the two may share state. The `init()`s stand beside their variables and run in the order of the file; where the values need another order, or the
 * properties are in several files (Go takes the files by their names), each has a function `initF()` and one `init()` calls them ([isOrdered]).
 *
 * Every other program has none of this: [EMPTY], and its Go is as before. All sets here are for lookups or keep the order of the sources.
 */
internal class StartOrder private constructor(private val groups: List<Group>) {
    /** Properties of one Go package (and one [SourceLayer], so that main code never depends on the tests), in the order in which they get their values. */
    private class Group(val properties: List<IrProperty>, val ordered: Boolean)

    private val byProperty: Map<IrProperty, Group> = HashMap<IrProperty, Group>().also { m -> for (g in groups) for (p in g.properties) m[p] = g }

    /** The variable of [p] is declared without a value, which an `init()` gives it. */
    fun setsInInit(p: IrProperty): Boolean = p in byProperty

    /** [p] has a function of its own that sets it. */
    fun isOrdered(p: IrProperty): Boolean = byProperty[p]?.ordered == true

    /** The properties with a function of their own ([isOrdered]), for the names. */
    val named: Set<IrProperty> = groups.filter { it.ordered }.flatMapTo(LinkedHashSet()) { it.properties }

    /** When [p] is the last of its ordered group: all of them, for the one `init()` that calls their functions. */
    fun callsBehind(p: IrProperty): List<IrProperty>? = byProperty[p]?.takeIf { it.ordered && it.properties.last() === p }?.properties

    companion object {
        val EMPTY = StartOrder(emptyList())

        /** [onePackage]: all files are one Go package, else each Kotlin package is one. Problems are reported to [diagnostics]. */
        fun of(files: List<IrFile>, layers: SourceLayers, onePackage: Boolean, closedWorld: ClosedWorld?, diagnostics: GoktDiagnostics): StartOrder {
            val candidates = files.flatMap(::variables)
            val cyclic = GoReferences(files, closedWorld).inCycles(candidates)
            if (cyclic.isEmpty()) return EMPTY
            val code = StartCode(files)
            val groups = ArrayList<Group>()
            for ((_, packageFiles) in files.groupBy { if (onePackage) "" else it.packageFqName.asString() }) {
                val moved = LinkedHashSet<IrProperty>()
                for (layer in layers.present) {
                    val own = packageFiles.filter { layers.of(it) == layer }.map(::variables)
                    val before = moved.toSet()
                    moved += own.flatten().filter { it in cyclic }
                    do {
                        var grown = false
                        for (file in own) {
                            var ran = false // a property of the file that an `init()` sets and that runs code stands before this one
                            for (p in file) {
                                if (p !in moved && (code.of(p).touched.any { it in moved } || ran && !code.of(p).isAlone)) { moved += p; grown = true }
                                if (p in moved && p !in before && !code.of(p).isAlone) ran = true
                            }
                        }
                    } while (grown)
                    val late = own.flatten().filter { it in moved }
                    if (late.isEmpty()) continue
                    if (layer == SourceLayer.FIXTURES && before.isNotEmpty()) for (p in late) if (code.of(p).touched.any { it in before }) { // the order of Go's files is not that of the layers
                        report(diagnostics, p, "`${p.name}` of a test fixture reads `${code.of(p).touched.first { it in before }.name}` at program start, which has no value yet then; make it a function or `by lazy`")
                    }
                    val order = ordered(late, code, diagnostics)
                    groups += Group(order, ordered = order != late || late.any { it.fileOrNull !== late[0].fileOrNull })
                }
                if (moved.isNotEmpty()) enums(packageFiles, moved, code, diagnostics)
            }
            return StartOrder(groups)
        }

        /** The package variables of [f] that an `init()` can set, in the order of their declarations: of its properties, and the tables of an enum (a `by lazy`, P-882; any other when the entries start the companion, [isTable]). */
        private fun variables(f: IrFile): List<IrProperty> = f.declarations.flatMap { d ->
            when {
                d is IrProperty && hasInitialiser(d) -> listOf(d)
                d is IrClass && d.kind == ClassKind.ENUM_CLASS -> d.declarations.filterIsInstance<IrProperty>().filter(::isPackageVariable)
                else -> emptyList()
            }
        }

        /** Go has an initialiser for the variable of [p]. */
        private fun hasInitialiser(p: IrProperty): Boolean = !p.isConst && !p.isLateinit && p.backingField?.initializer?.expression.let { it != null && it !is IrConst }

        /**
         * [late] in the order in which they get their values: always the first of the file whose initialiser reads none of those that have no value yet, as Go orders package variables. In a cycle of
         * initialisers that do read each other the first of the file goes first, as in Kotlin, and reads the value that the JVM has there: `0`, `false`, `null`. Where Go has another one, it is a problem.
         */
        private fun ordered(late: List<IrProperty>, code: StartCode, diagnostics: GoktDiagnostics): List<IrProperty> {
            val left = LinkedHashSet(late)
            val out = ArrayList<IrProperty>()
            while (left.isNotEmpty()) {
                fun unset(p: IrProperty) = code.of(p).touched.filter { it in left }
                val next = left.firstOrNull { p -> unset(p).all { it === p } } ?: left.firstOrNull { p -> unset(p).all { p in code.of(it).touched } } ?: left.first()
                for (r in unset(next)) if (r.fileOrNull !== next.fileOrNull || isTable(r) || !code.startsAsOnJvm(r)) {
                    val type = TypeMapper.typeText(r.backingField!!.type)
                    val what = if (r === next) "the initialiser of `${next.name}` reads `${next.name}` itself" else "the initialisers of `${next.name}` and `${r.name}` read each other"
                    report(diagnostics, next, "$what${code.through(next, r)}, before it has a value; " +
                        if (isTable(r)) "read it when it is needed, in a function or a getter of `${(r.parent as IrClass).name}`" else if (r.fileOrNull === next.fileOrNull && !r.isDelegated) "give `${r.name}` the type `$type?`, which is null until then, or a value that does not need it" else "compute one of them in a function")
                    break
                }
                out += next
                left -= next
            }
            return out
        }

        /** What an enum computes for its entries is in package variables: it cannot read a property that an `init()` sets. */
        private fun enums(files: List<IrFile>, moved: Set<IrProperty>, code: StartCode, diagnostics: GoktDiagnostics) {
            for (f in files) for (c in f.declarations) if (c is IrClass && c.kind == ClassKind.ENUM_CLASS) for (e in c.declarations) if (e is IrEnumEntry) {
                val read = code.of(e).touched.firstOrNull { it in moved } ?: continue
                report(diagnostics, e, "the enum entry `${e.name}` reads `${read.name}` at program start, which has no value yet then: its initialiser leads back to itself through the functions that it names. " +
                    "Read it when it is needed, in a function or a getter of `${c.name}`")
                break
            }
        }

        private fun report(diagnostics: GoktDiagnostics, d: IrDeclaration, text: String) {
            val entry = d.fileOrNull?.fileEntry ?: return
            diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(d.startOffset) + 1, entry.getColumnNumber(d.startOffset) + 1, text))
        }
    }
}

/** The property of a file, a companion or an enum (its table) whose package variable [f], a default accessor, reads or writes. */
private fun variableOf(f: IrFunction): IrProperty? =
    (f as? IrSimpleFunction)?.takeIf { it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }?.correspondingPropertySymbol?.owner?.takeIf(::isPackageVariable)

private fun isPackageVariable(p: IrProperty): Boolean = !p.isConst && p.parent.let { it is IrFile || it is IrClass && (it.isCompanion || it.kind == ClassKind.ENUM_CLASS && (p.isDelegated || isTable(p))) }

/** P-886: the table of a property of an enum whose entries start the companion. A lambda of an entry may name a function that reads an entry, whose start reads the table: a cycle for Go. */
private fun isTable(p: IrProperty): Boolean = !p.isDelegated && !p.isFakeOverride && p.backingField != null && (p.parent as? IrClass)?.takeIf { it.kind == ClassKind.ENUM_CLASS }?.let(::noticedCompanion) != null

private fun variableOf(f: IrField): IrProperty? = f.correspondingPropertySymbol?.owner?.takeIf(::isPackageVariable)

private fun lazyCompanionOf(c: IrClass?): IrClass? = c?.declarations?.firstOrNull { it is IrClass && it.isCompanion }?.let { it as IrClass }?.takeIf { !HeaderDeclarations.inHeader(it) && companionRunsAtFirstUse(it) }

private fun programClass(t: IrType): IrClass? = t.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { !inLibraryPackage(it) && !GoStub.isStubClass(it) }

/** What runs when the companion or object [c] starts: the initialisers and `init` blocks, or the constructor. */
private fun startOf(c: IrClass): List<IrElement> =
    if (c.isCompanion) c.declarations.mapNotNull { d -> if (d is IrProperty) d.backingField?.initializer else (d as? IrSimpleFunction)?.takeIf { it.origin == GoktOrigins.INIT_BLOCK }?.body }
    else c.declarations.filterIsInstance<IrConstructor>()

/** Everything that the entry [e] of an enum computes. */
private fun partsOf(e: IrEnumEntry): List<IrElement> = listOfNotNull(e.initializerExpression) + e.correspondingClass?.declarations?.filterIsInstance<IrConstructor>().orEmpty() +
    (e.parent as IrClass).declarations.filterIsInstance<IrConstructor>() + e.correspondingClass?.declarations?.filterIsInstance<IrProperty>()?.mapNotNull { it.backingField?.initializer }.orEmpty()

/** What the table of the property [p] of an enum is made of: what the constructors store, and for a parameter in it the arguments of the entries. */
private fun tableParts(p: IrProperty): List<IrElement> {
    val c = p.parent as IrClass
    val out = ArrayList<IrElement>()
    val read = LinkedHashSet<IrValueParameter>()
    for (k in c.declarations) if (k is IrConstructor) k.body?.acceptChildren(object : IrVisitorVoid() {
        private var stores = false
        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
        override fun visitSetField(expression: IrSetField) {
            if (expression.symbol != p.backingField?.symbol) return
            out += expression.value
            stores = true
            super.visitSetField(expression)
            stores = false
        }
        override fun visitGetValue(expression: IrGetValue) { (expression.symbol.owner as? IrValueParameter)?.takeIf { stores && it.parent == k }?.let { read += it } }
    }, null)
    if (read.isEmpty()) return out
    for (e in c.declarations) if (e is IrEnumEntry) {
        // the call of that constructor, by the entry or by the class of its body
        var call: IrFunctionAccessExpression? = null
        val own = listOfNotNull(e.initializerExpression) + e.correspondingClass?.declarations?.filterIsInstance<IrConstructor>().orEmpty()
        for (part in own) part.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) { if (expression.symbol.owner == read.first().parent) call = expression else super.visitFunctionAccess(expression) }
        }, null)
        val args = call?.arguments?.takeIf { read.all { r -> r.parent == read.first().parent } }
        if (args != null) read.forEach { r -> args[r.indexInParameters]?.let { out += it } } else out += partsOf(e)
    }
    return out
}

/**
 * What names what, by Go's rule for the order of package variables ("References", Go spec): a function, a package variable, and a method when the static type of its receiver is no interface. What is
 * called through an interface does not count, whatever runs there. The nodes are the functions, constructors, properties, and for a lazy companion or object the class.
 */
private class GoReferences(files: List<IrFile>, private val closedWorld: ClosedWorld?) {
    private val program = files.toHashSet()
    private val known = HashMap<IrDeclaration, List<IrDeclaration>>()

    /** Those of [properties] whose initialiser leads back to them (Tarjan's components, without recursion). */
    fun inCycles(properties: List<IrProperty>): Set<IrProperty> {
        val index = HashMap<IrDeclaration, Int>()
        val low = HashMap<IrDeclaration, Int>()
        val open = ArrayList<IrDeclaration>()
        val isOpen = HashSet<IrDeclaration>()
        val cyclic = HashSet<IrDeclaration>()
        for (root in properties) {
            if (root in index) continue
            val work = ArrayList<Pair<IrDeclaration, Iterator<IrDeclaration>>>()
            fun enter(d: IrDeclaration) { index[d] = index.size; low[d] = index.getValue(d); open += d; isOpen += d; work += d to of(d).iterator() }
            enter(root)
            while (work.isNotEmpty()) {
                val (d, next) = work.last()
                if (next.hasNext()) {
                    val t = next.next()
                    if (t === d) cyclic += d
                    if (t !in index) enter(t) else if (t in isOpen) low[d] = minOf(low.getValue(d), index.getValue(t))
                    continue
                }
                work.removeLast()
                work.lastOrNull()?.let { (up, _) -> low[up] = minOf(low.getValue(up), low.getValue(d)) }
                if (low[d] != index[d]) continue
                val component = open.subList(open.lastIndexOf(d), open.size)
                if (component.size > 1) cyclic += component
                isOpen -= component.toSet()
                component.clear()
            }
        }
        return properties.filterTo(LinkedHashSet()) { it in cyclic }
    }

    private fun of(d: IrDeclaration): List<IrDeclaration> = known.getOrPut(d) {
        val out = LinkedHashSet<IrDeclaration>()
        val visitor = Visitor(out)
        when (d) {
            is IrProperty -> if ((d.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS) tableParts(d).forEach { it.accept(visitor, null) }
                else d.backingField?.initializer?.accept(visitor, null)
            is IrClass -> {
                if (d.isCompanion) startedSuperclass(d.parent as? IrClass)?.let { if (it.fileOrNull in program) out += it } // P-880: its start begins with that of the superclass
                startOf(d).forEach { it.accept(visitor, null) }
            }
            is IrFunction -> {
                // a member of a companion and a constructor start the companion of the class
                lazyCompanionOf((d.parent as? IrClass)?.let { if (it.isCompanion) it.parent as? IrClass else if (d is IrConstructor && it.kind != ClassKind.ENUM_CLASS || companionStartedIn(d) != null) it else null })?.let { out += it }
                d.body?.accept(visitor, null)
            }
            else -> {}
        }
        out.toList()
    }

    private inner class Visitor(private val out: MutableSet<IrDeclaration>) : IrVisitorVoid() {
        private fun add(d: IrDeclaration) { if (d.fileOrNull in program) out += d }

        private fun variable(p: IrProperty) {
            val companion = (p.parent as? IrClass)?.takeIf { it.isCompanion }
            add(if (companion != null && companionRunsAtFirstUse(companion)) companion else p)
        }

        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
        override fun visitFieldAccess(expression: IrFieldAccessExpression) {
            variableOf(expression.symbol.owner)?.let(::variable)
            super.visitFieldAccess(expression)
        }

        override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
            (expression.symbol.owner as? IrFunction)?.let { function(it, (expression as? IrCall)?.superQualifierSymbol != null) }
            if (expression is IrCall && isUserEquals(expression)) expression.arguments.firstOrNull()?.let { member(it.type, "equals", 2) }
            super.visitMemberAccess(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            for (a in expression.arguments) member(a.type, "toString", 1)
            super.visitStringConcatenation(expression)
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue) {
            val c = expression.symbol.owner
            if (!c.isCompanion || companionRunsAtFirstUse(c)) add(c)
        }

        /** The method [name] of a value whose Go type is a pointer to its class. */
        private fun member(t: IrType, name: String, parameters: Int) {
            val c = programClass(t) ?: return
            c.functions.firstOrNull { it.name.asString() == name && it.parameters.size == parameters }?.let { function(it, false) }
        }

        private fun function(f: IrFunction, ofSuper: Boolean) {
            if (inLibraryPackage(f) && !(f is IrSimpleFunction && f.isFakeOverride)) return
            variableOf(f)?.let { variable(it); return }
            val owner = f.parent as? IrClass
            if (f is IrConstructor && (owner?.kind == ClassKind.ENUM_CLASS || owner?.kind == ClassKind.ENUM_ENTRY)) return // an entry is a number, what its constructor stores is in tables
            if (f is IrConstructor || owner == null || ofSuper) { add(f); return }
            f as IrSimpleFunction
            val real = if (f.isFakeOverride) f.resolveFakeOverride() ?: return else f
            if (owner.kind == ClassKind.ENUM_CLASS || owner.kind == ClassKind.ENUM_ENTRY) { // `Op.Run()`, a method with a switch over the entries; a property is a table
                real.correspondingPropertySymbol?.owner?.takeIf { it.backingField != null }?.let(::add)
                add(real)
                for (e in (if (owner.kind == ClassKind.ENUM_CLASS) owner else owner.superTypes.firstOrNull()?.classOrNull?.owner ?: return).declarations) if (e is IrEnumEntry)
                    e.correspondingClass?.let { c -> overrideIn(c, f)?.let(::add) }
                return
            }
            CalleeEffects.target(f)?.let { add(it); return }
            closedWorld?.implementation(owner)?.let { c -> overrideIn(c, f)?.let(::add) } // P-401: `--prod` may call it directly
        }

        private fun overrideIn(c: IrClass, f: IrSimpleFunction): IrSimpleFunction? = (c.functions + c.declarations.filterIsInstance<IrProperty>().flatMap { listOfNotNull(it.getter, it.setter) })
            .firstOrNull { m -> overrides(m, f) }?.let { if (it.isFakeOverride) it.resolveFakeOverride() else it }
    }
}

private fun overrides(m: IrSimpleFunction, f: IrSimpleFunction): Boolean = m.overriddenSymbols.any { it == f.symbol || overrides(it.owner, f) }

/**
 * What the initialisers of top-level properties may do while they run. Unlike for [GoReferences] a function value counts only where it is called, and a call through an interface runs whatever class of the
 * program may stand behind it. What is not known is taken to run every function of the program that fits: a property too many is only set later than it has to be.
 */
private class StartCode(private val files: List<IrFile>) {
    /** [touched]: the properties read or written, in the order found. [isAlone]: nobody can see when it runs: it reads and writes no state, prints nothing and cannot fail. */
    class Run(val touched: Set<IrProperty>, val isAlone: Boolean)

    private val known = HashMap<IrDeclaration, Run>()

    fun of(p: IrDeclaration): Run = known.getOrPut(p) { Walk().run(if (p is IrEnumEntry) partsOf(p) else if ((p.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS) tableParts(p as IrProperty) else listOfNotNull((p as IrProperty).backingField?.initializer)) }

    /** The variable of [p] has in Go, before it is set, what the JVM has there, or something that fails where the `null` of the JVM does (a function, a [Lazy]). */
    fun startsAsOnJvm(p: IrProperty): Boolean {
        val t = p.backingField!!.type
        return t.isMarkedNullable() || TypeMapper.fqName(t) in ZERO_TYPES || FuncTypes.isFunctionType(t) || TypeMapper.isLazy(t)
    }

    /** " through `f`": the function that the initialiser of [p] names and that leads to [r]. */
    fun through(p: IrProperty, r: IrProperty): String {
        var name: String? = null
        p.backingField?.initializer?.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (name == null) element.acceptChildren(this, null) }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
                val f = expression.symbol.owner
                if (!inLibraryPackage(f) && variableOf(f) == null && r in Walk().run(listOf(f)).touched) name = (f as? IrConstructor)?.let { (it.parent as IrClass).name.asString() } ?: f.name.asString()
                else super.visitFunctionAccess(expression)
            }
        }, null)
        return name?.takeIf { !it.startsWith("<") }?.let { " through `$it`" }.orEmpty()
    }

    private val classes: List<IrClass> = ArrayList<IrClass>().also { out ->
        fun visit(d: IrDeclaration) { if (d is IrClass) { out += d; d.declarations.forEach(::visit) } else if (d is IrEnumEntry) d.correspondingClass?.let(::visit) }
        for (f in files) f.declarations.forEach(::visit)
    }
    private val callees = MemberEffects.Callees(files, classes)

    /** What the program stores in the fields of its classes, and the lambdas that it converts to a `fun interface`. Lookups only. */
    private val stores = HashMap<IrField, MutableList<IrExpression>>()
    private val converted = HashMap<IrClass, MutableList<IrExpression>>()

    init {
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitField(declaration: IrField) { declaration.initializer?.let { stores.getOrPut(declaration) { ArrayList() } += it.expression }; super.visitField(declaration) }
            override fun visitSetField(expression: IrSetField) { stores.getOrPut(expression.symbol.owner) { ArrayList() } += expression.value; super.visitSetField(expression) }
            override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                if (expression.operator == IrTypeOperator.SAM_CONVERSION) expression.typeOperand.classOrNull?.owner?.let { converted.getOrPut(it) { ArrayList() } += expression.argument }
                super.visitTypeOperator(expression)
            }
        }, null)
    }

    /** The members of [c] and the classes below it that code of the library may call: those that override something of the library (`toString`, `compareTo`, `iterator`). */
    private val callbacks = HashMap<IrClass, List<IrFunction>>()
    private fun callbacks(c: IrClass): List<IrFunction> = callbacks.getOrPut(c) {
        classes.filter { it.isSubclassOf(c) }.flatMap { k -> (k.functions + k.declarations.filterIsInstance<IrProperty>().mapNotNull { it.getter }).filter { !it.isFakeOverride && ofLibrary(it) } }
    }
    private fun ofLibrary(f: IrSimpleFunction): Boolean = f.overriddenSymbols.any { inLibraryPackage(it.owner) || ofLibrary(it.owner) }

    private inner class Walk : IrVisitorVoid() {
        private val touched = LinkedHashSet<IrProperty>()
        private var alone = true
        private val seen = HashSet<IrElement>()
        /** The arguments that the calls so far gave to a parameter that holds a function. */
        private val bound = HashMap<IrValueParameter, LinkedHashSet<IrExpression>>()
        /** The calls of function values, asked again until no new function runs: a later call may give a parameter another one. */
        private val calls = ArrayList<Value>()
        private val pending = ArrayDeque<IrElement>()

        fun run(roots: List<IrElement>): Run {
            roots.forEach(::start)
            do {
                while (pending.isNotEmpty()) pending.removeFirst().let { e -> if (InitialiserFailures().mayFail(e)) alone = false; e.acceptChildren(this, null) }
                for (c in calls.toList()) functionsOf(c.of, HashSet()).let { fs -> fs ?: callees.values(c.arity, c.result) }.forEach(::start)
            } while (pending.isNotEmpty())
            return Run(touched, alone)
        }

        private fun start(e: IrElement) { if (seen.add(e)) pending += e }

        private fun called(of: IrExpression, arity: Int, result: IrType) { calls += Value(of, arity, result) }

        private fun touch(p: IrProperty) {
            alone = false
            touched += p
            val companion = (p.parent as? IrClass)?.takeIf { it.isCompanion }
            if (companion == null) p.backingField?.initializer?.let(::start) else starts(companion)
        }

        private fun starts(c: IrClass) { if (!HeaderDeclarations.inHeader(c) && !inLibraryPackage(c)) { if (!isInertObject(c)) alone = false; if (c.isCompanion) startedSuperclass(c.parent as? IrClass)?.let(::startsOnce); startOf(c).forEach(::start) } }

        private fun startsOnce(c: IrClass) { if (seen.add(c)) starts(c) }

        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
        override fun visitFunctionExpression(expression: IrFunctionExpression) {}
        override fun visitFunctionReference(expression: IrFunctionReference) { expression.arguments.forEach { it?.accept(this, null) } }
        override fun visitFunction(declaration: IrFunction) { if (declaration.origin == GoktOrigins.INITIALIZER) super.visitFunction(declaration) } // a local one runs where it is called
        override fun visitClass(declaration: IrClass) {}
        override fun visitGetObjectValue(expression: IrGetObjectValue) = starts(expression.symbol.owner)
        override fun visitStringConcatenation(expression: IrStringConcatenation) { expression.arguments.forEach { library(it) }; super.visitStringConcatenation(expression) }

        override fun visitFieldAccess(expression: IrFieldAccessExpression) {
            val p = variableOf(expression.symbol.owner)
            val own = expression is IrSetField && (p?.parent as? IrClass)?.kind == ClassKind.ENUM_CLASS // the constructor makes the `Lazy`s of its entry, which reads none of them
            if (own) return super.visitFieldAccess(expression)
            if (p != null) touch(p) else if (expression is IrSetField && (expression.receiver as? IrGetValue)?.symbol?.owner?.let { it == (expression.symbol.owner.parent as? IrClass)?.thisReceiver } != true) alone = false
            super.visitFieldAccess(expression)
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            super.visitFunctionAccess(expression)
            val f = expression.symbol.owner
            variableOf(f)?.let { touch(it); return }
            val args = expression.arguments
            if (f is IrSimpleFunction && Builtins.classify(f, args.size) == CalleeKind.Invoke) { called(args.firstOrNull() ?: return, args.size - 1, expression.type); alone = false; return }
            if (inLibraryPackage(f)) {
                // `println`, `print` and everything else of the library that is a statement (`xs.add(x)`) writes
                if (f.kotlinFqName.asString() in PRINTING || Builtins.intrinsic(f)?.isStatement == true) alone = false
                val keeps = holdsFunction(expression.type) // `lazy { .. }`, `xs.map { .. }` of a sequence: the function runs when somebody reads the result
                for ((i, a) in args.withIndex()) if (a != null) library(a, if (keeps) null else f.parameters.getOrNull(i)?.type)
                return
            }
            for (g in targets(f, expression)) {
                if (g.body == null) { // of a Go package, of a library that is known by its header, or abstract: it may call what it gets
                    alone = false
                    for ((i, a) in args.withIndex()) if (a != null) library(a, g.parameters.getOrNull(i)?.type)
                }
                for ((i, a) in args.withIndex()) if (a != null && holdsFunction(a.type)) g.parameters.getOrNull(i)?.let { bound.getOrPut(it) { LinkedHashSet() } += a }
                // (an entry of an enum is a number in Go: making one starts no companion)
                if (g is IrConstructor || companionStartedIn(g) != null) lazyCompanionOf((g.parent as? IrClass)?.takeIf { g !is IrConstructor || it.kind != ClassKind.ENUM_CLASS })?.let(::starts) else (g.parent as? IrClass)?.takeIf { it.isCompanion }?.let(::starts)
                start(g)
            }
        }

        /** The functions of the program that a call of [f] may run. */
        private fun targets(f: IrFunction, call: IrFunctionAccessExpression): List<IrFunction> {
            if (f !is IrSimpleFunction || (call as? IrCall)?.superQualifierSymbol != null) return listOf(f)
            CalleeEffects.target(f)?.let { return listOf(it) }
            val owner = f.parent as? IrClass ?: return listOf(f)
            for (l in converted[owner].orEmpty()) called(l, f.parameters.size - 1, f.returnType)
            return (listOfNotNull(if (f.isFakeOverride) f.resolveFakeOverride() else f) + callees.of(f)).distinct()
        }

        /**
         * The library gets [a]: it may ask the members of a class of the program. For a parameter of the type [declared] it may also call a function and read a [Lazy] or a sequence, unless that type
         * is a type parameter (`listOf(::f)`).
         */
        private fun library(a: IrExpression, declared: IrType? = null) {
            if (holdsFunction(a.type) && declared?.classOrNull != null) called(a, (a.type as? IrSimpleType)?.takeIf { FuncTypes.isFunctionType(it) }?.arguments?.size?.minus(1) ?: 0, a.type)
            var x = a
            while (x is IrTypeOperatorCall) x = x.argument
            fun members(t: IrType, depth: Int) {
                programClass(t)?.let { c -> callbacks(c).forEach(::start) }
                if (depth < 4 && !FuncTypes.isFunctionType(t)) (t as? IrSimpleType)?.arguments?.forEach { p -> (p as? IrTypeProjection)?.type?.let { members(it, depth + 1) } }
            }
            members(x.type, 0)
        }

        /** The functions that [e] may be, or whose work is done when somebody reads it; null when that is not known. */
        private fun functionsOf(e: IrExpression, path: MutableSet<IrElement>): Set<IrElement>? {
            if (!path.add(e)) return emptySet()
            fun all(es: Collection<IrExpression?>): Set<IrElement>? { val out = LinkedHashSet<IrElement>(); for (x in es) out += functionsOf(x ?: continue, path) ?: return null; return out }
            return when (e) {
                is IrFunctionExpression -> setOf(e.function)
                is IrFunctionReference -> setOf(e.symbol.owner)
                is IrConst -> emptySet()
                is IrTypeOperatorCall -> functionsOf(e.argument, path)
                is IrContainerExpression -> functionsOf(e.statements.lastOrNull() as? IrExpression ?: return null, path)
                is IrWhen -> all(e.branches.map { it.result })
                is IrGetValue -> when (val d = e.symbol.owner) {
                    is IrValueParameter -> bound[d]?.let { all(it.toList()) }
                    is IrVariable -> if (d.isVar) null else d.initializer?.let { functionsOf(it, path) }
                    else -> null
                }
                is IrGetField -> ofField(e.symbol.owner, path)
                is IrCall -> {
                    val f = e.symbol.owner
                    val p = f.correspondingPropertySymbol?.owner
                    when {
                        inLibraryPackage(f) -> if (holdsFunction(e.type)) all(e.arguments.filter { it != null && holdsFunction(it.type) }).takeIf { !it.isNullOrEmpty() } else null
                        p != null && p.getter === f && f.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && CalleeEffects.target(f) != null -> p.backingField?.let { ofField(it, path) }
                        else -> CalleeEffects.target(f)?.body?.let { b -> all(returned(f, b)).takeIf { !it.isNullOrEmpty() } }
                    }
                }
                else -> null
            }
        }

        private fun ofField(f: IrField, path: MutableSet<IrElement>): Set<IrElement>? {
            val values = stores[f] ?: return null
            if (f.correspondingPropertySymbol?.owner?.isVar == true && f.parent !is IrFile) return null
            val out = LinkedHashSet<IrElement>()
            for (v in values) out += functionsOf(v, path) ?: return null
            return out
        }

        private fun returned(f: IrFunction, body: IrElement): List<IrExpression> = ArrayList<IrExpression>().also { out ->
            body.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitReturn(expression: IrReturn) { if (expression.returnTargetSymbol == f.symbol) out += expression.value; super.visitReturn(expression) }
            }, null)
        }
    }

    private class Value(val of: IrExpression, val arity: Int, val result: IrType)

    private companion object {
        val PRINTING = setOf("kotlin.io.println", "kotlin.io.print")
        val ZERO_TYPES = setOf("Int", "Long", "Short", "Byte", "Double", "Float", "Boolean", "Char", "UInt", "ULong", "UShort", "UByte").mapTo(HashSet()) { "kotlin.$it" }
        /** A value of [t] runs a function when it is called or read. */
        fun holdsFunction(t: IrType): Boolean = FuncTypes.isFunctionType(t) || TypeMapper.isLazy(t) || TypeMapper.isSequence(t) ||
            t.classOrNull?.owner?.let { c -> TypeMapper.fqName(t) in HOLDERS || c.isFun } == true
        val HOLDERS = setOf("kotlin.Comparator", "kotlin.collections.Iterable", "kotlin.collections.Iterator")
    }
}
