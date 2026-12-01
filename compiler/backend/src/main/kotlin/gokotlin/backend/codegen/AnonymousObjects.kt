package gokotlin.backend.codegen

import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.IrElement
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * What the codegen needs from an anonymous object (S3-17, [GoktOrigins.ANONYMOUS_OBJECT]): the values of the enclosing function that its members
 * read ([captures], in the order of their first use: the struct fields its constructor sets), and what makes it unsupported ([problem]).
 */
class AnonymousAnalysis(val captures: List<IrDeclaration>, val problem: Pair<IrElement, String>?)

/**
 * Anonymous objects of the user's code (S3-17, S3-26). A captured value is a field set at construction: a parameter or a `val` is copied, a `var`
 * is shared by a pointer to the variable of the enclosing function (`*T`, so both sides see every assignment), `this` of an enclosing class is
 * the receiver (`outer`), and a local function is a Go func value. An object may extend a class (lowered as a named subclass, ADR-0002). `this` of an
 * enclosing *open* class is the struct pointer (`outer *XBase`, for the field reads) and its interface value `outer.self` (for virtual calls and `this`
 * as a value, S3-29); a generic open class is still reported.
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
        val reads = ArrayList<Pair<IrElement, IrValueDeclaration>>(own.reads)
        val calls = ArrayList<Pair<IrElement, IrFunction>>(own.calls)
        fun gather(s: Scan) {
            for (n in s.nested) {
                val m = Scan(n)
                declared.addAll(m.declared)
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
        val captures = (reads.map { it.second }.filter { it !in declared } + locals).distinct()
        return AnonymousAnalysis(captures, problem)
    }

    /** True for a captured `var`: the object holds a pointer to the variable of the enclosing function. */
    fun isShared(d: IrDeclaration): Boolean = d is IrVariable && d.isVar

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
                override fun visitValueParameter(declaration: IrValueParameter) { declared += declaration; super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { declared += declaration; super.visitSimpleFunction(declaration) }
                override fun visitGetValue(expression: IrGetValue) { reads.add(expression to expression.symbol.owner); super.visitGetValue(expression) }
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
