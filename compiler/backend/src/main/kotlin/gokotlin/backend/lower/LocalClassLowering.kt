package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrLocalDelegatedPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrRawFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrSetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementContainer
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * Local classes (P-317, RW-07): a class declared in a function body (`fun table() { data class Case(val input: String, val want: Int) ... }`) that captures nothing
 * of its surroundings ([LocalClasses.capture]) is lifted to the declarations of its file, as Go has no methods on function-local types. The lifted class is
 * private (an unexported Go type), keeps its Kotlin name (`toString`, `Kind()`), and its Go name is the class name behind the name of the declaration it was in
 * (`tableCase`, via [NestedClasses.registerLocal]; a second `Case` of `table` is `tableCase_2`). A class that captures something stays where it is and is reported
 * by the code generator, which words what it captures.
 *
 * Runs before the inliner: a class declared in a lambda passed to an inline function (`run { class L(val v: Int); L(1) }`) is one class, not one copy per
 * inlined body, and the types that name it (the result of `run`, of the function around it) keep naming that one class.
 *
 * The classes are found first (pre-order: a class before the classes in its members, so a superclass, declared before its subclass, is decided first),
 * then the liftable ones are moved, in that order, to the end of the file's declarations.
 */
class LocalClassLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) lower(file)
    }

    private class Found(val c: IrClass, val container: IrStatementContainer, val enclosing: String?)

    private fun lower(file: IrFile) {
        val found = ArrayList<Found>()
        val enclosing = ArrayList<String>() // the named declarations around the class, innermost last
        file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrStatementContainer && (element is IrBlockBody || element is IrContainerExpression)) {
                    for (s in element.statements) if (s is IrClass && isLocalClass(s)) found += Found(s, element, enclosing.lastOrNull())
                }
                val name = when (element) {
                    is IrSimpleFunction -> element.name
                    is IrProperty -> element.name
                    is IrClass -> element.name
                    else -> null
                }?.takeUnless { it.isSpecial }?.asString()
                if (name != null) enclosing += name
                try { element.acceptChildren(this, null) } finally { if (name != null) enclosing.removeAt(enclosing.lastIndex) }
            }
        }, null)
        if (found.isEmpty()) return
        val kept = HashSet<IrClass>() // lookups only: the local classes that stay (they capture something)
        val lifted = ArrayList<Found>()
        for (f in found) {
            if (LocalClasses.capture(f.c, kept) != null) kept += f.c else lifted += f
        }
        for (f in lifted) {
            f.container.statements.removeIf { it === f.c }
            f.c.parent = file
            f.c.visibility = DescriptorVisibilities.PRIVATE
            NestedClasses.registerLocal(f.c, listOfNotNull(f.enclosing, f.c.name.asString()))
            file.declarations += f.c
        }
    }

    /** A named class declared as a statement (an anonymous object's class is `<no name provided>`, lifted by [LocalObjectLowering]). */
    private fun isLocalClass(c: IrClass): Boolean = !c.name.isSpecial
}

