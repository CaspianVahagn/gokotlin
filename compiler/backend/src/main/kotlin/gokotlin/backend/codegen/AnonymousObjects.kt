package gokotlin.backend.codegen

import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import gokotlin.backend.TypeMapper
import gokotlin.backend.lower.isAddressed
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * What the codegen needs from an anonymous object (S3-17, [GoktOrigins.ANONYMOUS_OBJECT]): the values of the enclosing function that its members
 * read or assign ([captures], in the order of their first use: the struct fields its constructor sets), and what makes it unsupported ([problem]).
 */
class AnonymousAnalysis(val captures: List<IrDeclaration>, val problem: Pair<IrElement, String>?)

/**
 * P-851: this constructor call of an anonymous object is in a copy of the code that the object was written in; the variables and local functions of that code that the members of
 * the object name, with those of the copy. Lookups only.
 */
internal var IrConstructorCall.captureCopies: Map<IrDeclaration, IrDeclaration>? by irAttribute(copyByDefault = true)

/**
 * Anonymous objects of the user's code (S3-17, S3-26). A captured value is a field set at construction: a parameter or a `val` is copied, a `var`
 * is shared by a pointer to the variable of the enclosing function (`*T`, so both sides see every assignment), `this` of an enclosing class is
 * the receiver (`outer`), and a local function is a Go func value. An object may extend a class (lowered as a named subclass, ADR-0002). `this` of an
 * enclosing *open* class is the struct pointer (`outer *XBase`, for the field reads) and its interface value `outer.self` (for virtual calls and `this`
 * as a value, S3-29); a generic open class is still reported.
 *
 * An object that uses type parameters of the declaration around it is a generic struct (P-550, [gokotlin.backend.lower.LocalObjectTypeParameters]).
 *
 * An object may make other objects in its members (`val inner = object { ... }`). Those are lifted too (see `LocalObjectLowering`), so their
 * reads are not in the tree of the object that makes them: the values they capture are read where they are made, so they are captures of it
 * as well, and their declarations are its own (they are not captured).
 */
object AnonymousObjects {
    fun isAnonymous(c: IrClass): Boolean = c.origin == GoktOrigins.ANONYMOUS_OBJECT

    fun analyze(c: IrClass): AnonymousAnalysis {
        val own = Scan(c)
        val declared = HashSet<Any>(own.declared)
        // P-580, P-581: the captured values that the constructor call names
        val passed = passed(c)
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>(own.reads)
        val calls = ArrayList<Pair<IrElement, IrFunction>>(own.calls)
        fun gather(s: Scan) {
            for (n in s.nested) {
                val m = Scan(n)
                declared.addAll(m.declared)
                declared.addAll(passed(n))
                reads.addAll(m.reads)
                calls.addAll(m.calls)
                gather(m)
            }
        }
        gather(own)
        val problem = own.reads.firstNotNullOfOrNull { (at, d) ->
            val outer = (d as? IrValueParameter)?.takeIf { it.kind == IrParameterKind.DispatchReceiver }?.let { (it.parent as? IrClass) ?: (it.parent as? IrFunction)?.parent as? IrClass }
            if (d !in declared && outer != null && TypeMapper.isOpenClass(outer) && outer.typeParameters.isNotEmpty()) at to "anonymous object that reads `this` of the generic open class ${outer.name} (its struct has type parameters, which an anonymous object cannot name yet)" else null
        }
        val locals = calls.map { it.second }.filter { f -> f !in declared && f.parent is IrFunction }
        val captures = (passed + reads.map { it.second }.filter { it !in declared } + locals).distinct()
        return AnonymousAnalysis(captures, problem)
    }

    /**
     * P-840: the objects that [code] makes, and those that their members make. `LocalObjectLowering` lifted them to the file, so a pass that replaces or drops a variable of [code]
     * does not meet their reads of it.
     */
    fun madeIn(code: List<IrElement>): Set<IrClass> {
        val found = LinkedHashSet<IrClass>()
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitConstructorCall(expression: IrConstructorCall) {
                (expression.symbol.owner.parent as? IrClass)?.takeIf { isAnonymous(it) && found.add(it) }?.acceptChildren(this, null)
                super.visitConstructorCall(expression)
            }
        }
        for (e in code) e.accept(visitor, null)
        return found
    }

    /**
     * P-550: the objects of [files] that no generated code makes: those in the body of a top-level `inline fun` whose every call was inlined (not in [referencedInline]), which has no Go
     * function. Each call has a copy of the object of its own.
     */
    fun unmade(files: List<IrFile>, referencedInline: Set<IrSymbol>): Set<IrClass> {
        val objects = files.flatMapTo(LinkedHashSet()) { f -> f.declarations.filterIsInstance<IrClass>().filter(::isAnonymous) }
        if (objects.isEmpty()) return emptySet()
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitConstructorCall(expression: IrConstructorCall) {
                (expression.symbol.owner.parent as? IrClass)?.takeIf { objects.remove(it) }?.accept(this, null)
                super.visitConstructorCall(expression)
            }
        }
        for (f in files) for (d in f.declarations.toList()) {
            if (d is IrClass && isAnonymous(d) || d is IrSimpleFunction && d.isInline && d.symbol !in referencedInline) continue
            d.accept(visitor, null)
        }
        return objects
    }

    /** The variables, parameters and local functions declared in [e], each with its copy in [copy], which `deepCopyWithSymbols` made of [e]; in the order of the tree. */
    fun copiesOf(e: IrElement, copy: IrElement): Map<IrDeclaration, IrDeclaration> {
        fun declared(root: IrElement): List<IrDeclaration> {
            val found = ArrayList<IrDeclaration>()
            root.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (element is IrVariable || element is IrValueParameter || element is IrSimpleFunction) found += element
                    element.acceptChildren(this, null)
                }
            }, null)
            return found
        }
        return declared(e).zip(declared(copy)).toMap(LinkedHashMap())
    }

    /** The captured values of [c] that are constructor parameters ([GoktOrigins.CAPTURED_VALUE], `lower.CapturedValues`): the last ones, and arguments of the call. */
    private fun passed(c: IrClass): List<IrValueParameter> = c.declarations.filterIsInstance<IrConstructor>().flatMap { it.parameters.filter(::isPassed) }

    /** True for a constructor parameter that is a captured value: the constructor call has an argument for it. */
    fun isPassed(d: IrDeclaration): Boolean = d.origin == GoktOrigins.CAPTURED_VALUE

    /** True for one of [c] itself; an object that [c] makes captures it as any other value. */
    fun isPassed(d: IrDeclaration, c: IrClass): Boolean = isPassed(d) && (d.parent as? IrConstructor)?.parent === c

    /**
     * True for a captured `var`: the object holds a pointer to the variable of the enclosing function. P-799: also for a `val` whose address the program takes, a Go slice that a
     * method with a pointer receiver grows or consumes (`val out = Buffers()`, `out.add(x)` in the object): a copy in the object would be what changes.
     */
    fun isShared(d: IrDeclaration): Boolean = d is IrVariable && (d.isVar || d.isAddressed)

    /** The reads and calls of one class's tree, its declarations, and the anonymous objects it makes (their trees are lifted, so they are listed). */
    private class Scan(c: IrClass) {
        val declared = HashSet<Any>()
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>()
        val calls = ArrayList<Pair<IrElement, IrFunction>>()
        val nested = ArrayList<IrClass>()

        init {
            c.thisReceiver?.let { declared += it }
            c.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { declared += declaration; super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { if (!isPassed(declaration, c)) declared += declaration; super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { declared += declaration; super.visitSimpleFunction(declaration) }
                override fun visitGetValue(expression: IrGetValue) { reads.add(expression to expression.symbol.owner); super.visitGetValue(expression) }
                // P-550, P-586: `last = x` of a captured `var` that the object never reads: it needs the pointer too
                override fun visitSetValue(expression: IrSetValue) { reads.add(expression to expression.symbol.owner); super.visitSetValue(expression) }
                override fun visitCall(expression: IrCall) { calls.add(expression to expression.symbol.owner); super.visitCall(expression) }
                override fun visitFunctionReference(expression: IrFunctionReference) { calls.add(expression to expression.symbol.owner); super.visitFunctionReference(expression) }
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    (expression.symbol.owner.parent as? IrClass)?.takeIf { it !== c && isAnonymous(it) }?.let { nested.add(it) }
                    super.visitConstructorCall(expression)
                }
            }, null)
        }
    }
}