/** What makes a local class impossible to lift to its file (P-317): the values, local functions, type parameters and local superclasses of its surroundings that it uses. */
object LocalClasses {
    /**
     * What [c] captures of its surroundings, worded for a diagnostic (`reads \`limit\` of the enclosing function`), or null when it captures nothing and can be a
     * declaration of its file. A capture is: a read or write of a value declared outside [c] (a parameter or local of an enclosing function or lambda, `this` of an
     * enclosing class, an enclosing extension receiver), a call or reference of a local function declared outside [c], a type parameter of an enclosing declaration
     * in any type that [c] mentions, and a local superclass that captures (one in [capturing], or still local when [capturing] is null: its captured values would be
     * the constructor arguments of every subclass).
     */
    fun capture(c: IrClass, capturing: Set<IrClass>? = null): String? {
        val declared = HashSet<Any>() // identity lookups only
        val reads = ArrayList<IrValueDeclaration>()
        val calls = ArrayList<IrFunction>()
        val typeParams = ArrayList<IrTypeParameter>()
        val supers = ArrayList<IrClass>()
        fun type(t: IrType?) {
            val s = t as? IrSimpleType ?: return
            ((s.classifier as? IrTypeParameterSymbol)?.takeIf { it.isBound }?.owner)?.let { typeParams += it }
            for (a in s.arguments) (a as? IrTypeProjection)?.type?.let(::type)
        }
        c.thisReceiver?.let { declared += it }
        for (tp in c.typeParameters) declared += tp
        for (t in c.superTypes) {
            type(t)
            ((t as? IrSimpleType)?.classifier?.takeIf { it.isBound }?.owner as? IrClass)?.let { supers += it }
        }
        c.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                when (element) {
                    is IrClass -> {
                        element.thisReceiver?.let { declared += it }
                        element.superTypes.forEach(::type)
                    }
                    is IrTypeParameter -> { declared += element; element.superTypes.forEach(::type) }
                    is IrValueParameter -> { declared += element; type(element.type) }
                    is IrVariable -> { declared += element; type(element.type) }
                    is IrFunction -> { declared += element; type(element.returnType) }
                    is IrField -> type(element.type)
                    is IrGetValue -> reads += element.symbol.owner
                    is IrSetValue -> reads += element.symbol.owner
                    is IrRawFunctionReference -> calls += element.symbol.owner
                    is IrLocalDelegatedPropertyReference -> calls += element.getter.owner
                    else -> {}
                }
                if (element is IrMemberAccessExpression<*>) {
                    (element.symbol.takeIf { it.isBound }?.owner as? IrFunction)?.let { calls += it }
                    element.typeArguments.forEach(::type)
                }
                if (element is IrFunctionReference) calls += element.symbol.owner
                if (element is IrTypeOperatorCall) type(element.typeOperand)
                if (element is IrClassReference) type(element.classType)
                if (element is IrExpression) type(element.type)
                element.acceptChildren(this, null)
            }
        }, null)
        reads.firstOrNull { it !in declared }?.let { return describe(it) }
        calls.firstOrNull { it !in declared && it.parent is IrFunction && !isMember(it) }?.let { return "calls the local function `${it.name.asString()}` of the enclosing function" }
        typeParams.firstOrNull { it !in declared }?.let { return "uses the type parameter `${it.name.asString()}` of ${owner(it.parent)}" }
        supers.firstOrNull { s -> s !== c && isStillLocal(s) && (capturing?.contains(s) ?: true) }?.let { return "extends the local class ${it.name.asString()}, which captures values of its function" }
        return null
    }

    /** A function of a class (also of a local class): not a local function, it is called on its object. */
    private fun isMember(f: IrFunction): Boolean = f.parent is IrClass

    /** True when [c] is (still) a class declared in a function. */
    private fun isStillLocal(c: IrClass): Boolean {
        var p: IrDeclarationParent? = c.parent
        while (p != null) {
            if (p is IrFunction) return true
            p = (p as? IrDeclaration)?.parent
        }
        return false
    }

    private fun describe(d: IrValueDeclaration): String {
        if (d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver) {
            val cls = (d.parent as? IrClass) ?: ((d.parent as? IrFunction)?.parent as? IrClass)
            return "reads `this` of the enclosing class${cls?.let { " " + it.name.asString() } ?: ""}"
        }
        if (d is IrValueParameter && d.kind == IrParameterKind.ExtensionReceiver) return "reads the receiver of the enclosing function"
        if (d.origin == GoktOrigins.CONTEXT_PARAMETER) return "reads a context parameter of the enclosing function"
        return "reads `${d.name.asString()}` of the enclosing function"
    }

    private fun owner(p: IrDeclarationParent): String = when (p) {
        is IrClass -> "the enclosing class ${p.name.asString()}"
        else -> "the enclosing function"
    }

    /** The diagnostic of a local class that stays local. */
    fun message(c: IrClass): String {
        val why = capture(c)
        val name = c.name.asString()
        return if (why != null) "local class $name $why: move it to the top level or pass the values as constructor parameters"
        else "local class $name: move it to the top level"
    }
}
